package com.moigferdsrte.fluidloggable.flowing;

import com.moigferdsrte.fluidloggable.Fluidloggable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.LavaFluid;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Resolves world-fluid capabilities lazily, after mods have registered their blocks and buckets. */
public final class WorldFluidSupport {
	private static final Map<FlowingFluid, Boolean> SUPPORTED = new ConcurrentHashMap<>();
	private static final Map<FluidState, Integer> LIGHT = new ConcurrentHashMap<>();

	private WorldFluidSupport() {
	}

	public static boolean isVanillaFluid(final Fluid fluid) {
		return fluid == Fluids.WATER || fluid == Fluids.LAVA;
	}

	public static boolean isSupportedFluid(final Fluid fluid) {
		return isVanillaFluid(fluid) || fluid instanceof FlowingFluid flowing
				&& SUPPORTED.computeIfAbsent(flowing, WorldFluidSupport::canRestoreSource);
	}

	private static boolean canRestoreSource(final FlowingFluid fluid) {
		try {
			return fluid.getSource().createLegacyBlock().getFluidState().isSourceOfType(fluid);
		} catch (RuntimeException exception) {
			Fluidloggable.LOGGER.warn("Skipping fluid {} without a usable world block",
					BuiltInRegistries.FLUID.getKey(fluid), exception);
			return false;
		}
	}

	public static Item pickupItem(final FluidState state) {
		if (!state.isSource()) {
			return Items.AIR;
		}
		final var key = state.getType().getBucket();
		final Item bucket = key == null ? null : BuiltInRegistries.ITEM.getValue(key);
		return bucket == null ? Items.AIR : bucket;
	}

	public static int lightEmission(final FluidState state) {
		if (state.isEmpty() || state.getType() == Fluids.WATER) {
			return 0;
		}
		if (state.getType() == Fluids.LAVA) {
			return LavaFluid.LIGHT_EMISSION;
		}
		return LIGHT.computeIfAbsent(state, fluid -> fluid.createLegacyBlock().getLightEmission());
	}
}
