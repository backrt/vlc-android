package org.videolan.television.showcase

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri

class ShowcaseStartupProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val resources = context?.applicationContext?.resources ?: return false
        val artwork = DebugShowcaseArtwork(resources)
        TvShowcaseCatalogProvider.create = { language ->
            artwork.awaitPreload()
            DebugShowcaseCatalog(artwork, chinese = language == "zh")
        }
        return true
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
