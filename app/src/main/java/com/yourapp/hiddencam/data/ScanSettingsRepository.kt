package com.yourapp.hiddencam.data

import android.content.Context
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.yourapp.hiddencam.scan.scanSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class ScanSettings(
    val glintThreshold: Int = 200,
    val minBlobArea: Int = 3,
    val maxBlobArea: Int = 400,
    val huntSmoothingAlpha: Double = 0.25,
    val sweepSeconds: Int = 10,
    val requiredYawRange: Int = 90,
    val selectedBaselineId: String? = null,
)

object ScanSettingsRepository {
    val thresholdKey = intPreferencesKey("glint_threshold")
    val minBlobAreaKey = intPreferencesKey("min_blob_area")
    val maxBlobAreaKey = intPreferencesKey("max_blob_area")
    val smoothingAlphaKey = doublePreferencesKey("hunt_smoothing_alpha")
    val sweepSecondsKey = intPreferencesKey("sweep_seconds")
    val yawRangeKey = intPreferencesKey("required_yaw_range")
    val selectedBaselineKey = stringPreferencesKey("selected_baseline_id")

    fun observe(context: Context): Flow<ScanSettings> = context.scanSettings.data.map { values ->
        val minimum = (values[minBlobAreaKey] ?: 3).coerceIn(1, 400)
        ScanSettings(
            glintThreshold = (values[thresholdKey] ?: 200).coerceIn(50, 255),
            minBlobArea = minimum,
            maxBlobArea = (values[maxBlobAreaKey] ?: 400).coerceIn(minimum, 4_000),
            huntSmoothingAlpha = (values[smoothingAlphaKey] ?: 0.25).coerceIn(0.05, 0.95),
            sweepSeconds = (values[sweepSecondsKey] ?: 10).coerceIn(10, 30),
            requiredYawRange = (values[yawRangeKey] ?: 90).coerceIn(60, 180),
            selectedBaselineId = values[selectedBaselineKey],
        )
    }

    suspend fun update(context: Context, settings: ScanSettings) {
        context.scanSettings.edit { values ->
            values[thresholdKey] = settings.glintThreshold.coerceIn(50, 255)
            values[minBlobAreaKey] = settings.minBlobArea.coerceIn(1, 400)
            values[maxBlobAreaKey] = settings.maxBlobArea.coerceIn(settings.minBlobArea.coerceAtLeast(1), 4_000)
            values[smoothingAlphaKey] = settings.huntSmoothingAlpha.coerceIn(0.05, 0.95)
            values[sweepSecondsKey] = settings.sweepSeconds.coerceIn(10, 30)
            values[yawRangeKey] = settings.requiredYawRange.coerceIn(60, 180)
            settings.selectedBaselineId?.let { values[selectedBaselineKey] = it }
                ?: values.remove(selectedBaselineKey)
        }
    }

    suspend fun setSelectedBaseline(context: Context, id: String?) {
        context.scanSettings.edit { values ->
            if (id == null) values.remove(selectedBaselineKey) else values[selectedBaselineKey] = id
        }
    }

    suspend fun reset(context: Context) {
        context.scanSettings.edit { it.clear() }
    }
}
