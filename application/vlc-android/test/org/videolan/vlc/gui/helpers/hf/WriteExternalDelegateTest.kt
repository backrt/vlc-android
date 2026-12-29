package org.videolan.vlc.gui.helpers.hf

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.videolan.tools.Settings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class WriteExternalDelegateTest {
    @Test
    fun restoredPendingPickerDoesNotRelaunchAndGrantsTheOriginalStorage() {
        val storage = "/storage/7F10-102A"
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).create()
        val activity = controller.get()
        val fragment = WriteExternalDelegate().apply {
            arguments = bundleOf(WriteExternalDelegate.KEY_STORAGE_PATH to storage)
        }
        activity.supportFragmentManager.beginTransaction().add(fragment, WriteExternalDelegate.TAG).commitNow()
        // Submit the same picker request as the permissions prompt's positive button.
        WriteExternalDelegate::class.java.getDeclaredMethod("openStoragePicker").apply {
            isAccessible = true
            invoke(fragment)
        }
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, shadowOf(activity).nextStartedActivity.action)
        val saved = Bundle()
        controller.saveInstanceState(saved).destroy()

        val restoredActivity = Robolectric.buildActivity(FragmentActivity::class.java).create(saved).start().resume().get()
        val restored = restoredActivity.supportFragmentManager.findFragmentByTag(WriteExternalDelegate.TAG)!!
        assertEquals(storage, restored.requireArguments().getString(WriteExternalDelegate.KEY_STORAGE_PATH))
        assertNull(shadowOf(restoredActivity).nextStartedActivity)
        val uri = Uri.parse("content://com.android.externalstorage.documents/tree/7F10-102A%3A")
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        restored.onActivityResult(42, Activity.RESULT_OK, Intent().setData(uri).addFlags(flags))
        val settings = Settings.getInstance(restoredActivity)
        assertEquals(uri.toString(), settings.getString("tree_uri_$storage", null))
        assertNull(settings.getString("tree_uri_null", null))
    }
}
