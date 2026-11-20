package com.alfifi.tvtracker.core.data.di

import com.alfifi.tvtracker.core.data.webimport.AndroidWebImportText
import com.alfifi.tvtracker.core.data.webimport.WebImportText
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** The importer asks for copy, never for the Android class that resolves it. */
@Module
@InstallIn(SingletonComponent::class)
abstract class WebImportTextModule {

    @Binds
    @Singleton
    abstract fun bindWebImportText(impl: AndroidWebImportText): WebImportText
}
