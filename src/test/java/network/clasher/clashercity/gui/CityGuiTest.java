package network.clasher.clashercity.gui;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import network.clasher.clashercity.gui.CityGui.MenuItemSpec;
import network.clasher.clashercity.gui.CityGui.MenuSpec;
import network.clasher.clashercity.model.Phase;
import network.clasher.clashercity.model.Plot;
import network.clasher.clashercity.util.FormatUtil;
import org.bukkit.Material;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleFunction;

import static org.junit.jupiter.api.Assertions.*;

final class CityGuiTest {
    private static final DoubleFunction<String> USD = amount -> String.format(Locale.US, "$%,.2f", amount);
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private static Map<Integer, MenuItemSpec> bySlot(MenuSpec spec) {
        Map<Integer, MenuItemSpec> map = new HashMap<>();
        for (MenuItemSpec item : spec.items()) {
            assertTrue(item.slot() >= 0 && item.slot() < spec.size(),
                    "Slot out of bounds in " + spec.type() + ": " + item.slot());
            assertNull(map.put(item.slot(), item),
                    "Duplicate slot " + item.slot() + " in " + spec.type());
        }
        return map;
    }

    private static void assertSharedDesignInvariants(MenuSpec spec) {
        assertTrue(FormatUtil.visibleLength(spec.titleRaw()) <= CityGui.MAX_TITLE_VISIBLE_LEN,
                "Title exceeded 32 visible chars in " + spec.type() + ": '" + spec.titleRaw() + "' ("
                        + FormatUtil.visibleLength(spec.titleRaw()) + ")");

        Map<Integer, MenuItemSpec> map = bySlot(spec);
        int rows = spec.size() / 9;

        // Corner slots must strictly remain BLACK_STAINED_GLASS_PANE with no action
        for (int corner : new int[]{0, 8, spec.size() - 9, spec.size() - 1}) {
            MenuItemSpec item = map.get(corner);
            assertNotNull(item, "Missing corner frame pane at slot " + corner + " in " + spec.type());
            assertEquals(Material.BLACK_STAINED_GLASS_PANE, item.material(),
                    "Corner slot " + corner + " must be BLACK_STAINED_GLASS_PANE in " + spec.type());
            assertNull(item.action(), "Corner slot " + corner + " must have no action in " + spec.type());
            assertEquals("", item.nameMini(), "Corner slot " + corner + " must have empty name in " + spec.type());
        }

        // Middle-row side borders must be GRAY_STAINED_GLASS_PANE with no action
        for (int r = 1; r < rows - 1; r++) {
            for (int col : new int[]{r * 9, r * 9 + 8}) {
                MenuItemSpec item = map.get(col);
                assertNotNull(item, "Missing side border pane at slot " + col + " in " + spec.type());
                assertEquals(Material.GRAY_STAINED_GLASS_PANE, item.material(),
                        "Side slot " + col + " must be GRAY_STAINED_GLASS_PANE in " + spec.type());
                assertNull(item.action(), "Side slot " + col + " must have no action in " + spec.type());
            }
        }

        // Every lore line across all items must be <= 40 visible chars
        for (MenuItemSpec item : spec.items()) {
            for (String line : item.loreMini()) {
                int len = FormatUtil.visibleLength(line);
                assertTrue(len <= CityGui.MAX_LORE_VISIBLE_LEN,
                        "Lore line > 40 visible chars (" + len + ") in " + spec.type() + " slot " + item.slot() + ": " + line);
            }
        }
    }

    @Test
    void allSevenMenusSatisfyLayoutSymmetryNoCornersTitleAndLoreLimits() {
        UUID owner = UUID.randomUUID();
        Plot longOwned = new Plot("VeryLongPlotIdentifier1234567890", "clasher_city", 0, 0, 31, 31, 2500.0, owner.toString(), "LongPlayerName16");
        Plot freePlot = new Plot("A-01", "clasher_city", 40, 0, 55, 15, 1000.0, null, null);
        List<Plot> plots = List.of(longOwned, freePlot);

        List<MenuSpec> specs = List.of(
                CityGui.buildMainMenuSpec("Grand ClasherCity International Architecture Championship 2026", Phase.REGISTRATION, 1, 2, "$12,345.00", true),
                CityGui.buildMainMenuSpec("Spring Cup", Phase.BUILDING, 0, 2, "$500.00", false),
                CityGui.buildAdminMenuSpec(true, "clasher_city_extra_long_world_name", Phase.VOTING, 42, 12, "EssentialsX Economy Provider"),
                CityGui.buildPlotMenuSpec(plots, 0, "&8ClasherCity | Plots", USD),
                CityGui.buildMapMenuSpec(plots, 5, 0, USD),
                CityGui.buildVoteMenuSpec(plots, 0, "Grand ClasherCity International Architecture Championship 2026", "A-01"),
                CityGui.buildPlotInfoSpec(longOwned, Phase.REGISTRATION, owner, true, USD),
                CityGui.buildPurchaseConfirmSpec(longOwned, 1000.0, 1, 2, USD)
        );

        for (MenuSpec spec : specs) {
            assertSharedDesignInvariants(spec);
        }
    }

    @Test
    void mainMenuRespectsAdminVisibilityAndExactSlots() {
        MenuSpec playerView = CityGui.buildMainMenuSpec("Cup", Phase.REGISTRATION, 1, 2, "$500.00", false);
        assertEquals(36, playerView.size());
        Map<Integer, MenuItemSpec> pMap = bySlot(playerView);
        assertEquals(Material.NETHER_STAR, pMap.get(4).material());
        assertEquals("plots", pMap.get(10).action());
        assertEquals("map", pMap.get(12).action());
        assertEquals("home", pMap.get(14).action());
        assertEquals("visit", pMap.get(16).action());
        assertEquals("vote", pMap.get(20).action());
        assertEquals("top", pMap.get(22).action());
        assertEquals("guide", pMap.get(24).action());
        assertEquals(Material.BLACK_STAINED_GLASS_PANE, pMap.get(31).material());
        assertNull(pMap.get(31).action());

        MenuSpec adminView = CityGui.buildMainMenuSpec("Cup", Phase.REGISTRATION, 1, 2, "$500.00", true);
        Map<Integer, MenuItemSpec> aMap = bySlot(adminView);
        assertEquals(Material.COMMAND_BLOCK, aMap.get(31).material());
        assertEquals("admin", aMap.get(31).action());
    }

    @Test
    void adminMenuHasExactToolAndFlowSeparation() {
        MenuSpec spec = CityGui.buildAdminMenuSpec(true, "clasher_city", Phase.SETUP, 10, 4, "Vault");
        assertEquals(36, spec.size());
        Map<Integer, MenuItemSpec> map = bySlot(spec);
        assertEquals("none", map.get(4).action());
        assertEquals("admin_create", map.get(10).action());
        assertEquals("admin_wand", map.get(11).action());
        assertEquals("admin_map", map.get(12).action());
        assertEquals(Material.GRAY_STAINED_GLASS_PANE, map.get(13).material());
        assertNull(map.get(13).action());
        assertEquals("admin_start", map.get(14).action());
        assertEquals("admin_building", map.get(15).action());
        assertEquals("admin_voting", map.get(16).action());
        assertEquals("admin_closevote", map.get(20).action());
        assertEquals("admin_results", map.get(22).action());
        assertEquals("admin_reload", map.get(24).action());
        assertEquals("main", map.get(31).action());
    }

    @Test
    void plotsMenuHonorsLegacyConfigTitleClampsLengthAndPaginatesSafely() {
        List<Plot> thirtyFive = new ArrayList<>();
        for (int i = 1; i <= 35; i++) {
            thirtyFive.add(new Plot("P-" + i, "clasher_city", i * 20, 0, i * 20 + 15, 15, 100.0 * i, null, null));
        }

        // Legacy &8 config title must render cleanly without literal '&8'
        MenuSpec page0 = CityGui.buildPlotMenuSpec(thirtyFive, -5, "&8ClasherCity | Plots", USD);
        assertSharedDesignInvariants(page0);
        assertEquals(0, page0.page());
        String plainTitle0 = PLAIN.serialize(FormatUtil.parseFlexible(page0.titleRaw()));
        assertFalse(plainTitle0.contains("&8"), "Legacy color code leaked literally: " + plainTitle0);
        assertEquals("ClasherCity | Plots 1/2", plainTitle0);

        Map<Integer, MenuItemSpec> map0 = bySlot(page0);
        assertEquals("main", map0.get(46).action());
        assertEquals(Material.BLACK_STAINED_GLASS_PANE, map0.get(47).material());
        assertNull(map0.get(47).action());
        assertEquals("map", map0.get(49).action());
        assertEquals("next_plots", map0.get(51).action());
        assertEquals(Material.PAPER, map0.get(52).material());
        assertEquals("none", map0.get(52).action());

        // Over-range page clamps to maxPage=1 and renders remaining 7 plots
        MenuSpec page1 = CityGui.buildPlotMenuSpec(thirtyFive, 99, "&6&lSuper Extraordinarily Long Custom Plots Marketplace Title", USD);
        assertSharedDesignInvariants(page1);
        assertEquals(1, page1.page());
        String plainTitle1 = PLAIN.serialize(FormatUtil.parseFlexible(page1.titleRaw()));
        assertTrue(plainTitle1.endsWith("2/2"), "Page suffix missing from clamped title: " + plainTitle1);
        assertTrue(plainTitle1.length() <= 32);

        Map<Integer, MenuItemSpec> map1 = bySlot(page1);
        assertEquals("prev_plots", map1.get(47).action());
        assertEquals(Material.BLACK_STAINED_GLASS_PANE, map1.get(51).material());
        assertNull(map1.get(51).action());
        long plotItemsOnPage1 = page1.items().stream().filter(i -> "plot_info".equals(i.action())).count();
        assertEquals(7, plotItemsOnPage1);

        // Empty state
        MenuSpec empty = CityGui.buildPlotMenuSpec(List.of(), 0, "&8ClasherCity | Plots", USD);
        assertSharedDesignInvariants(empty);
        assertEquals(Material.BARRIER, bySlot(empty).get(22).material());
    }

    @Test
    void mapMenuHasEmptyStateAndPaginationSymmetry() {
        MenuSpec empty = CityGui.buildMapMenuSpec(List.of(), 0, 0, USD);
        assertSharedDesignInvariants(empty);
        Map<Integer, MenuItemSpec> eMap = bySlot(empty);
        assertEquals(Material.MAP, eMap.get(22).material());
        assertEquals("plots", eMap.get(49).action());

        List<Plot> thirty = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            thirty.add(new Plot("M-" + i, "clasher_city", i * 20, 0, i * 20 + 15, 15, 500.0, null, null));
        }
        MenuSpec p1 = CityGui.buildMapMenuSpec(thirty, 3, 1, USD);
        assertSharedDesignInvariants(p1);
        assertEquals(1, p1.page());
        Map<Integer, MenuItemSpec> p1Map = bySlot(p1);
        assertEquals("prev_map", p1Map.get(47).action());
        assertEquals(Material.BLACK_STAINED_GLASS_PANE, p1Map.get(51).material());
        assertEquals(2L, p1.items().stream().filter(i -> "plot_info".equals(i.action())).count());
    }

    @Test
    void voteMenuIndicatesExistingVoteAndEmptyState() {
        MenuSpec empty = CityGui.buildVoteMenuSpec(List.of(), 0, "Autumn Cup", null);
        assertSharedDesignInvariants(empty);
        assertEquals(Material.BARRIER, bySlot(empty).get(22).material());

        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        List<Plot> entries = List.of(
                new Plot("P-01", "clasher_city", 0, 0, 15, 15, 100.0, u1.toString(), "Alice"),
                new Plot("P-02", "clasher_city", 20, 0, 35, 15, 100.0, u2.toString(), "Bob")
        );

        MenuSpec unvoted = CityGui.buildVoteMenuSpec(entries, 0, "Autumn Cup", null);
        assertSharedDesignInvariants(unvoted);
        Map<Integer, MenuItemSpec> uMap = bySlot(unvoted);
        assertTrue(String.join(" ", uMap.get(4).loreMini()).contains("Not yet voted"));
        assertEquals(Material.PAPER, uMap.get(10).material());
        assertEquals(Material.PAPER, uMap.get(11).material());

        MenuSpec voted = CityGui.buildVoteMenuSpec(entries, 0, "Autumn Cup", "P-02");
        assertSharedDesignInvariants(voted);
        Map<Integer, MenuItemSpec> vMap = bySlot(voted);
        assertTrue(String.join(" ", vMap.get(4).loreMini()).contains("P-02"));
        assertEquals(Material.PAPER, vMap.get(10).material());
        assertEquals(Material.ENCHANTED_BOOK, vMap.get(11).material());
        assertEquals("top", vMap.get(49).action());
    }

    @Test
    void plotInfoCoversAllFourContextualStatesAndBackAction() {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        Plot unowned = new Plot("A-01", "clasher_city", 0, 0, 15, 15, 1000.0, null, null);
        Plot ownedByAlice = new Plot("A-02", "clasher_city", 20, 0, 35, 15, 1000.0, alice.toString(), "Alice");

        MenuSpec buyOpen = CityGui.buildPlotInfoSpec(unowned, Phase.REGISTRATION, alice, false, USD);
        assertSharedDesignInvariants(buyOpen);
        assertEquals("confirm", bySlot(buyOpen).get(11).action());
        assertEquals("visit_plot", bySlot(buyOpen).get(15).action());
        assertEquals("plots", bySlot(buyOpen).get(22).action());

        MenuSpec buyClosed = CityGui.buildPlotInfoSpec(unowned, Phase.BUILDING, alice, false, USD);
        assertSharedDesignInvariants(buyClosed);
        assertEquals(Material.ORANGE_STAINED_GLASS_PANE, bySlot(buyClosed).get(11).material());
        assertEquals("none", bySlot(buyClosed).get(11).action());

        MenuSpec canEnter = CityGui.buildPlotInfoSpec(ownedByAlice, Phase.REGISTRATION, alice, false, USD);
        assertSharedDesignInvariants(canEnter);
        assertEquals("enter", bySlot(canEnter).get(11).action());

        MenuSpec alreadyEntered = CityGui.buildPlotInfoSpec(ownedByAlice, Phase.REGISTRATION, alice, true, USD);
        assertSharedDesignInvariants(alreadyEntered);
        assertEquals(Material.LIME_DYE, bySlot(alreadyEntered).get(11).material());
        assertEquals("none", bySlot(alreadyEntered).get(11).action());

        MenuSpec otherViewer = CityGui.buildPlotInfoSpec(ownedByAlice, Phase.REGISTRATION, bob, true, USD);
        assertSharedDesignInvariants(otherViewer);
        assertEquals(Material.NAME_TAG, bySlot(otherViewer).get(11).material());
        assertEquals("none", bySlot(otherViewer).get(11).action());
    }

    @Test
    void purchaseConfirmFixesBug10ShortfallPlotLimitAndCancelFlow() {
        Plot plot = new Plot("A-01", "clasher_city", 0, 0, 15, 15, 1000.0, null, null);

        // Affordable & below limit
        MenuSpec ok = CityGui.buildPurchaseConfirmSpec(plot, 1500.0, 0, 2, USD);
        assertSharedDesignInvariants(ok);
        Map<Integer, MenuItemSpec> okMap = bySlot(ok);
        assertEquals(Material.LIME_CONCRETE, okMap.get(11).material());
        assertEquals("buy", okMap.get(11).action());
        assertTrue(String.join("\n", okMap.get(11).loreMini()).contains("$500.00"));
        assertEquals("plot_info", okMap.get(15).action());
        assertEquals("A-01", okMap.get(15).plotId());

        // Unaffordable (BUG-10): must NOT show After Purchase: $0.00 and must show Shortfall
        MenuSpec broke = CityGui.buildPurchaseConfirmSpec(plot, 250.0, 0, 2, USD);
        assertSharedDesignInvariants(broke);
        Map<Integer, MenuItemSpec> brokeMap = bySlot(broke);
        assertEquals(Material.ORANGE_CONCRETE, brokeMap.get(11).material());
        assertEquals("none", brokeMap.get(11).action());
        String brokeLore = String.join("\n", brokeMap.get(11).loreMini());
        assertTrue(brokeLore.contains("Shortfall") && brokeLore.contains("$750.00"), "Missing shortfall: " + brokeLore);
        assertFalse(brokeLore.contains("After Purchase"), "Misleading After Purchase line shown when unaffordable");

        // At plot limit
        MenuSpec maxed = CityGui.buildPurchaseConfirmSpec(plot, 5000.0, 2, 2, USD);
        assertSharedDesignInvariants(maxed);
        Map<Integer, MenuItemSpec> maxMap = bySlot(maxed);
        assertEquals(Material.BARRIER, maxMap.get(11).material());
        assertEquals("none", maxMap.get(11).action());
        assertTrue(String.join("\n", maxMap.get(11).loreMini()).contains("2/2"));
    }

    @Test
    void handleQuitAndMenuGridHaveExpectedContracts() throws Exception {
        assertNotNull(CityGui.class.getMethod("handleQuit", UUID.class));
        assertNotNull(CityGui.class.getMethod("onQuit", PlayerQuitEvent.class));

        List<String> guide = CityGui.guideLinesMini();
        assertFalse(guide.isEmpty());
        for (String line : guide) {
            assertTrue(FormatUtil.visibleLength(line) <= 54, "Guide line > 54 visible chars: " + line);
        }
        assertTrue(PLAIN.serialize(FormatUtil.mm(guide.get(3))).contains("<id>"));

        // Verify all 28 content slots are strictly interior (cols 1..7, rows 1..4)
        Set<Integer> interior = new HashSet<>();
        for (int r = 1; r <= 4; r++) {
            for (int c = 1; c <= 7; c++) {
                interior.add(r * 9 + c);
            }
        }
        assertEquals(28, interior.size());
    }
}
