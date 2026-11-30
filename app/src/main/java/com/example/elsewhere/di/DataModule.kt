package com.example.elsewhere.di

import com.example.elsewhere.BuildConfig
import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.data.EchoRepository
import com.example.elsewhere.data.ble.BleBeaconRepository
import com.example.elsewhere.data.fake.FakeBeaconRepository
import com.example.elsewhere.data.fake.FakeEchoRepository
import com.example.elsewhere.data.lan.LanBeaconRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Provider
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

// Swap the fakes for the real API-backed repositories here.
@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    abstract fun bindEchoRepository(impl: FakeEchoRepository): EchoRepository

    companion object {
        @Provides
        @Singleton
        @ApplicationScope
        fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Real Bluetooth by default; set FAKE_BEACONS in app/build.gradle.kts for emulators. */
        @Provides
        @Singleton
        fun provideBeaconRepository(
            ble: Provider<BleBeaconRepository>,
            fake: Provider<FakeBeaconRepository>,
            lan: Provider<LanBeaconRepository>,
        ): BeaconRepository = when {
            BuildConfig.FAKE_BEACONS -> fake.get()
            BuildConfig.LAN_BEACONS -> lan.get()
            else -> ble.get()
        }
    }
}
