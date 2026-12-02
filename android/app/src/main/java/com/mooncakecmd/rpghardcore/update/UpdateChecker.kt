package com.mooncakecmd.rpghardcore.update

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private const val REPO_OWNER = "Mooncake-cmd"
private const val REPO_NAME = "SPP"

/** Checa se existe uma versão mais nova publicada em GitHub Releases. Repo público -- sem
 * autenticação, sujeito ao rate limit de 60 req/h por IP (folgado pro uso de uma pessoa só). */
class UpdateChecker {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkForUpdate(currentVersionCode: Int): UpdateInfo? = withContext(Dispatchers.IO) {
        val release = json.decodeFromString<GithubRelease>(
            fetch("https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest")
        )

        val manifestAsset = release.assets.find { it.name == "version.json" } ?: return@withContext null
        val manifest = json.decodeFromString<VersionManifest>(fetch(manifestAsset.browserDownloadUrl))

        if (manifest.versionCode <= currentVersionCode) return@withContext null

        val apkAsset = release.assets.find { it.name == manifest.apkAssetName } ?: return@withContext null

        UpdateInfo(
            versionCode = manifest.versionCode,
            versionName = manifest.versionName,
            apkDownloadUrl = apkAsset.browserDownloadUrl,
            releaseUrl = release.htmlUrl
        )
    }

    private fun fetch(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            // api.github.com devolve 403 pra requisições sem User-Agent -- não remover.
            setRequestProperty("User-Agent", "RpgHardcoreAndroid-UpdateChecker")
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
