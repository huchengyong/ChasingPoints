package cn.dianzaozao.zhuifen.ui.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * 主题偏好持久化抽象，便于在 JVM 单元测试与 Preview 中注入内存实现。
 */
interface ThemePreferenceStore {
    val themeMode: Flow<ThemeMode>
    suspend fun setThemeMode(mode: ThemeMode)
}

/**
 * 内存主题偏好实现，供单元测试与预览使用。
 */
class InMemoryThemePreferenceStore(
    initial: ThemeMode = ThemeMode.SYSTEM,
) : ThemePreferenceStore {
    private val state = MutableStateFlow(initial)

    override val themeMode: Flow<ThemeMode> = state.asStateFlow()

    override suspend fun setThemeMode(mode: ThemeMode) {
        state.value = mode
    }
}

private val Context.themePreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "chasing_points_theme_preferences",
)

/**
 * 基于 DataStore Preferences 的主题模式持久化，键名为 `"theme_mode"`。
 */
class ThemePreference(
    private val dataStore: DataStore<Preferences>,
) : ThemePreferenceStore {

    constructor(context: Context) : this((context.applicationContext ?: context).themePreferencesDataStore)

    override val themeMode: Flow<ThemeMode> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            ThemeMode.fromStorageValue(preferences[THEME_MODE_KEY])
        }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { preferences ->
            preferences[THEME_MODE_KEY] = mode.storageValue
        }
    }

    companion object {
        val THEME_MODE_KEY = stringPreferencesKey("theme_mode")
    }
}
