package top.bincnpcef;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Reads installed dependency bytecode without initializing Minecraft or launching a game. */
class CombatDependencyContractTest {
    private static final String EF = "yesman/epicfight/";

    private static ClassNode read(String name) throws IOException {
        var node = new ClassNode();
        try (var stream = CombatDependencyContractTest.class.getClassLoader().getResourceAsStream(name + ".class")) {
            assertNotNull(stream, name);
            new ClassReader(stream).accept(node, 0);
        }
        return node;
    }

    private static MethodNode method(String owner, String name, String descriptor) throws IOException {
        return read(owner).methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(descriptor))
                .findFirst().orElseThrow(() -> new AssertionError(owner + "." + name + descriptor));
    }

    private static List<MethodInsnNode> calls(MethodNode method, String owner, String name) {
        return java.util.Arrays.stream(method.instructions.toArray())
                .filter(i -> i instanceof MethodInsnNode m && m.owner.equals(owner) && m.name.equals(name))
                .map(i -> (MethodInsnNode) i).toList();
    }

    private static AbstractInsnNode previous(AbstractInsnNode insn) {
        do { insn = insn.getPrevious(); } while (insn.getOpcode() < 0);
        return insn;
    }

    @Test
    void damageOrdinalsSeparateVictimAndAttackerAndKeepTargetCalculator() throws Exception {
        var pre = method(EF + "api/event/impl/VanillaEntityEventHooks", "onCalculateDamagePre",
                "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;FLjava/util/function/Consumer;)V");
        var lookups = calls(pre, EF + "world/capabilities/EpicFightCapabilities", "getEntityPatch");
        var victim = (VarInsnNode) previous(previous(lookups.get(0)));
        var attacker = (VarInsnNode) previous(previous(lookups.get(1)));
        assertEquals(0, victim.var, "First lookup must remain the victim argument");
        assertEquals(5, attacker.var, "Second lookup must be the causing-entity local");
        var firstStore = java.util.Arrays.stream(pre.instructions.toArray())
                .filter(i -> i.getOpcode() == Opcodes.ASTORE).map(i -> (VarInsnNode) i).findFirst().orElseThrow();
        assertEquals(4, firstStore.var, "External-source ModifyVariable targets the EP source local");
        assertEquals(1, calls(pre, EF + "api/utils/math/ValueModifier$ResultCalculator", "getResult").size(),
                "Ordinary source path must still apply the victim's damage calculator");
    }

    @Test
    void lifecycleAndAiGatesMatchRealMethodsAndFields() throws Exception {
        method(EF + "world/capabilities/provider/AttachmentEntityPatchProvider", "getCapability",
                "()Lyesman/epicfight/world/capabilities/entitypatch/EntityPatch;");
        var living = EF + "world/capabilities/entitypatch/LivingEntityPatch";
        method(living, "initAnimator", "(Lyesman/epicfight/api/animation/Animator;)V");
        var construct = method(living, "onConstructed", "(Lnet/minecraft/world/entity/LivingEntity;)V");
        assertEquals(1, calls(construct, EF + "api/animation/Animator", "postInit").size());
        method(living, "preTick", "()V");
        method(living, "overrideRender", "()Z");
        method(living, "getModifiedBaseDamage", "(F)F");
        for (String patch : new String[]{"HumanoidMobPatch", "CustomHumanoidMobPatch"}) {
            method(EF + "world/capabilities/entitypatch/" + patch, "setAIAsInfantry", "(Z)V");
        }
        method(EF + "world/capabilities/entitypatch/HumanoidMobPatch", "setAIAsMounted", "(Lnet/minecraft/world/entity/Entity;)V");
        method(EF + "world/capabilities/entitypatch/CustomMobPatch", "initAI", "()V");
        assertTrue(read(EF + "world/capabilities/entitypatch/HurtableEntityPatch").fields.stream()
                .anyMatch(f -> f.name.equals("cancelKnockback") && f.desc.equals("Z")));
        assertTrue(read("net/minecraft/world/entity/ai/Brain").fields.stream()
                .anyMatch(f -> f.name.equals("availableBehaviorsByPriority") && f.desc.equals("Ljava/util/Map;")));
    }

    @Test
    void animationPacketsAndWorldRenderingUseGatedCapabilityLookup() throws Exception {
        var handlers = read(EF + "network/EpicFightClientBoundPayloadHandler");
        var controls = handlers.methods.stream().filter(m -> m.name.equals("handleAnimatorControl")).toList();
        assertFalse(controls.isEmpty());
        assertTrue(controls.stream().anyMatch(m -> !calls(m, EF + "world/capabilities/EpicFightCapabilities",
                "getUnparameterizedEntityPatch").isEmpty()));
        var renderer = read(EF + "client/events/engine/RenderEngine");
        assertTrue(renderer.methods.stream().filter(m -> m.name.equals("epicfight$renderLivingPre"))
                .anyMatch(m -> !calls(m, EF + "world/capabilities/EpicFightCapabilities", "getEntityPatch").isEmpty()));
    }

    @Test
    void publicApiDescriptorsDoNotExposeEfOrClientTypes() throws Exception {
        var api = read("top/bincnpcef/api/NpcCombatApi");
        var methods = api.methods.stream().filter(m -> (m.access & Opcodes.ACC_PUBLIC) != 0).toList();
        assertEquals(4, methods.size());
        for (var m : methods) {
            assertFalse(m.desc.contains("yesman/") || m.desc.contains("net/minecraft/client/"));
            assertFalse(m.desc.contains("top/bincnpcef/common/"));
        }
    }

    @Test
    void combatApiAndCommonMixinsHaveNoDirectClientClassDependencies() throws Exception {
        var classes = new ArrayList<>(List.of("api/NpcCombatApi", "api/CombatStatus", "api/ControlResult",
                "common/NpcCombatRuntime", "common/NpcCombatState", "common/NpcCombatRuntime$PatchControl",
                "common/NpcCombatState$Holder", "common/NpcDeathRecovery", "common/CnpcBranchPatchProvider",
                "common/NpcPatchReloadListener", "common/network/NetworkHandler", "common/network/SPCombatStatus"));
        var config = com.google.gson.JsonParser.parseString(
                Files.readString(Path.of("src/main/resources/cnpcef.mixins.json"))).getAsJsonObject();
        for (String side : List.of("mixins", "server")) {
            for (var mixin : config.getAsJsonArray(side)) classes.add("mixin/" + mixin.getAsString().replace('.', '/'));
        }
        for (String name : classes) {
            // Inspect descriptors, instructions, annotations and lambda handles, not just imports.
            read("top/bincnpcef/" + name).accept(new ClassRemapper(new ClassNode(), new Remapper() {
                @Override
                public String map(String referencedClass) {
                    assertFalse(referencedClass.contains("/client/")
                                    || referencedClass.startsWith("com/mojang/blaze3d/")
                                    || referencedClass.startsWith("org/lwjgl/"),
                            () -> name + " directly references client class " + referencedClass);
                    return referencedClass;
                }
            }));
        }
    }

    @Test
    void statusChannelOnlyReceivesOnClientMainThread() throws Exception {
        var registration = method("top/bincnpcef/common/network/NetworkHandler", "register",
                "(Lnet/neoforged/neoforge/network/event/RegisterPayloadHandlersEvent;)V");
        String registrar = "net/neoforged/neoforge/network/registration/PayloadRegistrar";
        assertFalse(calls(registration, registrar, "playToClient").isEmpty());
        // Any serverbound/bidirectional registration or thread override requires a fresh audit.
        for (var instruction : registration.instructions) {
            if (instruction instanceof MethodInsnNode call && call.owner.equals(registrar)) {
                assertEquals("playToClient", call.name);
            }
        }
        var constructor = method(registrar, "<init>", "(Ljava/lang/String;)V");
        assertTrue(java.util.Arrays.stream(constructor.instructions.toArray()).anyMatch(i ->
                i instanceof FieldInsnNode f && f.owner.equals("net/neoforged/neoforge/network/registration/HandlerThread")
                        && f.name.equals("MAIN")));
        var clientbound = read(registrar).methods.stream().filter(m -> m.name.equals("playToClient")).findFirst().orElseThrow();
        assertTrue(java.util.Arrays.stream(clientbound.instructions.toArray()).anyMatch(i ->
                i instanceof FieldInsnNode f && f.owner.equals("net/minecraft/network/protocol/PacketFlow")
                        && f.name.equals("CLIENTBOUND")));
        var dispatch = read("net/neoforged/neoforge/network/handling/MainThreadPayloadHandler").methods.stream()
                .filter(m -> m.name.equals("handle")).findFirst().orElseThrow();
        assertEquals(1, calls(dispatch, "net/neoforged/neoforge/network/handling/IPayloadContext", "enqueueWork").size());
    }
}
