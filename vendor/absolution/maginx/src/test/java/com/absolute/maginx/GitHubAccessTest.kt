package com.absolute.maginx

import com.absolute.maginx.ai.PluginAgent
import com.absolute.maginx.plugins.GitHubAccess
import com.absolute.maginx.plugins.Net
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubAccessTest {

    private fun resp(code: Int, body: String = "", remaining: String? = null) =
        Net.Resp(code, body, "application/json", if (remaining != null) mapOf("x-ratelimit-remaining" to remaining) else emptyMap(), "https://api.github.com/x")

    @Test
    fun detectsGitHubRateLimits() {
        assertTrue(GitHubAccess.limited(resp(403, "", "0")))
        assertTrue(GitHubAccess.limited(resp(403, "{\"message\":\"API rate limit exceeded for 1.2.3.4\"}")))
        assertTrue(GitHubAccess.limited(resp(429)))
        assertFalse(GitHubAccess.limited(resp(403, "{\"message\":\"Resource not accessible\"}", "4999")))
        assertFalse(GitHubAccess.limited(resp(404)))
    }

    @Test
    fun signInHeaderOnlyWhenSignedIn() {
        GitHubAccess.token = ""
        assertTrue(GitHubAccess.authHeader().isEmpty())
        assertTrue(GitHubAccess.limitMessage().contains("Sign in with GitHub"))
        GitHubAccess.token = " ghp_test "
        assertEquals("Bearer ghp_test", GitHubAccess.authHeader()["Authorization"])
        GitHubAccess.token = ""
    }

    @Test
    fun repoInsideCodeSearchQuery() {
        val (o, r, q) = GitHubAccess.repoInQuery("fun main repo:jevibeapexer/Manux language:kotlin")!!
        assertEquals("jevibeapexer", o)
        assertEquals("Manux", r)
        assertEquals("fun main", q)
        assertNull(GitHubAccess.repoInQuery("fun main language:kotlin"))
    }

    @Test
    fun keylessSnapshotListsFoldersAndSearchesCode() {
        val s = GitHubAccess.Snapshot(
            listOf("README.md" to 10L, "app/src/Main.kt" to 40L, "app/build.gradle.kts" to 20L, "app/src/ui/Screen.kt" to 5L),
            mapOf("app/src/Main.kt" to "fun main() {\n    TODO(\"crash\")\n}", "README.md" to "Hello"),
            "zip"
        )
        assertEquals("[DIR] app\n[FILE] README.md (10 B)", GitHubAccess.listDir(s, ""))
        assertEquals("[DIR] app/src/ui\n[FILE] app/src/Main.kt (40 B)", GitHubAccess.listDir(s, "app/src"))
        assertTrue("app/src" in s.dirs && "app/src/ui" in s.dirs)
        assertEquals(listOf("app/src/Main.kt:2: TODO(\"crash\")"), GitHubAccess.grep(s, "todo"))
        assertEquals("", GitHubAccess.listDir(s, "nope"))
    }

    @Test
    fun textFilesOnly() {
        assertTrue(GitHubAccess.looksText("src/App.kt"))
        assertTrue(GitHubAccess.looksText("Dockerfile"))
        assertFalse(GitHubAccess.looksText("app/release/app.apk"))
        assertFalse(GitHubAccess.looksText("site/logo.png"))
        assertFalse(GitHubAccess.looksText("dist/app.min.js"))
    }

    @Test
    fun agentRetriesOnlyHiccupsAndOnlyReadTools() {
        assertTrue(PluginAgent.transient("GitHub request failed: timeout"))
        assertTrue(PluginAgent.transient("fetch failed: Unable to resolve host \"api.x.com\""))
        assertTrue(PluginAgent.transient("Server answered HTTP 503"))
        assertFalse(PluginAgent.transient("GitHub's free limit (60 requests an hour without signing in) is used up."))
        assertFalse(PluginAgent.transient("Not found on GitHub: /repos/a/b"))
        assertFalse(PluginAgent.transient("GitHub didn't answer within 100 seconds."))
        assertTrue(PluginAgent.safeToRetry(null, "github__get_file_contents"))
        assertTrue(PluginAgent.safeToRetry(null, "gitingest__digest_repo"))
        assertFalse(PluginAgent.safeToRetry(null, "github__create_issue"))
        assertFalse(PluginAgent.safeToRetry(null, "gmail__send_email"))
    }
}
