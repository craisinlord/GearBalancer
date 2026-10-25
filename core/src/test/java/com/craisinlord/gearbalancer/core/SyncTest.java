package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class SyncTest {
    private static Map<String, String> bigRules() {
        Map<String, String> files = new TreeMap<>();
        Random random = new Random(7);
        for (int file = 0; file < 2; file++) {
            StringBuilder text = new StringBuilder("{\"format\":1,\"rules\":[");
            for (int index = 0; index < 2500; index++) {
                int item = (file * 2500 + index) % 2000;
                if (index > 0) text.append(',');
                text.append("{\"id\":\"r").append(file).append('_').append(index).append("\",\"note\":\"").append("x".repeat(20 + random.nextInt(20)))
                        .append("\",\"select\":{\"items\":[\"pack:item_").append(item).append("\"]},\"change\":{\"attribute\":\"minecraft:generic.attack_damage\",\"op\":\"set_shown\",\"value\":")
                        .append(random.nextInt(500)).append("}}");
            }
            files.put("big_" + file + ".json", text.append("]}").toString());
        }
        return files;
    }

    @Test
    void fiveThousandChangesRoundTrip() throws IOException {
        Map<String, String> files = bigRules();
        assertTrue(files.values().stream().anyMatch(text -> text.length() > 188_000), "one file is over 188,000 characters");
        Rules rules = Rules.read(files);
        assertFalse(rules.hasErrors(), rules.problems.toString());
        assertEquals(5000, rules.rules.size());
        byte[] packed = SyncCodec.pack(files);
        List<byte[]> chunks = SyncCodec.split(packed, SyncCodec.CHUNK);
        SyncCodec.Assembler assembler = new SyncCodec.Assembler(SyncCodec.hash(packed), chunks.size(), SyncCodec.MOST_BYTES, 0);
        for (int index = 0; index < chunks.size(); index++) assertTrue(assembler.add(index, chunks.size(), chunks.get(index)));
        assertEquals(files, SyncCodec.unpack(assembler.join(), SyncCodec.MOST_BYTES));
    }

    private static byte[] noise(int size) {
        byte[] data = new byte[size];
        new Random(3).nextBytes(data);
        return data;
    }

    @Test
    void reorderedChunksStillJoin() throws IOException {
        byte[] data = noise(650_000);
        List<byte[]> chunks = SyncCodec.split(data, SyncCodec.CHUNK);
        assertEquals(4, chunks.size());
        List<Integer> order = new ArrayList<>(List.of(0, 1, 2, 3));
        Collections.reverse(order);
        SyncCodec.Assembler assembler = new SyncCodec.Assembler(SyncCodec.hash(data), 4, SyncCodec.MOST_BYTES, 0);
        for (int index : order) assembler.add(index, 4, chunks.get(index));
        assertEquals(SyncCodec.hash(data), SyncCodec.hash(assembler.join()));
    }

    @Test
    void missingRepeatedAndWrongChunksAreRefused() {
        byte[] data = noise(650_000);
        List<byte[]> chunks = SyncCodec.split(data, SyncCodec.CHUNK);
        SyncCodec.Assembler missing = new SyncCodec.Assembler(SyncCodec.hash(data), 4, SyncCodec.MOST_BYTES, 0);
        for (int index = 0; index < 3; index++) missing.add(index, 4, chunks.get(index));
        assertFalse(missing.complete());
        assertThrows(IOException.class, missing::join);
        SyncCodec.Assembler repeated = new SyncCodec.Assembler(SyncCodec.hash(data), 4, SyncCodec.MOST_BYTES, 0);
        repeated.add(0, 4, chunks.get(0));
        assertFalse(repeated.add(0, 4, chunks.get(0)));
        assertTrue(repeated.broken());
        SyncCodec.Assembler swapped = new SyncCodec.Assembler(SyncCodec.hash(data), 4, SyncCodec.MOST_BYTES, 0);
        swapped.add(0, 4, chunks.get(1));
        swapped.add(1, 4, chunks.get(0));
        swapped.add(2, 4, chunks.get(2));
        swapped.add(3, 4, chunks.get(3));
        assertThrows(IOException.class, swapped::join);
        SyncCodec.Assembler wrongCount = new SyncCodec.Assembler(SyncCodec.hash(data), 4, SyncCodec.MOST_BYTES, 0);
        assertFalse(wrongCount.add(0, 5, chunks.get(0)));
        assertTrue(new SyncCodec.Assembler("x", Integer.MAX_VALUE, SyncCodec.MOST_EDIT_BYTES, 0).broken());
    }

    @Test
    void fileNamesAreChecked() {
        assertTrue(SyncCodec.safeName("ultimate_tools.json"));
        assertFalse(SyncCodec.safeName("../server.properties"));
        assertFalse(SyncCodec.safeName("a/b.json"));
        assertFalse(SyncCodec.safeName(".json"));
        assertFalse(SyncCodec.safeName("rules.txt"));
    }

    @Test
    void badPackedDataThrows() {
        assertThrows(IOException.class, () -> SyncCodec.unpack(new byte[] {1, 2, 3}, SyncCodec.MOST_BYTES));
    }

    @Test
    void onlyRealHashesAreNames() {
        assertTrue(SyncCodec.isHash(SyncCodec.hash(new byte[] {1, 2, 3})));
        assertFalse(SyncCodec.isHash("../../x"));
        assertFalse(SyncCodec.isHash("C:/Users/a"));
        assertFalse(SyncCodec.isHash(null));
        assertFalse(SyncCodec.isHash("A".repeat(64)));
        assertFalse(SyncCodec.isHash("0".repeat(63) + "/"));
    }
}
