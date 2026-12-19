package network.clasher.clashercity.command;

import network.clasher.clashercity.ClasherCityPlugin;
import network.clasher.clashercity.gui.CityGui;
import network.clasher.clashercity.model.Phase;
import network.clasher.clashercity.model.Plot;
import network.clasher.clashercity.storage.CityDatabase;
import network.clasher.clashercity.util.FormatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Command executor and tab-completer for /clcity, /city, /citymap, /plots, /plot, /buildvote, and /buildtop.
 */
public final class CityCommands implements CommandExecutor, TabCompleter {
    private static final List<String> ADMIN_SUBS = List.of(
            "help", "admin", "create", "tp", "visit", "wand",
            "createplot", "createroad", "createpublic", "setprice", "deleteplot",
            "setspawn", "mapitem", "start", "phase", "voting", "closevote", "end",
            "judge", "score", "winner", "results", "reward", "reload", "info"
    );
    private static final List<String> PLOT_SUBS = List.of("claim", "enter", "home", "info", "abandon");

    private final ClasherCityPlugin plugin;
    private final CityDatabase db;
    private final CityGui gui;

    public CityCommands(ClasherCityPlugin plugin, CityDatabase db, CityGui gui) {
        this.plugin = plugin;
        this.db = db;
        this.gui = gui;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        switch (name) {
            case "clcity" -> runAdmin(sender, args);
            case "city" -> {
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                if (args.length > 0 && args[0].equalsIgnoreCase("visit")) plugin.teleportCitySpawn(player);
                else gui.openMainMenu(player);
            }
            case "citymap" -> {
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                gui.openMapMenu(player, 0);
            }
            case "plots" -> {
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                gui.openPlotMenu(player, 0);
            }
            case "buildvote" -> {
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                gui.openVoteMenu(player, 0);
            }
            case "buildtop" -> {
                int page = 1;
                if (args.length > 0) {
                    try {
                        page = Integer.parseInt(args[0]);
                    } catch (NumberFormatException ex) {
                        sender.sendMessage(plugin.msg("<red>Invalid page number: '" + FormatUtil.escape(args[0]) + "'.</red>"));
                        return true;
                    }
                }
                plugin.showResults(sender, page);
            }
            case "plot" -> {
                if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
                runPlayerPlot(player, args);
            }
            default -> { return false; }
        }
        return true;
    }

    private void runPlayerPlot(Player player, String[] args) {
        if (args.length == 0) {
            player.sendMessage(plugin.msg("<yellow>Usage: /plot \\<claim|enter|home|info|abandon> [plot-id]</yellow>"));
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "claim" -> {
                if (args.length < 2) player.sendMessage(plugin.msg("<yellow>Usage: /plot claim \\<plot-id></yellow>"));
                else gui.openPurchaseConfirm(player, args[1]);
            }
            case "enter" -> {
                if (args.length < 2) player.sendMessage(plugin.msg("<yellow>Usage: /plot enter \\<plot-id></yellow>"));
                else plugin.enterPlot(player, args[1]);
            }
            case "home" -> plugin.teleportHome(player, args.length >= 2 ? args[1] : null);
            case "info" -> {
                if (args.length < 2) player.sendMessage(plugin.msg("<yellow>Usage: /plot info \\<plot-id></yellow>"));
                else plugin.showPlotInfo(player, args[1]);
            }
            case "abandon" -> {
                if (args.length < 2) player.sendMessage(plugin.msg("<yellow>Usage: /plot abandon \\<plot-id></yellow>"));
                else plugin.abandonPlot(player, args[1]);
            }
            default -> player.sendMessage(plugin.msg("<yellow>Usage: /plot \\<claim|enter|home|info|abandon> [plot-id]</yellow>"));
        }
    }

    public void runAdmin(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendAdminHelp(sender);
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);

        // Allow registered judges (or clashercity.judge) to submit scores and view results without full admin!
        if (sub.equals("score") || sub.equals("results")) {
            try {
                boolean allowed = sender.hasPermission("clashercity.admin")
                        || sender.hasPermission("clashercity.judge")
                        || (sender instanceof Player p && db.isJudge(p.getUniqueId()));
                if (!allowed) {
                    sender.sendMessage(plugin.msg("<red>You do not have permission.</red>"));
                    return;
                }
                if (sub.equals("score")) {
                    plugin.scoreCommand(sender, args);
                } else {
                    int page = 1;
                    if (args.length >= 2) {
                        try {
                            page = Integer.parseInt(args[1]);
                        } catch (NumberFormatException ex) {
                            sender.sendMessage(plugin.msg("<red>Invalid page number: '" + FormatUtil.escape(args[1]) + "'.</red>"));
                            return;
                        }
                    }
                    plugin.showResults(sender, page);
                }
            } catch (Exception ex) {
                sender.sendMessage(plugin.msg("<red>Operation failed: " + FormatUtil.escape(ex.getMessage()) + "</red>"));
            }
            return;
        }

        if (!sender.hasPermission("clashercity.admin")) {
            sender.sendMessage(plugin.msg("<red>You do not have permission.</red>"));
            return;
        }

        try {
            switch (sub) {
                case "admin" -> {
                    if (sender instanceof Player p) gui.openAdminMenu(p);
                    else sendAdminHelp(sender);
                }
                case "create" -> plugin.ensureCityWorldReady(sender);
                case "tp", "visit" -> {
                    if (sender instanceof Player p) plugin.teleportCitySpawn(p);
                    else sender.sendMessage("Players only.");
                }
                case "wand" -> {
                    if (sender instanceof Player p) plugin.giveSelectionWand(p);
                    else sender.sendMessage("Players only.");
                }
                case "createplot" -> {
                    if (!(sender instanceof Player p) || args.length < 3) {
                        sender.sendMessage(plugin.msg("<yellow>Usage: /clcity createplot \\<id> \\<price></yellow>"));
                        return;
                    }
                    double price;
                    try {
                        price = Double.parseDouble(args[2]);
                    } catch (NumberFormatException ex) {
                        sender.sendMessage(plugin.msg("<red>Invalid price: '" + FormatUtil.escape(args[2]) + "'.</red>"));
                        return;
                    }
                    plugin.createPlotFromSelection(p, args[1], price);
                }
                case "createroad" -> {
                    if (!(sender instanceof Player p) || args.length < 2) {
                        sender.sendMessage(plugin.msg("<yellow>Usage: /clcity createroad \\<id></yellow>"));
                        return;
                    }
                    plugin.createAreaFromSelection(p, args[1], "ROAD");
                }
                case "createpublic" -> {
                    if (!(sender instanceof Player p) || args.length < 2) {
                        sender.sendMessage(plugin.msg("<yellow>Usage: /clcity createpublic \\<id></yellow>"));
                        return;
                    }
                    plugin.createAreaFromSelection(p, args[1], "PUBLIC");
                }
                case "setprice" -> {
                    if (args.length < 3) {
                        sender.sendMessage(plugin.msg("<yellow>Usage: /clcity setprice \\<plot-id> \\<price></yellow>"));
                        return;
                    }
                    double price;
                    try {
                        price = Double.parseDouble(args[2]);
                    } catch (NumberFormatException ex) {
                        sender.sendMessage(plugin.msg("<red>Invalid price: '" + FormatUtil.escape(args[2]) + "'.</red>"));
                        return;
                    }
                    if (price < 0 || !Double.isFinite(price)) throw new IllegalArgumentException("Price must be zero or greater.");
                    sender.sendMessage(plugin.msg(db.updatePlotPrice(args[1], price) ? "<green>Price updated.</green>" : "<red>Plot not found.</red>"));
                }
                case "deleteplot" -> {
                    if (args.length < 3 || !args[2].equalsIgnoreCase("confirm")) {
                        sender.sendMessage(plugin.msg("<yellow>Usage: /clcity deleteplot \\<id> confirm</yellow>"));
                        return;
                    }
                    plugin.deletePlot(args[1]);
                    sender.sendMessage(plugin.msg("<green>Plot deleted: <yellow>" + FormatUtil.escape(args[1]) + "</yellow>.</green>"));
                }
                case "setspawn" -> {
                    if (sender instanceof Player p) plugin.saveCitySpawn(p);
                    else sender.sendMessage("Players only.");
                }
                case "mapitem" -> {
                    if (sender instanceof Player p) plugin.givePhysicalMap(p);
                    else sender.sendMessage("Players only.");
                }
                case "start" -> plugin.startTournament(sender, args.length >= 2
                        ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                        : "ClasherCity Building Championship");
                case "phase" -> {
                    if (args.length < 2) {
                        sender.sendMessage(plugin.msg("<yellow>Usage: /clcity phase \\<setup|registration|building|voting|results></yellow>"));
                        return;
                    }
                    Phase next;
                    try {
                        next = Phase.valueOf(args[1].toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException ex) {
                        sender.sendMessage(plugin.msg("<red>Unknown phase. Use: setup, registration, building, voting, results.</red>"));
                        return;
                    }
                    db.setPhase(next);
                    plugin.broadcast("<green>Tournament phase changed to <yellow>" + next.name() + "</yellow>.</green>");
                }
                case "voting" -> {
                    db.setPhase(Phase.VOTING);
                    plugin.broadcast("<green>Voting is now open! Use <yellow>/buildvote</yellow>.</green>");
                }
                case "end", "closevote" -> plugin.closeTournament(sender);
                case "judge" -> plugin.judgeCommand(sender, args);
                case "winner" -> plugin.winnerOverrideCommand(sender, args);
                case "reward" -> plugin.rewardCommand(sender, args);
                case "reload" -> plugin.reloadPluginConfig(sender);
                case "info" -> plugin.showAdminInfo(sender);
                default -> sendAdminHelp(sender);
            }
        } catch (Exception ex) {
            sender.sendMessage(plugin.msg("<red>Operation failed: " + FormatUtil.escape(ex.getMessage()) + "</red>"));
            plugin.getLogger().warning("Admin command failed: " + ex);
        }
    }

    private void sendAdminHelp(CommandSender sender) {
        sender.sendMessage(FormatUtil.mm("<gold><bold>━━ ClasherCity Admin Help ━━</bold></gold>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity admin</yellow> <gray>- Open admin menu</gray>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity create | tp | setspawn | wand</yellow>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity mapitem | info | reload</yellow>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity createplot \\<id> \\<price></yellow>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity createroad \\<id></yellow>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity createpublic \\<id></yellow>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity setprice \\<id> \\<price></yellow>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity deleteplot \\<id> confirm</yellow>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity start [name]</yellow> <gray>- New event</gray>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity phase \\<phase></yellow> <gray>| voting | closevote</gray>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity judge \\<add|remove> \\<player></yellow>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity score \\<plot> \\<cat> \\<marks></yellow>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity winner \\<1|2|3> \\<plot|auto></yellow>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity results [page]</yellow> <gray>- Standings</gray>"));
        sender.sendMessage(FormatUtil.mm("<yellow>/clcity reward \\<distribute|retry \\<player>></yellow>"));
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        List<String> options = new ArrayList<>();
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("city")) {
            if (args.length == 1) options.add("visit");
        } else if (name.equals("plot")) {
            if (args.length == 1) {
                options.addAll(PLOT_SUBS);
            } else if (args.length == 2) {
                String action = args[0].toLowerCase(Locale.ROOT);
                switch (action) {
                    case "claim" -> options.addAll(availablePlotIds());
                    case "home", "abandon", "enter" -> {
                        if (sender instanceof Player p) options.addAll(ownedPlotIds(p));
                    }
                    case "info" -> options.addAll(allPlotIds());
                    default -> {}
                }
            }
        } else if (name.equals("clcity")) {
            boolean isAdmin = sender.hasPermission("clashercity.admin");
            boolean isJudge = isAdmin || sender.hasPermission("clashercity.judge") || isDbJudge(sender);
            if (args.length == 1) {
                if (isAdmin) options.addAll(ADMIN_SUBS);
                else if (isJudge) options.addAll(List.of("score", "results", "help"));
            } else {
                String sub = args[0].toLowerCase(Locale.ROOT);
                if (args.length == 2) {
                    switch (sub) {
                        case "phase" -> { if (isAdmin) for (Phase p : Phase.values()) options.add(p.name().toLowerCase(Locale.ROOT)); }
                        case "judge" -> { if (isAdmin) options.addAll(List.of("add", "remove")); }
                        case "reward" -> { if (isAdmin) options.addAll(List.of("distribute", "retry")); }
                        case "winner" -> { if (isAdmin) options.addAll(List.of("1", "2", "3")); }
                        case "setprice", "deleteplot" -> { if (isAdmin) options.addAll(allPlotIds()); }
                        case "score" -> { if (isJudge) options.addAll(tournamentPlotIds()); }
                        default -> {}
                    }
                } else if (args.length == 3) {
                    switch (sub) {
                        case "deleteplot" -> { if (isAdmin) options.add("confirm"); }
                        case "judge" -> {
                            if (isAdmin) {
                                if (args[1].equalsIgnoreCase("remove")) options.addAll(judgeNames());
                                else onlineNames(options);
                            }
                        }
                        case "reward" -> { if (isAdmin && args[1].equalsIgnoreCase("retry")) onlineNames(options); }
                        case "score" -> { if (isJudge) options.addAll(plugin.scoreCategories().keySet()); }
                        case "winner" -> {
                            if (isAdmin) {
                                options.add("auto");
                                options.addAll(tournamentPlotIds());
                            }
                        }
                        default -> {}
                    }
                }
            }
        }
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(v -> !v.toLowerCase(Locale.ROOT).startsWith(prefix));
        return options;
    }

    private boolean isDbJudge(CommandSender sender) {
        if (!(sender instanceof Player p)) return false;
        try {
            return db.isJudge(p.getUniqueId());
        } catch (SQLException ex) {
            return false;
        }
    }

    private List<String> allPlotIds() {
        try {
            return db.getPlots().stream().map(Plot::id).toList();
        } catch (SQLException ex) {
            return List.of();
        }
    }

    private List<String> availablePlotIds() {
        try {
            return db.getPlots().stream().filter(p -> !p.isOwned()).map(Plot::id).toList();
        } catch (SQLException ex) {
            return List.of();
        }
    }

    private List<String> ownedPlotIds(Player player) {
        String uuid = player.getUniqueId().toString();
        try {
            return db.getPlots().stream()
                    .filter(p -> p.isOwned() && uuid.equals(p.ownerUuid()))
                    .map(Plot::id)
                    .toList();
        } catch (SQLException ex) {
            return List.of();
        }
    }

    private List<String> tournamentPlotIds() {
        try {
            return db.getTournamentPlots().stream().map(Plot::id).toList();
        } catch (SQLException ex) {
            return List.of();
        }
    }

    private List<String> judgeNames() {
        try {
            return db.getJudgeNames();
        } catch (SQLException ex) {
            return List.of();
        }
    }

    private static void onlineNames(List<String> out) {
        for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
    }
}
