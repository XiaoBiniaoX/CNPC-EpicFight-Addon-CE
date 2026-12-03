package com.goodbird.cnpcefaddon.common.patch;

import com.goodbird.cnpcefaddon.common.NpcBowDrawFlow;
import com.goodbird.cnpcefaddon.common.RangedMotionResolver;
import com.goodbird.cnpcefaddon.common.provider.AdvNpcPatchProvider;
import com.nameless.indestructible.world.capability.AdvancedCustomHumanoidMobPatch;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import noppes.npcs.entity.EntityNPCInterface;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.api.animation.LivingMotion;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.main.EpicFightSharedConstants;
import yesman.epicfight.world.capabilities.entitypatch.Faction;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.Style;
import yesman.epicfight.world.entity.ai.goal.CombatBehaviors;

import java.util.Map;

public class AdvNpcPatch<T extends PathfinderMob> extends AdvancedCustomHumanoidMobPatch<T> implements INpcPatch {
    private static final Logger LOGGER = LoggerFactory.getLogger(AdvNpcPatch.class);
    AdvNpcPatchProvider provider;
    private boolean entityDataDefined;

    public AdvNpcPatch(Faction faction, AdvNpcPatchProvider provider) {
        super(faction, provider);
        this.provider = provider;
    }

    public void onConstructed(T entityIn) {
        this.original = entityIn;
        this.armature = provider.armature.deepCopy();
        this.animator = EpicFightSharedConstants.getAnimator(this);
        this.initAnimator(animator);
        animator.postInit();
        if (!this.entityDataDefined) {
            try {
                this.capabilityState.entityConstructed();
                this.entityDataDefined = true;
            } catch (IllegalArgumentException e) {
                if (e.getMessage() == null || !e.getMessage().contains("Duplicate id")) {
                    throw e;
                }
                this.entityDataDefined = true;
            }
        }
        // Rebinding reuses SynchedEntityData, but the new patch still needs its own managers.
        if (getEventManager() == null) setupEventManger();
        if (hasBossBar() && getServerBossInfo() == null) {
            setupServerBossInfo(new com.nameless.indestructible.server.AdvancedBossInfo(entityIn));
        }
    }

    @Override
    public void refreshCombatAI() {
        this.initAI();
    }

    @Override
    protected void initAI() {
        if (!isFightMode() || !original.isAlive()) return;
        super.initAI();
    }

    @Override
    public void setAIAsInfantry(boolean ranged) {
        if (!isFightMode() || !original.isAlive()) return;
        super.setAIAsInfantry(ranged);
    }

    @Override
    public void stopCombat() {
        setBlocking(false);
        setAttackSpeed(1.0F);
        setDamageSourceModifier(null);
        getEventManager().initActiveEvent();
        capabilityState.counterMotion = null;
        capabilityState.currentGuardMotion = null;
        capabilityState.specificGuardMotion = null;
        capabilityState.stun_immunity_time = 0;
        capabilityState.neutralized = false;
        capabilityState.strafingTime = 0;
        capabilityState.inactionTime = 0;
        capabilityState.interrupted = false;
        capabilityState.isParried = false;
        if (!isLogicalClient() && getServerBossInfo() != null) getServerBossInfo().removeAllPlayers();
    }

    @Override
    public Object getPatchProviderIdentity() {
        return this.provider;
    }

    /**
     * Clears a bow draw or crossbow charge left over from a previous session.
     * <p>
     * The {@code Charged} tag lives on the held ItemStack and therefore survives saving and
     * reloading the world, while the transient use-item state does not. An NPC saved
     * mid-draw came back with a charged crossbow but no active goal, which
     * {@link com.goodbird.cnpcefaddon.common.NpcBowDrawFlow} then read as "already
     * charged" -- so it stopped using the item, immediately saw an uncharged weapon on the
     * next fire, and looped without ever shooting.
     */
    @Override
    public void onJoinWorld(T entityIn, EntityJoinLevelEvent event) {
        super.onJoinWorld(entityIn, event);

        if (isFightMode() && entityIn instanceof EntityNPCInterface npc) {
            NpcBowDrawFlow.reset(npc);
        }
    }

    /**
     * Resolves the combat behaviour set for the item currently in the main hand.
     * <p>
     * Style fallback stays inside the matched weapon category. Epic Fight's
     * {@code styleProvider} hands non-player entities {@code ONE_HAND} or
     * {@code TWO_HAND} and never {@code COMMON}, so a datapack that declares only
     * {@code common} would otherwise miss; walking the styles of the same category
     * covers that. Crossing into a different category is never done -- it used to hand
     * the NPC an unrelated moveset (fist punches while holding a sword).
     */
    @Override
    protected CombatBehaviors.Builder<HumanoidMobPatch<?>> getHoldingItemWeaponMotionBuilder() {
        if (this.weaponAttackMotions == null || this.weaponAttackMotions.isEmpty()) {
            return super.getHoldingItemWeaponMotionBuilder();
        }

        CapabilityItem itemCap = this.getHoldingItemCapability(InteractionHand.MAIN_HAND);
        boolean armed = itemCap != null && !itemCap.isEmpty();

        ItemStack mainHand = this.getOriginal().getItemInHand(InteractionHand.MAIN_HAND);

        Map<Style, CombatBehaviors.Builder<HumanoidMobPatch<?>>> byStyle = armed
                ? this.weaponAttackMotions.get(itemCap.getWeaponCategory())
                : this.weaponAttackMotions.get(CapabilityItem.WeaponCategories.FIST);

        if (byStyle == null || byStyle.isEmpty()) {
            if (this.weaponAttackMotions.size() == 1) {
                // Legacy single-category datapack: that one entry is the catch-all.
                byStyle = this.weaponAttackMotions.values().iterator().next();
            } else {
                return super.getHoldingItemWeaponMotionBuilder();
            }
        }

        if (armed) {
            Style style = itemCap.getStyle(this);
            CombatBehaviors.Builder<HumanoidMobPatch<?>> exact = byStyle.get(style);

            if (exact != null) {
                return exact;
            }
        }

        for (Style fallback : new Style[]{CapabilityItem.Styles.COMMON,
                                          CapabilityItem.Styles.TWO_HAND,
                                          CapabilityItem.Styles.ONE_HAND}) {
            CombatBehaviors.Builder<HumanoidMobPatch<?>> builder = byStyle.get(fallback);

            if (builder != null) {
                return builder;
            }
        }

        return byStyle.values().iterator().next();
    }

    public OpenMatrix4f getModelMatrix(float partialTicks) {
        EntityNPCInterface npc = (EntityNPCInterface) original;
        float scale = (npc.display != null) ? npc.display.getSize() / 5f : 1f;
        return super.getModelMatrix(partialTicks).scale(scale, scale, scale);
    }

    /**
     * Adds bow / crossbow aim and reload poses on top of the inherited motion logic.
     * Custom NPCs fires without going through item usage, so Epic Fight's own
     * {@code isUsingItem()} checks never trigger for an NPC. See {@link RangedMotionResolver}.
     */
    @Override
    public void updateMotion(boolean considerInaction) {
        // 必须在 super 之前：清掉已落地却残留的向下速度，
        // 否则 MobPatch:105 的 deltaY < -0.55 恒真，永远判 FALL 而走不到行走判定。
        com.goodbird.cnpcefaddon.common.GroundedFallFix.clearStaleFallVelocity(this);

        super.updateMotion(considerInaction);

        LivingMotion ranged = RangedMotionResolver.resolve(this);

        if (ranged != null) {
            this.currentCompositeMotion = ranged;
        }
    }
}
