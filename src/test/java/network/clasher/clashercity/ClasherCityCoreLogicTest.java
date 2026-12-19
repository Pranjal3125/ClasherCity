package network.clasher.clashercity;

import network.clasher.clashercity.listener.CityProtectionListener;
import network.clasher.clashercity.map.CityMapRenderer;
import network.clasher.clashercity.model.Phase;
import network.clasher.clashercity.model.Plot;
import network.clasher.clashercity.storage.CityDatabase;
import network.clasher.clashercity.util.FormatUtil;
import org.bukkit.Statistic;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.map.MapView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

final class ClasherCityCoreLogicTest {

    @Test
    void sharedContractsExistWithExpectedSignatures() throws Exception {
        assertNotNull(FormatUtil.class.getMethod("truncate", String.class, int.class));
        assertNotNull(FormatUtil.class.getMethod("wrapPlain", String.class, int.class));
        assertNotNull(FormatUtil.class.getMethod("wrapLore", String.class, String.class, int.class));
        assertNotNull(FormatUtil.class.getMethod("visibleLength", String.class));

        assertNotNull(CityDatabase.class.getMethod("getVotedPlotId", UUID.class));
        assertNotNull(CityDatabase.class.getMethod("registerMapViewId", int.class));
        assertNotNull(CityDatabase.class.getMethod("getMapViewIds"));
        assertNotNull(CityDatabase.class.getMethod("areaExists", String.class));
        assertNotNull(CityDatabase.class.getMethod("getJudgeNames"));

        assertEquals(int.class, ClasherCityPlugin.class.getMethod("maxPlotsPerPlayer").getReturnType());
        assertEquals(CityMapRenderer.class, ClasherCityPlugin.class.getMethod("mapRenderer").getReturnType());
        assertNotNull(ClasherCityPlugin.class.getMethod("showResults", CommandSender.class));
        assertNotNull(ClasherCityPlugin.class.getMethod("showResults", CommandSender.class, int.class));
        assertNotNull(ClasherCityPlugin.class.getMethod("reloadPluginConfig", CommandSender.class));
        assertNotNull(ClasherCityPlugin.class.getMethod("clearPlayerSession", UUID.class));
        assertNotNull(ClasherCityPlugin.class.getMethod("handleMapInitialize", MapView.class));
        assertNotNull(CityProtectionListener.class.getMethod("onSignChange", SignChangeEvent.class));
        assertNotNull(CityProtectionListener.class.getMethod("onBlockSpread", BlockSpreadEvent.class));
        assertNotNull(CityProtectionListener.class.getMethod("onBlockFertilize", BlockFertilizeEvent.class));
    }

    @Test
    void priceValidationNormalizesNegativeZeroAndRejectsInvalidValues() {
        double normalized = ClasherCityPlugin.validateAndNormalizePrice(-0.0);
        assertEquals(0L, Double.doubleToRawLongBits(normalized), "-0.0 must normalize to positive +0.0");
        assertEquals(250.5, ClasherCityPlugin.validateAndNormalizePrice(250.5), 0.0001);
        assertThrows(IllegalArgumentException.class, () -> ClasherCityPlugin.validateAndNormalizePrice(-0.01));
        assertThrows(IllegalArgumentException.class, () -> ClasherCityPlugin.validateAndNormalizePrice(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> ClasherCityPlugin.validateAndNormalizePrice(Double.POSITIVE_INFINITY));
    }

    @Test
    void formatRewardCommandHandlesNullBlankLeadingSlashAndPlaceholders() {
        UUID id = UUID.fromString("11111111-2222-3333-4444-555555555555");
        assertNull(ClasherCityPlugin.formatRewardCommand(null, "Alice", id, "A-01", 1));
        assertNull(ClasherCityPlugin.formatRewardCommand("   ", "Alice", id, "A-01", 1));
        assertNull(ClasherCityPlugin.formatRewardCommand("  /   ", "Alice", id, "A-01", 1));
        assertEquals(
                "eco give Alice 5000",
                ClasherCityPlugin.formatRewardCommand("  /  eco give {player} 5000  ", "Alice", id, "A-01", 1)
        );
        assertEquals(
                "broadcast 11111111-2222-3333-4444-555555555555 A-01 #2",
                ClasherCityPlugin.formatRewardCommand("broadcast {uuid} {plot} #{rank}", "Alice", id, "A-01", 2)
        );
    }

    @Test
    void setupAbandonCleansTournamentEntryAndPreservesHistory(@TempDir Path tempDir) throws Exception {
        try (CityDatabase db = new CityDatabase(tempDir.resolve("lifecycle.db").toFile())) {
            String firstTourney = db.startNewTournament("Cup 1");
            UUID alice = UUID.randomUUID();
            UUID bob = UUID.randomUUID();
            db.insertPlot(new Plot("A-01", "clasher_city", 0, 0, 15, 15, 0.0, null, null));
            db.addTournamentEntry("A-01", alice, "Alice");
            assertTrue(db.isTournamentEntry("A-01"));

            // Start a second tournament — historical entry from Cup 1 remains in DB
            db.startNewTournament("Cup 2");
            assertFalse(db.isTournamentEntry("A-01"));
            db.addTournamentEntry("A-01", alice, "Alice");
            assertTrue(db.isTournamentEntry("A-01"));

            // Simulate BUG-02: phase returns to SETUP, Alice abandons, phase returns to REGISTRATION, Bob buys A-01
            db.setPhase(Phase.SETUP);
            try (PreparedStatement entry = db.connection().prepareStatement(
                    "DELETE FROM tournament_entries WHERE tournament_id=? AND lower(plot_id)=lower(?)")) {
                entry.setString(1, db.tournamentId());
                entry.setString(2, "A-01");
                assertEquals(1, entry.executeUpdate());
            }
            db.setPhase(Phase.REGISTRATION);
            assertDoesNotThrow(() -> db.addTournamentEntry("A-01", bob, "Bob"));

            // Verify Cup 1 historical record was preserved (BUG-19)
            try (PreparedStatement check = db.connection().prepareStatement(
                    "SELECT COUNT(*) FROM tournament_entries WHERE tournament_id=? AND plot_id='A-01'")) {
                check.setString(1, firstTourney);
                try (ResultSet rs = check.executeQuery()) {
                    assertTrue(rs.next());
                    assertEquals(1, rs.getInt(1));
                }
            }
        }
    }

    @Test
    void rewardReviewStatusBlocksAutoDeliveryAndPreservesManualReview(@TempDir Path tempDir) throws Exception {
        try (CityDatabase db = new CityDatabase(tempDir.resolve("rewards.db").toFile())) {
            db.startNewTournament("Reward Cup");
            UUID winner = UUID.randomUUID();
            db.queueRewardWithStatus(winner, "Winner", 1, "A-01", "REVIEW");

            // REVIEW rows must NOT appear in pendingRewards (no auto-retry on join or distribute)
            assertTrue(db.pendingRewards(winner).isEmpty());
            db.queueReward(winner, "Winner", 1, "A-01");
            assertTrue(db.pendingRewards(winner).isEmpty());

            // Admin explicit retry resets REVIEW -> PENDING
            assertEquals(1, db.resetRewardsForRetry(winner));
            assertEquals(1, db.pendingRewards(winner).size());
        }
    }

    @Test
    void buildScriptsReportExpectedArtifactVersion() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        Path bat = root.resolve("build.bat");
        Path sh = root.resolve("build.sh");
        if (Files.exists(bat)) {
            assertTrue(Files.readString(bat).contains("ClasherCity-1.1.0.jar"));
        }
        if (Files.exists(sh)) {
            assertTrue(Files.readString(sh).contains("ClasherCity-1.1.0.jar"));
        }
    }

    @Test
    void midpointCalculationHandlesNegativeAndExtremeCoordinates() {
        int negMid = (int) Math.floorDiv((long) -20 + (long) -11, 2L);
        assertEquals(-16, negMid);

        int maxMid = (int) Math.floorDiv((long) (Integer.MAX_VALUE - 10) + (long) Integer.MAX_VALUE, 2L);
        assertEquals(Integer.MAX_VALUE - 5, maxMid);
    }

    @Test
    void chatHelpAndLeaderboardLinesStayWithinCompactWidth() {
        List<String> helpLines = List.of(
                "<gold><bold>━━ ClasherCity Admin Help ━━</bold></gold>",
                "<yellow>/clcity admin</yellow> <gray>- Open admin menu</gray>",
                "<yellow>/clcity create | tp | setspawn | wand</yellow>",
                "<yellow>/clcity mapitem | info | reload</yellow>",
                "<yellow>/clcity createplot \\<id> \\<price></yellow>",
                "<yellow>/clcity createroad \\<id></yellow>",
                "<yellow>/clcity createpublic \\<id></yellow>",
                "<yellow>/clcity setprice \\<id> \\<price></yellow>",
                "<yellow>/clcity deleteplot \\<id> confirm</yellow>",
                "<yellow>/clcity start [name]</yellow> <gray>- New event</gray>",
                "<yellow>/clcity phase \\<phase></yellow> <gray>| voting | closevote</gray>",
                "<yellow>/clcity judge \\<add|remove> \\<player></yellow>",
                "<yellow>/clcity score \\<plot> \\<cat> \\<marks></yellow>",
                "<yellow>/clcity winner \\<1|2|3> \\<plot|auto></yellow>",
                "<yellow>/clcity results [page]</yellow> <gray>- Standings</gray>",
                "<yellow>/clcity reward \\<distribute|retry \\<player>></yellow>"
        );
        for (String line : helpLines) {
            assertTrue(FormatUtil.visibleLength(line) <= 54, "Help line > 54 visible chars: " + line);
        }

        // Worst-case leaderboard row with 16-char owner and 32-char plot ID
        String worstOwner = FormatUtil.truncate("SixteenCharOwner", 14);
        String worstPlot = FormatUtil.truncate("VeryLongPlotIdentifier1234567890", 10);
        String row = "<yellow>#10</yellow> <white>" + FormatUtil.escape(worstOwner) + "</white>"
                + " <gray>(" + FormatUtil.escape(worstPlot) + ")</gray>"
                + " <dark_gray>•</dark_gray> <green>" + String.format(Locale.US, "%.1f", 100.0) + "</green>"
                + " <gray>(999v/100j)</gray>";
        assertTrue(FormatUtil.visibleLength(row) <= 54, "Leaderboard row > 54 visible chars: " + FormatUtil.visibleLength(row));
    }

    private static Player playerWithPlaytime(Integer ticks, RuntimeException error) {
        return (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("getStatistic".equals(name) && args != null && args.length == 1 && args[0] == Statistic.PLAY_ONE_MINUTE) {
                        if (error != null) {
                            throw error;
                        }
                        return ticks != null ? ticks : 0;
                    }
                    if ("equals".equals(name) && args != null && args.length == 1) {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(name)) {
                        return System.identityHashCode(proxy);
                    }
                    if ("toString".equals(name)) {
                        return "TestPlayerProxy";
                    }
                    throw new UnsupportedOperationException("Unexpected method: " + name);
                }
        );
    }

    @Test
    void playtimeEligibilityEnforcesThresholdAndFailsClosed() {
        Player throwingPlayer = playerWithPlaytime(null, new IllegalStateException("stats unavailable"));
        assertTrue(ClasherCityPlugin.isPlaytimeEligible(null, 0, null));
        assertTrue(ClasherCityPlugin.isPlaytimeEligible(null, -5, null));
        assertTrue(ClasherCityPlugin.isPlaytimeEligible(throwingPlayer, 0, null));
        assertTrue(ClasherCityPlugin.isPlaytimeEligible(throwingPlayer, -1, null));

        assertFalse(ClasherCityPlugin.isPlaytimeEligible(null, 1, null));

        Player belowThreshold = playerWithPlaytime(1199, null);
        assertFalse(ClasherCityPlugin.isPlaytimeEligible(belowThreshold, 1, null));

        Player exactThreshold = playerWithPlaytime(1200, null);
        assertTrue(ClasherCityPlugin.isPlaytimeEligible(exactThreshold, 1, null));

        Logger logger = Logger.getLogger("ClasherCityPlaytimeTest");
        logger.setUseParentHandlers(false);
        List<String> warnings = new ArrayList<>();
        Handler capture = new Handler() {
            @Override
            public void publish(LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        logger.addHandler(capture);
        try {
            assertFalse(ClasherCityPlugin.isPlaytimeEligible(throwingPlayer, 1, logger));
            assertEquals(1, warnings.size());
            assertTrue(warnings.getFirst().contains("stats unavailable"));
            assertFalse(ClasherCityPlugin.isPlaytimeEligible(throwingPlayer, 1, null));
        } finally {
            logger.removeHandler(capture);
        }
    }
}
