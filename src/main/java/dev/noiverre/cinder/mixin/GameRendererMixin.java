package dev.noiverre.cinder.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.noiverre.cinder.HeartHudState;
import dev.noiverre.cinder.HeartsOfCinder;
import dev.noiverre.cinder.HeartsOfCinderClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilderStorage;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Unique
    private static final Vector3f CINDER$LIGHT_0 = new Vector3f(0.35F, -0.35F, 0.87F).normalize();
    @Unique
    private static final Vector3f CINDER$LIGHT_1 = new Vector3f(-0.35F, -0.35F, 0.87F).normalize();

    @Shadow @Final MinecraftClient client;
    @Shadow @Final private BufferBuilderStorage buffers;
    @Shadow private ItemStack floatingItem;
    @Shadow private int floatingItemTimeLeft;
    @Shadow private float floatingItemWidth;
    @Shadow private float floatingItemHeight;

    @Inject(method = "renderFloatingItem", at = @At("HEAD"), cancellable = true)
    private void cinder$renderFloatingFaintHeart(int scaledWidth, int scaledHeight, float tickDelta, CallbackInfo ci) {
        if (this.floatingItem == null || this.floatingItemTimeLeft <= 0
                || !this.floatingItem.isOf(HeartsOfCinder.FAINT_HEART)) {
            return;
        }
        ci.cancel();

        int elapsedTicks = 40 - this.floatingItemTimeLeft;
        float progress = (elapsedTicks + tickDelta) / 40.0F;
        float travelEnd = 0.16F;
        float returnStart = 0.82F;
        float centerX = scaledWidth / 2.0F;
        float centerY = scaledHeight / 2.0F;
        float drawX;
        float drawY;
        float scale;
        float rotY;
        float tilt;

        if (progress < travelEnd) {
            float travelT = MathHelper.clamp(progress / travelEnd, 0.0F, 1.0F);
            float ease = 1.0F - (1.0F - travelT) * (1.0F - travelT) * (1.0F - travelT);
            int totalHearts = Math.min(20, HeartHudState.getPermanentHearts() + HeartHudState.getTemporaryHearts());
            int targetSlot = Math.max(0, totalHearts - 1);
            float[] start = HeartsOfCinderClient.getHeartSlotCenter(this.client, targetSlot);
            drawX = MathHelper.lerp(ease, start[0], centerX);
            drawY = MathHelper.lerp(ease, start[1], centerY) - 18.0F * MathHelper.sin(travelT * (float) Math.PI);
            scale = MathHelper.lerp(ease, 14.0F, 50.0F);
            rotY = 0.0F;
            tilt = 0.0F;
        } else if (progress <= returnStart) {
            float playProgress = MathHelper.clamp((progress - travelEnd) / (returnStart - travelEnd), 0.0F, 1.0F);
            float p2 = playProgress * playProgress;
            float p3 = p2 * playProgress;
            float k = 10.25F * p3 * p2 - 24.95F * p2 * p2 + 25.5F * p3 - 13.8F * p2 + 4.0F * playProgress;
            float kPi = k * (float) Math.PI;
            float offsetX = this.floatingItemWidth * (scaledWidth / 4);
            float offsetY = this.floatingItemHeight * (scaledHeight / 4);
            float absSin2 = MathHelper.abs(MathHelper.sin(kPi * 2.0F));
            drawX = centerX + offsetX * absSin2;
            drawY = centerY + offsetY * absSin2;
            scale = 50.0F + 175.0F * MathHelper.sin(kPi);
            rotY = 900.0F * MathHelper.abs(MathHelper.sin(kPi));
            float tiltEnv = MathHelper.clamp(Math.min(playProgress, 1.0F - playProgress) / 0.10F, 0.0F, 1.0F);
            tilt = 6.0F * MathHelper.cos(playProgress * 8.0F) * tiltEnv;
        } else {
            float returnT = MathHelper.clamp((progress - returnStart) / (1.0F - returnStart), 0.0F, 1.0F);
            float ease = returnT * returnT * (3.0F - 2.0F * returnT);
            int totalHearts = Math.min(20, HeartHudState.getPermanentHearts() + HeartHudState.getTemporaryHearts());
            int targetSlot = Math.max(0, totalHearts - 1);
            float[] end = HeartsOfCinderClient.getHeartSlotCenter(this.client, targetSlot);
            drawX = MathHelper.lerp(ease, centerX, end[0]);
            drawY = MathHelper.lerp(ease, centerY, end[1]) - 16.0F * MathHelper.sin(returnT * (float) Math.PI);
            scale = MathHelper.lerp(ease, 50.0F, 14.0F);
            rotY = 0.0F;
            tilt = 0.0F;
        }

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShaderLights(CINDER$LIGHT_0, CINDER$LIGHT_1);

        try {
            MatrixStack matrices = new MatrixStack();
            matrices.push();
            matrices.translate(drawX, drawY, -50.0F);
            // Use uniform positive scale + 180 deg X rotation instead of (s, -s, s) to avoid
            // Minecraft 1.20.1's fastInverseCbrt(-1/s^3) normal corruption in MatrixStack.scale.
            matrices.scale(scale, scale, scale);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(180.0F));
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(rotY));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(tilt));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(tilt));

            VertexConsumerProvider.Immediate consumers = this.buffers.getEntityVertexConsumers();
            this.client.getItemRenderer().renderItem(
                    this.floatingItem,
                    ModelTransformationMode.FIXED,
                    0xF000F0,
                    OverlayTexture.DEFAULT_UV,
                    matrices,
                    consumers,
                    this.client.world,
                    0
            );
            matrices.pop();
            consumers.draw();
        } finally {
            DiffuseLighting.enableGuiDepthLighting();
            RenderSystem.enableCull();
            RenderSystem.disableDepthTest();
        }
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;draw()V", shift = At.Shift.AFTER))
    private void cinder$renderFadeAboveScreens(float tickDelta, long startTime, boolean tick, CallbackInfo ci) {
        if (!HeartsOfCinderClient.isScreenFadeActive()) {
            return;
        }
        DrawContext context = new DrawContext(this.client, this.buffers.getEntityVertexConsumers());
        HeartsOfCinderClient.renderScreenFadeOverlay(context);
    }
}
