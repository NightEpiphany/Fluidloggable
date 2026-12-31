package com.moigferdsrte.fluidloggable.mixin.placement;

import com.moigferdsrte.fluidloggable.Fluidloggable;
import com.moigferdsrte.fluidloggable.block.FluidloggedBlockStateSupport;
import com.moigferdsrte.fluidloggable.block.LavaloggableBlockSupport;
import com.moigferdsrte.fluidloggable.extension.LevelExtension;
import com.moigferdsrte.fluidloggable.flowing.WorldFluidSupport;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BucketItem.class)
public abstract class BucketItemMixin extends Item {
    @Shadow
    @Final
    protected Fluid content;

    protected BucketItemMixin(final Properties properties) {
        super(properties);
    }

    @Shadow
    public abstract ClipContext.Fluid getFluidContext();

    @Shadow
    public abstract void checkExtraContent(LivingEntity user, Level level, ItemStack itemStack, BlockPos pos);

    @Shadow
    protected abstract void playEmptySound(LivingEntity user, LevelAccessor level, BlockPos pos);

    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void fluidloggable$fillExistingBlock(
            final Level level,
            final Player player,
            final InteractionHand hand,
            final CallbackInfoReturnable<InteractionResult> cir
    ) {
        if (this.content == Fluids.EMPTY && fluidloggable$tryPickupStoredFluid(level, player, hand, cir)) {
            return;
        }

        if (!(this.content instanceof FlowingFluid flowing) || !WorldFluidSupport.isSupportedFluid(flowing)) {
            return;
        }

        final ItemStack stack = player.getItemInHand(hand);
        final BlockHitResult hit = getPlayerPOVHitResult(level, player, this.getFluidContext());
        if (hit.getType() != HitResult.Type.BLOCK) {
            return;
        }

        final BlockPos hitPos = hit.getBlockPos();
        final Direction direction = hit.getDirection();
        final BlockPos adjacentPos = hitPos.relative(direction);
        if (!level.mayInteract(player, hitPos)
                || !player.mayUseItemAt(adjacentPos, direction, stack)) {
            cir.setReturnValue(InteractionResult.FAIL);
            return;
        }

        final BlockState hitState = level.getBlockState(hitPos);
        if (this.content == Fluids.WATER && (LavaloggableBlockSupport.isLavalogged(hitState) || FluidloggedBlockStateSupport.isFluidlogged(hitState))) {
            cir.setReturnValue(InteractionResult.FAIL);
            return;
        }
        if (this.content == Fluids.WATER && hitState.getBlock() instanceof LiquidBlockContainer) {
            return;
        }

        final boolean fillHit = FluidloggedBlockStateSupport.canPlaceFluid(level, hitPos, hitState, this.content);
        final BlockPos placementPos = fillHit ? hitPos : adjacentPos;
        if (!fillHit) {
            final BlockState adjacent = level.getBlockState(placementPos);
            if (this.content == Fluids.WATER && (LavaloggableBlockSupport.isLavalogged(adjacent)
                    || FluidloggedBlockStateSupport.isFluidlogged(adjacent))) {
                cir.setReturnValue(InteractionResult.FAIL);
                return;
            }
            if (this.content == Fluids.WATER && adjacent.getBlock() instanceof LiquidBlockContainer
                    || !FluidloggedBlockStateSupport.canPlaceFluid(level, placementPos, adjacent, this.content)) {
                return;
            }
        }

        if (this.content == Fluids.WATER
                && level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, placementPos)) {
            fluidloggable$evaporateWater(level, player, placementPos);
        } else {
            if (!((LevelExtension) level).fluidloggable$setFluid(placementPos, flowing.getSource(),
                    Block.UPDATE_ALL | Fluidloggable.UPDATE_SCHEDULE_FLUID_TICK)) {
                cir.setReturnValue(InteractionResult.FAIL);
                return;
            }
            this.playEmptySound(player, level, placementPos);
        }

        this.checkExtraContent(player, level, stack, placementPos);
        if (player instanceof ServerPlayer serverPlayer) {
            CriteriaTriggers.PLACED_BLOCK.trigger(serverPlayer, placementPos, stack);
        }
        player.awardStat(Stats.ITEM_USED.get((BucketItem) (Object) this));

        final ItemStack result = ItemUtils.createFilledResult(
                stack,
                player,
                BucketItem.getEmptySuccessItem(stack, player)
        );
        cir.setReturnValue(InteractionResult.SUCCESS.heldItemTransformedTo(result));
    }

    @Unique
    private boolean fluidloggable$tryPickupStoredFluid(
            final Level level,
            final Player player,
            final InteractionHand hand,
            final CallbackInfoReturnable<InteractionResult> cir
    ) {
        final ItemStack stack = player.getItemInHand(hand);
        final BlockHitResult hit = getPlayerPOVHitResult(level, player, this.getFluidContext());
        if (hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }

        final BlockPos pos = hit.getBlockPos();
        final Direction direction = hit.getDirection();
        if (!level.mayInteract(player, pos)
                || !player.mayUseItemAt(pos.relative(direction), direction, stack)) {
            cir.setReturnValue(InteractionResult.FAIL);
            return true;
        }

        final BlockState state = level.getBlockState(pos);
        final FluidState fluidState = level.getFluidState(pos);
        final Fluid storedFluid = fluidState.getType();
        if (!FluidloggedBlockStateSupport.containsFluid(level, pos, state, storedFluid)) {
            return false;
        }

        final var bucket = WorldFluidSupport.pickupItem(fluidState);
        if (bucket == Items.AIR) {
            cir.setReturnValue(InteractionResult.FAIL);
            return true;
        }

        if (!((LevelExtension) level).fluidloggable$setFluid(pos, Fluids.EMPTY.defaultFluidState(), Block.UPDATE_ALL)) {
            cir.setReturnValue(InteractionResult.FAIL);
            return true;
        }
        if (!level.getBlockState(pos).canSurvive(level, pos)) {
            level.destroyBlock(pos, true);
        }

        player.awardStat(Stats.ITEM_USED.get((BucketItem) (Object) this));
        storedFluid.getPickupSound().ifPresent(sound -> player.playSound(sound, 1.0F, 1.0F));
        level.gameEvent(player, GameEvent.FLUID_PICKUP, pos);

        final ItemStack filledBucket = new ItemStack(bucket);
        final ItemStack result = ItemUtils.createFilledResult(stack, player, filledBucket);
        if (player instanceof ServerPlayer serverPlayer) {
            CriteriaTriggers.FILLED_BUCKET.trigger(serverPlayer, filledBucket);
        }

        cir.setReturnValue(InteractionResult.SUCCESS.heldItemTransformedTo(result));
        return true;
    }

    @Unique
    private static void fluidloggable$evaporateWater(final Level level, final Player player, final BlockPos pos) {
        final int x = pos.getX();
        final int y = pos.getY();
        final int z = pos.getZ();
        final RandomSource random = level.getRandom();
        level.playSound(player, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5F, 2.6F + (random.nextFloat() - random.nextFloat()) * 0.8F);

        for (int index = 0; index < 8; index++) {
            level.addParticle(ParticleTypes.LARGE_SMOKE, x + random.nextFloat(), y + random.nextFloat(), z + random.nextFloat(), 0.0, 0.0, 0.0);
        }
    }
}
