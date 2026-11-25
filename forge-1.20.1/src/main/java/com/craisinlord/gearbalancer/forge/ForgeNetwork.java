package com.craisinlord.gearbalancer.forge;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.sync.Payloads;
import com.craisinlord.gearbalancer.sync.Sync;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ForgeNetwork {
    private static final String VERSION = "1";
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(new ResourceLocation(Common.ID, "sync"), () -> VERSION,
            NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));
    private static final java.util.List<Payloads.Kind<?>> KINDS = new java.util.ArrayList<>();
    private static int next;

    private ForgeNetwork() {
    }

    static void register() {
        toClient(Payloads.Hello.TYPE);
        toClient(Payloads.Chunk.TYPE);
        toClient(Payloads.Originals.TYPE);
        toClient(Payloads.Result.TYPE);
        toServer(Payloads.Want.TYPE, (payload, player) -> Sync.want(player, payload.hash()));
        toServer(Payloads.Edit.TYPE, (payload, player) -> Sync.edit(player, payload));
    }

    private static <T extends Payloads.Payload> void toClient(Payloads.Kind<T> kind) {
        KINDS.add(kind);
        CHANNEL.registerMessage(next++, kind.type(), Payloads.Payload::write, kind.read(), (payload, context) -> {
            context.get().enqueueWork(() -> Sync.toClient.accept(payload));
            context.get().setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    private static <T extends Payloads.Payload> void toServer(Payloads.Kind<T> kind, BiConsumer<T, ServerPlayer> handle) {
        KINDS.add(kind);
        CHANNEL.registerMessage(next++, kind.type(), Payloads.Payload::write, kind.read(), (payload, context) -> {
            ServerPlayer player = context.get().getSender();
            if (player != null) context.get().enqueueWork(() -> handle.accept(payload, player));
            context.get().setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    static boolean present(ServerPlayer player) {
        return player.connection != null && CHANNEL.isRemotePresent(player.connection.connection);
    }

    static void send(ServerPlayer player, Payloads.Payload payload) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), payload);
    }

    static void sendToServer(Payloads.Payload payload) {
        CHANNEL.sendToServer(payload);
    }

    public static Payloads.Payload decode(ResourceLocation channel, FriendlyByteBuf data) {
        if (!channel.equals(new ResourceLocation(Common.ID, "sync"))) return null;
        FriendlyByteBuf copy = new FriendlyByteBuf(data.copy());
        int index = copy.readUnsignedByte();
        return index < KINDS.size() ? KINDS.get(index).read().apply(copy) : null;
    }
}
