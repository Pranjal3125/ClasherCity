package network.clasher.clashercity.listener;

import network.clasher.clashercity.ClasherCityPlugin;
import network.clasher.clashercity.model.Plot;
import network.clasher.clashercity.world.CityWorldService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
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
    private final ClasherCityPlugin plugin;
    private final CityWorldService worldService;
    private final NamespacedKey keyWand;

    public CityProtectionListener(ClasherCityPlugin plugin, CityWorldService worldService, NamespacedKey keyWand) {
        this.plugin = plugin;
        this.worldService = worldService;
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
        if (event.getClickedBlock() == null || !worldService.isCityWorld(event.getClickedBlock().getWorld())) {
            event.getPlayer().sendMessage(plugin.msg("<red>Selection wand only works in the city world.</red>"));
            return;
        }
        int index = event.getAction() == Action.LEFT_CLICK_BLOCK ? 0 : 1;
        Location loc = event.getClickedBlock().getLocation();
        plugin.setSelectionCorner(event.getPlayer().getUniqueId(), index, loc);
        event.getPlayer().sendMessage(plugin.msg("<green>Position " + (index + 1) + " set to <yellow>"
                + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + "</yellow>.</green>"));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (worldService.isCityWorld(event.getBlock().getWorld())
                && !plugin.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.msg("<red>You can only build on your own entered plot during the BUILDING phase.</red>"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockMultiPlace(BlockMultiPlaceEvent event) {
        if (!worldService.isCityWorld(event.getBlock().getWorld())) return;
        for (BlockState state : event.getReplacedBlockStates()) {
            if (!plugin.mayBuild(event.getPlayer(), state.getLocation())) {
                event.setCancelled(true);
                event.getPlayer().sendMessage(plugin.msg("<red>You can only build on your own entered plot during the BUILDING phase.</red>"));
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (worldService.isCityWorld(event.getBlock().getWorld())
                && !plugin.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.msg("<red>You can only break blocks on your own entered plot during the BUILDING phase.</red>"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockInteract(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null || !worldService.isCityWorld(event.getClickedBlock().getWorld())) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.PHYSICAL) return;
        if (action == Action.RIGHT_CLICK_BLOCK && isWand(event.getItem())) return;
        if (!event.getPlayer().hasPermission("clashercity.bypass")
                && !plugin.isPlotOwner(event.getPlayer(), event.getClickedBlock().getLocation())) {
            event.setUseInteractedBlock(Event.Result.DENY);
            if (action == Action.PHYSICAL) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (worldService.isCityWorld(event.getRightClicked().getWorld())
                && !plugin.mayBuild(event.getPlayer(), event.getRightClicked().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityInteractAt(PlayerInteractAtEntityEvent event) {
        if (worldService.isCityWorld(event.getRightClicked().getWorld())
                && !plugin.mayBuild(event.getPlayer(), event.getRightClicked().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (worldService.isCityWorld(event.getRightClicked().getWorld())
                && !plugin.mayBuild(event.getPlayer(), event.getRightClicked().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        Entity target = event.getEntity();
        if (!worldService.isCityWorld(target.getWorld())) return;
        if (!(target instanceof ArmorStand || target instanceof Hanging
                || target instanceof EnderCrystal || target instanceof Vehicle)) {
            return;
        }
        Player attacker = resolvePlayerAttacker(event.getDamager());
        if (attacker == null || !plugin.mayBuild(attacker, target.getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent event) {
        if (!worldService.isCityWorld(event.getVehicle().getWorld())) return;
        Player attacker = resolvePlayerAttacker(event.getAttacker());
        if (attacker == null || !plugin.mayBuild(attacker, event.getVehicle().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        if (!worldService.isCityWorld(event.getBlock().getWorld())) return;
        Player player = event.getPlayer();
        if (player == null || !plugin.mayBuild(player, event.getEntity().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent event) {
        if (!worldService.isCityWorld(event.getBlock().getWorld())) return;
        if (event.getPlayer() == null || !plugin.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        if (!worldService.isCityWorld(event.getEntity().getWorld())) return;
        Player attacker = resolvePlayerAttacker(event.getRemover());
        if (attacker == null || !plugin.mayBuild(attacker, event.getEntity().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (worldService.isCityWorld(event.getBlock().getWorld())
                && !plugin.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (worldService.isCityWorld(event.getBlock().getWorld())
                && !plugin.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFluidFlow(BlockFromToEvent event) {
        if (!worldService.isCityWorld(event.getBlock().getWorld())
                && !worldService.isCityWorld(event.getToBlock().getWorld())) {
            return;
        }
        Plot source = plugin.plotAt(event.getBlock().getLocation());
        Plot target = plugin.plotAt(event.getToBlock().getLocation());
        if (source == null || target == null || !source.id().equalsIgnoreCase(target.id())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDispense(BlockDispenseEvent event) {
        Block block = event.getBlock();
        if (!worldService.isCityWorld(block.getWorld())) return;
        Plot source = plugin.plotAt(block.getLocation());
        BlockData data = block.getBlockData();
        if (data instanceof Directional directional) {
            Block targetBlock = block.getRelative(directional.getFacing());
            Plot target = plugin.plotAt(targetBlock.getLocation());
            if (source == null || target == null || !source.id().equalsIgnoreCase(target.id())) {
                event.setCancelled(true);
            }
        } else if (source == null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        if (worldService.isCityWorld(event.getBlock().getWorld())
                && !plugin.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.msg("<red>You can only edit signs on your own entered plot during the BUILDING phase.</red>"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockSpread(BlockSpreadEvent event) {
        if (!worldService.isCityWorld(event.getBlock().getWorld())
                && !worldService.isCityWorld(event.getSource().getWorld())) {
            return;
        }
        Plot source = plugin.plotAt(event.getSource().getLocation());
        Plot target = plugin.plotAt(event.getBlock().getLocation());
        if (source == null || target == null || !source.id().equalsIgnoreCase(target.id())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockFertilize(BlockFertilizeEvent event) {
        if (!worldService.isCityWorld(event.getBlock().getWorld())) return;
        Plot origin = plugin.plotAt(event.getBlock().getLocation());
        if (origin == null) {
            event.setCancelled(true);
            return;
        }
        if (event.getPlayer() != null && !plugin.mayBuild(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
            return;
        }
        event.getBlocks().removeIf(state -> {
            Plot target = plugin.plotAt(state.getLocation());
            return target == null || !target.id().equalsIgnoreCase(origin.id());
        });
        if (event.getBlocks().isEmpty()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onStructureGrow(StructureGrowEvent event) {
        if (!worldService.isCityWorld(event.getWorld())) return;
        Plot origin = plugin.plotAt(event.getLocation());
        if (origin == null) {
            event.setCancelled(true);
            return;
        }
        event.getBlocks().removeIf(state -> {
            Plot target = plugin.plotAt(state.getLocation());
            return target == null || !target.id().equalsIgnoreCase(origin.id());
        });
        if (event.getBlocks().isEmpty()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (worldService.isCityWorld(event.getLocation().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (worldService.isCityWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        if (worldService.isCityWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockIgnite(BlockIgniteEvent event) {
        if (worldService.isCityWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (worldService.isCityWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (worldService.isCityWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (!worldService.isCityWorld(event.getBlock().getWorld())) return;
        if (event.getEntity() instanceof FallingBlock) {
            if (plugin.plotAt(event.getBlock().getLocation()) != null) {
                return;
            }
        } else if (event.getEntity() instanceof Player player) {
            if (plugin.mayBuild(player, event.getBlock().getLocation())) {
                return;
            }
        }
        event.setCancelled(true);
    }
}
