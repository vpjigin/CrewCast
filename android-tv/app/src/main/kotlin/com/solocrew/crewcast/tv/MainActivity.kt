package com.solocrew.crewcast.tv

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solocrew.crewcast.tv.discovery.DiscoveryClient
import com.solocrew.crewcast.tv.net.Computer
import com.solocrew.crewcast.tv.net.networkName
import com.solocrew.crewcast.tv.player.PlayerScreen
import com.solocrew.crewcast.tv.ui.AddressScreen
import com.solocrew.crewcast.tv.ui.BrowseScreen
import com.solocrew.crewcast.tv.ui.CrewcastTheme
import com.solocrew.crewcast.tv.ui.FindScreen
import com.solocrew.crewcast.tv.ui.Palette

class MainActivity : ComponentActivity() {

    private val app: AppState by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CrewcastTheme {
                Box(Modifier.fillMaxSize().background(Palette.Background)) { CrewcastApp(app) }
            }
        }
    }
}

@Composable
private fun CrewcastApp(app: AppState) {
    val context = LocalContext.current
    BackHandler(enabled = app.canGoBack) { app.back() }

    val screen = app.screen
    key(screen) {
        when (screen) {
            Screen.Find -> {
                val computers by remember { DiscoveryClient(context).computers() }
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val network by remember { networkName(context) }.collectAsStateWithLifecycle(initialValue = null)
                FindScreen(computers, network, onOpen = { app.open(it) }, onEnterAddress = app::enterAddress)
            }

            Screen.EnterAddress -> {
                val saved = remember { context.getSharedPreferences("address", Context.MODE_PRIVATE) }
                AddressScreen(
                    initial = saved.getString("last", null).orEmpty(),
                    onConnect = { host, port ->
                        saved.edit { putString("last", "$host:$port") }
                        app.open(Computer("typed:$host:$port", host, host, port, videoCount = null))
                    },
                )
            }

            is Screen.Browse -> BrowseScreen(
                screen = screen,
                onRetry = { app.reload(screen) },
                onBack = app::back,
                onFolder = { app.open(screen.computer, it) },
                onVideo = { app.play(screen.computer, it) },
            )

            is Screen.Player -> PlayerScreen(
                url = screen.computer.fileUrl(screen.video),
                title = screen.video.title,
                from = screen.computer.name,
                onExit = app::back,
            )
        }
    }
}
