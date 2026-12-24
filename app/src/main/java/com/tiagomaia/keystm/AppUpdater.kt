package com.tiagomaia.keystm

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.webkit.MimeTypeMap
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class AppUpdater(private val activity: Activity) {
    data class UpdateInfo(val versionCode: Long, val versionName: String, val apkUrl: String)

    private var pendingUrl: String? = null
    private var downloading = false

    fun check(onResult: (UpdateInfo?, String?) -> Unit) {
        thread(name = "KEYS-TM-update-check") {
            try {
                val connection = (URL("https://raw.githubusercontent.com/Tiagoimpo/KEYS-TM/main/update/latest.json").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 10000
                    requestMethod = "GET"
                }
                try {
                    if (connection.responseCode !in 200..299) {
                        throw IllegalStateException("Servidor respondeu HTTP ${connection.responseCode}")
                    }
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val info = UpdateInfo(
                        versionCode = json.getLong("versionCode"),
                        versionName = json.getString("versionName"),
                        apkUrl = json.getString("apkUrl")
                    )
                    val installed = if (android.os.Build.VERSION.SDK_INT >= 28) {
                        activity.packageManager.getPackageInfo(activity.packageName, 0).longVersionCode
                    } else {
                        @Suppress("DEPRECATION")
                        activity.packageManager.getPackageInfo(activity.packageName, 0).versionCode.toLong()
                    }
                    activity.runOnUiThread {
                        onResult(if (info.versionCode > installed) info else null, null)
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (error: Exception) {
                activity.runOnUiThread { onResult(null, error.message ?: "Não foi possível consultar atualizações.") }
            }
        }
    }

    fun downloadAndInstall(url: String, onStatus: (String) -> Unit) {
        if (downloading) return
        if (android.os.Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
            pendingUrl = url
            onStatus("Autorize a instalação de aplicativos para o KEYS TM.")
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}"))
            activity.startActivity(intent)
            return
        }
        startDownload(url, onStatus)
    }

    fun resumePendingDownload(onStatus: (String) -> Unit) {
        val url = pendingUrl ?: return
        if (android.os.Build.VERSION.SDK_INT < 26 || activity.packageManager.canRequestPackageInstalls()) {
            pendingUrl = null
            startDownload(url, onStatus)
        }
    }

    private fun startDownload(url: String, onStatus: (String) -> Unit) {
        if (downloading) return
        downloading = true
        thread(name = "KEYS-TM-apk-download") {
            try {
                activity.runOnUiThread { onStatus("Baixando atualização...") }
                val request = DownloadManager.Request(Uri.parse(url))
                    .setTitle("KEYS TM • Atualização")
                    .setDescription("Baixando a nova versão do aplicativo")
                    .setMimeType("application/vnd.android.package-archive")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, "KEYS-TM-update.apk")
                    .setAllowedOverMetered(true)
                    .setAllowedOverRoaming(true)
                val manager = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val id = manager.enqueue(request)
                var finished = false
                while (!finished) {
                    Thread.sleep(700)
                    val query = DownloadManager.Query().setFilterById(id)
                    manager.query(query).use { cursor ->
                        if (!cursor.moveToFirst()) throw IllegalStateException("Download não encontrado.")
                        when (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                            DownloadManager.STATUS_SUCCESSFUL -> finished = true
                            DownloadManager.STATUS_FAILED -> {
                                val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                                throw IllegalStateException("Falha no download (código $reason).")
                            }
                        }
                    }
                }
                val apkUri = manager.getUriForDownloadedFile(id)
                    ?: throw IllegalStateException("Não foi possível localizar o APK baixado.")
                activity.runOnUiThread {
                    downloading = false
                    onStatus("Download concluído. Abrindo instalador do Android...")
                    val install = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(apkUri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    activity.startActivity(install)
                }
            } catch (error: Exception) {
                downloading = false
                activity.runOnUiThread { onStatus("Erro na atualização: ${error.message ?: "tente novamente"}.") }
            }
        }
    }
}
