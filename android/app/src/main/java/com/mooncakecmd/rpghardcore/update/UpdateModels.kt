package com.mooncakecmd.rpghardcore.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Conteúdo do asset `version.json` anexado a cada release pelo workflow de CI
 * (.github/workflows/release.yml) -- a única fonte de versionCode legível pelo app, pra não
 * depender de parsing frágil de tag/nome de release. */
@Serializable
data class VersionManifest(
    val versionCode: Int,
    val versionName: String,
    val apkAssetName: String
)

@Serializable
data class GithubReleaseAsset(
    val name: String,
    @SerialName("browser_download_url") val browserDownloadUrl: String
)

/** Resposta parcial de GET /repos/{owner}/{repo}/releases/latest -- só os campos que importam
 * (ignoreUnknownKeys=true no Json do UpdateChecker cobre o resto). */
@Serializable
data class GithubRelease(
    @SerialName("html_url") val htmlUrl: String,
    val assets: List<GithubReleaseAsset> = emptyList()
)

/** Já resolvido: versão nova encontrada + URL de download direta do APK. */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkDownloadUrl: String,
    val releaseUrl: String
)
