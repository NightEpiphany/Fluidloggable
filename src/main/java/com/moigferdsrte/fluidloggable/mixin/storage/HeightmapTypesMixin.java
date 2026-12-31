package com.moigferdsrte.fluidloggable.mixin.storage;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.moigferdsrte.fluidloggable.block.FluidloggedBlockStateSupport;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Heightmap.Types.class)
public abstract class HeightmapTypesMixin {
	// Both motion-blocking predicates have only a block state, no position for an exact lookup.
	@ModifyExpressionValue(
			method = {"lambda$static$0", "lambda$static$1"},
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;isEmpty()Z")
	)
	private static boolean fluidloggable$countStoredFluids(final boolean empty, final BlockState input) {
		return empty && !FluidloggedBlockStateSupport.hasFluid(input);
	}
}
