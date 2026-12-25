package com.dartmoortors.osmaps

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.dartmoortors.BuildConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object OsMapsModule {
    @Provides
    @Singleton
    fun provideSource() = OsTileSource(BuildConfig.OS_API_KEY)

    @Provides
    @Singleton
    fun provideStore(source: OsTileSource, @ApplicationContext context: Context) =
        OsTileStore(source, File(context.cacheDir, "os-tiles"))

    @Provides
    @Singleton
    fun provideStatus(@ApplicationContext context: Context): OsMapStatus {
        val status = OsMapStatus()
        context.getSystemService(ConnectivityManager::class.java)
            .registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = status.connectionReturned()
            })
        return status
    }

    @Provides
    @Singleton
    fun provideTiles(store: OsTileStore, status: OsMapStatus) =
        OsLeisureTileProvider(store, status::tileFinished)
}
