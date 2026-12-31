package com.moigferdsrte.fluidloggable.storage;

import com.moigferdsrte.fluidloggable.Fluidloggable;
import com.moigferdsrte.fluidloggable.block.FluidloggedBlockStateSupport;
import com.moigferdsrte.fluidloggable.extension.LevelChunkSectionExtension;
import it.unimi.dsi.fastutil.shorts.Short2ObjectMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import java.util.HashMap;
import java.util.Map;

public final class StoredFluidData {
	private static final String KEY = "fluidloggable:stored_fluids";
	private static final int VERSION = 2;

	private StoredFluidData() {
	}

	public static void write(final CompoundTag sectionTag, final Short2ObjectMap<FluidState> fluids) {
		final CompoundTag data = new CompoundTag();
		final ListTag palette = new ListTag();
		final Map<FluidState, Integer> indices = new HashMap<>();
		final int[] entries = new int[fluids.size() * 2];
		int index = 0;
		for (final var entry : fluids.short2ObjectEntrySet()) {
			entries[index++] = entry.getShortKey();
			entries[index++] = indices.computeIfAbsent(entry.getValue(), state -> {
				palette.add(FluidState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow());
				return palette.size() - 1;
			});
		}
		data.putInt("version", VERSION);
		data.put("palette", palette);
		data.putIntArray("entries", entries);
		sectionTag.put(KEY, data);
	}

	public static void read(final CompoundTag sectionTag, final LevelChunkSection section) {
		final CompoundTag data = sectionTag.getCompound(KEY).orElse(null);
		if (data == null) {
			sectionTag.getIntArray(KEY).ifPresent(entries -> readEntries(section, entries, null));
			return;
		}
		if (data.getIntOr("version", 0) != VERSION) {
			Fluidloggable.LOGGER.warn("Unsupported stored fluid version {}", data.getIntOr("version", 0));
			return;
		}
		final ListTag encoded = data.getListOrEmpty("palette");
		final FluidState[] palette = new FluidState[encoded.size()];
		for (int i = 0; i < palette.length; i++) {
			palette[i] = FluidState.CODEC.parse(NbtOps.INSTANCE, encoded.get(i))
					.resultOrPartial(error -> Fluidloggable.LOGGER.warn("Failed to read stored fluid: {}", error))
					.orElse(null);
		}
		data.getIntArray("entries").ifPresent(entries -> readEntries(section, entries, palette));
	}

	private static void readEntries(final LevelChunkSection section, final int[] entries, final FluidState[] palette) {
		final LevelChunkSectionExtension storage = (LevelChunkSectionExtension) section;
		for (int i = 0; i + 1 < entries.length; i += 2) {
			final int packed = entries[i];
			if (packed < 0 || packed >= 4096) {
				continue;
			}
			final int x = packed >> 8;
			final int y = packed >> 4 & 15;
			final int z = packed & 15;
			final int id = entries[i + 1];
			final BlockState block = section.getBlockState(x, y, z);
			final FluidState fluid;
			if (palette == null) {
				fluid = Fluid.FLUID_STATE_REGISTRY.byId(id);
				if (fluid == null || (fluid.getType() != Fluids.WATER && fluid.getType() != Fluids.LAVA)) {
					continue;
				}
			} else {
				fluid = id >= 0 && id < palette.length ? palette[id] : null;
			}
			if (fluid != null && FluidloggedBlockStateSupport.canStoreFluid(block, fluid.getType())) {
				storage.fluidloggable$setFluidState(x, y, z, fluid);
				final BlockState synced = FluidloggedBlockStateSupport.withFluid(block, fluid);
				if (synced != block) {
					section.setBlockState(x, y, z, synced);
				}
			} else if (FluidloggedBlockStateSupport.isFluidlogged(block)) {
				section.setBlockState(x, y, z, block.setValue(FluidloggedBlockStateSupport.FLUIDLOGGED, false));
			}
		}
	}
}
