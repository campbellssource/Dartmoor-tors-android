package com.dartmoortors.billing

import android.app.Activity
import kotlinx.coroutines.flow.Flow

/** The shop behind the OS Maps purchase. Debug builds use a fake, so they can never charge anyone. */
interface OsMapsBilling {
    /** Emits when a purchase may have changed outside [buy], such as a pending one being approved. */
    val changes: Flow<Unit>

    /** The localised price, or null if the shop can't be reached. */
    suspend fun price(): String?

    /** [activity] is null only in tests. */
    suspend fun buy(activity: Activity?): Result

    /** Whether OS Maps is owned, or null if the shop couldn't say. */
    suspend fun isOwned(): Boolean?

    enum class Result { BOUGHT, CANCELLED, PENDING, OFFLINE, FAILED }

    companion object {
        const val PRODUCT_ID = "os_maps_layer"
    }
}
