package com.example.videocapture.di;

import dagger.Module;
import dagger.Provides;
import dagger.hilt.InstallIn;
import dagger.hilt.components.SingletonComponent;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.inject.Singleton;

/** Other dependencies use constructor injection; only the shared executor needs a provider. */
@Module
@InstallIn(SingletonComponent.class)
public final class AppModule {
    @Provides
    @Singleton
    public static ExecutorService executor() { return Executors.newSingleThreadExecutor(); }
}