# ClasherCity 1.1.0 — Full Bug Audit & Verification Log

This document records all 23 defects identified during the ClasherCity codebase audit and Gate 2 empirical challenge (`BUG-01` through `BUG-23`), their root causes, exact file/method fixes, and the regression tests / verification checks covering each fix.

---

## Summary Table

| ID | Severity | Affected File(s) & Method(s) | Status | Verification Test / Check |
|---|---|---|---|---|
| **BUG-01** | Critical | `CityDatabase.overlapsAny` | Fixed | `CityDatabaseTest#plotOverlapLookupAndTournamentScoringWorkEndToEnd` |
| **BUG-02** | Critical | `ClasherCityPlugin.abandonPlot` | Fixed | `ClasherCityCoreLogicTest#setupAbandonCleansTournamentEntryAndPreservesHistory` |
| **BUG-03** | High | `CityDatabase.calculateResults` | Fixed | `CityDatabaseTest#manualWinnerOverridesDoNotShiftEarlierRanks` |
| **BUG-04** | High | `CityDatabase`, `ClasherCityPlugin`, `CityProtectionListener` | Fixed | `CityDatabaseTest#persistsMapViewIdsAndConfiguresPragmasAndIndexes`, `ClasherCityCoreLogicTest#sharedContractsExistWithExpectedSignatures` |
| **BUG-05** | High | `CityProtectionListener.onSelectionWand` | Fixed | `CityProtectionListener` source inspection (`@EventHandler(priority = EventPriority.HIGHEST)` without `ignoreCancelled`) & JDK 25 compile |
| **BUG-06** | High | `ClasherCityPlugin.purchasePlot`, `ClasherCityPlugin.abandonPlot` | Fixed | `ClasherCityCoreLogicTest#setupAbandonCleansTournamentEntryAndPreservesHistory` & `ClasherCityPlugin` source/compile verification |
| **BUG-07** | High | `ClasherCityPlugin.createAreaFromSelection`, `CityDatabase.areaExists` | Fixed | `CityDatabaseTest#plotOverlapLookupAndTournamentScoringWorkEndToEnd`, `ClasherCityCoreLogicTest#sharedContractsExistWithExpectedSignatures` |
| **BUG-08** | High | `CityProtectionListener` (10+ event handlers) | Fixed | JDK 25 `--release 25 -Xlint:deprecation` compilation against Paper 26.2 event signatures + handler review |
| **BUG-09** | High | `ClasherCityPlugin.resolveCachedPlayer`, `judgeCommand`, `rewardCommand` | Fixed | Zero `-Xlint:deprecation` warnings on `ClasherCityPlugin` under JDK 25 |
| **BUG-10** | Medium | `CityGui.buildPurchaseConfirmSpec`, `openPurchaseConfirm` | Fixed | `CityGuiTest#purchaseConfirmFixesBug10ShortfallPlotLimitAndCancelFlow` |
| **BUG-11** | Medium | `CityMapRenderer.renderMapImage`, `fitPlotLabel`, `drawCityGeometry`, `drawLegendFooter` | Fixed | `CityMapRendererTest#rendersExact128x128CanvasWithHeaderAndFourSwatchLegend`, `emptyCityRendersEmptyStateLabelInsideViewport`, `nonSquareCityIsCenteredInsideViewportWithoutOverflow`, `plotBordersNeverOvershootAndTinyPlotsSkipBorder`, `longPlotIdsClipOrTruncateInsidePlotBoundsWithoutBleeding` |
| **BUG-12** | Medium | `CityDatabase.initSchema` & `synchronized` DB methods | Fixed | `CityDatabaseTest#persistsMapViewIdsAndConfiguresPragmasAndIndexes` |
| **BUG-13** | Medium | `CityDatabase.removeJudge`, `CityDatabase.calculateResults`, `ClasherCityPlugin.scoreCommand` | Fixed | `CityDatabaseTest#removeJudgeDeletesScoresCaseInsensitiveAggregationAndClampsWeights` |
| **BUG-14** | Medium | `CityCommands.onCommand`, `runAdmin`, `onTabComplete`, `ClasherCityPlugin.scoreCommand`, `winnerOverrideCommand` | Fixed | `CityDatabaseTest#plotOverlapLookupAndTournamentScoringWorkEndToEnd` (`getJudgeNames`), JDK 25 compile & command/tab-completion audit |
| **BUG-15** | Medium | `CityGui` (`buildMainMenuSpec`, `buildPlotMenuSpec`, `buildMapMenuSpec`, `buildVoteMenuSpec`, `buildPlotInfoSpec`, `buildPlotsTitle`), `CityDatabase.getVotedPlotId` | Fixed | `CityGuiTest#allSevenMenusSatisfyLayoutSymmetryNoCornersTitleAndLoreLimits`, `mainMenuRespectsAdminVisibilityAndExactSlots`, `plotsMenuHonorsLegacyConfigTitleClampsLengthAndPaginatesSafely`, `mapMenuHasEmptyStateAndPaginationSymmetry`, `voteMenuIndicatesExistingVoteAndEmptyState`, `plotInfoCoversAllFourContextualStatesAndBackAction` |
| **BUG-16** | Medium | `ClasherCityPlugin` (`giveOrDrop`, `clearPlayerSession`), `CityWorldService.teleportToPlot`, `CityProtectionListener.onPlayerQuit`, `CityGui` (`handleQuit`, `onQuit`) | Fixed | `ClasherCityCoreLogicTest#midpointCalculationHandlesNegativeAndExtremeCoordinates`, `sharedContractsExistWithExpectedSignatures`, `CityGuiTest#handleQuitAndMenuGridHaveExpectedContracts` |
| **BUG-17** | Low | `FormatUtil.escape`, `ClasherCityPlugin.createPlotFromSelection` | Fixed | `FormatUtilTest#escapesTagsSafelyIncludingTrailingBackslash` |
| **BUG-18** | Low | `build.bat`, `build.sh`, `src/main/resources/config.yml` | Fixed | `ClasherCityCoreLogicTest#buildScriptsReportExpectedArtifactVersion` |
| **BUG-19** | Low | `ClasherCityPlugin.deletePlot` | Fixed | `ClasherCityCoreLogicTest#setupAbandonCleansTournamentEntryAndPreservesHistory` |
| **BUG-20** | Low | `ClasherCityPlugin.closeTournament`, `queueAndDeliverRewards`, `CityDatabase.queueRewardWithStatus` | Fixed | `ClasherCityCoreLogicTest#rewardReviewStatusBlocksAutoDeliveryAndPreservesManualReview` |
| **BUG-21** | Low | `ClasherCityPlugin.reloadPluginConfig`, `CityCommands.runAdmin` | Fixed | `ClasherCityCoreLogicTest#sharedContractsExistWithExpectedSignatures` |
| **BUG-22** | Low | `ClasherCityPlugin`, `CityCommands`, `CityGui.guideLinesMini` | Fixed | `FormatUtilTest#escapedUsagePlaceholdersRenderLiterally`, `ClasherCityCoreLogicTest#chatHelpAndLeaderboardLinesStayWithinCompactWidth`, `CityGuiTest#handleQuitAndMenuGridHaveExpectedContracts` |
| **BUG-23** | Medium | `CityMapRenderer.drawCityGeometry`, `projectStart` | Fixed | `ChallengeRegressionTest#cityMapRendererDoesNotDropPlotsAtFarRightOrBottomEdgeOfLargeCity`, `CityMapRendererTest#rendersFarRightAndFarBottomPlotsAndAreasInLargeCities` |

---

## Detailed Bug Entries

### BUG-01 — Adjacent plots/roads rejected by `overlapsAny` off-by-one
- **Affected**: `src/main/java/network/clasher/clashercity/storage/CityDatabase.java` (`overlapsAny`)
- **Root Cause**: Bounding-box query padded coordinates by `1` (`minX - 1`, `maxX + 1`, `minZ - 1`, `maxZ + 1`), rejecting flush-adjacent plots and roads (e.g., `ROAD-01` at `16..19` next to `A-01` at `0..15`).
- **Fix**: Switched SQL bounds to exact inclusive values (`minX`, `maxX`, `minZ`, `maxZ`). Flush-adjacent regions succeed while shared-block overlaps are rejected.
- **Verification**: `CityDatabaseTest#plotOverlapLookupAndTournamentScoringWorkEndToEnd` asserts `overlapsAny` returns `false` for `(16,0)-(19,15)` and `(36,0)-(45,15)`, and `true` for shared edge `(15,0)-(15,15)`.

### BUG-02 — Stale `tournament_entries` on plot abandon during `SETUP`
- **Affected**: `src/main/java/network/clasher/clashercity/ClasherCityPlugin.java` (`abandonPlot`)
- **Root Cause**: `abandonPlot` allowed abandonment in `SETUP` or `REGISTRATION`, but only deleted from `tournament_entries` when `phase == Phase.REGISTRATION`, causing `UNIQUE constraint failed` when a plot abandoned in `SETUP` was later re-purchased in `REGISTRATION`.
- **Fix**: Always delete `FROM tournament_entries WHERE tournament_id=? AND lower(plot_id)=lower(?)` in `abandonPlot` (both `SETUP` and `REGISTRATION`) and insert an `ABANDON` / `REFUND` record in `transactions`.
- **Verification**: `ClasherCityCoreLogicTest#setupAbandonCleansTournamentEntryAndPreservesHistory`.

### BUG-03 — Manual podium override (`winner_1..3`) shifts earlier overrides
- **Affected**: `src/main/java/network/clasher/clashercity/storage/CityDatabase.java` (`calculateResults`)
- **Root Cause**: In-place `remove(found)` + `add(rank - 1, row)` shifted earlier overridden items when removing an entry from a lower index.
- **Fix**: Replaced with deterministic fixed-slot placement (`ResultRow[] slots`): matched overrides are extracted from `remaining` into clamped target slots `[0..N-1]` first, then remaining un-overridden rows fill free slots in sorted score order.
- **Verification**: `CityDatabaseTest#manualWinnerOverridesDoNotShiftEarlierRanks` tests `[P1, P2, P3]` with `winner_2=P3`, `winner_3=P1` -> `[P2, P3, P1]`.

### BUG-04 — Physical spawn map loses custom renderer after server restart
- **Affected**: `CityDatabase.java` (`registerMapViewId`, `getMapViewIds`), `ClasherCityPlugin.java` (`restoreMapViews`, `handleMapInitialize`, `givePhysicalMap`, `attachRenderer`, `extractMapViewId`, `findMapView`), `CityProtectionListener.java` (`onMapInitialize`)
- **Root Cause**: `createMapItem` registered `CityMapRenderer` in memory only; Paper reloaded `map_N.dat` with the vanilla renderer on restart.
- **Fix**: Persisted map view IDs in `meta` (`map_view_ids`), re-attached `CityMapRenderer` during `onEnable` (`restoreMapViews`) and on `MapInitializeEvent`, null-checked `Bukkit.getMap(int)`, and isolated deprecated `MapView.getId()`/`Bukkit.getMap(int)` calls in `@SuppressWarnings("deprecation")` helpers.
- **Verification**: `CityDatabaseTest#persistsMapViewIdsAndConfiguresPragmasAndIndexes` verifies deduplication and persistence across DB reopen; `ClasherCityCoreLogicTest#sharedContractsExistWithExpectedSignatures` verifies `handleMapInitialize(MapView)`, `registerMapViewId(int)`, and `getMapViewIds()`.

### BUG-05 — Selection wand fails inside WorldGuard-protected regions
- **Affected**: `src/main/java/network/clasher/clashercity/listener/CityProtectionListener.java` (`onSelectionWand`)
- **Root Cause**: `onSelectionWand` used `ignoreCancelled = true`, so WorldGuard's `__global__` `BUILD=DENY, INTERACT=DENY` cancelled `PlayerInteractEvent` before the handler ran.
- **Fix**: Removed `ignoreCancelled = true` from `@EventHandler(priority = EventPriority.HIGHEST)` on `onSelectionWand` so admin wand clicks register positions and remain cancelled for normal interaction.
- **Verification**: Direct inspection of `CityProtectionListener#onSelectionWand` and JDK 25 compile verification.

### BUG-06 — Zero-price plots fail Vault economy calls
- **Affected**: `src/main/java/network/clasher/clashercity/ClasherCityPlugin.java` (`purchasePlot`, `abandonPlot`)
- **Root Cause**: `economy.has`, `economy.withdrawPlayer`, and `economy.depositPlayer` were invoked even when `plot.price() == 0.0`, which many Vault economy providers reject.
- **Fix**: Skipped Vault `has`/`withdrawPlayer`/`depositPlayer` whenever `plot.price() <= 0.0` while still recording the `0.0` `PURCHASE`/`ABANDON`/`REFUND` row in SQLite `transactions`.
- **Verification**: `ClasherCityCoreLogicTest#setupAbandonCleansTournamentEntryAndPreservesHistory` (with `0.0` price plot) and JDK 25 compile verification.

### BUG-07 — Area creation missing world check & case-insensitive ID checks
- **Affected**: `ClasherCityPlugin.java` (`createAreaFromSelection`), `CityDatabase.java` (`areaExists`)
- **Root Cause**: `createAreaFromSelection` did not check that both selection corners belonged to `cityWorld` or validate `width >= 1 && depth >= 1`, and `areas` lacked a case-insensitive `areaExists` check.
- **Fix**: Validated both selection corners against `worldService.isCityWorld(...)` and `width >= 1 && depth >= 1`, and added `CityDatabase.areaExists(String)` (`lower(id)=lower(?)`).
- **Verification**: `CityDatabaseTest#plotOverlapLookupAndTournamentScoringWorkEndToEnd` (`areaExists("road-01")`) and `ClasherCityCoreLogicTest#sharedContractsExistWithExpectedSignatures`.

### BUG-08 — City protection bypasses across entities, projectiles, physical actions, dispensers, falling blocks & tree growth
- **Affected**: `src/main/java/network/clasher/clashercity/listener/CityProtectionListener.java`
- **Root Cause**: Missing handlers/checks for projectiles hitting hanging entities, armor stand/end crystal/vehicle damage & placement, `Action.PHYSICAL` (farmland trample/pressure plates), multi-block placements (beds/doors), cross-boundary dispensers, tree/mushroom growth across borders, and blanket blocking of `FallingBlock` inside plots.
- **Fix**: Added `resolvePlayerAttacker` (players, `Projectile.getShooter()`, `TNTPrimed.getSource()`), `onBlockMultiPlace`, `Action.PHYSICAL` handling in `onBlockInteract`, `onEntityInteractAt`, `onArmorStandManipulate`, `onEntityDamageByEntity`, `onVehicleDestroy`, `onEntityPlace`, `onBlockDispense`, `onStructureGrow` (stripping out-of-plot `BlockState`s), and updated `onEntityChangeBlock` to allow `FallingBlock` inside plots while blocking mob grief.
- **Verification**: JDK 25 compilation (`--release 25 -Xlint:deprecation`) against Paper 26.2 API signatures and full listener audit.

### BUG-09 — Deprecated blocking `Bukkit.getOfflinePlayer(String)`
- **Affected**: `ClasherCityPlugin.java` (`resolveCachedPlayer`, `judgeCommand`, `rewardCommand`)
- **Root Cause**: `Bukkit.getOfflinePlayer(String)` is deprecated and performs synchronous Mojang HTTP lookups on the main thread.
- **Fix**: Replaced with `resolveCachedPlayer(name)` (`Bukkit.getPlayerExact(name)` -> `Bukkit.getOfflinePlayerIfCached(name)`), returning `"Player '<name>' not found in server cache."` when absent.
- **Verification**: Zero `-Xlint:deprecation` warnings on `ClasherCityPlugin` under JDK 25.

### BUG-10 — Purchase confirm GUI shows misleading `After Purchase: $0.00` when unaffordable
- **Affected**: `src/main/java/network/clasher/clashercity/gui/CityGui.java` (`buildPurchaseConfirmSpec`, `openPurchaseConfirm`)
- **Root Cause**: `Math.max(0.0, balance - plot.price())` masked shortfalls as `$0.00` and still showed a green confirm button even when unaffordable or at plot limit.
- **Fix**: Computed real `balance - plot.price()`; when unaffordable, renders `ORANGE_CONCRETE` (`Cannot Purchase`, `action="none"`) showing exact `Shortfall: $X`; when at `maxPlots`, renders `BARRIER` showing `Owned: owned/max`.
- **Verification**: `CityGuiTest#purchaseConfirmFixesBug10ShortfallPlotLimitAndCancelFlow`.

### BUG-11 — 128x128 Map text overflow, 1px `drawRect` overshoot, uncentered viewport & incomplete legend
- **Affected**: `src/main/java/network/clasher/clashercity/map/CityMapRenderer.java` (`renderMapImage`, `drawCityGeometry`, `fitPlotLabel`, `drawEmptyState`, `drawLegendFooter`)
- **Root Cause**: `drawRect(x, y, cw, ch)` overshot by 1px; labels had no `FontMetrics`/clipping bounds; non-square cities were uncentered; empty cities rendered blank; legend omitted Road and Public colors.
- **Fix**: Partitioned canvas into Header (`y=0..13`), Viewport (`x=5..122, y=15..115`), Legend (`y=117..127`); centered aspect-preserving uniform scale; used `drawRect(x1, y1, cw - 1, ch - 1)` only when `cw >= 3 && ch >= 3`; bounded/truncated plot IDs via `fitPlotLabel` + `g.setClip`; added `drawEmptyState` and 4-swatch legend.
- **Verification**: All 5 tests in `CityMapRendererTest`.

### BUG-12 — Single SQLite connection lacks `busy_timeout`, synchronization & lookup indexes
- **Affected**: `src/main/java/network/clasher/clashercity/storage/CityDatabase.java`
- **Root Cause**: Missing `PRAGMA busy_timeout=5000`, `PRAGMA synchronous=NORMAL`, hot-column indexes, and method synchronization.
- **Fix**: Added pragmas and `CREATE INDEX IF NOT EXISTS` (`idx_plots_world`, `idx_plots_owner_uuid`, `idx_votes_tournament_plot`) in `initSchema()`, and synchronized `CityDatabase` operations.
- **Verification**: `CityDatabaseTest#persistsMapViewIdsAndConfiguresPragmasAndIndexes`.

### BUG-13 — Removed judge scores persist; judges can self-score; case sensitivity in `calculateResults`
- **Affected**: `CityDatabase.java` (`removeJudge`, `calculateResults`), `ClasherCityPlugin.java` (`scoreCommand`)
- **Root Cause**: `removeJudge` did not delete `scores` for the current `tournament_id`; non-admin judges could score their own plot; `voteCounts`/`judgeTotals` keys were case-sensitive; negative weights were unclamped.
- **Fix**: `removeJudge` transactionally deletes `judges` and `scores` for `tournamentId()`; `scoreCommand` rejects non-admin self-scoring; `calculateResults` normalizes `plot_id` via `toLowerCase(Locale.ROOT)` and clamps negative weights to `0.0`.
- **Verification**: `CityDatabaseTest#removeJudgeDeletesScoresCaseInsensitiveAggregationAndClampsWeights`.

### BUG-14 — Raw Java exceptions on invalid args & incomplete tab completion
- **Affected**: `CityCommands.java` (`onCommand`, `runAdmin`, `onTabComplete`), `ClasherCityPlugin.java` (`scoreCommand`, `winnerOverrideCommand`), `CityDatabase.java` (`getJudgeNames`)
- **Root Cause**: Uncaught `NumberFormatException`/`IllegalArgumentException` leaked Java exception messages; tab completion did not distinguish `claim` vs `home|abandon|enter`, tournament entries for `score`/`winner`, or DB-registered judges.
- **Fix**: Added explicit numeric/phase parsing error messages and context-aware tab completion (`availablePlotIds`, `ownedPlotIds`, `tournamentPlotIds`, `getJudgeNames()`, `isDbJudge`).
- **Verification**: `CityDatabaseTest#plotOverlapLookupAndTournamentScoringWorkEndToEnd` (`getJudgeNames`) and JDK 25 compile verification.

### BUG-15 — Dead `plots.gui-title` config, missing empty states, broken border symmetry, no Back buttons & vote status blind spot
- **Affected**: `src/main/java/network/clasher/clashercity/gui/CityGui.java`, `CityDatabase.java` (`getVotedPlotId`)
- **Root Cause**: `plots.gui-title` was ignored; `MAIN` placed buttons in border slots `8` and `22`; grid menus lacked empty states and Back buttons; `VOTE` did not display whether/where the player voted.
- **Fix**: Honored `plots.gui-title` via `buildPlotsTitle` (clamped `<= 32` visible chars); enforced framed borders with strictly interior content slots; added Back buttons, centered empty-state cards, and `getVotedPlotId` highlighting (`ENCHANTED_BOOK` + status card) in `VOTE`.
- **Verification**: `CityGuiTest#allSevenMenusSatisfyLayoutSymmetryNoCornersTitleAndLoreLimits`, `mainMenuRespectsAdminVisibilityAndExactSlots`, `plotsMenuHonorsLegacyConfigTitleClampsLengthAndPaginatesSafely`, `mapMenuHasEmptyStateAndPaginationSymmetry`, `voteMenuIndicatesExistingVoteAndEmptyState`, `plotInfoCoversAllFourContextualStatesAndBackAction`.

### BUG-16 — Full inventory item loss, teleport midpoint/minHeight/vehicle hazards & quit memory leaks
- **Affected**: `ClasherCityPlugin.java` (`giveOrDrop`, `clearPlayerSession`, `teleportCitySpawn`), `CityWorldService.java` (`teleportToPlot`), `CityProtectionListener.java` (`onPlayerQuit`), `CityGui.java` (`handleQuit`, `onQuit`)
- **Root Cause**: `addItem` dropped excess items silently; `(minX + maxX) / 2` risked overflow/negative truncation bias; `teleportToPlot` skipped `leaveVehicle()` and `minHeight` guard; `selections` and `lastGuiAction` were never cleaned on quit.
- **Fix**: Added `giveOrDrop` dropping excess items at player's feet with warning; switched to `Math.floorDiv((long) min + (long) max, 2L)`, `Math.max(world.getMinHeight() + 1, ...)`, and `player.leaveVehicle()`; cleaned both `selections` and `CityGui.lastGuiAction` via `clearPlayerSession(UUID)` and `CityGui.onQuit`.
- **Verification**: `ClasherCityCoreLogicTest#midpointCalculationHandlesNegativeAndExtremeCoordinates`, `sharedContractsExistWithExpectedSignatures`, and `CityGuiTest#handleQuitAndMenuGridHaveExpectedContracts`.

### BUG-17 — `FormatUtil.escape` backslash edge case & reserved plot ID `"auto"`
- **Affected**: `FormatUtil.java` (`escape`), `ClasherCityPlugin.java` (`createPlotFromSelection`)
- **Root Cause**: `raw.replace("<", "\\<")` broke closing tags when `raw` ended in `\`, and `MM.escapeTags(raw)` alone still allows a trailing `\` to escape the following closing tag; plot ID `"auto"` conflicted with `/clcity winner <rank> auto`.
- **Fix**: Implemented `MM.escapeTags(raw.replace("\\", "\\\\"))` in `FormatUtil.escape` and rejected `"auto"` (case-insensitive) in `createPlotFromSelection`.
- **Verification**: `FormatUtilTest#escapesTagsSafelyIncludingTrailingBackslash`.

### BUG-18 — Version string mismatch (`1.0.0` vs `1.1.0`)
- **Affected**: `build.bat`, `build.sh`, `src/main/resources/config.yml`
- **Root Cause**: Build scripts echoed `target/ClasherCity-1.0.0.jar` while `pom.xml` produces `ClasherCity-1.1.0.jar`.
- **Fix**: Updated `build.bat`, `build.sh`, and `config.yml` header comment to `1.1.0`.
- **Verification**: `ClasherCityCoreLogicTest#buildScriptsReportExpectedArtifactVersion`.

### BUG-19 — `deletePlot` deletes historical `tournament_entries` & lacks active-entry guard
- **Affected**: `ClasherCityPlugin.java` (`deletePlot`)
- **Root Cause**: `deletePlot` executed `DELETE FROM tournament_entries WHERE plot_id=?` without `tournament_id`, erasing historical tournament audit rows, and did not check if the plot was active in the current tournament.
- **Fix**: Added `if (db.isTournamentEntry(plot.id()))` rejection guard and removed the blanket `DELETE FROM tournament_entries` statement so prior tournament records are preserved.
- **Verification**: `ClasherCityCoreLogicTest#setupAbandonCleansTournamentEntryAndPreservesHistory`.

### BUG-20 — `closeTournament` lacks phase guard & empty-command reward queueing gap
- **Affected**: `ClasherCityPlugin.java` (`closeTournament`, `queueAndDeliverRewards`), `CityDatabase.java` (`queueRewardWithStatus`)
- **Root Cause**: `closeTournament` allowed transitioning directly from `SETUP`/`REGISTRATION` to `RESULTS`; empty `rewards.*-commands` skipped inserting any `reward_queue` audit row.
- **Fix**: Required `Phase.BUILDING` or `Phase.VOTING` in `closeTournament`; inserted `REVIEW` rows in `reward_queue` when command lists are empty while ensuring `pendingRewards` and `queueReward` (`INSERT OR IGNORE`) never auto-retry `REVIEW` rows.
- **Verification**: `ClasherCityCoreLogicTest#rewardReviewStatusBlocksAutoDeliveryAndPreservesManualReview`.

### BUG-21 — `/clcity reload` leaves stale state
- **Affected**: `ClasherCityPlugin.java` (`reloadPluginConfig`), `CityCommands.java` (`runAdmin`)
- **Root Cause**: `/clcity reload` only called `reloadConfig()`, leaving stale WorldGuard global region flags, unvalidated judging rubric totals, and cached map images.
- **Fix**: Added `reloadPluginConfig(CommandSender)` to reload YAML, warn if `judging.categories` does not sum to 100, re-apply `worldService.ensureGlobalRegion(...)`, and call `mapRenderer.invalidate()`.
- **Verification**: `ClasherCityCoreLogicTest#sharedContractsExistWithExpectedSignatures`.

### BUG-22 — Unescaped MiniMessage usage placeholders
- **Affected**: `ClasherCityPlugin.java`, `CityCommands.java`, `CityGui.java` (`guideLinesMini`)
- **Root Cause**: Literal placeholders (`<id>`, `<price>`, `<plot>`, `<category>`, `<marks>`, `<phase>`, `<player>`, `<1|2|3>`) were passed unescaped inside MiniMessage strings, causing MiniMessage to strip or mis-parse tags.
- **Fix**: Escaped opening angle brackets (`\<arg>`) across all usage, help, leaderboard footer, and guide MiniMessage strings (verified empirically against Adventure MiniMessage 5.2.0 so `<arg>` renders literally without trailing backslashes).
- **Verification**: `FormatUtilTest#escapedUsagePlaceholdersRenderLiterally`, `ClasherCityCoreLogicTest#chatHelpAndLeaderboardLinesStayWithinCompactWidth`, `CityGuiTest#handleQuitAndMenuGridHaveExpectedContracts`.

### BUG-23 — Far-right / far-bottom plots & areas dropped on 128x128 map in large cities
- **Affected**: `src/main/java/network/clasher/clashercity/map/CityMapRenderer.java` (`drawCityGeometry`, `projectStart`)
- **Root Cause**: In very large cities (e.g., `10000x10000`), rounding `x1`/`y1` of a small plot or area at the far right or bottom edge clamped `x1` to `vpRight` (`123`) or `y1` to `vpBottom` (`116`), yielding `cw = vpRight - x1 <= 0` or `ch = vpBottom - y1 <= 0` and silently dropping the feature.
- **Fix**: Added `projectStart` using `Math.floor` clamped to `[VIEWPORT_X, vpRight - 1]` and `[VIEWPORT_Y, vpBottom - 1]`, and clamped `x2`/`y2` to `[x1 + 1, vpRight]` and `[y1 + 1, vpBottom]` so every plot and area occupies at least 1x1 pixel inside the viewport.
- **Verification**: `ChallengeRegressionTest#cityMapRendererDoesNotDropPlotsAtFarRightOrBottomEdgeOfLargeCity`, `CityMapRendererTest#rendersFarRightAndFarBottomPlotsAndAreasInLargeCities`.

---

## UI/UX Reviewer Rubric Verification Mapping (§4.4)
1. **Styling Consistency**: Cohesive `<gold>`, `<green>`, `<red>`, `<aqua>`, `<light_purple>`, `<gray>` tokens, `noItalic`, hidden border tooltips (`BLACK_STAINED_GLASS_PANE` / `GRAY_STAINED_GLASS_PANE`), and 3-part card layout verified by `CityGuiTest#allSevenMenusSatisfyLayoutSymmetryNoCornersTitleAndLoreLimits`.
2. **Layout & Slot Symmetry**: Zero functional items in corners (`0, 8`, bottom-left, bottom-right), symmetric pagination footer (`46, 47, 49, 51, 52`), and strictly interior 28-slot content grids verified by `CityGuiTest#mainMenuRespectsAdminVisibilityAndExactSlots`, `adminMenuHasExactToolAndFlowSeparation`, `plotsMenuHonorsLegacyConfigTitleClampsLengthAndPaginatesSafely`, `mapMenuHasEmptyStateAndPaginationSymmetry`, `handleQuitAndMenuGridHaveExpectedContracts`.
3. **Text Wrapping & No-Clipping**: All GUI titles `<= 32` visible chars and lore lines `<= 40` visible chars (`CityGuiTest`), all chat help/leaderboard/guide lines `<= 54` visible chars (`ClasherCityCoreLogicTest`, `CityGuiTest`), and 128x128 map borders/labels bounded (`CityMapRendererTest`).
4. **Pagination, Empty States & Affordability Safety**: Page clamping `[0, maxPage]`, empty states for `PLOTS`/`MAP`/`VOTE`/128x128 map, affordability shortfall & plot limit blocking (`BUG-10`), and existing vote state indicators (`CityGuiTest`, `CityMapRendererTest`).
