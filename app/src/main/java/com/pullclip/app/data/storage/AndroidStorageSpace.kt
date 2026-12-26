package com.pullclip.app.data.storage

import android.content.Context
import android.os.StatFs
import com.pullclip.app.domain.repository.StorageSpace
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Free space on primary shared storage, where MediaStore puts the downloads. */
class AndroidStorageSpace @Inject constructor(@ApplicationContext private val context: Context) : StorageSpace {
    override fun availableBytes(): Long = runCatching {
        // The app's external files dir lives on the same volume as Movies/, Music/ and so on.
        val dir = context.getExternalFilesDir(null) ?: return -1
        StatFs(dir.path).availableBytes
    }.getOrDefault(-1)
}
