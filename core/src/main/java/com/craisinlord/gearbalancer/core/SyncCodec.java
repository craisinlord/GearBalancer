package com.craisinlord.gearbalancer.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class SyncCodec {
    public static final int CHUNK = 200_000;
    public static final int EDIT_CHUNK = 16_000;
    public static final int MOST_BYTES = 64 * 1024 * 1024;
    public static final int MOST_EDIT_BYTES = 4 * 1024 * 1024;
    private static final Pattern FILE_NAME = Pattern.compile("[a-z0-9_.-]{1,80}\\.json");

    private SyncCodec() {
    }

    public static boolean safeName(String name) {
        return FILE_NAME.matcher(name).matches() && !name.startsWith(".");
    }

    public static byte[] pack(Map<String, String> files) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
                Map<String, String> sorted = new TreeMap<>(files);
                out.writeInt(sorted.size());
                for (Map.Entry<String, String> file : sorted.entrySet()) {
                    write(out, file.getKey());
                    write(out, file.getValue());
                }
            }
            return bytes.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void write(DataOutputStream out, String text) throws IOException {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        out.writeInt(data.length);
        out.write(data);
    }

    public static Map<String, String> unpack(byte[] packed, int most) throws IOException {
        Map<String, String> out = new TreeMap<>();
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(packed)))) {
            int count = in.readInt();
            if (count < 0 || count > 10_000) throw new IOException("Bad file count " + count);
            long total = 0;
            for (int index = 0; index < count; index++) {
                String name = read(in, most);
                String text = read(in, most);
                total += name.length() + text.length();
                if (total > most) throw new IOException("Too large");
                out.put(name, text);
            }
        }
        return out;
    }

    private static String read(DataInputStream in, int most) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > most) throw new IOException("Bad length " + length);
        byte[] data = new byte[length];
        in.readFully(data);
        return new String(data, StandardCharsets.UTF_8);
    }

    public static String hash(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static boolean isHash(String text) {
        if (text == null || text.length() != 64) return false;
        for (int at = 0; at < text.length(); at++) {
            char c = text.charAt(at);
            if ((c < '0' || c > '9') && (c < 'a' || c > 'f')) return false;
        }
        return true;
    }

    public static List<byte[]> split(byte[] data, int size) {
        List<byte[]> out = new ArrayList<>();
        for (int at = 0; at < data.length; at += size) out.add(Arrays.copyOfRange(data, at, Math.min(data.length, at + size)));
        if (out.isEmpty()) out.add(new byte[0]);
        return out;
    }

    public static final class Assembler {
        private final String hash;
        private final byte[][] parts;
        private final int most;
        private final long started;
        private int received;
        private long bytes;
        private boolean broken;

        public Assembler(String hash, int count, int most, long now) {
            this.hash = hash;
            boolean bad = count <= 0 || count > most / 1024 + 1;
            this.parts = new byte[bad ? 0 : count][];
            this.most = most;
            this.started = now;
            this.broken = bad;
        }

        public String hash() {
            return hash;
        }

        public long started() {
            return started;
        }

        public boolean add(int index, int count, byte[] data) {
            if (broken) return false;
            if (count != parts.length || index < 0 || index >= parts.length || parts[index] != null) {
                broken = true;
                return false;
            }
            bytes += data.length;
            if (bytes > most) {
                broken = true;
                return false;
            }
            parts[index] = data;
            received++;
            return true;
        }

        public boolean broken() {
            return broken;
        }

        public boolean complete() {
            return !broken && received == parts.length;
        }

        public byte[] join() throws IOException {
            if (!complete()) throw new IOException("Missing chunks: " + received + " of " + parts.length);
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) bytes);
            for (byte[] part : parts) out.write(part);
            byte[] data = out.toByteArray();
            if (!SyncCodec.hash(data).equals(hash)) throw new IOException("The rules did not arrive whole");
            return data;
        }
    }
}
