package top.bincnpcef.mixin.impl;

import net.minecraft.world.entity.Entity;
import noppes.npcs.entity.EntityNPCInterface;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import top.bincnpcef.common.NpcCombatRuntime;
import yesman.epicfight.api.event.impl.VanillaEntityEventHooks;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;

import java.util.Optional;

/** Maintain equipment modifiers while combat consumers see an inactive patch. AI stays gated. */
@Mixin(value = VanillaEntityEventHooks.class, remap = false)
public class MixinNpcCombatEquipment {
    @Redirect(method = "onEquipmentChanged", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/EpicFightCapabilities;getEntityPatch(Lnet/minecraft/world/entity/Entity;Ljava/lang/Class;)Lyesman/epicfight/world/capabilities/entitypatch/EntityPatch;"))
    private static <T extends EntityPatch<?>> T cnpcef$equipmentPatch(Entity entity, Class<T> type) {
        if (NpcCombatRuntime.external(entity)) {
            var patch = NpcCombatRuntime.rawPatch((EntityNPCInterface) entity);
            return type.isInstance(patch) ? type.cast(patch) : null;
        }
        return EpicFightCapabilities.getEntityPatch(entity, type);
    }

    @Redirect(method = "onEquipmentChanged", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/EpicFightCapabilities;getUnparameterizedEntityPatch(Lnet/minecraft/world/entity/Entity;Ljava/lang/Class;)Ljava/util/Optional;"))
    private static <T extends EntityPatch<?>> Optional<T> cnpcef$armorPatch(Entity entity, Class<T> type) {
        return Optional.ofNullable(cnpcef$equipmentPatch(entity, type));
    }
}
