package com.roni.mintlink

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.roni.mintlink.net.ConnectionState
import com.roni.mintlink.ui.AppController
import com.roni.mintlink.ui.GuidePanel
import com.roni.mintlink.ui.HomeScreen
import com.roni.mintlink.ui.MintLinkTheme
import com.roni.mintlink.ui.RemoteScreen
import com.roni.mintlink.ui.SettingsPanel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MintLinkRoot() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MintLinkRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember { AppController(context.applicationContext, scope) }
    val state by controller.connectionState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var homeSheet by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(controller.notice) {
        controller.notice?.let { message ->
            snackbarHostState.showSnackbar(message)
            controller.notice = null
        }
    }

    MintLinkTheme(themeMode = controller.themeMode) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        shape = RoundedCornerShape(16.dp),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                if (state is ConnectionState.Connected) {
                    RemoteScreen(controller)
                } else {
                    HomeScreen(
                        controller = controller,
                        onOpenSettings = { homeSheet = "settings" },
                        onOpenGuide = { homeSheet = "guide" },
                    )
                }
            }
        }

        homeSheet?.let { sheet ->
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { homeSheet = null },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            ) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                ) {
                    when (sheet) {
                        "settings" -> SettingsPanel(controller)
                        else -> GuidePanel(controller)
                    }
                }
            }
        }
    }
}
