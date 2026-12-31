package com.moigferdsrte.fluidloggable.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;

final class TestJuiceFluid extends FlowingFluid {
	private final LiquidBlock block;

	static FlowingFluid register(final String name, final boolean hasBucket) {
		final Identifier id = Identifier.fromNamespaceAndPath("fluidloggable-gametest", name);
		final ResourceKey<Item> bucket = ResourceKey.create(Registries.ITEM, id.withSuffix("_bucket"));
		final Properties properties = Properties.of();
		if (hasBucket) {
			properties.bucketItem(bucket);
		}
		final TestJuiceFluid fluid = new TestJuiceFluid(properties, id, hasBucket ? 0 : 11);
		Registry.register(BuiltInRegistries.FLUID, id, fluid);
		Registry.register(BuiltInRegistries.BLOCK, id, fluid.block);
		if (hasBucket) {
			Registry.register(BuiltInRegistries.ITEM, bucket, new BucketItem(fluid, new Item.Properties().setId(bucket)));
		}
		return fluid;
	}

	private TestJuiceFluid(final Properties properties, final Identifier id, final int emission) {
		super(properties);
		block = new LiquidBlock(this, BlockBehaviour.Properties.ofFullCopy(Blocks.WATER)
				.lightLevel(state -> emission).setId(ResourceKey.create(Registries.BLOCK, id)));
	}

	@Override
	protected BlockState createLegacyBlock(final FluidState state) {
		return block.defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state));
	}

	@Override
	protected boolean canBeReplacedWith(final FluidState state, final BlockGetter level, final BlockPos pos,
			final FluidState replacement, final Direction direction) {
		return direction == Direction.DOWN && replacement.getType() != this;
	}

	@Override
	protected boolean canConvertToSource(final ServerLevel level) {
		return false;
	}

	@Override
	protected int getSlopeFindDistance(final LevelReader level) {
		return 4;
	}

	@Override
	protected int getDropOff(final LevelReader level) {
		return 1;
	}

	@Override
	public int getTickDelay(final LevelReader level) {
		return 5;
	}
}
