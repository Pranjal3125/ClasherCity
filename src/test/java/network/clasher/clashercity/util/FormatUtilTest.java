package network.clasher.clashercity.util;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class FormatUtilTest {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    @Test
    void validatesPlotAndAreaIdentifiers() {
        assertDoesNotThrow(() -> FormatUtil.validateId("A-01"));
        assertDoesNotThrow(() -> FormatUtil.validateId("ROAD_north_1"));
        assertThrows(IllegalArgumentException.class, () -> FormatUtil.validateId(""));
        assertThrows(IllegalArgumentException.class, () -> FormatUtil.validateId("bad id with spaces"));
        assertThrows(IllegalArgumentException.class, () -> FormatUtil.validateId("a".repeat(33)));
    }

    @Test
    void parsesLegacyAndMiniMessageCleanly() {
        String legacy = PLAIN.serialize(FormatUtil.parseFlexible("&8[&6ClasherCity&8] "));
        String mini = PLAIN.serialize(FormatUtil.parseFlexible("<gold>ClasherCity</gold>"));
        assertEquals("[ClasherCity] ", legacy);
        assertEquals("ClasherCity", mini);
    }

    @Test
    void escapesTagsSafelyIncludingTrailingBackslash() {
        String raw = "Plot<red>Name\\";
        String escaped = FormatUtil.escape(raw);
        String rendered = PLAIN.serialize(FormatUtil.mm("<gray>" + escaped + "</gray>"));
        assertEquals(raw, rendered);
        assertEquals("", FormatUtil.escape(null));
    }

    @Test
    void truncatesStringsSafely() {
        assertEquals("", FormatUtil.truncate(null, 10));
        assertEquals("", FormatUtil.truncate("abc", 0));
        assertEquals("abc", FormatUtil.truncate("abc", 5));
        assertEquals("ab", FormatUtil.truncate("abcdef", 2));
        assertEquals("abcd...", FormatUtil.truncate("abcdefghij", 7));
    }

    @Test
    void wrapsPlainTextWithinMaxWidth() {
        List<String> lines = FormatUtil.wrapPlain("Click here to inspect and claim this awesome city building plot", 20);
        assertFalse(lines.isEmpty());
        for (String line : lines) {
            assertTrue(line.length() <= 20, "Line exceeded width 20: " + line);
        }
        assertEquals("Click here to", lines.get(0));

        List<String> longWord = FormatUtil.wrapPlain("SuperLongUnbrokenPlotIdentifier1234567890", 12);
        assertEquals(4, longWord.size());
        for (String chunk : longWord) {
            assertTrue(chunk.length() <= 12);
        }
        assertTrue(FormatUtil.wrapPlain("", 20).isEmpty());
    }

    @Test
    void wrapsLoreWithPrefixAndEscapesAngles() {
        List<String> lore = FormatUtil.wrapLore("<gray>", "Owner <Steve> built a giant clocktower", 22);
        assertFalse(lore.isEmpty());
        for (String line : lore) {
            assertTrue(line.startsWith("<gray>"));
            assertTrue(FormatUtil.visibleLength(line) <= 22);
        }
        String combined = String.join(" ", lore.stream().map(s -> PLAIN.serialize(FormatUtil.mm(s))).toList());
        assertTrue(combined.contains("<Steve>"));
    }

    @Test
    void measuresVisibleLengthForMiniMessageAndLegacy() {
        assertEquals(0, FormatUtil.visibleLength(null));
        assertEquals(0, FormatUtil.visibleLength(""));
        assertEquals(17, FormatUtil.visibleLength("<gold><bold>ClasherCity</bold></gold> | <aqua>1/2</aqua>"));
        assertEquals(19, FormatUtil.visibleLength("&8ClasherCity | Plots"));
        assertEquals(5, FormatUtil.visibleLength("\\<arg>"));
    }

    @Test
    void escapedUsagePlaceholdersRenderLiterally() {
        String rendered = PLAIN.serialize(FormatUtil.mm("<yellow>Usage: /clcity createplot \\<id> \\<price></yellow>"));
        assertEquals("Usage: /clcity createplot <id> <price>", rendered);
    }
}
