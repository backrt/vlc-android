package org.videolan.television.showcase

import android.content.Context
import android.net.Uri

internal class DebugShowcaseCatalog(
    private val images: DebugShowcaseArtwork,
    private val chinese: Boolean,
) : TvShowcaseCatalog {
    private fun text(en: String, zh: String) = if (chinese) zh else en

    override val enabled = true

    override val labels = ShowcaseLabels(
        featured = text("Featured library", "精选片库"),
        albums = text("Atmospheric albums", "氛围专辑"),
        directory = "NAS-Home / Movies",
        protocols = listOf(text("All devices", "全部设备"), text("SMB shares", "SMB 共享"),
            text("Local & USB", "本地与 USB"), "WebDAV", "UPnP"),
        toastPrefix = text("Showcase", "展示样例"),
    )

    private fun movie(
        id: String, title: String, titleZh: String, art: String, year: Int,
        hours: Int, minutes: Int, badge: String, synopsis: String, synopsisZh: String,
    ): ShowcaseMedia {
        val duration = text("${hours}h ${minutes}m", "${hours}小时${minutes}分")
        return ShowcaseMedia(id, text(title, titleZh), "$year · $duration · $badge", art, badge,
            text(synopsis, synopsisZh), originalTitle = title, year = year,
            durationMs = (hours * 60L + minutes) * 60_000L)
    }

    private val films = listOf(
        movie("dune-2", "Dune: Part Two", "沙丘：第二部", "dune", 2024, 2, 46, "4K · HDR10 · ATMOS",
            "Paul joins Chani and the Fremen on a path of revenge. In the desert, he must choose between love and the fate of the universe.",
            "保罗·厄崔迪与弗雷曼人携手踏上复仇之路，在无垠沙海与命运预言之间做出终极抉择。"),
        movie("blade-runner", "Blade Runner 2049", "银翼杀手 2049", "cyberpunk", 2017, 2, 44, "4K HDR",
            "A discovery sends a young blade runner through a rain-soaked city in search of an officer long missing.",
            "一场意外发现让年轻的银翼杀手穿过雨夜都市，寻找失踪多年的前辈。"),
        movie("interstellar", "Interstellar", "星际穿越", "orbit", 2014, 2, 49, "4K HDR",
            "With Earth running out of time, a crew crosses a wormhole in search of a new home.",
            "地球的时间正在耗尽，一支探险小队穿越虫洞，寻找人类的新家园。"),
        movie("oppenheimer", "Oppenheimer", "奥本海默", "amber", 2023, 3, 0, "4K HDR",
            "A physicist leads a secret wartime project and lives with the consequences of what he helped build.",
            "一位物理学家主持秘密战时计划，并在余生面对由此改变的世界。"),
        movie("dune", "Dune", "沙丘", "dune", 2021, 2, 35, "ATMOS",
            "An heir travels to Arrakis, where control of the desert will shape the future of his family.",
            "家族继承人踏上厄拉科斯，沙漠的命运也将左右他的未来。"),
        movie("spirited", "Spirited Away", "千与千寻", "bridge", 2001, 2, 5, "1080P",
            "A girl crosses into the spirit world and takes a job at a bathhouse to save her parents.",
            "少女误入神灵世界，在汤屋工作以寻找拯救父母的办法。"),
    )

    private val fictionalFilms = listOf(
        Triple("Night Transit", "夜行列车", "cyberpunk"), Triple("Beyond the Eclipse", "蚀影之外", "orbit"),
        Triple("Copper Sky", "铜色天幕", "amber"), Triple("The Last Crossing", "最后的渡口", "bridge"),
        Triple("Salt and Sand", "盐与沙", "dune"), Triple("Blue Hours", "蓝调时分", "jazz"),
        Triple("Far Signal", "远方信号", "orbit"), Triple("City of Rain", "雨之城", "cyberpunk"),
        Triple("Lantern Season", "灯火之季", "bridge"), Triple("West of Dawn", "黎明以西", "amber"),
    ).mapIndexed { index, (en, zh, art) ->
        movie("film-$index", en, zh, art, 2016 + index, 1 + index % 2, 20 + index * 3,
            listOf("4K HDR", "ATMOS", "1080P")[index % 3],
            "An unexpected encounter changes the course of a journey.", "一场意外的相遇改变了旅程的方向。")
    }

    override val videos = films + fictionalFilms
    override val featured = videos.take(10)
    override val continueWatching = listOf(
        films[1], films[2], films[3], films[4], films[0], films[5], fictionalFilms[0], fictionalFilms[1],
    ).mapIndexed { index, film ->
        val remaining = listOf(57, 108, 79, 96, 48, 33, 61, 20)[index]
        film.copy(progress = listOf(0.56f, 0.25f, 0.49f, 0.36f, 0.71f, 0.74f, 0.32f, 0.82f)[index],
            resumeLabel = text("Continue watching · $remaining min left", "继续观看 · 剩余 $remaining 分钟"))
    }

    private val albumTitles = listOf(
        "Midnight City Lights", "Blue Hour Sessions", "After the Rain", "Slow Orbit", "Desert Frequencies",
        "Red Lanterns", "Night Service", "City Windows", "Amber Notes", "Quiet Signals", "Distant Stations", "Last Light",
    )
    private val albumTitlesZh = listOf(
        "午夜城市灯火", "蓝调时分", "雨后", "慢速轨道", "沙漠频率", "红灯笼",
        "午夜班次", "城市窗景", "琥珀音符", "寂静信号", "远方车站", "最后一束光",
    )
    override val music = albumTitles.mapIndexed { index, title ->
        val artist = listOf("Miles Horizon", "Aria Chen", "The Glass Trio", "Jun Park")[index % 4]
        val art = listOf("jazz", "cyberpunk", "jazz", "orbit", "amber", "bridge")[index % 6]
        ShowcaseMedia("album-$index", text(title, albumTitlesZh[index]), "$artist · ${2024 - index % 5}", art)
    }
    override val artists = listOf(
        "Miles Horizon", "Aria Chen", "The Glass Trio", "Jun Park", "The Alleys", "Amber Fields",
        "Late Night Trio", "Lumen", "Northbound", "Echo Lake", "April Haze", "Blue Circuit",
    ).mapIndexed { index, name ->
        val count = 2 + index % 6
        ShowcaseMedia("artist-$index", name, text("$count albums", "$count 张专辑"), music[index].art)
    }

    override val albums = music.take(8)

    override val devices = listOf(
        ShowcaseDevice("nas", "NAS-Home", "SMB v3 · 192.168.1.10", ShowcaseProtocol.Smb,
            text("Online", "在线"), 0.64f, text("64% used", "已用 64%")),
        ShowcaseDevice("usb", text("Living Room Drive", "客厅移动硬盘"),
            text("USB 3.0 · 1.4 TB free", "USB 3.0 · 1.4 TB 可用"), ShowcaseProtocol.Local),
        ShowcaseDevice("webdav", text("Aliyun Drive WebDAV", "阿里云盘 WebDAV"), "WebDAV",
            ShowcaseProtocol.WebDav, text("Connected", "已连接")),
        ShowcaseDevice("upnp", text("Living Room Media Server", "客厅媒体服务器"), "UPnP / DLNA",
            ShowcaseProtocol.Upnp, text("Online", "在线")),
    )

    override val folders = listOf(
        ShowcaseFolder("4k", text("4K Collection", "4K 原盘收藏"), text("24 films", "24 部影片"),
            listOf("dune", "cyberpunk", "amber")),
        ShowcaseFolder("series", text("Popular Series", "热门剧集"), text("12 series", "12 部剧集"),
            listOf("orbit", "bridge", "jazz")),
    )

    override val directory = listOf(films[3], films[5], films[0], films[1], films[2], films[4])
        .zip(listOf("74.2", "18.6", "81.4", "62.4", "53.2", "68.1")) { film, size ->
            film.copy(detail = "MKV · $size GB")
        }

    override val streams = listOf(
        ShowcaseStream("hdr", text("4K HDR Demo Channel", "4K HDR 演示频道"), "HLS"),
        ShowcaseStream("cctv", text("CCTV-4K Ultra HD", "CCTV-4K 超高清"), "M3U8"),
        ShowcaseStream("nasa", "NASA TV UHD", "HLS"),
        ShowcaseStream("jazz", text("Midnight Jazz Radio", "午夜爵士电台"), "AAC"),
        ShowcaseStream("ocean", text("Ocean Live", "海洋直播"), "DASH"),
        ShowcaseStream("city", text("City Nights", "城市夜景"), "RTSP"),
    )

    override fun detail(id: String): ShowcaseDetail? {
        val movie = continueWatching.firstOrNull { it.id == id } ?: videos.firstOrNull { it.id == id } ?: return null
        val file = when (id) {
            "blade-runner" -> "Blade.Runner.2049.2160p.mkv"
            else -> movie.originalTitle.orEmpty().replace(Regex("[^A-Za-z0-9]+"), ".").trim('.') + ".mkv"
        }
        val size = directory.firstOrNull { it.id == id }?.detail?.substringAfter(" · ")
            ?: if (id == "blade-runner") "62.4 GB" else "24.8 GB"
        val chapters = if (id == "blade-runner") listOf(
            chapter("Prologue: The Farm", "序幕：荒野农庄", 0, "amber"),
            chapter("Rain over Los Angeles", "洛杉矶雨夜", 28, "cyberpunk"),
            chapter("Memory Vault", "废墟记忆库", 64, "dune"),
            chapter("The Seawall", "海堤终局", 102, "bridge"),
            chapter("A Distant Signal", "远方信号", 126, "orbit"),
            chapter("Final Light", "终章：余光", 152, "cyberpunk"),
        ) else listOf(
            chapter("Opening", "序幕", 0, movie.art),
            chapter("Departure", "启程", 16, "amber"),
            chapter("The Crossing", "穿越", 32, "orbit"),
            chapter("A Turning Point", "转折", 51, "cyberpunk"),
            chapter("The Return", "归途", 66, "bridge"),
            chapter("Finale", "终章", 78, movie.art),
        )
        val specs = if (id == "blade-runner") text(
            "2017 · 2h 44m · 4K UHD · HDR10 · TrueHD 7.1 · External ASS subtitles",
            "2017 · 2小时44分 · 4K UHD · HDR10 · TrueHD 7.1 · 外挂字幕 ASS",
        ) else movie.detail
        val genre = when (id) {
            "spirited" -> text("Animation", "动画")
            "oppenheimer" -> text("Biography", "传记")
            else -> text("Science fiction", "科幻")
        }
        return ShowcaseDetail(movie, genre, specs, "SMB://NAS-Home/Movies/$file", size, chapters,
            (directory + featured).distinctBy { it.id }.filterNot { it.id == id }.take(6))
    }

    private fun chapter(en: String, zh: String, minutes: Long, art: String) =
        ShowcaseChapter(text(en, zh), minutes * 60_000L, art)

    private val audioTracks by lazy(LazyThreadSafetyMode.NONE) {
        val titles = listOf("Midnight City Lights", "Blue Velvet Rain", "Neon Reflections", "Quiet Harbor", "Afterglow")
        val localized = listOf("午夜城市灯火", "蓝绒雨", "霓虹倒影", "静谧港湾", "暮色余光")
        val musicians = listOf("Miles Horizon", "Miles Horizon", "Aria Chen", "The Glass Trio", "Miles Horizon")
        val covers = listOf("jazz", "cyberpunk", "cyberpunk", "bridge", "amber")
        val durations = listOf(342L, 255L, 238L, 370L, 284L)
        music.mapIndexed { index, item ->
            val lyrics = if (chinese) listOf(
                "雨停以后，街灯还亮着", "一束微光落在窗前", "让脚步跟着夜的节拍", "把未说完的话留给黎明",
                "当远处的钟声慢慢散去", "我们仍在同一条街上",
            ) else listOf(
                "After the rain, the streetlights stay", "A single window holds the glow",
                "We let our footsteps find the night", "And leave the words for dawn to know",
                "As distant bells dissolve in blue", "This quiet street still leads to you",
            )
            ShowcaseTrack(
                item.id, if (index in titles.indices) text(titles[index], localized[index]) else item.title,
                musicians.getOrElse(index) { artists[index].title },
                text("Nocturne Sessions", "夜曲现场"), covers.getOrElse(index) { item.art },
                durations.getOrElse(index) { 225L + index * 13 } * 1000L,
                if (index == 0) lyrics else lyrics.drop(2) + lyrics.take(2),
            )
        }
    }

    override fun audio(id: String): ShowcaseAudio? {
        val albumIndex = music.indexOfFirst { it.id == id }
        if (albumIndex == 0) return ShowcaseAudio(audioTracks, 0)
        if (albumIndex > 0) {
            val tracks = audioTracks.mapIndexed { index, track ->
                if (index == albumIndex) track.copy(album = music[index].title) else track
            }
            return ShowcaseAudio(tracks, albumIndex)
        }
        val artistIndex = artists.indexOfFirst { it.id == id }
        if (artistIndex < 0) return null
        val artist = artists[artistIndex].title
        val firstTrack = audioTracks.indexOfFirst { it.artist == artist }
        if (firstTrack >= 0) return ShowcaseAudio(audioTracks, firstTrack)
        val tracks = audioTracks.mapIndexed { index, track ->
            if (index == artistIndex) track.copy(artist = artist) else track
        }
        return ShowcaseAudio(tracks, artistIndex)
    }

    override suspend fun audioDemoUri(context: Context): Uri? = DebugShowcasePlayback.audioUri(context)

    override suspend fun playDemo(context: Context, fromStart: Boolean): Boolean =
        DebugShowcasePlayback.play(context, fromStart)

    override fun artwork(id: String, hero: Boolean) = images.get(id, hero)
}
