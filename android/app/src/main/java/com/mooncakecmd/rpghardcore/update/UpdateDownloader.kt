package com.mooncakecmd.rpghardcore.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class UpdateDownloader(private val context: Context) {

    suspend fun download(url: String, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.getExternalFilesDir(null), "updates").apply { mkdirs() }
        val destino = File(dir, "update.apk")

        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            // browser_download_url do GitHub redireciona (302) pro CDN de assets -- obrigatório.
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        try {
            val total = connection.contentLengthLong
            var lido = 0L
            connection.inputStream.use { input ->
                FileOutputStream(destino).use { output ->
                    val buffer = ByteArray(8 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n == -1) break
                        output.write(buffer, 0, n)
                        lido += n
                        if (total > 0) onProgress(lido.toFloat() / total)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        destino
    }

    fun canInstallUnknownApps(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun intentPermissaoInstalacao(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    fun intentInstalar(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
