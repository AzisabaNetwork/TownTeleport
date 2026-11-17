package net.azisaba.townteleport.listener

import net.azisaba.townia.api.TowniaAPI
import net.azisaba.townia.data.Town
import net.azisaba.townteleport.TownTeleport
import net.azisaba.townteleport.data.TownTeleportData
import net.azisaba.townteleport.gui.PortalScreen
import net.azisaba.townteleport.util.LocationUtil.equalsBlockPos
import net.azisaba.townteleport.util.ItemUtil
import org.bukkit.ChatColor
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot

class PortalListener(private val plugin: TownTeleport) : Listener {
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onPortalPlaced(e: BlockPlaceEvent) {
        if (!ItemUtil.isPortalItem(plugin, e.itemInHand)) return
        val api = TowniaAPI.get() ?: return
        val plot = api.getPlot(e.blockPlaced.chunk).orElse(null)
        if (plot == null || plot.townUuid == null) {
            e.player.sendMessage("${ChatColor.RED}ここには設置できません。")
            e.isCancelled = true
            return
        }
        val town = api.getTown(plot.townUuid!!).orElse(null)
        if (town == null || town.id == null) {
            e.player.sendMessage("${ChatColor.RED}ここには設置できません。")
            e.isCancelled = true
            return
        }
        if (town.mayorUuid != e.player.uniqueId && !e.player.hasPermission("townteleport.admin")) {
            e.player.sendMessage("${ChatColor.RED}ポータルを設置できるのは町長のみです。")
            e.isCancelled = true
            return
        }
        val name = plugin.dataConfig.findNextName(town.id!!)
        plugin.dataConfig.townTeleports.add(TownTeleportData(town.id!!, name, e.blockPlaced.location, 0.0, 0.0, mutableSetOf(), mutableSetOf()))
        e.player.sendMessage("${ChatColor.GREEN}テレポートポータル(${ChatColor.YELLOW}$name${ChatColor.GREEN})を設置しました。")
        plugin.saveAsync()
    }

    @EventHandler(ignoreCancelled = true)
    fun onBlockPlaceOnTopOfPortal(e: BlockPlaceEvent) {
        val below = e.blockPlaced.location.clone().subtract(0.0, 1.0, 0.0).block
        val api = TowniaAPI.get() ?: return
        val plot = api.getPlot(below.chunk).orElse(null) ?: return
        val townUuid = plot.townUuid ?: return
        if (plugin.dataConfig.townTeleports.any { it.townId == townUuid && it.location.equalsBlockPos(below.location) }) {
            e.isCancelled = true
            e.player.sendMessage("${ChatColor.RED}ここにブロックは置けません。")
        }
    }

    // Not ignoreCancelled: a protection plugin denying "use" of the frame must not make the
    // portal silently unusable. Teleport and modify permissions are checked by the screens.
    @EventHandler(priority = EventPriority.HIGH)
    fun onPortalInteracted(e: PlayerInteractEvent) {
        if (e.hand != EquipmentSlot.HAND) return
        val clicked = e.clickedBlock
        if (clicked?.type != Material.END_PORTAL_FRAME) return
        val api = TowniaAPI.get() ?: return
        val teleport = findPortal(clicked) ?: return
        e.isCancelled = true
        val town = resolveTown(api, teleport, clicked)
        if (town == null) {
            e.player.sendMessage("${ChatColor.RED}このポータルの町が見つかりません。運営に連絡してください。")
            return
        }
        e.player.openInventory(PortalScreen(town, e.player, plugin, teleport).inv)
    }

    /** The portal at [block], matched by world and block position only. */
    private fun findPortal(block: Block): TownTeleportData? =
        plugin.dataConfig.townTeleports.find {
            it.location.world?.name == block.world.name && it.location.equalsBlockPos(block.location)
        }

    /**
     * The town owning [teleport]. Portals saved under a town ID that Townia no longer knows
     * (for example data written while Towny was in use) are moved to the town that owns the
     * plot now, instead of being ignored without any message.
     */
    private fun resolveTown(api: TowniaAPI, teleport: TownTeleportData, block: Block): Town? {
        api.getTown(teleport.townId).orElse(null)?.let { return it }
        val plotTown = api.getPlot(block.chunk).orElse(null)?.townUuid?.let { api.getTown(it).orElse(null) }
        val oldId = teleport.townId
        if (plotTown?.id == null) {
            plugin.logger.warning("Portal '${teleport.name}' at ${block.world.name} ${block.x},${block.y},${block.z} belongs to unknown town $oldId and its plot has no town")
            return null
        }
        val moved = plugin.dataConfig.townTeleports.filter { it.townId == oldId }
        moved.forEach { it.townId = plotTown.id!! }
        plugin.logger.warning("Moved ${moved.size} portal(s) from unknown town $oldId to ${plotTown.name} (${plotTown.id})")
        plugin.saveAsync()
        return plotTown
    }

    @EventHandler(ignoreCancelled = true)
    fun onPortalBroken(e: BlockBreakEvent) {
        if (e.block.type != Material.END_PORTAL_FRAME) return
        val api = TowniaAPI.get() ?: return
        val teleport = findPortal(e.block) ?: return
        // A registered portal is never broken directly; it is removed from its screen.
        e.isCancelled = true
        val town = resolveTown(api, teleport, e.block) ?: return
        e.player.openInventory(PortalScreen(town, e.player, plugin, teleport).inv)
    }
}
