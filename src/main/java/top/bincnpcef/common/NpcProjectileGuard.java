package top.bincnpcef.common;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import noppes.npcs.entity.EntityNPCInterface;
import noppes.npcs.entity.EntityProjectile;
import yesman.epicfight.world.damagesource.EpicFightDamageTypeTags;

/**
 * 让玩家的史诗战斗格挡可以挡下 CNPC 发射的弹射物。
 *
 * <p>根因：{@code GuardSkill.isBlockableSource} 硬性排除 {@code DamageTypeTags.IS_PROJECTILE}，
 * {@code ImpactGuardSkill} 的覆盖实现同样只在 advanced 分支放行，因此玩家的格挡技能对任何
 * 弹射物都直接返回不可格挡。本类只放宽「发射者是 CNPC」这一种情况，其余判定保持 EF 原样。
 *
 * <p>识别方式：CNPC 自己的投掷物是 {@link EntityProjectile}（物品栏里放箭也走这个类，
 * {@code isArrow()} 只影响渲染与插箭表现）；原版弓/弩射出的真箭及其它原版弹射物则通过
 * {@link Projectile#getOwner()} 指回 NPC。两条链都覆盖。
 */
public final class NpcProjectileGuard {

    private NpcProjectileGuard() {
    }

    /**
     * 该伤害源是弹射物，且来自 CNPC，因此允许玩家的格挡处理它。
     *
     * <p>调用方只在 EF 原本拒绝该源时询问本方法。
     */
    public static boolean isNpcProjectile(DamageSource source) {
        if (!AddonConfig.PLAYER_GUARD_BLOCKS_NPC_PROJECTILES.get()) {
            return false;
        }

        if (!source.is(DamageTypeTags.IS_PROJECTILE)) {
            return false;
        }

        // 这些是 EF 自己的格挡硬边界，放宽弹射物也不能越过它们。
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || source.is(EpicFightDamageTypeTags.UNBLOCKALBE)
                || source.is(DamageTypeTags.BYPASSES_ARMOR)
                || source.is(DamageTypeTags.IS_EXPLOSION)
                || source.is(DamageTypes.MAGIC)
                || source.is(DamageTypeTags.IS_FIRE)) {
            return false;
        }

        return isFromNpc(source.getDirectEntity()) || isFromNpc(source.getEntity());
    }

    private static boolean isFromNpc(Entity entity) {
        if (entity instanceof EntityProjectile || entity instanceof EntityNPCInterface) {
            return true;
        }

        return entity instanceof Projectile projectile && projectile.getOwner() instanceof EntityNPCInterface;
    }
}
