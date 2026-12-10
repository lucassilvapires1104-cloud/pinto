package me.botboost.mixin;

import me.botboost.BotBoost;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayerEntity.class)
public abstract class ServerPlayerEntityMixin {
    // Pula o tick de bots parados/longe de jogadores reais (decidido 1x por tick em BotBoost)
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void bb$throttle(CallbackInfo ci) {
        if (BotBoost.shouldSkip(((ServerPlayerEntity) (Object) this).getUuid())) ci.cancel();
    }
}
