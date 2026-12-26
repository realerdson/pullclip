package com.pullclip.app.domain.repository

/** Free space where downloads are saved. */
interface StorageSpace {
    /** Bytes free for new files, or -1 when it can't be told. */
    fun availableBytes(): Long
}
