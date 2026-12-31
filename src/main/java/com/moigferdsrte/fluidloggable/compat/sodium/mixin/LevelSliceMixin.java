package com.moigferdsrte.fluidloggable.compat.sodium.mixin;

import com.moigferdsrte.fluidloggable.compat.sodium.extension.SodiumClonedChunkSectionExtension;
import it.unimi.dsi.fastutil.shorts.Short2ObjectMap;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.caffeinemc.mods.sodium.client.world.cloned.ChunkRenderContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.LevelSlice")
public class LevelSliceMixin {
	@Shadow
	private int originBlockX;

	@Shadow
	private int originBlockY;

	@Shadow
	private int originBlockZ;

	@Shadow
	private BoundingBox volume;

	@Unique
	private Short2ObjectMap<FluidState>[] fluidloggable$sections;

	@Inject(method = "copyData", at = @At("RETURN"))
	@SuppressWarnings("unchecked")
	private void fluidloggable$copyStoredFluids(final ChunkRenderContext context, final CallbackInfo ci) {
		final var sections = context.getSections();
		if (this.fluidloggable$sections == null || this.fluidloggable$sections.length != sections.length) {
			this.fluidloggable$sections = new Short2ObjectMap[sections.length];
		}
		// Cloned sections already hold isolated snapshots, safe to share across meshing tasks.
		for (int i = 0; i < sections.length; i++) {
			final Object section = sections[i];
			this.fluidloggable$sections[i] = section instanceof SodiumClonedChunkSectionExtension extension
					? extension.fluidloggable$getFluidStates() : null;
		}
	}

	@Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
	private void fluidloggable$getStoredFluidState(final BlockPos pos, final CallbackInfoReturnable<FluidState> cir) {
		if (this.fluidloggable$sections == null || !this.volume.isInside(pos)) {
			return;
		}

		int relBlockX = pos.getX() - this.originBlockX;
		int relBlockY = pos.getY() - this.originBlockY;
		int relBlockZ = pos.getZ() - this.originBlockZ;
		final int index = LevelSlice.getLocalSectionIndex(relBlockX >> 4, relBlockY >> 4, relBlockZ >> 4);
		final var fluids = this.fluidloggable$sections[index];
		if (fluids == null) {
			return;
		}
		final short key = (short) ((relBlockX & 15) << 8 | (relBlockY & 15) << 4 | (relBlockZ & 15));
		final FluidState fluid = fluids.get(key);
		if (!fluid.isEmpty()) {
			cir.setReturnValue(fluid);
		}
	}
}
