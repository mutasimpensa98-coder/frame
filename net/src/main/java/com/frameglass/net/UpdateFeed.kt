package com.frameglass.net

import java.io.File
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/*
 * The update check (owner request of 2026-11-29): Frame's releases on GitHub, read with no account and no key. A call
 * sends a plain User-Agent and nothing about the phone or the library. Every call fails softly, as in NetApi.kt.
 * The rules that pick a version and an asset are pure, in [ReleaseRules], so they are tested without a network.
 */

/** The public repository the owner publishes Frame's releases on. */
const val UPDATE_REPO = "mutasimpensa98-coder/frame"

/** Every release, for the "All versions on GitHub" link. It opens in the browser; the app never loads it. */
const val RELEASES_PAGE = "https://github.com/$UPDATE_REPO/releases"

private const val API_ROOT = "https://api.github.com/repos/$UPDATE_REPO/releases"
private const val USER_AGENT = "Frame-Android"
private const val GITHUB_JSON = "application/vnd.github+json"
private const val LABEL = "updates"

/** No release of Frame comes near this. A body over it is refused before it fills the cache. */
const val MAX_APK_BYTES = 300L * 1024 * 1024

/** One published version of Frame. [versionCode] is N of the tag v1.0.N, and the build's versionCode. */
data class AppRelease(
    val versionCode: Int,
    val tag: String,
    /** The APK of the release, or null when it has none: then it can be read about but not installed. */
    val apkUrl: String?,
    /** The size GitHub reports for the APK, or 0 when unknown. */
    val apkBytes: Long,
    /** ISO 8601, as GitHub writes it, such as 2026-11-29T10:15:00Z. */
    val publishedAt: String?,
    /** The release notes, in Markdown. */
    val notes: String,
)

/** Implemented by the client [Net.updates] returns. */
interface UpdateClient {
    /** The newest release that is neither a draft nor a pre-release. */
    suspend fun latest(): NetResult<AppRelease>

    /** The release of one tag, such as the one installed now, for its notes. */
    suspend fun release(tag: String): NetResult<AppRelease>

    /** Saves the APK of [release] to [target]. A cancelled download leaves nothing behind. */
    suspend fun download(release: AppRelease, target: File, progress: (Long) -> Unit): NetResult<Unit>
}

@Serializable
internal data class GithubAsset(
    val name: String = "",
    val size: Long = 0,
    @SerialName("browser_download_url") val url: String? = null,
)

@Serializable
internal data class GithubRelease(
    @SerialName("tag_name") val tag: String? = null,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at") val publishedAt: String? = null,
    val assets: List<GithubAsset> = emptyList(),
)

/** Pure rules for reading a release. */
object ReleaseRules {
    /** The last of three dot-separated numbers: N of v1.0.N, 1.0.N or "Frame 1.0.N". */
    private val VERSION = Regex("""(\d+)\.(\d+)\.(\d+)""")

    /**
     * The versionCode a tag or a title names, or null when it names none. A build's versionName is
     * "<versionName>.<versionCode>", so the third number is the code whatever the first two are. Of several, the last
     * one counts, as in "Frame 1.0 build 1.0.124".
     */
    fun versionCodeOf(text: String?): Int? {
        if (text.isNullOrBlank()) return null
        val code = VERSION.findAll(text).lastOrNull()?.groupValues?.get(3) ?: return null
        return code.toIntOrNull()?.takeIf { it > 0 }
    }

    /**
     * The APK among [assets]: the one whose name holds the release's version, or else the only APK. Two APKs with no
     * version in their name are ambiguous, and none is picked.
     */
    internal fun apkOf(assets: List<GithubAsset>, versionCode: Int): GithubAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) && !it.url.isNullOrBlank() }
        return apks.firstOrNull { versionCodeOf(it.name) == versionCode } ?: apks.singleOrNull()
    }

    /** A release from GitHub's JSON, or null for a draft, a pre-release or one whose version cannot be read. */
    internal fun toRelease(raw: GithubRelease): AppRelease? {
        if (raw.draft || raw.prerelease) return null
        val tag = raw.tag?.trim().orEmpty()
        val code = versionCodeOf(tag) ?: versionCodeOf(raw.name) ?: return null
        val apk = apkOf(raw.assets, code)
        return AppRelease(
            versionCode = code,
            tag = tag,
            apkUrl = apk?.url,
            apkBytes = apk?.size?.coerceAtLeast(0) ?: 0,
            publishedAt = raw.publishedAt,
            notes = raw.body.orEmpty().replace("\r\n", "\n"),
        )
    }

    /** Parses one release object as GitHub's API returns it. */
    fun parse(json: String): AppRelease? = try {
        toRelease(NetJson.decodeFromString(GithubRelease.serializer(), json))
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal class GithubUpdateClient(private val http: Http, private val apiRoot: String = API_ROOT) : UpdateClient {
    override suspend fun latest(): NetResult<AppRelease> = softly { read("$apiRoot/latest") }

    override suspend fun release(tag: String): NetResult<AppRelease> = softly {
        val url = "$apiRoot/tags".toHttpUrl().newBuilder().addPathSegment(tag).build().toString()
        read(url)
    }

    override suspend fun download(release: AppRelease, target: File, progress: (Long) -> Unit): NetResult<Unit> = softly {
        val url = release.apkUrl?.toHttpUrlOrNull() ?: return@softly NetResult.Failure(NetResult.Reason.NOT_FOUND, LABEL)
        val cap = if (release.apkBytes > 0) release.apkBytes else MAX_APK_BYTES
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).tag(UpdateCall::class.java, UpdateCall).build()
        http.download(request, target, LABEL, maxBytes = cap, progress = progress)
    }

    private suspend fun read(url: String): NetResult<AppRelease> {
        val request = Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", GITHUB_JSON)
            .tag(UpdateCall::class.java, UpdateCall)
            .build()
        return when (val reply = http.fetch(request, LABEL)) {
            is NetResult.Failure -> reply
            is NetResult.Ok -> when (val code = reply.value.code) {
                in 200..299 -> ReleaseRules.parse(reply.value.body)?.let { NetResult.Ok(it) }
                    ?: NetResult.Failure(NetResult.Reason.BAD_RESPONSE, LABEL)
                // GitHub answers an anonymous caller over its hourly allowance with 403, or with 429.
                403, 429 -> NetResult.Failure(NetResult.Reason.RATE_LIMIT, LABEL)
                else -> failureFor(code, LABEL, keyed = false)
            }
        }
    }
}
