package dev.noiverre.cinder.mixin;

import dev.noiverre.cinder.HeartHudState;
import dev.noiverre.cinder.HeartShatterScreen;
import dev.noiverre.cinder.HeartsOfCinderClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    @Shadow public Screen currentScreen;
    @Shadow public ClientPlayerEntity player;
    @Shadow public ClientWorld world;

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen cinder$delayDeathScreen(Screen screen) {
        if (screen instanceof DeathScreen deathScreen && this.player != null && this.world != null) {
            if (this.currentScreen instanceof HeartShatterScreen shatter && !shatter.isFinished()) {
                return shatter;
            }
            if (!HeartsOfCinderClient.hasDeathAnimationPlayed(this.player)) {
                int temporary = HeartHudState.getTemporaryHearts();
                int permanent = HeartHudState.getPermanentHearts();
                if (temporary > 0 || permanent > 0) {
                    boolean isTemporary = temporary > 0;
                    boolean isFinalPermanent = !isTemporary && permanent == 1;
                    boolean isHardcore = this.world.getLevelProperties().isHardcore();
                    HeartsOfCinderClient.markDeathAnimationPlayed(this.player);
                    HeartsOfCinderClient.clearActiveFeedback();
                    return new HeartShatterScreen(this.player, deathScreen, isTemporary, isFinalPermanent, isHardcore);
                }
            } else if (!HeartsOfCinderClient.isDeathHudRemoved(this.player)) {
                HeartsOfCinderClient.applyDeathHeartRemoval(this.player);
            }
        }
        return screen;
    }
}
