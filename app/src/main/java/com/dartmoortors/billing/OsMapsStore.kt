package com.dartmoortors.billing

import android.app.Activity
import com.dartmoortors.billing.OsMapsBilling.Result
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Remembers the last confirmed purchase, so the map still opens without signal. */
interface UnlockRecord {
    var unlocked: Boolean
}

/** The one-off "OS Maps" in-app purchase. */
class OsMapsStore(
    private val billing: OsMapsBilling,
    private val record: UnlockRecord,
    scope: CoroutineScope
) {
    sealed interface Outcome {
        data object Unlocked : Outcome
        data object Cancelled : Outcome
        data object Pending : Outcome
        data class Failed(val message: String) : Outcome
    }

    private val _isUnlocked = MutableStateFlow(record.unlocked)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked

    init {
        scope.launch { billing.changes.collect { refresh() } }
    }

    /** Asks the shop again. Keeps the last known answer when the shop can't be reached. */
    suspend fun refresh(): Boolean? = billing.isOwned()?.also { owned ->
        record.unlocked = owned
        _isUnlocked.value = owned
    }

    suspend fun price(): String? = billing.price()

    suspend fun buy(activity: Activity?): Outcome {
        if (_isUnlocked.value) return Outcome.Unlocked
        return when (billing.buy(activity)) {
            Result.BOUGHT -> if (refresh() == true) Outcome.Unlocked else Outcome.Failed(UNCONFIRMED)
            Result.CANCELLED -> Outcome.Cancelled
            Result.PENDING -> Outcome.Pending
            Result.OFFLINE -> Outcome.Failed(UNREACHABLE)
            Result.FAILED -> Outcome.Failed(GENERIC)
        }
    }

    suspend fun restore(): Outcome = when (refresh()) {
        true -> Outcome.Unlocked
        false -> Outcome.Failed("No OS Maps purchase was found for this Google account.")
        null -> Outcome.Failed("Purchases couldn't be restored. Check your signal and try again.")
    }

    companion object {
        const val UNREACHABLE = "Google Play can't be reached. Check your signal and try again."
        private const val UNCONFIRMED = "Google Play couldn't confirm this purchase. Try Restore purchase."
        private const val GENERIC = "The purchase didn't go through. Please try again."
    }
}
