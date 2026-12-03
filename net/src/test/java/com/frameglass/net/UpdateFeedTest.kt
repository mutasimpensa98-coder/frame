package com.frameglass.net

import java.io.File
import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val API = "api.github.com/repos/$UPDATE_REPO/releases"
private const val ASSET_PATH = "/$UPDATE_REPO/releases/download/v1.0.130/Frame.1.0.130.apk"
private const val CDN_PATH = "/github-production-release-asset/1/2"

private fun releaseJson(
    tag: String = "v1.0.130",
    name: String = "Frame 1.0.130",
    assets: String = """{"name":"Frame.1.0.130.apk","size":7,"browser_download_url":"https://github.com$ASSET_PATH"}""",
    draft: Boolean = false,
    prerelease: Boolean = false,
) = """{"tag_name":"$tag","name":"$name","draft":$draft,"prerelease":$prerelease,""" +
    """"published_at":"2026-11-29T10:15:00Z","body":"## الجديد\r\n\r\n- **شيء:** تفاصيل","assets":[$assets],""" +
    """"author":{"login":"someone"}}"""

class UpdateFeedTest {
    private val rig = Rig()
    private val updates = GithubUpdateClient(rig.http)
    private val target = File(rig.dir, "Frame-130.apk")

    @After
    fun clean() = rig.clean()

    @Test
    fun theVersionCodeIsTheThirdNumberOfTheTag() {
        assertEquals(122, ReleaseRules.versionCodeOf("v1.0.122"))
        assertEquals(122, ReleaseRules.versionCodeOf("1.0.122"))
        assertEquals(122, ReleaseRules.versionCodeOf("Frame 1.0.122"))
        assertEquals(122, ReleaseRules.versionCodeOf(" V1.0.122 "))
        assertEquals(7, ReleaseRules.versionCodeOf("v2.3.7-fix"))
        assertEquals(124, ReleaseRules.versionCodeOf("Frame 1.0 build 1.0.124"))
    }

    @Test
    fun aTagWithNoVersionGivesNone() {
        for (text in listOf(null, "", "latest", "v1.0", "v1.0.0", "1.0.x")) {
            assertNull(text, ReleaseRules.versionCodeOf(text))
        }
    }

    @Test
    fun aReleaseIsReadWithItsApkDateAndNotes() {
        val release = ReleaseRules.parse(releaseJson())!!
        assertEquals(130, release.versionCode)
        assertEquals("v1.0.130", release.tag)
        assertEquals("https://github.com$ASSET_PATH", release.apkUrl)
        assertEquals(7L, release.apkBytes)
        assertEquals("2026-11-29T10:15:00Z", release.publishedAt)
        assertEquals("## الجديد\n\n- **شيء:** تفاصيل", release.notes)
    }

    @Test
    fun theTitleStandsInForATagWithNoVersion() {
        assertEquals(131, ReleaseRules.parse(releaseJson(tag = "latest-build", name = "Frame 1.0.131"))!!.versionCode)
    }

    @Test
    fun draftsPreReleasesAndUnreadableVersionsAreIgnored() {
        assertNull(ReleaseRules.parse(releaseJson(draft = true)))
        assertNull(ReleaseRules.parse(releaseJson(prerelease = true)))
        assertNull(ReleaseRules.parse(releaseJson(tag = "nightly", name = "Frame")))
        assertNull(ReleaseRules.parse("not json"))
    }

    @Test
    fun theApkIsTheAssetOfTheVersionOrTheOnlyOne() {
        val two = """{"name":"Frame.1.0.129.apk","size":1,"browser_download_url":"https://github.com/a"},""" +
            """{"name":"Frame.1.0.130.apk","size":2,"browser_download_url":"https://github.com/b"}"""
        assertEquals("https://github.com/b", ReleaseRules.parse(releaseJson(assets = two))!!.apkUrl)

        val one = """{"name":"notes.txt","size":1,"browser_download_url":"https://github.com/n"},""" +
            """{"name":"frame.APK","size":2,"browser_download_url":"https://github.com/c"}"""
        assertEquals("https://github.com/c", ReleaseRules.parse(releaseJson(assets = one))!!.apkUrl)

        val ambiguous = """{"name":"a.apk","size":1,"browser_download_url":"https://github.com/a"},""" +
            """{"name":"b.apk","size":2,"browser_download_url":"https://github.com/b"}"""
        val none = ReleaseRules.parse(releaseJson(assets = ambiguous))!!
        assertNull(none.apkUrl)
        assertEquals(0L, none.apkBytes)
    }

    @Test
    fun theCheckSendsOnlyAPlainUserAgentAndNoKey() {
        rig.server.json("$API/latest", releaseJson())
        assertEquals(130, blocking { updates.latest() }.value().versionCode)
        val sent = rig.server.hits("$API/latest").single()
        assertEquals("Frame-Android", sent.header("User-Agent"))
        assertNull(sent.header("Authorization"))
        assertEquals(null, sent.url.query)
    }

    @Test
    fun theInstalledTagIsAskedForByName() {
        rig.server.json("$API/tags/v1.0.122", releaseJson(tag = "v1.0.122", name = "Frame 1.0.122", assets = ""))
        assertEquals(122, blocking { updates.release("v1.0.122") }.value().versionCode)
    }

    @Test
    fun theCheckWorksWhileOnlineFeaturesAndTheServicesAreOff() {
        rig.config.onlineEnabled = false
        rig.config.tmdbEnabled = false
        rig.config.imdbEnabled = false
        rig.server.json("$API/latest", releaseJson())
        assertEquals(130, blocking { updates.latest() }.value().versionCode)
    }

    @Test
    fun aRateLimitIsReportedAsOne() {
        rig.server.on("$API/latest", Reply(403, """{"message":"API rate limit exceeded"}"""))
        val result = blocking { updates.latest() } as NetResult.Failure
        assertEquals(NetResult.Reason.RATE_LIMIT, result.reason)
    }

    @Test
    fun noConnectionFailsSoftly() {
        rig.server.onRequest = { throw IOException("offline") }
        val result = blocking { updates.latest() } as NetResult.Failure
        assertEquals(NetResult.Reason.NETWORK, result.reason)
    }

    @Test
    fun noReleaseYetIsNotFound() {
        val result = blocking { updates.latest() } as NetResult.Failure
        assertEquals(NetResult.Reason.NOT_FOUND, result.reason)
    }

    @Test
    fun theApkFollowsGithubsRedirectAndReportsProgress() {
        rig.config.onlineEnabled = false
        rig.server.on("github.com$ASSET_PATH", Reply(302, headers = mapOf("Location" to "https://release-assets.githubusercontent.com$CDN_PATH")))
        rig.server.on("release-assets.githubusercontent.com$CDN_PATH", Reply(bytes = "payload".toByteArray()))
        val seen = mutableListOf<Long>()
        blocking { updates.download(ReleaseRules.parse(releaseJson())!!, target) { seen += it } }.value()
        assertEquals("payload", target.readText())
        assertEquals(7L, seen.last())
    }

    @Test
    fun anApkLargerThanGithubSaidIsRefused() {
        rig.server.on("github.com$ASSET_PATH", Reply(bytes = "payload and more".toByteArray()))
        val result = blocking { updates.download(ReleaseRules.parse(releaseJson())!!, target) {} }
        assertTrue(result is NetResult.Failure)
        assertFalse(target.exists())
        assertFalse(File(target.path + ".part").exists())
    }

    @Test
    fun anUpdateCallStaysInsideFramesRepository() {
        val outside = "https://github.com/someone/else/releases/download/v1/x.apk"
        val release = AppRelease(130, "v1.0.130", outside, 0, null, "")
        val result = blocking { updates.download(release, target) {} } as NetResult.Failure
        assertEquals(NetResult.Reason.BAD_RESPONSE, result.reason)
        assertTrue(rig.server.requests.isEmpty())
    }

    @Test
    fun anUpdateCallReachesNoOtherHost() {
        val release = AppRelease(130, "v1.0.130", "https://example.com/Frame.apk", 0, null, "")
        blocking { updates.download(release, target) {} }
        assertTrue(rig.server.requests.isEmpty())
    }

    @Test
    fun anUpdateRedirectToAnotherHostStopsBeforeTheHop() {
        rig.server.on("github.com$ASSET_PATH", Reply(302, headers = mapOf("Location" to "https://example.com/x.apk")))
        val result = blocking { updates.download(ReleaseRules.parse(releaseJson())!!, target) {} }
        assertTrue(result is NetResult.Failure)
        assertEquals(1, rig.server.requests.size)
    }

    @Test
    fun anUntaggedCallNeverReachesTheGithubApi() {
        val result = blocking { rig.http.fetch(Request.Builder().url("https://$API/latest").build(), "probe") }
        assertEquals(NetResult.Reason.BAD_RESPONSE, (result as NetResult.Failure).reason)
        assertTrue(rig.server.requests.isEmpty())
        assertFalse("api.github.com" in ALLOWED_HOSTS)
    }

    @Test
    fun anUntaggedCallStillObeysTheOnlineSwitchOnGithub() {
        rig.config.onlineEnabled = false
        val result = blocking { rig.http.fetch(Request.Builder().url("https://github.com$ASSET_PATH").build(), "probe") }
        assertEquals(NetResult.Reason.OFFLINE_SETTING, (result as NetResult.Failure).reason)
    }

    @Test
    fun theUpdatePolicyRefusesCleartext() {
        val policy = NetPolicy { rig.config }
        val refused = runCatching { policy.check("http://api.github.com/repos/$UPDATE_REPO/releases/latest".toHttpUrl(), update = true) }
        assertTrue(refused.exceptionOrNull() is BlockedRequestException)
        policy.check("https://api.github.com/repos/$UPDATE_REPO/releases/latest".toHttpUrl(), update = true)
    }
}
