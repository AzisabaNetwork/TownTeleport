package net.azisaba.townteleport

import net.azisaba.townteleport.config.ConfigFile
import net.azisaba.townteleport.config.DataConfig
import net.azisaba.townteleport.gui.AbstractScreen
import net.azisaba.townteleport.gui.PortalDeleteConfirmScreen
import net.azisaba.townteleport.gui.PortalScreen
import net.azisaba.townteleport.gui.PortalSettingsScreen
import net.azisaba.townteleport.gui.PortalTeleportPermissionScreen
import net.azisaba.townteleport.gui.TownListScreen
import net.azisaba.townteleport.listener.NoPortalListener
import net.azisaba.townteleport.listener.PlayerListener
import net.azisaba.townteleport.listener.PortalListener
import net.azisaba.townteleport.task.ShowHologramTask
import net.azisaba.townteleport.util.Holograms
import net.azisaba.townteleport.util.ItemUtil
import net.azisaba.townteleport.util.PlayerUtil
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ShapedRecipe
import org.bukkit.plugin.java.JavaPlugin
import java.io.File

class TownTeleport : JavaPlugin() {
    lateinit var dataConfig: DataConfig
    private val portalRecipeKey get() = NamespacedKey(this, "teleporter")

    override fun onEnable() {
        PlayerUtil.plugin = this

        if (Bukkit.getPluginManager().getPlugin("Townia") == null) {
            logger.warning("Townia isn't installed. Registering listener that prevents placing of end portal frame")
            Bukkit.getPluginManager().registerEvents(NoPortalListener, this)
            return
        }

        dataConfig = DataConfig(ConfigFile.load(File(dataFolder, "data.yml")))
        logPortalSummary()

        val portalRecipe = ShapedRecipe(portalRecipeKey, ItemUtil.createPortalItem(this))
            .shape("EEE", "EEE", "EEE")
            .setIngredient('E', Material.EMERALD_BLOCK)
        Bukkit.addRecipe(portalRecipe)

        Bukkit.getPluginCommand("townteleport")?.let {
            it.setExecutor { sender, _, _, _ ->
                if (sender is Player) {
                    sender.inventory.addItem(ItemUtil.createPortalItem(this))
                }
                true
            }
        }

        Bukkit.getPluginManager().registerEvents(PortalListener(this), this)
        Bukkit.getPluginManager().registerEvents(PlayerListener, this)
        Bukkit.getPluginManager().registerEvents(AbstractScreen.EventListener, this)
        Bukkit.getPluginManager().registerEvents(PortalScreen.EventListener, this)
        Bukkit.getPluginManager().registerEvents(PortalDeleteConfirmScreen.EventListener, this)
        Bukkit.getPluginManager().registerEvents(PortalSettingsScreen.EventListener, this)
        Bukkit.getPluginManager().registerEvents(PortalTeleportPermissionScreen.EventListener, this)

        Bukkit.getPluginManager().registerEvents(TownListScreen.EventListener, this)

        ShowHologramTask(this).runTaskTimer(this, 60, 60)
    }

    override fun onDisable() {
        if (Bukkit.getPluginManager().getPlugin("Townia") == null) {
            return // do nothing
        }

        Bukkit.removeRecipe(portalRecipeKey)

        Bukkit.getOnlinePlayers().forEach { player ->
            Holograms.hideAll(player)
        }

        save()
    }

    /** Makes portals that cannot be resolved visible in the console instead of failing silently on click. */
    private fun logPortalSummary() {
        val api = net.azisaba.townia.api.TowniaAPI.get()
        val portals = dataConfig.townTeleports
        logger.info("Loaded ${portals.size} portal(s)")
        if (api == null) {
            logger.warning("Townia API is not available; portals cannot be used")
            return
        }
        portals.groupBy { it.townId }
            .filterKeys { api.getTown(it).isEmpty }
            .forEach { (townId, list) ->
                logger.warning("${list.size} portal(s) belong to town $townId, which Townia does not know: ${list.joinToString { it.name }}")
            }
    }

    private fun save() {
        dataConfig.save()
        ConfigFile.save(File(dataFolder, "data.yml"), dataConfig.config)
    }

    fun saveAsync() {
        dataConfig.save()
        Bukkit.getScheduler().runTaskAsynchronously(this, Runnable {
            ConfigFile.save(File(dataFolder, "data.yml"), dataConfig.config)
        })
    }
}
