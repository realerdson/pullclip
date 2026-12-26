package com.pullclip.app.presentation.share

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Hands text shared into the app (ACTION_SEND) from MainActivity to the Home screen. */
@Singleton
class IncomingLinks @Inject constructor() {
    private val pending = MutableStateFlow<String?>(null)
    val links: StateFlow<String?> = pending.asStateFlow()

    fun offer(text: String) { pending.value = text }
    fun consume() { pending.value = null }
}
