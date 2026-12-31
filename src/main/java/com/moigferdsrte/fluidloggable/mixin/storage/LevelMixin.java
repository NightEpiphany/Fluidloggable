package com.moigferdsrte.fluidloggable.mixin.storage;

import com.moigferdsrte.fluidloggable.Fluidloggable;
import com.moigferdsrte.fluidloggable.block.FluidloggedBlockStateSupport;
import com.moigferdsrte.fluidloggable.extension.LevelChunkExtension;
import com.moigferdsrte.fluidloggable.extension.LevelExtension;
import com.moigferdsrte.fluidloggable.flowing.FluidFlowUpdateSupport;
import com.moigferdsrte.fluidloggable.network.ClientFluidUpdatePacket;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Level.class)
public abstract class LevelMixin implements LevelAccessor, AutoCloseable, LevelExtension {
	@Shadow
	public abstract void setBlocksDirty(BlockPos pos, BlockState oldState, BlockState newState);

	@Shadow
	public abstract void sendBlockUpdated(BlockPos pos, BlockState old, BlockState current, int updateFlags);

	@Override
	public boolean fluidloggable$setFluid(final BlockPos pos, final FluidState fluidState, final int flags, final int maxUpdateDepth) {
		Level level = (Level)(Object)this;
		if ((flags & Block.UPDATE_MOVE_BY_PISTON) != 0) {
			throw new IllegalArgumentException("Flag UPDATE_MOVE_BY_PISTON (0x40) is not permitted for fluid state updates");
		}
		if (!level.isInValidBounds(pos) || !level.isClientSide() && level.getServer().getWorldData().isDebugWorld()) {
			return false;
		}

		final LevelChunk chunk = level.getChunkAt(pos);
		final BlockState blockState = chunk.getBlockState(pos);
		// A client may receive the exact fluid before the vanilla block update for its host.
		if (!level.isClientSide() && !fluidState.isEmpty()
				&& !FluidloggedBlockStateSupport.canStoreFluid(level, pos, blockState, fluidState.getType())) {
			return false;
		}

		final BlockState synced = FluidloggedBlockStateSupport.withFluid(blockState, fluidState);
		final boolean markerChanged = synced != blockState;
		final LevelChunkExtension storage = (LevelChunkExtension) chunk;
		final FluidState previous = storage.fluidloggable$setFluidState(pos, fluidState);
		final int blockFlags = flags & ~Fluidloggable.UPDATE_SCHEDULE_FLUID_TICK;
		if (markerChanged && !level.setBlock(pos, synced, blockFlags, maxUpdateDepth)) {
			if (previous != null) {
				storage.fluidloggable$setFluidState(pos, previous);
			}
			return false;
		}

		// A marker change already ran vanilla notifications and LevelChunk's tick scheduling.
		if (!markerChanged && level instanceof ServerLevel serverLevel
				&& (flags & Fluidloggable.UPDATE_SCHEDULE_FLUID_TICK) != 0 && !fluidState.isEmpty()) {
			serverLevel.scheduleTick(pos, fluidState.getType(), fluidState.getType().getTickDelay(level));
		}
		if (previous == null) {
			return markerChanged;
		}

		if ((flags & Block.UPDATE_CLIENTS) != 0 && level instanceof ServerLevel serverLevel
				&& chunk.getFullStatus() != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)) {
			// A nested neighbour update can replace or drain this block during setBlock.
			if (!markerChanged || chunk.getFluidState(pos) == fluidState) {
				fluidloggable$sendFluidUpdated(serverLevel, chunk.getPos(), pos, fluidState);
			}
		}
		if (markerChanged) {
			return true;
		}

		this.setBlocksDirty(pos, blockState, blockState);
		if (level.isClientSide() && (flags & Block.UPDATE_CLIENTS) != 0 && (flags & Block.UPDATE_INVISIBLE) == 0) {
			this.sendBlockUpdated(pos, blockState, blockState, blockFlags);
		}

		if ((flags & Block.UPDATE_NEIGHBORS) != 0) {
			level.updateNeighborsAt(pos, blockState.getBlock());
			if (!level.isClientSide() && blockState.hasAnalogOutputSignal()) {
				level.updateNeighbourForOutputSignal(pos, blockState.getBlock());
			}
		}

		if (level instanceof ServerLevel serverLevel) {
			FluidFlowUpdateSupport.scheduleNeighbouringFluidTicks(serverLevel, pos);
		}

		if ((flags & Block.UPDATE_KNOWN_SHAPE) == 0 && maxUpdateDepth > 0) {
			int neighbourUpdateFlags = blockFlags & ~(Block.UPDATE_NEIGHBORS | Block.UPDATE_SUPPRESS_DROPS);
			blockState.updateIndirectNeighbourShapes(level, pos, neighbourUpdateFlags, maxUpdateDepth - 1);
			blockState.updateNeighbourShapes(level, pos, neighbourUpdateFlags, maxUpdateDepth - 1);
			blockState.updateIndirectNeighbourShapes(level, pos, neighbourUpdateFlags, maxUpdateDepth - 1);
		}

		return true;
	}

	@ModifyVariable(
			method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
			at = @At("HEAD"),
			argsOnly = true,
			name = "blockState")
	private BlockState fluidloggable$preserveStoredFluid(
		final BlockState blockState,
		final BlockPos pos
	) {
		Level level = (Level)(Object)this;
		if (!level.isInValidBounds(pos) || !level.isClientSide() && level.getServer().getWorldData().isDebugWorld()) {
			return blockState;
		}

		final BlockState oldState = level.getBlockState(pos);
		if (!FluidloggedBlockStateSupport.hasFluid(oldState)) {
			return blockState;
		}

		final FluidState oldFluid = level.getFluidState(pos);
		if (oldFluid.isEmpty() || !FluidloggedBlockStateSupport.matchesFluidProperty(oldState, oldFluid.getType())) {
			return blockState;
		}
		if (blockState.isAir()) {
			return oldFluid.createLegacyBlock();
		}
		if (FluidloggedBlockStateSupport.canStoreFluid(level, pos, blockState, oldFluid.getType())) {
			final BlockState preserved = FluidloggedBlockStateSupport.preserveFluidlogged(oldState, blockState);
			// A change confined to fluid properties is an explicit fill or drain.
			return preserved == oldState ? blockState : preserved;
		}
		return blockState;
	}

	@Override
	public boolean fluidloggable$setBlockAndInsertFluidIfPossible(final BlockPos pos, final BlockState state, final int flags) {
		Level level = (Level)(Object)this;
		FluidState fluidState = level.getFluidState(pos);
		boolean success = level.setBlock(pos, state, flags);
		if (success
				&& !fluidState.isEmpty()
				&& FluidloggedBlockStateSupport.canStoreFluid(
						level,
						pos,
						level.getBlockState(pos),
						fluidState.getType()
				)) {
			this.fluidloggable$setFluid(pos, fluidState, flags | Fluidloggable.UPDATE_SCHEDULE_FLUID_TICK);
		}
		return success;
	}

	@Unique
	private static void fluidloggable$sendFluidUpdated(final ServerLevel level, final ChunkPos chunkPos,
			final BlockPos pos, final FluidState fluidState) {
		final var players = level.getChunkSource().chunkMap.getPlayers(chunkPos, false);
		if (!players.isEmpty()) {
			final var packet = new ClientFluidUpdatePacket(pos.immutable(), fluidState);
			for (ServerPlayer player : players) {
				ServerPlayNetworking.send(player, packet);
			}
		}
	}
}
