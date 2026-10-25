package com.craisinlord.gearbalancer.sync;

import com.craisinlord.gearbalancer.Common;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public final class Payloads {
    private Payloads() {
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> named(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Common.ID, path));
    }

    public record Hello(String hash, int count, boolean view, boolean edit) implements CustomPacketPayload {
        public static final Type<Hello> TYPE = named("hello");
        public static final StreamCodec<ByteBuf, Hello> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Hello::hash, ByteBufCodecs.VAR_INT, Hello::count, ByteBufCodecs.BOOL, Hello::view, ByteBufCodecs.BOOL, Hello::edit, Hello::new);

        @Override
        public Type<Hello> type() {
            return TYPE;
        }
    }

    public record Want(String hash) implements CustomPacketPayload {
        public static final Type<Want> TYPE = named("want");
        public static final StreamCodec<ByteBuf, Want> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Want::hash, Want::new);

        @Override
        public Type<Want> type() {
            return TYPE;
        }
    }

    public record Chunk(String hash, int index, int count, byte[] data) implements CustomPacketPayload {
        public static final Type<Chunk> TYPE = named("chunk");
        public static final StreamCodec<ByteBuf, Chunk> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Chunk::hash, ByteBufCodecs.VAR_INT, Chunk::index, ByteBufCodecs.VAR_INT, Chunk::count, ByteBufCodecs.BYTE_ARRAY, Chunk::data, Chunk::new);

        @Override
        public Type<Chunk> type() {
            return TYPE;
        }
    }

    public record Edit(String id, int index, int count, byte[] data) implements CustomPacketPayload {
        public static final Type<Edit> TYPE = named("edit");
        public static final StreamCodec<ByteBuf, Edit> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Edit::id, ByteBufCodecs.VAR_INT, Edit::index, ByteBufCodecs.VAR_INT, Edit::count, ByteBufCodecs.BYTE_ARRAY, Edit::data, Edit::new);

        @Override
        public Type<Edit> type() {
            return TYPE;
        }
    }

    public record Originals(String json) implements CustomPacketPayload {
        public static final Type<Originals> TYPE = named("originals");
        public static final StreamCodec<ByteBuf, Originals> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(1 << 20), Originals::json, Originals::new);

        @Override
        public Type<Originals> type() {
            return TYPE;
        }
    }

    public record Result(String id, boolean ok, String key, List<String> args) implements CustomPacketPayload {
        public static final Type<Result> TYPE = named("result");
        public static final StreamCodec<ByteBuf, Result> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Result::id, ByteBufCodecs.BOOL, Result::ok, ByteBufCodecs.STRING_UTF8, Result::key,
                        ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Result::args, Result::new);

        public String message() {
            return key + " " + args;
        }

        @Override
        public Type<Result> type() {
            return TYPE;
        }
    }
}
