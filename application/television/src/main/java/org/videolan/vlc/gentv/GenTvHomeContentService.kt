package org.videolan.vlc.gentv

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import org.videolan.resources.AppContextProvider

class GenTvHomeContentService : Service() {
    private val worker = HandlerThread("GenTV shortcuts")
    private lateinit var messenger: Messenger
    private lateinit var snapshots: GenTvSnapshots

    override fun onCreate() {
        super.onCreate()
        worker.start()
        val incoming = Handler(worker.looper) { request ->
            respond(request)
            true
        }
        incoming.post { GenTvHostTrust.prepare(packageManager) }
        snapshots = GenTvSnapshots(packageName)
        messenger = Messenger(incoming)
    }

    override fun onBind(intent: Intent): IBinder? =
        if (intent.action == "com.gentv.tv.home.BIND_CONTENT") messenger.binder else null

    internal fun respond(request: Message) {
        if (request.what != REQUEST) return
        val receiver = request.replyTo ?: return
        if (!GenTvHostTrust.accepts(packageManager, request.sendingUid)) return
        val json = try {
            val data = request.data
            if (data.getInt("protocolMajor", 1) != 1) return
            // A launcher binding can outlive a language change. Resolve the preference per request.
            val locale = AppContextProvider.locale.ifBlank { data.getString("locale").orEmpty() }
            snapshots.forLocale(locale, data.getInt("layout", 0), data.getInt("layoutHeightDp", 259))
        } catch (_: RuntimeException) {
            return // Malformed parcel from an external process.
        }
        try {
            receiver.send(Message.obtain(null, SNAPSHOT).apply {
                arg1 = request.arg1
                data = Bundle().apply { putString("snapshot", json) }
            })
        } catch (_: RemoteException) {
            // The launcher has already left this session.
        }
    }

    override fun onDestroy() {
        worker.quitSafely()
        super.onDestroy()
    }

    private companion object {
        const val REQUEST = 1
        const val SNAPSHOT = 2
    }
}
