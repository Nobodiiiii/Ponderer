package com.nododiiiii.ponderer.runtime.config;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

/** The early Mixin policy file, also edited through the standard client config. */
public final class StartupPolicyFile {
    private static final Pattern LINE = Pattern.compile("([^\\r\\n]*)(\\r\\n|\\r|\\n|\\z)");
    private static final Pattern COMMENT_OR_BLANK = Pattern.compile("[ \\t\\f]*(?:[!#].*)?", Pattern.DOTALL);

    private StartupPolicyFile() {}

    public static Path path(Path gameDirectory) {
        return Path.of(System.getProperty("pondererlib.config",
            gameDirectory.resolve("config/pondererlib.properties").toString()));
    }

    public static Properties read(Path path) {
        Properties properties = new Properties();
        try (var input = Files.newInputStream(path)) {
            properties.load(input);
        } catch (NoSuchFileException ignored) {
            // Missing policy keys default to AUTO.
        } catch (IOException error) {
            throw new UncheckedIOException("Cannot read " + path, error);
        }
        return properties;
    }

    static synchronized void update(Path path, Map<String, String> changes) {
        if (changes.isEmpty()) return;
        try {
            Path target = path.toAbsolutePath();
            if (Files.isSymbolicLink(target)) target = target.toRealPath();
            String original = Files.notExists(target) ? "" : Files.readString(target, StandardCharsets.ISO_8859_1);
            String updated;
            try {
                updated = merge(original, changes);
            } catch (IllegalArgumentException error) {
                throw new IOException("Malformed Java properties", error);
            }
            if (updated.equals(original)) return;

            Files.createDirectories(target.getParent());
            Path temporary = Files.createTempFile(target.getParent(), ".pondererlib-", ".tmp");
            try {
                Files.writeString(temporary, updated, StandardCharsets.ISO_8859_1);
                try {
                    Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException error) {
            throw new UncheckedIOException("Cannot update " + path, error);
        }
    }

    private static String merge(String source, Map<String, String> values) throws IOException {
        var lines = LINE.matcher(source);
        String newline = lines.find() && !lines.group(2).isEmpty() ? lines.group(2) : System.lineSeparator();
        lines.reset();
        var missing = new LinkedHashSet<>(values.keySet());
        var result = new StringBuilder(source.length());
        boolean trailingContinuation = false;
        while (lines.find() && lines.start() < source.length()) {
            int start = lines.start();
            if (COMMENT_OR_BLANK.matcher(lines.group(1)).matches()) {
                result.append(lines.group());
                trailingContinuation = false;
                continue;
            }
            while (continued(lines.group(1)) && lines.end() < source.length()) lines.find();
            String original = source.substring(start, lines.end(1));
            Properties entry = new Properties();
            entry.load(new StringReader(original));
            String key = entry.stringPropertyNames().stream().findFirst().orElse(null);
            String value = values.get(key);
            trailingContinuation = continued(lines.group(1));
            if (value != null) {
                missing.remove(key);
                if (!value.equals(entry.getProperty(key))) {
                    original = key + "=" + value;
                    trailingContinuation = false;
                }
            }
            result.append(original).append(lines.group(2));
        }
        if (!missing.isEmpty()) {
            if (!source.isEmpty() && !source.endsWith("\n") && !source.endsWith("\r")) result.append(newline);
            // Finish a final continued value before appending the first new setting.
            if (trailingContinuation) result.append(newline);
            for (String key : missing) result.append(key).append('=').append(values.get(key)).append(newline);
        }
        return result.toString();
    }

    private static boolean continued(String line) {
        int end = line.length();
        while (end > 0 && line.charAt(end - 1) == '\\') end--;
        return (line.length() - end) % 2 == 1;
    }
}
