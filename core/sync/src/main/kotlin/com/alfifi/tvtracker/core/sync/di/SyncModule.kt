package com.alfifi.tvtracker.core.sync.di

import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import com.alfifi.tvtracker.core.network.GoogleOAuthConfig
import com.alfifi.tvtracker.core.sync.AppSyncSettingsSource
import com.alfifi.tvtracker.core.sync.CloudAccountRepositoryImpl
import com.alfifi.tvtracker.core.sync.CloudBackupRepositoryImpl
import com.alfifi.tvtracker.core.sync.GoogleDriveGateway
import com.alfifi.tvtracker.core.sync.GoogleDriveGatewayImpl
import com.alfifi.tvtracker.core.sync.GoogleOAuthClient
import com.alfifi.tvtracker.core.sync.GoogleOAuthManager
import com.alfifi.tvtracker.core.sync.GoogleOAuthSettings
import com.alfifi.tvtracker.core.sync.SessionStore
import com.alfifi.tvtracker.core.sync.SyncSettingsSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SyncModule {

    @Binds
    @Singleton
    abstract fun bindCloudAccountRepository(impl: CloudAccountRepositoryImpl): CloudAccountRepository

    @Binds
    @Singleton
    abstract fun bindCloudBackupRepository(impl: CloudBackupRepositoryImpl): CloudBackupRepository

    @Binds
    @Singleton
    abstract fun bindSessionStorage(impl: SessionStore): SessionStorage

    @Binds
    @Singleton
    abstract fun bindSyncSettingsSource(impl: AppSyncSettingsSource): SyncSettingsSource

    @Binds
    @Singleton
    abstract fun bindGoogleDriveGateway(impl: GoogleDriveGatewayImpl): GoogleDriveGateway

    @Binds
    @Singleton
    abstract fun bindGoogleOAuthClient(impl: GoogleOAuthManager): GoogleOAuthClient
}

@Module
@InstallIn(SingletonComponent::class)
object GoogleOAuthModule {

    @Provides
    @Singleton
    fun provideGoogleOAuthSettings(): GoogleOAuthSettings = GoogleOAuthSettings(
        clientId = GoogleOAuthConfig.clientId,
        redirectUri = GoogleOAuthConfig.redirectUri,
        scope = GoogleOAuthConfig.scope,
    )
}
