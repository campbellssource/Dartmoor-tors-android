package com.dartmoortors.billing

import android.app.Activity
import com.dartmoortors.billing.OsMapsBilling.Result
import com.dartmoortors.billing.OsMapsStore.Outcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class OsMapsStoreTest {
    private class Shop : OsMapsBilling {
        var next = Result.BOUGHT
        var owned: Boolean? = false
        override val changes = MutableSharedFlow<Unit>()
        override suspend fun price() = "£4.99"
        override suspend fun isOwned() = owned
        override suspend fun buy(activity: Activity?) = next.also { if (it == Result.BOUGHT) owned = true }
    }

    private class Record(override var unlocked: Boolean = false) : UnlockRecord

    private val shop = Shop()
    private val record = Record()
    private fun store() = OsMapsStore(shop, record, CoroutineScope(Dispatchers.Unconfined))

    @Test fun buyingUnlocksAndSurvivesARestart() = runBlocking {
        assertEquals(Outcome.Unlocked, store().buy(null))
        assertTrue(store().isUnlocked.value)
    }

    @Test fun cancelledPendingAndFailedStayLocked() = runBlocking {
        val store = store()
        for (result in listOf(Result.CANCELLED, Result.PENDING, Result.OFFLINE, Result.FAILED)) {
            shop.next = result
            val outcome = store.buy(null)
            assertEquals(result == Result.OFFLINE || result == Result.FAILED, outcome is Outcome.Failed)
            assertFalse(store.isUnlocked.value)
        }
    }

    @Test fun approvalArrivingLaterUnlocks() = runBlocking {
        shop.next = Result.PENDING
        val store = store()
        assertEquals(Outcome.Pending, store.buy(null))
        shop.owned = true
        shop.changes.emit(Unit)
        assertTrue(store.isUnlocked.value)
    }

    @Test fun restoreAfterReinstall() = runBlocking {
        assertTrue(store().restore() is Outcome.Failed)
        shop.owned = true
        assertEquals(Outcome.Unlocked, store().restore())
    }

    @Test fun noSignalKeepsThePurchase() = runBlocking {
        record.unlocked = true
        shop.owned = null
        val store = store()
        store.refresh()
        assertTrue(store.isUnlocked.value)
    }

    @Test fun refundLocksAgain() = runBlocking {
        val store = store()
        store.buy(null)
        shop.owned = false
        store.refresh()
        assertFalse(store.isUnlocked.value)
        assertFalse(record.unlocked)
    }
}
