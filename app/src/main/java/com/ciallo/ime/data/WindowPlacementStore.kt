package com.ciallo.ime.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ciallo.ime.floating.OneHandSide
import com.ciallo.ime.floating.PlacementSnapshot
import com.ciallo.ime.floating.WindowMode
import kotlinx.coroutines.flow.first

private val Context.windowPlacementDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "window_placement",
)

/**
 * 使用 DataStore Preferences 保存悬浮键盘位置/尺寸/单手模式。
 * 横屏、竖屏分别保存（键名前缀 "land" / "port"），位置为归一化坐标。
 */
class WindowPlacementStore(private val context: Context) {

    suspend fun load(orientationKey: String): PlacementSnapshot {
        val prefs = context.windowPlacementDataStore.data.first()
        val defaults = PlacementSnapshot.default()
        return PlacementSnapshot(
            normalWidthDp = prefs[floatPreferencesKey(k(orientationKey, "normal_width_dp"))] ?: defaults.normalWidthDp,
            normalHeightDp = prefs[floatPreferencesKey(k(orientationKey, "normal_height_dp"))] ?: defaults.normalHeightDp,
            normalPosX = prefs[floatPreferencesKey(k(orientationKey, "normal_pos_x"))] ?: defaults.normalPosX,
            normalPosY = prefs[floatPreferencesKey(k(orientationKey, "normal_pos_y"))] ?: defaults.normalPosY,
            oneHandSide = parseSide(prefs[stringPreferencesKey(k(orientationKey, "one_hand_side"))], defaults.oneHandSide),
            oneHandScale = prefs[floatPreferencesKey(k(orientationKey, "one_hand_scale"))] ?: defaults.oneHandScale,
            oneHandPosX = prefs[floatPreferencesKey(k(orientationKey, "one_hand_pos_x"))] ?: defaults.oneHandPosX,
            oneHandPosY = prefs[floatPreferencesKey(k(orientationKey, "one_hand_pos_y"))] ?: defaults.oneHandPosY,
            windowMode = parseMode(prefs[stringPreferencesKey(k(orientationKey, "window_mode"))], defaults.windowMode),
            oneHandPlacementSaved = prefs[booleanPreferencesKey(k(orientationKey, "one_hand_saved"))] ?: false,
        )
    }

    suspend fun save(orientationKey: String, snapshot: PlacementSnapshot) {
        context.windowPlacementDataStore.edit { prefs ->
            prefs[floatPreferencesKey(k(orientationKey, "normal_width_dp"))] = snapshot.normalWidthDp
            prefs[floatPreferencesKey(k(orientationKey, "normal_height_dp"))] = snapshot.normalHeightDp
            prefs[floatPreferencesKey(k(orientationKey, "normal_pos_x"))] = snapshot.normalPosX
            prefs[floatPreferencesKey(k(orientationKey, "normal_pos_y"))] = snapshot.normalPosY
            prefs[stringPreferencesKey(k(orientationKey, "one_hand_side"))] = snapshot.oneHandSide.name
            prefs[floatPreferencesKey(k(orientationKey, "one_hand_scale"))] = snapshot.oneHandScale
            prefs[floatPreferencesKey(k(orientationKey, "one_hand_pos_x"))] = snapshot.oneHandPosX
            prefs[floatPreferencesKey(k(orientationKey, "one_hand_pos_y"))] = snapshot.oneHandPosY
            prefs[stringPreferencesKey(k(orientationKey, "window_mode"))] = snapshot.windowMode.name
            prefs[booleanPreferencesKey(k(orientationKey, "one_hand_saved"))] = snapshot.oneHandPlacementSaved
        }
    }

    suspend fun clear() {
        context.windowPlacementDataStore.edit { it.clear() }
    }

    private fun parseSide(raw: String?, fallback: OneHandSide): OneHandSide =
        OneHandSide.entries.firstOrNull { it.name == raw } ?: fallback

    private fun parseMode(raw: String?, fallback: WindowMode): WindowMode =
        WindowMode.entries.firstOrNull { it.name == raw } ?: fallback

    private fun k(orientationKey: String, name: String) = "${orientationKey}_$name"
}
