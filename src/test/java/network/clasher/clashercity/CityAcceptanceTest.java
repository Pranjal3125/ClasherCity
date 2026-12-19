package network.clasher.clashercity;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import network.clasher.clashercity.gui.CityGui;
import network.clasher.clashercity.gui.CityGui.MenuItemSpec;
import network.clasher.clashercity.gui.CityGui.MenuSpec;
import network.clasher.clashercity.gui.CityMenuHolder.MenuType;
import network.clasher.clashercity.map.CityMapRenderer;
import network.clasher.clashercity.model.Area;
import network.clasher.clashercity.model.Phase;
import network.clasher.clashercity.model.Plot;
import network.clasher.clashercity.util.FormatUtil;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleFunction;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Independent black-box acceptance and UI/UX rubric verification tests for ClasherCity.
 */
final class CityAcceptanceTest {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final DoubleFunction<String> USD = amount -> String.format(Locale.US, "$%,.2f", amount);

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadYaml(String relativePath) throws Exception {
        Path path = Path.of(relativePath);
        assertTrue(Files.exists(path), "Missing expected resource file: " + path.toAbsolutePath());
        try (InputStream in = Files.newInputStream(path)) {
            Object loaded = new Yaml().load(in);
            assertInstanceOf(Map.class, loaded, "YAML root must be a mapping: " + relativePath);
            return (Map<String, Object>) loaded;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object obj, String label) {
        assertInstanceOf(Map.class, obj, "Expected map for " + label);
        return (Map<String, Object>) obj;
    }

    @Test
    @SuppressWarnings("unchecked")
    void pluginYmlAndConfigYmlMatchCommandsPermissionsAndStackContracts() throws Exception {
        Map<String, Object> pluginYml = loadYaml("src/main/resources/plugin.yml");
        assertEquals("26.2", String.valueOf(pluginYml.get("api-version")), "Paper api-version must be 26.2");
        assertEquals("network.clasher.clashercity.ClasherCityPlugin", pluginYml.get("main"));

        List<String> depends = (List<String>) pluginYml.get("depend");
        assertNotNull(depends);
        assertTrue(depends.containsAll(List.of("WorldGuard", "Vault")), "Hard dependencies missing: " + depends);

        Map<String, Object> commands = asMap(pluginYml.get("commands"), "plugin.yml commands");
        List<String> expectedCommands = List.of("clcity", "city", "citymap", "plots", "plot", "buildvote", "buildtop");
        assertEquals(Set.copyOf(expectedCommands), commands.keySet(), "Declared commands must match CityCommands");
        for (String cmd : expectedCommands) {
            Map<String, Object> entry = asMap(commands.get(cmd), "command " + cmd);
            assertNotNull(entry.get("description"), "Missing description for /" + cmd);
            assertFalse(String.valueOf(entry.get("description")).isBlank());
            assertNotNull(entry.get("usage"), "Missing usage for /" + cmd);
            assertFalse(String.valueOf(entry.get("usage")).isBlank());
        }

        Map<String, Object> permissions = asMap(pluginYml.get("permissions"), "plugin.yml permissions");
        assertEquals(Set.of("clashercity.admin", "clashercity.bypass", "clashercity.judge"), permissions.keySet());
        assertEquals("op", String.valueOf(asMap(permissions.get("clashercity.admin"), "admin perm").get("default")));
        assertEquals("op", String.valueOf(asMap(permissions.get("clashercity.bypass"), "bypass perm").get("default")));
        assertEquals(Boolean.FALSE, asMap(permissions.get("clashercity.judge"), "judge perm").get("default"));

        Map<String, Object> config = loadYaml("src/main/resources/config.yml");
        Map<String, Object> city = asMap(config.get("city"), "config city");
        assertNotNull(city.get("world"));

        Map<String, Object> plots = asMap(config.get("plots"), "config plots");
        assertNotNull(plots.get("minimum-size"));
        assertNotNull(plots.get("allow-multiple"));
        assertNotNull(plots.get("max-per-player"));
        assertNotNull(plots.get("gui-title"));
        assertFalse(String.valueOf(plots.get("gui-title")).isBlank());

        Map<String, Object> protection = asMap(config.get("protection"), "config protection");
        assertEquals("plot_", protection.get("plot-region-prefix"));
        assertEquals("road_", protection.get("road-region-prefix"));
        assertEquals("public_", protection.get("public-region-prefix"));

        Map<String, Object> judging = asMap(config.get("judging"), "config judging");
        Map<String, Object> categories = asMap(judging.get("categories"), "config judging.categories");
        int rubricTotal = categories.values().stream().mapToInt(v -> ((Number) v).intValue()).sum();
        assertEquals(100, rubricTotal, "Default judging.categories must total 100");

        Map<String, Object> rewards = asMap(config.get("rewards"), "config rewards");
        assertTrue(rewards.containsKey("first-commands"));
        assertTrue(rewards.containsKey("second-commands"));
        assertTrue(rewards.containsKey("third-commands"));

        Map<String, Object> messages = asMap(config.get("messages"), "config messages");
        assertNotNull(messages.get("prefix"));
    }

    @Test
    void allSevenGuiMenusSatisfyRubricInvariantsAndEdgeCases() {
        UUID viewer = UUID.randomUUID();
        UUID other = UUID.randomUUID();

        List<Plot> thirtyPlots = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            boolean owned = i % 2 == 0;
            thirtyPlots.add(new Plot(
                    "VeryLongPlotIdentifierNumber_" + i,
                    "clasher_city",
                    i * 20, 0, i * 20 + 15, 15,
                    1250.0 * i,
                    owned ? other.toString() : null,
                    owned ? "BuilderNameMax16" : null
            ));
        }

        Plot unownedPlot = new Plot("ExtremelyLongPlotId_123456789012", "clasher_city", 0, 0, 15, 15, 2500.0, null, null);
        Plot ownedPlot = new Plot("A-01", "clasher_city", 20, 0, 35, 15, 1000.0, viewer.toString(), "ViewerPlayer");

        List<MenuSpec> allSpecs = List.of(
                CityGui.buildMainMenuSpec("Extremely Long Championship Title Exceeding Tooltip Width", Phase.REGISTRATION, 1, 2, "$99,999,999.99", true),
                CityGui.buildMainMenuSpec("Spring Cup", Phase.SETUP, 0, 1, "$0.00", false),
                CityGui.buildAdminMenuSpec(false, "very_long_custom_clasher_city_world_name", Phase.BUILDING, 30, 12, "SuperLongEconomyProviderName"),
                CityGui.buildPlotMenuSpec(List.of(), 0, "&8ClasherCity | Plots", USD),
                CityGui.buildPlotMenuSpec(thirtyPlots, 0, "&6&lExcessively Long Configured Plots Title For Testing", USD),
                CityGui.buildPlotMenuSpec(thirtyPlots, 99, "&8ClasherCity | Plots", USD),
                CityGui.buildMapMenuSpec(List.of(), 0, 0, USD),
                CityGui.buildMapMenuSpec(thirtyPlots, 4, 1, USD),
                CityGui.buildVoteMenuSpec(List.of(), 0, "Grand ClasherCity Championship 2026", null),
                CityGui.buildVoteMenuSpec(thirtyPlots.subList(0, 4), 0, "Grand ClasherCity Championship 2026", thirtyPlots.get(1).id()),
                CityGui.buildPlotInfoSpec(unownedPlot, Phase.REGISTRATION, viewer, false, USD),
                CityGui.buildPlotInfoSpec(unownedPlot, Phase.VOTING, viewer, false, USD),
                CityGui.buildPlotInfoSpec(ownedPlot, Phase.REGISTRATION, viewer, false, USD),
                CityGui.buildPlotInfoSpec(ownedPlot, Phase.REGISTRATION, viewer, true, USD),
                CityGui.buildPlotInfoSpec(ownedPlot, Phase.BUILDING, other, true, USD),
                CityGui.buildPurchaseConfirmSpec(unownedPlot, 5000.0, 0, 2, USD),
                CityGui.buildPurchaseConfirmSpec(unownedPlot, 100.0, 0, 2, USD),
                CityGui.buildPurchaseConfirmSpec(unownedPlot, 5000.0, 2, 2, USD)
        );

        EnumSet<MenuType> coveredTypes = EnumSet.noneOf(MenuType.class);
        for (MenuSpec spec : allSpecs) {
            coveredTypes.add(spec.type());
            assertRubricInvariants(spec);
        }
        assertEquals(EnumSet.allOf(MenuType.class), coveredTypes, "All 7 MenuTypes must be verified");

        // Affordability shortfall safety (no misleading $0.00 After Purchase)
        MenuSpec unaffordable = CityGui.buildPurchaseConfirmSpec(unownedPlot, 100.0, 0, 2, USD);
        MenuItemSpec actionItem = slotMap(unaffordable).get(11);
        assertEquals("none", actionItem.action());
        String unaffordableLore = String.join("\n", actionItem.loreMini());
        assertFalse(unaffordableLore.contains("After Purchase"), "Must not show After Purchase when unaffordable");
        assertTrue(unaffordableLore.contains("Shortfall") && unaffordableLore.contains("$2,400.00"));

        // Vote indicator in VOTE menu
        MenuSpec votedSpec = CityGui.buildVoteMenuSpec(thirtyPlots.subList(0, 4), 0, "Cup", thirtyPlots.get(1).id());
        Map<Integer, MenuItemSpec> voteMap = slotMap(votedSpec);
        assertTrue(String.join(" ", voteMap.get(4).loreMini()).contains("Vote Cast:"));
        assertEquals(Material.ENCHANTED_BOOK, voteMap.get(11).material());
        assertEquals(Material.PAPER, voteMap.get(10).material());

        // Guide chat width <= 54 visible chars
        List<String> guide = CityGui.guideLinesMini();
        assertFalse(guide.isEmpty());
        for (String line : guide) {
            int len = FormatUtil.visibleLength(line);
            assertTrue(len <= 54, "Guide line exceeded 54 visible chars (" + len + "): " + line);
        }
    }

    private static Map<Integer, MenuItemSpec> slotMap(MenuSpec spec) {
        Map<Integer, MenuItemSpec> map = new HashMap<>();
        for (MenuItemSpec item : spec.items()) {
            assertTrue(item.slot() >= 0 && item.slot() < spec.size(), "Slot out of bounds: " + item.slot());
            assertNull(map.put(item.slot(), item), "Duplicate slot " + item.slot() + " in " + spec.type());
        }
        return map;
    }

    private static void assertRubricInvariants(MenuSpec spec) {
        int titleLen = FormatUtil.visibleLength(spec.titleRaw());
        assertTrue(titleLen <= 32, "Title > 32 visible chars (" + titleLen + ") in " + spec.type() + ": " + spec.titleRaw());

        Map<Integer, MenuItemSpec> map = slotMap(spec);
        int rows = spec.size() / 9;

        // Frame corners must contain zero functional buttons
        for (int corner : new int[]{0, 8, spec.size() - 9, spec.size() - 1}) {
            MenuItemSpec item = map.get(corner);
            assertNotNull(item, "Corner " + corner + " missing in " + spec.type());
            assertEquals(Material.BLACK_STAINED_GLASS_PANE, item.material(), "Corner " + corner + " not frame pane in " + spec.type());
            assertNull(item.action(), "Functional button found in corner " + corner + " of " + spec.type());
        }

        // Side borders must contain zero functional buttons
        for (int r = 1; r < rows - 1; r++) {
            for (int side : new int[]{r * 9, r * 9 + 8}) {
                MenuItemSpec item = map.get(side);
                assertNotNull(item, "Side border " + side + " missing in " + spec.type());
                assertEquals(Material.GRAY_STAINED_GLASS_PANE, item.material(), "Side border " + side + " wrong material in " + spec.type());
                assertNull(item.action(), "Functional button found in side border " + side + " of " + spec.type());
            }
        }

        // Every lore line across every item must be <= 40 visible chars
        for (MenuItemSpec item : spec.items()) {
            for (String line : item.loreMini()) {
                int len = FormatUtil.visibleLength(line);
                assertTrue(len <= 40, "Lore line > 40 visible chars (" + len + ") in " + spec.type() + " slot " + item.slot() + ": " + line);
            }
        }
    }

    @Test
    void cityMapRendererBlackBoxChecksLegendEmptyStateAndLongPlotIdBounds() {
        // 1. Empty state renders cleanly inside 128x128 with legend
        BufferedImage emptyImg = CityMapRenderer.renderMapImage(List.of(), List.of());
        assertEquals(128, emptyImg.getWidth());
        assertEquals(128, emptyImg.getHeight());
        assertTrue(countNonColor(emptyImg, 5, 15, 122, 115, CityMapRenderer.COLOR_BG) > 20, "Empty state label missing");
        assertLegendSwatchesPresent(emptyImg);

        // 2. Non-empty map with all 4 feature types + long plot ID adjacent to neighbor
        UUID owner = UUID.randomUUID();
        List<Plot> plots = List.of(
                new Plot("ABCDEFGHIJKLMNOPQRSTUVWXYZ_12345", "clasher_city", 0, 0, 31, 31, 1000.0, null, null),
                new Plot("SOLD-01", "clasher_city", 36, 0, 67, 31, 1500.0, owner.toString(), "Alice")
        );
        List<Area> areas = List.of(
                new Area("MAIN-RD", "clasher_city", "ROAD", 32, 0, 35, 31),
                new Area("PLAZA", "clasher_city", "PUBLIC", 0, 32, 67, 45)
        );
        BufferedImage fullImg = CityMapRenderer.renderMapImage(plots, areas);
        assertEquals(128, fullImg.getWidth());
        assertEquals(128, fullImg.getHeight());
        assertLegendSwatchesPresent(fullImg);

        // White plot text pixels must not bleed into background margins above/below centered geometry
        assertFalse(containsRgb(fullImg, 5, 15, 122, 24, java.awt.Color.WHITE.getRGB()), "Plot label bled above viewport geometry");
        assertFalse(containsRgb(fullImg, 5, 106, 122, 115, java.awt.Color.WHITE.getRGB()), "Plot label bled below viewport geometry");
    }

    private static void assertLegendSwatchesPresent(BufferedImage img) {
        assertTrue(containsRgb(img, 4, 117, 124, 127, CityMapRenderer.COLOR_FREE.getRGB()), "Missing Free legend swatch");
        assertTrue(containsRgb(img, 4, 117, 124, 127, CityMapRenderer.COLOR_SOLD.getRGB()), "Missing Sold legend swatch");
        assertTrue(containsRgb(img, 4, 117, 124, 127, CityMapRenderer.COLOR_ROAD.getRGB()), "Missing Road legend swatch");
        assertTrue(containsRgb(img, 4, 117, 124, 127, CityMapRenderer.COLOR_PUBLIC.getRGB()), "Missing Public legend swatch");
    }

    private static boolean containsRgb(BufferedImage img, int x1, int y1, int x2, int y2, int rgb) {
        for (int y = y1; y <= y2; y++) {
            for (int x = x1; x <= x2; x++) {
                if (img.getRGB(x, y) == rgb) return true;
            }
        }
        return false;
    }

    private static int countNonColor(BufferedImage img, int x1, int y1, int x2, int y2, java.awt.Color bg) {
        int bgRgb = bg.getRGB();
        int count = 0;
        for (int y = y1; y <= y2; y++) {
            for (int x = x1; x <= x2; x++) {
                if (img.getRGB(x, y) != bgRgb) count++;
            }
        }
        return count;
    }

    @Test
    void formatUtilSafelyEscapesAdversarialMiniMessageInputsAndWrapsWithinBounds() {
        List<String> adversarial = List.of(
                "<score>",
                "<key>",
                "Player<score:foo:bar>Name\\",
                "<key:key.jump>\\<red>Test\\",
                "<hover:show_text:'<red>hi'>click</hover>\\",
                "\\\\<gold>backslash"
        );
        for (String raw : adversarial) {
            String escaped = FormatUtil.escape(raw);
            String rendered = PLAIN.serialize(FormatUtil.mm("<gray>" + escaped + "</gray>"));
            assertEquals(raw, rendered, "Adversarial MiniMessage input was not preserved literally: " + raw);

            List<String> lore = FormatUtil.wrapLore("<gray>", raw, 24);
            assertFalse(lore.isEmpty());
            for (String line : lore) {
                assertTrue(FormatUtil.visibleLength(line) <= 24, "Wrapped lore exceeded width 24: " + line);
            }
        }
    }

    @Test
    void bugAuditLogAccountsForAllDiscoveredBugs() throws Exception {
        Path auditPath = Path.of("docs/BUG_AUDIT_LOG.md");
        assertTrue(Files.exists(auditPath), "Missing docs/BUG_AUDIT_LOG.md");
        String content = Files.readString(auditPath);

        for (int i = 1; i <= 23; i++) {
            String bugId = String.format(Locale.ROOT, "BUG-%02d", i);
            Pattern tableRow = Pattern.compile("\\|\\s*\\*\\*" + bugId + "\\*\\*\\s*\\|[^\\r\\n]*\\|\\s*Fixed\\s*\\|");
            assertTrue(tableRow.matcher(content).find(), "Summary table missing Fixed row for " + bugId);
            assertTrue(content.contains("### " + bugId + " "), "Detailed section missing for " + bugId);
        }
    }
}
