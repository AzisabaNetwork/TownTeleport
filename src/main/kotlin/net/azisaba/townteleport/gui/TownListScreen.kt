package net.azisaba.townteleport.gui

import net.azisaba.townia.api.TowniaAPI
import net.azisaba.townia.data.Town
import net.azisaba.townteleport.TownTeleport
import net.azisaba.townteleport.data.TownTeleportData
import org.bukkit.Bukkit
import org.bukkit.ChatColor
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent

class TownListScreen(
    private val plugin: TownTeleport,
    private val player: Player,
    private val sourceTown: Town,
    private val source: TownTeleportData,
) : AbstractScreen() {
    override val inv = Bukkit.createInventory(this, 54, "テレポートがある町")
    private var page = 0
    private var visibleTowns: List<Town> = emptyList()
    private var hasNextPage = false

    init {
        update()
    }

    private fun update() {
        val api = TowniaAPI.get()
        val towns = if (api == null) emptyList() else {
            plugin.dataConfig.townTeleports.groupBy { it.townId }.mapNotNull { (id, portals) ->
                val town = api.getTown(id).orElse(null) ?: return@mapNotNull null
                town.takeIf { portals.any { it.hasPermissionToTeleport(town, player) } }
            }.sortedWith(compareBy<Town> { it.name }.thenBy { it.id })
        }
        page = page.coerceAtMost((towns.size - 1).coerceAtLeast(0) / 45)
        visibleTowns = towns.drop(page * 45).take(45)
        hasNextPage = towns.size > (page + 1) * 45
        inv.clear()
        visibleTowns.forEachIndexed { slot, town ->
            inv.setItem(slot, createItem(Material.ENDER_PEARL, "${ChatColor.GREEN}${town.name}"))
        }
        if (visibleTowns.isEmpty()) {
            inv.setItem(22, createItem(Material.BARRIER, "${ChatColor.RED}利用できるテレポートがありません"))
        }
        if (page > 0) inv.setItem(45, createItem(Material.ARROW, "${ChatColor.GOLD}前のページ"))
        inv.setItem(49, createItem(Material.ARROW, "${ChatColor.GOLD}元のポータルに戻る"))
        if (hasNextPage) inv.setItem(53, createItem(Material.ARROW, "${ChatColor.GOLD}次のページ"))
    }

    private fun openTown(town: Town, fromList: Boolean) {
        Bukkit.getScheduler().runTask(plugin, Runnable {
            val api = TowniaAPI.get()
            val currentTown = town.id?.let { api?.getTown(it)?.orElse(null) }
            if (currentTown == null || source !in plugin.dataConfig.townTeleports) {
                player.sendMessage("${ChatColor.RED}このテレポートは現在利用できません。")
                player.closeInventory()
                return@Runnable
            }
            player.openInventory(PortalScreen(currentTown, player, plugin, source, if (fromList) this else null).inv)
        })
    }

    object EventListener : Listener {
        @EventHandler
        fun onInventoryClick(event: InventoryClickEvent) {
            val screen = event.view.topInventory.holder as? TownListScreen ?: return
            event.isCancelled = true
            if (event.clickedInventory != screen.inv) return
            when (event.slot) {
                in 0..44 -> screen.visibleTowns.getOrNull(event.slot)?.let { screen.openTown(it, fromList = true) }
                45 -> if (screen.page > 0) {
                    screen.page--
                    screen.update()
                }
                49 -> screen.openTown(screen.sourceTown, fromList = false)
                53 -> if (screen.hasNextPage) {
                    screen.page++
                    screen.update()
                }
            }
        }
    }
}
