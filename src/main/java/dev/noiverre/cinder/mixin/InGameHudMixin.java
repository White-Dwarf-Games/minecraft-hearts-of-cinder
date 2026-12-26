package dev.noiverre.cinder.mixin;

import dev.noiverre.cinder.HeartHudState;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public abstract class InGameHudMixin {
    private static final Identifier CINDER_HEARTS = new Identifier("hearts_of_cinder", "textures/gui/cinder_hearts.png");

    @Inject(method = "renderHealthBar", at = @At("TAIL"))
    private void cinder$renderTemporaryHearts(DrawContext context, PlayerEntity player, int x, int y,
                                               int rowHeight, int regenHeartIndex, float maxHealth,
                                               int health, int lastHealth, int absorption,
                                               boolean blinking, CallbackInfo ci) {
        int totalHearts = Math.min(20, MathHelper.ceil(maxHealth / 2.0F));
        int temporaryHearts = Math.min(totalHearts, HeartHudState.getTemporaryHearts());
        int firstTemporarySlot = totalHearts - temporaryHearts;

        for (int slot = firstTemporarySlot; slot < totalHearts; slot++) {
            int textureU;
            if (health >= (slot + 1) * 2) {
                textureU = 18;
            } else if (health >= slot * 2 + 1) {
                textureU = 9;
            } else {
                textureU = 0;
            }
            int heartX = x + (slot % 10) * 8;
            int heartY = y - (slot / 10) * rowHeight;
            context.drawTexture(CINDER_HEARTS, heartX, heartY, textureU, 0, 9, 9, 27, 9);
        }
    }
}
