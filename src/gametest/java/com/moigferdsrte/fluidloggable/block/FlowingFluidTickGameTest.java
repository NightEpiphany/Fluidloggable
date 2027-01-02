package com.moigferdsrte.fluidloggable.block;

import com.moigferdsrte.fluidloggable.extension.LevelExtension;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;

public final class FlowingFluidTickGameTest {
	@GameTest(maxTicks = 220)
	public void settledWaterloggedChannelStopsSchedulingTicks(final GameTestHelper helper) {
		assertChannelSettlesAndDrains(helper, Fluids.WATER, Blocks.SHORT_GRASS, 120, 200);
	}

	@GameTest(maxTicks = 620)
	public void settledLavaloggedChannelStopsSchedulingTicks(final GameTestHelper helper) {
		assertChannelSettlesAndDrains(helper, Fluids.LAVA, FluidloggedGameTestBootstrap.testBlock, 300, 600);
	}

	@GameTest(maxTicks = 220)
	public void moddedJuiceFlowsThroughTwoBlocksAndDrains(final GameTestHelper helper) {
		assertChannelSettlesAndDrains(helper, FluidloggedGameTestBootstrap.blueJuice, FluidloggedGameTestBootstrap.testBlock, 120, 200);
	}

	@GameTest(maxTicks = 220)
	public void waterTaggedJuiceFlowsAndDrains(final GameTestHelper helper) {
		assertChannelSettlesAndDrains(helper, grapeJuice(), FluidloggedGameTestBootstrap.testBlock, 120, 200);
	}

	private static FlowingFluid grapeJuice() {
		return BuiltInRegistries.FLUID.get(Identifier.parse("kaleidoscope_tavern:grape_juice"))
				.map(holder -> (FlowingFluid) holder.value()).orElse(FluidloggedGameTestBootstrap.redJuice);
	}

	private static FlowingFluid ichor() {
		return (FlowingFluid) BuiltInRegistries.FLUID.get(Identifier.parse("the_sift:ichor")).orElseThrow().value();
	}

	@GameTest(maxTicks = 200)
	public void juiceCoversPreplacedBlocksOnOpenFloor(final GameTestHelper helper) {
		assertOpenSpread(helper, grapeJuice(), 6);
	}

	@GameTest(maxTicks = 200)
	public void ichorCoversPreplacedBlocksOnOpenFloor(final GameTestHelper helper) {
		assertOpenSpread(helper, ichor(), 5);
	}

	private static void assertOpenSpread(final GameTestHelper helper, final FlowingFluid fluid, final int amount) {
		final var level = helper.getLevel();
		final var center = prepareBasin(helper);
		final var slab = center.east(2);
		final var fence = center.north(2);
		final var torch = center.south(2);
		level.setBlock(slab, Blocks.OAK_SLAB.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(fence, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(torch, Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(center, fluid.getSource().createLegacyBlock(), Block.UPDATE_ALL);
		helper.runAtTickTime(70, () -> {
			for (var pos : new BlockPos[]{slab, fence, torch}) {
				helper.assertTrue(FluidloggedBlockStateSupport.isFluidlogged(level.getBlockState(pos))
						&& level.getFluidState(pos) == fluid.getFlowing(amount),
						"Spread must cover the preplaced block at distance two: " + level.getBlockState(pos)
								+ " with " + level.getFluidState(pos));
			}
			helper.assertTrue(level.getBlockState(slab).is(Blocks.OAK_SLAB) && level.getBlockState(fence).is(Blocks.OAK_FENCE)
					&& level.getBlockState(torch).is(Blocks.TORCH), "Fluid must not destroy the hosts");
			level.setBlock(center, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
		});
		helper.runAtTickTime(170, () -> {
			for (var pos : new BlockPos[]{slab, fence, torch}) {
				helper.assertTrue(level.getFluidState(pos).isEmpty() && !FluidloggedBlockStateSupport.hasFluid(level.getBlockState(pos)),
						"Preplaced blocks must drain after removing the source");
			}
			helper.succeed();
		});
	}

	private static BlockPos prepareBasin(final GameTestHelper helper) {
		final var level = helper.getLevel();
		for (int x = 0; x <= 7; x++) {
			for (int z = 0; z <= 7; z++) {
				final var pos = helper.absolutePos(new BlockPos(x, 2, z));
				level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				if (x == 0 || z == 0 || x == 7 || z == 7) {
					level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
		return helper.absolutePos(new BlockPos(3, 2, 3));
	}

	@GameTest(maxTicks = 1)
	public void ichorTakesDownhillPathThroughFence(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final var ichor = ichor();
		final var center = prepareBasin(helper);
		final var fence = center.east();
		level.setBlock(fence, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(fence.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(center, ichor.getSource().createLegacyBlock(), Block.UPDATE_ALL);
		ichor.getSource().tick(level, center, level.getBlockState(center));
		helper.assertTrue(level.getFluidState(fence) == ichor.getFlowing(6), "Ichor must enter a dry fence above a drop");
		helper.assertTrue(level.getFluidState(center.west()).isEmpty(), "The downhill preference must be preserved");
		helper.succeed();
	}

	@GameTest(maxTicks = 1)
	public void fallingIchorFillsPreplacedSlab(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final var ichor = ichor();
		final var slab = helper.absolutePos(new BlockPos(3, 2, 3));
		level.setBlock(slab, Blocks.OAK_SLAB.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(slab.above(), ichor.getSource().createLegacyBlock(), Block.UPDATE_ALL);
		ichor.getSource().tick(level, slab.above(), level.getBlockState(slab.above()));
		helper.assertTrue(level.getBlockState(slab).is(Blocks.OAK_SLAB)
				&& level.getFluidState(slab) == ichor.getFlowing(8), "Falling Ichor must fill a dry slab without creating a source");
		helper.succeed();
	}

	@GameTest(maxTicks = 220)
	public void ichorFlowsThroughPreplacedFencesAndDrains(final GameTestHelper helper) {
		assertChannelSettlesAndDrains(helper, ichor(), Blocks.OAK_FENCE, 120, 200);
	}

	@GameTest(maxTicks = 1)
	public void ichorPreservesPlantsAndLeavesOtherLiquidsAlone(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final var ichor = ichor();
		final var center = prepareBasin(helper);
		final var grass = center.east();
		final var fence = center.west();
		level.setBlock(grass.below(), Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(grass, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(fence, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
		final var juice = grapeJuice().getFlowing(3);
		((LevelExtension) level).fluidloggable$setFluid(fence, juice, Block.UPDATE_ALL);
		level.setBlock(center, ichor.getSource().createLegacyBlock(), Block.UPDATE_ALL);
		ichor.getSource().tick(level, center, level.getBlockState(center));
		helper.assertTrue(level.getBlockState(grass).is(Blocks.SHORT_GRASS)
				&& level.getFluidState(grass) == ichor.getFlowing(6), "Ichor must not wash away fluidloggable plants");
		helper.assertTrue(level.getFluidState(fence) == juice, "Ichor must not replace another stored fluid");
		helper.succeed();
	}

	@GameTest(maxTicks = 1)
	public void juiceReplenishesStoredFlowFromAdjacentSource(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final var juice = grapeJuice();
		final var center = prepareBasin(helper);
		final var fence = center.east();
		level.setBlock(fence, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
		((LevelExtension) level).fluidloggable$setFluid(fence, juice.getFlowing(1), Block.UPDATE_ALL);
		level.setBlock(center, juice.getSource().createLegacyBlock(), Block.UPDATE_ALL);
		juice.getSource().tick(level, center, level.getBlockState(center));
		helper.assertTrue(level.getFluidState(fence) == juice.getFlowing(7), "The source must replenish a weaker flow in a fence");
		helper.succeed();
	}

	private static void assertChannelSettlesAndDrains(
			final GameTestHelper helper, final FlowingFluid fluid, final Block container,
			final int settleTick, final int drainTick
	) {
		final var level = helper.getLevel();
		for (int x = 1; x <= 6; x++) {
			for (int z = 2; z <= 4; z++) {
				for (int y = 1; y <= 2; y++) {
					level.setBlock(helper.absolutePos(new BlockPos(x, y, z)),
							Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
		final BlockPos first = helper.absolutePos(new BlockPos(3, 2, 3));
		final BlockPos second = helper.absolutePos(new BlockPos(4, 2, 3));
		level.setBlock(first.below(), Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(second.below(), Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(first, container.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(second, container.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(first.west(), fluid.getSource().createLegacyBlock(), Block.UPDATE_ALL);
		helper.runAtTickTime(settleTick, () -> {
			for (BlockPos pos : new BlockPos[] {first, second}) {
				helper.assertTrue(level.getBlockState(pos).is(container), "Flow must preserve the container");
				helper.assertTrue(level.getFluidState(pos).getType() == fluid, "Channel must remain filled");
				helper.assertFalse(level.getFluidState(pos).isSource(), "Channel must contain flowing fluid");
				helper.assertFalse(level.getFluidTicks().hasScheduledTick(pos, fluid)
						|| level.getFluidTicks().willTickThisTick(pos, fluid),
						"Settled fluidlogged channel must not continually reschedule fluid ticks");
			}
			level.setBlock(first.west(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
		});
		helper.runAtTickTime(drainTick, () -> {
			for (BlockPos pos : new BlockPos[] {first, second}) {
				helper.assertTrue(level.getFluidState(pos).isEmpty(), "Removing the source must wake and drain the channel");
				helper.assertTrue(level.getBlockState(pos).is(container), "Draining must preserve the container");
			}
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 1)
	public void waterAboveWaterloggedSourceDoesNotReplaceItWithFallingFlow(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final BlockPos pos = prepareCell(helper);
		level.setBlock(pos, Blocks.MANGROVE_ROOTS.defaultBlockState()
				.setValue(WaterloggableBlockSupport.WATERLOGGED, true), Block.UPDATE_ALL);
		level.setBlock(pos.above(), Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);

		level.getFluidState(pos.above()).tick(level, pos.above(), level.getBlockState(pos.above()));

		helper.assertTrue(level.getFluidState(pos).isSourceOfType(Fluids.WATER),
				"Water above a waterlogged source must not replace it with falling flow");
		helper.succeed();
	}

	@GameTest(maxTicks = 1)
	public void unsupportedWaterFlowDrainsToAir(final GameTestHelper helper) {
		assertVanillaFlowTick(helper, Fluids.WATER, false);
	}

	@GameTest(maxTicks = 1)
	public void unsupportedLavaFlowDrainsToAir(final GameTestHelper helper) {
		assertVanillaFlowTick(helper, Fluids.LAVA, false);
	}

	@GameTest(maxTicks = 1)
	public void sourceNeighbourUpdatesVanillaWaterLevel(final GameTestHelper helper) {
		assertVanillaFlowTick(helper, Fluids.WATER, true);
	}

	@GameTest(maxTicks = 1)
	public void sourceNeighbourUpdatesVanillaLavaLevel(final GameTestHelper helper) {
		assertVanillaFlowTick(helper, Fluids.LAVA, true);
	}

	@GameTest(maxTicks = 1)
	public void drainingStoredWaterPreservesContainingBlock(final GameTestHelper helper) {
		assertStoredFlowDrains(helper, Fluids.WATER);
	}

	@GameTest(maxTicks = 1)
	public void drainingStoredLavaPreservesContainingBlock(final GameTestHelper helper) {
		assertStoredFlowDrains(helper, Fluids.LAVA);
	}

	private static BlockPos prepareCell(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final BlockPos pos = helper.absolutePos(new BlockPos(3, 2, 3));
		level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
		for (final Direction direction : Direction.Plane.HORIZONTAL) {
			level.setBlock(pos.relative(direction), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
		}
		return pos;
	}

	private static void assertVanillaFlowTick(
			final GameTestHelper helper,
			final FlowingFluid fluid,
			final boolean hasSource
	) {
		final var level = helper.getLevel();
		final BlockPos pos = prepareCell(helper);
		final var initial = fluid.getFlowing(1);
		level.setBlock(pos, initial.createLegacyBlock(), Block.UPDATE_ALL);
		if (hasSource) {
			level.setBlock(pos.west(), fluid.getSource().createLegacyBlock(), Block.UPDATE_ALL);
		}

		// Exercise both setBlockAndUpdate calls, not the stored-fluid HEAD cancellation.
		initial.tick(level, pos, level.getBlockState(pos));

		if (hasSource) {
			final var result = level.getFluidState(pos);
			helper.assertTrue(result.getType() == fluid, "Vanilla flow must retain its fluid type");
			helper.assertTrue(result.getAmount() > initial.getAmount(), "Source neighbour must replenish vanilla flow");
			helper.assertTrue(level.getFluidState(pos.west()).isSourceOfType(fluid), "The neighbour must remain a source of this fluid");
			helper.assertTrue(
					level.getBlockState(pos) == result.createLegacyBlock(),
					"Vanilla block state must match the updated fluid level"
			);
		} else {
			helper.assertTrue(level.getBlockState(pos).isAir(), "Unsupported vanilla flow must drain to air");
			helper.assertTrue(level.getFluidState(pos).isEmpty(), "Draining must not leave stored fluid behind");
		}
		helper.succeed();
	}

	private static void assertStoredFlowDrains(final GameTestHelper helper, final FlowingFluid fluid) {
		final var level = helper.getLevel();
		final BlockPos pos = prepareCell(helper);
		level.setBlock(pos, FluidloggedGameTestBootstrap.testBlock.defaultBlockState(), Block.UPDATE_ALL);
		final var initial = fluid.getFlowing(1);
		((LevelExtension) level).fluidloggable$setFluid(pos, initial, Block.UPDATE_ALL);

		initial.tick(level, pos, level.getBlockState(pos));

		helper.assertTrue(
				level.getBlockState(pos).is(FluidloggedGameTestBootstrap.testBlock),
				"Draining stored fluid must preserve the containing block"
		);
		helper.assertTrue(level.getFluidState(pos).isEmpty(), "Unsupported stored flow must drain");
		helper.succeed();
	}
}
