package com.kora.app.data.downloads

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

data class InstalledFileManager(
    val packageName: String,
    val label: String,
    val isKnownFileManager: Boolean = false
)

object FileManagerHelper {

    private val knownFileManagerPackages = listOf(
        "com.cxinventor.file.explorer",   // CX File Explorer / CX Проводник
        "com.lonelycatgames.Xplore",      // X-plore File Manager
        "pl.solidexplorer2",              // Solid Explorer
        "com.mixplorer",                  // MiXplorer
        "com.mixplorer.silver",           // MiXplorer Silver
        "com.ghisler.android.TotalCommander", // Total Commander
        "com.alphainventor.filemanager",  // File Manager +
        "com.estrongs.android.pop",       // ES File Explorer
        "com.google.android.documentsui", // Files (Google)
        "com.android.documentsui"         // System Files
    )

    fun queryInstalledFileManagers(context: Context): List<InstalledFileManager> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, InstalledFileManager>()

        // 1. Check known popular file managers (especially CX Проводник, X-plore, Solid, etc.)
        for (pkg in knownFileManagerPackages) {
            val appInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(pkg, 0)
                }
            }.getOrNull() ?: continue
            val label = appInfo.loadLabel(pm).toString().ifBlank { pkg }
            found[pkg] = InstalledFileManager(pkg, label, isKnownFileManager = true)
        }

        // 2. Also discover any installed app that accepts ACTION_SEND for video/* (e.g. other file managers / NAS tools)
        val sendIntent = Intent(Intent.ACTION_SEND).apply { type = "video/*" }
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(sendIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(sendIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }

        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || found.containsKey(pkg)) continue
            val label = ri.loadLabel(pm).toString().ifBlank { pkg }
            val lower = (pkg + " " + label).lowercase()
            val looksLikeFm = lower.contains("file") || lower.contains("explor") ||
                lower.contains("manager") || lower.contains("commander") ||
                lower.contains("проводник") || lower.contains("файл") ||
                lower.contains("smb") || lower.contains("ftp") || lower.contains("nas") ||
                lower.contains("xplore") || lower.contains("mixplorer")
            if (looksLikeFm) {
                found[pkg] = InstalledFileManager(pkg, label, isKnownFileManager = false)
            }
        }

        return found.values.toList()
    }

    fun getFileProviderUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    /**
     * Sends the downloaded video file to the user's chosen File Manager (e.g. CX Проводник),
     * where they can save/copy it to any local folder or SMB/FTP/NAS network storage.
     */
    fun exportToFileManager(
        context: Context,
        file: File,
        preferredPackage: String,
        onBeforeLaunch: () -> Unit = {}
    ): Boolean {
        if (!file.exists()) {
            Toast.makeText(context, "Файл не найден на диске", Toast.LENGTH_SHORT).show()
            return false
        }
        val uri = runCatching { getFileProviderUri(context, file) }.getOrNull() ?: run {
            Toast.makeText(context, "Не удалось подготовить файл для проводника", Toast.LENGTH_SHORT).show()
            return false
        }

        val mime = when (file.extension.lowercase()) {
            "ts" -> "video/mp2t"
            "mkv" -> "video/x-matroska"
            else -> "video/mp4"
        }

        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            putExtra(Intent.EXTRA_TITLE, file.name)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val pm = context.packageManager
        val grantFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        return runCatching {
            onBeforeLaunch()
            if (preferredPackage.isNotBlank()) {
                val targeted = Intent(baseIntent).apply { setPackage(preferredPackage) }
                val canHandle = pm.resolveActivity(targeted, 0) != null
                if (canHandle) {
                    context.grantUriPermission(preferredPackage, uri, grantFlags)
                    context.startActivity(targeted)
                    return@runCatching true
                }
            }

            // Grant URI permission to all candidate handlers so ChooserActivity & target file manager can read it
            val candidates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(baseIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(baseIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            for (ri in candidates) {
                val pkg = ri.activityInfo?.packageName ?: continue
                runCatching { context.grantUriPermission(pkg, uri, grantFlags) }
            }

            val chooser = Intent.createChooser(baseIntent, "Сохранить файл через проводник").apply {
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrElse {
            Toast.makeText(context, "Не найден совместимый проводник", Toast.LENGTH_SHORT).show()
            false
        }
    }

    /**
     * Opens the chosen file manager app (e.g. CX Проводник) directly so the user can browse downloads or network shares.
     */
    fun openFileManagerApp(
        context: Context,
        preferredPackage: String,
        downloadsDir: File,
        onBeforeLaunch: () -> Unit = {}
    ): Boolean {
        val pm = context.packageManager
        val targetPkg = preferredPackage.ifBlank {
            queryInstalledFileManagers(context).firstOrNull()?.packageName.orEmpty()
        }
        if (targetPkg.isBlank()) {
            Toast.makeText(context, "Установите проводник (например, CX Проводник)", Toast.LENGTH_LONG).show()
            return false
        }
        val launchIntent = pm.getLaunchIntentForPackage(targetPkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false

        return runCatching {
            onBeforeLaunch()
            context.startActivity(launchIntent)
            Toast.makeText(
                context,
                "Папка загрузок: ${downloadsDir.absolutePath}",
                Toast.LENGTH_LONG
            ).show()
            true
        }.getOrDefault(false)
    }
}
