package cn.dianzaozao.zhuifen.core.domain

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GameTypePreferenceTest {

    @Test
    fun normalizeAcceptsOnlySupportedGameTypes() {
        assertEquals(1, GameTypePreference.normalize(1))
        assertEquals(2, GameTypePreference.normalize(2))
        assertEquals(3, GameTypePreference.normalize(3))
        assertEquals(4, GameTypePreference.normalize(4))
        assertEquals(0, GameTypePreference.normalize(0))
        assertEquals(0, GameTypePreference.normalize(99))
        assertEquals(0, GameTypePreference.normalize(-1))
    }

    @Test
    fun storageKeyIsolatesUsersAndRejectsNonPositiveIds() {
        assertEquals("default-game-type:101", GameTypePreference.storageKey(101L))
        assertNotEquals(
            GameTypePreference.storageKey(101L),
            GameTypePreference.storageKey(202L),
        )
        assertNull(GameTypePreference.storageKey(0L))
        assertNull(GameTypePreference.storageKey(-5L))
    }

    @Test
    fun inMemoryStoreIsolatesByUserAndClearsOnZeroOrUnsupported() {
        val store = InMemoryGameTypePreferenceStore()
        assertEquals(0, store.read(101L))

        assertEquals(3, store.save(101L, 3))
        assertEquals(2, store.save(202L, 2))
        assertEquals(3, store.read(101L))
        assertEquals(2, store.read(202L))

        assertEquals(0, store.save(101L, 0))
        assertEquals(0, store.read(101L))
        assertFalse(store.containsStorageKey("default-game-type:101"))

        assertEquals(0, store.save(202L, 99))
        assertEquals(0, store.read(202L))
        assertFalse(store.containsStorageKey("default-game-type:202"))

        assertEquals(0, store.save(0L, 3))
        assertEquals(0, store.read(0L))
    }

    @Test
    fun sharedPreferencesStorePersistsIsolatesAndHandlesInvalidStoredValues() {
        val context = RuntimeEnvironment.getApplication()
        val prefsName = "game_type_pref_test"
        val rawPrefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        rawPrefs.edit().clear().commit()

        val store = SharedPreferencesGameTypePreferenceStore(context = context, prefsName = prefsName)
        assertEquals(0, store.read(101L))

        assertEquals(3, store.save(101L, 3))
        assertEquals(1, store.save(202L, 1))
        assertEquals(3, store.read(101L))
        assertEquals(1, store.read(202L))

        // 0 清除存储键
        assertEquals(0, store.save(101L, 0))
        assertEquals(0, store.read(101L))
        assertFalse(rawPrefs.contains("default-game-type:101"))

        // 外部残留非法值退回 0（每次询问）
        rawPrefs.edit().putInt("default-game-type:101", 88).commit()
        assertEquals(0, store.read(101L))
        assertEquals(0, store.read(0L))
    }
}
