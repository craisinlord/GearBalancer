package com.craisinlord.gearbalancer.core;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class Snapshot {
    public static final int FORMAT = 1;
    private static final Gson GSON = new Gson();

    public int format = FORMAT;
    public String name = "";
    public String created = "";
    public String minecraft = "";
    public Map<String, String> mods = new TreeMap<>();
    public List<Entry> entries = new ArrayList<>();

    public static String fingerprint(Map<String, String> mods) {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> mod : new TreeMap<>(mods).entrySet()) text.append(mod.getKey()).append('=').append(mod.getValue()).append('\n');
        return SyncCodec.hash(text.toString().getBytes(StandardCharsets.UTF_8)).substring(0, 24);
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try (Writer out = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
            GSON.toJson(this, out);
        }
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }

    public void saveGzip(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try (Writer out = new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(temporary)), StandardCharsets.UTF_8)) {
            GSON.toJson(this, out);
        }
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }

    public static Snapshot loadGzip(Path file) throws IOException {
        try (Reader in = new InputStreamReader(new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8)) {
            return checked(GSON.fromJson(in, Snapshot.class));
        } catch (JsonParseException broken) {
            throw new IOException("Not a snapshot: " + broken.getMessage(), broken);
        }
    }

    private static Snapshot checked(Snapshot snapshot) throws IOException {
        if (snapshot == null || snapshot.entries == null) throw new IOException("Empty snapshot");
        if (snapshot.format > FORMAT) throw new IOException("Made by a newer version");
        return snapshot;
    }

    public static Snapshot load(Path file) throws IOException {
        try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Snapshot snapshot = GSON.fromJson(in, Snapshot.class);
            if (snapshot == null || snapshot.entries == null) throw new IOException("Empty snapshot");
            if (snapshot.format > FORMAT) throw new IOException("Made by a newer version");
            return snapshot;
        } catch (JsonParseException broken) {
            throw new IOException("Not a snapshot: " + broken.getMessage(), broken);
        }
    }
}
