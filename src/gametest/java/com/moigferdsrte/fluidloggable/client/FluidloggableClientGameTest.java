package com.moigferdsrte.fluidloggable.client;

import com.moigferdsrte.fluidloggable.block.FluidloggedBlockStateSupport;
import com.moigferdsrte.fluidloggable.block.FluidloggedGameTestBootstrap;
import com.moigferdsrte.fluidloggable.extension.LevelExtension;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;

public final class FluidloggableClientGameTest implements FabricClientGameTest, ClientModInitializer {
	@Override
	public void onInitializeClient() {
		final var model = new FluidModel.Unbaked(
				new Material(Identifier.withDefaultNamespace("block/water_still")),
				new Material(Identifier.withDefaultNamespace("block/water_flow")), null, null);
		FluidRenderingRegistry.register(FluidloggedGameTestBootstrap.redJuice, model);
		FluidRenderingRegistry.register(FluidloggedGameTestBootstrap.blueJuice, model);
	}

	@Override
	public void runTest(final ClientGameTestContext context) {
		try (final var world = context.worldBuilder().create()) {
			final var connection = world.getConnection();
			connection.waitForChunksDownload();
			context.waitForScreen(null);
			final var juice = (FlowingFluid) BuiltInRegistries.FLUID
					.get(Identifier.parse("kaleidoscope_tavern:grape_juice"))
					.map(holder -> holder.value()).orElse(FluidloggedGameTestBootstrap.redJuice);
			final var waterPos = world.getServer().computeOnServer(server -> {
				final var level = connection.getServerLevel();
				final var pos = connection.getServerPlayer().blockPosition().offset(0, 0, 4);
				final var lavaPos = pos.east(3);
				for (int x = -4; x <= 4; x++) {
					for (int z = -1; z <= 1; z++) {
						if (z != 0 || (x != -3 && x != 0 && x != 3)) {
							level.setBlock(pos.offset(x, 0, z), Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
						}
					}
				}
				level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(lavaPos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(pos, Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(lavaPos, Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);
				final var fluids = (LevelExtension) level;
				fluids.fluidloggable$setFluid(pos, Fluids.WATER.getSource(), Block.UPDATE_ALL);
				fluids.fluidloggable$setFluid(lavaPos, Fluids.LAVA.getSource(), Block.UPDATE_ALL);
				final var juicePos = pos.west(3);
				level.setBlock(juicePos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(juicePos, Blocks.OAK_SLAB.defaultBlockState(), Block.UPDATE_ALL);
				fluids.fluidloggable$setFluid(juicePos, juice.getSource(), Block.UPDATE_ALL);
				return pos;
			});
			final var lavaPos = waterPos.east(3);
			final var juicePos = waterPos.west(3);
			context.runOnClient(client -> {
				final var player = connection.getClientPlayer();
				player.setYRot(0.0F);
				player.setYHeadRot(0.0F);
				player.setXRot(20.0F);
			});
			context.waitFor(client -> client.level != null
					&& client.level.getBlockState(juicePos).is(Blocks.OAK_SLAB)
					&& FluidloggedBlockStateSupport.isFluidlogged(client.level.getBlockState(juicePos))
					&& client.level.getFluidState(juicePos).isSourceOfType(juice)
					&& client.level.getBlockState(waterPos).is(Blocks.TORCH)
					&& client.level.getFluidState(waterPos).isSourceOfType(Fluids.WATER)
					&& client.level.getBlockState(lavaPos).is(Blocks.TORCH)
					&& client.level.getFluidState(lavaPos).isSourceOfType(Fluids.LAVA));
			// Neither change touches the block palette. Only the fluid packet can update the client.
			for (var next : java.util.List.of(FluidloggedGameTestBootstrap.blueJuice.getFlowing(5), juice.getSource())) {
				world.getServer().runOnServer(server -> ((LevelExtension) connection.getServerLevel())
						.fluidloggable$setFluid(juicePos, next, Block.UPDATE_ALL));
				context.waitFor(client -> client.level != null && client.level.getFluidState(juicePos) == next);
			}
			context.waitTicks(20);
			connection.waitForChunksRender();
			context.waitTicks(4);
			final boolean sodium = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sodium");
			context.takeScreenshot(sodium ? "fluidloggable-sodium" : "fluidloggable-vanilla");

			// Reuse the glass trough. Only the source is placed, the game fills the dry hosts.
			final var ichor = (FlowingFluid) BuiltInRegistries.FLUID.get(Identifier.parse("the_sift:ichor"))
					.orElseThrow().value();
			world.getServer().runOnServer(server -> {
				final var level = connection.getServerLevel();
				for (int x = -3; x <= 3; x++) {
					level.setBlock(waterPos.east(x), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				}
				for (int x = -3; x <= 3; x++) {
					final Block host = switch (x) {
						case 2 -> Blocks.OAK_SLAB;
						case 1 -> Blocks.OAK_FENCE;
						case 0 -> Blocks.TORCH;
						case -1 -> Blocks.IRON_BARS;
						default -> Blocks.AIR;
					};
					level.setBlock(waterPos.east(x), host.defaultBlockState(), Block.UPDATE_ALL);
				}
				level.setBlock(lavaPos, ichor.getSource().createLegacyBlock(), Block.UPDATE_ALL);
			});
			context.waitFor(client -> client.level != null
					&& client.level.getBlockState(waterPos.east(2)).is(Blocks.OAK_SLAB)
					&& client.level.getFluidState(waterPos.east(2)) == ichor.getFlowing(6)
					&& client.level.getBlockState(waterPos.east()).is(Blocks.OAK_FENCE)
					&& client.level.getFluidState(waterPos.east()) == ichor.getFlowing(5)
					&& client.level.getBlockState(waterPos).is(Blocks.TORCH)
					&& client.level.getFluidState(waterPos) == ichor.getFlowing(4)
					&& client.level.getBlockState(waterPos.west()).is(Blocks.IRON_BARS)
					&& client.level.getFluidState(waterPos.west()) == ichor.getFlowing(3)
					&& client.level.getFluidState(juicePos) == ichor.getFlowing(1));
			connection.waitForChunksRender();
			context.waitTicks(10);
			context.takeScreenshot(sodium ? "ichor-sodium" : "ichor-vanilla");
		}
	}
}
