package com.gr4nt.aurabrowser.di

import android.content.Context
import androidx.room.Room
import com.gr4nt.aurabrowser.data.db.AuraDatabase
import com.gr4nt.aurabrowser.data.settings.SettingsRepository
import com.gr4nt.aurabrowser.download.DownloadDatabase
import com.gr4nt.aurabrowser.engine.Engine
import com.gr4nt.aurabrowser.engine.gecko.GeckoEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun engine(@ApplicationContext context: Context): Engine = GeckoEngine(context)

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): AuraDatabase =
        Room.databaseBuilder(context, AuraDatabase::class.java, "aura.db").build()

    @Provides @Singleton
    fun downloadDatabase(@ApplicationContext context: Context): DownloadDatabase =
        Room.databaseBuilder(context, DownloadDatabase::class.java, "downloads.db")
            .addMigrations(DownloadDatabase.MIGRATION_1_2)
            .build()

    @Provides @Singleton
    fun settings(@ApplicationContext context: Context): SettingsRepository = SettingsRepository(context)

    @Provides @Singleton
    fun http(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
}
