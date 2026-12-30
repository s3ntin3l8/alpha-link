package dev.alpharemote.app.camera

import android.content.Context

class SavedCameraStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): SavedCamera? = SavedCameraCodec.decode(prefs.getString(KEY, null))

    fun save(camera: SavedCamera) {
        prefs.edit().putString(KEY, SavedCameraCodec.encode(camera)).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    companion object {
        private const val PREFS = "alpha-remote-camera"
        private const val KEY = "saved-camera"
    }
}
