package com.dartmoortors.billing

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import com.dartmoortors.billing.OsMapsBilling.Result
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Stands in for Google Play in debug builds. Asks what should happen, and never takes money.
 * "Bought on another phone" leaves this one locked until Restore purchase is used.
 */
class FakeOsMapsBilling(context: Context) : OsMapsBilling {
    private val account = context.getSharedPreferences("fake_play_account", Context.MODE_PRIVATE)
    override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    override suspend fun price(): String = "£4.99"

    override suspend fun isOwned(): Boolean = account.getBoolean("owned", false)

    override suspend fun buy(activity: Activity?): Result {
        val choice = CompletableDeferred<Result>()
        val options = listOf(
            "Approve" to Result.BOUGHT,
            "Decline" to Result.FAILED,
            "No signal" to Result.OFFLINE,
            "Pending" to Result.PENDING,
            "Bought on another phone" to Result.CANCELLED
        )
        AlertDialog.Builder(activity ?: return Result.FAILED)
            .setTitle("Test purchase (no charge)")
            .setItems(options.map { it.first }.toTypedArray()) { _, index ->
                if (index == 0 || index == 4) account.edit().putBoolean("owned", true).commit()
                choice.complete(options[index].second)
            }
            .setOnCancelListener { choice.complete(Result.CANCELLED) }
            .setOnDismissListener { choice.complete(Result.CANCELLED) }
            .show()
        return choice.await()
    }
}
