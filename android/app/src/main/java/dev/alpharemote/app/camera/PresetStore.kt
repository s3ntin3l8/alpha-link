package dev.alpharemote.app.camera

import android.content.Context

class PresetStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): List<CameraPreset> = PresetCodec.decode(prefs.getString(KEY, null))

    fun save(presets: List<CameraPreset>) {
        prefs.edit().putString(KEY, PresetCodec.encode(presets)).apply()
    }

    companion object {
        private const val PREFS = "alpha-remote-presets"
        private const val KEY = "camera-presets"
    }
}
