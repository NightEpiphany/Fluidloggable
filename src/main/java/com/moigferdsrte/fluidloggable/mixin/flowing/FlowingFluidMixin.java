package com.moigferdsrte.fluidloggable.mixin.flowing;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.moigferdsrte.fluidloggable.Fluidloggable;
import com.moigferdsrte.fluidloggable.block.FluidloggedBlockStateSupport;
import com.moigferdsrte.fluidloggable.extension.LevelExtension;
import com.moigferdsrte.fluidloggable.flowing.FluidFlowBarrier;
import com.moigferdsrte.fluidloggable.flowing.FluidFlowUpdateSupport;
import com.moigferdsrte.fluidloggable.flowing.WorldFluidSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@SuppressWarnings("NameDoesntMatchTargetClass")
@Mixin(FlowingFluid.class)
public abstract class FlowingFluidMixin extends Fluid {
	protected FlowingFluidMixin(Properties properties) {
		super(properties);
	}

	@Shadow
	private static boolean canPassThroughWall(
		final Direction direction,
		final BlockGetter level,
		final BlockPos sourcePos,
		final BlockState sourceState,
		final BlockPos targetPos,
		final BlockState targetState
	) {
		throw new AssertionError();
	}

	@Shadow
	private static native boolean canHoldAnyFluid(final BlockState state);

	@Shadow
	private static native boolean canHoldFluid(final BlockGetter level, final BlockPos pos, final BlockState state, final FluidState newFluid);

	@Shadow
	protected abstract FluidState getNewLiquid(ServerLevel level, BlockPos pos, BlockState state);

	@Shadow
	protected abstract int getSpreadDelay(Level level, BlockPos pos, FluidState oldFluidState, FluidState newFluidState);

	@Shadow
	protected abstract void spread(ServerLevel level, BlockPos pos, BlockState state, FluidState fluidState);

	@Inject(method = "canMaybePassThrough", at = @At("HEAD"), cancellable = true)
	private void fluidloggable$letStoredFluidPassThroughFluidloggedBlocks(
		final BlockGetter level,
		final BlockPos sourcePos,
		final BlockState sourceState,
		final Direction direction,
		final BlockPos testPos,
		final BlockState testState,
		final FluidState testFluidState,
		final CallbackInfoReturnable<Boolean> cir
	) {
		if (!WorldFluidSupport.isSupportedFluid(this)) {
			return;
		}

		final boolean sourceContainsRunningFluid = FluidloggedBlockStateSupport.containsFluid(level, sourcePos, sourceState, this);
		final boolean targetCanStoreRunningFluid = FluidloggedBlockStateSupport.canStoreFluid(level, testPos, testState, this);
		// Lithium's fast spread path passes BlockState.getFluidState(): it can report a
		// source for flowing lava or empty for juice. Only marked blocks need a lookup.
		final FluidState exactTarget = FluidloggedBlockStateSupport.hasFluid(testState)
				? level.getFluidState(testPos) : testFluidState;
		final boolean targetContainsStoredFluid = !exactTarget.isEmpty()
				&& FluidloggedBlockStateSupport.matchesFluidProperty(testState, exactTarget.getType());
		if (!sourceContainsRunningFluid && !targetCanStoreRunningFluid && !targetContainsStoredFluid) {
			return;
		}

		// Keep vanilla water/lava contact handling, but do not route flow into another modded liquid.
		if (targetContainsStoredFluid && exactTarget.getType() != this
				&& (FluidloggedBlockStateSupport.isFluidlogged(testState) || !WorldFluidSupport.isVanillaFluid(this))) {
			cir.setReturnValue(false);
			return;
		}
		final boolean targetIsRunningSource = exactTarget.isSource()
				&& exactTarget.getType() == this;
		cir.setReturnValue(
				!targetIsRunningSource
						&& (targetCanStoreRunningFluid || targetContainsStoredFluid || canHoldAnyFluid(testState))
						&& this.fluidloggable$canPassThroughStoredFluidWall(
								direction,
								level,
								sourcePos,
								sourceState,
								testPos,
								testState
						)
		);
	}

	// Some mods veto non-source flow at HEAD because their own container flag
	// represents sources only. Our section storage supports the exact flowing state.
	@Inject(method = {"canHoldSpecificFluid", "canHoldFluid"}, at = @At("HEAD"), cancellable = true, order = 900)
	private static void fluidloggable$letFluidloggedBlocksAcceptFlow(
		final BlockGetter level,
		final BlockPos pos,
		final BlockState state,
		final FluidState fluidState,
		final CallbackInfoReturnable<Boolean> cir
	) {
		if (FluidloggedBlockStateSupport.canStoreFluid(level, pos, state, fluidState.getType())) {
			cir.setReturnValue(true);
		}
	}

	// Use the fluid's chosen destination and computed level before dispatching to
	// spreadTo. Overrides such as Ichor's may skip the base method or break plants.
	@WrapWithCondition(
		method = {"spread", "spreadToSides"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FlowingFluid;spreadTo(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;Lnet/minecraft/world/level/material/FluidState;)V")
	)
	private boolean fluidloggable$shouldPlaceFluidBlock(
			final FlowingFluid fluid, final LevelAccessor level, final BlockPos pos, final BlockState state,
			final Direction direction, final FluidState target
	) {
		return WorldFluidSupport.isVanillaFluid(fluid) || !fluidloggable$tryStoreFlow(level, pos, state, target);
	}

	// Vanilla lava performs contact reactions before calling the base method.
	// This also covers direct super.spreadTo calls from custom spreading algorithms.
	@Inject(method = "spreadTo", at = @At("HEAD"), cancellable = true)
	private void fluidloggable$spreadIntoFluidloggedBlock(
		final LevelAccessor level,
		final BlockPos pos,
		final BlockState state,
		final Direction direction,
		final FluidState target,
		final CallbackInfo ci
	) {
		if (fluidloggable$tryStoreFlow(level, pos, state, target)) {
			ci.cancel();
		}
	}

	@Unique
	private static boolean fluidloggable$tryStoreFlow(final LevelAccessor level, final BlockPos pos,
			final BlockState state, final FluidState target) {
		if (!FluidloggedBlockStateSupport.canStoreFluid(level, pos, state, target.getType())) {
			return false;
		}
		final FluidState current = level.getFluidState(pos);
		if (FluidFlowUpdateSupport.shouldReplaceStoredFluid(current, target)) {
			((LevelExtension) level).fluidloggable$setFluid(pos, target,
					Block.UPDATE_ALL | Fluidloggable.UPDATE_SCHEDULE_FLUID_TICK);
		}
		return true;
	}

	@WrapOperation(
		method = {"spread", "getSpread"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;canBeReplacedWith(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/material/FluidState;Lnet/minecraft/core/Direction;)Z")
	)
	private boolean fluidloggable$replenishStoredFlow(
			final FluidState current, final BlockGetter level, final BlockPos pos, final FluidState incoming,
			final Direction direction, final Operation<Boolean> original
	) {
		// Refreshing a stored level of the same fluid is not block replacement.
		if (!current.isSource() && current.getType() == this && incoming.getType() == this
				&& !WorldFluidSupport.isVanillaFluid(this)
				&& FluidloggedBlockStateSupport.isFluidlogged(level.getBlockState(pos))) {
			return true;
		}
		return original.call(current, level, pos, incoming, direction);
	}

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void fluidloggable$tickStoredFluidWithoutReplacingBlock(
		final ServerLevel level,
		final BlockPos pos,
		final BlockState blockState,
		final FluidState fluidState,
		final CallbackInfo ci
	) {
		if (!FluidloggedBlockStateSupport.canStoreFluid(level, pos, blockState, fluidState.getType())) {
			return;
		}

		FluidState currentFluidState = fluidState;
		if (!fluidState.isSource()) {
			FluidState newFluidState = this.getNewLiquid(level, pos, blockState);
			int tickDelay = this.getSpreadDelay(level, pos, fluidState, newFluidState);
			if (newFluidState.isEmpty()) {
				((LevelExtension)level).fluidloggable$setFluid(pos, Fluids.EMPTY.defaultFluidState(), Block.UPDATE_ALL);
				ci.cancel();
				return;
			}

			if (newFluidState != fluidState) {
				currentFluidState = newFluidState;
				((LevelExtension)level).fluidloggable$setFluid(pos, newFluidState, Block.UPDATE_ALL);
				level.scheduleTick(pos, newFluidState.getType(), tickDelay);
			}
		}

		this.spread(level, pos, blockState, currentFluidState);
		ci.cancel();
	}

	@Redirect(
		method = "spread",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getFluidState()Lnet/minecraft/world/level/material/FluidState;")
	)
	private FluidState fluidloggable$getBelowFluid(
			final BlockState state,
			@Local(argsOnly = true) final ServerLevel level,
			@Local(name = "belowPos") final BlockPos belowPos
	) {
		return FluidloggedBlockStateSupport.hasFluid(state) ? level.getFluidState(belowPos) : state.getFluidState();
	}

	@Redirect(
		method = "getSlopeDistance",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getFluidState()Lnet/minecraft/world/level/material/FluidState;")
	)
	private FluidState fluidloggable$getSlopeFluid(
			final BlockState state,
			@Local(argsOnly = true) final LevelReader level,
			@Local(name = "testPos") final BlockPos testPos
	) {
		return FluidloggedBlockStateSupport.hasFluid(state) ? level.getFluidState(testPos) : state.getFluidState();
	}

	@Redirect(
		method = "getNewLiquid",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;")
	)
	private BlockState fluidloggable$captureGetNewLiquidPos(
			final ServerLevel level, final BlockPos pos, @Share("checkedPos") final LocalRef<BlockPos> checkedPos
	) {
		checkedPos.set(pos);
		return level.getBlockState(pos);
	}

	@Redirect(
		method = "getNewLiquid",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getFluidState()Lnet/minecraft/world/level/material/FluidState;")
	)
	private FluidState fluidloggable$getNewLiquidUsesStoredFluid(
			final BlockState state,
			@Local(argsOnly = true) final ServerLevel level,
			@Share("checkedPos") final LocalRef<BlockPos> checkedPos
	) {
		return FluidloggedBlockStateSupport.hasFluid(state) ? level.getFluidState(checkedPos.get()) : state.getFluidState();
	}

	@Redirect(
		method = "getNewLiquid",
		at = @At(
				value = "INVOKE",
				target = "Lnet/minecraft/world/level/material/FlowingFluid;canPassThroughWall(Lnet/minecraft/core/Direction;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"
		)
	)
	private boolean fluidloggable$getNewLiquidIgnoresContainingBlockCollision(
			final Direction direction,
			final BlockGetter level,
			final BlockPos sourcePos,
			final BlockState sourceState,
			final BlockPos targetPos,
			final BlockState targetState
	) {
		// getNewLiquid 从当前格向外检查邻居，实际补给方向与参数方向相反。
		return this.fluidloggable$canPassThroughStoredFluidWall(
				direction.getOpposite(),
				level,
				targetPos,
				targetState,
				sourcePos,
				sourceState
		);
	}

	@Redirect(
		method = "getSpread",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getFluidState()Lnet/minecraft/world/level/material/FluidState;")
	)
	private FluidState fluidloggable$getSpreadUsesStoredFluid(
			final BlockState state,
			@Local(argsOnly = true) final ServerLevel level,
			@Local(name = "testPos") final BlockPos testPos
	) {
		return FluidloggedBlockStateSupport.hasFluid(state) ? level.getFluidState(testPos) : state.getFluidState();
	}

	@SuppressWarnings("DataFlowIssue")
    @Inject(method = "isWaterHole", at = @At("HEAD"), cancellable = true)
	private void fluidloggable$checkStoredFluidWaterHole(
		final BlockGetter level,
		final BlockPos topPos,
		final BlockState topState,
		final BlockPos bottomPos,
		final BlockState bottomState,
		final CallbackInfoReturnable<Boolean> cir
	) {
		if (!fluidloggable$isPassableFluidContainer(level, topPos, topState, this)
				&& !fluidloggable$isPassableFluidContainer(level, bottomPos, bottomState, this)) {
			return;
		}

		final FluidState storedFluid = level.getFluidState(bottomPos);
		cir.setReturnValue(
				this.fluidloggable$canPassThroughStoredFluidWall(
						Direction.DOWN,
						level,
						topPos,
						topState,
						bottomPos,
						bottomState
				)
						&& (storedFluid.getType() == this
								|| FluidloggedBlockStateSupport.canStoreFluid(
										level,
										bottomPos,
										bottomState,
										this
								)
								|| canHoldFluid(level, bottomPos, bottomState, ((FlowingFluid)(Object)this).getFlowing(8)))
		);
	}

	@Unique
	private boolean fluidloggable$canPassThroughStoredFluidWall(
			final Direction direction,
			final BlockGetter level,
			final BlockPos sourcePos,
			final BlockState sourceState,
			final BlockPos targetPos,
			final BlockState targetState
	) {
		if (FluidFlowBarrier.blocksPassage(
				direction,
				level,
				sourcePos,
				sourceState,
				targetPos,
				targetState,
				level.getFluidState(sourcePos)
		)) {
			return false;
		}
		final BlockState effectiveSourceState = fluidloggable$isPassableFluidContainer(
				level,
				sourcePos,
				sourceState,
				this
		)
				? Blocks.AIR.defaultBlockState()
				: sourceState;
		final BlockState effectiveTargetState = fluidloggable$isPassableFluidContainer(
				level,
				targetPos,
				targetState,
				this
		)
				? Blocks.AIR.defaultBlockState()
				: targetState;
		return canPassThroughWall(
				direction,
				level,
				sourcePos,
				effectiveSourceState,
				targetPos,
				effectiveTargetState
		);
	}

	@Unique
	private static boolean fluidloggable$isPassableFluidContainer(
			final BlockGetter level,
			final BlockPos pos,
			final BlockState state,
			final Fluid runningFluid
	) {
		return FluidloggedBlockStateSupport.canStoreFluid(level, pos, state, runningFluid)
				|| (FluidloggedBlockStateSupport.hasFluid(state)
				&& FluidloggedBlockStateSupport.containsFluid(level, pos, state, level.getFluidState(pos).getType()));
	}
}
