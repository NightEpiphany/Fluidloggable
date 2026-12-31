package com.moigferdsrte.fluidloggable.mixin.storage;

import com.llamalad7.mixinextras.sugar.Local;
import com.moigferdsrte.fluidloggable.block.FluidloggedBlockStateSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
	@Redirect(
		method = "tickChunk",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getFluidState()Lnet/minecraft/world/level/material/FluidState;")
	)
	private FluidState fluidloggable$randomTickFluid(final BlockState state, @Local(name = "pos") final BlockPos pos) {
		return FluidloggedBlockStateSupport.hasFluid(state) ? ((ServerLevel)(Object)this).getFluidState(pos) : state.getFluidState();
	}

	@Redirect(
		method = "tickFluid",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getFluidState()Lnet/minecraft/world/level/material/FluidState;")
	)
	private FluidState fluidloggable$tickStoredFluidState(final BlockState blockState, final BlockPos pos, final Fluid type) {
		return FluidloggedBlockStateSupport.hasFluid(blockState) ? ((ServerLevel)(Object)this).getFluidState(pos) : blockState.getFluidState();
	}
}
