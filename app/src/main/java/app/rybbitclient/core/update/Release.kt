package app.rybbitclient.core.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The part of GitHub's release JSON the updater reads. */
@Serializable
data class GitHubRelease(
    @SerialName("tag_name") val tagName: String,
    val draft: Boolean = false,
    val body: String? = null,
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
data class GitHubAsset(
    val name: String,
    @SerialName("browser_download_url") val url: String,
    val size: Long = 0,
    /** `sha256:<hex>`; absent on assets uploaded before GitHub started computing it. */
    val digest: String? = null,
)

/** A release newer than the running app, with the APK to install. */
data class AppUpdate(
    val version: String,
    val notes: String,
    val apk: GitHubAsset,
)

/** `v1.2.3` or `1.2.3` as numbers, or null for any other shape. */
internal fun parseVersion(text: String): List<Int>? {
    val parts = text.removePrefix("v").split('.').map { it.toIntOrNull() }
    return if (parts.any { it == null }) null else parts.filterNotNull()
}

private fun compareVersions(a: List<Int>, b: List<Int>): Int {
    for (i in 0 until maxOf(a.size, b.size)) {
        val difference = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
        if (difference != 0) return difference
    }
    return 0
}

/**
 * The highest-versioned release above [currentVersion] that ships an APK. Pre-releases count: every `v0.x`
 * build is published as one, so GitHub's `/releases/latest` would never return anything.
 */
fun selectUpdate(releases: List<GitHubRelease>, currentVersion: String): AppUpdate? {
    val current = parseVersion(currentVersion) ?: return null
    return releases.asSequence()
        .filterNot { it.draft }
        .mapNotNull { release ->
            val version = parseVersion(release.tagName) ?: return@mapNotNull null
            val apk = release.assets.firstOrNull { it.name.endsWith(".apk") } ?: return@mapNotNull null
            Triple(version, release, apk)
        }
        .filter { (version) -> compareVersions(version, current) > 0 }
        .maxWithOrNull { a, b -> compareVersions(a.first, b.first) }
        ?.let { (_, release, apk) -> AppUpdate(release.tagName.removePrefix("v"), release.body.orEmpty(), apk) }
}
