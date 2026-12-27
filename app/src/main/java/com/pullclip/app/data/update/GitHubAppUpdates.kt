package com.pullclip.app.data.update

import android.os.Build
import com.pullclip.app.BuildConfig
import com.pullclip.app.domain.model.AppRelease
import com.pullclip.app.domain.model.DownloadError
import com.pullclip.app.domain.repository.AppUpdates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Releases on GitHub, in the repository set with `pullclip.updateRepo` in gradle.properties
 * ("owner/name"). Asks GitHub's public API, without an account: the request says only which
 * app version is asking (in the user agent).
 */
@Singleton
class GitHubAppUpdates @Inject constructor(private val client: OkHttpClient) : AppUpdates {
    private val repo = BuildConfig.UPDATE_REPO.trim()

    override val isEnabled: Boolean get() = repo.isNotEmpty()
    override val currentVersion: String get() = BuildConfig.VERSION_NAME

    override suspend fun latest(): AppRelease? = withContext(Dispatchers.IO) {
        check(isEnabled) { "No release repository configured" }
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repo/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        val body = try {
            client.newCall(request).execute().use { response ->
                // GitHub answers 404 for a repository with no release yet.
                if (response.code == 404) return@withContext null
                if (!response.isSuccessful) throw DownloadError.Unreachable("release check answered ${response.code}")
                response.body.string()
            }
        } catch (e: IOException) {
            throw DownloadError.Unreachable("release check failed")
        }
        GitHubReleases.parse(body, Build.SUPPORTED_ABIS.toList())
            ?: throw DownloadError.Unreachable("release check gave no release")
    }
}
