package dev.spotifyrea.app

import android.content.Context
import dev.spotifyrea.core.playback.EqualizerPreset
import dev.spotifyrea.core.playback.EqualizerRuntime
import dev.spotifyrea.core.playback.EqualizerTuning

/** Stores equalizer state and publishes immutable snapshots to the playback PCM processor. */
internal object EqualizerSettingsStore {
    private const val PREFERENCES = "playback_equalizer"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PRESET = "preset"
    private const val KEY_PREAMP_DB = "preamp_db"
    private const val KEY_BAND_PREFIX = "band_db_"

    data class Snapshot(
        val enabled: Boolean,
        val preset: EqualizerPreset,
        val tuning: EqualizerTuning
    )

    fun apply(context: Context): Snapshot {
        val snapshot = read(context)
        publish(snapshot)
        return snapshot
    }

    fun snapshot(context: Context): Snapshot = read(context)

    fun setEnabled(context: Context, enabled: Boolean): Snapshot {
        preferences(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        return apply(context)
    }

    fun setPreset(context: Context, preset: EqualizerPreset): Snapshot {
        val current = read(context)
        val gains = if (preset == EqualizerPreset.CUSTOM) {
            current.tuning.gainsDb
        } else {
            preset.gainsDb
        }
        val preamp = if (preset == EqualizerPreset.CUSTOM) {
            current.tuning.preampDb
        } else {
            preset.preampDb
        }
        val editor = preferences(context).edit()
            .putString(KEY_PRESET, preset.name)
            .putFloat(KEY_PREAMP_DB, preamp)
        gains.forEachIndexed { index, gain -> editor.putFloat(KEY_BAND_PREFIX + index, gain) }
        editor.apply()
        return apply(context)
    }

    fun setBand(context: Context, index: Int, gainDb: Float): Snapshot {
        if (index !in 0 until 10 || !gainDb.isFinite()) return read(context)
        val current = read(context)
        val gains = current.tuning.gainsDb.toMutableList()
        gains[index] = gainDb.coerceIn(-12f, 12f)
        return writeCustom(context, gains, current.tuning.preampDb)
    }

    fun setPreamp(context: Context, preampDb: Float): Snapshot {
        if (!preampDb.isFinite()) return read(context)
        val current = read(context)
        return writeCustom(
            context,
            current.tuning.gainsDb,
            preampDb.coerceIn(-12f, 12f)
        )
    }

    private fun writeCustom(context: Context, gains: List<Float>, preamp: Float): Snapshot {
        val editor = preferences(context).edit()
            .putString(KEY_PRESET, EqualizerPreset.CUSTOM.name)
            .putFloat(KEY_PREAMP_DB, preamp)
        gains.forEachIndexed { index, gain -> editor.putFloat(KEY_BAND_PREFIX + index, gain) }
        editor.apply()
        return apply(context)
    }

    private fun read(context: Context): Snapshot {
        val prefs = preferences(context)
        val preset = runCatching {
            EqualizerPreset.valueOf(prefs.getString(KEY_PRESET, EqualizerPreset.FLAT.name)!!)
        }.getOrDefault(EqualizerPreset.FLAT)
        val fallback = if (preset == EqualizerPreset.CUSTOM) EqualizerPreset.FLAT else preset
        val gains = List(10) { index ->
            prefs.getFloat(KEY_BAND_PREFIX + index, fallback.gainsDb[index]).coerceIn(-12f, 12f)
        }
        val preamp = prefs.getFloat(KEY_PREAMP_DB, fallback.preampDb).coerceIn(-12f, 12f)
        return Snapshot(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            preset = preset,
            tuning = EqualizerTuning(gains, preamp)
        )
    }

    private fun publish(snapshot: Snapshot) {
        EqualizerRuntime.current = if (snapshot.enabled) snapshot.tuning.takeUnless { it.isFlat } else null
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
