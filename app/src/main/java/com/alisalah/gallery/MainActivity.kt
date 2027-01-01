package com.alisalah.gallery

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.alisalah.gallery.ui.GalleryScreen
import com.alisalah.gallery.ui.GalleryViewModel
import com.alisalah.gallery.ui.theme.AliSalahGalleryTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AliSalahGalleryTheme {
                val context = LocalContext.current
                val viewModel: GalleryViewModel = viewModel()
                var access by remember { mutableStateOf(checkMediaAccess(context)) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    access = checkMediaAccess(context)
                    if (access != MediaAccess.NONE) viewModel.refresh(force = true)
                }

                val settingsLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) {
                    access = checkMediaAccess(context)
                    if (access != MediaAccess.NONE) viewModel.refresh(force = true)
                }

                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                    access = checkMediaAccess(context)
                    if (access != MediaAccess.NONE) viewModel.refresh(force = false)
                }

                GalleryScreen(
                    viewModel = viewModel,
                    hasAccess = access,
                    onRequestPermission = {
                        permissionLauncher.launch(requiredMediaPermissions())
                    },
                    onOpenSettings = {
                        runCatching {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            ).apply {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                            }
                            settingsLauncher.launch(intent)
                        }
                    },
                    onExit = { finish() }
                )
            }
        }
    }
}
