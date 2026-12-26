package com.pullclip.app.domain.usecase

import com.pullclip.app.domain.repository.ClipboardRepository
import com.pullclip.app.domain.util.LinkParser
import javax.inject.Inject

/** Explicit "Paste link": always reads. */
class GetClipboardLinkUseCase @Inject constructor(private val clipboard: ClipboardRepository) {
    operator fun invoke(): String? = LinkParser.extractUrl(clipboard.readText())
}

/** Automatic check when the app regains focus: reads only if a new, link-like clip is there. */
class DetectClipboardLinkUseCase @Inject constructor(private val clipboard: ClipboardRepository) {
    operator fun invoke(): String? =
        if (clipboard.hasNewLinkCandidate()) LinkParser.extractUrl(clipboard.readText()) else null
}
