package com.fablebuild.repcoach.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.profileDataStore by preferencesDataStore(name = "profile")

data class UserProfile(
    val name: String = "",
    /** Per-set rep goal shown as the progress ring target. */
    val targetRepsPerSet: Int = 10,
    /** Seconds of stillness before a set is auto-logged. */
    val autoSetRestSeconds: Int = 6,
    val voiceCoachEnabled: Boolean = true,
)

class ProfileRepository(context: Context) {
    private val dataStore = context.applicationContext.profileDataStore

    val profile: Flow<UserProfile> = dataStore.data.map { prefs ->
        UserProfile(
            name = prefs[KEY_NAME] ?: "",
            targetRepsPerSet = prefs[KEY_TARGET_REPS] ?: 10,
            autoSetRestSeconds = prefs[KEY_REST_SECONDS] ?: 6,
            voiceCoachEnabled = prefs[KEY_VOICE] ?: true,
        )
    }

    suspend fun update(profile: UserProfile) {
        dataStore.edit { prefs ->
            prefs[KEY_NAME] = profile.name
            prefs[KEY_TARGET_REPS] = profile.targetRepsPerSet
            prefs[KEY_REST_SECONDS] = profile.autoSetRestSeconds
            prefs[KEY_VOICE] = profile.voiceCoachEnabled
        }
    }

    private companion object {
        val KEY_NAME = stringPreferencesKey("name")
        val KEY_TARGET_REPS = intPreferencesKey("target_reps")
        val KEY_REST_SECONDS = intPreferencesKey("rest_seconds")
        val KEY_VOICE = booleanPreferencesKey("voice_enabled")
    }
}
