package dev.noiverre.cinder.mixin;

import dev.noiverre.cinder.HeartData;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @ModifyVariable(method = "heal", at = @At("HEAD"), argsOnly = true)
    private float cinder$slowTemporaryHeartHealing(float amount) {
        Object self = this;
        if (self instanceof PlayerEntity player && player instanceof HeartData data
                && data.cinder$getTemporaryHearts() > 0
                && player.getHealth() > data.cinder$getPermanentHearts() * 2.0F) {
            double timeMultiplier = 1.0 + dev.noiverre.cinder.CinderConfig.temporaryHeartRegenerationTimePercent() / 100.0;
            return (float) (amount / timeMultiplier);
        }
        return amount;
    }
}
