package barsikbarbosik.midimapper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.foundation.shape.CircleShape
import barsikbarbosik.midimapper.ui.controls.focusOutline
import barsikbarbosik.midimapper.ui.theme.MidiMapperTheme
import android.graphics.Color as AndroidColor

/** Disabled icons on the teal top bar. */
private val DisabledOnBar = Color.White.copy(alpha = 0.38f)

class MainActivity : ComponentActivity() {
    private val viewModel by lazy { MidiViewModel.get(this) }

    override fun onDestroy() {
        super.onDestroy()
        // Without autoconnect nothing keeps the process alive: keep the old behaviour of closing the MIDI ports.
        if (isFinishing && !viewModel.autoConnect.value) viewModel.shutdown()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (viewModel.autoConnect.value) MidiService.start(this) // e.g. after an app update
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(
                AndroidColor.TRANSPARENT
            )
        )

        setContent {
            MidiMapperTheme(darkTheme = false, dynamicColor = false) { // always light: the box is in system night mode
                val navController = rememberNavController()
                val currentBackStackEntry by navController.currentBackStackEntryAsState()
                val midiConfig by viewModel.midiConfig.collectAsState()

                val route = currentBackStackEntry?.destination?.route
                val pageCount = midiConfig.pages.size
                val isPage = route?.startsWith("page/") == true
                val pageIndex = if (isPage) currentBackStackEntry?.arguments?.getInt("pageIndex") else null

                val title = when {
                    pageIndex != null -> midiConfig.pages.getOrNull(pageIndex)?.name
                    route != null -> route.replaceFirstChar { it.uppercase() }
                    else -> ""
                } ?: ""

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    topBar = {
                        TopAppBar(
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { navController.navigate("main") }, modifier = Modifier.focusOutline(CircleShape, color = Color.White, width = 3.dp)) {
                                        Icon(Icons.Filled.Home, "Home", tint = Color.White)
                                    }
                                    Text(
                                        text = title,
                                        modifier = Modifier.weight(1f),
                                        color = Color.White,
                                        textAlign = TextAlign.Center
                                    )
                                    IconButton(
                                        modifier = Modifier.focusOutline(CircleShape, color = Color.White, width = 3.dp),
                                        onClick = {
                                            when {
                                                pageIndex != null && pageIndex > 0 -> navController.navigate("page/${pageIndex - 1}")
                                                pageIndex == 0 -> navController.navigate("main")
                                            }
                                        },
                                        enabled = pageIndex != null
                                    ) {
                                        Icon(
                                            Icons.Filled.ArrowBack, "Back",
                                            tint = if (pageIndex != null) Color.White else DisabledOnBar
                                        )
                                    }
                                    IconButton(
                                        modifier = Modifier.focusOutline(CircleShape, color = Color.White, width = 3.dp),
                                        onClick = {
                                            when {
                                                pageIndex != null && pageIndex < pageCount - 1 -> navController.navigate(
                                                    "page/${pageIndex + 1}"
                                                )

                                                pageIndex == null && route == "main" && pageCount > 0 -> navController.navigate(
                                                    "page/0"
                                                )
                                            }
                                        },
                                        enabled = (pageIndex != null && pageIndex < pageCount - 1) || (pageIndex == null && route == "main" && pageCount > 0)
                                    ) {
                                        Icon(
                                            Icons.Filled.ArrowForward,
                                            "Forward",
                                            tint = if ((pageIndex != null && pageIndex < pageCount - 1) || (pageIndex == null && route == "main" && pageCount > 0)) Color.White else DisabledOnBar
                                        )
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                ) { innerPadding ->
                    AppNavigation(
                        modifier = Modifier.padding(innerPadding),
                        midiViewModel = viewModel,
                        navController = navController
                    )
                }
            }
        }
    }
}
