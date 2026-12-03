package top.bincnpcef.mixin.impl;

import net.minecraft.world.entity.ai.Brain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(Brain.class)
public interface IBrainCombatBehaviors {
    @Accessor("availableBehaviorsByPriority")
    Map<?, ?> cnpcef$getBehaviors();
}
