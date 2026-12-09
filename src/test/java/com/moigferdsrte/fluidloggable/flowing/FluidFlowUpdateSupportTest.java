package com.moigferdsrte.fluidloggable.flowing;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FluidFlowUpdateSupportTest {
	static {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void unchangedWaterAndLavaDoNotWakeSettledNeighbours() {
		for (var fluid : new net.minecraft.world.level.material.FlowingFluid[] {Fluids.WATER, Fluids.LAVA}) {
			var source = fluid.getSource();
			assertFalse(FluidFlowUpdateSupport.shouldReplaceStoredFluid(source, source));
			for (int amount = 1; amount <= 8; amount++) {
				var flow = fluid.getFlowing(amount);
				assertFalse(FluidFlowUpdateSupport.shouldReplaceStoredFluid(flow, flow));
			}
		}
	}

	@Test
	void changedLevelAndFallingStateStillPropagate() {
		assertTrue(FluidFlowUpdateSupport.shouldReplaceStoredFluid(
				Fluids.WATER.getFlowing(4), Fluids.WATER.getFlowing(5)));
		assertTrue(FluidFlowUpdateSupport.shouldReplaceStoredFluid(
				Fluids.WATER.getFlowing(7), Fluids.WATER.getFlowing(8)));
		assertFalse(Fluids.WATER.getFlowing(7).isFalling());
		assertTrue(Fluids.WATER.getFlowing(8).isFalling());
		assertTrue(Fluids.WATER.getSource().isSourceOfType(Fluids.WATER));
		assertFalse(Fluids.WATER.getFlowing(8).isSourceOfType(Fluids.WATER));
		assertTrue(FluidFlowUpdateSupport.shouldReplaceStoredFluid(
				Fluids.LAVA.getFlowing(4), Fluids.LAVA.getSource()));
	}

	@Test
	void emptyContainersFillButOtherFluidsAreNotOverwritten() {
		assertTrue(FluidFlowUpdateSupport.shouldReplaceStoredFluid(
				Fluids.EMPTY.defaultFluidState(), Fluids.WATER.getFlowing(7)));
		assertFalse(FluidFlowUpdateSupport.shouldReplaceStoredFluid(
				Fluids.LAVA.getSource(), Fluids.WATER.getFlowing(7)));
		assertFalse(FluidFlowUpdateSupport.shouldReplaceStoredFluid(
				Fluids.WATER.getSource(), Fluids.LAVA.getFlowing(7)));
	}
}
