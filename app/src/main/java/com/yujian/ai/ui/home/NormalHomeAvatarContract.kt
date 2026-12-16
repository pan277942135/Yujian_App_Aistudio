package com.yujian.ai.ui.home

/**
 * Normal Home only; shared/profile avatar contracts remain unchanged.
 *
 * Avatar Contract V1.1 keeps the identity machine below unchanged; only the
 * visual resource is unified across the four non-real states.
 */
internal enum class NormalHomeAvatarState {
    GUEST_DEFAULT,
    PROFILE_DEFAULT,
    PROFILE_LOADING,
    PROFILE_IMAGE,
}

/**
 * Avatar visual resource selected for a Normal Home identity state.
 *
 * V1.1 (user-frozen): every non-real state renders the same NH07 asset, and only
 * [NormalHomeAvatarState.PROFILE_IMAGE] renders the real remote profile photo.
 * Identity semantics, accessibility strings and tap destinations stay per-state.
 */
internal enum class NormalHomeAvatarVisual {
    NH07,
    NH07_WITH_LOADING_HINT,
    REMOTE_PROFILE,
}

/** Frozen NH07 runtime resource shared by GUEST / DEFAULT / LOADING / FAILURE. */
internal const val NormalHomeAvatarFallbackResourceName = "nh07_default_avatar_3x_192"

/** SHA-256 of the frozen NH07 192px runtime asset, re-verified by runtime tests. */
internal const val NormalHomeAvatarFallbackSha256 =
    "b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2"

/**
 * A remote avatar is rendered only for an authenticated profile with a URL.
 * Guest, missing URL, in-flight load and failed load all resolve to NH07.
 */
internal fun normalHomeAvatarState(
    isLoggedIn: Boolean,
    avatarUrl: String?,
    loadSucceeded: Boolean?,
): NormalHomeAvatarState {
    if (!isLoggedIn) return NormalHomeAvatarState.GUEST_DEFAULT
    if (avatarUrl.isNullOrBlank()) return NormalHomeAvatarState.PROFILE_DEFAULT
    return when (loadSucceeded) {
        true -> NormalHomeAvatarState.PROFILE_IMAGE
        false -> NormalHomeAvatarState.PROFILE_DEFAULT
        null -> NormalHomeAvatarState.PROFILE_LOADING
    }
}

/** Avatar Contract V1.1 visual mapping: NH07 for every non-real state. */
internal fun normalHomeAvatarVisual(state: NormalHomeAvatarState): NormalHomeAvatarVisual =
    when (state) {
        NormalHomeAvatarState.GUEST_DEFAULT,
        NormalHomeAvatarState.PROFILE_DEFAULT,
        -> NormalHomeAvatarVisual.NH07

        NormalHomeAvatarState.PROFILE_LOADING -> NormalHomeAvatarVisual.NH07_WITH_LOADING_HINT

        NormalHomeAvatarState.PROFILE_IMAGE -> NormalHomeAvatarVisual.REMOTE_PROFILE
    }

/** True when the visual draws the frozen NH07 fallback artwork. */
internal fun normalHomeAvatarUsesNh07(visual: NormalHomeAvatarVisual): Boolean =
    visual != NormalHomeAvatarVisual.REMOTE_PROFILE

/** Tap destination; identity decides, never the unified visual. */
internal enum class NormalHomeAvatarAction { LOGIN, PROFILE }

internal fun normalHomeAvatarAction(isLoggedIn: Boolean): NormalHomeAvatarAction =
    if (isLoggedIn) NormalHomeAvatarAction.PROFILE else NormalHomeAvatarAction.LOGIN

/** Accessibility: the guest avatar is announced as a login entry, not as a profile. */
internal fun normalHomeAvatarContentDescription(isLoggedIn: Boolean): String =
    if (isLoggedIn) "个人中心" else "登录或注册"

internal fun normalHomeAvatarStateDescription(state: NormalHomeAvatarState): String =
    when (state) {
        NormalHomeAvatarState.GUEST_DEFAULT -> "访客头像"
        NormalHomeAvatarState.PROFILE_DEFAULT -> "默认头像"
        NormalHomeAvatarState.PROFILE_LOADING -> "头像加载中"
        NormalHomeAvatarState.PROFILE_IMAGE -> "用户头像"
    }
