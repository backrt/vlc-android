package org.videolan.television.ui.nativeview

import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.vlc.R

fun Int.getSortItemDescriptor(isCurrentSort: Boolean) = when (this) {
    Medialibrary.TrackId -> SortItemDescriptor(this, R.string.sortby_track, R.string.ascending, R.string.descending, R.drawable.ic_sort_track, isCurrentSort)
    Medialibrary.SORT_ALPHA -> SortItemDescriptor(
        this,
        R.string.sortby_name,
        R.string.sort_alpha_asc,
        R.string.sort_alpha_desc,
        R.drawable.ic_sort_alpha,
        isCurrentSort
    )

    Medialibrary.SORT_FILENAME -> SortItemDescriptor(
        this,
        R.string.sortby_filename,
        R.string.sort_alpha_asc,
        R.string.sort_alpha_desc,
        R.drawable.ic_sort_filename,
        isCurrentSort
    )

    Medialibrary.SORT_ARTIST -> SortItemDescriptor(
        this,
        R.string.sortby_artist_name,
        R.string.sort_alpha_asc,
        R.string.sort_alpha_desc,
        R.drawable.ic_sort_artist,
        isCurrentSort
    )

    Medialibrary.SORT_DURATION -> SortItemDescriptor(
        this,
        R.string.sortby_length,
        R.string.sortby_length_asc,
        R.string.sortby_length_desc,
        R.drawable.ic_sort_length,
        isCurrentSort
    )

    Medialibrary.SORT_INSERTIONDATE -> SortItemDescriptor(
        this,
        R.string.sortby_date_insertion,
        R.string.sort_date_asc,
        R.string.sort_date_desc,
        R.drawable.ic_medialibrary_date,
        isCurrentSort
    )

    Medialibrary.SORT_LASTMODIFICATIONDATE -> SortItemDescriptor(
        this,
        R.string.sortby_date_last_modified,
        R.string.sort_date_asc,
        R.string.sort_date_desc,
        R.drawable.ic_medialibrary_scan,
        isCurrentSort
    )

    Medialibrary.SORT_ALBUM -> SortItemDescriptor(
        this,
        R.string.sortby_album_name,
        R.string.sort_alpha_asc,
        R.string.sort_alpha_desc,
        R.drawable.ic_sort_album,
        isCurrentSort
    )

    Medialibrary.SORT_RELEASEDATE -> SortItemDescriptor(
        this,
        R.string.sortby_date_release,
        R.string.sort_date_asc,
        R.string.sort_date_desc,
        R.drawable.ic_sort_date,
        isCurrentSort
    )

    Medialibrary.NbMedia -> SortItemDescriptor(
        this,
        R.string.sortby_number,
        R.string.sortby_number_asc,
        R.string.sortby_number_desc,
        R.drawable.ic_sort_number,
        isCurrentSort
    )
    else -> throw IllegalStateException("Unsupported sort: $this")
}


data class SortItemDescriptor(val sort: Int, val title: Int, val ascending: Int, val descending: Int, val icon: Int, val isCurrentSort: Boolean)
