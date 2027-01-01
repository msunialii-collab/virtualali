package com.coolappstore.everdialer.by.svhp

import android.content.pm.ApplicationInfo
import android.Manifest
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
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
    var virtualApps by remember { mutableStateOf(emptyList<VirtualAppManager.VirtualAppEntry>()) }
    var realApps by remember {
        mutableStateOf(emptyList<VirtualAppManager.VirtualAppEntry>())
    }
    var gmsInstalled by remember { mutableStateOf(false) }
    var appListsLoading by remember { mutableStateOf(true) }
    var pendingAppAction by remember {
        mutableStateOf<Pair<VirtualAppManager.VirtualAppEntry, Boolean>?>(null)
    }
    var desktopSetupInProgress by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    suspend fun refreshVirtualApps() {
        virtualApps = withContext(Dispatchers.IO) {
            VirtualAppManager.listVirtualApps(context)
        }
    }

    fun launchDesktop() {
        if (desktopSetupInProgress) return
        desktopSetupInProgress = true
        status = "Preparing KISS, Orbit Browser, and mpv for the virtual machine"
        scope.launch {
            try {
                val setup = withContext(Dispatchers.IO) {
                    VirtualAppManager.prepareDesktop(context)
                }
                refreshVirtualApps()
                if (!setup.launcherReady) {
                    status = "Could not install KISS into the virtual environment"
                } else if (!withContext(Dispatchers.IO) {
                        VirtualAppManager.launchVirtualApp(VirtualAppManager.DESKTOP_LAUNCHER_PACKAGE)
                    }
                ) {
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

    fun runVirtualOperation(
        progressMessage: String,
        refreshApps: Boolean = true,
        refreshGms: Boolean = false,
        operation: () -> String
    ) {
        if (desktopSetupInProgress) return
        desktopSetupInProgress = true
        status = progressMessage
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val message = operation()
                    val apps = if (refreshApps) VirtualAppManager.listVirtualApps(context) else null
                    val gms = if (refreshGms) VirtualAppManager.isGmsInstalled() else null
                    Triple(message, apps, gms)
                }
                status = result.first
                result.second?.let { virtualApps = it }
                result.third?.let { gmsInstalled = it }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.e("AlimsuniActivity", progressMessage, error)
                status = "Operation failed. Check logcat for details."
            } finally {
                desktopSetupInProgress = false
            }
        }
    }

    fun toggleGms() {
        val wasInstalled = gmsInstalled
        runVirtualOperation(
            if (wasInstalled) "Removing virtual Google services" else "Installing virtual Google services",
            refreshGms = true
        ) {
            val succeeded = if (wasInstalled) {
                VirtualAppManager.uninstallGms()
            } else {
                VirtualAppManager.installGms()
            }
            if (succeeded) {
                if (wasInstalled) "Google services removed" else "Google services enabled"
            } else {
                "Google services operation failed"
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
            runVirtualOperation("Installing APK in the virtual environment") {
                if (VirtualAppManager.installApkIntoVirtual(context, uri)) {
                    "APK installed in the virtual environment"
                } else {
                    "APK install failed - check logcat"
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            val loadedApps = withContext(Dispatchers.IO) {
                Triple(
                    VirtualAppManager.listVirtualApps(context),
                    loadLaunchableApps(context.packageManager)
                        .asSequence()
                        .filter { it.packageName != context.packageName }
                        .map { app ->
                            val label = runCatching {
                                app.loadLabel(context.packageManager).toString()
                            }.onFailure { error ->
                                android.util.Log.w(
                                    "AlimsuniActivity",
                                    "Unable to read host app label for ${app.packageName}",
                                    error
                                )
                            }.getOrNull()?.takeIf(String::isNotBlank) ?: app.packageName
                            val icon = runCatching {
                                app.loadIcon(context.packageManager)
                            }.onFailure { error ->
                                android.util.Log.w(
                                    "AlimsuniActivity",
                                    "Unable to read host app icon for ${app.packageName}",
                                    error
                                )
                            }.getOrNull()
                            VirtualAppManager.VirtualAppEntry(app.packageName, label, icon)
                        }
                        .toList(),
                    VirtualAppManager.isGmsInstalled()
                )
            }
            virtualApps = loadedApps.first
            realApps = loadedApps.second
            gmsInstalled = loadedApps.third
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            android.util.Log.e("AlimsuniActivity", "Unable to load virtual desktop apps", error)
            status = "Could not load virtual apps. Check logcat for details."
        } finally {
            appListsLoading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Virtual Desktop", style = MaterialTheme.typography.headlineMedium)
        Text("Apps shown here are installed and launched inside the virtual environment.")
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Desktop (${virtualApps.size})") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Clone apps") }
            )
        }
        if (selectedTab == 0) {
            if (virtualApps.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (appListsLoading) {
                            "Loading virtual apps..."
                        } else {
                            "No launchable cloned apps yet. Clone an app or install an APK."
                        },
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(virtualApps, key = { it.packageName }) { app ->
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
                                    AppIcon(app.icon, app.label, Modifier.align(Alignment.Center))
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
                                    text = app.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 2,
                                    minLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Button(
                                    onClick = {
                                        runVirtualOperation("Opening ${app.label}", refreshApps = false) {
                                            if (VirtualAppManager.launchVirtualApp(app.packageName)) {
                                                "Opened ${app.label} in the virtual environment"
                                            } else {
                                                "Could not open ${app.label}. Check logcat for details."
                                            }
                                        }
                                    },
                                    enabled = !desktopSetupInProgress,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Open")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Text("Host apps available to clone (${realApps.size})", style = MaterialTheme.typography.titleMedium)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(realApps, key = { it.packageName }) { app ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        tonalElevation = 2.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AppIcon(
                                app.icon,
                                app.label
                            )
                            Text(
                                app.label,
                                maxLines = 2,
                                minLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Button(
                                onClick = {
                                    runVirtualOperation("Cloning ${app.label}") {
                                        if (VirtualAppManager.cloneExistingApp(app.packageName)) {
                                            "${app.label} cloned. It will appear on the virtual desktop."
                                        } else {
                                            "Could not clone ${app.label}. Check logcat for details."
                                        }
                                    }
                                },
                                enabled = !desktopSetupInProgress,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Clone")
                            }
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                modifier = Modifier.weight(1f)
            ) {
                Text(if (desktopSetupInProgress) "Preparing..." else "Launch KISS")
            }
            Button(
                onClick = {
                    apkPicker.launch(arrayOf("application/vnd.android.package-archive"))
                },
                enabled = !desktopSetupInProgress,
                modifier = Modifier.weight(1f)
            ) {
                Text("Install APK")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    context.startActivity(android.content.Intent(context, VmSettingsActivity::class.java))
                },
                enabled = !desktopSetupInProgress,
                modifier = Modifier.weight(1f)
            ) {
                Text("Settings")
            }
            OutlinedButton(
                onClick = {
                    toggleGms()
                },
                enabled = !desktopSetupInProgress,
                modifier = Modifier.weight(1f)
            ) {
                Text(if (gmsInstalled) "Disable GMS" else "Enable GMS")
            }
        }
        HorizontalDivider()
        Text(status, style = MaterialTheme.typography.bodySmall)
    }

    pendingAppAction?.let { (app, clearData) ->
        val label = app.label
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
                        pendingAppAction = null
                        runVirtualOperation(
                            if (clearData) "Clearing $label data" else "Uninstalling $label"
                        ) {
                            val succeeded = if (clearData) {
                                VirtualAppManager.clearVirtualAppData(app.packageName)
                            } else {
                                VirtualAppManager.uninstallFromVirtual(app.packageName)
                            }
                            if (succeeded) {
                                if (clearData) "Cleared data for $label" else "Uninstalled $label"
                            } else {
                                if (clearData) "Could not clear data for $label" else "Could not uninstall $label"
                            }
                        }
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
    icon: android.graphics.drawable.Drawable?,
    label: String,
    modifier: Modifier = Modifier.size(56.dp)
) {
    if (icon == null) {
        Surface(modifier = modifier, shape = MaterialTheme.shapes.medium, tonalElevation = 2.dp) {
            Box(contentAlignment = Alignment.Center) {
                Text(label.firstOrNull()?.uppercase() ?: "?", style = MaterialTheme.typography.titleLarge)
            }
        }
    } else {
        AndroidView(
            factory = { viewContext ->
                ImageView(viewContext).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
            },
            update = { imageView ->
                imageView.setImageDrawable(icon)
                imageView.contentDescription = label
            },
            modifier = modifier
        )
    }
}

@Suppress("DEPRECATION")
private fun loadLaunchableApps(packageManager: android.content.pm.PackageManager): List<ApplicationInfo> =
    packageManager.getInstalledApplications(0)
        .filter { app ->
            packageManager.getLaunchIntentForPackage(app.packageName) != null
        }
