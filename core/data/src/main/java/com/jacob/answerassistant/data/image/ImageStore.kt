package com.jacob.answerassistant.data.image

import android.graphics.Bitmap

interface ImageStore {

    /** Saves [bitmap] for the session [id] and returns its absolute file path. */
    suspend fun saveScreenshot(bitmap: Bitmap, id: String): String

    /** Decodes the image at [path], or returns null when it is missing or unreadable. */
    suspend fun load(path: String): Bitmap?

    /** Deletes the image at [path]; a missing file is ignored. */
    suspend fun delete(path: String)

    /** Deletes all stored screenshots. */
    suspend fun deleteAll()
}
