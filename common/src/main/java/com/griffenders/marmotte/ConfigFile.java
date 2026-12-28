package com.griffenders.marmotte;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** The part of TOML that server.toml needs: sections, comments, booleans, integers, strings and lists of strings. */
final class ConfigFile {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern TEXT = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"|'([^']*)'");

    static final class Option<T> implements Supplier<T> {
        private final String section;
        private final String name;
        private final T fallback;
        private final List<String> comment;
        private final Function<String, T> reader;
        private final Function<T, String> writer;
        private volatile T value;

        private Option(String section, String name, T fallback, List<String> comment,
                       Function<String, T> reader, Function<T, String> writer) {
            this.section = section;
            this.name = name;
            this.fallback = fallback;
            this.comment = comment;
            this.reader = reader;
            this.writer = writer;
            this.value = fallback;
        }

        @Override
        public T get() {
            return value;
        }

        private String key() {
            return section + "." + name;
        }
    }

    private final List<Option<?>> options = new ArrayList<>();
    private String section = "";
    private Path path;
    private FileTime lastRead;

    ConfigFile section(String name) {
        section = name;
        return this;
    }

    Option<Boolean> flag(String name, boolean fallback, String... comment) {
        return add(name, fallback, List.of(comment), text -> switch (text) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException("true or false expected");
        }, String::valueOf);
    }

    Option<Integer> number(String name, int fallback, int min, int max, String... comment) {
        var lines = new ArrayList<>(List.of(comment));
        lines.add("Default: " + fallback + ", from " + min + " to " + max);
        return add(name, fallback, lines, text -> {
            int number = Integer.parseInt(text.replace("_", ""));
            if (number < min || number > max) {
                throw new IllegalArgumentException("must be from " + min + " to " + max);
            }
            return number;
        }, String::valueOf);
    }

    Option<String> text(String name, String fallback, String... comment) {
        return add(name, fallback, List.of(comment), ConfigFile::unquote, ConfigFile::quote);
    }

    <E extends Enum<E>> Option<E> choice(String name, E fallback, String... comment) {
        return add(name, fallback, List.of(comment),
                text -> Enum.valueOf(fallback.getDeclaringClass(), unquote(text).toUpperCase()), value -> quote(value.name()));
    }

    Option<List<String>> list(String name, List<String> fallback, Predicate<String> valid, String... comment) {
        return add(name, fallback, List.of(comment), text -> {
            if (!text.startsWith("[") || !text.endsWith("]")) {
                throw new IllegalArgumentException("a list in brackets expected");
            }
            var values = new ArrayList<String>();
            var matcher = TEXT.matcher(text);
            while (matcher.find()) {
                String value = unquote(matcher.group());
                if (valid.test(value)) {
                    values.add(value);
                } else {
                    LOGGER.warn("Ignoring \"{}\" in {}", value, name);
                }
            }
            return List.copyOf(values);
        }, values -> values.stream().map(ConfigFile::quote).collect(Collectors.joining(", ", "[", "]")));
    }

    private <T> Option<T> add(String name, T fallback, List<String> comment, Function<String, T> reader, Function<T, String> writer) {
        var option = new Option<>(section, name, fallback, comment, reader, writer);
        options.add(option);
        return option;
    }

    void open(Path file) {
        path = file;
        refresh();
    }

    /** Reads the file again if it was saved since the last time, writes it if it is missing or incomplete. */
    void refresh() {
        try {
            if (Files.notExists(path)) {
                write();
                return;
            }
            FileTime saved = Files.getLastModifiedTime(path);
            if (saved.equals(lastRead)) {
                return;
            }
            boolean first = lastRead == null;
            lastRead = saved;
            Map<String, String> found = parse(Files.readAllLines(path));
            options.forEach(option -> read(option, found.get(option.key())));
            if (!first) {
                LOGGER.info("{} reloaded", path.getFileName());
            } else if (!found.keySet().containsAll(options.stream().map(Option::key).toList())) {
                write();
            }
        } catch (IOException e) {
            LOGGER.warn("Cannot use {}, keeping the current settings", path, e);
        }
    }

    private static <T> void read(Option<T> option, String text) {
        if (text == null) {
            option.value = option.fallback;
            return;
        }
        try {
            option.value = option.reader.apply(text);
        } catch (IllegalArgumentException e) {
            option.value = option.fallback;
            LOGGER.warn("{} = {} is not valid ({}), using {}", option.key(), text, e.getMessage(), option.writer.apply(option.fallback));
        }
    }

    private static Map<String, String> parse(List<String> lines) {
        var found = new HashMap<String, String>();
        String section = "";
        String key = null;
        var value = new StringBuilder();
        for (String raw : lines) {
            String line = withoutComment(raw).strip();
            if (line.isEmpty()) {
                continue;
            }
            if (key == null) {
                if (line.startsWith("[") && line.endsWith("]")) {
                    section = line.substring(1, line.length() - 1).strip();
                    continue;
                }
                int equals = line.indexOf('=');
                if (equals < 0) {
                    LOGGER.warn("Ignoring this line of the settings: {}", raw.strip());
                    continue;
                }
                key = section + "." + line.substring(0, equals).strip();
                value.append(line.substring(equals + 1).strip());
            } else {
                value.append(' ').append(line);
            }
            // a list can span several lines
            if (value.indexOf("[") != 0 || value.charAt(value.length() - 1) == ']') {
                found.put(key, value.toString());
                key = null;
                value.setLength(0);
            }
        }
        return found;
    }

    private static String withoutComment(String line) {
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quote != 0) {
                if (c == '\\' && quote == '"') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '#') {
                return line.substring(0, i);
            }
        }
        return line;
    }

    private void write() throws IOException {
        var lines = new ArrayList<String>();
        String current = null;
        for (Option<?> option : options) {
            if (!option.section.equals(current)) {
                if (current != null) {
                    lines.add("");
                }
                current = option.section;
                lines.add("[" + current + "]");
            }
            option.comment.forEach(line -> lines.add("\t# " + line));
            lines.add("\t" + option.name + " = " + written(option));
        }
        Files.createDirectories(path.getParent());
        Files.write(path, lines);
        lastRead = Files.getLastModifiedTime(path);
    }

    private static <T> String written(Option<T> option) {
        return option.writer.apply(option.value);
    }

    private static String quote(String text) {
        return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + '"';
    }

    private static String unquote(String text) {
        var matcher = TEXT.matcher(text);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("quotes expected");
        }
        return matcher.group(2) != null ? matcher.group(2) : matcher.group(1).translateEscapes();
    }
}
