package cn.dianzaozao.zhuifen.core.domain

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.ConcurrentHashMap

/** 用户的常用球种存储契约，按账号隔离；0 表示「每次询问」。 */
interface GameTypePreferenceStore {
    fun read(userId: Long): Int
    fun save(userId: Long, gameType: Int): Int
}

/**
 * 常用球种键名与合法化规则，对应 iOS `GameTypePreference` 与小程序 `utils/game-type-preference.js`。
 */
object GameTypePreference {
    private const val STORAGE_PREFIX = "default-game-type"
    const val PREFS_NAME = "chasing_points_game_type_preference"

    /** `default-game-type:<userId>`；没有有效账号时不落盘。 */
    fun storageKey(userId: Long): String? =
        if (userId > 0L) "$STORAGE_PREFIX:$userId" else null

    /** 不支持的球种一律按「每次询问」（0）处理。 */
    fun normalize(value: Int): Int =
        if (GameTypeCatalog.isSupported(value)) value else 0
}

class InMemoryGameTypePreferenceStore(
    initial: Map<Long, Int> = emptyMap(),
) : GameTypePreferenceStore {
    private val values = ConcurrentHashMap<String, Int>()

    init {
        initial.forEach { (userId, gameType) ->
            save(userId, gameType)
        }
    }

    override fun read(userId: Long): Int {
        val key = GameTypePreference.storageKey(userId) ?: return 0
        return GameTypePreference.normalize(values[key] ?: 0)
    }

    override fun save(userId: Long, gameType: Int): Int {
        val key = GameTypePreference.storageKey(userId) ?: return 0
        val normalized = GameTypePreference.normalize(gameType)
        if (normalized > 0) {
            values[key] = normalized
            return normalized
        }
        values.remove(key)
        return 0
    }

    internal fun containsStorageKey(key: String): Boolean = values.containsKey(key)
}

class SharedPreferencesGameTypePreferenceStore(
    private val preferences: SharedPreferences,
) : GameTypePreferenceStore {

    constructor(
        context: Context,
        prefsName: String = GameTypePreference.PREFS_NAME,
    ) : this(context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE))

    override fun read(userId: Long): Int {
        val key = GameTypePreference.storageKey(userId) ?: return 0
        return GameTypePreference.normalize(preferences.getInt(key, 0))
    }

    override fun save(userId: Long, gameType: Int): Int {
        val key = GameTypePreference.storageKey(userId) ?: return 0
        val normalized = GameTypePreference.normalize(gameType)
        if (normalized > 0) {
            preferences.edit().putInt(key, normalized).apply()
            return normalized
        }
        preferences.edit().remove(key).apply()
        return 0
    }
}
