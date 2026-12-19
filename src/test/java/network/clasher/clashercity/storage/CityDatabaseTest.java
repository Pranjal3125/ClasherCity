package network.clasher.clashercity.storage;

import network.clasher.clashercity.model.Area;
import network.clasher.clashercity.model.Phase;
import network.clasher.clashercity.model.Plot;
import network.clasher.clashercity.model.ResultRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class CityDatabaseTest {

    @Test
    void plotOverlapLookupAndTournamentScoringWorkEndToEnd(@TempDir Path tempDir) throws Exception {
        try (CityDatabase db = new CityDatabase(tempDir.resolve("test-city.db").toFile())) {
            assertEquals(Phase.SETUP, db.phase());
            db.startNewTournament("Spring Cup");
            assertEquals(Phase.REGISTRATION, db.phase());
            assertEquals("Spring Cup", db.tournamentName());

            // Insert two non-overlapping plots and one flush-adjacent road area (BUG-01)
            db.insertPlot(new Plot("A-01", "clasher_city", 0, 0, 15, 15, 1000.0, null, null));
            db.insertPlot(new Plot("A-02", "clasher_city", 20, 0, 35, 15, 1500.0, null, null));
            assertFalse(db.overlapsAny("clasher_city", 16, 0, 19, 15));
            db.insertArea(new Area("ROAD-01", "clasher_city", "ROAD", 16, 0, 19, 15));

            assertTrue(db.plotExists("a-01"));
            assertTrue(db.areaExists("road-01"));
            assertFalse(db.areaExists("missing-area"));
            assertTrue(db.overlapsAny("clasher_city", 10, 10, 22, 12)); // overlaps A-01 + ROAD-01 + A-02
            assertTrue(db.overlapsAny("clasher_city", 15, 0, 15, 15));  // shared-block edge overlap
            assertFalse(db.overlapsAny("clasher_city", 36, 0, 45, 15)); // flush adjacent to A-02
            assertFalse(db.overlapsAny("clasher_city", 50, 50, 65, 65));

            Plot hit = db.plotAt("clasher_city", 5, 5);
            assertNotNull(hit);
            assertEquals("A-01", hit.id());
            assertNull(db.plotAt("clasher_city", 17, 5)); // on road

            // Enter both plots into tournament
            UUID alice = UUID.randomUUID();
            UUID bob = UUID.randomUUID();
            db.addTournamentEntry("A-01", alice, "Alice");
            db.addTournamentEntry("A-02", bob, "Bob");
            assertTrue(db.isTournamentEntry("A-01"));
            assertEquals(1, db.countTournamentEntries(alice));

            // Public voting: 2 votes for A-01, 1 vote for A-02
            UUID voter1 = UUID.randomUUID();
            UUID voter2 = UUID.randomUUID();
            UUID voter3 = UUID.randomUUID();
            assertNull(db.getVotedPlotId(voter1));
            db.recordVote(voter1, "Voter1", "A-01");
            db.recordVote(voter2, "Voter2", "A-01");
            db.recordVote(voter3, "Voter3", "A-02");
            assertEquals("A-01", db.getVotedPlotId(voter1));
            // Duplicate vote by voter1 must fail unique constraint
            assertThrows(SQLException.class, () -> db.recordVote(voter1, "Voter1", "A-02"));

            // Judge scoring: Judge1 scores all 5 categories for A-02 (total 90) and only 2 categories for A-01 (incomplete -> 0)
            UUID judge = UUID.randomUUID();
            db.addJudge(judge, "Judge1");
            assertTrue(db.isJudge(judge));
            assertEquals(List.of("Judge1"), db.getJudgeNames());
            db.saveScore(judge, "A-02", "creativity", 22);
            db.saveScore(judge, "A-02", "exterior", 23);
            db.saveScore(judge, "A-02", "interior", 18);
            db.saveScore(judge, "A-02", "detailing", 14);
            db.saveScore(judge, "A-02", "theme", 13);

            db.saveScore(judge, "A-01", "creativity", 25);
            db.saveScore(judge, "A-01", "exterior", 25);

            // 50/50 weights: A-02 = 0.5*(33.33) + 0.5*(90) = 61.67; A-01 = 0.5*(66.67) + 0.5*(0) = 33.33
            List<ResultRow> results = db.calculateResults(5, 50.0, 50.0);
            assertEquals(2, results.size());
            assertEquals("A-02", results.get(0).plotId());
            assertEquals(90.0, results.get(0).judgeScore(), 0.01);
            assertEquals("A-01", results.get(1).plotId());
            assertEquals(0.0, results.get(1).judgeScore(), 0.01);

            // Manual winner override forces A-01 to rank 1
            db.setMeta("winner_1", "A-01");
            List<ResultRow> overridden = db.calculateResults(5, 50.0, 50.0);
            assertEquals("A-01", overridden.get(0).plotId());

            // Reward queue lifecycle
            db.queueReward(alice, "Alice", 1, "A-01");
            assertEquals(1, db.pendingRewards(alice).size());
            db.markRewardStatus(db.tournamentId(), alice, 1, "REVIEW");
            assertEquals(0, db.pendingRewards(alice).size());
            assertEquals(1, db.resetRewardsForRetry(alice));
            assertEquals(1, db.pendingRewards(alice).size());
            db.markRewardStatus(db.tournamentId(), alice, 1, "DELIVERED");
            assertEquals(0, db.pendingRewards(alice).size());
        }
    }

    @Test
    void manualWinnerOverridesDoNotShiftEarlierRanks(@TempDir Path tempDir) throws Exception {
        try (CityDatabase db = new CityDatabase(tempDir.resolve("podium-override.db").toFile())) {
            db.startNewTournament("Podium Cup");
            UUID u1 = UUID.randomUUID(), u2 = UUID.randomUUID(), u3 = UUID.randomUUID();
            db.insertPlot(new Plot("P1", "clasher_city", 0, 0, 9, 9, 100.0, u1.toString(), "One"));
            db.insertPlot(new Plot("P2", "clasher_city", 10, 0, 19, 9, 100.0, u2.toString(), "Two"));
            db.insertPlot(new Plot("P3", "clasher_city", 20, 0, 29, 9, 100.0, u3.toString(), "Three"));
            db.addTournamentEntry("P1", u1, "One");
            db.addTournamentEntry("P2", u2, "Two");
            db.addTournamentEntry("P3", u3, "Three");

            UUID judge = UUID.randomUUID();
            db.addJudge(judge, "Judge");
            db.saveScore(judge, "P1", "c1", 90);
            db.saveScore(judge, "P2", "c1", 70);
            db.saveScore(judge, "P3", "c1", 50);

            // Default order: [P1, P2, P3]. Force winner_2=P3 and winner_3=P1 -> must yield [P2, P3, P1]
            db.setMeta("winner_2", "P3");
            db.setMeta("winner_3", "P1");
            List<ResultRow> results = db.calculateResults(1, 0.0, 100.0);
            assertEquals(List.of("P2", "P3", "P1"), results.stream().map(ResultRow::plotId).toList());
        }
    }

    @Test
    void removeJudgeDeletesScoresCaseInsensitiveAggregationAndClampsWeights(@TempDir Path tempDir) throws Exception {
        try (CityDatabase db = new CityDatabase(tempDir.resolve("judges.db").toFile())) {
            db.startNewTournament("Judge Cup");
            UUID u1 = UUID.randomUUID(), u2 = UUID.randomUUID();
            db.insertPlot(new Plot("P-01", "clasher_city", 0, 0, 9, 9, 100.0, u1.toString(), "Alice"));
            db.insertPlot(new Plot("P-02", "clasher_city", 10, 0, 19, 9, 100.0, u2.toString(), "Bob"));
            db.addTournamentEntry("P-01", u1, "Alice");
            db.addTournamentEntry("P-02", u2, "Bob");

            // Case-variant vote
            db.recordVote(UUID.randomUUID(), "Voter", "p-01");

            UUID j1 = UUID.randomUUID();
            UUID j2 = UUID.randomUUID();
            db.addJudge(j1, "RogueJudge");
            db.addJudge(j2, "FairJudge");
            db.saveScore(j1, "p-02", "c1", 100);
            db.saveScore(j2, "p-01", "c1", 80);
            db.saveScore(j2, "p-02", "c1", 40);

            // Remove j1: their 100-point score on p-02 must be purged!
            db.removeJudge(j1);
            assertFalse(db.isJudge(j1));
            assertEquals(List.of("FairJudge"), db.getJudgeNames());

            // Negative player weight clamps to 0.0
            List<ResultRow> results = db.calculateResults(1, -25.0, 50.0);
            assertEquals("P-01", results.get(0).plotId());
            assertEquals(1, results.get(0).votes());
            assertEquals(80.0, results.get(0).judgeScore(), 0.01);
            assertEquals(80.0, results.get(0).finalScore(), 0.01);
            assertEquals("P-02", results.get(1).plotId());
            assertEquals(40.0, results.get(1).judgeScore(), 0.01);
        }
    }

    @Test
    void persistsMapViewIdsAndConfiguresPragmasAndIndexes(@TempDir Path tempDir) throws Exception {
        var dbFile = tempDir.resolve("persist.db").toFile();
        try (CityDatabase db = new CityDatabase(dbFile)) {
            db.registerMapViewId(7);
            db.registerMapViewId(7);
            db.registerMapViewId(19);
            assertEquals(List.of(7, 19), db.getMapViewIds());

            try (Statement st = db.connection().createStatement()) {
                try (ResultSet rs = st.executeQuery("PRAGMA busy_timeout")) {
                    assertTrue(rs.next());
                    assertEquals(5000, rs.getInt(1));
                }
                Set<String> indexes = new HashSet<>();
                try (ResultSet rs = st.executeQuery("SELECT name FROM sqlite_master WHERE type='index'")) {
                    while (rs.next()) indexes.add(rs.getString(1));
                }
                assertTrue(indexes.contains("idx_plots_world"));
                assertTrue(indexes.contains("idx_plots_owner_uuid"));
                assertTrue(indexes.contains("idx_votes_tournament_plot"));
            }
        }
        // Reopen DB to verify map_view_ids survived restart
        try (CityDatabase reopened = new CityDatabase(dbFile)) {
            assertEquals(List.of(7, 19), reopened.getMapViewIds());
        }
    }

    @Test
    void orphanVotesDoNotDeflateActivePlayerScoresAndNonFiniteWeightsFallBack(@TempDir Path tempDir) throws Exception {
        try (CityDatabase db = new CityDatabase(tempDir.resolve("orphan-votes.db").toFile())) {
            db.startNewTournament("Clean Score Cup");
            UUID alice = UUID.randomUUID();
            UUID bob = UUID.randomUUID();
            db.insertPlot(new Plot("A-01", "clasher_city", 0, 0, 9, 9, 100.0, alice.toString(), "Alice"));
            db.insertPlot(new Plot("A-02", "clasher_city", 10, 0, 19, 9, 100.0, bob.toString(), "Bob"));
            db.addTournamentEntry("A-01", alice, "Alice");
            db.addTournamentEntry("A-02", bob, "Bob");

            // 1 valid vote for A-01, 1 valid vote for A-02, plus 2 orphan votes for an abandoned/non-entered plot
            db.recordVote(UUID.randomUUID(), "V1", "A-01");
            db.recordVote(UUID.randomUUID(), "V2", "A-02");
            db.recordVote(UUID.randomUUID(), "V3", "ABANDONED-99");
            db.recordVote(UUID.randomUUID(), "V4", "ABANDONED-99");

            List<ResultRow> results = db.calculateResults(1, 100.0, 0.0);
            assertEquals(2, results.size());
            assertEquals(50.0, results.get(0).playerScore(), 0.01, "Orphan votes must not deflate valid playerScore percentages");
            assertEquals(50.0, results.get(1).playerScore(), 0.01);

            // Non-finite weights (NaN / Infinity) must produce finite fallback scores, never NaN
            List<ResultRow> nanWeights = db.calculateResults(1, Double.NaN, Double.POSITIVE_INFINITY);
            assertEquals(2, nanWeights.size());
            for (ResultRow row : nanWeights) {
                assertTrue(Double.isFinite(row.finalScore()), "Final score must remain finite with NaN/Inf weights");
                assertEquals(25.0, row.finalScore(), 0.01); // 50/50 fallback: 0.5*50 + 0.5*0
            }

            // Extreme finite weight (Double.MAX_VALUE) must not overflow numerator to Infinity
            List<ResultRow> extremeWeights = db.calculateResults(1, Double.MAX_VALUE, 0.0);
            assertEquals(2, extremeWeights.size());
            for (ResultRow row : extremeWeights) {
                assertTrue(Double.isFinite(row.finalScore()), "Final score must not overflow with Double.MAX_VALUE weight");
                assertEquals(50.0, row.finalScore(), 0.01);
            }
        }
    }
}
