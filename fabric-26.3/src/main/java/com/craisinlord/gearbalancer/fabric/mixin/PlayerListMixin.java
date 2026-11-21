package com.craisinlord.gearbalancer.fabric.mixin;

import com.craisinlord.gearbalancer.sync.Sync;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
    @Inject(method = {"op(Lnet/minecraft/server/players/NameAndId;Ljava/util/Optional;Ljava/util/Optional;)V", "deop(Lnet/minecraft/server/players/NameAndId;)V"}, at = @At("TAIL"))
    private void gearBalancer$permissions(CallbackInfo info) {
        ((PlayerList) (Object) this).getPlayers().forEach(Sync::permissionsChanged);
    }
}
