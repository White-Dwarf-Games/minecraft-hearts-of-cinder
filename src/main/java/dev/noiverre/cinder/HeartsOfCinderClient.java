package dev.noiverre.cinder;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

import java.lang.ref.WeakReference;

public class HeartsOfCinderClient implements ClientModInitializer {
    public static final Identifier FAINT_HEART_3D_MODEL =
            new Identifier(HeartsOfCinder.MOD_ID, "item/faint_heart_3d");
    private static final Identifier VANILLA_ICONS = new Identifier("minecraft", "textures/gui/icons.png");
    private static final Identifier CINDER_HEARTS = new Identifier(HeartsOfCinder.MOD_ID, "textures/gui/cinder_hearts.png");

    private static final int CONSUME_FLASH_TICKS = 24;
    private static final int STABILIZE_FLASH_TICKS = 34;
    private static final int PROGRESS_FLASH_TICKS = 18;
    private static final int PROGRESS_ANIM_TICKS = 48;
    private static final int STABILIZE_ANIM_TICKS = 40;
    private static final float RESPAWN_FADE_DURATION = 1.15F;

    private static int flashTicksRemaining = 0;
    private static int flashMaxTicks = 1;
    private static int flashType = HeartsOfCinder.FEEDBACK_CONSUME;

    private static int progressTicksRemaining = 0;
    private static int animProgress = 0;
    private static int animRequired = 1;

    private static int stabilizeTicksRemaining = 0;
    private static long respawnFadeStartNanos = 0L;
    private static WeakReference<ClientPlayerEntity> deathAnimationPlayer = null;
    private static WeakReference<ClientPlayerEntity> deathHudRemovedForPlayer = null;

    public static boolean hasDeathAnimationPlayed(ClientPlayerEntity player) {
        return player != null && deathAnimationPlayer != null && deathAnimationPlayer.get() == player;
    }

    public static void markDeathAnimationPlayed(ClientPlayerEntity player) {
        deathAnimationPlayer = player == null ? null : new WeakReference<>(player);
    }

    public static boolean isDeathHudRemoved(PlayerEntity player) {
        return player != null && deathHudRemovedForPlayer != null && deathHudRemovedForPlayer.get() == player;
    }

    public static void applyDeathHeartRemoval(ClientPlayerEntity player) {
        if (player == null || isDeathHudRemoved(player)) return;
        int permanent = HeartHudState.getPermanentHearts();
        int temporary = HeartHudState.getTemporaryHearts();
        int status = HeartHudState.getLastSleepStatus();
        if (temporary > 0) {
            HeartHudState.update(permanent, 0, 0, status);
        } else if (permanent > 0) {
            HeartHudState.update(permanent - 1, 0, 0, status);
        }
        deathHudRemovedForPlayer = new WeakReference<>(player);
    }

    public static void startRespawnFadeFromBlack() {
        respawnFadeStartNanos = System.nanoTime();
    }

    public static void clearDeathState() {
        deathAnimationPlayer = null;
        deathHudRemovedForPlayer = null;
        respawnFadeStartNanos = 0L;
    }

    public static void clearActiveFeedback() {
        flashTicksRemaining = 0;
        progressTicksRemaining = 0;
        stabilizeTicksRemaining = 0;
    }

    @Override
    public void onInitializeClient() {
        CinderConfig.load(HeartsOfCinder.LOGGER);
        ModelLoadingPlugin.register(plugin -> plugin.addModels(FAINT_HEART_3D_MODEL));
        ClientPlayNetworking.registerGlobalReceiver(HeartsOfCinder.HUD_SYNC_PACKET, (client, handler, buf, responseSender) -> {
            int permanentHearts = buf.readVarInt();
            int temporaryHearts = buf.readVarInt();
            int sleepProgress = buf.readVarInt();
            int lastSleepStatus = buf.readVarInt();
            client.execute(() -> {
                if (client.player != null && client.player.isAlive()) {
                    deathHudRemovedForPlayer = null;
                }
                if (isDeathHudRemoved(client.player)) {
                    return;
                }
                HeartHudState.update(permanentHearts, temporaryHearts, sleepProgress, lastSleepStatus);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(HeartsOfCinder.RESURRECT_RESET_PACKET, (client, handler, buf, responseSender) ->
                client.execute(() -> {
                    clearActiveFeedback();
                    clearDeathState();
                    if (client.currentScreen instanceof HeartShatterScreen || client.currentScreen instanceof DeathScreen) {
                        client.setScreen(null);
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(HeartsOfCinder.FEEDBACK_PACKET, (client, handler, buf, responseSender) -> {
            int feedbackType = buf.readVarInt();
            int progress = buf.readVarInt();
            int required = buf.readVarInt();
            client.execute(() -> {
                flashType = feedbackType;
                if (feedbackType == HeartsOfCinder.FEEDBACK_STABILIZE) {
                    flashMaxTicks = STABILIZE_FLASH_TICKS;
                    flashTicksRemaining = flashMaxTicks;
                    progressTicksRemaining = 0;
                    stabilizeTicksRemaining = STABILIZE_ANIM_TICKS;
                } else if (feedbackType == HeartsOfCinder.FEEDBACK_PROGRESS) {
                    flashMaxTicks = PROGRESS_FLASH_TICKS;
                    flashTicksRemaining = flashMaxTicks;
                    stabilizeTicksRemaining = 0;
                    animRequired = Math.max(1, required);
                    animProgress = MathHelper.clamp(progress, 0, animRequired);
                    progressTicksRemaining = PROGRESS_ANIM_TICKS;
                } else {
                    flashMaxTicks = CONSUME_FLASH_TICKS;
                    flashTicksRemaining = flashMaxTicks;
                    progressTicksRemaining = 0;
                    stabilizeTicksRemaining = 0;
                    client.gameRenderer.showFloatingItem(new ItemStack(HeartsOfCinder.FAINT_HEART));
                }
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (deathAnimationPlayer != null && client.player != null && deathAnimationPlayer.get() != client.player) {
                deathAnimationPlayer = null;
            }
            if (deathHudRemovedForPlayer != null && client.player != null && deathHudRemovedForPlayer.get() != client.player) {
                deathHudRemovedForPlayer = null;
            }
            if (client.isPaused()) return;
            if (flashTicksRemaining > 0) flashTicksRemaining--;
            if (progressTicksRemaining > 0) progressTicksRemaining--;
            if (stabilizeTicksRemaining > 0) stabilizeTicksRemaining--;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            HeartHudState.clear();
            clearActiveFeedback();
            clearDeathState();
        });
        HudRenderCallback.EVENT.register((drawContext, tickDelta) -> {
            MinecraftClient client = MinecraftClient.getInstance();
            float effectiveDelta = client.isPaused() ? 0.0F : tickDelta;
            renderFeedbackFlash(drawContext, effectiveDelta);
            renderProgressAnimation(drawContext, client, effectiveDelta);
            renderStabilizeAnimation(drawContext, client, effectiveDelta);
            renderRespawnFadeOverlay(drawContext);
            if (!CinderConfig.showDebugHud()) return;
            int temporary = HeartHudState.getTemporaryHearts();
            int status = HeartHudState.getLastSleepStatus();
            if (temporary <= 0 && status == 0) return;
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

    private static void renderFeedbackFlash(DrawContext context, float tickDelta) {
        if (flashTicksRemaining <= 0) return;
        float progress = Math.max(0.0F, (flashTicksRemaining - tickDelta) / flashMaxTicks);
        float intensity = progress * progress;
        boolean stabilize = flashType == HeartsOfCinder.FEEDBACK_STABILIZE;
        boolean progressOnly = flashType == HeartsOfCinder.FEEDBACK_PROGRESS;

        int width = context.getScaledWindowWidth();
        int height = context.getScaledWindowHeight();
        float maxAlpha = stabilize ? 0.30F : (progressOnly ? 0.13F : 0.24F);
        int alpha = (int) (Math.min(1.0F, maxAlpha * intensity) * 255.0F);
        if (alpha <= 0) return;

        int outerRgb = stabilize ? 0xFFC94D : (progressOnly ? 0xE88A38 : 0xFF7A26);
        int outerColor = (alpha << 24) | outerRgb;
        int clearColor = outerRgb;

        int bandY = Math.max(12, (int) (height * (stabilize ? 0.26F : (progressOnly ? 0.16F : 0.22F))));
        context.fillGradient(0, 0, width, bandY, outerColor, clearColor);
        context.fillGradient(0, height - bandY, width, height, clearColor, outerColor);

        int bandX = Math.max(16, (int) (width * (stabilize ? 0.24F : (progressOnly ? 0.14F : 0.20F))));
        int steps = 10;
        for (int i = 0; i < steps; i++) {
            float t = (float) i / steps;
            float falloff = (1.0F - t) * (1.0F - t);
            int sliceAlpha = (int) (alpha * 0.65F * falloff);
            if (sliceAlpha <= 0) continue;
            int sliceColor = (sliceAlpha << 24) | outerRgb;
            int x0 = (bandX * i) / steps;
            int x1 = (bandX * (i + 1)) / steps;
            context.fill(x0, 0, x1, height, sliceColor);
            context.fill(width - x1, 0, width - x0, height, sliceColor);
        }

        if (stabilize) {
            int washAlpha = (int) (0.09F * intensity * 255.0F);
            if (washAlpha > 0) {
                context.fill(0, 0, width, height, (washAlpha << 24) | 0xE85A34);
            }
        }
    }

    private static void renderProgressAnimation(DrawContext context, MinecraftClient client, float tickDelta) {
        if (progressTicksRemaining <= 0) return;
        float u = MathHelper.clamp(
                (PROGRESS_ANIM_TICKS - (progressTicksRemaining - tickDelta)) / (float) PROGRESS_ANIM_TICKS,
                0.0F, 1.0F);

        float alpha;
        if (u < 0.14F) {
            alpha = u / 0.14F;
        } else if (u > 0.78F) {
            alpha = 1.0F - (u - 0.78F) / 0.22F;
        } else {
            alpha = 1.0F;
        }
        alpha = MathHelper.clamp(alpha, 0.0F, 1.0F);
        if (alpha <= 0.01F) return;

        float scaleFactor;
        if (u < 0.16F) {
            scaleFactor = easeOutBack(u / 0.16F);
        } else if (u < 0.56F) {
            scaleFactor = 1.0F;
        } else if (u < 0.72F) {
            float pulseT = (u - 0.56F) / 0.16F;
            scaleFactor = 1.0F + 0.15F * MathHelper.sin(pulseT * (float) Math.PI);
        } else if (u > 0.78F) {
            float outT = (u - 0.78F) / 0.22F;
            scaleFactor = 1.0F - 0.08F * outT * outT;
        } else {
            scaleFactor = 1.0F;
        }

        float sweepT = MathHelper.clamp((u - 0.16F) / 0.38F, 0.0F, 1.0F);
        sweepT = sweepT * sweepT * (3.0F - 2.0F * sweepT);
        float prevFill = Math.max(0, animProgress - 1) / (float) animRequired;
        float targetFill = MathHelper.clamp(animProgress / (float) animRequired, 0.0F, 1.0F);
        float currentFill = MathHelper.lerp(sweepT, prevFill, targetFill);
        int fillRows = currentFill <= 0.0F ? 0 : MathHelper.clamp(Math.round(currentFill * 9.0F), 0, 9);
        if (targetFill > 0.0F && sweepT >= 0.99F && fillRows == 0) {
            fillRows = 1;
        }

        int heartV = getVanillaHeartV(client);
        float centerX = context.getScaledWindowWidth() * 0.5F;
        float driftY = u > 0.78F ? -4.0F * ((u - 0.78F) / 0.22F) : 0.0F;
        float heartCenterY = context.getScaledWindowHeight() * 0.5F - 6.0F + driftY;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        MatrixStack matrices = context.getMatrices();

        matrices.push();
        matrices.translate(centerX, heartCenterY, 200.0F);
        float heartScale = 6.0F * scaleFactor;
        matrices.scale(heartScale, heartScale, 1.0F);
        matrices.translate(-4.5F, -4.5F, 0.0F);

        context.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
        context.drawTexture(CINDER_HEARTS, 0, 0, 18, 0, 9, 9, 27, 36);

        if (fillRows > 0) {
            int topRow = 9 - fillRows;
            context.drawTexture(VANILLA_ICONS, 0, topRow, 52, heartV + topRow, 9, fillRows, 256, 256);
        }

        if (sweepT > 0.02F && sweepT < 0.98F && fillRows > 0 && fillRows < 9) {
            int shimmerAlpha = (int) (0.55F * alpha * MathHelper.sin(sweepT * (float) Math.PI) * 255.0F);
            if (shimmerAlpha > 0) {
                int lineY = 9 - fillRows;
                int x0 = switch (lineY) {
                    case 0, 6 -> 2;
                    case 1, 5 -> 1;
                    case 7 -> 3;
                    case 8 -> 4;
                    default -> 0;
                };
                int x1 = 9 - x0;
                context.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                context.fill(x0, lineY, x1, lineY + 1, (shimmerAlpha << 24) | 0xFFD97A);
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
            }
        }
        matrices.pop();

        float pipsY = context.getScaledWindowHeight() * 0.5F + 32.0F + driftY;
        if (animRequired <= 10) {
            int pipScale = animRequired <= 6 ? 2 : 1;
            int pipSize = 9 * pipScale;
            int gap = animRequired <= 6 ? 4 : 3;
            int totalWidth = animRequired * pipSize + (animRequired - 1) * gap;
            float startX = centerX - totalWidth * 0.5F;

            for (int i = 0; i < animRequired; i++) {
                float px = startX + i * (pipSize + gap) + pipSize * 0.5F;
                boolean filled;
                float pipPop = 1.0F;
                float pipAlpha = alpha;

                if (i < animProgress - 1) {
                    filled = true;
                } else if (i == animProgress - 1) {
                    filled = u >= 0.42F;
                    if (u >= 0.42F && u < 0.62F) {
                        float popT = (u - 0.42F) / 0.20F;
                        pipPop = 1.0F + 0.35F * MathHelper.sin(popT * (float) Math.PI);
                    }
                } else {
                    filled = false;
                    pipAlpha = alpha * 0.78F;
                }

                matrices.push();
                matrices.translate(px, pipsY, 200.0F);
                matrices.scale(pipScale * pipPop, pipScale * pipPop, 1.0F);
                matrices.translate(-4.5F, -4.5F, 0.0F);
                context.setShaderColor(1.0F, 1.0F, 1.0F, pipAlpha);
                if (filled) {
                    context.drawTexture(VANILLA_ICONS, 0, 0, 52, heartV, 9, 9, 256, 256);
                } else {
                    context.drawTexture(CINDER_HEARTS, 0, 0, 0, 0, 9, 9, 27, 36);
                }
                matrices.pop();
            }
        } else {
            context.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            int barWidth = Math.min(160, Math.max(80, animRequired * 8));
            int barHeight = 6;
            int barX = Math.round(centerX - barWidth * 0.5F);
            int barY = Math.round(pipsY - barHeight * 0.5F);
            int bgAlpha = (int) (alpha * 0.70F * 255.0F);
            context.fill(barX - 1, barY - 1, barX + barWidth + 1, barY + barHeight + 1, (bgAlpha << 24) | 0x1A1418);

            for (int i = 0; i < animRequired; i++) {
                int segX0 = barX + (barWidth * i) / animRequired;
                int segX1 = barX + (barWidth * (i + 1)) / animRequired - 1;
                if (segX1 <= segX0) segX1 = segX0 + 1;
                int color;
                if (i < animProgress - 1) {
                    color = ((int) (alpha * 255.0F) << 24) | 0xE03E3E;
                } else if (i == animProgress - 1 && u >= 0.42F) {
                    float flashT = MathHelper.clamp((u - 0.42F) / 0.28F, 0.0F, 1.0F);
                    int r = (int) MathHelper.lerp(flashT, 255, 224);
                    int g = (int) MathHelper.lerp(flashT, 201, 62);
                    int b = (int) MathHelper.lerp(flashT, 77, 62);
                    color = ((int) (alpha * 255.0F) << 24) | (r << 16) | (g << 8) | b;
                } else {
                    color = ((int) (alpha * 0.65F * 255.0F) << 24) | 0x4A434A;
                }
                context.fill(segX0, barY, segX1, barY + barHeight, color);
            }
        }

        context.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static void renderStabilizeAnimation(DrawContext context, MinecraftClient client, float tickDelta) {
        if (stabilizeTicksRemaining <= 0) return;
        float p = MathHelper.clamp(
                (STABILIZE_ANIM_TICKS - (stabilizeTicksRemaining - tickDelta)) / (float) STABILIZE_ANIM_TICKS,
                0.0F, 1.0F);

        float alpha;
        if (p < 0.12F) {
            alpha = p / 0.12F;
        } else if (p > 0.78F) {
            alpha = 1.0F - (p - 0.78F) / 0.22F;
        } else {
            alpha = 1.0F;
        }
        alpha = MathHelper.clamp(alpha, 0.0F, 1.0F);
        if (alpha <= 0.01F) return;

        float scaleFactor;
        if (p < 0.18F) {
            scaleFactor = easeOutBack(p / 0.18F);
        } else if (p < 0.34F) {
            float beat1 = (p - 0.18F) / 0.16F;
            scaleFactor = 1.0F + 0.16F * MathHelper.sin(beat1 * (float) Math.PI);
        } else if (p < 0.50F) {
            float beat2 = (p - 0.34F) / 0.16F;
            scaleFactor = 1.0F + 0.10F * MathHelper.sin(beat2 * (float) Math.PI);
        } else if (p > 0.78F) {
            float outT = (p - 0.78F) / 0.22F;
            scaleFactor = 1.0F - 0.15F * outT * outT;
        } else {
            scaleFactor = 1.0F;
        }

        float zRotDeg = 7.0F * MathHelper.sin(p * (float) Math.PI * 3.0F) * (1.0F - p);
        float centerX = context.getScaledWindowWidth() * 0.5F;
        float centerY = context.getScaledWindowHeight() * 0.5F;
        int heartV = getVanillaHeartV(client);

        RenderSystem.enableBlend();
        MatrixStack matrices = context.getMatrices();

        float haloFade = MathHelper.clamp(1.0F - Math.max(0.0F, p - 0.12F) / 0.58F, 0.0F, 1.0F);
        float haloAlpha = 0.42F * haloFade * alpha;
        if (haloAlpha > 0.01F) {
            RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE);
            matrices.push();
            matrices.translate(centerX, centerY, 199.0F);
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(zRotDeg));
            float haloScale = 9.0F * scaleFactor * (1.16F + 0.10F * (1.0F - haloFade));
            matrices.scale(haloScale, haloScale, 1.0F);
            matrices.translate(-4.5F, -4.5F, 0.0F);
            context.setShaderColor(1.0F, 0.84F, 0.34F, haloAlpha);
            context.drawTexture(VANILLA_ICONS, 0, 0, 52, heartV, 9, 9, 256, 256);
            matrices.pop();
        }

        RenderSystem.defaultBlendFunc();
        matrices.push();
        matrices.translate(centerX, centerY, 200.0F);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(zRotDeg));
        float heartScale = 9.0F * scaleFactor;
        matrices.scale(heartScale, heartScale, 1.0F);
        matrices.translate(-4.5F, -4.5F, 0.0F);
        context.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
        context.drawTexture(VANILLA_ICONS, 0, 0, 52, heartV, 9, 9, 256, 256);
        matrices.pop();

        context.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }

    private static void renderRespawnFadeOverlay(DrawContext context) {
        if (respawnFadeStartNanos == 0L) return;
        float elapsed = (System.nanoTime() - respawnFadeStartNanos) / 1_000_000_000.0F;
        if (elapsed >= RESPAWN_FADE_DURATION) {
            respawnFadeStartNanos = 0L;
            return;
        }
        float u = MathHelper.clamp(elapsed / RESPAWN_FADE_DURATION, 0.0F, 1.0F);
        float smooth = u * u * (3.0F - 2.0F * u);
        int alpha = MathHelper.clamp(Math.round((1.0F - smooth) * 255.0F), 0, 255);
        if (alpha <= 0) return;

        int width = context.getScaledWindowWidth();
        int height = context.getScaledWindowHeight();
        context.getMatrices().push();
        context.getMatrices().translate(0.0F, 0.0F, 1000.0F);
        context.fill(0, 0, width, height, alpha << 24);
        context.getMatrices().pop();
    }

    private static int getVanillaHeartV(MinecraftClient client) {
        return client.world != null && client.world.getLevelProperties().isHardcore() ? 45 : 0;
    }

    private static float easeOutBack(float t) {
        float c1 = 1.70158F;
        float c3 = c1 + 1.0F;
        float x = MathHelper.clamp(t, 0.0F, 1.0F) - 1.0F;
        return 1.0F + c3 * x * x * x + c1 * x * x;
    }
}
