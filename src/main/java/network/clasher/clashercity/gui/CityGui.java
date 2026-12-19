package network.clasher.clashercity.gui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import network.clasher.clashercity.ClasherCityPlugin;
import network.clasher.clashercity.model.Phase;
import network.clasher.clashercity.model.Plot;
import network.clasher.clashercity.storage.CityDatabase;
import network.clasher.clashercity.util.FormatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.DoubleFunction;

/**
 * Paginated, InventoryHolder-secured Adventure MiniMessage GUIs for ClasherCity
 * backed by a pure-JVM MenuSpec view-model for deterministic headless verification.
 */
public final class CityGui implements Listener {
    public static final int MAX_TITLE_VISIBLE_LEN = 32;
    public static final int LORE_WRAP_WIDTH = 36;
    public static final int MAX_LORE_VISIBLE_LEN = 40;
    public static final int GRID_PAGE_SIZE = 28;

    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    public record MenuItemSpec(
            int slot,
            Material material,
            String nameMini,
            List<String> loreMini,
            String action,
            String plotId
    ) {
        public MenuItemSpec {
            loreMini = loreMini == null ? List.of() : List.copyOf(loreMini);
            nameMini = nameMini == null ? "" : nameMini;
        }
    }

    public record MenuSpec(
            CityMenuHolder.MenuType type,
            int size,
            int page,
            String titleRaw,
            List<MenuItemSpec> items
    ) {
        public MenuSpec {
            items = items == null ? List.of() : List.copyOf(items);
            titleRaw = titleRaw == null ? "" : titleRaw;
        }
    }

    private final ClasherCityPlugin plugin;
    private final CityDatabase db;
    private final Economy economy;
    private final NamespacedKey keyAction;
    private final NamespacedKey keyPlot;
    private final Map<UUID, Long> lastGuiAction = new HashMap<>();

    public CityGui(ClasherCityPlugin plugin, CityDatabase db, Economy economy) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.keyAction = new NamespacedKey(plugin, "action");
        this.keyPlot = new NamespacedKey(plugin, "plot_id");
    }

    // -------------------------------------------------------------------------
    // Public Bukkit Inventory Openers
    // -------------------------------------------------------------------------

    public void openMainMenu(Player player) {
        int owned = 0;
        try {
            owned = db.countOwnedPlots(player.getUniqueId());
        } catch (SQLException ex) {
            plugin.getLogger().warning("Could not count owned plots for " + player.getName() + ": " + ex.getMessage());
        }
        String bal = formatMoney(economy.getBalance(player));
        MenuSpec spec = buildMainMenuSpec(
                db.tournamentName(),
                db.phase(),
                owned,
                plugin.maxPlotsPerPlayer(),
                bal,
                player.hasPermission("clashercity.admin")
        );
        openSpec(player, spec);
    }

    public void openAdminMenu(Player player) {
        String worldName = plugin.getConfig().getString("city.world", "clasher_city");
        boolean worldLoaded = Bukkit.getWorld(worldName) != null;
        int plotCount = 0;
        int areaCount = 0;
        try {
            plotCount = db.getPlots().size();
            areaCount = db.getAreas().size();
        } catch (SQLException ex) {
            plugin.getLogger().warning("Could not read admin counts: " + ex.getMessage());
        }
        MenuSpec spec = buildAdminMenuSpec(
                worldLoaded,
                worldName,
                db.phase(),
                plotCount,
                areaCount,
                economy != null ? economy.getName() : "Vault"
        );
        openSpec(player, spec);
    }

    public void openPlotMenu(Player player, int page) {
        List<Plot> plots;
        try {
            plots = db.getPlots();
        } catch (SQLException ex) {
            player.sendMessage(plugin.msg("<red>Could not load plots.</red>"));
            return;
        }
        String titleCfg = plugin.getConfig().getString("plots.gui-title", "&8ClasherCity | Plots");
        MenuSpec spec = buildPlotMenuSpec(plots, page, titleCfg, this::formatMoney);
        openSpec(player, spec);
    }

    public void openPlotInfoMenu(Player player, String id) {
        try {
            Plot p = db.getPlot(id);
            if (p == null) {
                player.sendMessage(plugin.msg("<red>Plot not found.</red>"));
                return;
            }
            boolean entered = db.isTournamentEntry(p.id());
            MenuSpec spec = buildPlotInfoSpec(p, db.phase(), player.getUniqueId(), entered, this::formatMoney);
            openSpec(player, spec);
        } catch (SQLException ex) {
            player.sendMessage(plugin.msg("<red>Database error.</red>"));
        }
    }

    public void openPurchaseConfirm(Player player, String id) {
        Plot plot;
        try {
            plot = db.getPlot(id);
        } catch (SQLException ex) {
            player.sendMessage(plugin.msg("<red>Database error.</red>"));
            return;
        }
        if (plot == null) {
            player.sendMessage(plugin.msg("<red>Plot not found.</red>"));
            return;
        }
        if (plot.isOwned()) {
            player.sendMessage(plugin.msg("<red>That plot is already owned by " + FormatUtil.escape(plot.ownerName()) + ".</red>"));
            return;
        }
        if (db.phase() != Phase.REGISTRATION) {
            player.sendMessage(plugin.msg("<red>Plot purchases are only open during registration.</red>"));
            return;
        }

        int ownedPlots = 0;
        try {
            ownedPlots = db.countOwnedPlots(player.getUniqueId());
        } catch (SQLException ex) {
            player.sendMessage(plugin.msg("<red>Database error.</red>"));
            return;
        }
        double balance = economy.getBalance(player);
        MenuSpec spec = buildPurchaseConfirmSpec(plot, balance, ownedPlots, plugin.maxPlotsPerPlayer(), this::formatMoney);
        openSpec(player, spec);
    }

    public void openMapMenu(Player player, int page) {
        List<Plot> plots;
        int areaCount;
        try {
            plots = db.getPlots();
            areaCount = db.getAreas().size();
        } catch (SQLException ex) {
            player.sendMessage(plugin.msg("<red>Could not load map.</red>"));
            return;
        }
        MenuSpec spec = buildMapMenuSpec(plots, areaCount, page, this::formatMoney);
        openSpec(player, spec);
    }

    public void openVoteMenu(Player player, int page) {
        if (db.phase() != Phase.VOTING) {
            player.sendMessage(plugin.msg("<red>Voting is not open right now.</red>"));
            return;
        }
        if (!plugin.isEligibleVoter(player)) {
            player.sendMessage(plugin.msg("<red>You do not meet the minimum playtime requirement.</red>"));
            return;
        }
        List<Plot> eligible = new ArrayList<>();
        String votedPlotId;
        try {
            for (Plot p : db.getTournamentPlots()) {
                if (!p.ownerUuid().equals(player.getUniqueId().toString())) {
                    eligible.add(p);
                }
            }
            votedPlotId = db.getVotedPlotId(player.getUniqueId());
        } catch (SQLException ex) {
            player.sendMessage(plugin.msg("<red>Could not load tournament entries.</red>"));
            return;
        }
        MenuSpec spec = buildVoteMenuSpec(eligible, page, db.tournamentName(), votedPlotId);
        openSpec(player, spec);
    }

    // -------------------------------------------------------------------------
    // Pure-JVM View-Model Spec Builders (Test-safe, Zero Bukkit Server calls)
    // -------------------------------------------------------------------------

    public static MenuSpec buildMainMenuSpec(
            String tournamentName,
            Phase phase,
            int ownedPlots,
            int maxPlots,
            String balanceFormatted,
            boolean isAdmin
    ) {
        Phase safePhase = phase == null ? Phase.SETUP : phase;
        String safeTourney = (tournamentName == null || tournamentName.isBlank()) ? "ClasherCity Championship" : tournamentName;
        String safeBalance = (balanceFormatted == null || balanceFormatted.isBlank()) ? "$0.00" : balanceFormatted;
        int safeMax = Math.max(1, maxPlots);
        int safeOwned = Math.max(0, ownedPlots);

        Map<Integer, MenuItemSpec> slots = initFramedSlots(36);

        List<String> statusLore = new ArrayList<>();
        statusLore.add("<gray>Tournament:</gray>");
        statusLore.addAll(FormatUtil.wrapLore("<white>", safeTourney, LORE_WRAP_WIDTH));
        statusLore.add("<gray>Phase:</gray> " + phaseBadge(safePhase));
        statusLore.add("<gray>Your Plots:</gray> <white>" + safeOwned + "/" + safeMax + "</white>");
        statusLore.add("<gray>Balance:</gray> <yellow>" + FormatUtil.escape(FormatUtil.truncate(safeBalance, 24)) + "</yellow>");
        statusLore.add("");
        statusLore.add("<gold>▸ Welcome to ClasherCity</gold>");
        slots.put(4, new MenuItemSpec(4, Material.NETHER_STAR, "<gold><bold>★ City Status</bold></gold>", statusLore, "none", null));

        slots.put(10, new MenuItemSpec(
                10,
                Material.LIME_CONCRETE,
                "<green><bold>● Plot Marketplace</bold></green>",
                loreCard(
                        List.of("<gray>Browse available & sold</gray>", "<gray>building plots in the city.</gray>"),
                        "<green>▸ Click to browse plots</green>"
                ),
                "plots",
                null
        ));

        slots.put(12, new MenuItemSpec(
                12,
                Material.FILLED_MAP,
                "<aqua><bold>● City Map</bold></aqua>",
                loreCard(
                        List.of("<gray>Interactive grid overview</gray>", "<gray>of all city plot statuses.</gray>"),
                        "<aqua>▸ Click to open map view</aqua>"
                ),
                "map",
                null
        ));

        slots.put(14, new MenuItemSpec(
                14,
                Material.OAK_DOOR,
                "<gold><bold>● My Plot / Home</bold></gold>",
                loreCard(
                        List.of("<gray>Your Plots:</gray> <white>" + safeOwned + "/" + safeMax + "</white>",
                                "<gray>Warp directly to your plot.</gray>"),
                        "<gold>▸ Click to teleport home</gold>"
                ),
                "home",
                null
        ));

        slots.put(16, new MenuItemSpec(
                16,
                Material.COMPASS,
                "<aqua><bold>● Visit Spawn</bold></aqua>",
                loreCard(
                        List.of("<gray>Travel to the central</gray>", "<gray>ClasherCity plaza spawn.</gray>"),
                        "<aqua>▸ Click to visit spawn</aqua>"
                ),
                "visit",
                null
        ));

        slots.put(20, new MenuItemSpec(
                20,
                Material.WRITABLE_BOOK,
                "<light_purple><bold>● Tournament & Voting</bold></light_purple>",
                loreCard(
                        List.of("<gray>Phase:</gray> " + phaseBadge(safePhase),
                                "<gray>Vote for top builds here.</gray>"),
                        "<light_purple>▸ Click to open voting</light_purple>"
                ),
                "vote",
                null
        ));

        slots.put(22, new MenuItemSpec(
                22,
                Material.GOLD_INGOT,
                "<gold><bold>● Leaderboard</bold></gold>",
                loreCard(
                        List.of("<gray>View live player votes and</gray>", "<gray>judge rubric standings.</gray>"),
                        "<gold>▸ Click to view standings</gold>"
                ),
                "top",
                null
        ));

        slots.put(24, new MenuItemSpec(
                24,
                Material.KNOWLEDGE_BOOK,
                "<aqua><bold>● City Guide</bold></aqua>",
                loreCard(
                        List.of("<gray>Quick command summary &</gray>", "<gray>tournament step-by-step.</gray>"),
                        "<aqua>▸ Click for chat guide</aqua>"
                ),
                "guide",
                null
        ));

        if (isAdmin) {
            slots.put(31, new MenuItemSpec(
                    31,
                    Material.COMMAND_BLOCK,
                    "<red><bold>★ Admin Panel</bold></red>",
                    loreCard(
                            List.of("<gray>Manage world, plots, phases,</gray>", "<gray>voting, and configuration.</gray>"),
                            "<red>▸ Click to open admin tools</red>"
                    ),
                    "admin",
                    null
            ));
        }

        String title = "<gold><bold>ClasherCity</bold></gold> <dark_gray>|</dark_gray> <white>Main Menu</white>";
        return new MenuSpec(CityMenuHolder.MenuType.MAIN, 36, 0, title, List.copyOf(slots.values()));
    }

    public static MenuSpec buildAdminMenuSpec(
            boolean worldLoaded,
            String worldName,
            Phase phase,
            int plotCount,
            int areaCount,
            String economyName
    ) {
        Phase safePhase = phase == null ? Phase.SETUP : phase;
        String safeWorld = (worldName == null || worldName.isBlank()) ? "clasher_city" : worldName;
        String safeEcon = (economyName == null || economyName.isBlank()) ? "Vault" : economyName;

        Map<Integer, MenuItemSpec> slots = initFramedSlots(36);

        List<String> statusLore = new ArrayList<>();
        statusLore.add("<gray>World:</gray> " + (worldLoaded
                ? "<green>" + FormatUtil.escape(FormatUtil.truncate(safeWorld, 24)) + "</green>"
                : "<red>Not Loaded</red>"));
        statusLore.add("<gray>Phase:</gray> " + phaseBadge(safePhase));
        statusLore.add("<gray>Plots:</gray> <white>" + Math.max(0, plotCount) + "</white> <dark_gray>•</dark_gray> <gray>Areas:</gray> <white>" + Math.max(0, areaCount) + "</white>");
        statusLore.add("<gray>Economy:</gray> <yellow>" + FormatUtil.escape(FormatUtil.truncate(safeEcon, 24)) + "</yellow>");
        statusLore.add("");
        statusLore.add("<gray>Staff management controls</gray>");
        slots.put(4, new MenuItemSpec(4, Material.NETHER_STAR, "<red><bold>★ Server & Event Status</bold></red>", statusLore, "none", null));

        slots.put(10, new MenuItemSpec(
                10, Material.GRASS_BLOCK, "<green><bold>● Load/Create World</bold></green>",
                loreCard(List.of("<gray>Command:</gray> <white>/clcity create</white>", "<gray>Ensures flat city world.</gray>"), "<green>▸ Click to initialize world</green>"),
                "admin_create", null
        ));
        slots.put(11, new MenuItemSpec(
                11, Material.BLAZE_ROD, "<gold><bold>● Selection Wand</bold></gold>",
                loreCard(List.of("<gray>Command:</gray> <white>/clcity wand</white>", "<gray>Mark plot/area corners.</gray>"), "<gold>▸ Click to receive wand</gold>"),
                "admin_wand", null
        ));
        slots.put(12, new MenuItemSpec(
                12, Material.FILLED_MAP, "<aqua><bold>● Give Physical Map</bold></aqua>",
                loreCard(List.of("<gray>Command:</gray> <white>/clcity mapitem</white>", "<gray>128x128 spawn frame map.</gray>"), "<aqua>▸ Click to receive map</aqua>"),
                "admin_map", null
        ));

        // Vertical divider separating world/map tools from tournament controls
        slots.put(13, borderPane(13, Material.GRAY_STAINED_GLASS_PANE));

        slots.put(14, new MenuItemSpec(
                14, Material.EMERALD, "<green><bold>● Start Tournament</bold></green>",
                loreCard(List.of("<gray>Command:</gray> <white>/clcity start</white>", "<gray>Opens plot REGISTRATION.</gray>"), "<green>▸ Click to start event</green>"),
                "admin_start", null
        ));
        slots.put(15, new MenuItemSpec(
                15, Material.CLOCK, "<gold><bold>● Building Phase</bold></gold>",
                loreCard(List.of("<gray>Phase:</gray> <white>BUILDING</white>", "<gray>Unlocks entered plot building.</gray>"), "<gold>▸ Click to start building</gold>"),
                "admin_building", null
        ));
        slots.put(16, new MenuItemSpec(
                16, Material.BOOK, "<light_purple><bold>● Open Voting</bold></light_purple>",
                loreCard(List.of("<gray>Phase:</gray> <white>VOTING</white>", "<gray>Opens /buildvote & scoring.</gray>"), "<light_purple>▸ Click to open voting</light_purple>"),
                "admin_voting", null
        ));

        slots.put(20, new MenuItemSpec(
                20, Material.REDSTONE_BLOCK, "<red><bold>● Close Voting</bold></red>",
                loreCard(List.of("<gray>Command:</gray> <white>/clcity closevote</white>", "<gray>Finalizes winners & rewards.</gray>"), "<red>▸ Click to finalize event</red>"),
                "admin_closevote", null
        ));
        slots.put(22, new MenuItemSpec(
                22, Material.GOLD_BLOCK, "<gold><bold>● Leaderboard</bold></gold>",
                loreCard(List.of("<gray>Command:</gray> <white>/clcity results</white>", "<gray>Shows current standings.</gray>"), "<gold>▸ Click to view results</gold>"),
                "admin_results", null
        ));
        slots.put(24, new MenuItemSpec(
                24, Material.REPEATER, "<aqua><bold>● Reload Config</bold></aqua>",
                loreCard(List.of("<gray>Command:</gray> <white>/clcity reload</white>", "<gray>Reloads YAML & protections.</gray>"), "<aqua>▸ Click to reload config</aqua>"),
                "admin_reload", null
        ));

        slots.put(31, new MenuItemSpec(
                31, Material.ARROW, "<gold>◂ Back to Main Menu</gold>",
                List.of("<gray>Return to ClasherCity hub</gray>"),
                "main", null
        ));

        String title = "<gold><bold>ClasherCity</bold></gold> <dark_gray>|</dark_gray> <red>Admin Panel</red>";
        return new MenuSpec(CityMenuHolder.MenuType.ADMIN, 36, 0, title, List.copyOf(slots.values()));
    }

    public static MenuSpec buildPlotMenuSpec(
            List<Plot> plots,
            int page,
            String guiTitleConfig,
            DoubleFunction<String> priceFormatter
    ) {
        List<Plot> safePlots = plots == null ? List.of() : plots;
        DoubleFunction<String> fmt = safeFormatter(priceFormatter);
        int maxPage = Math.max(0, (safePlots.size() - 1) / GRID_PAGE_SIZE);
        int safePage = Math.max(0, Math.min(page, maxPage));

        long soldCount = safePlots.stream().filter(Plot::isOwned).count();
        long freeCount = safePlots.size() - soldCount;

        Map<Integer, MenuItemSpec> slots = initFramedSlots(54);

        slots.put(4, new MenuItemSpec(
                4,
                Material.EMERALD,
                "<gold><bold>★ Plot Marketplace</bold></gold>",
                loreCard(
                        List.of(
                                "<gray>Total Plots:</gray> <white>" + safePlots.size() + "</white>",
                                "<gray>Available:</gray> <green>" + freeCount + "</green> <dark_gray>•</dark_gray> <gray>Sold:</gray> <red>" + soldCount + "</red>"
                        ),
                        "<aqua>▸ Select a plot to inspect</aqua>"
                ),
                "none",
                null
        ));

        if (safePlots.isEmpty()) {
            List<String> emptyLore = new ArrayList<>();
            emptyLore.addAll(FormatUtil.wrapLore("<gray>", "No plots exist in the city yet.", LORE_WRAP_WIDTH));
            emptyLore.addAll(FormatUtil.wrapLore("<yellow>", "Admins can create plots with /clcity createplot.", LORE_WRAP_WIDTH));
            slots.put(22, new MenuItemSpec(22, Material.BARRIER, "<red><bold>● No Plots Available</bold></red>", emptyLore, "none", null));
        } else {
            int start = safePage * GRID_PAGE_SIZE;
            for (int i = 0; i < CONTENT_SLOTS.length && start + i < safePlots.size(); i++) {
                Plot p = safePlots.get(start + i);
                boolean sold = p.isOwned();
                int slot = CONTENT_SLOTS[i];
                String priceStr = FormatUtil.truncate(fmt.apply(p.price()), 22);
                List<String> meta = new ArrayList<>();
                meta.add("<gray>Size:</gray> <white>" + p.width() + " × " + p.depth() + "</white>");
                meta.add("<gray>Price:</gray> <yellow>" + FormatUtil.escape(priceStr) + "</yellow>");
                if (sold) {
                    String owner = FormatUtil.truncate(safeOwner(p.ownerName()), 24);
                    meta.add("<gray>Owner:</gray> <red>" + FormatUtil.escape(owner) + "</red>");
                } else {
                    meta.add("<gray>Status:</gray> <green>Available</green>");
                }
                slots.put(slot, new MenuItemSpec(
                        slot,
                        sold ? Material.RED_CONCRETE : Material.LIME_CONCRETE,
                        (sold ? "<red>● " : "<green>● ") + FormatUtil.escape(p.id()) + (sold ? "</red>" : "</green>"),
                        loreCard(meta, "<gold>▸ Click for details</gold>"),
                        "plot_info",
                        p.id()
                ));
            }
        }

        populateGridFooter(
                slots,
                safePage,
                maxPage,
                "prev_plots",
                "next_plots",
                new MenuItemSpec(
                        49,
                        Material.FILLED_MAP,
                        "<aqua><bold>● City Map View</bold></aqua>",
                        List.of("<gray>Switch to the plot map grid</gray>", "", "<aqua>▸ Click to switch view</aqua>"),
                        "map",
                        null
                )
        );

        String title = buildPlotsTitle(guiTitleConfig, safePage, maxPage);
        return new MenuSpec(CityMenuHolder.MenuType.PLOTS, 54, safePage, title, List.copyOf(slots.values()));
    }

    public static MenuSpec buildMapMenuSpec(
            List<Plot> plots,
            int areaCount,
            int page,
            DoubleFunction<String> priceFormatter
    ) {
        List<Plot> safePlots = plots == null ? List.of() : plots;
        DoubleFunction<String> fmt = safeFormatter(priceFormatter);
        int maxPage = Math.max(0, (safePlots.size() - 1) / GRID_PAGE_SIZE);
        int safePage = Math.max(0, Math.min(page, maxPage));

        long soldCount = safePlots.stream().filter(Plot::isOwned).count();
        long freeCount = safePlots.size() - soldCount;

        Map<Integer, MenuItemSpec> slots = initFramedSlots(54);

        slots.put(4, new MenuItemSpec(
                4,
                Material.FILLED_MAP,
                "<aqua><bold>★ City Overview</bold></aqua>",
                loreCard(
                        List.of(
                                "<green>Green:</green> <white>" + freeCount + " Free</white> <dark_gray>•</dark_gray> <red>Red:</red> <white>" + soldCount + " Sold</white>",
                                "<gray>Protected Areas:</gray> <white>" + Math.max(0, areaCount) + "</white>"
                        ),
                        "<aqua>▸ Click any tile to inspect</aqua>"
                ),
                "none",
                null
        ));

        if (safePlots.isEmpty()) {
            List<String> emptyLore = new ArrayList<>();
            emptyLore.addAll(FormatUtil.wrapLore("<gray>", "No city plots have been mapped yet.", LORE_WRAP_WIDTH));
            emptyLore.addAll(FormatUtil.wrapLore("<aqua>", "Use /clcity mapitem for the 128x128 spawn map.", LORE_WRAP_WIDTH));
            slots.put(22, new MenuItemSpec(22, Material.MAP, "<aqua><bold>● City Map Empty</bold></aqua>", emptyLore, "none", null));
        } else {
            int start = safePage * GRID_PAGE_SIZE;
            for (int i = 0; i < CONTENT_SLOTS.length && start + i < safePlots.size(); i++) {
                Plot p = safePlots.get(start + i);
                boolean sold = p.isOwned();
                int slot = CONTENT_SLOTS[i];
                String priceStr = FormatUtil.truncate(fmt.apply(p.price()), 22);
                List<String> meta = new ArrayList<>();
                meta.add("<gray>Coords:</gray> <white>" + p.minX() + "," + p.minZ() + "</white>");
                meta.add("<gray>Price:</gray> <yellow>" + FormatUtil.escape(priceStr) + "</yellow>");
                meta.add(sold
                        ? "<gray>Owner:</gray> <red>" + FormatUtil.escape(FormatUtil.truncate(safeOwner(p.ownerName()), 24)) + "</red>"
                        : "<gray>Status:</gray> <green>Available</green>");
                slots.put(slot, new MenuItemSpec(
                        slot,
                        sold ? Material.RED_STAINED_GLASS_PANE : Material.LIME_STAINED_GLASS_PANE,
                        (sold ? "<red>● " : "<green>● ") + FormatUtil.escape(p.id()) + (sold ? "</red>" : "</green>"),
                        loreCard(meta, "<aqua>▸ Click to inspect plot</aqua>"),
                        "plot_info",
                        p.id()
                ));
            }
        }

        populateGridFooter(
                slots,
                safePage,
                maxPage,
                "prev_map",
                "next_map",
                new MenuItemSpec(
                        49,
                        Material.LIME_CONCRETE,
                        "<green><bold>● Plot Marketplace</bold></green>",
                        List.of("<gray>Switch to Marketplace view</gray>", "", "<green>▸ Click to switch view</green>"),
                        "plots",
                        null
                )
        );

        String title = clampHeaderWithPage("<gold><bold>ClasherCity</bold></gold> <dark_gray>|</dark_gray> <aqua>", (safePage + 1) + "/" + (maxPage + 1), "</aqua>");
        return new MenuSpec(CityMenuHolder.MenuType.MAP, 54, safePage, title, List.copyOf(slots.values()));
    }

    public static MenuSpec buildVoteMenuSpec(
            List<Plot> eligiblePlots,
            int page,
            String tournamentName,
            String votedPlotId
    ) {
        List<Plot> safeEligible = eligiblePlots == null ? List.of() : eligiblePlots;
        String safeTourney = (tournamentName == null || tournamentName.isBlank()) ? "ClasherCity Championship" : tournamentName;
        boolean hasVoted = votedPlotId != null && !votedPlotId.isBlank();

        int maxPage = Math.max(0, (safeEligible.size() - 1) / GRID_PAGE_SIZE);
        int safePage = Math.max(0, Math.min(page, maxPage));

        Map<Integer, MenuItemSpec> slots = initFramedSlots(54);

        List<String> statusLore = new ArrayList<>();
        statusLore.add("<gray>Tournament:</gray>");
        statusLore.addAll(FormatUtil.wrapLore("<white>", safeTourney, LORE_WRAP_WIDTH));
        if (hasVoted) {
            statusLore.add("<green>Vote Cast:</green> <white>" + FormatUtil.escape(FormatUtil.truncate(votedPlotId, 24)) + "</white>");
        } else {
            statusLore.add("<gold>Vote Cast:</gold> <white>Not yet voted</white>");
        }
        statusLore.add("<gray>Eligible Entries:</gray> <white>" + safeEligible.size() + "</white>");
        statusLore.add("");
        statusLore.add(hasVoted ? "<green>★ Your vote is locked in</green>" : "<light_purple>▸ Pick your favorite build</light_purple>");
        slots.put(4, new MenuItemSpec(4, Material.NETHER_STAR, "<light_purple><bold>★ Voting Status</bold></light_purple>", statusLore, "none", null));

        if (safeEligible.isEmpty()) {
            List<String> emptyLore = new ArrayList<>();
            emptyLore.addAll(FormatUtil.wrapLore("<gray>", "Other players must enter plots before voting begins.", LORE_WRAP_WIDTH));
            slots.put(22, new MenuItemSpec(22, Material.BARRIER, "<red><bold>● No Eligible Entries</bold></red>", emptyLore, "none", null));
        } else {
            int start = safePage * GRID_PAGE_SIZE;
            for (int i = 0; i < CONTENT_SLOTS.length && start + i < safeEligible.size(); i++) {
                Plot p = safeEligible.get(start + i);
                int slot = CONTENT_SLOTS[i];
                boolean isVotedPlot = hasVoted && p.id().equalsIgnoreCase(votedPlotId);
                String owner = FormatUtil.truncate(safeOwner(p.ownerName()), 24);
                List<String> lore = new ArrayList<>();
                lore.add("<gray>Plot:</gray> <white>" + FormatUtil.escape(FormatUtil.truncate(p.id(), 26)) + "</white>");
                lore.add("<gray>Builder:</gray> <white>" + FormatUtil.escape(owner) + "</white>");
                if (isVotedPlot) {
                    lore.add("<green>Status:</green> <green>Your Voted Plot</green>");
                    lore.add("");
                    lore.add("<aqua>▸ Right-Click: Inspect plot</aqua>");
                } else if (hasVoted) {
                    lore.add("<gray>Status:</gray> <gray>Already voted</gray>");
                    lore.add("");
                    lore.add("<aqua>▸ Right-Click: Inspect plot</aqua>");
                } else {
                    lore.add("<gray>Status:</gray> <gold>Ready for vote</gold>");
                    lore.add("");
                    lore.add("<green>▸ Left-Click: Cast vote</green>");
                    lore.add("<aqua>▸ Right-Click: Inspect plot</aqua>");
                }
                slots.put(slot, new MenuItemSpec(
                        slot,
                        isVotedPlot ? Material.ENCHANTED_BOOK : Material.PAPER,
                        isVotedPlot
                                ? "<green><bold>★ " + FormatUtil.escape(p.id()) + " (Voted)</bold></green>"
                                : "<light_purple>● " + FormatUtil.escape(p.id()) + "</light_purple>",
                        lore,
                        "vote_entry",
                        p.id()
                ));
            }
        }

        populateGridFooter(
                slots,
                safePage,
                maxPage,
                "prev_vote",
                "next_vote",
                new MenuItemSpec(
                        49,
                        Material.GOLD_INGOT,
                        "<gold><bold>● Leaderboard</bold></gold>",
                        List.of("<gray>View tournament standings</gray>", "", "<gold>▸ Click to view standings</gold>"),
                        "top",
                        null
                )
        );

        String title = clampHeaderWithPage("<gold><bold>ClasherCity</bold></gold> <dark_gray>|</dark_gray> <light_purple>", (safePage + 1) + "/" + (maxPage + 1), "</light_purple>");
        return new MenuSpec(CityMenuHolder.MenuType.VOTE, 54, safePage, title, List.copyOf(slots.values()));
    }

    public static MenuSpec buildPlotInfoSpec(
            Plot plot,
            Phase phase,
            UUID viewerUuid,
            boolean enteredInTournament,
            DoubleFunction<String> priceFormatter
    ) {
        Phase safePhase = phase == null ? Phase.SETUP : phase;
        DoubleFunction<String> fmt = safeFormatter(priceFormatter);
        boolean sold = plot.isOwned();
        boolean isOwner = sold && viewerUuid != null && viewerUuid.toString().equals(plot.ownerUuid());
        String priceStr = FormatUtil.truncate(fmt.apply(plot.price()), 24);
        String ownerName = FormatUtil.truncate(safeOwner(plot.ownerName()), 24);

        Map<Integer, MenuItemSpec> slots = initFramedSlots(27);

        // Slot 11: Primary Context Action
        if (!sold && safePhase == Phase.REGISTRATION) {
            slots.put(11, new MenuItemSpec(
                    11,
                    Material.EMERALD,
                    "<green><bold>● Purchase Plot</bold></green>",
                    loreCard(
                            List.of(
                                    "<gray>Price:</gray> <yellow>" + FormatUtil.escape(priceStr) + "</yellow>",
                                    "<gray>Phase:</gray> <green>REGISTRATION</green>"
                            ),
                            "<green>▸ Click to review purchase</green>"
                    ),
                    "confirm",
                    plot.id()
            ));
        } else if (!sold) {
            List<String> closedLore = new ArrayList<>();
            closedLore.add("<gray>Phase:</gray> " + phaseBadge(safePhase));
            closedLore.addAll(FormatUtil.wrapLore("<gray>", "Plot purchases open only during REGISTRATION.", LORE_WRAP_WIDTH));
            closedLore.add("");
            closedLore.add("<gold>▸ Purchases currently closed</gold>");
            slots.put(11, new MenuItemSpec(
                    11,
                    Material.ORANGE_STAINED_GLASS_PANE,
                    "<gold><bold>● Purchases Closed</bold></gold>",
                    closedLore,
                    "none",
                    plot.id()
            ));
        } else if (isOwner && safePhase == Phase.REGISTRATION) {
            if (enteredInTournament) {
                List<String> lore = new ArrayList<>();
                lore.add("<gray>Tournament:</gray> <green>Entered</green>");
                lore.addAll(FormatUtil.wrapLore("<gray>", "Your plot is registered for this event.", LORE_WRAP_WIDTH));
                lore.add("");
                lore.add("<green>★ Ready for building phase</green>");
                slots.put(11, new MenuItemSpec(11, Material.LIME_DYE, "<green><bold>★ Already Entered</bold></green>", lore, "none", plot.id()));
            } else {
                List<String> lore = new ArrayList<>();
                lore.add("<gray>Owner:</gray> <aqua>You</aqua>");
                lore.addAll(FormatUtil.wrapLore("<gray>", "Register this owned plot for the active tournament.", LORE_WRAP_WIDTH));
                lore.add("");
                lore.add("<gold>▸ Click to enter tournament</gold>");
                slots.put(11, new MenuItemSpec(11, Material.WRITABLE_BOOK, "<gold><bold>● Enter Tournament</bold></gold>", lore, "enter", plot.id()));
            }
        } else {
            List<String> statusLore = new ArrayList<>();
            statusLore.add("<gray>Owner:</gray> " + (isOwner ? "<aqua>You</aqua>" : "<red>" + FormatUtil.escape(ownerName) + "</red>"));
            statusLore.add("<gray>Phase:</gray> " + phaseBadge(safePhase));
            if (enteredInTournament) {
                statusLore.add("<gray>Tournament:</gray> <green>Entered</green>");
            }
            statusLore.add("");
            statusLore.add(isOwner ? "<aqua>★ You own this plot</aqua>" : "<red>● Owned by another builder</red>");
            slots.put(11, new MenuItemSpec(
                    11,
                    Material.NAME_TAG,
                    isOwner ? "<aqua><bold>★ Your Plot</bold></aqua>" : "<red><bold>● Plot Owned</bold></red>",
                    statusLore,
                    "none",
                    plot.id()
            ));
        }

        // Slot 13: Central Plot Summary Card
        List<String> summaryLore = new ArrayList<>();
        summaryLore.add("<gray>Plot ID:</gray> <white>" + FormatUtil.escape(FormatUtil.truncate(plot.id(), 26)) + "</white>");
        summaryLore.add("<gray>Dimensions:</gray> <white>" + plot.width() + " × " + plot.depth() + "</white>");
        summaryLore.add("<gray>Price:</gray> <yellow>" + FormatUtil.escape(priceStr) + "</yellow>");
        summaryLore.add("<gray>Status:</gray> " + (sold ? "<red>Sold (" + FormatUtil.escape(ownerName) + ")</red>" : "<green>Available</green>"));
        summaryLore.add("<gray>Tournament:</gray> " + (enteredInTournament ? "<green>Entered</green>" : "<gray>Not entered</gray>"));
        slots.put(13, new MenuItemSpec(
                13,
                sold ? Material.RED_CONCRETE : Material.LIME_CONCRETE,
                (sold ? "<red><bold>● " : "<green><bold>● ") + FormatUtil.escape(plot.id()) + (sold ? "</bold></red>" : "</bold></green>"),
                summaryLore,
                "none",
                plot.id()
        ));

        // Slot 15: Teleport to Plot
        slots.put(15, new MenuItemSpec(
                15,
                Material.ENDER_PEARL,
                "<aqua><bold>● Teleport to Plot</bold></aqua>",
                loreCard(List.of("<gray>Warp to the center of</gray>", "<gray>this city building plot.</gray>"), "<aqua>▸ Click to teleport</aqua>"),
                "visit_plot",
                plot.id()
        ));

        // Slot 22: Back to Plots
        slots.put(22, new MenuItemSpec(
                22,
                Material.ARROW,
                "<gold>◂ Back to Plots</gold>",
                List.of("<gray>Return to Plot Marketplace</gray>"),
                "plots",
                null
        ));

        String title = "<gold>Plot</gold> <dark_gray>|</dark_gray> <white>" + FormatUtil.escape(FormatUtil.truncate(plot.id(), 25)) + "</white>";
        return new MenuSpec(CityMenuHolder.MenuType.PLOT_INFO, 27, 0, title, List.copyOf(slots.values()));
    }

    public static MenuSpec buildPurchaseConfirmSpec(
            Plot plot,
            double balance,
            int ownedPlots,
            int maxPlots,
            DoubleFunction<String> priceFormatter
    ) {
        DoubleFunction<String> fmt = safeFormatter(priceFormatter);
        int safeMax = Math.max(1, maxPlots);
        int safeOwned = Math.max(0, ownedPlots);
        double after = balance - plot.price();
        boolean atPlotLimit = safeOwned >= safeMax;
        boolean unaffordable = plot.price() > 0.0 && balance < plot.price();

        String priceStr = FormatUtil.truncate(fmt.apply(plot.price()), 24);
        String balStr = FormatUtil.truncate(fmt.apply(balance), 24);

        Map<Integer, MenuItemSpec> slots = initFramedSlots(27);

        if (!atPlotLimit && !unaffordable) {
            String afterStr = FormatUtil.truncate(fmt.apply(after), 22);
            List<String> lore = new ArrayList<>();
            lore.add("<gray>Plot:</gray> <white>" + FormatUtil.escape(FormatUtil.truncate(plot.id(), 26)) + "</white>");
            lore.add("<gray>Price:</gray> <yellow>" + FormatUtil.escape(priceStr) + "</yellow>");
            lore.add("<gray>Balance:</gray> <white>" + FormatUtil.escape(balStr) + "</white>");
            lore.add("<gray>After Purchase:</gray> <aqua>" + FormatUtil.escape(afterStr) + "</aqua>");
            lore.add("");
            lore.add("<green>▸ Click to confirm purchase</green>");
            slots.put(11, new MenuItemSpec(
                    11,
                    Material.LIME_CONCRETE,
                    "<green><bold>● Confirm Purchase</bold></green>",
                    lore,
                    "buy",
                    plot.id()
            ));
        } else {
            List<String> lore = new ArrayList<>();
            lore.add("<gray>Plot:</gray> <white>" + FormatUtil.escape(FormatUtil.truncate(plot.id(), 26)) + "</white>");
            lore.add("<gray>Price:</gray> <yellow>" + FormatUtil.escape(priceStr) + "</yellow>");
            lore.add("<gray>Balance:</gray> <white>" + FormatUtil.escape(balStr) + "</white>");
            if (atPlotLimit) {
                lore.add("<red>Plot Limit:</red> <white>" + safeOwned + "/" + safeMax + "</white>");
            }
            if (unaffordable) {
                double shortfall = plot.price() - balance;
                String shortfallStr = FormatUtil.truncate(fmt.apply(shortfall), 24);
                lore.add("<red>Shortfall:</red> <yellow>" + FormatUtil.escape(shortfallStr) + "</yellow>");
            }
            lore.add("");
            if (atPlotLimit) {
                lore.addAll(FormatUtil.wrapLore("<red>", "Plot limit reached (" + safeOwned + "/" + safeMax + ").", LORE_WRAP_WIDTH));
            } else {
                lore.addAll(FormatUtil.wrapLore("<red>", "Insufficient funds to buy this plot.", LORE_WRAP_WIDTH));
            }
            slots.put(11, new MenuItemSpec(
                    11,
                    atPlotLimit ? Material.BARRIER : Material.ORANGE_CONCRETE,
                    "<red><bold>● Cannot Purchase</bold></red>",
                    lore,
                    "none",
                    plot.id()
            ));
        }

        slots.put(13, new MenuItemSpec(
                13,
                Material.MAP,
                "<gold><bold>★ Plot Preview</bold></gold>",
                List.of(
                        "<gray>Plot:</gray> <white>" + FormatUtil.escape(FormatUtil.truncate(plot.id(), 26)) + "</white>",
                        "<gray>Size:</gray> <white>" + plot.width() + " × " + plot.depth() + "</white>",
                        "<gray>Price:</gray> <yellow>" + FormatUtil.escape(priceStr) + "</yellow>"
                ),
                "none",
                plot.id()
        ));

        slots.put(15, new MenuItemSpec(
                15,
                Material.RED_CONCRETE,
                "<red><bold>✕ Cancel</bold></red>",
                loreCard(List.of("<gray>Return to plot details</gray>", "<gray>without purchasing.</gray>"), "<red>▸ Click to go back</red>"),
                "plot_info",
                plot.id()
        ));

        String title = "<gold>Confirm Purchase</gold> <dark_gray>|</dark_gray> <white>" + FormatUtil.escape(FormatUtil.truncate(plot.id(), 13)) + "</white>";
        return new MenuSpec(CityMenuHolder.MenuType.CONFIRM, 27, 0, title, List.copyOf(slots.values()));
    }

    // -------------------------------------------------------------------------
    // Bukkit Inventory Rendering & Event Handlers
    // -------------------------------------------------------------------------

    public Inventory renderInventory(MenuSpec spec) {
        CityMenuHolder holder = new CityMenuHolder(spec.type(), spec.page());
        Inventory inv = Bukkit.createInventory(holder, spec.size(), FormatUtil.parseFlexible(spec.titleRaw()));
        holder.setInventory(inv);
        for (MenuItemSpec itemSpec : spec.items()) {
            if (isBorderPane(itemSpec)) {
                inv.setItem(itemSpec.slot(), pane(itemSpec.material()));
            } else {
                inv.setItem(itemSpec.slot(), item(
                        itemSpec.material(),
                        itemSpec.nameMini(),
                        itemSpec.loreMini(),
                        itemSpec.action(),
                        itemSpec.plotId()
                ));
            }
        }
        return inv;
    }

    private void openSpec(Player player, MenuSpec spec) {
        player.openInventory(renderInventory(spec));
    }

    public void handleQuit(UUID playerId) {
        if (playerId != null) {
            lastGuiAction.remove(playerId);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        handleQuit(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof CityMenuHolder holder)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;

        long now = System.currentTimeMillis();
        long prev = lastGuiAction.getOrDefault(player.getUniqueId(), 0L);
        if (now - prev < 150L) return;
        lastGuiAction.put(player.getUniqueId(), now);

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        ItemMeta meta = clicked.getItemMeta();
        if (meta == null) return;
        String action = meta.getPersistentDataContainer().get(keyAction, PersistentDataType.STRING);
        String plotId = meta.getPersistentDataContainer().get(keyPlot, PersistentDataType.STRING);
        if (action == null || action.equals("none")) return;

        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
        switch (action) {
            case "main" -> openMainMenu(player);
            case "admin" -> {
                if (player.hasPermission("clashercity.admin")) openAdminMenu(player);
                else player.sendMessage(plugin.msg("<red>You do not have permission.</red>"));
            }
            case "plots" -> openPlotMenu(player, 0);
            case "map" -> openMapMenu(player, 0);
            case "home" -> { player.closeInventory(); plugin.teleportHome(player, null); }
            case "visit" -> { player.closeInventory(); plugin.teleportCitySpawn(player); }
            case "visit_plot" -> {
                player.closeInventory();
                plugin.teleportToPlotById(player, plotId);
            }
            case "guide" -> {
                player.closeInventory();
                sendCityGuide(player);
            }
            case "vote" -> openVoteMenu(player, 0);
            case "vote_entry" -> {
                if (event.getClick() == ClickType.RIGHT || event.getClick() == ClickType.SHIFT_RIGHT) {
                    player.closeInventory();
                    plugin.teleportToPlotById(player, plotId);
                } else {
                    plugin.castVote(player, plotId);
                }
            }
            case "top" -> { player.closeInventory(); plugin.showResults(player); }
            case "prev_plots" -> openPlotMenu(player, holder.page() - 1);
            case "next_plots" -> openPlotMenu(player, holder.page() + 1);
            case "prev_map" -> openMapMenu(player, holder.page() - 1);
            case "next_map" -> openMapMenu(player, holder.page() + 1);
            case "prev_vote" -> openVoteMenu(player, holder.page() - 1);
            case "next_vote" -> openVoteMenu(player, holder.page() + 1);
            case "plot_info" -> openPlotInfoMenu(player, plotId);
            case "confirm" -> openPurchaseConfirm(player, plotId);
            case "enter" -> { player.closeInventory(); plugin.enterPlot(player, plotId); }
            case "buy" -> { player.closeInventory(); plugin.purchasePlot(player, plotId); }
            case "admin_create" -> { player.closeInventory(); plugin.commands().runAdmin(player, new String[]{"create"}); }
            case "admin_wand" -> { player.closeInventory(); plugin.commands().runAdmin(player, new String[]{"wand"}); }
            case "admin_map" -> { player.closeInventory(); plugin.commands().runAdmin(player, new String[]{"mapitem"}); }
            case "admin_start" -> { player.closeInventory(); plugin.commands().runAdmin(player, new String[]{"start"}); }
            case "admin_building" -> { player.closeInventory(); plugin.commands().runAdmin(player, new String[]{"phase", "building"}); }
            case "admin_voting" -> { player.closeInventory(); plugin.commands().runAdmin(player, new String[]{"voting"}); }
            case "admin_closevote" -> { player.closeInventory(); plugin.commands().runAdmin(player, new String[]{"closevote"}); }
            case "admin_results" -> { player.closeInventory(); plugin.commands().runAdmin(player, new String[]{"results"}); }
            case "admin_reload" -> { player.closeInventory(); plugin.commands().runAdmin(player, new String[]{"reload"}); }
            default -> {
                // Ignore unknown actions.
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof CityMenuHolder) {
            event.setCancelled(true);
        }
    }

    public static List<String> guideLinesMini() {
        return List.of(
                "<gold><bold>━━ ClasherCity Guide ━━</bold></gold>",
                "<yellow>1.</yellow> <white>Browse & buy plots:</white> <aqua>/plots</aqua>",
                "<yellow>2.</yellow> <white>Visit your plot:</white> <aqua>/plot home</aqua>",
                "<yellow>3.</yellow> <white>Enter tournament:</white> <aqua>/plot enter \\<id></aqua>",
                "<yellow>4.</yellow> <white>Vote in VOTING:</white> <aqua>/buildvote</aqua>",
                "<yellow>5.</yellow> <white>View standings:</white> <aqua>/buildtop</aqua>"
        );
    }

    private void sendCityGuide(Player player) {
        for (String line : guideLinesMini()) {
            player.sendMessage(FormatUtil.mm(line));
        }
    }

    // -------------------------------------------------------------------------
    // Internal Helpers
    // -------------------------------------------------------------------------

    private String formatMoney(double amount) {
        return economy != null ? economy.format(amount) : String.format(Locale.US, "$%.2f", amount);
    }

    private static DoubleFunction<String> safeFormatter(DoubleFunction<String> priceFormatter) {
        return priceFormatter != null ? priceFormatter : amount -> String.format(Locale.US, "$%.2f", amount);
    }

    private static String safeOwner(String ownerName) {
        return (ownerName == null || ownerName.isBlank()) ? "Unknown" : ownerName;
    }

    private static Map<Integer, MenuItemSpec> initFramedSlots(int size) {
        Map<Integer, MenuItemSpec> slots = new LinkedHashMap<>();
        int rows = size / 9;
        for (int slot = 0; slot < size; slot++) {
            int r = slot / 9;
            int c = slot % 9;
            if (r == 0 || r == rows - 1) {
                slots.put(slot, borderPane(slot, Material.BLACK_STAINED_GLASS_PANE));
            } else if (c == 0 || c == 8) {
                slots.put(slot, borderPane(slot, Material.GRAY_STAINED_GLASS_PANE));
            }
        }
        return slots;
    }

    private static void populateGridFooter(
            Map<Integer, MenuItemSpec> slots,
            int safePage,
            int maxPage,
            String prevAction,
            String nextAction,
            MenuItemSpec centerSwitch
    ) {
        // Keep corners 45 and 53 strictly as BLACK_STAINED_GLASS_PANE (and 48, 50 as spacers).
        slots.put(46, new MenuItemSpec(
                46,
                Material.DARK_OAK_DOOR,
                "<gold>◂ Back to Main Menu</gold>",
                List.of("<gray>Return to ClasherCity hub</gray>"),
                "main",
                null
        ));
        if (safePage > 0) {
            slots.put(47, new MenuItemSpec(
                    47,
                    Material.ARROW,
                    "<gold>◂ Previous Page</gold>",
                    List.of("<gray>Go to page " + safePage + "</gray>"),
                    prevAction,
                    null
            ));
        }
        if (centerSwitch != null) {
            slots.put(49, centerSwitch);
        }
        if (safePage < maxPage) {
            slots.put(51, new MenuItemSpec(
                    51,
                    Material.ARROW,
                    "<gold>Next Page ▸</gold>",
                    List.of("<gray>Go to page " + (safePage + 2) + "</gray>"),
                    nextAction,
                    null
            ));
        }
        slots.put(52, new MenuItemSpec(
                52,
                Material.PAPER,
                "<gold>Page " + (safePage + 1) + " / " + (maxPage + 1) + "</gold>",
                List.of("<gray>Viewing page " + (safePage + 1) + " of " + (maxPage + 1) + "</gray>"),
                "none",
                null
        ));
    }

    private static MenuItemSpec borderPane(int slot, Material material) {
        return new MenuItemSpec(slot, material, "", List.of(), null, null);
    }

    private static boolean isBorderPane(MenuItemSpec spec) {
        return spec.action() == null
                && spec.nameMini().isEmpty()
                && spec.loreMini().isEmpty()
                && (spec.material() == Material.BLACK_STAINED_GLASS_PANE || spec.material() == Material.GRAY_STAINED_GLASS_PANE);
    }

    private static List<String> loreCard(List<String> metadata, String callout) {
        List<String> lore = new ArrayList<>(metadata.size() + 2);
        lore.addAll(metadata);
        if (callout != null && !callout.isEmpty()) {
            lore.add("");
            lore.add(callout);
        }
        return lore;
    }

    private static String phaseBadge(Phase phase) {
        return switch (phase) {
            case SETUP -> "<gray>SETUP</gray>";
            case REGISTRATION -> "<green>REGISTRATION</green>";
            case BUILDING -> "<gold>BUILDING</gold>";
            case VOTING -> "<light_purple>VOTING</light_purple>";
            case RESULTS -> "<aqua>RESULTS</aqua>";
        };
    }

    private static String buildPlotsTitle(String guiTitleConfig, int page, int maxPage) {
        String rawBase = (guiTitleConfig == null || guiTitleConfig.isBlank()) ? "&8ClasherCity | Plots" : guiTitleConfig;
        String pageSuffix = (page + 1) + "/" + (maxPage + 1);
        String suffixWithSpace = " " + pageSuffix;

        Component baseComp = FormatUtil.parseFlexible(rawBase);
        String basePlain = PLAIN.serialize(baseComp);
        int maxBase = Math.max(0, MAX_TITLE_VISIBLE_LEN - suffixWithSpace.length());

        if (basePlain.length() <= maxBase) {
            String baseMini = MM.serialize(baseComp);
            String candidate = baseMini + " <gold>" + pageSuffix + "</gold>";
            if (FormatUtil.visibleLength(candidate) <= MAX_TITLE_VISIBLE_LEN) {
                return candidate;
            }
        }
        String truncated = FormatUtil.truncate(basePlain, maxBase);
        if (truncated.isEmpty()) {
            return "<gold>" + FormatUtil.truncate(pageSuffix, MAX_TITLE_VISIBLE_LEN) + "</gold>";
        }
        return "<dark_gray>" + FormatUtil.escape(truncated) + "</dark_gray> <gold>" + pageSuffix + "</gold>";
    }

    private static String clampHeaderWithPage(String prefixMini, String pageSuffix, String suffixCloseTag) {
        String openTag = prefixMini.substring(prefixMini.lastIndexOf('<'));
        String candidate = prefixMini + pageSuffix + suffixCloseTag;
        if (FormatUtil.visibleLength(candidate) <= MAX_TITLE_VISIBLE_LEN) {
            return candidate;
        }
        int allowed = Math.max(0, MAX_TITLE_VISIBLE_LEN - pageSuffix.length() - 1);
        String prefixPlain = PLAIN.serialize(FormatUtil.parseFlexible(prefixMini + suffixCloseTag));
        String truncated = FormatUtil.truncate(prefixPlain, allowed);
        return "<gold>" + FormatUtil.escape(truncated) + "</gold> " + openTag + pageSuffix + suffixCloseTag;
    }

    private ItemStack pane(Material mat) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            meta.setHideTooltip(true);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack item(Material mat, String nameMini, List<String> loreMini, String action, String plotId) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(FormatUtil.noItalic(FormatUtil.mm(nameMini)));
            if (loreMini != null && !loreMini.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreMini.size());
                for (String line : loreMini) {
                    lore.add(line.isEmpty() ? Component.empty() : FormatUtil.noItalic(FormatUtil.mm(line)));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (action != null) meta.getPersistentDataContainer().set(keyAction, PersistentDataType.STRING, action);
            if (plotId != null) meta.getPersistentDataContainer().set(keyPlot, PersistentDataType.STRING, plotId);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
