package com.craisinlord.gearbalancer.sync;

import java.util.List;
import java.util.function.Function;
import net.minecraft.network.FriendlyByteBuf;

public final class Payloads {
    private static final int MAX_BYTES = 1 << 20;

    private Payloads() {
    }

    public interface Payload {
        void write(FriendlyByteBuf buf);
    }

    public record Kind<T extends Payload>(String name, Class<T> type, Function<FriendlyByteBuf, T> read) { }

    public record Hello(String hash, int count, boolean view, boolean edit) implements Payload {
        public static final Kind<Hello> TYPE = new Kind<>("hello", Hello.class, buf -> new Hello(buf.readUtf(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean()));

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(hash);
            buf.writeVarInt(count);
            buf.writeBoolean(view);
            buf.writeBoolean(edit);
        }
    }

    public record Want(String hash) implements Payload {
        public static final Kind<Want> TYPE = new Kind<>("want", Want.class, buf -> new Want(buf.readUtf()));

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(hash);
        }
    }

    public record Chunk(String hash, int index, int count, byte[] data) implements Payload {
        public static final Kind<Chunk> TYPE = new Kind<>("chunk", Chunk.class, buf -> new Chunk(buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(MAX_BYTES)));

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(hash);
            buf.writeVarInt(index);
            buf.writeVarInt(count);
            buf.writeByteArray(data);
        }
    }

    public record Edit(String id, int index, int count, byte[] data) implements Payload {
        public static final Kind<Edit> TYPE = new Kind<>("edit", Edit.class, buf -> new Edit(buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(MAX_BYTES)));

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(id);
            buf.writeVarInt(index);
            buf.writeVarInt(count);
            buf.writeByteArray(data);
        }
    }

    public record Originals(String json) implements Payload {
        public static final Kind<Originals> TYPE = new Kind<>("originals", Originals.class, buf -> new Originals(buf.readUtf(MAX_BYTES)));

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(json, MAX_BYTES);
        }
    }

    public record Result(String id, boolean ok, String key, List<String> args) implements Payload {
        public static final Kind<Result> TYPE = new Kind<>("result", Result.class, buf -> new Result(buf.readUtf(), buf.readBoolean(), buf.readUtf(), buf.readList(FriendlyByteBuf::readUtf)));

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(id);
            buf.writeBoolean(ok);
            buf.writeUtf(key);
            buf.writeCollection(args, FriendlyByteBuf::writeUtf);
        }

        public String message() {
            return key + " " + args;
        }
    }
}
