package dev.noiverre.cinder.mixin;

import dev.noiverre.cinder.CinderConfig;
import dev.noiverre.cinder.HeartData;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntity.class)
public abstract class PlayerEntityMixin implements HeartData {
    @Unique private int cinder$permanentHearts = 10;
    @Unique private int cinder$temporaryHearts = 0;
    @Unique private int cinder$sleepProgress = 0;
    @Unique private int cinder$lastSleepStatus = 0;

    @Override public int cinder$getPermanentHearts() { return cinder$permanentHearts; }
    @Override public void cinder$setPermanentHearts(int value) { cinder$permanentHearts = Math.max(0, Math.min(CinderConfig.maxHearts(), value)); }
    @Override public int cinder$getTemporaryHearts() { return cinder$temporaryHearts; }
    @Override public void cinder$setTemporaryHearts(int value) { cinder$temporaryHearts = Math.max(0, value); }
    @Override public int cinder$getSleepProgress() { return cinder$sleepProgress; }
    @Override public void cinder$setSleepProgress(int value) { cinder$sleepProgress = Math.max(0, Math.min(CinderConfig.successfulSleepsToStabilize() - 1, value)); }
    @Override public int cinder$getLastSleepStatus() { return cinder$lastSleepStatus; }
    @Override public void cinder$setLastSleepStatus(int value) { cinder$lastSleepStatus = Math.max(0, Math.min(4, value)); }

    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void cinder$writeHeartData(NbtCompound nbt, CallbackInfo ci) {
        nbt.putInt("CinderPermanentHearts", cinder$permanentHearts);
        nbt.putInt("CinderTemporaryHearts", cinder$temporaryHearts);
        nbt.putInt("CinderSleepProgress", cinder$sleepProgress);
    }

    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void cinder$readHeartData(NbtCompound nbt, CallbackInfo ci) {
        if (nbt.contains("CinderPermanentHearts")) {
            cinder$permanentHearts = Math.max(0, Math.min(CinderConfig.maxHearts(), nbt.getInt("CinderPermanentHearts")));
            cinder$temporaryHearts = Math.max(0, nbt.getInt("CinderTemporaryHearts"));
            cinder$sleepProgress = Math.max(0, Math.min(CinderConfig.successfulSleepsToStabilize() - 1,
                    nbt.getInt("CinderSleepProgress")));
        }
    }
}
