package com.moigferdsrte.fluidloggable.mixin.storage;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moigferdsrte.fluidloggable.block.FluidloggedBlockStateSupport;
import com.moigferdsrte.fluidloggable.block.WaterloggableBlockSupport;
import com.moigferdsrte.fluidloggable.extension.LevelChunkSectionExtension;
import it.unimi.dsi.fastutil.shorts.Short2ObjectMap;
import it.unimi.dsi.fastutil.shorts.Short2ObjectMaps;
import it.unimi.dsi.fastutil.shorts.Short2ObjectOpenHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunkSection.class)
public class LevelChunkSectionMixin implements LevelChunkSectionExtension {
	@Unique
	private volatile Short2ObjectMap<FluidState> fluidloggable$fluidStates;
	@Unique
	private volatile int fluidloggable$randomTickingFluidCount;

	@Override
	public synchronized Short2ObjectMap<FluidState> fluidloggable$copyFluidStates() {
		if (this.fluidloggable$fluidStates == null) {
			return Short2ObjectMaps.emptyMap();
		}
		final var copy = new Short2ObjectOpenHashMap<>(this.fluidloggable$fluidStates);
		copy.defaultReturnValue(Fluids.EMPTY.defaultFluidState());
		return copy;
	}

	@Override
	public void fluidloggable$copyFluidStatesFrom(final LevelChunkSectionExtension source) {
		final var snapshot = source.fluidloggable$copyFluidStates();
		int randomTicks = 0;
		for (FluidState state : snapshot.values()) {
			if (state.isRandomlyTicking()) {
				randomTicks++;
			}
		}
		synchronized (this) {
			this.fluidloggable$fluidStates = snapshot.isEmpty() ? null : snapshot;
			this.fluidloggable$randomTickingFluidCount = randomTicks;
		}
	}

	@Override
	public synchronized FluidState fluidloggable$setFluidState(final int x, final int y, final int z, final FluidState fluidState) {
		short key = fluidloggable$packLocalPos(x, y, z);
		return this.fluidloggable$replaceFluidState(key, fluidState);
	}

	@Unique
	private FluidState fluidloggable$replaceFluidState(final short key, final FluidState fluidState) {
		// Most sections have no stored fluids. Only allocate on the first non-empty write.
		if (this.fluidloggable$fluidStates == null) {
			if (fluidState.isEmpty()) {
				return Fluids.EMPTY.defaultFluidState();
			}
			final var map = new Short2ObjectOpenHashMap<FluidState>(4);
			map.defaultReturnValue(Fluids.EMPTY.defaultFluidState());
			this.fluidloggable$fluidStates = map;
		}
		final FluidState previous = fluidState.isEmpty()
				? this.fluidloggable$fluidStates.remove(key) : this.fluidloggable$fluidStates.put(key, fluidState);
		if (this.fluidloggable$fluidStates.isEmpty()) {
			this.fluidloggable$fluidStates = null;
		}
		if (previous == fluidState) {
			return previous;
		}
		if (previous.isRandomlyTicking()) {
			this.fluidloggable$randomTickingFluidCount--;
		}
		if (fluidState.isRandomlyTicking()) {
			this.fluidloggable$randomTickingFluidCount++;
		}
		return previous;
	}

	@Override
	public FluidState fluidloggable$getFluidStateExact(final int x, final int y, final int z) {
		if (this.fluidloggable$fluidStates == null) {
			return Fluids.EMPTY.defaultFluidState();
		}
		synchronized (this) {
			return this.fluidloggable$fluidStates == null ? Fluids.EMPTY.defaultFluidState()
					: this.fluidloggable$fluidStates.get(fluidloggable$packLocalPos(x, y, z));
		}
	}

	@Inject(method = "<init>(Lnet/minecraft/world/level/chunk/LevelChunkSection;)V", at = @At("RETURN"))
	private void fluidloggable$copyFluidStates(final LevelChunkSection source, final CallbackInfo ci) {
		this.fluidloggable$copyFluidStatesFrom((LevelChunkSectionExtension)source);
	}

	@WrapOperation(
		method = "getFluidState",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getFluidState()Lnet/minecraft/world/level/material/FluidState;")
	)
	private FluidState fluidloggable$getStoredFluidState(final BlockState state, final Operation<FluidState> original,
			final int x, final int y, final int z) {
		if (this.fluidloggable$fluidStates != null && FluidloggedBlockStateSupport.hasFluid(state)) {
			final FluidState stored = this.fluidloggable$getFluidStateExact(x, y, z);
			if (!stored.isEmpty() && FluidloggedBlockStateSupport.matchesFluidProperty(state, stored.getType())) {
				return stored;
			}
		}
		final FluidState fallback = original.call(state);
		return fallback.isEmpty() && WaterloggableBlockSupport.isWaterlogged(state) ? Fluids.WATER.getSource() : fallback;
	}

	@Inject(method = "hasOnlyAir", at = @At("RETURN"), cancellable = true)
	private void fluidloggable$storedFluidsMakeSectionNonEmpty(final CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValue() && this.fluidloggable$fluidStates != null) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "hasFluid", at = @At("RETURN"), cancellable = true)
	private void fluidloggable$hasStoredFluid(final CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValue() && this.fluidloggable$fluidStates != null) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "isRandomlyTickingFluids", at = @At("RETURN"), cancellable = true)
	private void fluidloggable$storedFluidsCanRandomTick(final CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValue()) {
			cir.setReturnValue(this.fluidloggable$randomTickingFluidCount != 0);
		}
	}

	@Inject(method = "getSerializedSize", at = @At("RETURN"), cancellable = true)
	private synchronized void fluidloggable$addStoredFluidPacketSize(final CallbackInfoReturnable<Integer> cir) {
		cir.setReturnValue(cir.getReturnValue() + Short.BYTES + (this.fluidloggable$fluidStates == null ? 0 : this.fluidloggable$fluidStates.size()) * (Short.BYTES + Integer.BYTES));
	}

	@Inject(method = "write", at = @At("TAIL"))
	private void fluidloggable$writeStoredFluids(final FriendlyByteBuf buffer, final CallbackInfo ci) {
		Short2ObjectMap<FluidState> fluidStates = this.fluidloggable$copyFluidStates();
		buffer.writeShort(fluidStates.size());
		for (Short2ObjectMap.Entry<FluidState> entry : fluidStates.short2ObjectEntrySet()) {
			buffer.writeShort(entry.getShortKey());
			buffer.writeInt(Fluid.FLUID_STATE_REGISTRY.getId(entry.getValue()));
		}
	}

	@Inject(method = "read", at = @At("TAIL"))
	private synchronized void fluidloggable$readStoredFluids(final FriendlyByteBuf buffer, final CallbackInfo ci) {
		this.fluidloggable$fluidStates = null;
		this.fluidloggable$randomTickingFluidCount = 0;
		int size = buffer.readShort();
		for (int i = 0; i < size; i++) {
			short key = buffer.readShort();
			FluidState fluidState = Fluid.FLUID_STATE_REGISTRY.byId(buffer.readInt());
			if (fluidState != null && !fluidState.isEmpty()) {
				this.fluidloggable$replaceFluidState(key, fluidState);
				this.fluidloggable$syncStoredFluidProperty(key, fluidState);
			}
		}
	}

	@Unique
	private void fluidloggable$syncStoredFluidProperty(final short packedPos, final FluidState fluidState) {
		final int x = packedPos >> 8 & 15;
		final int y = packedPos >> 4 & 15;
		final int z = packedPos & 15;
		final LevelChunkSection section = (LevelChunkSection) (Object) this;
		final BlockState state = section.getBlockState(x, y, z);
		final BlockState synced = FluidloggedBlockStateSupport.withFluid(state, fluidState);
		if (synced != state) {
			section.setBlockState(x, y, z, synced);
		}
	}

	@Unique
	private static short fluidloggable$packLocalPos(final int x, final int y, final int z) {
		return (short)(x << 8 | y << 4 | z);
	}
}
