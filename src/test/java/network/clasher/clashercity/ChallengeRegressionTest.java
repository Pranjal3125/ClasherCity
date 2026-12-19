package network.clasher.clashercity;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import network.clasher.clashercity.gui.CityGui;
import network.clasher.clashercity.gui.CityGui.MenuItemSpec;
import network.clasher.clashercity.gui.CityGui.MenuSpec;
import network.clasher.clashercity.gui.CityMenuHolder;
import network.clasher.clashercity.map.CityMapRenderer;
import network.clasher.clashercity.model.Area;
import network.clasher.clashercity.model.Phase;
import network.clasher.clashercity.model.Plot;
import network.clasher.clashercity.util.FormatUtil;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.DoubleFunction;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Gate 2 empirical challenge & boundary regression tests for ClasherCity.
 */
final class ChallengeRegressionTest {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final DoubleFunction<String> USD = amount -> String.format(Locale.US, "$%,.2f", amount);

    private static Map<Integer, MenuItemSpec> slotMap(MenuSpec spec) {
        Map<Integer, MenuItemSpec> map = new HashMap<>();
        for (MenuItemSpec item : spec.items()) {
            assertNull(map.put(item.slot(), item), "Duplicate slot " + item.slot() + " in " + spec.type());
        }
        return map;
    }

    private static boolean containsColorInViewport(BufferedImage img, Color target) {
        int rgb = target.getRGB();
        for (int y = CityMapRenderer.VIEWPORT_Y; y < CityMapRenderer.VIEWPORT_Y + CityMapRenderer.VIEWPORT_H; y++) {
            for (int x = CityMapRenderer.VIEWPORT_X; x < CityMapRenderer.VIEWPORT_X + CityMapRenderer.VIEWPORT_W; x++) {
                if (img.getRGB(x, y) == rgb) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void formatUtilHandlesNullBlankTrailingBackslashesHexAndSmallTruncateBounds() {
        assertEquals("", FormatUtil.escape(null));
        assertEquals("", FormatUtil.escape(""));
        assertEquals("end\\", PLAIN.serialize(FormatUtil.mm("<gray>" + FormatUtil.escape("end\\") + "</gray>")));

        String injected = "<click:run_command:/op me><red><score><key:key.jump></red></click>\\";
        assertEquals(injected, PLAIN.serialize(FormatUtil.mm("<white>" + FormatUtil.escape(injected) + "</white>")));

        assertEquals("", FormatUtil.truncate("abcdef", -5));
        assertEquals("", FormatUtil.truncate("abcdef", 0));
        assertEquals("a", FormatUtil.truncate("abcdef", 1));
        assertEquals("ab", FormatUtil.truncate("abcdef", 2));
        assertEquals("abc", FormatUtil.truncate("abcdef", 3));
        assertEquals("a...", FormatUtil.truncate("abcdef", 4));

        assertTrue(FormatUtil.wrapPlain("   \n\t  ", 20).isEmpty());
        List<String> unbroken = FormatUtil.wrapPlain("X".repeat(85), 36);
        assertEquals(List.of("X".repeat(36), "X".repeat(36), "X".repeat(13)), unbroken);

        List<String> wrappedLore = FormatUtil.wrapLore("<gray>", "<score>_" + "Z".repeat(40), 36);
        assertFalse(wrappedLore.isEmpty());
        for (String line : wrappedLore) {
            assertTrue(FormatUtil.visibleLength(line) <= 36, "Wrapped lore line exceeded 36 visible chars: " + line);
        }

        assertEquals(2, FormatUtil.visibleLength("<#ff00aa>Hi</#ff00aa>"));
        assertEquals(2, FormatUtil.visibleLength("&#ff00aaHi"));
        assertEquals(2, FormatUtil.visibleLength("&x&f&f&0&0&a&aHi"));
    }

    @Test
    void guiPaginationBoundaries28_29_56_57AndExtremePagesClampCleanly() {
        List<Plot> plots57 = new ArrayList<>();
        for (int i = 1; i <= 57; i++) {
            plots57.add(new Plot("P-" + i, "clasher_city", i * 20, 0, i * 20 + 15, 15, 100.0, null, null));
        }

        // 28 plots -> single page (maxPage=0), no prev/next buttons
        MenuSpec p28 = CityGui.buildPlotMenuSpec(plots57.subList(0, 28), 0, "&8ClasherCity | Plots", USD);
        assertEquals(0, p28.page());
        assertEquals(28, p28.items().stream().filter(i -> "plot_info".equals(i.action())).count());
        assertNull(slotMap(p28).get(47).action());
        assertNull(slotMap(p28).get(51).action());

        // 29 plots -> 2 pages; page 0 has next, page 1 has 1 item + prev
        MenuSpec p29Page0 = CityGui.buildPlotMenuSpec(plots57.subList(0, 29), 0, "&8ClasherCity | Plots", USD);
        assertEquals("next_plots", slotMap(p29Page0).get(51).action());
        MenuSpec p29Page1 = CityGui.buildPlotMenuSpec(plots57.subList(0, 29), 1, "&8ClasherCity | Plots", USD);
        assertEquals(1, p29Page1.page());
        assertEquals(1, p29Page1.items().stream().filter(i -> "plot_info".equals(i.action())).count());
        assertEquals("prev_plots", slotMap(p29Page1).get(47).action());
        assertNull(slotMap(p29Page1).get(51).action());

        // 56 plots -> 2 pages; page 1 has 28 items and no next
        MenuSpec p56Page1 = CityGui.buildPlotMenuSpec(plots57.subList(0, 56), 1, "&8ClasherCity | Plots", USD);
        assertEquals(1, p56Page1.page());
        assertEquals(28, p56Page1.items().stream().filter(i -> "plot_info".equals(i.action())).count());
        assertNull(slotMap(p56Page1).get(51).action());

        // 57 plots -> 3 pages; Integer.MAX_VALUE clamps to page 2 with 1 item, Integer.MIN_VALUE clamps to 0
        MenuSpec p57Max = CityGui.buildPlotMenuSpec(plots57, Integer.MAX_VALUE, "&8ClasherCity | Plots", USD);
        assertEquals(2, p57Max.page());
        assertEquals(1, p57Max.items().stream().filter(i -> "plot_info".equals(i.action())).count());
        assertEquals("prev_plots", slotMap(p57Max).get(47).action());
        assertNull(slotMap(p57Max).get(51).action());

        MenuSpec p57Min = CityGui.buildPlotMenuSpec(plots57, Integer.MIN_VALUE, "&8ClasherCity | Plots", USD);
        assertEquals(0, p57Min.page());
        assertEquals(28, p57Min.items().stream().filter(i -> "plot_info".equals(i.action())).count());

        assertEquals(0, new CityMenuHolder(CityMenuHolder.MenuType.PLOTS, -99).page());
    }

    @Test
    void guiHandlesZeroPricePennyShortfallExactBalanceMaxPlotsAndMissingVotedPlot() {
        Plot freePlot = new Plot("FREE-01", "clasher_city", 0, 0, 15, 15, 0.0, null, null);
        MenuSpec freeConfirm = CityGui.buildPurchaseConfirmSpec(freePlot, 0.0, 0, 2, USD);
        assertEquals("buy", slotMap(freeConfirm).get(11).action());

        Plot pennyPlot = new Plot("PENNY-01", "clasher_city", 0, 0, 15, 15, 0.01, null, null);
        MenuSpec pennyShort = CityGui.buildPurchaseConfirmSpec(pennyPlot, 0.0, 0, 2, USD);
        MenuItemSpec pennyBtn = slotMap(pennyShort).get(11);
        assertEquals("none", pennyBtn.action());
        assertEquals(Material.ORANGE_CONCRETE, pennyBtn.material());
        assertTrue(String.join("\n", pennyBtn.loreMini()).contains("$0.01"));

        Plot exactPlot = new Plot("EXACT-01", "clasher_city", 0, 0, 15, 15, 250.0, null, null);
        MenuSpec exactConfirm = CityGui.buildPurchaseConfirmSpec(exactPlot, 250.0, 1, 2, USD);
        MenuItemSpec exactBtn = slotMap(exactConfirm).get(11);
        assertEquals("buy", exactBtn.action());
        assertTrue(String.join("\n", exactBtn.loreMini()).contains("After Purchase"));
        assertTrue(String.join("\n", exactBtn.loreMini()).contains("$0.00"));

        // maxPlots reached (even if maxPlots config was <= 0, clamped to 1)
        MenuSpec limitConfirm = CityGui.buildPurchaseConfirmSpec(freePlot, 1000.0, 1, 0, USD);
        assertEquals("none", slotMap(limitConfirm).get(11).action());
        assertEquals(Material.BARRIER, slotMap(limitConfirm).get(11).material());

        // Vote menu when player's voted plot ID is missing from current list
        UUID owner = UUID.randomUUID();
        Plot p1 = new Plot("ExtremelyLongPlotId_123456789012", "clasher_city", 0, 0, 15, 15, 100.0, owner.toString(), "LongOwnerNameHere1234567890");
        MenuSpec voteMissing = CityGui.buildVoteMenuSpec(List.of(p1), 0, "Cup", "DELETED-PLOT");
        Map<Integer, MenuItemSpec> vMap = slotMap(voteMissing);
        assertTrue(String.join(" ", vMap.get(4).loreMini()).contains("Vote Cast:"));
        assertEquals(Material.PAPER, vMap.get(10).material());
        assertFalse(String.join(" ", vMap.get(10).loreMini()).contains("Left-Click: Cast vote"));

        // Adversarial titles always clamp <= 32 visible chars
        for (String titleCfg : List.of("My <3 Plots", "Plots <score>", "&8" + "A".repeat(45), "<red>" + "B".repeat(45) + "</red>")) {
            MenuSpec spec = CityGui.buildPlotMenuSpec(List.of(p1), 0, titleCfg, USD);
            assertTrue(FormatUtil.visibleLength(spec.titleRaw()) <= CityGui.MAX_TITLE_VISIBLE_LEN,
                    "Title exceeded 32 visible chars for '" + titleCfg + "': " + spec.titleRaw());
        }
    }

    @Test
    void cityMapRendererHandlesTinyNegative100To1AspectAndRoadOnly() {
        // 1x1 tiny plot
        BufferedImage tiny = CityMapRenderer.renderMapImage(
                List.of(new Plot("TINY", "clasher_city", 5, 5, 5, 5, 10.0, null, null)),
                List.of()
        );
        assertTrue(containsColorInViewport(tiny, CityMapRenderer.COLOR_FREE));

        // Negative coordinates + 100:1 aspect ratio
        BufferedImage wideNeg = CityMapRenderer.renderMapImage(
                List.of(new Plot("WIDE_NEG", "clasher_city", -10000, -100, -9001, -91, 100.0, null, null)),
                List.of()
        );
        assertTrue(containsColorInViewport(wideNeg, CityMapRenderer.COLOR_FREE));

        // 0 plots + 1 road
        BufferedImage roadOnly = CityMapRenderer.renderMapImage(
                List.of(),
                List.of(new Area("MAIN-RD", "clasher_city", "ROAD", -10, -10, 10, 10))
        );
        assertTrue(containsColorInViewport(roadOnly, CityMapRenderer.COLOR_ROAD));

        // Touching adjacent plots 0..15 and 16..31
        BufferedImage touching = CityMapRenderer.renderMapImage(
                List.of(
                        new Plot("P1", "clasher_city", 0, 0, 15, 15, 100.0, null, null),
                        new Plot("P2", "clasher_city", 16, 0, 31, 15, 100.0, UUID.randomUUID().toString(), "Bob")
                ),
                List.of()
        );
        assertTrue(containsColorInViewport(touching, CityMapRenderer.COLOR_FREE));
        assertTrue(containsColorInViewport(touching, CityMapRenderer.COLOR_SOLD));
    }

    @Test
    void cityMapRendererDoesNotDropPlotsAtFarRightOrBottomEdgeOfLargeCity() {
        UUID bob = UUID.randomUUID();

        // Minimum-size 10x10 sold plot at far right edge x=9990..9999 of a 0..9999 city
        BufferedImage rightEdge = CityMapRenderer.renderMapImage(
                List.of(
                        new Plot("WEST", "clasher_city", 0, 0, 9, 9, 100.0, null, null),
                        new Plot("EAST", "clasher_city", 9990, 0, 9999, 9, 100.0, bob.toString(), "Bob")
                ),
                List.of()
        );
        assertTrue(containsColorInViewport(rightEdge, CityMapRenderer.COLOR_FREE), "West plot missing");
        assertTrue(containsColorInViewport(rightEdge, CityMapRenderer.COLOR_SOLD),
                "Far-right plot at x=9990..9999 was silently dropped by viewport clamping");

        // Minimum-size 10x10 sold plot at far bottom edge z=9990..9999 of a 0..9999 city
        BufferedImage bottomEdge = CityMapRenderer.renderMapImage(
                List.of(
                        new Plot("NORTH", "clasher_city", 0, 0, 9, 9, 100.0, null, null),
                        new Plot("SOUTH", "clasher_city", 0, 9990, 9, 9999, 100.0, bob.toString(), "Bob")
                ),
                List.of()
        );
        assertTrue(containsColorInViewport(bottomEdge, CityMapRenderer.COLOR_FREE), "North plot missing");
        assertTrue(containsColorInViewport(bottomEdge, CityMapRenderer.COLOR_SOLD),
                "Far-bottom plot at z=9990..9999 was silently dropped by viewport clamping");

        // 1x1 plot and 1x1 road area at negative-to-positive extreme coordinates
        BufferedImage extreme = CityMapRenderer.renderMapImage(
                List.of(
                        new Plot("MIN", "clasher_city", -1_000_000, -1_000_000, -1_000_000, -1_000_000, 10.0, null, null),
                        new Plot("MAX", "clasher_city", 1_000_000, 1_000_000, 1_000_000, 1_000_000, 10.0, bob.toString(), "Bob")
                ),
                List.of(
                        new Area("EDGE-RD", "clasher_city", "ROAD", 1_000_000, -1_000_000, 1_000_000, -1_000_000)
                )
        );
        assertTrue(containsColorInViewport(extreme, CityMapRenderer.COLOR_FREE), "Extreme min plot missing");
        assertTrue(containsColorInViewport(extreme, CityMapRenderer.COLOR_SOLD), "Extreme max 1x1 plot missing");
        assertTrue(containsColorInViewport(extreme, CityMapRenderer.COLOR_ROAD), "Extreme edge 1x1 road missing");

        // Degenerate 1-block city span at negative coordinates
        BufferedImage singleBlock = CityMapRenderer.renderMapImage(
                List.of(new Plot("ONE", "clasher_city", -500, -500, -500, -500, 0.0, bob.toString(), "Bob")),
                List.of()
        );
        assertTrue(containsColorInViewport(singleBlock, CityMapRenderer.COLOR_SOLD));

        // Viewport frame border (x=4, x=123, y=14, y=116) must never be overwritten by edge plots
        int dividerRgb = CityMapRenderer.COLOR_DIVIDER.getRGB();
        assertEquals(dividerRgb, rightEdge.getRGB(4, 60));
        assertEquals(dividerRgb, rightEdge.getRGB(123, 60));
        assertEquals(dividerRgb, bottomEdge.getRGB(60, 14));
        assertEquals(dividerRgb, bottomEdge.getRGB(60, 116));
    }
}
