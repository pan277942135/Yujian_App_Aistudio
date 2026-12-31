package com.yujian.ai.session

import android.content.Context

data class UserSession(
    val accessToken: String,
    val userId: String,
    val username: String,
    val nickname: String,
    val avatarUrl: String? = null,
    val profileVersion: Long? = null,
)

/** The app can be used before authentication; this is the resolved state. */
data class UserSessionState(
    val isLogin: Boolean,
    val userId: String?,
    val guestId: String,
    val hasSeenIntroVideo: Boolean,
)

/** Persistent, app-private storage for the consumer App Bearer session. */
class UserSessionManager internal constructor(private val preferences: android.content.SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE))

    fun matches(expected: UserSession, generation: Long): Boolean = synchronized(lock) {
        isGenerationCurrent(generation) && current()?.let {
            expected.userId == it.userId && expected.accessToken == it.accessToken
        } == true
    }

    /** Profile refresh and edit share an ordering fence, independent of login generation. */
    fun beginProfileRequest(expected: UserSession, generation: Long): Long = synchronized(lock) {
        if (!matches(expected, generation)) throw kotlinx.coroutines.CancellationException()
        ++profileRequest
    }

    fun updateProfile(expected: UserSession, generation: Long, request: Long,
                      profile: com.yujian.ai.auth.AccountProfile): UserSession? = synchronized(lock) {
        if (!matches(expected, generation) || request != profileRequest || profile.id != expected.userId) return null
        val latest = current() ?: return null
        if ((latest.profileVersion ?: 0) > (profile.profileVersion ?: 0)) return null
        val previous = latest.avatarUrl.takeIf { latest.profileVersion == profile.profileVersion }
        val avatar = if (previous?.substringBefore("#avatar-") == profile.avatarUrl) previous else profile.avatarUrl
        preferences.edit().putString(KEY_USERNAME, profile.username)
            .putString(KEY_NICKNAME, profile.nickname)
            .putString(KEY_AVATAR_URL, avatar)
            .putLong(KEY_VERSION, profile.profileVersion ?: 0L).apply()
        current()
    }

    fun current(): UserSession? = synchronized(lock) {
        val origin = preferences.getString(KEY_ORIGIN, null)
        if (origin != null && origin != environment || origin == null && com.yujian.ai.network.MobileOrigin.enabled) {
            if (preferences.contains(KEY_TOKEN)) clearCommitted()
            return null
        }
        val token = preferences.getString(KEY_TOKEN, null)?.takeIf(String::isNotBlank) ?: return null
        val userId = preferences.getString(KEY_USER_ID, null)?.takeIf(String::isNotBlank) ?: return null
        val username = preferences.getString(KEY_USERNAME, "") ?: ""
        val nickname = preferences.getString(KEY_NICKNAME, "") ?: ""
        val avatarUrl = preferences.getString(KEY_AVATAR_URL, null)
        return UserSession(token, userId, username, nickname, avatarUrl, preferences.getLong(KEY_VERSION, 0L).takeIf { it > 0 })
    }

    /** Monotonic counter incremented on every login/account switch/logout to fence stale callbacks. */
    fun currentGeneration(): Long = synchronized(lock) {
        preferences.getLong(KEY_SESSION_GENERATION, 0L)
    }

    fun isGenerationCurrent(expectedGeneration: Long): Boolean = synchronized(lock) {
        expectedGeneration == preferences.getLong(KEY_SESSION_GENERATION, 0L)
    }

    fun save(session: UserSession) {
        synchronized(lock) {
            val nextGeneration = preferences.getLong(KEY_SESSION_GENERATION, 0L) + 1L
            preferences.edit()
                .putString(KEY_ORIGIN, environment)
                .putLong(KEY_VERSION, session.profileVersion ?: 0L)
                .putString(KEY_TOKEN, session.accessToken)
                .putString(KEY_USER_ID, session.userId)
                .putString(KEY_USERNAME, session.username)
                .putString(KEY_NICKNAME, session.nickname)
                .putString(KEY_AVATAR_URL, session.avatarUrl)
                .putLong(KEY_SESSION_GENERATION, nextGeneration)
                .apply()
        }
    }

    /** Synchronously commits session and advances the monotonic generation counter. */
    fun saveCommitted(session: UserSession): Long = synchronized(lock) {
        val nextGeneration = preferences.getLong(KEY_SESSION_GENERATION, 0L) + 1L
        val committed = preferences.edit()
            .putString(KEY_ORIGIN, environment)
            .putLong(KEY_VERSION, session.profileVersion ?: 0L)
            .putString(KEY_TOKEN, session.accessToken)
            .putString(KEY_USER_ID, session.userId)
            .putString(KEY_USERNAME, session.username)
            .putString(KEY_NICKNAME, session.nickname)
            .putString(KEY_AVATAR_URL, session.avatarUrl)
            .putLong(KEY_SESSION_GENERATION, nextGeneration)
            .commit()
        check(committed) { "用户会话持久化失败" }
        nextGeneration
    }

    fun guestId(): String = synchronized(lock) {
        val existing = preferences.getString(KEY_GUEST_ID, null)?.takeIf(String::isNotBlank)
        if (existing != null) return existing
        val generated = "guest_${java.util.UUID.randomUUID()}"
        check(preferences.edit().putString(KEY_GUEST_ID, generated).commit())
        return generated
    }

    fun state(): UserSessionState = synchronized(lock) {
        val session = current()
        UserSessionState(
            isLogin = session != null,
            userId = session?.userId,
            guestId = guestId(),
            hasSeenIntroVideo = preferences.getBoolean(KEY_INTRO_VIDEO_SEEN, false),
        )
    }

    fun markIntroVideoSeen() {
        preferences.edit().putBoolean(KEY_INTRO_VIDEO_SEEN, true).apply()
    }

    fun guestRegistrationPromptShown(): Boolean =
        firstSavePromptState(guestId()) != FirstSavePromptState.PENDING

    fun markGuestRegistrationPromptShown() {
        markFirstSavePromptConsumed(guestId())
    }

    /** Per-guest first-save registration prompt state; migrates legacy global flag safely. */
    fun firstSavePromptState(targetGuestId: String = guestId()): FirstSavePromptState = synchronized(lock) {
        val raw = preferences.getString(guestPromptKey(targetGuestId), null)
        if (raw != null) {
            return runCatching { FirstSavePromptState.valueOf(raw) }
                .getOrDefault(FirstSavePromptState.CONSUMED)
        }
        // Safe upgrade migration: never re-prompt users who already saw the legacy global dialog.
        if (preferences.getBoolean(KEY_GUEST_PROMPT_SHOWN, false)) {
            return FirstSavePromptState.CONSUMED
        }
        return FirstSavePromptState.PENDING
    }

    fun canShowFirstSavePrompt(targetGuestId: String = guestId()): Boolean =
        firstSavePromptState(targetGuestId) == FirstSavePromptState.PENDING

    fun markFirstSavePromptShown(targetGuestId: String = guestId()) {
        synchronized(lock) {
            val current = firstSavePromptState(targetGuestId)
            if (current == FirstSavePromptState.PENDING) {
                preferences.edit()
                    .putString(guestPromptKey(targetGuestId), FirstSavePromptState.SHOWN.name)
                    .apply()
            }
        }
    }

    fun markFirstSavePromptConsumed(targetGuestId: String = guestId()) {
        synchronized(lock) {
            preferences.edit()
                .putString(guestPromptKey(targetGuestId), FirstSavePromptState.CONSUMED.name)
                .putBoolean(KEY_GUEST_PROMPT_SHOWN, true)
                .apply()
        }
    }

    fun markFirstSavePromptExpired(targetGuestId: String = guestId()) {
        synchronized(lock) {
            val current = firstSavePromptState(targetGuestId)
            if (current == FirstSavePromptState.PENDING || current == FirstSavePromptState.SHOWN) {
                preferences.edit()
                    .putString(guestPromptKey(targetGuestId), FirstSavePromptState.EXPIRED.name)
                    .apply()
            }
        }
    }

    fun clear() {
        // Keep the guest identity and local guest archive across logout.
        synchronized(lock) {
            val nextGeneration = preferences.getLong(KEY_SESSION_GENERATION, 0L) + 1L
            preferences.edit()
                .remove(KEY_VERSION).remove(KEY_ORIGIN)
                .remove(KEY_TOKEN)
                .remove(KEY_USER_ID)
                .remove(KEY_USERNAME)
                .remove(KEY_NICKNAME)
                .remove(KEY_AVATAR_URL)
                .putLong(KEY_SESSION_GENERATION, nextGeneration)
                .apply()
        }
    }

    /** Synchronously clears account session while preserving guest identity and advancing generation. */
    fun clearCommitted(): Long = synchronized(lock) {
        val nextGeneration = preferences.getLong(KEY_SESSION_GENERATION, 0L) + 1L
        val committed = preferences.edit()
            .remove(KEY_VERSION).remove(KEY_ORIGIN)
            .remove(KEY_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USERNAME)
            .remove(KEY_NICKNAME)
            .remove(KEY_AVATAR_URL)
            .putLong(KEY_SESSION_GENERATION, nextGeneration)
            .commit()
        check(committed) { "用户会话清理失败" }
        nextGeneration
    }

    private fun guestPromptKey(targetGuestId: String): String =
        "${KEY_GUEST_PROMPT_STATE_PREFIX}${targetGuestId.ifBlank { "default" }}"

    private companion object {
        val lock = Any()
        var profileRequest = 0L
        const val PREFERENCES = "yujian_user_session"
        val environment get() = com.yujian.ai.network.MobileOrigin.environment
        const val KEY_ORIGIN = "api_origin"
        const val KEY_VERSION = "profile_version"
        const val KEY_TOKEN = "access_token"
        const val KEY_USER_ID = "user_id"
        const val KEY_USERNAME = "username"
        const val KEY_NICKNAME = "nickname"
        const val KEY_AVATAR_URL = "avatar_url"
        const val KEY_GUEST_ID = "guest_id"
        const val KEY_GUEST_PROMPT_SHOWN = "guest_registration_prompt_shown"
        const val KEY_GUEST_PROMPT_STATE_PREFIX = "guest_first_save_prompt_state_"
        const val KEY_INTRO_VIDEO_SEEN = "has_seen_intro_video"
        const val KEY_SESSION_GENERATION = "session_generation"
    }
}

/** Per-guest lifecycle for the non-modal first-save registration prompt (P1 First-Save R2). */
enum class FirstSavePromptState {
    PENDING,
    SHOWN,
    CONSUMED,
    EXPIRED,
}
