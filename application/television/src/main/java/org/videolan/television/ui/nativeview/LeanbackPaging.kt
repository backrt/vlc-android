package org.videolan.television.ui.nativeview

import androidx.paging.AsyncPagingDataDiffer
import androidx.paging.CombinedLoadStates
import androidx.paging.ItemSnapshotList
import androidx.paging.PagingData
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListUpdateCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

internal fun <T : Any> ItemSnapshotList<T>.cinemaGridItems(card: (T) -> CinemaShelfCard): List<CinemaGridItem> =
    items.mapIndexed { index, item -> CinemaGridItem(card(item), placeholdersBefore + index) }
        .distinctBy { it.card.key }

/** Call from a Main-thread lifecycle coroutine, with one paging collection per grid. */
internal suspend fun <T : Any> CinemaCatalogGridView.collectPaging(
    data: Flow<PagingData<T>>,
    selection: CinemaVerticalSelection,
    diff: DiffUtil.ItemCallback<T>,
    card: (T) -> CinemaShelfCard,
    onLoadState: (CombinedLoadStates) -> Unit = {},
    onSnapshot: (ItemSnapshotList<T>) -> Unit = {},
    submitItems: (suspend (List<CinemaGridItem>) -> Unit)? = null,
) = coroutineScope {
    val differ = AsyncPagingDataDiffer(diff, object : ListUpdateCallback {
        override fun onInserted(position: Int, count: Int) = Unit
        override fun onRemoved(position: Int, count: Int) = Unit
        override fun onMoved(fromPosition: Int, toPosition: Int) = Unit
        override fun onChanged(position: Int, count: Int, payload: Any?) = Unit
    })
    val access: (Int) -> Unit = { index ->
        if (index in 0 until differ.itemCount) differ.getItem(index)
    }
    val retry: () -> Unit = { differ.retry() }
    onRetryPaging = retry
    onAccess = access
    val pages = launch(start = CoroutineStart.UNDISPATCHED) {
        differ.onPagesUpdatedFlow.collect {
            val snapshot = differ.snapshot()
            val items = withContext(Dispatchers.Default) { snapshot.cinemaGridItems(card) }
            if (submitItems == null) {
                update(items, selection)
                onSnapshot(snapshot)
            } else {
                onSnapshot(snapshot)
                submitItems(items)
            }
        }
    }
    val states = launch { differ.loadStateFlow.collect(onLoadState) }
    try {
        data.collectLatest { differ.submitData(it) }
    } finally {
        pages.cancel()
        states.cancel()
        if (onAccess === access) onAccess = {}
        if (onRetryPaging === retry) onRetryPaging = {}
    }
}
