package com.coolappstore.everdialer.by.svhp

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.Manifest
import android.os.Build
import android.util.Log
import android.graphics.drawable.Drawable
import java.io.File
import java.util.Locale
import top.niunaijun.blackbox.BlackBoxCore

object VirtualAppManager {
    const val DEFAULT_USER_ID = 0
    const val DESKTOP_LAUNCHER_PACKAGE = "fr.neamar.kiss"
    const val BROWSER_PACKAGE = "com.orbit.browser"
    const val MEDIA_PLAYER_PACKAGE = "is.xyz.mpv"
    private const val DESKTOP_LAUNCHER_ASSET = "vm_apps/KISS-v3.30.4.apk"
    private const val BROWSER_ASSET = "vm_apps/orbit-3-universal.apk"
    private const val MEDIA_PLAYER_ARM64_ASSET = "vm_apps/app-default-arm64-v8a-release.apk"
    private const val MEDIA_PLAYER_ARMV7_ASSET = "vm_apps/app-default-armeabi-v7a-release.apk"

    data class DesktopSetupResult(
        val launcherReady: Boolean,
        val failedApps: List<String>
    )

    data class VirtualAppEntry(
        val packageName: String,
        val label: String,
        val icon: Drawable?
    )

    fun desktopRuntimePermissions(): Array<String> {
        val permissions = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions += listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            permissions += Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return permissions.toTypedArray()
    }

    fun cloneExistingApp(packageName: String): Boolean = try {
        BlackBoxCore.get().installPackageAsUser(packageName, DEFAULT_USER_ID).success
    } catch (error: Throwable) {
        error.printStackTrace()
        false
    }

    fun installApkIntoVirtual(context: Context, uri: Uri): Boolean = try {
        val result = BlackBoxCore.get().installPackageAsUser(uri, DEFAULT_USER_ID)
        result.success
    } catch (error: Throwable) {
        error.printStackTrace()
        false
    }

    fun launchVirtualApp(packageName: String): Boolean = try {
        BlackBoxCore.get().launchApk(packageName, DEFAULT_USER_ID)
    } catch (error: Throwable) {
        error.printStackTrace()
        false
    }

    @Suppress("DEPRECATION")
    fun prepareDesktop(context: Context): DesktopSetupResult {
        val launcherReady = try {
            val core = BlackBoxCore.get()
            core.isInstalled(DESKTOP_LAUNCHER_PACKAGE, DEFAULT_USER_ID) ||
                installBundledApk(context, DESKTOP_LAUNCHER_PACKAGE, DESKTOP_LAUNCHER_ASSET) ||
                run {
                    val hostHasLauncher = try {
                        context.packageManager.getApplicationInfo(DESKTOP_LAUNCHER_PACKAGE, 0)
                        true
                    } catch (_: PackageManager.NameNotFoundException) {
                        false
                    }
                    hostHasLauncher &&
                        core.installPackageAsUser(DESKTOP_LAUNCHER_PACKAGE, DEFAULT_USER_ID).success
                }
        } catch (error: Throwable) {
            Log.e(TAG, "Unable to install the virtual desktop launcher", error)
            false
        }
        if (!launcherReady) return DesktopSetupResult(false, listOf("KISS launcher"))

        val failedApps = mutableListOf<String>()
        if (!ensureBundledApp(context, BROWSER_PACKAGE, BROWSER_ASSET)) {
            failedApps += "Orbit Browser"
        }
        val mediaPlayerAsset = when {
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" } -> MEDIA_PLAYER_ARM64_ASSET
            Build.SUPPORTED_ABIS.any { it == "armeabi-v7a" } -> MEDIA_PLAYER_ARMV7_ASSET
            else -> null
        }
        if (mediaPlayerAsset == null ||
            !ensureBundledApp(context, MEDIA_PLAYER_PACKAGE, mediaPlayerAsset)
        ) {
            failedApps += "mpv media player"
        }
        return DesktopSetupResult(true, failedApps)
    }

    private fun ensureBundledApp(context: Context, packageName: String, assetName: String): Boolean =
        try {
            val core = BlackBoxCore.get()
            core.isInstalled(packageName, DEFAULT_USER_ID) ||
                installBundledApk(context, packageName, assetName)
        } catch (error: Throwable) {
            Log.e(TAG, "Unable to install virtual app $packageName", error)
            false
        }

    private fun installBundledApk(context: Context, packageName: String, assetName: String): Boolean {
        var apkFile: File? = null
        return try {
            val apk = File.createTempFile("vm-app-", ".apk", context.cacheDir)
            apkFile = apk
            context.assets.open(assetName).use { input ->
                apk.outputStream().use { output -> input.copyTo(output) }
            }
            val result = BlackBoxCore.get().installPackageAsUser(apk, DEFAULT_USER_ID)
            if (!result.success) {
                Log.e(TAG, "Bcore rejected bundled app $packageName from $assetName")
            }
            result.success
        } catch (error: Exception) {
            Log.e(TAG, "Unable to install bundled app $packageName from $assetName", error)
            false
        } finally {
            apkFile?.delete()
        }
    }

    @Suppress("DEPRECATION")
    fun listVirtualApps(context: Context): List<VirtualAppEntry> {
        val core = BlackBoxCore.get()
        val packageManager = context.packageManager
        return (core.getInstalledApplications(0, DEFAULT_USER_ID) ?: emptyList())
            .asSequence()
            .filter { app ->
                if (app.packageName == core.hostPackageName) {
                    false
                } else {
                    runCatching {
                        BlackBoxCore.getBPackageManager()
                            .getLaunchIntentForPackage(app.packageName, DEFAULT_USER_ID) != null
                    }.onFailure { error ->
                        Log.w(TAG, "Unable to check launch activity for ${app.packageName}", error)
                    }.getOrDefault(false)
                }
            }
            .map { app ->
                val archivedApp = runCatching {
                    packageManager.getPackageArchiveInfo(app.sourceDir, 0)?.applicationInfo
                }.onFailure { error ->
                    Log.w(TAG, "Unable to read virtual app metadata for ${app.packageName}", error)
                }.getOrNull()?.apply {
                    sourceDir = app.sourceDir
                    publicSourceDir = app.sourceDir
                }
                val label = runCatching {
                    archivedApp?.loadLabel(packageManager)?.toString()
                }.onFailure { error ->
                    Log.w(TAG, "Unable to read virtual app label for ${app.packageName}", error)
                }.getOrNull()?.takeIf(String::isNotBlank) ?: app.packageName
                val icon = runCatching {
                    archivedApp?.loadIcon(packageManager)
                }.onFailure { error ->
                    Log.w(TAG, "Unable to read virtual app icon for ${app.packageName}", error)
                }.getOrNull()
                VirtualAppEntry(app.packageName, label, icon)
            }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
            .toList()
    }

    fun uninstallFromVirtual(packageName: String): Boolean = try {
        BlackBoxCore.get().uninstallPackageAsUser(packageName, DEFAULT_USER_ID)
        true
    } catch (error: Throwable) {
        error.printStackTrace()
        false
    }

    fun clearVirtualAppData(packageName: String): Boolean = try {
        BlackBoxCore.get().clearPackage(packageName, DEFAULT_USER_ID)
        true
    } catch (error: Throwable) {
        Log.e("VirtualAppManager", "Unable to clear virtual app data for $packageName", error)
        false
    }

    fun installGms(): Boolean = try {
        BlackBoxCore.get().installGms(DEFAULT_USER_ID).success
    } catch (error: Throwable) {
        error.printStackTrace()
        false
    }

    fun uninstallGms(): Boolean = try {
        BlackBoxCore.get().uninstallGms(DEFAULT_USER_ID)
    } catch (error: Throwable) {
        error.printStackTrace()
        false
    }

    fun isGmsInstalled(): Boolean = try {
        BlackBoxCore.get().isInstallGms(DEFAULT_USER_ID)
    } catch (_: Throwable) {
        false
    }

    private const val TAG = "VirtualAppManager"
}
