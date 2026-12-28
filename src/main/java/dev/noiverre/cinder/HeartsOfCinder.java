package dev.noiverre.cinder;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.FoodComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.world.GameMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class HeartsOfCinder implements ModInitializer {
    public static final String MOD_ID = "hearts_of_cinder";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final Identifier HUD_SYNC_PACKET = new Identifier(MOD_ID, "heart_hud_sync");
    public static final Identifier FEEDBACK_PACKET = new Identifier(MOD_ID, "heart_feedback");
    public static final Identifier RESURRECT_RESET_PACKET = new Identifier(MOD_ID, "resurrect_reset");
    public static final int FEEDBACK_CONSUME = 0;
    public static final int FEEDBACK_STABILIZE = 1;
    public static final int FEEDBACK_PROGRESS = 2;
    private static final int WAKE_FEEDBACK_DELAY_TICKS = 10;
    private static final UUID HEALTH_MODIFIER_ID = UUID.fromString("cc6e225d-1333-4cf3-928b-7c54bb430a2a");
    private static final Map<UUID, Long> SLEEP_START_TICKS = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingWakeFeedback> PENDING_WAKE_FEEDBACK = new ConcurrentHashMap<>();
    private static final Set<UUID> SUPPRESS_DEATH_PENALTY = ConcurrentHashMap.newKeySet();

    private record PendingWakeFeedback(int type, int remainingTicks, int progress, int required) {}

    public static final Item FAINT_HEART = Registry.register(Registries.ITEM,
            new Identifier(MOD_ID, "faint_heart"), new FaintHeartItem(new Item.Settings().maxCount(16)
                    .food(new FoodComponent.Builder().hunger(0).saturationModifier(0.0F).alwaysEdible().build())));
    public static final net.minecraft.recipe.RecipeSerializer<ConfigurableFaintHeartRecipe> FAINT_HEART_RECIPE_SERIALIZER =
            Registry.register(Registries.RECIPE_SERIALIZER, new Identifier(MOD_ID, "configurable_shaped"),
                    new ConfigurableFaintHeartRecipe.Serializer());
    public static final SoundEvent FAINT_HEART_CONSUME_SOUND = registerSound("faint_heart_consume");
    public static final SoundEvent HEART_STABILIZE_SOUND = registerSound("heart_stabilize");
    public static final SoundEvent HEART_CRACK_SOUND = registerSound("heart_crack");
    public static final SoundEvent HEART_SHATTER_SOUND = registerSound("heart_shatter");

    private static SoundEvent registerSound(String name) {
        Identifier id = new Identifier(MOD_ID, name);
        return Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id));
    }

    @Override
    public void onInitialize() {
        CinderConfig.load(LOGGER);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.INGREDIENTS).register(entries -> entries.add(FAINT_HEART));
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(CommandManager.literal("cinder")
                        .requires(source -> source.hasPermissionLevel(2))
                        .then(CommandManager.literal("resurrect")
                                .executes(ctx -> resurrectPlayer(ctx.getSource(), ctx.getSource().getPlayerOrThrow()))
                                .then(CommandManager.argument("target", EntityArgumentType.player())
                                        .executes(ctx -> resurrectPlayer(ctx.getSource(),
                                                EntityArgumentType.getPlayer(ctx, "target")))))));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendHeartHudState(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID playerId = handler.getPlayer().getUuid();
            SLEEP_START_TICKS.remove(playerId);
            PENDING_WAKE_FEEDBACK.remove(playerId);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (PENDING_WAKE_FEEDBACK.isEmpty()) return;
            for (Map.Entry<UUID, PendingWakeFeedback> entry : PENDING_WAKE_FEEDBACK.entrySet()) {
                PendingWakeFeedback pending = entry.getValue();
                int remaining = pending.remainingTicks() - 1;
                if (remaining <= 0) {
                    UUID playerId = entry.getKey();
                    PENDING_WAKE_FEEDBACK.remove(playerId);
                    ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
                    if (player != null && !player.isRemoved() && player.isAlive()) {
                        playHeartFeedback(player, pending.type(), pending.progress(), pending.required());
                    }
                } else {
                    entry.setValue(new PendingWakeFeedback(
                            pending.type(), remaining, pending.progress(), pending.required()));
                }
            }
        });

        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            HeartData oldData = (HeartData) oldPlayer;
            HeartData newData = (HeartData) newPlayer;
            newData.cinder$setPermanentHearts(oldData.cinder$getPermanentHearts());
            newData.cinder$setTemporaryHearts(oldData.cinder$getTemporaryHearts());
            newData.cinder$setSleepProgress(oldData.cinder$getSleepProgress());
            if (!alive) {
                PENDING_WAKE_FEEDBACK.remove(newPlayer.getUuid());
                SLEEP_START_TICKS.remove(newPlayer.getUuid());
                if (SUPPRESS_DEATH_PENALTY.contains(newPlayer.getUuid())) {
                    newData.cinder$setPermanentHearts(1);
                    newData.cinder$setTemporaryHearts(0);
                    newData.cinder$setSleepProgress(0);
                    newData.cinder$setLastSleepStatus(0);
                } else {
                    if (newData.cinder$getTemporaryHearts() > 0) {
                        newData.cinder$setTemporaryHearts(0);
                    } else if (newData.cinder$getPermanentHearts() > 0) {
                        newData.cinder$setPermanentHearts(newData.cinder$getPermanentHearts() - 1);
                    }
                    newData.cinder$setSleepProgress(0);
                }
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

            int required = CinderConfig.successfulSleepsToStabilize();
            int progress = data.cinder$getSleepProgress() + 1;
            if (progress >= required) {
                data.cinder$setTemporaryHearts(data.cinder$getTemporaryHearts() - 1);
                data.cinder$setPermanentHearts(Math.min(CinderConfig.maxHearts(),
                        data.cinder$getPermanentHearts() + 1));
                data.cinder$setSleepProgress(0);
                data.cinder$setLastSleepStatus(2);
                refreshHearts(serverPlayer, false);
                PENDING_WAKE_FEEDBACK.put(serverPlayer.getUuid(),
                        new PendingWakeFeedback(FEEDBACK_STABILIZE, WAKE_FEEDBACK_DELAY_TICKS, required, required));
            } else {
                data.cinder$setSleepProgress(progress);
                data.cinder$setLastSleepStatus(1);
                sendHeartHudState(serverPlayer);
                PENDING_WAKE_FEEDBACK.put(serverPlayer.getUuid(),
                        new PendingWakeFeedback(FEEDBACK_PROGRESS, WAKE_FEEDBACK_DELAY_TICKS, progress, required));
            }
        });
    }

    private static int resurrectPlayer(ServerCommandSource source, ServerPlayerEntity target) {
        UUID playerId = target.getUuid();
        SLEEP_START_TICKS.remove(playerId);
        PENDING_WAKE_FEEDBACK.remove(playerId);

        if (!target.isAlive() || target.getHealth() <= 0.0F) {
            SUPPRESS_DEATH_PENALTY.add(playerId);
            try {
                target.networkHandler.player = source.getServer().getPlayerManager().respawnPlayer(target, false);
                target = target.networkHandler.player;
            } finally {
                SUPPRESS_DEATH_PENALTY.remove(playerId);
            }
        }

        HeartData data = (HeartData) target;
        data.cinder$setPermanentHearts(1);
        data.cinder$setTemporaryHearts(0);
        data.cinder$setSleepProgress(0);
        data.cinder$setLastSleepStatus(0);

        target.clearStatusEffects();
        target.extinguish();
        target.fallDistance = 0.0F;
        target.getHungerManager().setFoodLevel(20);
        target.getHungerManager().setSaturationLevel(5.0F);

        if (target.interactionManager.getGameMode() == GameMode.SPECTATOR) {
            GameMode fallback = source.getServer().getDefaultGameMode();
            target.changeGameMode(fallback == GameMode.SPECTATOR ? GameMode.SURVIVAL : fallback);
        }

        refreshHearts(target, true);
        ServerPlayNetworking.send(target, RESURRECT_RESET_PACKET, PacketByteBufs.empty());

        ServerWorld world = target.getServerWorld();
        double cx = target.getX();
        double cy = target.getY() + target.getHeight() * 0.55;
        double cz = target.getZ();
        world.playSound(null, cx, target.getY(), cz, HEART_STABILIZE_SOUND, SoundCategory.PLAYERS, 1.0F, 1.0F);
        world.spawnParticles(ParticleTypes.HEART, cx, cy + 0.25, cz, 8, 0.45, 0.35, 0.45, 0.04);
        world.spawnParticles(ParticleTypes.END_ROD, cx, cy, cz, 16, 0.45, 0.45, 0.45, 0.08);
        world.spawnParticles(ParticleTypes.FLAME, cx, cy, cz, 12, 0.4, 0.35, 0.4, 0.04);

        final ServerPlayerEntity resurrected = target;
        source.sendFeedback(() -> Text.translatable(
                "command.hearts_of_cinder.resurrect.success", resurrected.getDisplayName()), true);
        return 1;
    }

    public static void playHeartFeedback(ServerPlayerEntity player, int feedbackType) {
        playHeartFeedback(player, feedbackType, 0, 0);
    }

    public static void playHeartFeedback(ServerPlayerEntity player, int feedbackType, int progress, int required) {
        ServerWorld world = player.getServerWorld();
        double cx = player.getX();
        double cy = player.getY() + player.getHeight() * 0.55;
        double cz = player.getZ();

        if (feedbackType == FEEDBACK_STABILIZE) {
            world.playSound(null, player.getX(), player.getY(), player.getZ(),
                    HEART_STABILIZE_SOUND, SoundCategory.PLAYERS, 1.0F, 1.0F);
            world.spawnParticles(ParticleTypes.HEART, cx, cy + 0.25, cz, 8, 0.45, 0.35, 0.45, 0.04);
            world.spawnParticles(ParticleTypes.END_ROD, cx, cy, cz, 18, 0.45, 0.45, 0.45, 0.08);
            world.spawnParticles(ParticleTypes.WAX_ON, cx, cy, cz, 14, 0.5, 0.4, 0.5, 0.05);
            world.spawnParticles(ParticleTypes.SMALL_FLAME, cx, cy, cz, 16, 0.45, 0.35, 0.45, 0.04);
        } else if (feedbackType == FEEDBACK_PROGRESS) {
            world.playSound(null, player.getX(), player.getY(), player.getZ(),
                    FAINT_HEART_CONSUME_SOUND, SoundCategory.PLAYERS, 0.42F, 0.85F);
            world.spawnParticles(ParticleTypes.SMALL_FLAME, cx, cy, cz, 8, 0.35, 0.3, 0.35, 0.03);
            world.spawnParticles(ParticleTypes.ASH, cx, cy, cz, 10, 0.4, 0.35, 0.4, 0.02);
            world.spawnParticles(ParticleTypes.WAX_ON, cx, cy, cz, 4, 0.35, 0.3, 0.35, 0.03);
        } else {
            world.playSound(null, player.getX(), player.getY(), player.getZ(),
                    FAINT_HEART_CONSUME_SOUND, SoundCategory.PLAYERS, 0.95F, 1.0F);
            world.spawnParticles(ParticleTypes.FLAME, cx, cy, cz, 14, 0.4, 0.35, 0.4, 0.05);
            world.spawnParticles(ParticleTypes.SMALL_FLAME, cx, cy, cz, 12, 0.35, 0.3, 0.35, 0.03);
            world.spawnParticles(ParticleTypes.ASH, cx, cy, cz, 20, 0.45, 0.4, 0.45, 0.02);
        }

        PacketByteBuf buffer = PacketByteBufs.create();
        buffer.writeVarInt(feedbackType);
        buffer.writeVarInt(progress);
        buffer.writeVarInt(required);
        ServerPlayNetworking.send(player, FEEDBACK_PACKET, buffer);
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
