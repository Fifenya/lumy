package com.lumy.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat

object Permissions {

    /** Есть ли доступ к /storage/emulated/0/Lumy models/... */
    fun hasFileAccess(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager()
        }
        val r = ContextCompat.checkSelfPermission(
            context, Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        return r == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Открывает системное окно «Доступ ко всем файлам».
     * Пробуем по очереди несколько интентов, т.к. на MIUI/HyperOS
     * первый может не существовать.
     * Возвращает true, если что-то открыли.
     */
    fun openAllFilesSettings(context: Context): Boolean {
        val pkgUri = Uri.parse("package:${context.packageName}")

        val candidates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            listOf(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).setData(pkgUri),
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(pkgUri)
            )
        } else {
            listOf(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(pkgUri)
            )
        }

        for (intent in candidates) {
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            val resolvable = context.packageManager.resolveActivity(intent, 0) != null
            if (!resolvable) continue
            runCatching { context.startActivity(intent) }.onSuccess { return true }
        }
        return false
    }
}