package top.bincnpcef.mixin.impl;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ProjectileWeaponItem;
import noppes.npcs.entity.EntityNPCInterface;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.nbt.CompoundTag;
import top.bincnpcef.api.IDataDisplay;
import top.bincnpcef.api.IDataMeleeAttackDesire;
import top.bincnpcef.common.NpcCombatParameters;
import top.bincnpcef.common.NpcDeathRecovery;
import top.bincnpcef.common.AddonConfig;
import top.bincnpcef.common.NpcDamageSourceConverter;
import top.bincnpcef.api.CombatStatus;
import top.bincnpcef.common.NpcCombatRuntime;
import top.bincnpcef.common.NpcCombatState;
import net.minecraft.resources.ResourceLocation;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/**
 * CNPC 实体 Mixin：注册 EF 战斗 AI + 触发武器站姿 + 伤害源转换。
 *
 * <p>在 {@code addRegularEntries} 末尾注入：
 * <ol>
 *   <li>调用 {@link HumanoidMobPatch#setAIAsInfantry}，注册 EF 的 AnimatedAttackGoal。</li>
 *   <li>调用 {@link HumanoidMobPatch#modifyLivingMotionByCurrentItem}，根据当前主手武器
 *       注册对应的 idle/walk/chase 动画。</li>
 * </ol>
 *
 * <p>在 {@code doHurtTarget} 中把 {@code hurt()} 的第一个参数（DamageSource）从 CNPC
 * 的原始源转换为 {@link yesman.epicfight.world.damagesource.EpicFightDamageSource}。
 * 这是问题1/2 的根因修复：玩家受害者的 {@code Player.hurt} 是覆写方法，绕过
 * {@code MixinLivingEntityHurt} 对 {@code LivingEntity.hurt} 的注入，必须在上游调用点转换。
 */
@Mixin(value = EntityNPCInterface.class)
public abstract class MixinEntityNpcInterface implements NpcCombatState.Holder {
    private static final Logger LOGGER = LoggerFactory.getLogger("CNPC-EF-Addon");
    @Unique private NpcDeathRecovery cnpcef$deathRecovery;
    @Unique private final NpcCombatState cnpcef$combatState = new NpcCombatState();
    @Unique private boolean cnpcef$rebuildAfterSpawn;

    @Override
    public NpcCombatState cnpcef$combatState() { return cnpcef$combatState; }

    @Inject(method = "writeSpawnData()Lnet/minecraft/nbt/CompoundTag;", at = @At("RETURN"), remap = false)
    private void cnpcef$writeCombatParameters(CallbackInfoReturnable<CompoundTag> cir) {
        cir.getReturnValue().putFloat(NpcCombatParameters.DESIRE_KEY,
                NpcCombatParameters.desire((EntityNPCInterface) (Object) this));
        CombatStatus status = NpcCombatRuntime.status((EntityNPCInterface) (Object) this);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("configured", status.configured());
        tag.putBoolean("ready", status.ready());
        if (status.externalController() != null) tag.putString("controller", status.externalController().toString());
        cir.getReturnValue().put("cnpcefCombat", tag);
    }

    @Inject(method = "readSpawnData(Lnet/minecraft/nbt/CompoundTag;)V", at = @At("HEAD"), remap = false)
    private void cnpcef$readControlBeforeModel(CompoundTag tag, CallbackInfo ci) {
        EntityNPCInterface npc = (EntityNPCInterface) (Object) this;
        if (!npc.level().isClientSide() || !tag.contains("cnpcefCombat")) return;
        CompoundTag control = tag.getCompound("cnpcefCombat");
        ResourceLocation owner = control.contains("controller") ? ResourceLocation.parse(control.getString("controller")) : null;
        cnpcef$rebuildAfterSpawn = !java.util.Objects.equals(cnpcef$combatState.controller, owner);
        NpcCombatRuntime.receive(npc, new CombatStatus(control.getBoolean("configured"), control.getBoolean("ready"), owner), false);
    }

    @Inject(method = "readSpawnData(Lnet/minecraft/nbt/CompoundTag;)V", at = @At("TAIL"), remap = false)
    private void cnpcef$readCombatParameters(CompoundTag tag, CallbackInfo ci) {
        EntityNPCInterface npc = (EntityNPCInterface) (Object) this;
        ((IDataMeleeAttackDesire) npc.stats.melee).cnpcef$setAttackDesire(
                NpcCombatParameters.read(tag, NpcCombatParameters.DESIRE_KEY, NpcCombatParameters.DEFAULT_DESIRE));
        if (cnpcef$rebuildAfterSpawn) {
            cnpcef$rebuildAfterSpawn = false;
            ((IDataDisplay) npc.display).cnpcef$rebuildCombatPatch();
        }
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void cnpcef$beforeTick(CallbackInfo ci) {
        EntityNPCInterface npc = (EntityNPCInterface) (Object) this;
        if (npc.display != null) ((IDataDisplay) npc.display).cnpcef$refreshModelCap();
        if (!npc.level().isClientSide()) {
            if (cnpcef$deathRecovery == null) cnpcef$deathRecovery = new NpcDeathRecovery();
            cnpcef$deathRecovery.beforeTick(npc);
        }
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void cnpcef$afterTick(CallbackInfo ci) {
        if (cnpcef$deathRecovery != null) cnpcef$deathRecovery.afterTick((EntityNPCInterface) (Object) this);
        NpcCombatRuntime.sync((EntityNPCInterface) (Object) this);
    }

    @Inject(method = "addRegularEntries", at = @At("TAIL"), remap = false)
    private void cnpcef$setEFCombatAI(CallbackInfo ci) {
        EntityNPCInterface self = (EntityNPCInterface) (Object) this;
        if (self.level().isClientSide()) {
            return;
        }
        LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(self, LivingEntityPatch.class);
        if (patch instanceof HumanoidMobPatch<?> humanoidMobPatch) {
            boolean holdingRangedWeapon = self.getMainHandItem().getItem() instanceof ProjectileWeaponItem;
            try {
                humanoidMobPatch.setAIAsInfantry(holdingRangedWeapon);
            } catch (Exception e) {
                LOGGER.error("addRegularEntries: setAIAsInfantry failed for NPC {} (patch={}, ranged={})",
                    self.getName().getString(), patch.getClass().getName(), holdingRangedWeapon, e);
            }
            try {
                humanoidMobPatch.modifyLivingMotionByCurrentItem(true);
            } catch (Exception e) {
                LOGGER.error("addRegularEntries: modifyLivingMotionByCurrentItem failed for NPC {}", self.getName().getString(), e);
            }
            if (AddonConfig.ATTACK_DIAGNOSTICS.get()) LOGGER.info("addRegularEntries: EF AI registered for NPC {} (patch={}, ranged={})",
                    self.getName().getString(), patch.getClass().getName(), holdingRangedWeapon);
        } else if (patch instanceof yesman.epicfight.world.capabilities.entitypatch.CustomMobPatch<?>) {
            ((IMobCombatAI) patch).cnpcef$initAI();
        } else if (AddonConfig.ATTACK_DIAGNOSTICS.get()) {
            LOGGER.warn("addRegularEntries: NPC {} has no HumanoidMobPatch (patch={})",
                self.getName().getString(), patch == null ? "null" : patch.getClass().getName());
        }
    }

    /**
     * 根因修复（问题1/2）：CNPC 的 {@code doHurtTarget} 内联构造
     * {@code new DamageSource(NpcDamageSource.NPC, this)} 作为 {@code hurt()} 第一参数，
     * 这里在调用点将其替换为 EpicFightDamageSource，使玩家受害者能正确进入
     * EF 的僵直处理链（impact、stun、armor penetration）。
     */
    @ModifyArg(method = "doHurtTarget",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"),
        index = 0)
    private DamageSource cnpcef$convertToEpicFightSource(DamageSource source) {
        Entity self = (Entity) (Object) this;
        return NpcDamageSourceConverter.convertMobAttack(self, source);
    }
}
