package org.videolan.television.di

import android.content.Context
import dagger.Binds
import dagger.hilt.EntryPoint
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import org.videolan.television.metadata.MediaMetadataProvider
import org.videolan.television.metadata.MedialibraryMediaMetadataProvider
import org.videolan.television.metadata.PosterMetadataRepository

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaMetadataModule {
    @Binds
    abstract fun bindMediaMetadataProvider(provider: MedialibraryMediaMetadataProvider): MediaMetadataProvider
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PosterUiEntryPoint {
    fun posterRepository(): PosterMetadataRepository
    fun metadataProvider(): MediaMetadataProvider
}

internal fun Context.posterUi(): PosterUiEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, PosterUiEntryPoint::class.java)
