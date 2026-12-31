package com.moigferdsrte.fluidloggable.mixin.storage;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.moigferdsrte.fluidloggable.block.FluidloggedBlockStateSupport;
import com.moigferdsrte.fluidloggable.extension.LevelChunkSectionExtension;
import com.moigferdsrte.fluidloggable.extension.LightEngineExtension;
import com.moigferdsrte.fluidloggable.flowing.WorldFluidSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.lighting.BlockLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockLightEngine.class)
public abstract class BlockLightEngineMixin {
	@ModifyExpressionValue(
			method = "getEmission",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getLightEmission()I")
	)
	private int fluidloggable$getStoredFluidEmission(final int emission, final long blockNode, final BlockState state) {
		// Lava is already handled by BlockStateBaseMixin. Only modded fluids need a position lookup.
		if (!FluidloggedBlockStateSupport.isFluidlogged(state)) {
			return emission;
		}
		final BlockPos pos = BlockPos.of(blockNode);
		final LightChunk chunk = ((LightEngineExtension) (Object) this).fluidloggable$getChunkForLighting(pos);
		return chunk == null ? emission : Math.max(emission, WorldFluidSupport.lightEmission(chunk.getFluidState(pos)));
	}

	@Inject(method = "propagateLightSources", at = @At("TAIL"))
	private void fluidloggable$relightStoredFluids(final ChunkPos pos, final CallbackInfo ci, @Local final LightChunk chunk) {
		// Vanilla's initial scan only sees BlockState light. Recheck luminous entries on a full relight.
		if (!(chunk instanceof ChunkAccess access)) {
			return;
		}
		final var sections = access.getSections();
		for (int i = 0; i < sections.length; i++) {
			final var fluids = ((LevelChunkSectionExtension) sections[i]).fluidloggable$copyFluidStates();
			for (final var entry : fluids.short2ObjectEntrySet()) {
				final var fluid = entry.getValue();
				if (!WorldFluidSupport.isVanillaFluid(fluid.getType()) && WorldFluidSupport.lightEmission(fluid) > 0) {
					final int key = entry.getShortKey();
					((BlockLightEngine) (Object) this).checkBlock(new BlockPos(
							(pos.x() << 4) + (key >> 8 & 15),
							(access.getSectionYFromSectionIndex(i) << 4) + (key >> 4 & 15),
							(pos.z() << 4) + (key & 15)));
				}
			}
		}
	}
}
