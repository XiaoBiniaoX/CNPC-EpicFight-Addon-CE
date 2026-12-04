package com.goodbird.cnpcefaddon.client.workbench;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import yesman.epicfight.api.animation.*;
import yesman.epicfight.api.animation.types.*;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.animation.property.ClientAnimationProperties;
import yesman.epicfight.api.client.model.*;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.*;
import yesman.epicfight.client.gui.datapack.widgets.ModelPreviewer;
import yesman.epicfight.client.renderer.EpicFightShaders;
import yesman.epicfight.client.ClientEngine;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;

/** Debug overlays sample the native pose; they never query entities or apply damage. */
final class PreviewModel extends ModelPreviewer {
    static final double DEFAULT_ZOOM = -4.5;
    boolean skeleton, trails = true;
    StaticAnimation sampleAnimation;
    float sampleTime;
    AssetAccessor<? extends SkinnedMesh> targetMesh;
    Armature targetArmature;
    double targetDistance = 2;
    private double cameraZoom = DEFAULT_ZOOM;
    private float cameraPitch, cameraYaw = 180, cameraX, cameraY;
    RuntimeException renderFailure;
    private ItemPreviewPatch itemPatch;
    private ItemStack mainHand = ItemStack.EMPTY, offHand = ItemStack.EMPTY;
    boolean showWeapon = true;

    PreviewModel(int x, int y, int width, int height, AssetAccessor<? extends Armature> armature, AssetAccessor<? extends SkinnedMesh> mesh) {
        super(x, width, y, height, HorizontalSizing.LEFT_WIDTH, VerticalSizing.TOP_HEIGHT, armature, mesh);
    }

    void setEquipment(LivingEntity owner, ItemStack main, ItemStack off) {
        mainHand = main.copy(); offHand = off.copy();
        itemPatch = new ItemPreviewPatch(owner);
        // Keep ModelPreviewer's Item-only path disabled: it discards stack data and item renderers.
        setItemToRender(null);
    }

    private final class ItemPreviewPatch extends FakeEntityPatch {
        ItemPreviewPatch(LivingEntity owner) {
            super(PreviewModel.this.getAnimator().getEntityPatch().getArmature());
            original = owner;
            armature = PreviewModel.this.getAnimator().getEntityPatch().getArmature();
            initAnimator(PreviewModel.this.getAnimator());
            if (armature.hasJoint("Tool_R")) setParentJointOfHand(InteractionHand.MAIN_HAND, armature.searchJointByName("Tool_R"));
            if (armature.hasJoint("Tool_L")) setParentJointOfHand(InteractionHand.OFF_HAND, armature.searchJointByName("Tool_L"));
        }
        @Override public ItemStack getAdvancedHoldingItemStack(InteractionHand hand) { return hand == InteractionHand.MAIN_HAND ? mainHand : offHand; }
        @Override public CapabilityItem getHoldingItemCapability(InteractionHand hand) { return EpicFightCapabilities.getItemStackCapability(getAdvancedHoldingItemStack(hand)); }
        @Override public CapabilityItem getAdvancedHoldingItemCapability(InteractionHand hand) { return getHoldingItemCapability(hand); }
    }

    @Override public void setCameraTransform(double zoom, float pitch, float yaw, float x, float y) {
        cameraZoom = zoom; cameraPitch = pitch; cameraYaw = yaw; cameraX = x; cameraY = y;
        super.setCameraTransform(zoom, pitch, yaw, x, y);
    }
    JsonObject camera() {
        JsonObject state = new JsonObject(); state.addProperty("zoom", cameraZoom); state.addProperty("pitch", cameraPitch);
        state.addProperty("yaw", cameraYaw); state.addProperty("x", cameraX); state.addProperty("y", cameraY); return state;
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        return button == 2 ? isMouseOver(x, y) : super.mouseClicked(x, y, button);
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == 0) { cameraPitch = (float)Math.max(-30, Math.min(45, cameraPitch + dy * 2.5)); cameraYaw += (float)(dx * 2.5); }
        else if (button == 2) { cameraX += (float)(dx * 0.015 * -cameraZoom); cameraY -= (float)(dy * 0.015 * -cameraZoom); }
        else return false;
        setCameraTransform(cameraZoom, cameraPitch, cameraYaw, cameraX, cameraY); return true;
    }
    @Override public boolean mouseScrolled(double x, double y, double amount) {
        if (!isMouseOver(x, y)) return false;
        setCameraTransform(Math.max(-20, Math.min(-0.5, cameraZoom + amount * 0.5)), cameraPitch, cameraYaw, cameraX, cameraY); return true;
    }

    @Override protected void renderFigure(GuiGraphics g, Tesselator tessellator, BufferBuilder buffer, float partial) {
        PoseStack.Pose initialPose = g.pose().last();
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        try {
        // Follow horizontal root motion so long dashes stay inside this local viewport.
        Armature sampledRig = getAnimator().getEntityPatch().getArmature();
        OpenMatrix4f root = sampledRig.getBoundTransformFor(getAnimator().getPose(0), sampledRig.rootJoint);
        OpenMatrix4f rest = sampledRig.getBoundTransformFor(new Pose(), sampledRig.rootJoint);
        g.pose().pushPose(); g.pose().translate(rest.m30 - root.m30, 0, rest.m32 - root.m32);
        super.renderFigure(g, tessellator, buffer, partial);
        if (showWeapon && itemPatch != null) {
            var source = Minecraft.getInstance().renderBuffers().bufferSource();
            Armature rig = itemPatch.getArmature();
            OpenMatrix4f[] matrices = rig.getPoseAsTransformMatrix(getAnimator().getPose(0), false);
            for (InteractionHand hand : InteractionHand.values()) {
                ItemStack stack = itemPatch.getAdvancedHoldingItemStack(hand);
                if (stack.isEmpty() || !rig.hasJoint(hand == InteractionHand.MAIN_HAND ? "Tool_R" : "Tool_L")) continue;
                if (hand == InteractionHand.OFF_HAND && !itemPatch.isOffhandItemValid()) continue;
                ClientEngine.getInstance().renderEngine.getItemRenderer(stack).renderItemInHand(stack, itemPatch, hand, matrices, source, g.pose(), LightTexture.FULL_BRIGHT, 0);
            }
            source.endBatch();
        }
        if (targetMesh != null && targetArmature != null) {
            g.pose().pushPose(); g.pose().translate(targetDistance, 0, 0);
            targetMesh.get().initialize();
            RenderSystem.setShader(EpicFightShaders::getPositionColorNormalShader);
            buffer.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
            targetMesh.get().drawPosed(g.pose(), buffer, Mesh.DrawingFunction.POSITION_COLOR_NORMAL, -1, 0.45f, 0.52f, 0.55f, 1, -1,
                    targetArmature, targetArmature.getPoseAsTransformMatrix(new Pose(), false));
            BufferUploader.drawWithShader(buffer.end()); g.pose().popPose();
        }
        if (!skeleton && !trails) return;
        Armature rig = getAnimator().getEntityPatch().getArmature();
        Pose pose = getAnimator().getPose(0);
        RenderSystem.disableDepthTest(); RenderSystem.setShader(GameRenderer::getPositionColorShader);
        buffer.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        if (skeleton) for (Joint joint : rig.rootJoint.getAllJoints()) for (Joint child : joint.getSubJoints()) {
            OpenMatrix4f a = rig.getBoundTransformFor(pose, joint), b = rig.getBoundTransformFor(pose, child);
            vertex(buffer, g, a.m30, a.m31, a.m32, 200, 143, 254);
            vertex(buffer, g, b.m30, b.m31, b.m32, 200, 143, 254);
        }
        if (trails && sampleAnimation != null) {
            sampleAnimation.getProperty(ClientAnimationProperties.TRAIL_EFFECT).ifPresent(infos -> {
                for (var info : infos) {
                    if (info.joint() == null || !rig.hasJoint(info.joint()) || info.end() == null || !Float.isFinite(info.startTime()) || !Float.isFinite(info.endTime())) continue;
                    float begin = Math.max(info.startTime(), sampleTime - 0.25f), end = Math.min(info.endTime(), sampleTime);
                    if (end <= begin) continue;
                    Joint joint = rig.searchJointByName(info.joint()); Vec3 tip = info.end();
                    for (int i = 0; i < 16; i++) for (int side = 0; side < 2; side++) {
                        float time = begin + (end - begin) * (i + side) / 16;
                        OpenMatrix4f transform = rig.getBoundTransformFor(sampleAnimation.getRawPose(time), joint);
                        Vec4f point = OpenMatrix4f.transform(transform, new Vec4f((float)tip.x, (float)tip.y, (float)tip.z, 1), null);
                        vertex(buffer, g, point.x, point.y, point.z, 245, 216, 255);
                    }
                }
            });
        }
        BufferUploader.drawWithShader(buffer.end());
        } catch (RuntimeException e) {
            renderFailure = e;
            if (buffer.building()) buffer.discard();
        } finally {
            while (g.pose().last() != initialPose) g.pose().popPose();
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            RenderSystem.lineWidth(1); RenderSystem.enableCull();
        }
    }

    private static void vertex(BufferBuilder buffer, GuiGraphics g, float x, float y, float z, int r, int green, int b) {
        buffer.vertex(g.pose().last().pose(), x, y, z).color(r, green, b, 255).endVertex();
    }
}
