package org.videolan.television.metadata

import org.junit.Assert.*
import org.junit.Test
import org.videolan.television.util.tvRepositoryRoot

class MediaFilenameParserTest {
    private val parser = MediaFilenameParser()

    @Test fun bilingualTitleReleaseTagsAndIds() {
        val parsed = parser.parse("[字幕组] 星际穿越.Interstellar.2014.IMAX.2160p.BluRay.REMUX.HDR10+.DolbyVision.x265.10bit.TrueHD.Atmos-CHD.mkv",
            "星际穿越 (2014) [tt0816692] [tmdb-157336]")
        assertEquals("星际穿越", parsed.title)
        assertEquals(listOf("Interstellar"), parsed.aliases)
        assertEquals(2014, parsed.year)
        assertEquals("tt0816692", parsed.imdbId)
        assertEquals(157336, parsed.tmdbId)
        assertFalse(parsed.isTv)
    }

    @Test fun threeEpisodeFormsAndSeasonFolder() {
        assertEquals(1, parser.parse("Foundation.S01E02.1080p.WEB-DL.H264.DDP5.1.mkv").season)
        assertEquals(2, parser.parse("Foundation.S01E02.1080p.WEB-DL.H264.DDP5.1.mkv").episode)
        assertEquals(2, parser.parse("三体 第1季第2集 4K HEVC DTS-HD.mkv").episode)
        assertEquals(12, parser.parse("三体 第一季第十二集.mkv").episode)
        val parsed = parser.parse("EP02.mkv", "Season 01", "Foundation (2021)")
        assertEquals("Foundation", parsed.title)
        assertEquals(1, parsed.season)
        assertEquals(2, parsed.episode)
        assertEquals(2021, parsed.year)
    }

    @Test fun recordingAndCameraNamesDoNotBecomeMatches() {
        listOf("screen_recording_20240101.mp4", "IMG_2048.MOV", "VID_20241201_071723.mp4",
            "屏幕录制2021.mp4").forEach { assertTrue(it, parser.parse(it).skipOnline) }
        assertFalse(parser.parse("Screen Test (1965).mp4").skipOnline)
    }

    @Test fun englishAndNumericTitlesKeepMeaningfulNumbers() {
        assertEquals("1917", parser.parse("1917.2019.WEB-DL.AAC.mkv").title)
        assertEquals("1917", parser.parse("1917.1080p.mkv").title)
        assertEquals("2001 A Space Odyssey", parser.parse("2001.A.Space.Odyssey.1968.BRRip.mkv").title)
        assertEquals("Dune", parser.parse("Dune (2021) 【中英双字】.mkv").title)
    }

    @Test fun emptyBracketsAreRemovedWithinTitles() {
        assertEquals("A B C D E", parser.parse("A [] B { } C () D 【 】 E.mkv").title)
    }

    @Test fun televisionSourcesDoNotUseUnicodeRegexProperties() {
        val root = tvRepositoryRoot().resolve("application/television/src/main/java")
        val propertyPrefix = "\\" + "p{"
        val violations = root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (line.contains(propertyPrefix, ignoreCase = true)) {
                        "${file.relativeTo(root).invariantSeparatorsPath}:${index + 1}"
                    } else null
                }
            }
            .toList()

        assertTrue("Unicode regex properties found in:\n${violations.joinToString("\n")}", violations.isEmpty())
    }

    @Test fun tvRegexPatternsEscapeLiteralBracketsForAndroidIcu() {
        val root = tvRepositoryRoot().resolve("application/television/src/main/java/org/videolan/television")
        val directories = listOf("metadata", "ui/nativeview", "ui/preferences", "update", "util")
        val extensionCall = """\.\s*toRegex\s*\("""
        val calls = Regex("""\b(?:Regex|Pattern\s*\.\s*compile)\s*\(\s*(?:pattern\s*=\s*)?|$extensionCall""")
        val stringLiteral = """(?:(?>"{3}([\s\S]*?)"{3})|"((?:\\.|[^"\\\r\n])*)")"""
        val argument = Regex("""$stringLiteral(?=\s*[,)])""")
        val receiver = Regex("""$stringLiteral\s*(?=$extensionCall)""")
        val failures = mutableListOf<String>()
        var checked = 0

        for (directory in directories) {
            val folder = root.resolve(directory)
            assertTrue("Missing source directory $folder", folder.isDirectory)
            for (file in folder.walkTopDown().filter { it.isFile && it.extension == "kt" }) {
                val source = file.readText()
                val literalReceivers by lazy { receiver.findAll(source).associateBy { it.range.last + 1 } }
                for (call in calls.findAll(source)) {
                    val literal = if (call.value.startsWith('.')) {
                        literalReceivers[call.range.first]
                    } else {
                        argument.matchAt(source, call.range.last + 1)
                    }
                    val line = source.take(call.range.first).count { it == '\n' } + 1
                    val location = "${file.relativeTo(root).invariantSeparatorsPath}:$line"
                    if (literal == null) {
                        failures += "$location: unable to check regex pattern statically"
                        continue
                    }
                    checked++
                    val pattern = if (literal.value.startsWith("\"\"\"")) {
                        literal.groupValues[1]
                    } else {
                        decodeKotlinString(literal.groupValues[2])
                    }
                    val bracket = unescapedRegexBracket(pattern)
                    if (bracket != null) failures += "$location: unescaped '${bracket.value}' in $pattern"
                }
            }
        }

        assertTrue("Android ICU regex syntax failures:\n${failures.joinToString("\n")}", failures.isEmpty())
        assertTrue("No TV regex patterns were checked", checked > 0)
    }

    @Test fun mediaKeysOmitAuthenticationAndUnifyFileAndTreeForms() {
        assertEquals(MediaKey.from("/mnt/movies/Star Trek.mkv"), MediaKey.from("file:///mnt/movies/Star%20Trek.mkv"))
        assertEquals("smb://server/Movies/Film.mkv",
            MediaKey.from("smb://name:password@SERVER/Movies/./Film.mkv?token=secret#tag")?.value)
        assertEquals(MediaKey.from("content://provider/document/usb%3AFilm.mkv"),
            MediaKey.from("content://provider/tree/usb%3A/document/usb%3AFilm.mkv"))
    }

    private fun decodeKotlinString(value: String): String = Regex("""\\(?:u([0-9a-fA-F]{4})|(.))""").replace(value) { escape ->
        escape.groups[1]?.value?.toInt(16)?.toChar()?.toString() ?: when (val char = escape.groupValues[2].single()) {
            'b' -> "\b"
            't' -> "\t"
            'n' -> "\n"
            'r' -> "\r"
            else -> char.toString()
        }
    }

    // Skip regex escapes, quoted text and repetition counts before checking the delimiters.
    private fun unescapedRegexBracket(pattern: String): MatchResult? {
        val tokens = Regex("""\\Q[\s\S]*?(?:\\E|\z)|\\(?:[pPxN]\{[^}]+\}|[\s\S])|\{[0-9]+(?:,[0-9]*)?\}|[\[\]{}]""")
        var classDepth = 0
        for (token in tokens.findAll(pattern)) {
            when (token.value.first()) {
                '[' -> classDepth++
                ']' -> if (classDepth == 0) return token else classDepth--
                '{' -> if (classDepth > 0 || token.value == "{") return token
                '}' -> return token
            }
        }
        return null
    }
}
