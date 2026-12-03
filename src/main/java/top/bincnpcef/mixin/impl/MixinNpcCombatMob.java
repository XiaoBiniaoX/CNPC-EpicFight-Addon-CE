package top.bincnpcef.mixin.impl;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import noppes.npcs.entity.EntityNPCInterface;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.bincnpcef.common.NpcCombatRuntime;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.world.capabilities.entitypatch.MobPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.entity.ai.goal.AnimatedAttackGoal;
import yesman.epicfight.world.entity.ai.goal.TargetChasingGoal;

import java.util.Set;

@Mixin(value = MobPatch.class, remap = false)
public class MixinNpcCombatMob {
    @Inject(method = "selectGoalToRemove", at = @At("HEAD"), cancellable = true)
    private void cnpcef$keepNativeGoals(Set<Goal> goals, CallbackInfo ci) {
        if (((MobPatch<?>) (Object) this).getOriginal() instanceof EntityNPCInterface npc) {
            npc.goalSelector.getAvailableGoals().stream().map(g -> g.getGoal())
                    .filter(g -> g instanceof AnimatedAttackGoal<?> || g instanceof TargetChasingGoal).forEach(goals::add);
            ci.cancel();
        }
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void cnpcef$stopPendingAttack(EpicFightDamageSource source, Entity target, InteractionHand hand,
                                          CallbackInfoReturnable<AttackResult> cir) {
        if (NpcCombatRuntime.blockAI(((MobPatch<?>) (Object) this).getOriginal())) {
            cir.setReturnValue(AttackResult.missed(0.0F));
        }
    }
}
