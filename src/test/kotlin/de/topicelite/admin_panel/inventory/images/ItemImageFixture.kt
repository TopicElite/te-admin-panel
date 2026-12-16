package de.topicelite.admin_panel.inventory.images

import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.gameserver.FileAccessType
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import de.topicelite.admin_panel.settings.SettingKey
import de.topicelite.admin_panel.settings.TestSettings
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path

/**
 * [ItemImages] on real folders below [root]: the panel data folder `panel/`, a live server with local file
 * access (`live/resources`, data folder `live`) as main server, and a test server without file access.
 */
class ItemImageFixture(val root: Path, vararg settings: Pair<SettingKey<*>, String>, domain: String = "https://panel.example.com") {
    val dataDir = PanelDataDir(root.resolve("panel").toString())
    val liveRoot: Path = Files.createDirectories(root.resolve("live/resources"))
    val oxImages: Path = Files.createDirectories(liveRoot.resolve("[ox]/ox_inventory/web/images"))
    val live = GameServer(
        key = "live", name = "Live", kind = GameServerKind.LIVE, primaryServer = true, id = 1,
        fileAccess = FileAccessType.LOCAL, resourcesPath = liveRoot.toString(),
    )
    val test = GameServer(key = "test", name = "Test", id = 2)
    val cache = ItemImageCache()

    private val servers: GameServerService = mock(GameServerService::class.java).also {
        `when`(it.primary()).thenReturn(live)
        `when`(it.find(ServerKey("live"))).thenReturn(live)
        `when`(it.find(ServerKey("test"))).thenReturn(test)
    }

    val images = ItemImages(
        TestSettings.service(*settings),
        dataDir,
        servers,
        GameServerFiles(mock(GameServerConnections::class.java), mock(SshClient::class.java)),
        MainConfig().also { it.domain = domain },
        cache,
    )
}
