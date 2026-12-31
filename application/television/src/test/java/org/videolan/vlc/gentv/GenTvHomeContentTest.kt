package org.videolan.vlc.gentv

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import java.util.Locale
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.videolan.resources.AppContextProvider
import org.videolan.television.R
import org.videolan.television.ui.EXTRA_TV_SECTION
import org.videolan.television.ui.MainActivity
import org.videolan.television.ui.TvRoute
import org.videolan.television.ui.initialTvRoute
import org.videolan.television.ui.tvIntentRoute

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Suppress("DEPRECATION")
class GenTvHomeContentTest {
    private val app = RuntimeEnvironment.getApplication()
    private val pm = app.packageManager
    private val official = "com.gentv.tv"
    private val hostUid = 17854
    private val ids = listOf("video", "music", "files", "streams", "all_media")
    private val summaryIds = listOf("video", "music", "files")
    private val snapshots = GenTvSnapshots("org.videolan.vlc.community")
    private val shortcutActivity = "org.videolan.vlc.community/org.videolan.vlc.gentv.GenTvActionActivity"

    @Test
    fun missingOrUnsupportedLayoutReturnsThreeTextOnlySummaryActions() {
        for (locale in listOf("en", "zh-CN", "zh-TW", "zh-Hant", "de-DE", "zh-TW\u0000\u202E" + "a".repeat(4096))) {
            val json = snapshots.forLocale(locale)
            assertEquals(json, snapshots.forLocale(locale, layout = 0))
            assertEquals(json, snapshots.forLocale(locale, layout = -1))
            assertTrue(json.toByteArray().size < 65536)
            val root = JSONObject(json)
            assertEquals(setOf("protocolMajor", "snapshotId", "template", "title", "subtitle", "privacy", "ttlSeconds", "items"),
                root.keys().asSequence().toSet())
            assertEquals(1, root.get("protocolMajor"))
            assertEquals(300, root.get("ttlSeconds"))
            assertEquals("summary", root.get("template"))
            assertEquals("public", root.get("privacy"))
            assertTrue(root.getString("snapshotId").matches(Regex("vlc-summary-v1-(zh|zh-Hant|en)")))
            assertValidText(root)
            val items = root.getJSONArray("items")
            assertEquals(3, items.length())
            summaryIds.forEachIndexed { i, id ->
                val item = items.getJSONObject(i)
                assertEquals(setOf("id", "actionId", "activity", "title", "subtitle"), item.keys().asSequence().toSet())
                assertFalse(item.has("icon"))
                assertFalse(item.has("image"))
                assertEquals(id, item.get("id"))
                assertEquals("open:$id", item.get("actionId"))
                assertEquals(shortcutActivity, item.get("activity"))
                assertValidText(item)
            }
        }
    }

    @Test
    fun nativeLayoutUsesPublicLocalizedShortcutsAndTransparentImages() {
        val resources = listOf(R.drawable.gentv_btn_video, R.drawable.gentv_btn_music,
            R.drawable.gentv_btn_files, R.drawable.gentv_btn_streams, R.drawable.gentv_btn_all_media)
        fun checkImage(image: JSONObject, resource: Int, size: Any, fit: String = "contain") {
            assertEquals("image", image.get("type"))
            assertEquals("android.resource://org.videolan.vlc.community/$resource", image.get("src"))
            assertTrue(resource > 0)
            assertEquals(size, image.get("width"))
            assertEquals(size, image.get("height"))
            assertEquals(fit, image.get("fit"))
            assertEquals(true, image.get("alpha"))
        }
        fun checkGradient(node: JSONObject, vararg colors: String) {
            val gradient = node.getJSONObject("background")
            assertEquals(270, gradient.get("angle"))
            val stops = gradient.getJSONArray("colors")
            assertEquals(colors.toList(), List(stops.length()) { stops.getString(it) })
        }
        fun countImages(node: JSONObject): Int {
            if (node.getString("type") == "image") return 1
            val children = node.optJSONArray("children") ?: return 0
            return (0 until children.length()).sumOf { countImages(children.getJSONObject(it)) }
        }
        val titles = mapOf(
            "zh-CN" to listOf("影视片库", "音乐专辑", "文件与 NAS", "网络串流", "全部媒体"),
            "zh-TW" to listOf("影視片庫", "音樂專輯", "檔案與 NAS", "網路串流", "全部媒體"),
            "en" to listOf("Movies & TV", "Music Albums", "Files & NAS", "Network Streams", "All Media"),
        )
        for ((tag, labels) in titles) {
            val summary = JSONObject(snapshots.forLocale(tag))
            for ((height, expected) in listOf(259 to 132, 191 to 132, 190 to 132,
                177 to 132, 176 to 132, 160 to 132, 132 to 132, 131 to 131, 108 to 108, 90 to 96)) {
                val short = height < 177
                val snapshot = JSONObject(snapshots.forLocale(tag, if (short) 2 else 1, height))
                assertEquals(1, snapshot.get("protocolMajor"))
                assertEquals("layout", snapshot.get("template"))
                assertEquals("public", snapshot.get("privacy"))
                assertEquals(300, snapshot.get("ttlSeconds"))
                assertEquals(0, snapshot.getJSONArray("items").length())
                assertEquals(summary.get("title"), snapshot.get("title"))
                val layout = snapshot.getJSONObject("layout")
                assertEquals(1, layout.get("level"))
                assertEquals("video", layout.get("initialFocus"))
                val root = layout.getJSONObject("root")
                assertEquals(if (short) 10 else 11, countImages(root))
                val column = root.getJSONArray("children").getJSONObject(0)
                assertEquals(if (short) expected else "wrap", column.get("height"))
                assertEquals(12, column.get("gap"))
                assertEquals((height - 177).coerceIn(0, 14), column.getJSONArray("padding").getInt(3))
                assertEquals(if (short) "center" else "bottom", column.get("alignY"))
                val rows = column.getJSONArray("children")
                assertEquals(if (short) 1 else 2, rows.length())
                if (!short) {
                    val brand = rows.getJSONObject(0).getJSONArray("children")
                    checkImage(brand.getJSONObject(0), R.drawable.gentv_brand_mark, 28)
                    assertEquals("center", brand.getJSONObject(0).get("alignY"))
                    assertEquals("center", brand.getJSONObject(1).get("alignY"))
                    assertEquals(22, brand.getJSONObject(1).get("size"))
                    assertEquals("bold", brand.getJSONObject(1).get("fontWeight"))
                    assertEquals("#FFFFFFFF", brand.getJSONObject(1).get("color"))
                    assertEquals(true, brand.getJSONObject(1).get("shadow"))
                    assertEquals(summary.get("title"), brand.getJSONObject(1).get("text"))
                }
                val row = rows.getJSONObject(rows.length() - 1)
                assertEquals("row", row.get("type"))
                assertEquals(12, row.get("gap"))
                assertEquals(expected, row.get("height"))
                val buttons = row.getJSONArray("children")
                assertEquals(5, buttons.length())
                ids.forEachIndexed { index, id ->
                    val button = buttons.getJSONObject(index)
                    val title = labels[index]
                    assertEquals("box", button.get("type"))
                    assertEquals(1, button.get("weight"))
                    assertEquals(expected, button.get("height"))
                    assertEquals(16, button.get("radius"))
                    checkGradient(button, "#DF464D5B", "#D9313744", "#E0252A36")
                    assertEquals(1.5, button.getJSONObject("border").getDouble("width"), 0.0)
                    assertEquals("#59FFFFFF", button.getJSONObject("border").get("color"))
                    val focus = button.getJSONObject("focus")
                    checkGradient(focus, "#F2C4CBD5", "#EC828B9A", "#EE5B6372")
                    assertEquals("#FFFFFFFF", focus.get("ring"))
                    assertEquals(1.05, focus.getDouble("scale"), 0.0)
                    assertEquals(id, button.get("id"))
                    assertEquals(title, button.get("label"))
                    val action = button.getJSONObject("action")
                    assertEquals("open:$id", action.get("actionId"))
                    assertEquals(shortcutActivity, action.get("activity"))
                    val layers = button.getJSONArray("children")
                    assertEquals(2, layers.length())
                    checkImage(layers.getJSONObject(0), R.drawable.gentv_card_frost_overlay, "fill", "cover")
                    val group = layers.getJSONObject(1)
                    assertEquals("column", group.get("type"))
                    assertEquals("wrap", group.get("width"))
                    assertEquals("wrap", group.get("height"))
                    assertEquals("center", group.get("alignX"))
                    assertEquals("center", group.get("alignY"))
                    assertEquals(8, group.get("gap"))
                    val content = group.getJSONArray("children")
                    val image = content.getJSONObject(0)
                    val caption = content.getJSONObject(1)
                    checkImage(image, resources[index], 58)
                    assertEquals("center", image.get("alignX"))
                    assertEquals("center", caption.get("alignX"))
                    assertEquals("center", caption.get("textAlign"))
                    assertEquals(title, caption.get("text"))
                    assertEquals(15, caption.get("size"))
                    assertEquals("medium", caption.get("fontWeight"))
                    assertEquals("#FCFFFFFF", caption.get("color"))
                    assertEquals(true, caption.get("shadow"))
                }
            }
        }
    }

    @Test
    fun summaryTargetsTheExportedShortcutActivity() {
        val items = JSONObject(GenTvSnapshots(app.packageName).forLocale("en")).getJSONArray("items")
        for (index in 0 until items.length()) {
            val component = requireNotNull(ComponentName.unflattenFromString(items.getJSONObject(index).getString("activity")))
            assertEquals(ComponentName(app, GenTvActionActivity::class.java), component)
            val info = pm.getActivityInfo(component, 0)
            assertTrue(info.enabled && info.exported)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun packagedLayoutArtworkIsAvailableToTheHostWithAlpha() {
        fun uri(resource: Int) = Uri.parse("android.resource://${app.packageName}/$resource")
        checkPng(uri(R.drawable.gentv_brand_mark), 128, 128, requireAlpha = true)
        checkPng(uri(R.drawable.gentv_card_frost_overlay), 440, 264, requireAlpha = true)
        for (shortcut in GenTvShortcut.entries) checkPng(uri(shortcut.button), 256, 256, requireAlpha = true)
    }

    private fun checkPng(uri: Uri, width: Int, height: Int, requireAlpha: Boolean = false) {
        val descriptor = requireNotNull(app.contentResolver.openAssetFileDescriptor(uri, "r"))
        val bytes = descriptor.use { it.createInputStream().use { stream -> stream.readBytes() } }
        assertArrayEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10), bytes.copyOf(8))
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        assertEquals(width, bitmap.width)
        assertEquals(height, bitmap.height)
        if (requireAlpha) assertTrue(uri.toString(), bitmap.hasAlpha())
        bitmap.recycle()
    }

    private fun assertValidText(json: JSONObject) {
        for (key in json.keys()) {
            if (key in setOf("protocolMajor", "ttlSeconds", "items")) continue
            val text = json.get(key) as String
            val max = if (key == "subtitle") 160 else 80
            assertTrue(text.isNotBlank() && text.length <= max)
            assertFalse(text.any { it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' })
        }
    }

    @Test
    @Config(qualifiers = "zh-rTW")
    fun localeSelectsTheEntireSummaryAndEmptyLocaleFollowsDeviceLanguage() {
        fun labels(tag: String?): List<String> {
            val root = JSONObject(snapshots.forLocale(tag))
            return (listOf(root) + summaryIds.indices.map { root.getJSONArray("items").getJSONObject(it) })
                .map { it.getString("title") + "|" + it.getString("subtitle") }
        }
        val simplified = listOf("VLC 社区版|快捷入口", "影视片库|本地影片与剧集", "音乐专辑|专辑、艺人、曲目",
            "文件与 NAS|本地存储 · SMB · SFTP")
        val traditional = listOf("VLC 社區版|快捷入口", "影視片庫|本地影片與劇集", "音樂專輯|專輯、藝人、曲目",
            "檔案與 NAS|本機儲存 · SMB · SFTP")
        val english = listOf("VLC Community|Quick Shortcuts", "Movies & TV|Local videos & shows",
            "Music Albums|Albums, artists & tracks", "Files & NAS|Storage · SMB · SFTP")
        for (tag in listOf("zh", "zh-CN", "zh_CN", "zh-Hans-SG", "zh-Hans-TW")) assertEquals(simplified, labels(tag))
        for (tag in listOf("zh-TW", "zh_TW", "zh-hk", "zh-Hant", "zh-Hant-MO", "zh-MO")) assertEquals(traditional, labels(tag))
        for (tag in listOf("en", "en-GB", "fr", "ja-JP")) assertEquals(english, labels(tag))
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ENGLISH)
            assertEquals(traditional, labels(null))
            assertEquals(traditional, labels(" "))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun boundServiceUsesTheCurrentAppLanguageBeforeTheHostLanguage() {
        install(official)
        AppContextProvider.init(app)
        val previous = AppContextProvider.locale
        val controller = Robolectric.buildService(GenTvHomeContentService::class.java).create()
        try {
            fun snapshot(host: String, layout: Int): JSONObject {
                lateinit var response: JSONObject
                controller.get().respond(Message.obtain(null, 1).apply {
                    sendingUid = hostUid
                    replyTo = Messenger(Handler(Looper.getMainLooper()) {
                        response = JSONObject(it.data.getString("snapshot")!!)
                        true
                    })
                    data.putString("locale", host)
                    data.putInt("layout", layout)
                })
                shadowOf(Looper.getMainLooper()).idle()
                return response
            }

            AppContextProvider.setLocale("zh_CN")
            assertEquals("影视片库", snapshot("en", 0).getJSONArray("items").getJSONObject(0).getString("title"))
            assertEquals("VLC 社区版", snapshot("en", 1).getString("title"))
            AppContextProvider.setLocale("zh-Hant-TW")
            assertEquals("VLC 社區版", snapshot("en", 1).getString("title"))
            AppContextProvider.setLocale("")
            assertEquals("Movies & TV", snapshot("en", 0).getJSONArray("items").getJSONObject(0).getString("title"))
            assertEquals("VLC 社區版", snapshot("zh-HK", 1).getString("title"))
        } finally {
            controller.destroy()
            AppContextProvider.setLocale(previous)
        }
    }

    private fun install(name: String, uid: Int = hostUid, shared: String? = null, enabled: Boolean = true) {
        shadowOf(pm).installPackage(PackageInfo().apply {
            packageName = name
            sharedUserId = shared
            applicationInfo = ApplicationInfo().apply {
                packageName = name
                this.uid = uid
                this.enabled = enabled
            }
        })
        shadowOf(pm).setPackagesForUid(uid, name)
    }

    @Test
    fun callerMustBeOneEnabledNonSharedPackageOwnedByTheSendingUid() {
        install(official)
        assertTrue(GenTvHostTrust.accepts(pm, hostUid))
        for (uid in listOf(-1, 0, hostUid + 1)) assertFalse(GenTvHostTrust.accepts(pm, uid))
        shadowOf(pm).setPackagesForUid(hostUid + 1, official)
        assertFalse(GenTvHostTrust.accepts(pm, hostUid + 1))
        shadowOf(pm).setPackagesForUid(hostUid, official, "also.shared")
        assertFalse(GenTvHostTrust.accepts(pm, hostUid))
        install(official, shared = "shared.uid")
        assertFalse(GenTvHostTrust.accepts(pm, hostUid))
        install(official, enabled = false)
        assertFalse(GenTvHostTrust.accepts(pm, hostUid))
        install("com.gentv.tv.fake")
        assertFalse(GenTvHostTrust.accepts(pm, hostUid))
    }

    @Test
    fun alternateDesktopMustExportAnEnabledMainActivityForOneHomeCategory() {
        for ((index, category) in listOf(Intent.CATEGORY_HOME, "android.intent.category.COMMON_HOME",
            "android.intent.category.HOME.CC").withIndex()) {
            val name = "test.desktop$index"
            val uid = hostUid + index
            install(name, uid)
            val component = ComponentName(name, "$name.Home")
            val home = Intent(Intent.ACTION_MAIN).addCategory(category)
            val info = ActivityInfo().apply {
                packageName = name
                this.name = component.className
                applicationInfo = pm.getApplicationInfo(name, 0)
                enabled = true
                exported = false
            }
            shadowOf(pm).addResolveInfoForIntent(home, ResolveInfo().apply { activityInfo = info })
            assertFalse(GenTvHostTrust.accepts(pm, uid))
            info.exported = true
            assertTrue(category, GenTvHostTrust.accepts(pm, uid))
            pm.setComponentEnabledSetting(component, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, 0)
            assertFalse(GenTvHostTrust.accepts(pm, uid))
            pm.setComponentEnabledSetting(component, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, 0)
            assertTrue(GenTvHostTrust.accepts(pm, uid))
        }
    }

    @Test
    fun messengerChecksTheSendingUidAndEchoesOnlySnapshotAndToken() {
        install(official)
        val controller = Robolectric.buildService(GenTvHomeContentService::class.java).create()
        val service = controller.get()
        try {
            assertNotNull(service.onBind(Intent("com.gentv.tv.home.BIND_CONTENT")))
            assertNull(service.onBind(Intent("other")))
            val replies = mutableListOf<Pair<Int, String>>()
            val reply = Messenger(Handler(Looper.getMainLooper()) {
                assertEquals(2, it.what)
                assertEquals(setOf("snapshot"), it.data.keySet())
                replies.add(it.arg1 to it.data.getString("snapshot")!!)
                true
            })
            fun send(
                uid: Int, code: Int, version: Int = 1, layout: Int? = null, height: Int? = null, mediaGrid: Boolean? = null,
            ) {
                service.respond(Message.obtain(null, code).apply {
                    sendingUid = uid
                    arg1 = 197
                    replyTo = reply
                    data.putInt("protocolMajor", version)
                    data.putString("locale", "zh-HK")
                    if (layout != null) data.putInt("layout", layout)
                    if (height != null) data.putInt("layoutHeightDp", height)
                    if (mediaGrid != null) data.putBoolean("mediaGrid", mediaGrid)
                })
                shadowOf(Looper.getMainLooper()).idle()
            }
            send(-1, 1)
            send(hostUid + 1, 1)
            send(hostUid, 4)
            send(hostUid, 1, 2)
            assertTrue(replies.isEmpty())
            val expected = GenTvSnapshots(service.packageName)
            val summary = expected.forLocale("zh-HK")
            assertEquals("summary", JSONObject(summary).getString("template"))
            for (layout in listOf(null, 0, -1)) {
                for (mediaGrid in listOf(null, false, true)) {
                    send(hostUid, 1, layout = layout, mediaGrid = mediaGrid)
                    assertEquals(197 to summary, replies.single())
                    replies.clear()
                }
            }
            send(hostUid, 1, layout = 1)
            assertEquals(expected.forLocale("zh-HK", 1, 259), replies.last().second)
            send(hostUid, 1, layout = 2, height = 160)
            assertEquals(expected.forLocale("zh-HK", 2, 160), replies.last().second)
            shadowOf(pm).setPackagesForUid(hostUid, official, "another.package")
            send(hostUid, 1)
            assertEquals(2, replies.size)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun coldAndReusedActionActivityForwardOnlyWhitelistedSections() {
        val routes = listOf(TvRoute.Video, TvRoute.Audio, TvRoute.Browse, TvRoute.Streams, TvRoute.AllLibrary)
        fun source(id: String?, action: String = Intent.ACTION_VIEW) = Intent(action)
            .putExtra("com.gentv.tv.home.ACTION_ID", id)
            .putExtra(EXTRA_TV_SECTION, "playlists")
            .setData(android.net.Uri.parse("file:///private.mp4"))
        fun GenTvActionActivity.verifyRoute(route: TvRoute) {
            val next = shadowOf(this).nextStartedActivity
            assertEquals(MainActivity::class.java.name, next.component!!.className)
            assertEquals(OPEN_SHORTCUT, next.action)
            assertNull(next.data)
            assertEquals(setOf(EXTRA_TV_SECTION), next.extras!!.keySet())
            val requested = tvIntentRoute(next.getStringExtra(EXTRA_TV_SECTION), 0)
            assertEquals(route, initialTvRoute(null, requested))
            assertEquals(route, requested)
            assertTrue(isFinishing)
        }
        val items = JSONObject(snapshots.forLocale("en")).getJSONArray("items")
        summaryIds.indices.forEach { index ->
            val actionId = items.getJSONObject(index).getString("actionId")
            val cold = Robolectric.buildActivity(GenTvActionActivity::class.java, source(actionId)).create()
            cold.get().verifyRoute(routes[index])
            cold.destroy()
        }
        val controller = Robolectric.buildActivity(GenTvActionActivity::class.java, source(null)).create()
        val activity = controller.get()
        activity.verifyRoute(TvRoute.Home)
        ids.forEachIndexed { index, id ->
            controller.newIntent(source("open:$id"))
            activity.verifyRoute(routes[index])
        }
        for (id in listOf(null, "", "open:audio", "open:music ", "OPEN:FILES", "open:../video")) {
            controller.newIntent(source(id))
            activity.verifyRoute(TvRoute.Home)
        }
        controller.newIntent(source("open:music", Intent.ACTION_MAIN))
        activity.verifyRoute(TvRoute.Home)
        assertEquals(TvRoute.Home, initialTvRoute(null, tvIntentRoute(null, 0)))
        controller.destroy()
    }
}
