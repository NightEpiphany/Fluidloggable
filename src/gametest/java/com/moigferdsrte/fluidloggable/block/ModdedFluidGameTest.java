package com.moigferdsrte.fluidloggable.block;

import com.moigferdsrte.fluidloggable.extension.LevelExtension;
import com.moigferdsrte.fluidloggable.storage.StoredFluidData;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ModdedFluidGameTest {
	@GameTest(maxTicks = 1)
	public void placingAndBreakingSlabPreservesJuice(final GameTestHelper helper) {
		checkSlabPlacement(helper, FluidloggedGameTestBootstrap.blueJuice.getFlowing(4));
		checkSlabPlacement(helper, FluidloggedGameTestBootstrap.redJuice.getSource());
		helper.succeed();
	}

	private static void checkSlabPlacement(final GameTestHelper helper, final FluidState fluid) {
		final var level = helper.getLevel();
		final var pos = helper.absolutePos(new BlockPos(3, 2, 5));
		level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(pos, fluid.createLegacyBlock(), Block.UPDATE_ALL);
		final var player = helper.makeMockPlayer(GameType.CREATIVE);
		player.getAbilities().mayBuild = true;
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OAK_SLAB));
		final var hit = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false);
		Items.OAK_SLAB.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
		helper.assertTrue(level.getBlockState(pos).is(Blocks.OAK_SLAB), "Slab must be placed inside juice");
		helper.assertTrue(FluidloggedBlockStateSupport.isFluidlogged(level.getBlockState(pos)), "Slab must be marked");
		helper.assertTrue(level.getFluidState(pos) == fluid, "Placement must preserve the exact fluid state");
		final var container = (LiquidBlockContainer) level.getBlockState(pos).getBlock();
		helper.assertFalse(container.placeLiquid(level, pos, level.getBlockState(pos), Fluids.WATER.getSource()),
				"Direct water insertion must not erase stored juice");
		level.destroyBlock(pos, false);
		helper.assertTrue(level.getBlockState(pos) == fluid.createLegacyBlock(), "Break must release the original juice");
		level.setBlock(pos, Blocks.OAK_SLAB.defaultBlockState(), Block.UPDATE_ALL);
		helper.assertTrue(level.getFluidState(pos).isEmpty(), "A later dry block must not reveal stale juice");
	}

	@GameTest(maxTicks = 1)
	public void waterTaggedJuiceKeepsItsOwnBucket(final GameTestHelper helper) {
		final var juice = FluidloggedGameTestBootstrap.redJuice;
		helper.assertTrue(juice.getSource().is(FluidTags.WATER), "Fixture must be tagged as water");
		checkBucket(helper, juice);
		helper.succeed();
	}

	@GameTest(maxTicks = 1)
	public void tavernJuicePlacementAndBucketsWhenInstalled(final GameTestHelper helper) {
		if (FabricLoader.getInstance().isModLoaded("kaleidoscope_tavern")) {
			for (String name : new String[]{"grape", "ice_grape", "gold_grape", "green_grape", "sweet_berries", "glow_berries"}) {
				final var id = Identifier.fromNamespaceAndPath("kaleidoscope_tavern", name + "_juice");
				final var juice = (FlowingFluid) BuiltInRegistries.FLUID.get(id).orElseThrow().value();
				checkSlabPlacement(helper, juice.getSource());
				checkBucket(helper, juice);
			}
		}
		helper.succeed();
	}

	private static Player playerFacingBlock(final GameTestHelper helper, final BlockPos pos) {
		final var player = helper.makeMockPlayer(GameType.SURVIVAL);
		player.getAbilities().mayBuild = true;
		player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE).setBaseValue(4.5);
		player.setPos(pos.getX() - 2.5, pos.getY() - 0.82, pos.getZ() + 0.5);
		player.setYRot(-90.0F);
		player.setYHeadRot(-90.0F);
		player.setXRot(0.0F);
		player.setShiftKeyDown(true);
		return player;
	}

	@GameTest(maxTicks = 1)
	public void bucketsCannotDrainFlowOrBucketlessSources(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final var pos = helper.absolutePos(new BlockPos(4, 2, 3));
		level.setBlock(pos, Blocks.OAK_SLAB.defaultBlockState(), Block.UPDATE_ALL);
		final var player = playerFacingBlock(helper, pos);
		for (var fluid : java.util.List.of(FluidloggedGameTestBootstrap.blueJuice.getSource(),
				FluidloggedGameTestBootstrap.redJuice.getFlowing(6))) {
			((LevelExtension) level).fluidloggable$setFluid(pos, fluid, Block.UPDATE_ALL);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
			final var result = Items.BUCKET.use(level, player, InteractionHand.MAIN_HAND);
			helper.assertFalse(result.consumesAction(), "A bucket must not collect this fluid");
			helper.assertTrue(level.getFluidState(pos) == fluid, "Failed pickup must preserve the exact fluid");
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 1)
	public void fluidChangesKeepMarkersExclusive(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final var storage = (LevelExtension) level;
		final var pos = helper.absolutePos(new BlockPos(3, 2, 3));
		level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
		helper.assertFalse(storage.fluidloggable$setFluid(pos, FluidloggedGameTestBootstrap.redJuice.getSource(), Block.UPDATE_ALL),
				"Unsupported hosts must reject writes");
		level.setBlock(pos, FluidloggedGameTestBootstrap.testBlock.defaultBlockState(), Block.UPDATE_ALL);
		for (var fluid : java.util.List.of(Fluids.WATER.getSource(), FluidloggedGameTestBootstrap.redJuice.getFlowing(3),
				FluidloggedGameTestBootstrap.blueJuice.getSource(), Fluids.LAVA.getFlowing(2), Fluids.EMPTY.defaultFluidState())) {
			helper.assertTrue(storage.fluidloggable$setFluid(pos, fluid, Block.UPDATE_ALL), "Fluid switch failed");
			final var state = level.getBlockState(pos);
			helper.assertTrue(level.getFluidState(pos) == fluid, "Fluid switch lost its type or level");
			helper.assertTrue(WaterloggableBlockSupport.isWaterlogged(state) == (fluid.getType() == Fluids.WATER), "Wrong water flag");
			helper.assertTrue(LavaloggableBlockSupport.isLavalogged(state) == (fluid.getType() == Fluids.LAVA), "Wrong lava flag");
			helper.assertTrue(FluidloggedBlockStateSupport.isFluidlogged(state) == (!fluid.isEmpty()
					&& fluid.getType() != Fluids.WATER && fluid.getType() != Fluids.LAVA), "Wrong modded fluid flag");
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 1)
	public void differentStoredJuicesCannotDisplaceOneAnother(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final var pos = helper.absolutePos(new BlockPos(3, 2, 3));
		final var red = FluidloggedGameTestBootstrap.redJuice.getSource();
		final var blue = FluidloggedGameTestBootstrap.blueJuice.getFlowing(4);
		for (final var target : new BlockPos[]{pos, pos.above()}) {
			level.setBlock(target, FluidloggedGameTestBootstrap.testBlock.defaultBlockState(), Block.UPDATE_ALL);
			((LevelExtension) level).fluidloggable$setFluid(target, target == pos ? blue : red, Block.UPDATE_ALL);
		}
		red.tick(level, pos.above(), level.getBlockState(pos.above()));
		helper.assertTrue(level.getFluidState(pos) == blue, "Juice from above must not overwrite a different stored juice");
		helper.succeed();
	}

	@GameTest(maxTicks = 120)
	public void glowingFluidLightsItsHostAndCountsForHeightmaps(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final var pos = helper.absolutePos(new BlockPos(3, 2, 3));
		for (var direction : Direction.values()) {
			level.setBlock(pos.relative(direction), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
		}
		level.setBlock(pos, FluidloggedGameTestBootstrap.testBlock.defaultBlockState(), Block.UPDATE_ALL);
		final var fluid = FluidloggedGameTestBootstrap.blueJuice.getSource();
		((LevelExtension) level).fluidloggable$setFluid(pos, fluid, Block.UPDATE_ALL);
		helper.assertTrue(Heightmap.Types.MOTION_BLOCKING.isOpaque().test(level.getBlockState(pos))
				&& Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.isOpaque().test(level.getBlockState(pos)),
				"Both heightmaps must recognize a modded fluid in a non-solid block");
		helper.succeedWhen(() -> helper.assertTrue(level.getBrightness(LightLayer.BLOCK, pos) == 11,
				"A luminous fluid must emit the light of its world block"));
	}

	@GameTest(maxTicks = 1)
	public void missingFluidDoesNotLeaveGhostMarker(final GameTestHelper helper) {
		final var section = new LevelChunkSection(helper.getLevel().palettedContainerFactory());
		final var slab = Blocks.OAK_SLAB.defaultBlockState();
		section.setBlockState(1, 2, 3, slab.setValue(FluidloggedBlockStateSupport.FLUIDLOGGED, true));
		final var tag = new CompoundTag();
		final var data = new CompoundTag();
		final var missing = new CompoundTag();
		missing.putString("id", "missingmod:juice");
		final var palette = new net.minecraft.nbt.ListTag();
		palette.add(missing);
		data.putInt("version", 2);
		data.put("palette", palette);
		data.putIntArray("entries", new int[]{0x123, 0});
		tag.put("fluidloggable:stored_fluids", data);
		StoredFluidData.read(tag, section);
		helper.assertTrue(section.getBlockState(1, 2, 3) == slab && section.getFluidState(1, 2, 3).isEmpty(),
				"Missing fluids must leave a dry block");
		helper.succeed();
	}

	private static void checkBucket(final GameTestHelper helper, final FlowingFluid juice) {
		final var level = helper.getLevel();
		final var pos = helper.absolutePos(new BlockPos(4, 2, 3));
		level.setBlock(pos, FluidloggedGameTestBootstrap.testBlock.defaultBlockState(), Block.UPDATE_ALL);
		final var player = playerFacingBlock(helper, pos);
		final var bucket = BuiltInRegistries.ITEM.getValueOrThrow(juice.getBucket());
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(bucket));
		bucket.use(level, player, InteractionHand.MAIN_HAND);
		final var state = level.getBlockState(pos);
		helper.assertTrue(FluidloggedBlockStateSupport.isFluidlogged(state), "Bucket must set the modded-fluid property");
		helper.assertFalse(WaterloggableBlockSupport.isWaterlogged(state) || LavaloggableBlockSupport.isLavalogged(state),
				"Vanilla properties must be clear");
		helper.assertTrue(level.getFluidState(pos) == juice.getSource(), "Bucket must place the exact source");
		level.setBlock(pos, state.setValue(BlockStateProperties.POWERED, true), Block.UPDATE_ALL);
		helper.assertTrue(level.getFluidState(pos) == juice.getSource(), "Power changes must preserve juice");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
		final var result = Items.BUCKET.use(level, player, InteractionHand.MAIN_HAND);
		helper.assertTrue(result instanceof net.minecraft.world.InteractionResult.Success success
				&& success.heldItemTransformedTo() != null && success.heldItemTransformedTo().is(bucket), "Pickup must return the registered bucket");
		helper.assertTrue(level.getFluidState(pos).isEmpty() && !FluidloggedBlockStateSupport.hasFluid(level.getBlockState(pos)),
				"Pickup must clear both the stored state and its marker");
	}

	@GameTest(maxTicks = 1)
	public void exactJuicesSurviveChunkSaveAndPacket(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final var pos = helper.absolutePos(new BlockPos(3, 2, 3));
		final var first = FluidloggedGameTestBootstrap.redJuice.getSource();
		final var second = FluidloggedGameTestBootstrap.blueJuice.getFlowing(3);
		final var other = (pos.getX() & 15) == 15 ? pos.west() : pos.east();
		for (final var target : new BlockPos[]{pos, other}) {
			level.setBlock(target, Blocks.OAK_SLAB.defaultBlockState(), Block.UPDATE_ALL);
			((LevelExtension) level).fluidloggable$setFluid(target, target == pos ? first : second, Block.UPDATE_ALL);
		}
		helper.assertTrue(level.getBlockState(pos) == level.getBlockState(other), "Different juices must share the same block state");
		helper.assertFalse(FluidloggedBlockStateSupport.containsFluid(level, pos, level.getBlockState(pos), second.getType()),
				"Matching flags must not mix juice identities");
		final var data = SerializableChunkData.copyOf(level, level.getChunkAt(pos)).write();
		final var parsed = SerializableChunkData.parse(level, level.palettedContainerFactory(), data);
		final var section = parsed.sectionData().stream().filter(s -> s.y() == (pos.getY() >> 4))
				.findFirst().orElseThrow().chunkSection();
		final var packet = new FriendlyByteBuf(Unpooled.buffer());
		final var received = new LevelChunkSection(level.palettedContainerFactory());
		try {
			section.write(packet);
			received.read(packet);
		} finally {
			packet.release();
		}
		for (var copy : new LevelChunkSection[]{section, received}) {
			helper.assertTrue(copy.getFluidState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15) == first, "Source lost");
			helper.assertTrue(copy.getFluidState(other.getX() & 15, other.getY() & 15, other.getZ() & 15) == second, "Flow lost");
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 1)
	public void legacySaveLoadsVanillaFlow(final GameTestHelper helper) {
		final var section = new LevelChunkSection(helper.getLevel().palettedContainerFactory());
		section.setBlockState(1, 2, 3, Blocks.OAK_SLAB.defaultBlockState());
		final var tag = new CompoundTag();
		final var lava = Fluids.LAVA.getFlowing(5);
		tag.putIntArray("fluidloggable:stored_fluids", new int[]{0x123, Fluid.FLUID_STATE_REGISTRY.getId(lava)});
		StoredFluidData.read(tag, section);
		helper.assertTrue(section.getFluidState(1, 2, 3) == lava, "Legacy numeric fluid IDs must still load");
		helper.succeed();
	}
}
