package dev.noiverre.cinder;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

public class FaintHeartItem extends Item {
    public FaintHeartItem(Settings settings) {
        super(settings);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        HeartData data = (HeartData) user;
        if (data.cinder$getPermanentHearts() + data.cinder$getTemporaryHearts() >= HeartsOfCinder.MAX_HEARTS) {
            return TypedActionResult.fail(stack);
        }
        return super.use(world, user, hand);
    }

    @Override
    public ItemStack finishUsing(ItemStack stack, World world, LivingEntity user) {
        ItemStack result = super.finishUsing(stack, world, user);
        if (user instanceof ServerPlayerEntity serverPlayer) {
            HeartData data = (HeartData) serverPlayer;
            if (data.cinder$getPermanentHearts() + data.cinder$getTemporaryHearts() < HeartsOfCinder.MAX_HEARTS) {
                data.cinder$setTemporaryHearts(data.cinder$getTemporaryHearts() + 1);
                HeartsOfCinder.refreshHearts(serverPlayer, true);
                serverPlayer.getWorld().playSound(null, serverPlayer.getBlockPos(), SoundEvents.ENTITY_PLAYER_BURP,
                        SoundCategory.PLAYERS, 0.7F, 0.8F);
            }
        }
        return result;
    }
}
