package dev.noiverre.cinder.mixin;

import dev.noiverre.cinder.HeartsOfCinderClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DeathScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DeathScreen.class)
public abstract class DeathScreenMixin {
    @Shadow private int ticksSinceDeath;

    @Shadow private void setButtonsActive(boolean active) {}

    @Inject(method = "init", at = @At("TAIL"))
    private void cinder$skipButtonCooldown(CallbackInfo ci) {
        if (HeartsOfCinderClient.hasDeathAnimationPlayed(MinecraftClient.getInstance().player)) {
            this.ticksSinceDeath = 20;
            this.setButtonsActive(true);
        }
    }
}
