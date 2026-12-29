package org.videolan.vlc.gui.helpers.hf

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch
import org.videolan.resources.AndroidDevices
import org.videolan.tools.AppScope
import org.videolan.tools.Settings
import org.videolan.tools.putSingle
import org.videolan.vlc.R
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.addTvModalSection
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.tvModalButton
import org.videolan.vlc.gui.tvModalColumn
import org.videolan.vlc.gui.tvModalScroll
import org.videolan.vlc.gui.tvModalTitle
import org.videolan.vlc.VlcMigrationHelper
import org.videolan.vlc.util.FileUtils

class WriteExternalDelegate : BaseHeadlessFragment() {
    private val storage: String? get() = arguments?.getString(KEY_STORAGE_PATH)?.takeIf(String::isNotBlank)
    private var pickerLaunched = false
    private var prompt: Dialog? = null
    private var finished = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pickerLaunched = savedInstanceState?.getBoolean(PICKER_LAUNCHED) ?: pickerLaunched
    }

    override fun onStart() {
        super.onStart()
        if (storage == null) finishGrant(false) else showDialog()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(PICKER_LAUNCHED, pickerLaunched)
    }

    override fun onDetach() {
        prompt?.setOnDismissListener(null)
        prompt?.dismiss()
        prompt = null
        super.onDetach()
    }

    private fun showDialog() {
        if (!isAdded || finished || pickerLaunched || prompt?.isShowing == true) return
        val activity = requireActivity()
        if (Settings.showTvUi) {
            val dialog = TvModalDialog(activity, 620).also { prompt = it }
            val context = dialog.contentInflater.context
            val cancel = context.tvModalButton(R.string.cancel) { dialog.cancel() }
            val help = context.tvModalButton(R.string.dialog_sd_wizard) {
                dialog.dismiss()
                showHelpDialog()
            }
            val ok = context.tvModalButton(R.string.ok) {
                dialog.dismiss()
                openStoragePicker()
            }
            dialog.setContentView(context.tvModalColumn().apply {
                addTvModalSection(context.tvModalTitle(context.getText(R.string.sdcard_permission_dialog_title)))
                addTvModalSection(android.widget.TextView(context).apply {
                    setText(R.string.sdcard_permission_dialog_message)
                }, 12)
                addTvModalSection(context.tvModalActions(cancel, help, ok), 16)
            }.tvModalScroll())
            dialog.setOnCancelListener { finishGrant(false) }
            dialog.showWithFocus(cancel)
        } else {
            prompt = AlertDialog.Builder(activity)
                .setMessage(R.string.sdcard_permission_dialog_message)
                .setTitle(R.string.sdcard_permission_dialog_title)
                .setPositiveButton(R.string.ok) { _, _ -> openStoragePicker() }
                .setOnCancelListener { finishGrant(false) }
                .setNeutralButton(getString(R.string.dialog_sd_wizard)) { _, _ -> showHelpDialog() }
                .show()
        }
    }

    private fun openStoragePicker() {
        val storagePath = storage ?: return finishGrant(false)
        if (!isAdded || pickerLaunched) return
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, storagePath.toUri())
        }
        pickerLaunched = true
        try {
            startActivityForResult(intent, REQUEST_CODE_STORAGE_ACCESS)
        } catch (_: android.content.ActivityNotFoundException) {
            finishGrant(false)
        }
    }

    private fun showHelpDialog() {
        val activity = activity ?: return
        if (Settings.showTvUi) {
            val dialog = TvModalDialog(activity, 620).also { prompt = it }
            val inflater = dialog.contentInflater
            val context = inflater.context
            val close = context.tvModalButton(R.string.close) { dialog.dismiss() }
            dialog.setContentView(context.tvModalColumn().apply {
                addTvModalSection(inflater.inflate(R.layout.dialog_sd_write, this, false))
                addTvModalSection(context.tvModalActions(close), 12)
            }.tvModalScroll())
            dialog.showWithFocus(close, ::showDialog)
        } else {
            prompt = AlertDialog.Builder(activity).setView(activity.layoutInflater.inflate(R.layout.dialog_sd_write, null))
                .setOnDismissListener { showDialog() }
                .show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CODE_STORAGE_ACCESS) return
        val owner = context
        val storagePath = storage
        val treeUri = data?.data
        if (resultCode != Activity.RESULT_OK || owner == null || storagePath == null || treeUri == null) {
            finishGrant(false)
            return
        }
        val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        if (flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION == 0) return finishGrant(false)
        try {
            owner.contentResolver.takePersistableUriPermission(treeUri, flags)
            Settings.getInstance(owner).putSingle("tree_uri_$storagePath", treeUri.toString())
            finishGrant(true)
        } catch (_: SecurityException) {
            finishGrant(false)
        }
    }

    private fun finishGrant(granted: Boolean) {
        pickerLaunched = false
        finished = true
        model.complete(granted)
        exit()
    }

    companion object {
        internal const val TAG = "VLC/WriteExternal"
        internal const val KEY_STORAGE_PATH = "VLC/storage_path"
        private const val PICKER_LAUNCHED = "VLC/picker_launched"
        private const val REQUEST_CODE_STORAGE_ACCESS = 42

        fun askForExtWrite(activity: FragmentActivity, uri: Uri, cb: Runnable? = null) {
            AppScope.launch {
                if (activity.getExtWritePermission(uri)) cb?.run()
            }
        }

        fun needsWritePermission(uri: Uri) : Boolean {
            val path = uri.path ?: return false
            return VlcMigrationHelper.isLolliPopOrLater && ("file" == uri.scheme || uri.scheme == null)
                    && path.isNotEmpty() && path.startsWith('/')
                    && !path.startsWith(AndroidDevices.EXTERNAL_PUBLIC_DIRECTORY)
                    && FileUtils.findFile(uri)?.canWrite() != true
        }
    }
}

suspend fun FragmentActivity.getExtWritePermission(uri: Uri) : Boolean {
    if (!WriteExternalDelegate.needsWritePermission(uri)) return true
    val storage = FileUtils.getMediaStorage(uri) ?: return false
    val model : PermissionViewmodel by viewModels()
    val fragment = WriteExternalDelegate()
    model.setupDeferred()
    fragment.arguments = bundleOf(WriteExternalDelegate.KEY_STORAGE_PATH to storage)
    supportFragmentManager.beginTransaction().add(fragment, WriteExternalDelegate.TAG).commitAllowingStateLoss()
    return model.deferredGrant.await()
}

suspend fun Fragment.getExtWritePermission(uri: Uri) = activity?.getExtWritePermission(uri) == true
