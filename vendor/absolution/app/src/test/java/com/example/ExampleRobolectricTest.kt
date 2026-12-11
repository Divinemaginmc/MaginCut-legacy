package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.NvidiaChatMessage
import com.example.ai.NvidiaNimClient
import com.example.ai.RecallAiService
import com.example.model.AppSettings
import com.example.model.AppThemeMode
import com.example.model.FontStylePreset
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.SearchEngineOption
import com.example.model.SharedList
import com.example.model.SpaceCategory
import com.example.model.YouTubeUtils
import com.example.data.LocalVaultStore
import com.example.model.AccentPalette
import com.example.model.BackdropMode
import com.example.model.MemoriesLayoutMode
import com.example.model.MemoryStatus
import com.example.model.SpaceAccent
import com.example.model.YouTubeStarBehavior
import com.example.ui.components.AbsoluteMaginCodex
import com.example.util.WebSearchUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Absolution", appName)
  }

  @Test
  fun `memory category maps legacy raw values cleanly`() {
    assertEquals(MemoryCategory.PHOTOS, MemoryCategory.fromRaw("PHOTOS_AND_WRITINGS"))
    assertEquals(MemoryCategory.WRITINGS, MemoryCategory.fromRaw("WORK"))
    assertEquals(MemoryCategory.REMINDERS, MemoryCategory.fromRaw("URGENT"))
    assertEquals(MemoryCategory.PERSONAL, MemoryCategory.fromRaw("UNKNOWN_VALUE"))
  }

  @Test
  fun `local ai infers tomato culinary tip and natural reminder without api key`() = runTest {
    val service = RecallAiService(enableCloudAi = false)
    val result = service.organizeMemory(
      rawText = "Today I should cook tomato pasta tomorrow at 5pm",
      hasPhoto = false
    ).getOrThrow()

    assertTrue(result.aiNote.contains("tomato", ignoreCase = true) || result.aiNote.contains("Roast", ignoreCase = true))
    assertTrue(result.tags.contains("cooking"))
    assertNotNull(result.suggestedReminderMillis)
  }

  @Test
  fun `local ai assistant searches saved memories and streams answer locally`() = runTest {
    val service = RecallAiService(enableCloudAi = false)
    val memories = listOf(
      MemoryItem(
        id = "m1",
        title = "Grandma tomato sauce recipe",
        content = "Simmer crushed tomatoes with garlic and basil for 40 minutes.",
        category = MemoryCategory.IDEAS.name,
        tags = listOf("cooking", "tomato")
      )
    )
    val chunks = service.askAssistantStream(
      question = "How should I cook tomato?",
      memories = memories,
      recentHistory = emptyList()
    ).toList()

    val finalAnswer = chunks.last()
    assertTrue(finalAnswer.contains("Grandma tomato sauce recipe"))
    assertTrue(finalAnswer.contains("Culinary Tip"))
  }

  @Test
  fun `youtube utils extracts video ids, channels, and star targets`() {
    val id = "dQw4w9WgXcQ"
    assertEquals(id, YouTubeUtils.extractVideoId("https://www.youtube.com/watch?v=$id"))
    assertEquals(id, YouTubeUtils.extractVideoId("https://youtu.be/$id"))
    assertEquals(id, YouTubeUtils.extractVideoId("https://youtube.com/shorts/$id"))
    assertEquals(id, YouTubeUtils.extractVideoId("https://m.youtube.com/live/$id?feature=share"))
    assertEquals(id, YouTubeUtils.extractVideoId(id))
    assertNull(YouTubeUtils.extractVideoId("https://example.com/not-youtube"))

    assertEquals("https://www.youtube.com/watch?v=$id", YouTubeUtils.normalizeVideoUrl("youtu.be/$id"))
    assertEquals("https://m.youtube.com/watch?v=$id", YouTubeUtils.buildMobileWatchUrl(id))
    assertEquals("https://www.youtube.com/embed/$id?playsinline=1&rel=0", YouTubeUtils.getEmbedUrl(id))
    assertEquals("https://img.youtube.com/vi/$id/hqdefault.jpg", YouTubeUtils.getThumbnailUrl(id))
    assertEquals("https://www.youtube.com/@mkbhd", YouTubeUtils.normalizeChannelUrl("mkbhd"))
    assertEquals("https://www.youtube.com/@mkbhd", YouTubeUtils.normalizeChannelUrl("@mkbhd"))

    assertTrue(YouTubeUtils.isYouTubeChannelUrl("https://m.youtube.com/@veritasium"))
    assertTrue(YouTubeUtils.isYouTubeChannelUrl("@mkbhd"))
    assertFalse(YouTubeUtils.isYouTubeChannelUrl("https://www.youtube.com/watch?v=$id"))
    assertEquals("@veritasium", YouTubeUtils.extractChannelDisplayLabel("https://m.youtube.com/@veritasium/videos"))
    assertEquals(
      "https://www.youtube.com/@veritasium",
      YouTubeUtils.normalizeStarTarget("https://m.youtube.com/@veritasium")
    )
    assertEquals(
      "https://www.youtube.com/watch?v=$id",
      YouTubeUtils.normalizeStarTarget("https://m.youtube.com/shorts/$id")
    )
  }

  @Test
  fun `web search utils builds google images and fact check urls`() {
    val imgUrl = WebSearchUtils.buildGoogleImagesUrl("heirloom tomato")
    assertEquals("https://www.google.com/search?tbm=isch&q=heirloom+tomato", imgUrl)

    val factGoogle = WebSearchUtils.buildFactCheckUrl("tomato lycopene", SearchEngineOption.GOOGLE)
    assertEquals("https://www.google.com/search?q=tomato+lycopene", factGoogle)

    val factWiki = WebSearchUtils.buildFactCheckUrl("tomato", SearchEngineOption.WIKIPEDIA)
    assertEquals("https://en.wikipedia.org/wiki/Special:Search?search=tomato", factWiki)
  }

  @Test
  fun `default app settings match deluxe edition, photo grid, watermark, and local ai defaults`() {
    val defaults = AppSettings()
    // Absolution v-2:0: the Deluxe Edition liquid-glass theme is the default for everyone.
    assertEquals(AppThemeMode.DELUXE, defaults.themeMode)
    assertEquals(AccentPalette.NEXUS_PINK, defaults.accentPalette)
    assertEquals(BackdropMode.DELUXE_GLOW, defaults.backdropMode)
    assertEquals(MemoriesLayoutMode.GRID, defaults.memoriesLayout)
    assertTrue(defaults.watermarkEnabled)
    assertEquals("ABSOLUTION", defaults.watermarkText)
    assertTrue(defaults.aiAutoOrganize)
    assertTrue(defaults.aiTrendingSuggestions)
    assertTrue(defaults.aiProactiveReminders)
    assertEquals(YouTubeStarBehavior.SAVE_MEMORY_AND_FAVORITES, defaults.youtubeStarBehavior)
    assertEquals(SearchEngineOption.GOOGLE, defaults.searchEngine)
    assertFalse(defaults.hasSeenManifesto)
    assertTrue(defaults.showWelcomeOnLaunch)
    assertTrue(defaults.showWelcomeBanner)
    assertEquals("Shadow_01", defaults.shinobiHandle)
  }

  @Test
  fun `local ai trending suggestions adapts when user has saved memories`() {
    val emptySuggestions = RecallAiService.generateTrendingSuggestions(emptyList())
    assertTrue(emptySuggestions.isNotEmpty())

    val populated = listOf(
      MemoryItem(id = "m1", title = "Kyoto shrine evening lights", content = "Warm lanterns", category = MemoryCategory.PHOTOS.name, photoUri = "content://img/1"),
      MemoryItem(id = "m2", title = "Matcha whisking technique", content = "Use 175F water", category = MemoryCategory.IDEAS.name)
    )
    val echoSuggestions = RecallAiService.generateTrendingSuggestions(populated)
    assertEquals("trend_recall_recent", echoSuggestions.first().id)
    assertTrue(echoSuggestions.first().title.contains("Kyoto shrine"))
  }

  @Test
  fun `local vault store persists memories, videos, spaces, and starred youtube items`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val vault = LocalVaultStore(context)
    vault.clearAfterCloudSync()

    val memId = vault.createMemory(
      ownerId = "local_guest",
      title = "Sunset Reference",
      content = "Golden hour palette",
      category = MemoryCategory.PHOTOS,
      status = MemoryStatus.ACTIVE,
      actionableTask = false,
      tags = listOf("lighting"),
      subtasks = emptyList(),
      sharedListId = null,
      sharedListName = "Personal",
      reminderAtMillis = null,
      photoUri = "content://photo/1",
      videoUri = "content://video/99",
      youtubeUrl = null,
      aiOrganized = true,
      aiNote = "Saved locally"
    )
    val spaceId = vault.createSpace(
      ownerId = "local_guest",
      name = "Studio Moodboard",
      description = "Visual shots",
      accent = SpaceAccent.FOREST,
      category = SpaceCategory.CREATIVE
    )
    vault.setSavedVideos(listOf("https://www.youtube.com/@mkbhd"))

    val (memories, spaces, videos) = vault.snapshotAllForSync()
    assertEquals(1, memories.size)
    assertEquals(memId, memories.first().id)
    assertEquals("Sunset Reference", memories.first().title)
    assertEquals("content://video/99", memories.first().videoUri)
    assertEquals(1, spaces.size)
    assertEquals(spaceId, spaces.first().id)
    assertEquals(listOf("https://www.youtube.com/@mkbhd"), videos)

    val cleared = vault.clearAllMemories()
    assertEquals(1, cleared)
    assertTrue(vault.memoriesFlow.first().isEmpty())
    vault.clearAfterCloudSync()
  }

  @Test
  fun `local search ranks matching memories and space category maps cleanly`() {
    val memories = listOf(
      MemoryItem(
        id = "p1",
        title = "Sunset garden photo",
        content = "Golden hour picture by the patio",
        category = MemoryCategory.PHOTOS.name,
        photoUri = "content://media/external/images/media/42"
      ),
      MemoryItem(
        id = "t1",
        title = "Tomato pasta idea",
        content = "Roast cherry tomatoes with garlic",
        category = MemoryCategory.IDEAS.name,
        tags = listOf("cooking", "tomato")
      )
    )

    val results = RecallAiService.searchMemoriesLocally("tomato photo", memories)
    assertEquals(2, results.size)
    assertEquals(SpaceCategory.CREATIVE, SpaceCategory.fromRaw("CREATIVE"))
    val space = SharedList(id = "s1", name = "Kitchen", category = SpaceCategory.PROJECTS.name)
    assertEquals(SpaceCategory.PROJECTS, space.categoryEnum)
  }

  @Test
  fun `font style preset cycles smoothly and codex chapters are populated`() {
    assertEquals(FontStylePreset.EDITORIAL, FontStylePreset.MODERN.next())
    assertEquals(FontStylePreset.HANDWRITTEN, FontStylePreset.EDITORIAL.next())
    assertEquals(FontStylePreset.MONO, FontStylePreset.HANDWRITTEN.next())
    assertEquals(FontStylePreset.MODERN, FontStylePreset.MONO.next())
    assertEquals(FontStylePreset.MODERN, FontStylePreset.fromRaw("UNKNOWN"))

    assertTrue(AbsoluteMaginCodex.chapters.size >= 3)
    assertTrue(AbsoluteMaginCodex.preface.contains("Absolute Magin"))
  }

  @Test
  fun `webview safety handles null teardown, scheme resolution, error filtering, and layer mode safely`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dummyView = android.view.View(context)
    assertEquals(android.view.View.LAYER_TYPE_NONE, dummyView.layerType)
    com.example.util.WebViewSafety.destroyWebViewSafely(null)
    assertFalse(com.example.util.WebViewSafety.didRenderProcessCrash(null))

    assertEquals(
      com.example.util.WebNavigationDecision.AllowInWebView,
      com.example.util.WebViewSafety.resolveNavigationUrl("https://m.youtube.com/watch?v=dQw4w9WgXcQ")
    )
    assertEquals(
      com.example.util.WebNavigationDecision.LoadRedirect("https://m.youtube.com/watch?v=dQw4w9WgXcQ"),
      com.example.util.WebViewSafety.resolveNavigationUrl("vnd.youtube://dQw4w9WgXcQ")
    )
    assertEquals(
      com.example.util.WebNavigationDecision.LoadRedirect("https://m.youtube.com/watch?v=abc123"),
      com.example.util.WebViewSafety.resolveNavigationUrl(
        "intent://m.youtube.com/watch?v=abc123#Intent;package=com.google.android.youtube;S.browser_fallback_url=https%3A%2F%2Fm.youtube.com%2Fwatch%3Fv%3Dabc123;end"
      )
    )
    assertEquals(
      com.example.util.WebNavigationDecision.Block,
      com.example.util.WebViewSafety.resolveNavigationUrl("javascript:alert(1)")
    )
    assertEquals(
      com.example.util.WebNavigationDecision.Block,
      com.example.util.WebViewSafety.resolveNavigationUrl("file:///etc/passwd")
    )

    assertFalse(com.example.util.WebViewSafety.shouldSurfaceMainFrameError(-1, true))
    assertFalse(com.example.util.WebViewSafety.shouldSurfaceMainFrameError(-2, false))
    assertTrue(com.example.util.WebViewSafety.shouldSurfaceMainFrameError(-2, true))
  }

  @Test
  fun `nvidia client switches automatically from broken model to next available model without error`() = runTest {
    val server = java.net.ServerSocket(0)
    val port = server.localPort
    val serverThread = Thread {
      try {
        // 1. GET /models
        server.accept().use { s ->
          val reader = s.getInputStream().bufferedReader()
          while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
          }
          val body = """{"data":[{"id":"nvidia/embed-qa-4"},{"id":"meta/llama-3.3-70b-instruct"},{"id":"meta/llama-3.1-8b-instruct"}]}"""
          val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
          s.getOutputStream().write(resp.toByteArray())
        }
        // 2. POST /chat/completions -> verification probe of the first model fails with 503
        server.accept().use { s ->
          val reader = s.getInputStream().bufferedReader()
          while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
          }
          val body = """{"error":"model unavailable"}"""
          val resp = "HTTP/1.1 503 Service Unavailable\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
          s.getOutputStream().write(resp.toByteArray())
        }
        // 3. POST /chat/completions -> tiny verification probe on the next model passes
        server.accept().use { s ->
          val reader = s.getInputStream().bufferedReader()
          while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
          }
          val body = """{"choices":[{"message":{"content":"pong"}}]}"""
          val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
          s.getOutputStream().write(resp.toByteArray())
        }
        // 4. POST /chat/completions -> the verified model answers the real request
        server.accept().use { s ->
          val reader = s.getInputStream().bufferedReader()
          while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
          }
          val body = """{"choices":[{"message":{"content":"Switched cleanly to available model."}}]}"""
          val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
          s.getOutputStream().write(resp.toByteArray())
        }
      } catch (_: Exception) {
      }
    }.apply { isDaemon = true; start() }

    try {
      val client = NvidiaNimClient(
        baseUrl = "http://127.0.0.1:$port/v1",
        apiKeyProvider = { "nvapi-test-key-123" }
      )
      val result = client.streamChatCompletion(
        messages = listOf(NvidiaChatMessage(role = "user", text = "Hello"))
      ) {}

      assertNotNull(result)
      assertEquals("meta/llama-3.1-8b-instruct", result?.modelId)
      assertEquals("Switched cleanly to available model.", result?.content)
      assertEquals("meta/llama-3.1-8b-instruct", client.activeModelId)
      assertFalse(NvidiaNimClient.isChatCapableModel("nvidia/embed-qa-4"))
    } finally {
      runCatching { server.close() }
      serverThread.join(1000L)
    }
  }

  @Test
  fun `daily task stats tracks 0 percent to 100 percent achievement`() {
    val emptyStats = com.example.ui.components.computeDailyTaskStats(emptyList())
    assertEquals(0f, emptyStats.tasksProgress)
    assertFalse(emptyStats.isAchieved)

    val partial = com.example.ui.components.computeDailyTaskStats(
      listOf(
        MemoryItem(id = "a", title = "Task 1", content = "Do 1", actionableTask = true, status = MemoryStatus.COMPLETED.name),
        MemoryItem(id = "b", title = "Task 2", content = "Do 2", actionableTask = true, status = MemoryStatus.ACTIVE.name)
      )
    )
    assertEquals(1, partial.completedTasks)
    assertEquals(2, partial.totalTasks)
    assertEquals(0.5f, partial.tasksProgress)
    assertFalse(partial.isAchieved)

    val full = com.example.ui.components.computeDailyTaskStats(
      listOf(
        MemoryItem(id = "a", title = "Task 1", content = "Do 1", actionableTask = true, status = MemoryStatus.COMPLETED.name),
        MemoryItem(id = "b", title = "Task 2", content = "Do 2", actionableTask = true, status = MemoryStatus.COMPLETED.name)
      )
    )
    assertEquals(2, full.completedTasks)
    assertEquals(2, full.totalTasks)
    assertEquals(1f, full.tasksProgress)
    assertTrue(full.isAchieved)
  }

  @Test
  fun `vault backup capsule v2 round trips identity, boards and memories`() {
    val boards = listOf(
      SharedList(id = "b1", ownerId = "local_guest", name = "Anime Sakuga", description = "Frames", accentKey = SpaceAccent.FOREST.name)
    )
    val memories = listOf(
      MemoryItem(
        id = "m1",
        ownerId = "local_guest",
        title = "Itachi Crow Study",
        content = "Red moon silhouette",
        category = MemoryCategory.PHOTOS.name,
        sharedListId = "b1",
        sharedListName = "Anime Sakuga",
        photoUri = "https://example.com/itachi.jpg"
      )
    )
    val identity = com.example.util.VaultIdentityBackup(
      absUid = "abs_test_uid_12",
      shinobiHandle = "Kage_Hokage",
      displayName = "Hokage",
      avatarUri = "https://example.com/avatar.png"
    )
    val exported = com.example.util.VaultBackupCodec.exportVaultJson(
      memories = memories,
      spaces = boards,
      savedVideos = listOf("https://www.youtube.com/watch?v=aqz-KE-bpKQ"),
      identity = identity
    )

    val imported = com.example.util.VaultBackupCodec.importVaultJson(exported, "local_guest").getOrThrow()
    assertEquals("abs_test_uid_12", imported.identity?.absUid)
    assertEquals("Kage_Hokage", imported.identity?.shinobiHandle)
    assertEquals("https://example.com/avatar.png", imported.identity?.avatarUri)
    assertEquals(1, imported.spaces.size)
    assertEquals(1, imported.memories.size)
    assertEquals("Itachi Crow Study", imported.memories.first().title)
    assertEquals(1, imported.savedVideos.size)
  }

  @Test
  fun `compact avatar data uri round trips local image file`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempFile = java.io.File(context.cacheDir, "test_avatar.png")
    val bmp = android.graphics.Bitmap.createBitmap(120, 120, android.graphics.Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.CYAN)
    java.io.FileOutputStream(tempFile).use { fos ->
      bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos)
    }
    bmp.recycle()

    val dataUri = com.example.util.BitmapStudioUtils.encodeCompactAvatarDataUri(
      context,
      android.net.Uri.fromFile(tempFile).toString()
    )
    assertNotNull(dataUri)
    assertTrue(dataUri!!.startsWith("data:image/jpeg;base64,"))

    val decoded = com.example.util.BitmapStudioUtils.decodeDataImageUri(dataUri)
    assertNotNull(decoded)
    assertTrue(decoded!!.width <= 72 && decoded.height <= 72)
    decoded.recycle()

    tempFile.delete()
  }

  @Test
  fun `gamepix feed parses items next url and pages`() {
    val f = com.example.data.GamePixFeed
    // Current v2 JSON Feed shape: items / next_url at the top level.
    val topLevel = """
      {"version":"https://jsonfeed.org/version/1.1","title":"My GamePix Games",
       "feed_url":"https://feeds.gamepix.com/v2/json/?order=quality&page=1&pagination=96&sid=1",
       "next_url":"https://feeds.gamepix.com/v2/json/?order=quality&page=2&pagination=96&sid=1",
       "last_page_url":"https://feeds.gamepix.com/v2/json/?order=quality&page=177&pagination=96&sid=1",
       "items":[
         {"id":"401685","title":"Drop Planets","namespace":"drop-planets","category":"puzzle","orientation":"portrait",
          "banner_image":"https://img.gamepix.com/games/drop-planets/cover/drop-planets.png?w=320",
          "image":"https://img.gamepix.com/games/drop-planets/icon/drop-planets.png?w=105",
          "url":"https://play.gamepix.com/drop-planets/embed?sid=1"},
         {"id":"737HCH","title":"Prism Match 3D","namespace":"prism-match-3d","description":"Rotate cubes.","category":"match-3",
          "orientation":"all","image":"https://img.gamepix.com/games/prism-match-3d/icon/prism-match-3d.png?w=105",
          "url":"https://play.gamepix.com/prism-match-3d/embed?sid=1"},
         {"id":"401685","title":"Duplicate","url":"https://play.gamepix.com/dup/embed?sid=1"},
         {"id":"nourl","title":"Broken"}
       ]}
    """.trimIndent()
    val page = f.parseFeed(topLevel)
    assertEquals(listOf("401685", "737HCH"), page.games.map { it.id })
    assertEquals("https://feeds.gamepix.com/v2/json/?order=quality&page=2&pagination=96&sid=1", page.nextUrl)
    assertEquals(1, page.page)
    assertEquals(177, page.lastPage)
    val drop = page.games[0]
    assertEquals("https://img.gamepix.com/games/drop-planets/cover/drop-planets.png?w=320", drop.thumbnail)
    assertEquals("https://play.gamepix.com/drop-planets/embed?sid=1", drop.url)
    assertEquals("portrait", drop.orientation)
    assertEquals("Puzzle", drop.categoryLabel)
    assertEquals("", drop.description)
    // No banner_image: falls back to the icon.
    assertEquals("https://img.gamepix.com/games/prism-match-3d/icon/prism-match-3d.png?w=105", page.games[1].thumbnail)
    assertEquals("Match 3", page.games[1].categoryLabel)

    // data.items / data.next_url shape is supported too.
    val wrapped = """{"data":{"next_url":"https://feeds.gamepix.com/v2/json?order=quality&amp;page=3&amp;pagination=96&amp;sid=1",
      "items":[{"id":"x","title":"X","category":"hyper-casual","url":"https://play.gamepix.com/x/embed?sid=1"}]}}"""
    val wrappedPage = f.parseFeed(wrapped)
    assertEquals(listOf("x"), wrappedPage.games.map { it.id })
    assertEquals("https://feeds.gamepix.com/v2/json?order=quality&page=3&pagination=96&sid=1", wrappedPage.nextUrl)
    assertEquals(3, f.pageNumber(wrappedPage.nextUrl))
    assertEquals("Hyper Casual", wrappedPage.games[0].categoryLabel)

    // Last page: no next_url.
    val last = f.parseFeed("""{"feed_url":"https://feeds.gamepix.com/v2/json/?page=177","last_page_url":"https://feeds.gamepix.com/v2/json/?page=177","items":[]}""")
    assertEquals(null, last.nextUrl)

    // Only GamePix feed URLs are ever followed.
    assertTrue(f.isAllowedFeedUrl(f.FIRST_PAGE_URL))
    assertTrue(f.FIRST_PAGE_URL.endsWith("&sid=L2161"))
    assertFalse(f.isAllowedFeedUrl("https://evil.example.com/v2/json?page=2"))
    assertFalse(f.isAllowedFeedUrl("http://feeds.gamepix.com/v2/json?page=2"))
    assertEquals(null, f.parseFeed("""{"next_url":"https://evil.example.com/x","items":[]}""").nextUrl)
    assertEquals("IO", f.prettyCategory("io"))
    assertEquals("Arcade", f.prettyCategory(""))
  }

  @Test
  fun `arcade player uses the real chrome user agent`() {
    val f = com.example.data.GamePixFeed
    assertEquals(
      "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.7204.63 Mobile Safari/537.36",
      f.chromeLikeUserAgent(
        "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP2A.240905.003; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/138.0.7204.63 Mobile Safari/537.36"
      )
    )
    assertEquals("Custom", f.chromeLikeUserAgent("Custom"))
    assertEquals("Absolution", ApplicationProvider.getApplicationContext<Context>().getString(R.string.app_name))
  }
}
