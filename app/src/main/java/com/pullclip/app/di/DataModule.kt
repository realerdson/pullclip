package com.pullclip.app.di

import android.content.Context
import androidx.room.Room
import androidx.work.WorkManager
import com.pullclip.app.BuildConfig
import com.pullclip.app.data.api.MediaApi
import com.pullclip.app.data.db.DownloadDao
import com.pullclip.app.data.db.MusicDao
import com.pullclip.app.data.db.PullClipDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PullClipDatabase =
        Room.databaseBuilder(context, PullClipDatabase::class.java, "pullclip.db")
            .addMigrations(*PullClipDatabase.ALL_MIGRATIONS)
            .build()

    @Provides
    fun provideDownloadDao(db: PullClipDatabase): DownloadDao = db.downloadDao()

    @Provides
    fun provideMusicDao(db: PullClipDatabase): MusicDao = db.musicDao()
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideOkHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            // Keep a user agent the request already has: sites like TikTok expect the one their file link was found with.
            val request = chain.request()
            chain.proceed(
                if (request.header("User-Agent") != null) request
                else request.newBuilder().header("User-Agent", "PullClip/${BuildConfig.VERSION_NAME} (Android)").build(),
            )
        }
        .build()

    @Provides
    @Singleton
    fun provideMediaApi(client: OkHttpClient): MediaApi = Retrofit.Builder()
        .baseUrl("https://localhost/") // placeholder: every MediaApi call passes an absolute @Url
        .client(client)
        .build()
        .create(MediaApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
object WorkModule {
    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)
}
