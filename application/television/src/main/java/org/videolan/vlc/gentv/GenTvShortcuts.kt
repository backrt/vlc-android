package org.videolan.vlc.gentv

import android.content.ComponentName
import androidx.annotation.DrawableRes
import org.json.JSONArray
import org.json.JSONObject
import org.videolan.television.R
import org.videolan.television.ui.TvSection
import org.videolan.tools.LocaleUtils

private enum class Language(val tag: String, val title: String, val subtitle: String) {
    Simplified("zh", "VLC 社区版", "快捷入口"),
    Traditional("zh-Hant", "VLC 社區版", "快捷入口"),
    English("en", "VLC Community", "Quick Shortcuts");

    companion object {
        fun resolve(tag: String?): Language {
            val locale = LocaleUtils.getLocaleFromString(tag.orEmpty().take(128).trim())
            return when {
                locale.language != "zh" -> English
                locale.script == "Hans" -> Simplified
                locale.script == "Hant" || locale.country in listOf("TW", "HK", "MO") -> Traditional
                else -> Simplified
            }
        }
    }
}

/** This closed list is both the public catalogue and the only set of accepted actions. */
internal enum class GenTvShortcut(
    val id: String, @DrawableRes val button: Int, val section: TvSection,
    val simplified: Pair<String, String>, val traditional: Pair<String, String>, val english: Pair<String, String>,
) {
    Video("video", R.drawable.gentv_btn_video, TvSection.MOVIES,
        "影视片库" to "本地影片与剧集", "影視片庫" to "本地影片與劇集", "Movies & TV" to "Local videos & shows"),
    Music("music", R.drawable.gentv_btn_music, TvSection.MUSIC,
        "音乐专辑" to "专辑、艺人、曲目", "音樂專輯" to "專輯、藝人、曲目", "Music Albums" to "Albums, artists & tracks"),
    Files("files", R.drawable.gentv_btn_files, TvSection.SOURCES,
        "文件与 NAS" to "本地存储 · SMB · SFTP", "檔案與 NAS" to "本機儲存 · SMB · SFTP", "Files & NAS" to "Storage · SMB · SFTP"),
    Streams("streams", R.drawable.gentv_btn_streams, TvSection.STREAM,
        "网络串流" to "URL 直播与历史", "網路串流" to "URL 直播與歷史", "Network Streams" to "Live URLs & history"),
    AllMedia("all_media", R.drawable.gentv_btn_all_media, TvSection.ALL_LIBRARY,
        "全部媒体" to "统一浏览全部媒体库", "全部媒體" to "統一瀏覽全部媒體庫", "All Media" to "Browse full media library");

    val actionId = "open:$id"
}

internal class GenTvSnapshots(private val packageName: String) {
    private val activity = ComponentName(packageName, GenTvActionActivity::class.java.name).flattenToString()

    private fun GenTvShortcut.labels(language: Language) = when (language) {
        Language.Simplified -> simplified
        Language.Traditional -> traditional
        Language.English -> english
    }

    private val summaries = Language.entries.associateWith { language ->
        val items = JSONArray()
        // GHCP 1 summary has three slots. Omit artwork to avoid clipping on older launchers.
        for (shortcut in listOf(GenTvShortcut.Video, GenTvShortcut.Music, GenTvShortcut.Files)) {
            val (title, subtitle) = shortcut.labels(language)
            items.put(JSONObject()
                .text("id", shortcut.id)
                .text("actionId", shortcut.actionId)
                .text("title", title)
                .text("subtitle", subtitle)
                .text("activity", activity))
        }
        JSONObject()
            .put("protocolMajor", 1)
            .text("snapshotId", "vlc-summary-v1-${language.tag}")
            .text("template", "summary")
            .text("title", language.title)
            .text("subtitle", language.subtitle)
            .text("privacy", "public")
            .put("ttlSeconds", 300)
            .put("items", items).toString()
    }

    private val regular = Language.entries.associateWith { layout(it, FULL_HEIGHT + BOTTOM_PADDING) }
    private val compact = Language.entries.associateWith { layout(it, CARD_HEIGHT) }

    fun forLocale(tag: String?, layout: Int = 0, layoutHeightDp: Int = 259): String {
        val language = Language.resolve(tag)
        if (layout < 1) return summaries.getValue(language)
        return when {
            layoutHeightDp >= FULL_HEIGHT + BOTTOM_PADDING -> regular.getValue(language)
            layoutHeightDp in CARD_HEIGHT until FULL_HEIGHT -> compact.getValue(language)
            else -> layout(language, layoutHeightDp)
        }
    }

    private fun layout(language: Language, height: Int): String {
        val short = height < FULL_HEIGHT
        val buttonHeight = height.coerceIn(96, CARD_HEIGHT)
        val bottomPadding = if (short) 0 else (height - FULL_HEIGHT).coerceAtMost(BOTTOM_PADDING)
        val tier = if (short) "compact" else "regular"
        val rows = JSONArray()
        if (!short) rows.put(JSONObject().put("type", "row").put("width", "wrap").put("height", "wrap")
            .put("gap", 10).put("padding", JSONArray(listOf(4, 0, 0, 0)))
            .put("children", JSONArray().put(image(R.drawable.gentv_brand_mark, 28).put("alignY", "center"))
                .put(label(language.title, 22, "bold", "#FFFFFFFF").put("alignY", "center"))))
        val buttons = GenTvShortcut.entries.map { button(it, language, buttonHeight) }
        rows.put(JSONObject().put("type", "row").put("width", "fill").put("height", buttonHeight)
            .put("gap", 12).put("children", JSONArray(buttons)))
        val column = JSONObject().put("type", "column").put("width", "fill")
            .put("height", if (short) buttonHeight else "wrap")
            .put("alignY", if (short) "center" else "bottom").put("gap", 12)
            .put("padding", JSONArray(listOf(0, 0, 0, bottomPadding))).put("children", rows)
        val root = JSONObject().put("type", "box").put("width", "fill").put("height", "fill")
            .put("children", JSONArray().put(column))
        return JSONObject().put("protocolMajor", 1).put("snapshotId", "vlc-layout-v2-${language.tag}-$tier-$buttonHeight-$bottomPadding")
            .put("template", "layout").text("title", language.title).put("privacy", "public")
            .put("ttlSeconds", 300).put("items", JSONArray())
            .put("layout", JSONObject().put("level", 1).put("initialFocus", "video").put("root", root)).toString()
    }

    private fun button(shortcut: GenTvShortcut, language: Language, height: Int): JSONObject {
        val title = shortcut.labels(language).first
        val frost = image(R.drawable.gentv_card_frost_overlay)
        val icon = image(shortcut.button, 58).put("alignX", "center")
        val caption = label(title, 15, "medium", "#FCFFFFFF").put("alignX", "center").put("textAlign", "center")
        val content = JSONObject().put("type", "column").put("width", "wrap").put("height", "wrap")
            .put("alignX", "center").put("alignY", "center")
            .put("gap", 8).put("children", JSONArray().put(icon).put(caption))
        return JSONObject().put("type", "box").put("id", shortcut.id).put("weight", 1).put("height", height)
            .put("radius", 16).put("background", gradient("#DF464D5B", "#D9313744", "#E0252A36"))
            .put("border", JSONObject().put("width", 1.5).put("color", "#59FFFFFF"))
            .text("label", title).put("action", JSONObject().text("activity", activity).text("actionId", shortcut.actionId))
            .put("focus", JSONObject().put("scale", 1.05).put("ring", "#FFFFFFFF")
                .put("background", gradient("#F2C4CBD5", "#EC828B9A", "#EE5B6372")))
            .put("children", JSONArray().put(frost).put(content))
    }

    private fun gradient(vararg colors: String) = JSONObject().put("colors", JSONArray(colors.toList())).put("angle", 270)

    private fun image(@DrawableRes resource: Int, size: Int? = null) = JSONObject().put("type", "image")
        .put("src", "android.resource://$packageName/$resource").put("alpha", true)
        .put("width", size ?: "fill").put("height", size ?: "fill")
        .put("fit", if (size == null) "cover" else "contain")

    private fun label(title: String, size: Int, weight: String, color: String) = JSONObject().put("type", "text")
        .text("text", title).put("size", size).put("fontWeight", weight).put("color", color)
        .put("maxLines", 1).put("shadow", true)

    private fun JSONObject.text(key: String, value: String) = put(key, value.filterNot {
        it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069'
    })

    private companion object {
        const val CARD_HEIGHT = 132
        // GenTV 3.7.38 reserves its own focus inset. The 22sp CJK title measures up to 33dp.
        const val FULL_HEIGHT = 33 + 12 + CARD_HEIGHT
        const val BOTTOM_PADDING = 14
    }
}
