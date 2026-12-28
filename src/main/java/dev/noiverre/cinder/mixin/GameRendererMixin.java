package dev.noiverre.cinder.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.noiverre.cinder.HeartsOfCinder;
import net.minecraft.client.MinecraftClient;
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
        float p2 = progress * progress;
        float p3 = p2 * progress;
        float k = 10.25F * p3 * p2 - 24.95F * p2 * p2 + 25.5F * p3 - 13.8F * p2 + 4.0F * progress;
        float kPi = k * (float) Math.PI;
        float offsetX = this.floatingItemWidth * (scaledWidth / 4);
        float offsetY = this.floatingItemHeight * (scaledHeight / 4);

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShaderLights(CINDER$LIGHT_0, CINDER$LIGHT_1);

        try {
            MatrixStack matrices = new MatrixStack();
            matrices.push();
            float absSin2 = MathHelper.abs(MathHelper.sin(kPi * 2.0F));
            matrices.translate(scaledWidth / 2 + offsetX * absSin2, scaledHeight / 2 + offsetY * absSin2, -50.0F);
            float scale = 50.0F + 175.0F * MathHelper.sin(kPi);
            // Use uniform positive scale + 180 deg X rotation instead of (s, -s, s) to avoid
            // Minecraft 1.20.1's fastInverseCbrt(-1/s^3) normal corruption in MatrixStack.scale.
            matrices.scale(scale, scale, scale);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(180.0F));
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(900.0F * MathHelper.abs(MathHelper.sin(kPi))));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(6.0F * MathHelper.cos(progress * 8.0F)));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(6.0F * MathHelper.cos(progress * 8.0F)));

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
}
