package org.videolan.television.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import org.videolan.television.metadata.MediaMetadataProvider
import org.videolan.television.metadata.MedialibraryMediaMetadataProvider

@Module
@InstallIn(ViewModelComponent::class)
abstract class MediaMetadataModule {
    @Binds
    abstract fun bindMediaMetadataProvider(provider: MedialibraryMediaMetadataProvider): MediaMetadataProvider
}
