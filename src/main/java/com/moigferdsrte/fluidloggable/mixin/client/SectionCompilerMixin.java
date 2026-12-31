package com.moigferdsrte.fluidloggable.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import com.moigferdsrte.fluidloggable.block.FluidloggedBlockStateSupport;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SectionCompiler.class)
public abstract class SectionCompilerMixin {
	@Redirect(
		method = "compile",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getFluidState()Lnet/minecraft/world/level/material/FluidState;")
	)
	private FluidState fluidloggable$useRegionFluidState(
		final BlockState blockState,
		@Local(argsOnly = true, name = "region") final RenderSectionRegion region,
		@Local(name = "pos") final BlockPos pos
	) {
		return FluidloggedBlockStateSupport.hasFluid(blockState) ? region.getFluidState(pos) : blockState.getFluidState();
	}
}
