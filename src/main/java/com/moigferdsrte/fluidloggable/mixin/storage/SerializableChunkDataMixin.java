package com.moigferdsrte.fluidloggable.mixin.storage;

import com.llamalad7.mixinextras.sugar.Local;
import com.moigferdsrte.fluidloggable.extension.LevelChunkSectionExtension;
import com.moigferdsrte.fluidloggable.storage.StoredFluidData;
import it.unimi.dsi.fastutil.shorts.Short2ObjectMap;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(SerializableChunkData.class)
public class SerializableChunkDataMixin {
	@Shadow
	@Final
	private List<SerializableChunkData.SectionData> sectionData;

	@Redirect(
		method = "parse",
		at = @At(value = "NEW", target = "net/minecraft/world/level/chunk/LevelChunkSection")
	)
	private static LevelChunkSection fluidloggable$readStoredFluids(
		final PalettedContainer<BlockState> states,
		final PalettedContainerRO<Holder<Biome>> biomes,
		@Local(name = "sectionTag") final CompoundTag sectionTag
	) {
		LevelChunkSection section = new LevelChunkSection(states, biomes);
		StoredFluidData.read(sectionTag, section);
		return section;
	}

	@Inject(
		method = "write",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/nbt/CompoundTag;put(Ljava/lang/String;Lnet/minecraft/nbt/Tag;)Lnet/minecraft/nbt/Tag;",
			ordinal = 1
		)
	)
	private void fluidloggable$writeStoredFluids(
			CallbackInfoReturnable<CompoundTag> cir,
			@Local(name = "sectionTags") final ListTag sectionTags
	) {
		for (SerializableChunkData.SectionData section : this.sectionData) {
			LevelChunkSection chunkSection = section.chunkSection();
			if (chunkSection == null) {
				continue;
			}

			Short2ObjectMap<FluidState> fluidStates = ((LevelChunkSectionExtension)chunkSection).fluidloggable$copyFluidStates();
			if (fluidStates.isEmpty()) {
				continue;
			}

			CompoundTag sectionTag = fluidloggable$findSectionTag(sectionTags, section.y());
			if (sectionTag != null) {
				StoredFluidData.write(sectionTag, fluidStates);
			}
		}
	}

	@Unique
	private static CompoundTag fluidloggable$findSectionTag(final ListTag sectionTags, final int sectionY) {
		for (int i = 0; i < sectionTags.size(); i++) {
			CompoundTag sectionTag = sectionTags.getCompoundOrEmpty(i);
			if (sectionTag.getByteOr("Y", (byte)0) == (byte)sectionY) {
				return sectionTag;
			}
		}

		return null;
	}
}
