package com.pullclip.app.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.pullclip.app.data.storage.MediaStorage
import com.pullclip.app.domain.model.MediaKind
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Pending (unfinished) files: Android expires them after a week unless the app renews them. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.R) // reading pending rows needs QUERY_ARG_MATCH_PENDING
class MediaStorageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val storage = MediaStorage(context)
    private val created = mutableListOf<Uri>()

    @After fun tearDown() = created.forEach { storage.delete(it.toString()) }

    private fun pending(): Uri =
        storage.createPending("pullclip-test-${System.nanoTime()}.mp4", "video/mp4", MediaKind.VIDEO).also { created += it }

    private fun expiresAt(uri: Uri): Long {
        val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE) }
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATE_EXPIRES), args, null).use { cursor ->
            check(cursor != null && cursor.moveToFirst()) { "pending row not found" }
            return cursor.getLong(0)
        }
    }

    @Test fun renewingPushesBackTheExpiry() {
        val uri = pending()
        val before = expiresAt(uri)
        Thread.sleep(2_100) // the expiry is stored in whole seconds

        assertTrue(storage.renewPending(uri))

        val after = expiresAt(uri)
        assertTrue("expiry before=$before after=$after", after > before)
    }

    @Test fun renewingAFileThatIsGoneSaysSo() {
        val uri = pending()
        storage.delete(uri.toString())
        assertFalse(storage.renewPending(uri))
    }
}
