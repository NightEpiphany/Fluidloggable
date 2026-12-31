package com.moigferdsrte.fluidloggable.block;

import com.moigferdsrte.fluidloggable.flowing.WorldFluidSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

public final class FluidloggedBlockStateSupport {
	public static final BooleanProperty FLUIDLOGGED = BooleanProperty.create("fluidlogged");

	private FluidloggedBlockStateSupport() {
	}

	public static boolean isFluidlogged(final BlockState state) {
		return state.getValueOrElse(FLUIDLOGGED, false);
	}

	public static boolean hasFluid(final BlockState state) {
		return isFluidlogged(state) || WaterloggableBlockSupport.isWaterlogged(state)
				|| LavaloggableBlockSupport.isLavalogged(state);
	}

	public static BlockState normalize(final BlockState state) {
		if (LavaloggableBlockSupport.isLavalogged(state)) {
			return withFluid(state, Fluids.LAVA.getSource());
		}
		if (WaterloggableBlockSupport.isWaterlogged(state) && isFluidlogged(state)) {
			return state.setValue(FLUIDLOGGED, false);
		}
		return state;
	}

	public static BlockState defaultToDry(final BlockState state) {
		return withFluid(state, Fluids.EMPTY.defaultFluidState());
	}

	public static BlockState withDefaultLavaloggedFalse(final BlockState state) {
		return LavaloggableBlockSupport.isLavalogged(state)
				? state.setValue(LavaloggableBlockSupport.LAVALOGGED, false)
				: state;
	}

	public static BlockState withDefaultFluidPropertiesFalse(final BlockState state) {
		return ConfiguredFluidloggableBlockSupport.isConfigured(state)
				? defaultToDry(state)
				: withDefaultLavaloggedFalse(isFluidlogged(state) ? state.setValue(FLUIDLOGGED, false) : state);
	}

	public static BlockState withPlacementFluid(final BlockState state, final BlockPlaceContext context) {
		return state == null ? null : withFluid(state, context.getLevel().getFluidState(context.getClickedPos()));
	}

	public static BlockState withFluid(final BlockState state, final FluidState fluidState) {
		final Fluid fluid = fluidState.getType();
		BlockState result = state;
		if (result.hasProperty(WaterloggableBlockSupport.WATERLOGGED)) {
			result = result.setValue(WaterloggableBlockSupport.WATERLOGGED, isWater(fluid));
		}
		if (result.hasProperty(LavaloggableBlockSupport.LAVALOGGED)) {
			result = result.setValue(LavaloggableBlockSupport.LAVALOGGED, isLava(fluid));
		}
		if (result.hasProperty(FLUIDLOGGED)) {
			result = result.setValue(FLUIDLOGGED, !WorldFluidSupport.isVanillaFluid(fluid) && WorldFluidSupport.isSupportedFluid(fluid));
		}
		return result;
	}

	public static BlockState preserveFluidlogged(final BlockState oldState, final BlockState newState) {
		BlockState result = newState;
		if (result.hasProperty(WaterloggableBlockSupport.WATERLOGGED)) {
			result = result.setValue(
					WaterloggableBlockSupport.WATERLOGGED,
					WaterloggableBlockSupport.isWaterlogged(oldState)
			);
		}
		if (result.hasProperty(LavaloggableBlockSupport.LAVALOGGED)) {
			result = result.setValue(
					LavaloggableBlockSupport.LAVALOGGED,
					LavaloggableBlockSupport.isLavalogged(oldState)
			);
		}
		if (result.hasProperty(FLUIDLOGGED)) {
			result = result.setValue(FLUIDLOGGED, isFluidlogged(oldState));
		}
		return normalize(result);
	}

	public static FluidState getFluidState(final BlockState state, final FluidState fallback) {
		if (LavaloggableBlockSupport.isLavalogged(state)) {
			return Fluids.LAVA.getSource();
		}
		return WaterloggableBlockSupport.isWaterlogged(state) ? Fluids.WATER.getSource() : fallback;
	}

	public static boolean canStoreFluid(final BlockState state, final Fluid fluid) {
		if (isWater(fluid)) {
			return WaterloggableBlockSupport.canStoreWater(state);
		}
		if (isLava(fluid)) {
			return LavaloggableBlockSupport.canStoreLava(state);
		}
		return state.hasProperty(FLUIDLOGGED) && WorldFluidSupport.isSupportedFluid(fluid);
	}

	public static boolean canStoreFluid(
			final BlockGetter level,
			final BlockPos pos,
			final BlockState state,
			final Fluid fluid
	) {
		return canStoreFluid(state, fluid) && ConfiguredFluidloggableBlockSupport.acceptsShape(level, pos, state);
	}

	public static FluidState selectFluidForRendering(
			final BlockState state,
			final FluidState storedFluid,
			final FluidState fallback
	) {
		return !storedFluid.isEmpty() && matchesFluidProperty(state, storedFluid.getType())
				? storedFluid
				: fallback;
	}

	public static FluidState selectFluidForRendering(
			final BlockGetter level,
			final BlockPos pos,
			final BlockState state,
			final FluidState storedFluid,
			final FluidState fallback
	) {
		return !storedFluid.isEmpty() && matchesFluidProperty(state, storedFluid.getType())
				&& ConfiguredFluidloggableBlockSupport.acceptsShape(level, pos, state)
				? storedFluid
				: fallback;
	}

	public static boolean hasDifferentLightEmission(final FluidState previous, final FluidState current) {
		return WorldFluidSupport.lightEmission(previous) != WorldFluidSupport.lightEmission(current);
	}

	// A block state alone can identify the modded-fluid marker, but only the section knows its type.
	public static boolean matchesFluidProperty(final BlockState state, final Fluid fluid) {
		if (LavaloggableBlockSupport.isLavalogged(state)) {
			return isLava(fluid);
		}
		if (WaterloggableBlockSupport.isWaterlogged(state)) {
			return isWater(fluid);
		}
		return isFluidlogged(state) && !WorldFluidSupport.isVanillaFluid(fluid) && WorldFluidSupport.isSupportedFluid(fluid);
	}

	public static boolean containsFluid(
			final BlockGetter level,
			final BlockPos pos,
			final BlockState state,
			final Fluid fluid
	) {
		return matchesFluidProperty(state, fluid) && ConfiguredFluidloggableBlockSupport.acceptsShape(level, pos, state)
				&& (!isFluidlogged(state) || level.getFluidState(pos).getType() == fluid);
	}

	public static boolean hasNonFluidloggedStateChange(final BlockState oldState, final BlockState newState) {
		return preserveFluidlogged(oldState, newState) != oldState;
	}

	public static boolean shouldAddLavalogged(final Property<?>[] properties) {
		boolean addsWaterlogged = false;
		for (Property<?> property : properties) {
			if (property == LavaloggableBlockSupport.LAVALOGGED) {
				return false;
			}
			addsWaterlogged |= property == WaterloggableBlockSupport.WATERLOGGED;
		}
		return addsWaterlogged;
	}

	public static boolean canPlaceFluid(final BlockState state, final Fluid fluid) {
		return canStoreFluid(state, fluid) && !isFluidlogged(state)
				&& !LavaloggableBlockSupport.isLavalogged(state)
				&& (isLava(fluid) || !WaterloggableBlockSupport.isWaterlogged(state));
	}

	public static boolean canPlaceFluid(
			final BlockGetter level,
			final BlockPos pos,
			final BlockState state,
			final Fluid fluid
	) {
		return canPlaceFluid(state, fluid) && ConfiguredFluidloggableBlockSupport.acceptsShape(level, pos, state)
				&& level.getFluidState(pos).isEmpty();
	}

	public static void scheduleFluidTick(
			final LevelReader level,
			final ScheduledTickAccess ticks,
			final BlockPos pos,
			final BlockState state
	) {
		if (hasFluid(state)) {
			final FluidState fluid = isFluidlogged(state) ? level.getFluidState(pos)
					: getFluidState(state, Fluids.EMPTY.defaultFluidState());
			if (!fluid.isEmpty()) {
				ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
			}
		}
	}

	public static void scheduleFluidTick(final Level level, final BlockPos pos, final BlockState state) {
		if (!level.isClientSide()) {
			scheduleFluidTick(level, level, pos, state);
		}
	}

	private static boolean isWater(final Fluid fluid) {
		return fluid == Fluids.WATER;
	}

	private static boolean isLava(final Fluid fluid) {
		return fluid == Fluids.LAVA;
	}
}
