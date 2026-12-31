package com.moigferdsrte.fluidloggable.mixin.storage;

import com.moigferdsrte.fluidloggable.block.FluidloggedBlockStateSupport;
import com.moigferdsrte.fluidloggable.extension.LevelChunkExtension;
import com.moigferdsrte.fluidloggable.extension.LevelChunkSectionExtension;
import com.moigferdsrte.fluidloggable.flowing.FluidFlowUpdateSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin extends ChunkAccess implements LevelChunkExtension {
	@Shadow
	@Final
	private Level level;

	public LevelChunkMixin(
		final ChunkPos chunkPos,
		final UpgradeData upgradeData,
		final LevelHeightAccessor levelHeightAccessor,
		final PalettedContainerFactory containerFactory,
		final long inhabitedTime,
		final LevelChunkSection @Nullable [] sections,
		final @Nullable BlendingData blendingData
	) {
		super(chunkPos, upgradeData, levelHeightAccessor, containerFactory, inhabitedTime, sections, blendingData);
	}

	@Override
	public FluidState fluidloggable$setFluidState(final BlockPos pos, final FluidState fluidState) {
		int y = pos.getY();
		int sectionIndex = this.getSectionIndex(y);
		LevelChunkSection section = this.getSection(sectionIndex);
		boolean wasEmpty = section.hasOnlyAir();
		if (wasEmpty && fluidState.isEmpty()) {
			return null;
		}

		int localX = pos.getX() & 15;
		int localY = y & 15;
		int localZ = pos.getZ() & 15;
		FluidState previous = ((LevelChunkSectionExtension)section).fluidloggable$setFluidState(localX, localY, localZ, fluidState);
		if (previous == fluidState) {
			return null;
		}

		// Heightmaps use block predicates. Vanilla updates them when a fluid marker changes.
		boolean isEmpty = section.hasOnlyAir();
		if (wasEmpty != isEmpty) {
			this.level.getChunkSource().getLightEngine().updateSectionStatus(pos, isEmpty);
			this.level.getChunkSource().onSectionEmptinessChanged(this.getPos().x(), SectionPos.blockToSectionCoord(y), this.getPos().z(), isEmpty);
		}

		if (FluidloggedBlockStateSupport.hasDifferentLightEmission(previous, fluidState)) {
			ProfilerFiller profiler = Profiler.get();
			profiler.push("queueCheckLight");
			this.level.getChunkSource().getLightEngine().checkBlock(pos);
			profiler.pop();
		}

		this.markUnsaved();
		return previous;
	}

	@Inject(method = "setBlockState", at = @At("RETURN"))
	private void fluidloggable$clearFluidStateWhenBlockCannotStoreIt(
		final BlockPos pos,
		final BlockState state,
		final int flags,
		final CallbackInfoReturnable<BlockState> cir
	) {
		BlockState oldState = cir.getReturnValue();
		if (oldState == null) {
			return;
		}

		// A replacement block can already mask the section's old entry in level.getFluidState().
		final int y = pos.getY();
		final LevelChunkSectionExtension section = (LevelChunkSectionExtension) this.getSection(this.getSectionIndex(y));
		final FluidState stored = section.fluidloggable$getFluidStateExact(pos.getX() & 15, y & 15, pos.getZ() & 15);
		if (!stored.isEmpty() && (!FluidloggedBlockStateSupport.canStoreFluid(this.level, pos, state, stored.getType())
				|| !FluidloggedBlockStateSupport.matchesFluidProperty(state, stored.getType()))) {
			this.fluidloggable$setFluidState(pos, Fluids.EMPTY.defaultFluidState());
		}

		if (this.level instanceof ServerLevel serverLevel
				&& (FluidloggedBlockStateSupport.hasFluid(oldState) || FluidloggedBlockStateSupport.hasFluid(state)
				|| !oldState.getFluidState().isEmpty() || !state.getFluidState().isEmpty())) {
			FluidFlowUpdateSupport.scheduleAdjacentFluidTicks(serverLevel, pos);
		}
	}
}
