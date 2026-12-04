package com.goodbird.cnpcefaddon.client.workbench;

import static com.goodbird.cnpcefaddon.workbench.WorkbenchI18n.tr;

import com.goodbird.cnpcefaddon.workbench.*;
import com.google.gson.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.animation.*;
import yesman.epicfight.api.animation.types.*;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.model.*;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.Vec4f;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.gameasset.Armatures;
import java.util.*;

/** Uses EF's NoEntityAnimator: animation commands, damage and world entities are never executed. */
final class CombatPreview implements AutoCloseable {
    record Step(String node, String animation, double speed, double duration, double transition, JsonObject data) {}
    final PreviewModel model;
    final List<Step> steps = new ArrayList<>();
    boolean playing, loop;
    double time, speed = 1;
    private int current = -1;
    private AssetAccessor<? extends StaticAnimation> animation;

    CombatPreview(int x, int y, int w, int h, JsonObject document, ResourceLocation texture, LivingEntity owner, ItemStack weapon, ItemStack offHand) {
        String armatureId = JsonPath.text(document, "armature", "");
        String modelId = JsonPath.text(document, "model", "");
        if (armatureId.isEmpty() || modelId.isEmpty()) throw new IllegalArgumentException(tr("preview.missing_definition"));
        var armature = Armatures.getOrCreate(ResourceLocation.parse(armatureId), Armature::new);
        var mesh = Meshes.<SkinnedMesh>getOrCreate(ResourceLocation.parse(modelId), loader -> loader.loadSkinnedMesh(SkinnedMesh::new));
        if (armature.get() == null || mesh.get() == null) throw new IllegalArgumentException(tr("preview.missing_resource"));
        model = new PreviewModel(x, y, w, h, armature, mesh);
        model.setFigureTexture(texture); model.setEquipment(owner, weapon, offHand);
        model.setBackgroundClearColor(new Vec4f(0.039f, 0.047f, 0.059f, 1));
    }

    static List<List<CombatGraph.Node>> routes(CombatGraph graph, String start) {
        List<List<CombatGraph.Node>> paths = new ArrayList<>();
        CombatGraph.Node first = graph.nodes.get(start);
        if (first != null) walk(graph, first, new ArrayList<>(), new HashSet<>(), paths);
        return paths;
    }
    private static void walk(CombatGraph graph, CombatGraph.Node node, List<CombatGraph.Node> path, Set<String> visited, List<List<CombatGraph.Node>> paths) {
        if (paths.size() >= 256) throw new IllegalArgumentException(tr("preview.too_many_branches"));
        if (!visited.add(node.id)) throw new IllegalArgumentException(tr("preview.cycle"));
        path.add(node);
        if (graph.children(node.id).isEmpty()) paths.add(List.copyOf(path));
        else for (CombatGraph.Node next : graph.children(node.id)) walk(graph, next, path, visited, paths);
        path.remove(path.size() - 1); visited.remove(node.id);
    }

    void load(List<CombatGraph.Node> nodes) {
        List<Step> next = new ArrayList<>();
        for (CombatGraph.Node node : nodes) {
            if (node.kind != CombatGraph.Kind.ACTION) continue;
            String id = JsonPath.text(node.data, "animation", "");
            JsonObject params = JsonPath.object(node.data, "animationParams");
            double rate = JsonPath.number(params, "playSpeed", JsonPath.number(node.data, "play_speed", 1));
            double transition = JsonPath.number(params, "transitionTime", JsonPath.number(node.data, "convert_time", 0));
            if (!Double.isFinite(rate) || rate <= 0) throw new IllegalArgumentException(tr("preview.invalid_speed", WorkbenchLabels.node(node)));
            double duration;
            if (id.isEmpty()) {
                if (node.data.has("animation")) throw new IllegalArgumentException(tr("preview.no_animation", WorkbenchLabels.node(node)));
                duration = Math.max(0.05, JsonPath.number(node.data, "waitTime", JsonPath.number(node.data, "wanderTime", JsonPath.number(node.data, "guardTime", JsonPath.number(node.data, "wander", JsonPath.number(node.data, "guard", 1))))) / 20);
            }
            else {
                var accessor = AnimationManager.byKey(id);
                if (accessor == null) throw new IllegalArgumentException(tr("preview.missing_animation", id));
                double total = accessor.get().getTotalTime();
                if (!Double.isFinite(total) || total <= 0 || accessor.get().isMetaAnimation()) throw new IllegalArgumentException(tr("preview.unsampleable", id));
                duration = Math.max(0.05, total / rate);
            }
            next.add(new Step(node.id, id, rate, duration, transition, node.data));
        }
        if (next.isEmpty()) throw new IllegalArgumentException(tr("preview.no_actions"));
        steps.clear(); steps.addAll(next); current = -1; seek(0); playing = true;
    }

    void clear() {
        steps.clear(); current = -1; animation = null; time = 0; playing = false;
        model.getAnimator().getPlayerFor(null).setPlayAnimation(Animations.EMPTY_ANIMATION);
        model.sampleAnimation = null; model.setCollider(null);
    }

    double duration() { return steps.stream().mapToDouble(Step::duration).sum(); }
    Step current() { return current >= 0 && current < steps.size() ? steps.get(current) : null; }
    String node() { return current() == null ? "" : current().node; }
    String nextNode() { return current + 1 < steps.size() ? steps.get(current + 1).node : ""; }

    void tick() {
        if (!playing || steps.isEmpty()) return;
        double next = time + 0.05 * speed;
        if (next >= duration()) { if (loop) next %= duration(); else { next = duration(); playing = false; } }
        seek(next);
    }

    void seek(double value) {
        if (steps.isEmpty()) return;
        time = Math.max(0, Math.min(duration(), value));
        double local = time; int index = 0;
        while (index < steps.size() - 1 && local >= steps.get(index).duration) local -= steps.get(index++).duration;
        Step step = steps.get(index);
        if (index != current) {
            current = index;
            animation = step.animation.isEmpty() ? null : AnimationManager.byKey(step.animation);
            if (animation != null) {
                model.getAnimator().getPlayerFor(null).setPlayAnimation(animation);
            } else { model.getAnimator().getPlayerFor(null).setPlayAnimation(Animations.EMPTY_ANIMATION); model.setCollider(null); }
        }
        if (animation != null) {
            float t = (float)Math.max(0, Math.min(animation.get().getTotalTime() - 0.001, local * step.speed));
            model.getAnimator().getPlayerFor(null).setElapsedTime(t);
            model.sampleAnimation = animation.get(); model.sampleTime = t;
            if (animation.get() instanceof AttackAnimation attack) {
                var phase = attack.getPhaseByTime(t);
                model.setAttackTimeBegin(phase.preDelay); model.setAttackTimeEnd(phase.contact);
                if (phase.colliders.length > 0) model.setCollider(phase.colliders[0].getSecond(), phase.colliders[0].getFirst());
                else model.setCollider(null);
            } else model.setCollider(null);
        } else model.sampleAnimation = null;
    }

    int phaseIndex() {
        if (animation == null || !(animation.get() instanceof AttackAnimation attack)) return -1;
        return Arrays.asList(attack.phases).indexOf(attack.getPhaseByTime(model.sampleTime));
    }
    String phaseInfo() {
        if (animation == null || !(animation.get() instanceof AttackAnimation attack)) return tr("preview.no_phase");
        float t = model.getAnimator().getPlayerFor(null).getElapsedTime();
        var phase = attack.getPhaseByTime(t);
        int index = phaseIndex();
        return tr("preview.phase", index + 1, attack.phases.length, phase.preDelay, phase.contact);
    }

    void render(GuiGraphics g, int mx, int my, float partial) {
        model.render(g, mx, my, 0);
        if (model.renderFailure != null) throw model.renderFailure;
    }
    @Override public void close() { model.onDestroy(); }
}
