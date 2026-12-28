package com.yujian.ai.ui.home

import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.RemoteCatch

/** Keeps the last resolved Home snapshot visible while the same archive refreshes. */
internal data class CatchArchiveState(
    val catches: List<RemoteCatch> = emptyList(),
    val statistics: CatchStatistics = CatchStatistics(),
    val loading: Boolean = false,
    val error: String? = null,
    val resolved: Boolean = false,
    val ownerKey: String? = null,
    val sessionGeneration: Long = 0L,
    val dataPartial: Boolean = false,
    val statisticsPending: Boolean = false,
) {
    fun beginLoad(nextOwnerKey: String, nextSessionGeneration: Long = sessionGeneration): CatchArchiveState =
        if (ownerKey == nextOwnerKey && sessionGeneration == nextSessionGeneration) {
            copy(loading = true, error = null)
        } else {
            CatchArchiveState(
                loading = true,
                ownerKey = nextOwnerKey,
                sessionGeneration = nextSessionGeneration,
            )
        }

    fun matches(expectedOwnerKey: String, expectedSessionGeneration: Long): Boolean =
        ownerKey == expectedOwnerKey && sessionGeneration == expectedSessionGeneration

    fun failLoad(message: String): CatchArchiveState = copy(loading = false, error = message)
}
