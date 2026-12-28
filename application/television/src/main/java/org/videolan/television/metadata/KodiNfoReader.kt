package org.videolan.television.metadata

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2

internal data class KodiNfo(
    val metadata: PosterMetadata,
    val isTv: Boolean,
    val isEpisode: Boolean,
    val poster: List<String>,
    val backdrop: List<String>,
)

internal object KodiNfoReader {
    const val MAX_SIZE = 512 * 1024

    fun read(input: InputStream): KodiNfo? = try {
        val handler = NfoHandler()
        val reader = SAXParserFactory.newInstance().newSAXParser().xmlReader
        // Fail closed even on parsers that do not implement the optional Xerces features.
        reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler)
        reader.entityResolver = handler
        reader.contentHandler = handler
        reader.errorHandler = handler
        reader.parse(InputSource(LimitedInput(input)))
        handler.result()
    } catch (_: SAXException) {
        null
    } catch (_: ParserConfigurationException) {
        null
    } catch (_: IOException) {
        null
    }

    private class LimitedInput(input: InputStream) : FilterInputStream(input) {
        private var remaining = MAX_SIZE
        override fun read(): Int = super.read().also { if (it >= 0 && --remaining < 0) tooLarge() }
        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            val count = super.read(bytes, offset, minOf(length, remaining + 1))
            if (count > 0) remaining -= count
            if (remaining < 0) tooLarge()
            return count
        }

        private fun tooLarge(): Nothing = throw IOException("NFO exceeds 512 KiB")
    }

    private class NfoHandler : DefaultHandler2() {
        private data class Tag(val name: String, val type: String?, val max: Float?, val text: StringBuilder)
        private val stack = mutableListOf<Tag>()
        private val values = mutableMapOf<String, String>()
        private val genres = mutableListOf<String>()
        private val posters = mutableListOf<String>()
        private val backdrops = mutableListOf<String>()
        private var root = ""
        private var rating: Float? = null

        override fun startDTD(name: String?, publicId: String?, systemId: String?) {
            throw SAXException("DTD is disabled")
        }

        override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
            throw SAXException("External entities are disabled")

        override fun resolveEntity(name: String?, publicId: String?, baseURI: String?, systemId: String?): InputSource =
            throw SAXException("External entities are disabled")

        override fun startElement(uri: String?, localName: String?, qName: String, attrs: Attributes) {
            val name = qName.lowercase()
            if (stack.isEmpty()) root = name
            if (stack.size >= 24) throw SAXException("NFO nesting exceeds limit")
            stack.add(Tag(name, attrs.getValue("type") ?: attrs.getValue("aspect"),
                attrs.getValue("max")?.toFloatOrNull(), StringBuilder()))
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            stack.lastOrNull()?.text?.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val tag = stack.removeAt(stack.lastIndex)
            val value = tag.text.toString().trim().takeIf(String::isNotEmpty) ?: return
            val parent = stack.lastOrNull()
            when {
                tag.name == "value" && parent?.name == "rating" ->
                    acceptRating(value, parent.max ?: 10f)
                tag.name == "thumb" && parent?.name == "fanart" -> backdrops.add(value)
                parent?.name == "art" && tag.name == "poster" -> posters.add(value)
                parent?.name == "art" && tag.name in listOf("fanart", "backdrop") -> backdrops.add(value)
                stack.size != 1 -> Unit
                tag.name == "rating" -> acceptRating(value, tag.max ?: 10f)
                tag.name == "genre" && genres.size < 32 -> genres.add(value.take(80))
                tag.name == "uniqueid" && tag.type.equals("imdb", true) -> save("imdbid", value)
                tag.name == "uniqueid" && tag.type.equals("tmdb", true) -> save("tmdbid", value)
                tag.name == "thumb" && tag.type in listOf(null, "poster") -> posters.add(value)
                tag.name == "thumb" && tag.type in listOf("fanart", "backdrop") -> backdrops.add(value)
                tag.name == "fanart" || tag.name == "backdrop" -> backdrops.add(value)
                tag.name in fields -> save(tag.name, value)
            }
        }

        private fun save(key: String, value: String) {
            val limit = if (key == "plot" || key == "outline") 24_000 else 512
            values.getOrPut(key) { value.take(limit) }
        }

        private fun acceptRating(value: String, max: Float) {
            if (rating == null && max.isFinite() && max > 0) {
                rating = value.toFloatOrNull()?.takeIf { it in 0f..max }?.let { it / max * 10 }
            }
        }

        fun result(): KodiNfo? {
            if (root !in listOf("movie", "tvshow", "episodedetails")) return null
            val imdb = (values["imdbid"] ?: values["imdb_id"] ?: values["id"])?.lowercase()
                ?.takeIf { imdbPattern.matches(it) }
            val year = (values["year"] ?: values["premiered"] ?: values["aired"])?.take(4)
                ?.toIntOrNull()?.takeIf { it in 1880..2099 }
            return KodiNfo(PosterMetadata(values["title"], values["originaltitle"], year, rating,
                genres.distinct(), values["plot"] ?: values["outline"], imdb,
                (values["tmdbid"] ?: values["tmdb_id"])?.toIntOrNull()?.takeIf { it > 0 },
                values["season"]?.toIntOrNull()?.takeIf { it >= 0 },
                values["episode"]?.toIntOrNull()?.takeIf { it >= 0 }),
                root != "movie", root == "episodedetails", posters.take(24), backdrops.take(24))
        }

        companion object {
            val fields = setOf("title", "originaltitle", "year", "premiered", "aired", "plot", "outline",
                "imdbid", "imdb_id", "tmdbid", "tmdb_id", "id", "season", "episode")
            val imdbPattern = Regex("tt\\d+")
        }
    }
}
