package network.clasher.clashercity.listener;

import net.kyori.adventure.text.Component;
import network.clasher.clashercity.model.Phase;
import network.clasher.clashercity.model.Plot;
import network.clasher.clashercity.util.FormatUtil;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.TreeType;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class CityProtectionListenerTest {

    private static final UUID CITY_WORLD_ID = UUID.randomUUID();
    private static final UUID OTHER_WORLD_ID = UUID.randomUUID();
    private static final UUID ALICE_ID = UUID.randomUUID();
    private static final UUID BOB_ID = UUID.randomUUID();
    private static final UUID ADMIN_ID = UUID.randomUUID();

    private static final Plot PLOT_A = new Plot("A-01", "clasher_city", 0, 0, 15, 15, 100.0, ALICE_ID.toString(), "Alice");
    private static final Plot PLOT_B = new Plot("A-02", "clasher_city", 20, 0, 35, 15, 100.0, BOB_ID.toString(), "Bob");

    private static final class FakeContext implements CityProtectionListener.ProtectionContext {
        Phase phase = Phase.BUILDING;
        final Set<String> enteredPlots = Set.of("A-01", "A-02");

        @Override
        public boolean isCityWorld(World world) {
            return world != null && CITY_WORLD_ID.equals(world.getUID());
        }

        private static boolean inPlot(Plot p, int x, int z) {
            return x >= p.minX() && x <= p.maxX() && z >= p.minZ() && z <= p.maxZ();
        }

        @Override
        public Plot plotAt(Location location) {
            if (location == null || !isCityWorld(location.getWorld())) return null;
            int x = location.getBlockX();
            int z = location.getBlockZ();
            if (inPlot(PLOT_A, x, z)) return PLOT_A;
            if (inPlot(PLOT_B, x, z)) return PLOT_B;
            return null;
        }

        @Override
        public boolean mayBuild(Player player, Location location) {
            if (player.hasPermission("clashercity.bypass")) return true;
            if (!isCityWorld(location.getWorld())) return true;
            if (phase != Phase.BUILDING) return false;
            Plot plot = plotAt(location);
            return plot != null && plot.isOwned()
                    && plot.ownerUuid().equals(player.getUniqueId().toString())
                    && enteredPlots.contains(plot.id());
        }

        @Override
        public boolean isPlotOwner(Player player, Location location) {
            Plot plot = plotAt(location);
            return plot != null && plot.isOwned() && plot.ownerUuid().equals(player.getUniqueId().toString());
        }

        @Override
        public boolean isBuildingPhase() {
            return phase == Phase.BUILDING;
        }

        @Override
        public Component msg(String body) {
            return FormatUtil.mm(body);
        }
    }

    private static World proxyWorld(UUID uid, String name) {
        return (World) Proxy.newProxyInstance(
                World.class.getClassLoader(),
                new Class<?>[]{World.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUID" -> uid;
                    case "getName" -> name;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "World[" + name + "]";
                    default -> throw new UnsupportedOperationException("Unexpected World method: " + method.getName());
                }
        );
    }

    private static Player proxyPlayer(UUID id, String name, boolean bypass, List<Component> messages) {
        return (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "getName" -> name;
                    case "hasPermission" -> bypass && "clashercity.bypass".equals(args[0]);
                    case "sendMessage" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Component c) {
                            messages.add(c);
                        }
                        yield null;
                    }
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "Player[" + name + "]";
                    default -> throw new UnsupportedOperationException("Unexpected Player method: " + method.getName());
                }
        );
    }

    private static FallingBlock proxyFallingBlock() {
        return (FallingBlock) Proxy.newProxyInstance(
                FallingBlock.class.getClassLoader(),
                new Class<?>[]{FallingBlock.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "FallingBlockProxy";
                    default -> throw new UnsupportedOperationException("Unexpected FallingBlock method: " + method.getName());
                }
        );
    }

    private static Block proxyBlock(World world, int x, int y, int z, BlockData blockData) {
        Location loc = new Location(world, x, y, z);
        return (Block) Proxy.newProxyInstance(
                Block.class.getClassLoader(),
                new Class<?>[]{Block.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getWorld" -> world;
                    case "getLocation" -> loc.clone();
                    case "getX" -> x;
                    case "getY" -> y;
                    case "getZ" -> z;
                    case "getBlockData" -> blockData;
                    case "getRelative" -> {
                        BlockFace face = (BlockFace) args[0];
                        yield proxyBlock(world, x + face.getModX(), y + face.getModY(), z + face.getModZ(), null);
                    }
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "Block[" + x + "," + y + "," + z + "]";
                    default -> throw new UnsupportedOperationException("Unexpected Block method: " + method.getName());
                }
        );
    }

    private static BlockState proxyBlockState(World world, int x, int y, int z) {
        Location loc = new Location(world, x, y, z);
        return (BlockState) Proxy.newProxyInstance(
                BlockState.class.getClassLoader(),
                new Class<?>[]{BlockState.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getWorld" -> world;
                    case "getLocation" -> loc.clone();
                    case "getX" -> x;
                    case "getY" -> y;
                    case "getZ" -> z;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "BlockState[" + x + "," + y + "," + z + "]";
                    default -> throw new UnsupportedOperationException("Unexpected BlockState method: " + method.getName());
                }
        );
    }

    private static Directional proxyDirectional(BlockFace face) {
        return (Directional) Proxy.newProxyInstance(
                Directional.class.getClassLoader(),
                new Class<?>[]{Directional.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getFacing" -> face;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "Directional[" + face + "]";
                    default -> throw new UnsupportedOperationException("Unexpected Directional method: " + method.getName());
                }
        );
    }

    private static BlockData proxyBlockData() {
        return (BlockData) Proxy.newProxyInstance(
                BlockData.class.getClassLoader(),
                new Class<?>[]{BlockData.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getMaterial" -> Material.DIRT;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "BlockDataProxy";
                    default -> throw new UnsupportedOperationException("Unexpected BlockData method: " + method.getName());
                }
        );
    }

    @Test
    void signChangeEnforcesOwnerAndBuildingPhase() {
        FakeContext ctx = new FakeContext();
        CityProtectionListener listener = new CityProtectionListener(null, ctx, null);
        World city = proxyWorld(CITY_WORLD_ID, "clasher_city");
        World survival = proxyWorld(OTHER_WORLD_ID, "world");

        List<Component> aliceMsgs = new ArrayList<>();
        Player alice = proxyPlayer(ALICE_ID, "Alice", false, aliceMsgs);
        Player bob = proxyPlayer(BOB_ID, "Bob", false, new ArrayList<>());
        Player admin = proxyPlayer(ADMIN_ID, "Admin", true, new ArrayList<>());

        // Owner allowed during BUILDING
        SignChangeEvent ownBuild = new SignChangeEvent(proxyBlock(city, 5, 64, 5, null), alice, List.of(Component.text("Hi")), Side.FRONT);
        listener.onSignChange(ownBuild);
        assertFalse(ownBuild.isCancelled());

        // Non-owner denied during BUILDING
        SignChangeEvent bobEdit = new SignChangeEvent(proxyBlock(city, 5, 64, 5, null), bob, List.of(Component.text("Grief")), Side.FRONT);
        listener.onSignChange(bobEdit);
        assertTrue(bobEdit.isCancelled());

        // Owner denied during VOTING (builds locked)
        ctx.phase = Phase.VOTING;
        SignChangeEvent votingEdit = new SignChangeEvent(proxyBlock(city, 5, 64, 5, null), alice, List.of(Component.text("Vote me!")), Side.FRONT);
        listener.onSignChange(votingEdit);
        assertTrue(votingEdit.isCancelled());
        assertFalse(aliceMsgs.isEmpty());

        // Admin with bypass allowed even during VOTING
        SignChangeEvent adminEdit = new SignChangeEvent(proxyBlock(city, 5, 64, 5, null), admin, List.of(Component.text("Notice")), Side.FRONT);
        listener.onSignChange(adminEdit);
        assertFalse(adminEdit.isCancelled());

        // Non-city world unaffected
        SignChangeEvent otherWorld = new SignChangeEvent(proxyBlock(survival, 5, 64, 5, null), bob, List.of(Component.text("OK")), Side.FRONT);
        listener.onSignChange(otherWorld);
        assertFalse(otherWorld.isCancelled());
    }

    @Test
    void blockSpreadAllowsIntraPlotAndBlocksCrossPlotOrRoad() {
        FakeContext ctx = new FakeContext();
        CityProtectionListener listener = new CityProtectionListener(null, ctx, null);
        World city = proxyWorld(CITY_WORLD_ID, "clasher_city");
        World survival = proxyWorld(OTHER_WORLD_ID, "world");

        // Intra-plot spread allowed
        BlockSpreadEvent intra = new BlockSpreadEvent(
                proxyBlock(city, 6, 64, 5, null),
                proxyBlock(city, 5, 64, 5, null),
                proxyBlockState(city, 6, 64, 5)
        );
        listener.onBlockSpread(intra);
        assertFalse(intra.isCancelled());

        // Plot A -> road blocked
        BlockSpreadEvent toRoad = new BlockSpreadEvent(
                proxyBlock(city, 16, 64, 5, null),
                proxyBlock(city, 15, 64, 5, null),
                proxyBlockState(city, 16, 64, 5)
        );
        listener.onBlockSpread(toRoad);
        assertTrue(toRoad.isCancelled());

        // Plot A -> Plot B blocked
        BlockSpreadEvent crossPlot = new BlockSpreadEvent(
                proxyBlock(city, 20, 64, 5, null),
                proxyBlock(city, 15, 64, 5, null),
                proxyBlockState(city, 20, 64, 5)
        );
        listener.onBlockSpread(crossPlot);
        assertTrue(crossPlot.isCancelled());

        // Non-city world ignored
        BlockSpreadEvent nonCity = new BlockSpreadEvent(
                proxyBlock(survival, 16, 64, 5, null),
                proxyBlock(survival, 15, 64, 5, null),
                proxyBlockState(survival, 16, 64, 5)
        );
        listener.onBlockSpread(nonCity);
        assertFalse(nonCity.isCancelled());
    }

    @Test
    void blockFertilizeStripsCrossPlotBlocksRespectsPhaseAndAllowsBypassAdmin() {
        FakeContext ctx = new FakeContext();
        CityProtectionListener listener = new CityProtectionListener(null, ctx, null);
        World city = proxyWorld(CITY_WORLD_ID, "clasher_city");
        Player alice = proxyPlayer(ALICE_ID, "Alice", false, new ArrayList<>());
        Player admin = proxyPlayer(ADMIN_ID, "Admin", true, new ArrayList<>());

        // Owner bonemeals near border during BUILDING: keeps in-plot state, strips road state
        List<BlockState> mixedBlocks = new ArrayList<>(List.of(
                proxyBlockState(city, 14, 64, 5),
                proxyBlockState(city, 17, 64, 5) // road
        ));
        BlockFertilizeEvent borderFertilize = new BlockFertilizeEvent(proxyBlock(city, 15, 64, 5, null), alice, mixedBlocks);
        listener.onBlockFertilize(borderFertilize);
        assertFalse(borderFertilize.isCancelled());
        assertEquals(1, borderFertilize.getBlocks().size());
        assertEquals(14, borderFertilize.getBlocks().get(0).getX());

        // All blocks outside plot -> cancelled
        List<BlockState> outsideOnly = new ArrayList<>(List.of(proxyBlockState(city, 17, 64, 5)));
        BlockFertilizeEvent outsideFertilize = new BlockFertilizeEvent(proxyBlock(city, 15, 64, 5, null), alice, outsideOnly);
        listener.onBlockFertilize(outsideFertilize);
        assertTrue(outsideFertilize.isCancelled());

        // Dispenser (player == null) blocked during VOTING phase
        ctx.phase = Phase.VOTING;
        List<BlockState> dispenserBlocks = new ArrayList<>(List.of(proxyBlockState(city, 5, 64, 5)));
        BlockFertilizeEvent dispenserInVoting = new BlockFertilizeEvent(proxyBlock(city, 5, 64, 5, null), null, dispenserBlocks);
        listener.onBlockFertilize(dispenserInVoting);
        assertTrue(dispenserInVoting.isCancelled(), "Automated dispenser bone meal must be blocked during VOTING");

        // Admin with clashercity.bypass allowed even on a public park/road (origin == null)
        List<BlockState> roadBlocks = new ArrayList<>(List.of(proxyBlockState(city, 17, 64, 5)));
        BlockFertilizeEvent adminOnRoad = new BlockFertilizeEvent(proxyBlock(city, 17, 64, 5, null), admin, roadBlocks);
        listener.onBlockFertilize(adminOnRoad);
        assertFalse(adminOnRoad.isCancelled(), "Bypass admin must be allowed to fertilize public parks/roads");
    }

    @Test
    void structureGrowBlocksOwnerInVotingStripsOverhangAndAllowsBypassAdmin() {
        FakeContext ctx = new FakeContext();
        CityProtectionListener listener = new CityProtectionListener(null, ctx, null);
        World city = proxyWorld(CITY_WORLD_ID, "clasher_city");
        Player alice = proxyPlayer(ALICE_ID, "Alice", false, new ArrayList<>());
        Player admin = proxyPlayer(ADMIN_ID, "Admin", true, new ArrayList<>());

        // Owner grows sapling near edge during BUILDING: strips road leaves, keeps plot trunk
        List<BlockState> treeBlocks = new ArrayList<>(List.of(
                proxyBlockState(city, 15, 65, 5),
                proxyBlockState(city, 17, 66, 5) // overhangs onto road
        ));
        StructureGrowEvent growBuild = new StructureGrowEvent(new Location(city, 15, 64, 5), TreeType.TREE, true, alice, treeBlocks);
        listener.onStructureGrow(growBuild);
        assertFalse(growBuild.isCancelled());
        assertEquals(1, growBuild.getBlocks().size());

        // Owner bonemealing sapling during VOTING must be cancelled!
        ctx.phase = Phase.VOTING;
        List<BlockState> votingTree = new ArrayList<>(List.of(proxyBlockState(city, 5, 65, 5)));
        StructureGrowEvent growVoting = new StructureGrowEvent(new Location(city, 5, 64, 5), TreeType.TREE, true, alice, votingTree);
        listener.onStructureGrow(growVoting);
        assertTrue(growVoting.isCancelled(), "Plot owner must NOT grow trees during VOTING phase");

        // Natural tree growth (player == null) blocked during VOTING
        List<BlockState> naturalVoting = new ArrayList<>(List.of(proxyBlockState(city, 5, 65, 5)));
        StructureGrowEvent naturalGrow = new StructureGrowEvent(new Location(city, 5, 64, 5), TreeType.TREE, false, null, naturalVoting);
        listener.onStructureGrow(naturalGrow);
        assertTrue(naturalGrow.isCancelled());

        // Bypass admin allowed on road/park
        List<BlockState> adminParkTree = new ArrayList<>(List.of(proxyBlockState(city, 17, 65, 5)));
        StructureGrowEvent adminGrow = new StructureGrowEvent(new Location(city, 17, 64, 5), TreeType.TREE, true, admin, adminParkTree);
        listener.onStructureGrow(adminGrow);
        assertFalse(adminGrow.isCancelled());
    }

    @Test
    void entityChangeBlockAndDispenseEnforcePhaseAndPlotBoundaries() {
        FakeContext ctx = new FakeContext();
        CityProtectionListener listener = new CityProtectionListener(null, ctx, null);
        World city = proxyWorld(CITY_WORLD_ID, "clasher_city");
        Player alice = proxyPlayer(ALICE_ID, "Alice", false, new ArrayList<>());
        FallingBlock falling = proxyFallingBlock();
        BlockData data = proxyBlockData();

        // Owner allowed to trample/change block on own plot in BUILDING, denied in VOTING
        EntityChangeBlockEvent ownerBuild = new EntityChangeBlockEvent(alice, proxyBlock(city, 5, 64, 5, null), data);
        listener.onEntityChangeBlock(ownerBuild);
        assertFalse(ownerBuild.isCancelled());

        ctx.phase = Phase.VOTING;
        EntityChangeBlockEvent ownerVoting = new EntityChangeBlockEvent(alice, proxyBlock(city, 5, 64, 5, null), data);
        listener.onEntityChangeBlock(ownerVoting);
        assertTrue(ownerVoting.isCancelled(), "Player EntityChangeBlock must respect BUILDING phase");

        // FallingBlock allowed inside plot, cancelled on road
        EntityChangeBlockEvent sandInPlot = new EntityChangeBlockEvent(falling, proxyBlock(city, 5, 64, 5, null), data);
        listener.onEntityChangeBlock(sandInPlot);
        assertFalse(sandInPlot.isCancelled());
        EntityChangeBlockEvent sandOnRoad = new EntityChangeBlockEvent(falling, proxyBlock(city, 17, 64, 5, null), data);
        listener.onEntityChangeBlock(sandOnRoad);
        assertTrue(sandOnRoad.isCancelled());

        // Dispenser blocked during VOTING, allowed intra-plot during BUILDING, blocked cross-border during BUILDING
        Block dispenserInside = proxyBlock(city, 5, 64, 5, proxyDirectional(BlockFace.EAST));
        BlockDispenseEvent dispenseVoting = new BlockDispenseEvent(dispenserInside, null, new Vector(1, 0, 0));
        listener.onBlockDispense(dispenseVoting);
        assertTrue(dispenseVoting.isCancelled(), "Dispenser must be blocked during VOTING phase");

        ctx.phase = Phase.BUILDING;
        BlockDispenseEvent dispenseIntra = new BlockDispenseEvent(dispenserInside, null, new Vector(1, 0, 0));
        listener.onBlockDispense(dispenseIntra);
        assertFalse(dispenseIntra.isCancelled());

        Block dispenserAtEdge = proxyBlock(city, 15, 64, 5, proxyDirectional(BlockFace.EAST));
        BlockDispenseEvent dispenseToRoad = new BlockDispenseEvent(dispenserAtEdge, null, new Vector(1, 0, 0));
        listener.onBlockDispense(dispenseToRoad);
        assertTrue(dispenseToRoad.isCancelled());
    }
}
