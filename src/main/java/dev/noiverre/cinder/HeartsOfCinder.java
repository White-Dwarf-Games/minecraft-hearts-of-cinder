package dev.noiverre.cinder;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.FoodComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.world.GameMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class HeartsOfCinder implements ModInitializer {
    public static final String MOD_ID = "hearts_of_cinder";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final Identifier HUD_SYNC_PACKET = new Identifier(MOD_ID, "heart_hud_sync");
    private static final UUID HEALTH_MODIFIER_ID = UUID.fromString("cc6e225d-1333-4cf3-928b-7c54bb430a2a");
    private static final Map<UUID, Long> SLEEP_START_TICKS = new ConcurrentHashMap<>();

    public static final Item FAINT_HEART = Registry.register(Registries.ITEM,
            new Identifier(MOD_ID, "faint_heart"), new FaintHeartItem(new Item.Settings().maxCount(16)
                    .food(new FoodComponent.Builder().hunger(0).saturationModifier(0.0F).alwaysEdible().build())));
    public static final net.minecraft.recipe.RecipeSerializer<ConfigurableFaintHeartRecipe> FAINT_HEART_RECIPE_SERIALIZER =
            Registry.register(Registries.RECIPE_SERIALIZER, new Identifier(MOD_ID, "configurable_shaped"),
                    new ConfigurableFaintHeartRecipe.Serializer());

    @Override
    public void onInitialize() {
        CinderConfig.load(LOGGER);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.INGREDIENTS).register(entries -> entries.add(FAINT_HEART));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendHeartHudState(handler.getPlayer()));

        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            HeartData oldData = (HeartData) oldPlayer;
            HeartData newData = (HeartData) newPlayer;
            newData.cinder$setPermanentHearts(oldData.cinder$getPermanentHearts());
            newData.cinder$setTemporaryHearts(oldData.cinder$getTemporaryHearts());
            newData.cinder$setSleepProgress(oldData.cinder$getSleepProgress());
            if (!alive) {
                if (newData.cinder$getTemporaryHearts() > 0) {
                    newData.cinder$setTemporaryHearts(0);
                } else if (newData.cinder$getPermanentHearts() > 0) {
                    newData.cinder$setPermanentHearts(newData.cinder$getPermanentHearts() - 1);
                }
                newData.cinder$setSleepProgress(0);
            }
            refreshHearts(newPlayer, true);
        });

        EntitySleepEvents.START_SLEEPING.register((entity, pos) -> {
            if (entity instanceof ServerPlayerEntity serverPlayer) {
                SLEEP_START_TICKS.put(serverPlayer.getUuid(), serverPlayer.getWorld().getTime());
            }
        });

        EntitySleepEvents.STOP_SLEEPING.register((entity, pos) -> {
            if (!(entity instanceof ServerPlayerEntity serverPlayer)) return;
            HeartData data = (HeartData) serverPlayer;
            Long startTick = SLEEP_START_TICKS.remove(serverPlayer.getUuid());
            long sleptTicks = startTick == null ? 0 : serverPlayer.getWorld().getTime() - startTick;

            if (startTick == null || sleptTicks < 100) {
                data.cinder$setLastSleepStatus(3);
                serverPlayer.sendMessage(net.minecraft.text.Text.translatable(
                        "message.hearts_of_cinder.sleep_too_short", Math.max(0, sleptTicks)), true);
                sendHeartHudState(serverPlayer);
                return;
            }
            if (data.cinder$getTemporaryHearts() <= 0) {
                data.cinder$setLastSleepStatus(4);
                serverPlayer.sendMessage(net.minecraft.text.Text.translatable(
                        "message.hearts_of_cinder.no_temporary_hearts"), true);
                sendHeartHudState(serverPlayer);
                return;
            }

            int progress = data.cinder$getSleepProgress() + 1;
            if (progress >= CinderConfig.successfulSleepsToStabilize()) {
                data.cinder$setTemporaryHearts(data.cinder$getTemporaryHearts() - 1);
                data.cinder$setPermanentHearts(Math.min(CinderConfig.maxHearts(),
                        data.cinder$getPermanentHearts() + 1));
                data.cinder$setSleepProgress(0);
                data.cinder$setLastSleepStatus(2);
                refreshHearts(serverPlayer, false);
                serverPlayer.sendMessage(net.minecraft.text.Text.translatable("message.hearts_of_cinder.stabilized"), true);
            } else {
                data.cinder$setSleepProgress(progress);
                data.cinder$setLastSleepStatus(1);
                sendHeartHudState(serverPlayer);
                serverPlayer.sendMessage(net.minecraft.text.Text.translatable(
                        "message.hearts_of_cinder.sleep_progress", progress,
                        CinderConfig.successfulSleepsToStabilize()), true);
            }
        });
    }

    public static void refreshHearts(ServerPlayerEntity player, boolean fillNewHealth) {
        HeartData data = (HeartData) player;
        int permanent = Math.max(0, Math.min(CinderConfig.maxHearts(), data.cinder$getPermanentHearts()));
        int temporary = Math.max(0, data.cinder$getTemporaryHearts());
        int total = Math.min(CinderConfig.maxHearts(), permanent + temporary);
        EntityAttributeInstance maxHealth = player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.removeModifier(HEALTH_MODIFIER_ID);
            double bonus = Math.max(2.0, total * 2.0) - 20.0;
            if (bonus != 0.0) {
                maxHealth.addPersistentModifier(new net.minecraft.entity.attribute.EntityAttributeModifier(
                        HEALTH_MODIFIER_ID, "Hearts of Cinder heart capacity", bonus,
                        net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADDITION));
            }
            float newMax = (float) Math.max(2.0, 20.0 + bonus);
            if (fillNewHealth) player.setHealth(newMax);
            else if (player.getHealth() > newMax) player.setHealth(newMax);
        }
        if (permanent == 0 && player.interactionManager.getGameMode() != GameMode.SPECTATOR) {
            player.changeGameMode(GameMode.SPECTATOR);
        }
        sendHeartHudState(player);
    }

    private static void sendHeartHudState(ServerPlayerEntity player) {
        net.minecraft.network.PacketByteBuf buffer = PacketByteBufs.create();
        HeartData data = (HeartData) player;
        buffer.writeVarInt(data.cinder$getPermanentHearts());
        buffer.writeVarInt(data.cinder$getTemporaryHearts());
        buffer.writeVarInt(data.cinder$getSleepProgress());
        buffer.writeVarInt(data.cinder$getLastSleepStatus());
        ServerPlayNetworking.send(player, HUD_SYNC_PACKET, buffer);
    }
}
