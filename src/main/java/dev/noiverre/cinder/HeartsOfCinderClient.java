package dev.noiverre.cinder;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class HeartsOfCinderClient implements ClientModInitializer {
    public static final Identifier FAINT_HEART_3D_MODEL =
            new Identifier(HeartsOfCinder.MOD_ID, "item/faint_heart_3d");

    @Override
    public void onInitializeClient() {
        CinderConfig.load(HeartsOfCinder.LOGGER);
        ModelLoadingPlugin.register(plugin -> plugin.addModels(FAINT_HEART_3D_MODEL));
        ClientPlayNetworking.registerGlobalReceiver(HeartsOfCinder.HUD_SYNC_PACKET, (client, handler, buf, responseSender) -> {
            int permanentHearts = buf.readVarInt();
            int temporaryHearts = buf.readVarInt();
            int sleepProgress = buf.readVarInt();
            int lastSleepStatus = buf.readVarInt();
            client.execute(() -> HeartHudState.update(permanentHearts, temporaryHearts, sleepProgress, lastSleepStatus));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> HeartHudState.clear());
        HudRenderCallback.EVENT.register((drawContext, tickDelta) -> {
            if (!CinderConfig.showDebugHud()) return;
            int temporary = HeartHudState.getTemporaryHearts();
            int status = HeartHudState.getLastSleepStatus();
            if (temporary <= 0 && status == 0) return;
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null) return;

            String hearts = "Cinder hearts — permanent: " + HeartHudState.getPermanentHearts()
                    + " | temporary: " + temporary;
            String progress = "Stabilization: " + HeartHudState.getSleepProgress() + "/"
                    + CinderConfig.successfulSleepsToStabilize() + " sleeps for next heart";
            String result = switch (status) {
                case 1 -> "Last sleep: counted";
                case 2 -> "Last sleep: heart stabilized";
                case 3 -> "Last sleep: too short (<100 ticks)";
                case 4 -> "Last sleep: no temporary heart to stabilize";
                default -> "Last sleep: waiting";
            };
            drawContext.drawText(client.textRenderer, Text.literal(hearts), 4, 4, 0xFFFFB15A, true);
            drawContext.drawText(client.textRenderer, Text.literal(progress), 4, 14, 0xFFFFB15A, true);
            drawContext.drawText(client.textRenderer, Text.literal(result), 4, 24, 0xFFFFB15A, true);
        });
    }
}
