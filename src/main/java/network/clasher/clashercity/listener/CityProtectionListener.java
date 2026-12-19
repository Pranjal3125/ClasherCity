package network.clasher.clashercity.listener;

import net.kyori.adventure.text.Component;
import network.clasher.clashercity.ClasherCityPlugin;
import network.clasher.clashercity.model.Plot;
import network.clasher.clashercity.world.CityWorldService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.MapInitializeEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/**
 * Enforces city-world plot ownership, tournament building phase rules, selection wand input,
 * anti-grief protections, map persistence, and login reward delivery.
 */
public final class CityProtectionListener implements Listener {
    public interface ProtectionContext {
        boolean isCityWorld(World world);
        Plot plotAt(Location location);
        boolean mayBuild(Player player, Location location);
        boolean isPlotOwner(Player player, Location location);
        boolean isBuildingPhase();
        Component msg(String body);
    }

    private final ClasherCityPlugin plugin;
    private final ProtectionContext context;
    private final NamespacedKey keyWand;

    public CityProtectionListener(ClasherCityPlugin plugin, CityWorldService worldService, NamespacedKey keyWand) {
        this(plugin, new ProtectionContext() {
            @Override
            public boolean isCityWorld(World world) {
                return worldService.isCityWorld(world);
            }

            @Override
            public Plot plotAt(Location location) {
                return plugin.plotAt(location);
            }

            @Override
            public boolean mayBuild(Player player, Location location) {
                return plugin.mayBuild(player, location);
            }

            @Override
            public boolean isPlotOwner(Player player, Location location) {
                return plugin.isPlotOwner(player, location);
            }

            @Override
            public boolean isBuildingPhase() {
                return plugin.isBuildingPhase();
            }

            @Override
            public Component msg(String body) {
                return plugin.msg(body);
            }
        }, keyWand);
    }

    CityProtectionListener(ClasherCityPlugin plugin, ProtectionContext context, NamespacedKey keyWand) {
        this.plugin = plugin;
        this.context = context;
        this.keyWand = keyWand;
    }

    private boolean isWand(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(keyWand, PersistentDataType.BYTE);
    }

    private static Player resolvePlayerAttacker(Entity source) {
        if (source instanceof Player player) return player;
        if (source instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) {
            return shooter;
        }
        if (source instanceof TNTPrimed tnt && tnt.getSource() instanceof Player igniter) {
            return igniter;
        }
        return null;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (event.getPlayer().isOnline()) {
                plugin.deliverPendingRewards(event.getPlayer());
            }
        }, 40L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        plugin.clearPlayerSession(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onMapInitialize(MapInitializeEvent event) {
        plugin.handleMapInitialize(event.getMap());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSelectionWand(PlayerInteractEvent event) {
        if (!isWand(event.getItem())) return;
        if (event.getHand() == EquipmentSlot.OFF_HAND) return;
        if (event.getAction() != Action.LEFT_CLICK_BLOCK && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!event.getPlayer().hasPermission("clashercity.admin")) return;
        event.setCancelled(true);
        if (event.getClickedBlock() == null || !context.isCityWorld(event.getClickedBlock().getWorld())) {
            event.getPlayer().sendMessage(context.msg("<red>Selection wand only works in the city world.</red>"));
            return;
        }
        int index = event.getAction() == Action.LEFT_CLICK_BLOCK ? 0 : 1;
        Location loc = event.getClickedBlock().getLocation();
        plugin.setSelectionCorner(event.getPlayer().getUniqueId(), index, loc);
        event.getPlayer().sendMessage(context.msg("<green>Position " + (index + 1) + " set to <yellow>"
                + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + "</yellow>.</green>"));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (context.isCityWorld(event.getBlock().getWorld())
                && !context.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(context.msg("<red>You can only build on your own entered plot during the BUILDING phase.</red>"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockMultiPlace(BlockMultiPlaceEvent event) {
        if (!context.isCityWorld(event.getBlock().getWorld())) return;
        for (BlockState state : event.getReplacedBlockStates()) {
            if (!context.mayBuild(event.getPlayer(), state.getLocation())) {
                event.setCancelled(true);
                event.getPlayer().sendMessage(context.msg("<red>You can only build on your own entered plot during the BUILDING phase.</red>"));
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (context.isCityWorld(event.getBlock().getWorld())
                && !context.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(context.msg("<red>You can only break blocks on your own entered plot during the BUILDING phase.</red>"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockInteract(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null || !context.isCityWorld(event.getClickedBlock().getWorld())) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.PHYSICAL) return;
        if (action == Action.RIGHT_CLICK_BLOCK && isWand(event.getItem())) return;
        if (!event.getPlayer().hasPermission("clashercity.bypass")
                && !context.isPlotOwner(event.getPlayer(), event.getClickedBlock().getLocation())) {
            event.setUseInteractedBlock(Event.Result.DENY);
            if (action == Action.PHYSICAL) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (context.isCityWorld(event.getRightClicked().getWorld())
                && !context.mayBuild(event.getPlayer(), event.getRightClicked().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityInteractAt(PlayerInteractAtEntityEvent event) {
        if (context.isCityWorld(event.getRightClicked().getWorld())
                && !context.mayBuild(event.getPlayer(), event.getRightClicked().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (context.isCityWorld(event.getRightClicked().getWorld())
                && !context.mayBuild(event.getPlayer(), event.getRightClicked().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        Entity target = event.getEntity();
        if (!context.isCityWorld(target.getWorld())) return;
        if (!(target instanceof ArmorStand || target instanceof Hanging
                || target instanceof EnderCrystal || target instanceof Vehicle)) {
            return;
        }
        Player attacker = resolvePlayerAttacker(event.getDamager());
        if (attacker == null || !context.mayBuild(attacker, target.getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent event) {
        if (!context.isCityWorld(event.getVehicle().getWorld())) return;
        Player attacker = resolvePlayerAttacker(event.getAttacker());
        if (attacker == null || !context.mayBuild(attacker, event.getVehicle().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        if (!context.isCityWorld(event.getBlock().getWorld())) return;
        Player player = event.getPlayer();
        if (player == null || !context.mayBuild(player, event.getEntity().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent event) {
        if (!context.isCityWorld(event.getBlock().getWorld())) return;
        if (event.getPlayer() == null || !context.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        if (!context.isCityWorld(event.getEntity().getWorld())) return;
        Player attacker = resolvePlayerAttacker(event.getRemover());
        if (attacker == null || !context.mayBuild(attacker, event.getEntity().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (context.isCityWorld(event.getBlock().getWorld())
                && !context.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (context.isCityWorld(event.getBlock().getWorld())
                && !context.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFluidFlow(BlockFromToEvent event) {
        if (!context.isCityWorld(event.getBlock().getWorld())
                && !context.isCityWorld(event.getToBlock().getWorld())) {
            return;
        }
        Plot source = context.plotAt(event.getBlock().getLocation());
        Plot target = context.plotAt(event.getToBlock().getLocation());
        if (source == null || target == null || !source.id().equalsIgnoreCase(target.id())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDispense(BlockDispenseEvent event) {
        Block block = event.getBlock();
        if (!context.isCityWorld(block.getWorld())) return;
        if (!context.isBuildingPhase()) {
            event.setCancelled(true);
            return;
        }
        Plot source = context.plotAt(block.getLocation());
        BlockData data = block.getBlockData();
        if (data instanceof Directional directional) {
            Block targetBlock = block.getRelative(directional.getFacing());
            Plot target = context.plotAt(targetBlock.getLocation());
            if (source == null || target == null || !source.id().equalsIgnoreCase(target.id())) {
                event.setCancelled(true);
            }
        } else if (source == null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        if (context.isCityWorld(event.getBlock().getWorld())
                && !context.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(context.msg("<red>You can only edit signs on your own entered plot during the BUILDING phase.</red>"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockSpread(BlockSpreadEvent event) {
        if (!context.isCityWorld(event.getBlock().getWorld())
                && !context.isCityWorld(event.getSource().getWorld())) {
            return;
        }
        Plot source = context.plotAt(event.getSource().getLocation());
        Plot target = context.plotAt(event.getBlock().getLocation());
        if (source == null || target == null || !source.id().equalsIgnoreCase(target.id())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockFertilize(BlockFertilizeEvent event) {
        if (!context.isCityWorld(event.getBlock().getWorld())) return;
        if (event.getPlayer() != null && event.getPlayer().hasPermission("clashercity.bypass")) {
            return;
        }
        Plot origin = context.plotAt(event.getBlock().getLocation());
        if (origin == null) {
            event.setCancelled(true);
            return;
        }
        if (event.getPlayer() != null) {
            if (!context.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
                event.setCancelled(true);
                return;
            }
        } else if (!context.isBuildingPhase()) {
            event.setCancelled(true);
            return;
        }
        event.getBlocks().removeIf(state -> {
            Plot target = context.plotAt(state.getLocation());
            return target == null || !target.id().equalsIgnoreCase(origin.id());
        });
        if (event.getBlocks().isEmpty()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onStructureGrow(StructureGrowEvent event) {
        if (!context.isCityWorld(event.getWorld())) return;
        if (event.getPlayer() != null && event.getPlayer().hasPermission("clashercity.bypass")) {
            return;
        }
        Plot origin = context.plotAt(event.getLocation());
        if (origin == null) {
            event.setCancelled(true);
            return;
        }
        if (event.getPlayer() != null) {
            if (!context.mayBuild(event.getPlayer(), event.getLocation())) {
                event.setCancelled(true);
                return;
            }
        } else if (!context.isBuildingPhase()) {
            event.setCancelled(true);
            return;
        }
        event.getBlocks().removeIf(state -> {
            Plot target = context.plotAt(state.getLocation());
            return target == null || !target.id().equalsIgnoreCase(origin.id());
        });
        if (event.getBlocks().isEmpty()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (context.isCityWorld(event.getLocation().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (context.isCityWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        if (context.isCityWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockIgnite(BlockIgniteEvent event) {
        if (context.isCityWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (context.isCityWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (context.isCityWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (!context.isCityWorld(event.getBlock().getWorld())) return;
        if (event.getEntity() instanceof FallingBlock) {
            if (context.plotAt(event.getBlock().getLocation()) != null) {
                return;
            }
        } else if (event.getEntity() instanceof Player player) {
            if (context.mayBuild(player, event.getBlock().getLocation())) {
                return;
            }
        }
        event.setCancelled(true);
    }
}
