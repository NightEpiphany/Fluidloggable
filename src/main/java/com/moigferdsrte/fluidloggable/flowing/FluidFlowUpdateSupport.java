package com.moigferdsrte.fluidloggable.flowing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.FluidState;

public final class FluidFlowUpdateSupport {
	private static final Direction[] DIRECTIONS = Direction.values();

	private FluidFlowUpdateSupport() {
	}

	/** An unchanged flow must not wake its neighbour again: adjacent containers can form a tick loop. */
	public static boolean shouldReplaceStoredFluid(final FluidState current, final FluidState target) {
		return current != target && (current.isEmpty() || current.getType().equals(target.getType()));
	}

	public static void scheduleAdjacentFluidTicks(
			final ServerLevel level,
			final BlockPos changedPos
	) {
		scheduleFluidTick(level, changedPos);
		scheduleNeighbouringFluidTicks(level, changedPos);
	}

	public static void scheduleNeighbouringFluidTicks(final ServerLevel level, final BlockPos changedPos) {
		for (Direction direction : DIRECTIONS) {
			scheduleFluidTick(level, changedPos.relative(direction));
		}
	}

	private static void scheduleFluidTick(final ServerLevel level, final BlockPos pos) {
		final FluidState fluidState = level.getFluidState(pos);
		if (!fluidState.isEmpty() && WorldFluidSupport.isSupportedFluid(fluidState.getType())) {
			level.scheduleTick(pos, fluidState.getType(), fluidState.getType().getTickDelay(level));
		}
	}
}
