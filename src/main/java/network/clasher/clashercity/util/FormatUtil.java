package network.clasher.clashercity.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.ArrayList;
import java.util.List;

/**
 * Adventure MiniMessage + legacy '&' color formatting, text wrapping, and identifier validation helpers.
 */
public final class FormatUtil {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEGACY_AMP = LegacyComponentSerializer.legacyAmpersand();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private FormatUtil() {}

    public static Component mm(String input) {
        return MM.deserialize(input == null ? "" : input);
    }

    public static Component parseFlexible(String input) {
        if (input == null || input.isEmpty()) return Component.empty();
        if (input.contains("<") && input.contains(">")) return MM.deserialize(input);
        return LEGACY_AMP.deserialize(input);
    }

    public static Component prefixed(String prefixConfig, String body) {
        return parseFlexible(prefixConfig).append(parseFlexible(body));
    }

    public static Component noItalic(Component component) {
        return component.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static String escape(String raw) {
        return raw == null ? "" : MM.escapeTags(raw.replace("\\", "\\\\"));
    }

    public static String truncate(String raw, int maxLen) {
        if (raw == null || maxLen <= 0) return "";
        if (raw.length() <= maxLen) return raw;
        if (maxLen <= 3) return raw.substring(0, maxLen);
        return raw.substring(0, maxLen - 3) + "...";
    }

    public static List<String> wrapPlain(String raw, int maxWidth) {
        if (raw == null || raw.isEmpty()) return List.of();
        int width = Math.max(1, maxWidth);
        List<String> lines = new ArrayList<>();
        for (String paragraph : raw.split("\\R", -1)) {
            String trimmed = paragraph.trim();
            if (trimmed.isEmpty()) continue;
            StringBuilder current = new StringBuilder();
            for (String word : trimmed.split("\\s+")) {
                while (word.length() > width) {
                    if (!current.isEmpty()) {
                        lines.add(current.toString());
                        current.setLength(0);
                    }
                    lines.add(word.substring(0, width));
                    word = word.substring(width);
                }
                if (current.isEmpty()) {
                    current.append(word);
                } else if (current.length() + 1 + word.length() <= width) {
                    current.append(' ').append(word);
                } else {
                    lines.add(current.toString());
                    current.setLength(0);
                    current.append(word);
                }
            }
            if (!current.isEmpty()) {
                lines.add(current.toString());
            }
        }
        return List.copyOf(lines);
    }

    public static List<String> wrapLore(String miniPrefix, String plainText, int maxWidth) {
        String prefix = miniPrefix == null ? "" : miniPrefix;
        List<String> wrapped = wrapPlain(plainText, maxWidth);
        if (wrapped.isEmpty()) return List.of();
        List<String> result = new ArrayList<>(wrapped.size());
        for (String line : wrapped) {
            result.add(prefix + escape(line));
        }
        return List.copyOf(result);
    }

    public static int visibleLength(String miniOrPlain) {
        if (miniOrPlain == null || miniOrPlain.isEmpty()) return 0;
        return PLAIN.serialize(parseFlexible(miniOrPlain)).length();
    }

    public static void validateId(String id) {
        if (id == null || id.length() > 32 || !id.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("ID must be 1-32 characters using letters, numbers, _ or -.");
        }
    }
}
