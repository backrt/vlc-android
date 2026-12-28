package org.videolan.television.metadata

import java.text.Normalizer
import java.util.Locale
import org.videolan.libvlc.util.Extensions

data class ParsedMediaFilename(
    val title: String,
    val aliases: List<String> = emptyList(),
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val imdbId: String? = null,
    val tmdbId: Int? = null,
    val skipOnline: Boolean = false,
) {
    val isTv: Boolean get() = season != null || episode != null
}

class MediaFilenameParser {
    fun parse(filename: String, parentName: String? = null, seriesDirectoryName: String? = null): ParsedMediaFilename {
        val stem = Normalizer.normalize(videoStem(filename), Normalizer.Form.NFKC)
        val file = parseName(stem)
        val parent = parentName?.let { parseName(Normalizer.normalize(it, Normalizer.Form.NFKC)) }
        val series = if (parent?.title.isNullOrBlank() && parent?.season != null) {
            seriesDirectoryName?.let { parseName(Normalizer.normalize(it, Normalizer.Form.NFKC)) }
        } else parent
        val useParent = file.title.isBlank() || (file.isTv &&
            (episodeLabel.matches(file.title) || episodePrefix.containsMatchIn(stem))) ||
            (file.episode != null && parent?.season != null && file.season == null &&
                file.title.all { it.isDigit() })
        // A title-matched folder can supply additional IDs, aliases and release year.
        val related = series?.takeIf {
            useParent || (it.title.isNotBlank() && (listOf(it.title) + it.aliases).any { parentTitle ->
                (listOf(file.title) + file.aliases).any { it.equals(parentTitle, true) }
            })
        }
        val title = if (useParent) related?.title?.takeIf(String::isNotBlank) ?: file.title else file.title
        return file.copy(
            title = title,
            aliases = (file.aliases + related?.aliases.orEmpty() + listOfNotNull(related?.title))
                .filter { it.isNotBlank() && !it.equals(title, true) }.distinct(),
            year = file.year ?: related?.year,
            season = file.season ?: parent?.season,
            imdbId = file.imdbId ?: related?.imdbId,
            tmdbId = file.tmdbId ?: related?.tmdbId,
            skipOnline = isRecording(stem) || title.isBlank() && file.imdbId == null &&
                file.tmdbId == null && related?.imdbId == null && related?.tmdbId == null,
        )
    }

    private fun parseName(name: String): ParsedMediaFilename {
        val imdb = imdbId.find(name)?.value?.lowercase()
        val tmdb = tmdbId.find(name)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
        val season = combined.find(name)?.groupValues?.get(1)?.toIntOrNull()
            ?: chineseSeason.find(name)?.groupValues?.get(1)?.let(::number)
            ?: seasonOnly.find(name)?.groupValues?.get(1)?.toIntOrNull()
        val episode = combined.find(name)?.groupValues?.get(2)?.toIntOrNull()
            ?: chineseEpisode.find(name)?.groupValues?.get(1)?.let(::number)
            ?: episodeOnly.find(name)?.groupValues?.get(1)?.toIntOrNull()
        var cleaned = name.replace(imdbId, " ").replace(tmdbId, " ")
            .replace(combined, " ").replace(chineseSeason, " ").replace(seasonOnly, " ")
            .replace(chineseEpisode, " ").replace(episodeOnly, " ")
            .replace(groupBrackets, " ").replace(groupTokens, " ")
        val tag = technical.find(cleaned)
        if (tag != null) {
            val prefix = cleaned.substring(0, tag.range.first).trimEnd()
            if (prefix.any { it.isLetterOrDigit() }) cleaned = prefix
        }
        cleaned = cleaned.replace(technical, " ").replace(emptyBrackets, " ")
        val yearMatch = years.findAll(cleaned).lastOrNull {
            val prefix = cleaned.substring(0, it.range.first)
            prefix.any(Char::isLetterOrDigit) ||
                (prefix.trimEnd().lastOrNull() in listOf('(', '[', '{') && (episode != null || season != null))
        }
        if (yearMatch != null) cleaned = cleaned.replaceRange(yearMatch.range, " / ")
        val titles = cleaned.split(aliasSeparator).flatMap { part ->
            bilingual.matchEntire(part.trim())?.groupValues?.drop(1)
                ?: bilingualReversed.matchEntire(part.trim())?.groupValues?.drop(1)
                ?: listOf(part)
        }.map { it.replace(titleSeparators, " ").trim(' ', '-', '[', ']', '(', ')', '{', '}', '【', '】') }
            .filter(String::isNotBlank).distinct()
        return ParsedMediaFilename(titles.firstOrNull().orEmpty(), titles.drop(1),
            yearMatch?.value?.toIntOrNull(), season, episode, imdb, tmdb)
    }

    private fun number(value: String): Int? {
        value.toIntOrNull()?.let { return it }
        val parts = value.split('十')
        fun digit(s: String) = s.singleOrNull()?.let { "零一二三四五六七八九".indexOf(if (it == '两') '二' else it) }?.takeIf { it >= 0 }
        return if (parts.size == 2) (digit(parts[0]) ?: 1) * 10 + (digit(parts[1]) ?: 0)
        else digit(value)
    }

    companion object {
        internal fun isVideo(filename: String): Boolean {
            val extension = filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return ".$extension" in Extensions.VIDEO
        }

        internal fun videoStem(filename: String): String =
            if (isVideo(filename)) filename.substringBeforeLast('.') else filename

        internal fun isRecording(filename: String) = recording.containsMatchIn(filename)

        private val episodePrefix = Regex("""(?i)^(?:S\d{1,3}[ ._-]*E(?:P)?\d+|EP?\d+|第[零一二三四五六七八九十两\d]+[集话話])(?=$|[ ._-])""")
        private val recording = Regex("""^(?:screen[ ._-]*(?:record(?:ing)?|capture)|screencast|录屏|屏幕录制|(?:IMG|VID|DSC|PXL|MVIMG|MVI)(?:[ _-]+|\d))(?:.*)""", RegexOption.IGNORE_CASE)
        private val imdbId = Regex("""(?i)(?<![a-z\d])tt\d+(?![a-z\d])""")
        private val tmdbId = Regex("""(?i)(?<![a-z\d])tmdb[- _:]\s*(\d+)(?!\d)""")
        private val combined = Regex("""(?i)(?<![a-z\d])S(\d{1,3})[ ._-]*E(?:P)?(\d{1,4})(?!\d)""")
        private val seasonOnly = Regex("""(?i)(?<![a-z\d])(?:S|Season[ ._-]+)(\d{1,3})(?![a-z\d])""")
        private val episodeOnly = Regex("""(?i)(?<![a-z\d])(?:EP?|Episode[ ._-]+)[ ._-]*(\d{1,4})(?![a-z\d])""")
        private val chineseSeason = Regex("""第\s*([0-9一二三四五六七八九十两]+)\s*季""")
        private val chineseEpisode = Regex("""第\s*([0-9一二三四五六七八九十两]+)\s*[集话話]""")
        private val episodeLabel = Regex("""(?i)(?:episode|ep|第)?\s*\d+\s*[集话話]?""")
        private val years = Regex("""(?<![a-zA-Z\d])(?:18[89]\d|19\d{2}|20\d{2})(?![a-zA-Z\d])""")
        private val groupBrackets = Regex("""(?i)[\[【(][^\]】)]{0,80}(?:字幕|压制|壓制|字幕組|字幕组|fansub|subtitles|内封|內封|中字|双语|雙語|简繁|簡繁|chs|cht|jpn|eng|vcb[- ]?studio|(?:nc|dbd|sakura)[- ]?raws|horriblesubs|subsplease|rarbg|yify|yts|eztv|cmct|mteam|beatrice|mkvcage)[^\]】)]{0,30}[\]】)]""")
        private val groupTokens = Regex("""(?i)(?:[-_. ](?:mteam|cmct|btschool|vcb-studio|rarbg|yify|yts|eztv|frds|chd|ntb|flux|ctrlhd|evo|sparks|fgt|nogrp)|\b(?:简繁|簡繁|内封|內封|中英双字|中英雙字|中字|双语字幕|雙語字幕))(?=$|[\s.\[\]】])""")
        private val technical = Regex("""(?i)(?<![a-z\d])(?:[248]k|\d{3,4}[pi]|uhd|fhd|blu[ ._-]?ray|b[dr]rip|bdremux|remux|web[ ._-]?(?:dl|rip)|hdtv|dvdrip|dolby[ ._-]?vision|dovi|hdr(?:10\+?|ip)?|hlg|imax|extended[ ._-]?(?:cut|edition)|(?:x|h[ ._-]?)26[45]|hevc|avc|av1|vp9|(?:8|10|12)[ ._-]?bit|atmos|true[ ._-]?hd|dts(?:[ ._-]?hd(?:[ ._-]?ma)?|[ ._-]?x)?|(?:ddp|eac3|dd|ac3)(?:[ ._-]?\d[ ._-]?\d)?|aac(?:[ ._-]?\d[ ._-]?\d)?|flac|multi[ ._-]?sub)(?![a-z\d])""")
        private val emptyBrackets = Regex("""\(\s*\)|\[\s*\]|\{\s*\}|【\s*】""")
        private val aliasSeparator = Regex("""\s*(?:/|\||又名\s*[:：]?|\baka\b)\s*|\s+[–—-]\s+""", RegexOption.IGNORE_CASE)
        private const val hanRange = """\u4E00-\u9FFF\u3400-\u4DBF\uF900-\uFAFF"""
        private val bilingual = Regex("""^([$hanRange][$hanRange ._·：:！？!？\-\d]*?)[ ._(\[]+([A-Za-z][^$hanRange]+)$""")
        private val bilingualReversed = Regex("""^([A-Za-z][^$hanRange]+?)[ ._(\[]+([$hanRange][$hanRange\d ·：:！？!？\-]*)[)\]]?$""")
        private val titleSeparators = Regex("""[._\s]+""")
    }
}
