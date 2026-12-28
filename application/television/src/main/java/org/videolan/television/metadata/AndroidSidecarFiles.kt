package org.videolan.television.metadata

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.util.ArrayDeque

internal class AndroidSidecarFiles(private val resolver: ContentResolver) : LocalSidecarFiles() {
    override fun locate(media: PosterMedia): SidecarLocation? = try {
        if (!media.location.startsWith("content:", true)) super.locate(media) else locateDocument(media)
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun locateDocument(media: PosterMedia): SidecarLocation? {
        val uri = Uri.parse(media.location)
        val id = documentId(uri) ?: return null
        val embeddedTree = treeId(uri)
        val grants = resolver.persistedUriPermissions.asSequence().filter {
            it.isReadPermission && it.uri.authority == uri.authority
        }.map { it.uri }.filter { embeddedTree == null || treeId(it) == embeddedTree }
        for (tree in grants) {
            val root = treeId(tree) ?: continue
            val ids = parentIds(tree, root, id) ?: continue
            val doc = document(tree, id)
            val leaf = readDocument(doc) ?: continue
            val parents = ids.dropLast(1).asReversed().take(3).map {
                readDocument(document(tree, it)) ?: return@map SidecarEntry(
                    it.substringAfterLast('/').substringAfterLast(':'), document(tree, it).toString(),
                    null, null, directory = true,
                )
            }
            return SidecarLocation(leaf, parents)
        }
        return null
    }

    private fun parentIds(tree: Uri, root: String, id: String): List<String>? {
        if (root == id) return listOf(id)
        if (tree.authority == "com.android.externalstorage.documents") {
            val prefix = if (root.endsWith(':')) root else "$root/"
            if (!id.startsWith(prefix)) return null
            var current = root
            return listOf(root) + id.removePrefix(prefix).split('/').map { name ->
                if (name.isBlank() || name == "." || name == "..") return null
                current += (if (current.endsWith(':')) "" else "/") + name
                current
            }
        }
        synchronized(anatomies) {
            val ancestry = anatomies.getOrPut(tree.toString()) { mutableMapOf() }
            pathFrom(root, id, ancestry)?.let { return it }
            if (Build.VERSION.SDK_INT >= 26) {
                val path = fileOperation {
                    try {
                        DocumentsContract.findDocumentPath(resolver, document(tree, id))?.path
                    } catch (_: IllegalArgumentException) { null }
                    catch (_: UnsupportedOperationException) { null }
                }
                if (path?.firstOrNull() == root && path.lastOrNull() == id) {
                    path.zipWithNext().forEach { (parent, child) -> ancestry[child] = parent }
                    return path
                }
            }
            // Older providers may use opaque IDs with no parent lookup. Bound the tree walk.
            val pending = ArrayDeque<String>().apply { add(root) }
            val visited = mutableSetOf<String>()
            while (pending.isNotEmpty() && visited.size < 64 && ancestry.size < 12_000) {
                val folder = pending.removeFirst()
                if (!visited.add(folder)) continue
                val folderUri = document(tree, folder)
                val children = readChildren(folderUri) ?: continue
                discovered[folderUri.toString()] = Discovered(System.currentTimeMillis(), children)
                for (entry in children) {
                    val child = documentId(Uri.parse(entry.location)) ?: continue
                    if (child == root || child == folder) continue
                    ancestry.getOrPut(child) { folder }
                    if (entry.directory && pending.size < 128) pending.add(child)
                }
                pathFrom(root, id, ancestry)?.let { return it }
            }
        }
        return null
    }

    private fun pathFrom(root: String, id: String, ancestry: Map<String, String>): List<String>? {
        val path = generateSequence(id) { if (it == root) null else ancestry[it] }.take(96).toList()
        return path.takeIf { it.last() == root }?.asReversed()
    }

    override fun list(directory: SidecarEntry): List<SidecarEntry>? {
        if (!directory.location.startsWith("content:")) return super.list(directory)
        val uri = Uri.parse(directory.location)
        val found = synchronized(anatomies) { discovered.remove(uri.toString()) }
        val entries = found?.takeIf { System.currentTimeMillis() - it.time in 0..5_000 }?.entries
            ?: readChildren(uri) ?: return null
        val parent = documentId(uri) ?: return entries
        val tree = treeId(uri) ?: return entries
        synchronized(anatomies) {
            val treeUri = DocumentsContract.buildTreeDocumentUri(uri.authority, tree).toString()
            val ancestry = anatomies.getOrPut(treeUri) { mutableMapOf() }
            if (ancestry.size > 12_000) ancestry.clear()
            entries.forEach { documentId(Uri.parse(it.location))?.let { id -> ancestry[id] = parent } }
        }
        return entries
    }

    override fun open(entry: SidecarEntry) =
        if (entry.location.startsWith("content:")) resolver.openInputStream(Uri.parse(entry.location))
        else super.open(entry)

    private fun readDocument(uri: Uri): SidecarEntry? = resolver.query(uri, fields, null, null, null)?.use {
        if (it.moveToFirst()) entry(it, uri) else null
    }

    private fun readChildren(uri: Uri): List<SidecarEntry>? {
        val id = documentId(uri) ?: return null
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, id)
        return resolver.query(children, fields, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val child = cursor.getString(0) ?: continue
                    entry(cursor, document(uri, child))?.let(::add)
                }
            }
        }
    }

    private fun entry(cursor: Cursor, uri: Uri): SidecarEntry? {
        val name = cursor.getString(1) ?: return null
        return SidecarEntry(name, uri.toString(), cursor.number(3), cursor.number(4),
            cursor.getString(2) == Document.MIME_TYPE_DIR)
    }

    private fun Cursor.number(index: Int) = if (isNull(index)) null else getLong(index).takeIf { it >= 0 }

    private fun document(tree: Uri, id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)
    private fun documentId(uri: Uri) = try { DocumentsContract.getDocumentId(uri) } catch (_: IllegalArgumentException) { null }
    private fun treeId(uri: Uri) = try { DocumentsContract.getTreeDocumentId(uri) } catch (_: IllegalArgumentException) { null }

    private data class Discovered(val time: Long, val entries: List<SidecarEntry>)
    private val discovered = object : LinkedHashMap<String, Discovered>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Discovered>?) = size > 16
    }

    private val anatomies = object : LinkedHashMap<String, MutableMap<String, String>>(8, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MutableMap<String, String>>?) = size > 12
    }

    companion object {
        private val fields = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
    }
}
