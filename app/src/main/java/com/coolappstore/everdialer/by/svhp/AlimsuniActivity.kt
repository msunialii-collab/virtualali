package com.coolappstore.everdialer.by.svhp

import android.content.pm.ApplicationInfo
import android.Manifest
import android.os.Bundle
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.coolappstore.everdialer.by.svhp.view.theme.Rivo4Theme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AlimsuniActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Rivo4Theme {
                AlimsuniScreen()
            }
        }
    }
}

@Composable
fun AlimsuniScreen() {
    val context = LocalContext.current
    var status by remember { mutableStateOf("Ready - Virtual Environment") }
    var virtualApps by remember { mutableStateOf(VirtualAppManager.listVirtualApps()) }
    var realApps by remember { mutableStateOf(loadLaunchableApps(context.packageManager)) }
    var gmsInstalled by remember { mutableStateOf(VirtualAppManager.isGmsInstalled()) }
    var pendingAppAction by remember { mutableStateOf<Pair<ApplicationInfo, Boolean>?>(null) }
    var desktopSetupInProgress by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun launchDesktop() {
        if (desktopSetupInProgress) return
        desktopSetupInProgress = true
        status = "Preparing KISS, Orbit Browser, and mpv for the virtual machine"
        scope.launch {
            try {
                val setup = withContext(Dispatchers.IO) {
                    VirtualAppManager.prepareDesktop(context)
                }
                virtualApps = VirtualAppManager.listVirtualApps()
                if (!setup.launcherReady) {
                    status = "Could not install KISS into the virtual environment"
                } else if (!VirtualAppManager.launchVirtualApp(VirtualAppManager.DESKTOP_LAUNCHER_PACKAGE)) {
                    status = "Could not launch KISS. Check logcat for details."
                } else if (setup.failedApps.isEmpty()) {
                    status = "Launching the virtual desktop with Orbit Browser and mpv installed"
                } else {
                    status = "Desktop launched; could not install ${setup.failedApps.joinToString()}. Check logcat."
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.e("AlimsuniActivity", "Unable to prepare the virtual desktop", error)
                status = "Could not prepare the virtual desktop. Check logcat for details."
            } finally {
                desktopSetupInProgress = false
            }
        }
    }

    val desktopPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val cameraGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (cameraGranted) {
            launchDesktop()
        } else {
            status = "Camera permission is needed before launching the virtual desktop"
        }
    }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            status = if (VirtualAppManager.installApkIntoVirtual(context, uri)) {
                virtualApps = VirtualAppManager.listVirtualApps()
                "APK installed in the virtual environment"
            } else {
                "APK install failed - check logcat"
            }
        }
    }

    LaunchedEffect(Unit) {
        realApps = realApps.filter { it.packageName != context.packageName }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Alimsuni", style = MaterialTheme.typography.headlineMedium)
        Text("Virtual Environment (NewBlackbox)")
        HorizontalDivider()

        Button(
            onClick = {
                val missingPermissions = VirtualAppManager.desktopRuntimePermissions()
                    .filter { permission ->
                        ContextCompat.checkSelfPermission(context, permission) !=
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                    }
                if (missingPermissions.isEmpty()) {
                    launchDesktop()
                } else {
                    desktopPermissionLauncher.launch(missingPermissions.toTypedArray())
                }
            },
            enabled = !desktopSetupInProgress,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (desktopSetupInProgress) "Preparing Virtual Desktop..." else "Launch Virtual Desktop")
        }

        Button(
            onClick = {
                context.startActivity(android.content.Intent(context, VmSettingsActivity::class.java))
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Virtual Settings")
        }

        Button(
            onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive")) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Install APK in virtual space")
        }

        Button(
            onClick = {
                val success = if (gmsInstalled) {
                    VirtualAppManager.uninstallGms().also { gmsInstalled = false }
                } else {
                    VirtualAppManager.installGms().also { gmsInstalled = it }
                }
                if (success) {
                    virtualApps = VirtualAppManager.listVirtualApps()
                }
                status = if (success) {
                    if (gmsInstalled) "GMS environment enabled" else "GMS environment removed"
                } else {
                    "GMS environment operation failed"
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (gmsInstalled) "Disable GMS in virtual space" else "Enable GMS in virtual space")
        }

        Text("Host apps available to clone (${realApps.size})", style = MaterialTheme.typography.titleMedium)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 128.dp),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(realApps, key = { it.packageName }) { app ->
                val label = app.loadLabel(context.packageManager).toString()
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AppIcon(app, label)
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2,
                            minLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Button(
                            onClick = {
                                status = if (VirtualAppManager.cloneExistingApp(app.packageName)) {
                                    virtualApps = VirtualAppManager.listVirtualApps()
                                    "$label cloned successfully"
                                } else {
                                    "Failed to clone $label"
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Clone")
                        }
                    }
                }
            }
        }

        Text("Apps in virtual environment: ${virtualApps.size}", style = MaterialTheme.typography.titleMedium)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 128.dp),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(virtualApps, key = { it.packageName }) { app ->
                val label = app.loadLabel(context.packageManager).toString()
                var menuExpanded by remember(app.packageName) { mutableStateOf(false) }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            AppIcon(
                                app,
                                label,
                                modifier = Modifier.align(Alignment.Center)
                            )
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(36.dp)
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = "App options")
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Clear data") },
                                    onClick = {
                                        menuExpanded = false
                                        pendingAppAction = app to true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Uninstall") },
                                    onClick = {
                                        menuExpanded = false
                                        pendingAppAction = app to false
                                    }
                                )
                            }
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2,
                            minLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Button(
                            onClick = {
                                status = if (VirtualAppManager.launchVirtualApp(app.packageName)) {
                                    "Launching $label"
                                } else {
                                    "Failed to launch $label"
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Open")
                        }
                    }
                }
            }
        }
        Text(status)
    }

    pendingAppAction?.let { (app, clearData) ->
        val label = app.loadLabel(context.packageManager).toString()
        AlertDialog(
            onDismissRequest = { pendingAppAction = null },
            title = { Text(if (clearData) "Clear app data?" else "Uninstall app?") },
            text = {
                Text(
                    if (clearData) "This removes $label's data from the virtual environment."
                    else "This removes $label from the virtual environment."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val succeeded = if (clearData) {
                            VirtualAppManager.clearVirtualAppData(app.packageName)
                        } else {
                            VirtualAppManager.uninstallFromVirtual(app.packageName)
                        }
                        if (!clearData && succeeded) {
                            virtualApps = VirtualAppManager.listVirtualApps()
                        }
                        status = if (succeeded) {
                            if (clearData) "Cleared data for $label" else "Uninstalled $label"
                        } else {
                            if (clearData) "Could not clear data for $label" else "Could not uninstall $label"
                        }
                        pendingAppAction = null
                    }
                ) {
                    Text(if (clearData) "Clear" else "Uninstall")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAppAction = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AppIcon(
    app: ApplicationInfo,
    label: String,
    modifier: Modifier = Modifier.size(56.dp)
) {
    val context = LocalContext.current
    AndroidView(
        factory = { viewContext ->
            ImageView(viewContext).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
        },
        update = { imageView ->
            imageView.setImageDrawable(app.loadIcon(context.packageManager))
            imageView.contentDescription = label
        },
        modifier = modifier
    )
}

@Suppress("DEPRECATION")
private fun loadLaunchableApps(packageManager: android.content.pm.PackageManager): List<ApplicationInfo> =
    packageManager.getInstalledApplications(0)
        .filter { app ->
            packageManager.getLaunchIntentForPackage(app.packageName) != null
        }
