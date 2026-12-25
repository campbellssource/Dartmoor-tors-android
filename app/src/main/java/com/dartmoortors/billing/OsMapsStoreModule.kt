package com.dartmoortors.billing

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object OsMapsStoreModule {
    @Provides
    @Singleton
    fun provideOsMapsStore(billing: OsMapsBilling, @ApplicationContext context: Context): OsMapsStore {
        val preferences = context.getSharedPreferences("os_maps", Context.MODE_PRIVATE)
        val record = object : UnlockRecord {
            override var unlocked: Boolean
                get() = preferences.getBoolean("unlocked", false)
                set(value) = preferences.edit().putBoolean("unlocked", value).apply()
        }
        return OsMapsStore(billing, record, CoroutineScope(SupervisorJob() + Dispatchers.Main))
    }
}
