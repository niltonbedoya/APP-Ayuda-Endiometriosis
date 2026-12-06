package com.ayudaendo.app.domain.port

import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream

/**
 * The user's own avatar photo (S8). It lives only in app-private storage on this device, is never sent anywhere
 * (PRIV-1/PRIV-2), is left out of every backup and is deleted by "Borrar mis datos".
 */
interface AvatarStore {
    /** The saved photo as JPEG bytes (already downscaled), or null when none; changes whenever it is saved or removed. */
    val photo: StateFlow<ByteArray?>

    /**
     * Reads the picked image from [open], downscales it and replaces the saved photo. Returns false, keeping the
     * previous photo, when the source cannot be read or is not an image.
     */
    suspend fun save(open: () -> InputStream?): Boolean

    /** Deletes the saved photo. */
    fun remove()
}
