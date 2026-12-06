package com.ayudaendo.app.fakes

import com.ayudaendo.app.domain.port.AvatarStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream

/** In-memory [AvatarStore]: keeps the bytes as they are read. */
class FakeAvatarStore : AvatarStore {
    private val state = MutableStateFlow<ByteArray?>(null)
    override val photo: StateFlow<ByteArray?> = state

    /** False simulates a source that is not an image. */
    var accept = true

    override suspend fun save(open: () -> InputStream?): Boolean {
        if (!accept) return false
        val bytes = open()?.use { it.readBytes() } ?: return false
        state.value = bytes
        return true
    }

    override fun remove() {
        state.value = null
    }
}
