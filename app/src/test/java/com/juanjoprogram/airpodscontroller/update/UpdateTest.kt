package com.juanjoprogram.airpodscontroller.update

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateTest {
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val apkUrl = "${ReleaseParser.RELEASES_URL}/download/v0.2.0/app.apk"

    private fun version(text: String) = requireNotNull(Version.parse(text))

    private fun release(
        tag: String = "v0.2.0",
        prerelease: Boolean = false,
        draft: Boolean = false,
        digest: String = "\"sha256:${hash.uppercase()}\"",
        assetName: String = "app.apk",
    ) = """
        {"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,
         "html_url":"${ReleaseParser.RELEASES_URL}/tag/$tag",
         "body":"## Cambios\r\n- **Nuevo**",
         "assets":[{"name":"$assetName","browser_download_url":"$apkUrl","size":3,"digest":$digest}]}
    """.trimIndent()

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(version("0.10.0") > version("0.9.0"))
        assertTrue(version("v1.0.0") > version("0.99.99"))
        assertTrue(version("0.2.1") > version("0.2"))
        assertEquals(version("v0.2.0"), version("0.2"))
        assertEquals("0.2.0", version("V0.2.0").toString())
    }

    @Test
    fun rejectsInvalidTags() {
        listOf("", "v", "latest", "1.0-beta", "1..0", "1.2.3.4.5", "99999999999").forEach {
            assertNull(it, Version.parse(it))
        }
    }

    @Test
    fun parsesCompleteRelease() {
        val info = requireNotNull(ReleaseParser.parse(release()))
        assertEquals(version("0.2.0"), info.version)
        assertEquals("Cambios\n- Nuevo", info.notes)
        assertEquals(ApkAsset(apkUrl, 3, hash), info.apk)
        assertEquals("${ReleaseParser.RELEASES_URL}/tag/v0.2.0", info.pageUrl)
        assertTrue(info.installable)
    }

    @Test
    fun releaseWithoutApkOrDigestIsNotInstallable() {
        val noApk = requireNotNull(ReleaseParser.parse(release(assetName = "notas.txt")))
        assertNull(noApk.apk)
        assertFalse(noApk.installable)

        listOf("null", "\"md5:abc\"", "\"sha256:abc\"").forEach {
            val info = requireNotNull(ReleaseParser.parse(release(digest = it)))
            assertNotNull(info.apk)
            assertNull(info.apk?.sha256)
            assertFalse(info.installable)
        }
    }

    @Test
    fun toleratesMissingNotesAndForeignPage() {
        val info = requireNotNull(
            ReleaseParser.parse("""{"tag_name":"1.0","body":null,"html_url":"https://example.com/x"}"""),
        )
        assertEquals("", info.notes)
        assertEquals(ReleaseParser.RELEASES_URL, info.pageUrl)
    }

    @Test
    fun ignoresDraftPrereleaseAndInvalidTag() {
        assertNull(ReleaseParser.parse(release(prerelease = true)))
        assertNull(ReleaseParser.parse(release(draft = true)))
        assertNull(ReleaseParser.parse(release(tag = "nightly")))
    }

    @Test
    fun rejectsCorruptResponses() {
        listOf("", "<html>", "[]", "{}", """{"tag_name":"v1","assets":[1]}""", release().dropLast(5))
            .forEach {
                assertThrows(it, InvalidReleaseException::class.java) { ReleaseParser.parse(it) }
            }
    }

    @Test
    fun onlyAllowsGitHubOverHttps() {
        listOf(
            apkUrl,
            "https://objects.githubusercontent.com/a?x=1",
            "https://release-assets.githubusercontent.com/a",
            "https://GitHub.com:443/a",
        ).forEach { assertTrue(it, DownloadRules.isAllowedUrl(it)) }
        listOf(
            "http://github.com/a",
            "https://github.com.evil.com/a",
            "https://evilgithubusercontent.com/a",
            "https://githubusercontent.com/a",
            "https://api.github.com/a",
            "https://github.com@evil.com/a",
            "https://evil.com@github.com/a",
            "https://github.com:8443/a",
            "https://evil.com/github.com",
            "file:///sdcard/a.apk",
            "no es una url",
        ).forEach { assertFalse(it, DownloadRules.isAllowedUrl(it)) }
    }

    @Test
    fun verifiesSizeAndSha256() {
        val file = File.createTempFile("sha", ".bin")
        try {
            file.writeText("abc")
            assertEquals(hash, DownloadRules.sha256(file))
            assertTrue(DownloadRules.matches(file, 3, hash.uppercase()))
            assertFalse(DownloadRules.matches(file, 4, hash))
            assertFalse(DownloadRules.matches(file, 3, "0".repeat(64)))
        } finally {
            file.delete()
        }
        assertFalse(DownloadRules.matches(file, 3, hash))
    }

    @Test
    fun checksPackageVersionAndSigner() {
        fun check(
            name: String = "app",
            code: Long = 2,
            signers: Set<String> = setOf("a"),
            installed: Set<String> = setOf("a"),
        ) = DownloadRules.checkPackage("app", 1, installed, name, code, signers)

        assertNull(check())
        assertEquals(ApkProblem.WRONG_PACKAGE, check(name = "otra"))
        assertEquals(ApkProblem.NOT_NEWER, check(code = 1))
        assertEquals(ApkProblem.WRONG_SIGNER, check(signers = setOf("b")))
        assertEquals(ApkProblem.WRONG_SIGNER, check(signers = emptySet(), installed = emptySet()))
    }
}
