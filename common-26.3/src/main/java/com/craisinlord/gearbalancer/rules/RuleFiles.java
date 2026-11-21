package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.Common;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

public final class RuleFiles {
    private RuleFiles() {
    }

    public static Path folder() {
        return Common.config().resolve("rules");
    }

    public static void readme() {
        try (InputStream in = RuleFiles.class.getResourceAsStream("/gear_balancer/rules-README.md")) {
            if (in == null) return;
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            Path file = folder().resolve("README.md");
            if (!text.equals(Common.read(file))) Common.write(file, text);
        } catch (IOException broken) {
            Common.LOGGER.warn("Could not write the rules readme", broken);
        }
    }

    public static Map<String, String> files() {
        Map<String, String> out = new TreeMap<>();
        Path folder = folder();
        if (!Files.isDirectory(folder)) return out;
        try (Stream<Path> list = Files.list(folder)) {
            for (Path file : list.filter(path -> path.getFileName().toString().endsWith(".json")).sorted().toList()) out.put(file.getFileName().toString(), Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException broken) {
            Common.LOGGER.error("Could not read the rules folder", broken);
        }
        return out;
    }
}
