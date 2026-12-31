package com.moigferdsrte.fluidloggable.block;

import com.moigferdsrte.fluidloggable.flowing.WorldFluidSupport;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FluidloggedBlockStateSupportTest {
	static {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static final StateDefinition<Block, BlockState> TEST_STATES =
			new StateDefinition.Builder<Block, BlockState>(Blocks.STONE)
					.add(
							WaterloggableBlockSupport.WATERLOGGED,
							LavaloggableBlockSupport.LAVALOGGED,
							BlockStateProperties.POWERED
					)
					.create(Block::defaultBlockState, BlockState::new);

	private static BlockState state(final boolean waterlogged, final boolean lavalogged) {
		return TEST_STATES.any()
				.setValue(WaterloggableBlockSupport.WATERLOGGED, waterlogged)
				.setValue(LavaloggableBlockSupport.LAVALOGGED, lavalogged)
				.setValue(BlockStateProperties.POWERED, false);
	}

	@Test
	void normalizesDoubleTrueToLavaOnly() {
		final BlockState normalized = FluidloggedBlockStateSupport.normalize(state(true, true));
		assertFalse(normalized.getValue(WaterloggableBlockSupport.WATERLOGGED));
		assertTrue(normalized.getValue(LavaloggableBlockSupport.LAVALOGGED));
	}

	@Test
	void effectiveFluidPrefersLavaOverWater() {
		assertSame(
				Fluids.LAVA.getSource(),
				FluidloggedBlockStateSupport.getFluidState(state(true, true), Fluids.EMPTY.defaultFluidState())
		);
	}

	@Test
	void withFluidSelectsExactlyOneProperty() {
		assertEquals(
				state(true, false),
				FluidloggedBlockStateSupport.withFluid(state(false, false), Fluids.WATER.getSource())
		);
		assertEquals(
				state(false, true),
				FluidloggedBlockStateSupport.withFluid(state(true, false), Fluids.LAVA.getSource())
		);
		assertEquals(
				state(false, false),
				FluidloggedBlockStateSupport.withFluid(state(true, true), Fluids.EMPTY.defaultFluidState())
		);
		assertEquals(
				state(true, false),
				FluidloggedBlockStateSupport.withFluid(state(false, false), Fluids.WATER.getFlowing(5))
		);
		assertEquals(
				state(false, true),
				FluidloggedBlockStateSupport.withFluid(state(false, false), Fluids.LAVA.getFlowing(4))
		);
	}

	@Test
	void preservesBothPropertiesAndNormalizes() {
		assertEquals(
				state(false, true),
				FluidloggedBlockStateSupport.preserveFluidlogged(state(true, true), state(false, false))
		);
	}

	@Test
	void lavaCanReplaceWaterButWaterCannotReplaceLava() {
		assertTrue(FluidloggedBlockStateSupport.canPlaceFluid(state(true, false), Fluids.LAVA));
		assertFalse(FluidloggedBlockStateSupport.canPlaceFluid(state(false, true), Fluids.WATER));
		assertFalse(FluidloggedBlockStateSupport.canPlaceFluid(state(true, false), Fluids.WATER));
		assertFalse(FluidloggedBlockStateSupport.canPlaceFluid(state(false, true), Fluids.LAVA));
		assertFalse(FluidloggedBlockStateSupport.canPlaceFluid(state(false, false), Fluids.EMPTY));
	}

	@Test
	void recognizesTheEffectiveStoredFluid() {
		assertTrue(FluidloggedBlockStateSupport.matchesFluidProperty(state(true, false), Fluids.WATER));
		assertTrue(FluidloggedBlockStateSupport.matchesFluidProperty(state(false, true), Fluids.LAVA));
		assertFalse(FluidloggedBlockStateSupport.matchesFluidProperty(state(true, true), Fluids.WATER));
	}

	@Test
	void recognizesOnlySupportedVanillaFluidFamilies() {
		assertTrue(WorldFluidSupport.isSupportedFluid(Fluids.WATER));
		assertTrue(WorldFluidSupport.isSupportedFluid(Fluids.LAVA));
		assertFalse(WorldFluidSupport.isSupportedFluid(Fluids.EMPTY));
	}

	@Test
	void selectsExactStoredFluidForRenderingOnlyWhenStateContainsIt() {
		final FluidState flowingLava = Fluids.LAVA.getFlowing(3);
		final FluidState flowingWater = Fluids.WATER.getFlowing(5);
		final FluidState empty = Fluids.EMPTY.defaultFluidState();

		assertSame(
				flowingLava,
				FluidloggedBlockStateSupport.selectFluidForRendering(state(false, true), flowingLava, empty)
		);
		assertSame(
				flowingWater,
				FluidloggedBlockStateSupport.selectFluidForRendering(state(true, false), flowingWater, empty)
		);
		assertSame(
				empty,
				FluidloggedBlockStateSupport.selectFluidForRendering(state(false, false), flowingLava, empty)
		);
	}

	@Test
	void detectsOnlyChangesAcrossTheLavaLightBoundary() {
		final FluidState empty = Fluids.EMPTY.defaultFluidState();
		final FluidState sourceLava = Fluids.LAVA.getSource();
		final FluidState flowingLava = Fluids.LAVA.getFlowing(3);

		assertTrue(FluidloggedBlockStateSupport.hasDifferentLightEmission(empty, sourceLava));
		assertTrue(FluidloggedBlockStateSupport.hasDifferentLightEmission(sourceLava, empty));
		assertFalse(FluidloggedBlockStateSupport.hasDifferentLightEmission(sourceLava, flowingLava));
		assertFalse(FluidloggedBlockStateSupport.hasDifferentLightEmission(empty, Fluids.WATER.getSource()));
	}

	@Test
	void ignoresOnlyFluidloggedPropertiesWhenComparingStates() {
		assertFalse(FluidloggedBlockStateSupport.hasNonFluidloggedStateChange(
				state(false, true),
				state(false, false)
		));
		assertTrue(FluidloggedBlockStateSupport.hasNonFluidloggedStateChange(
				state(false, true),
				state(false, false).setValue(BlockStateProperties.POWERED, true)
		));
	}

	@Test
	void addsLavaloggedOnlyWhenWaterloggedIsNewAndLavaIsAbsent() {
		assertTrue(FluidloggedBlockStateSupport.shouldAddLavalogged(
				new net.minecraft.world.level.block.state.properties.Property<?>[] {
						WaterloggableBlockSupport.WATERLOGGED
				}
		));
		assertFalse(FluidloggedBlockStateSupport.shouldAddLavalogged(
				new net.minecraft.world.level.block.state.properties.Property<?>[] {
						WaterloggableBlockSupport.WATERLOGGED,
						LavaloggableBlockSupport.LAVALOGGED
				}
		));
		assertFalse(FluidloggedBlockStateSupport.shouldAddLavalogged(
				new net.minecraft.world.level.block.state.properties.Property<?>[] {
						BlockStateProperties.POWERED
				}
		));
	}

	@Test
	void blockDefaultsAlwaysClearLavaloggedOnly() {
		final BlockState generatedDefault = TEST_STATES.any();
		assertTrue(generatedDefault.getValue(LavaloggableBlockSupport.LAVALOGGED));

		final BlockState dryDefault = FluidloggedBlockStateSupport.withDefaultLavaloggedFalse(generatedDefault);

		assertFalse(dryDefault.getValue(LavaloggableBlockSupport.LAVALOGGED));
		assertEquals(
				generatedDefault.getValue(WaterloggableBlockSupport.WATERLOGGED),
				dryDefault.getValue(WaterloggableBlockSupport.WATERLOGGED)
		);
		assertEquals(
				generatedDefault.getValue(BlockStateProperties.POWERED),
				dryDefault.getValue(BlockStateProperties.POWERED)
		);
		assertSame(
				Blocks.STONE.defaultBlockState(),
				FluidloggedBlockStateSupport.withDefaultLavaloggedFalse(Blocks.STONE.defaultBlockState())
		);
	}
}
