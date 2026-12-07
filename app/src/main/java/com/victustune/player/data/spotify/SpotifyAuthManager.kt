package com.victustune.player.data.spotify

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.victustune.player.BuildConfig
import com.victustune.player.data.auth.CryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

class SpotifyAuthManager(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val cryptoManager: CryptoManager = CryptoManager()
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val tokenMutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    val redirectUri: String = "${context.packageName}://spotify-callback"

    private val _clientIdFlow = MutableStateFlow(loadConfiguredClientId())
    val clientIdFlow: StateFlow<String> = _clientIdFlow.asStateFlow()

    private val _authState = MutableStateFlow<SpotifyAuthState>(SpotifyAuthState.LoggedOut)
    val authState: StateFlow<SpotifyAuthState> = _authState.asStateFlow()

    @Volatile
    private var cachedAccessToken: String? = null

    @Volatile
    private var cachedRefreshToken: String? = null

    @Volatile
    private var cachedExpiresAtMs: Long = 0L

    init {
        loadStoredSession()
    }

    private fun loadConfiguredClientId(): String {
        val stored = prefs.getString(KEY_CUSTOM_CLIENT_ID, null)?.trim().orEmpty()
        return stored.ifBlank { BuildConfig.SPOTIFY_CLIENT_ID.trim() }
    }

    fun getCustomClientId(): String = prefs.getString(KEY_CUSTOM_CLIENT_ID, null)?.trim().orEmpty()

    fun getEffectiveClientId(): String = _clientIdFlow.value.trim()

    fun hasClientIdConfigured(): Boolean = getEffectiveClientId().isNotBlank()

    fun saveCustomClientId(clientId: String) {
        val clean = clientId.trim()
        prefs.edit().putString(KEY_CUSTOM_CLIENT_ID, clean).apply()
        _clientIdFlow.value = clean.ifBlank { BuildConfig.SPOTIFY_CLIENT_ID.trim() }
    }

    fun isConnected(): Boolean = _authState.value is SpotifyAuthState.Connected

    private fun loadStoredSession() {
        val encAccess = prefs.getString(KEY_ENC_ACCESS_TOKEN, null)
        val encRefresh = prefs.getString(KEY_ENC_REFRESH_TOKEN, null)
        val access = encAccess?.let { cryptoManager.decrypt(it) }
        val refresh = encRefresh?.let { cryptoManager.decrypt(it) }
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT_MS, 0L)

        if (!access.isNullOrBlank() || !refresh.isNullOrBlank()) {
            cachedAccessToken = access
            cachedRefreshToken = refresh
            cachedExpiresAtMs = expiresAt
            val profile = readStoredProfile()
            _authState.value = SpotifyAuthState.Connected(profile)
        } else {
            _authState.value = SpotifyAuthState.LoggedOut
        }
    }

    private fun readStoredProfile(): SpotifyUserProfile? {
        val id = prefs.getString(KEY_USER_ID, null)?.takeIf { it.isNotBlank() } ?: return null
        val name = prefs.getString(KEY_USER_NAME, null)?.takeIf { it.isNotBlank() } ?: "Spotify User"
        val avatar = prefs.getString(KEY_USER_AVATAR, null)?.takeIf { it.isNotBlank() }
        return SpotifyUserProfile(id = id, displayName = name, avatarUrl = avatar)
    }

    fun saveProfile(profile: SpotifyUserProfile) {
        prefs.edit()
            .putString(KEY_USER_ID, profile.id)
            .putString(KEY_USER_NAME, profile.displayName)
            .putString(KEY_USER_AVATAR, profile.avatarUrl)
            .apply()
        if (cachedAccessToken != null || cachedRefreshToken != null) {
            _authState.value = SpotifyAuthState.Connected(profile)
        }
    }

    fun startOAuthFlow(launcherContext: Context): Result<Unit> {
        val clientId = getEffectiveClientId()
        if (clientId.isBlank()) {
            return Result.failure(IllegalStateException("Configure your Spotify Client ID first."))
        }

        val codeVerifier = generateRandomBase64Url(64)
        val codeChallenge = computeS256Challenge(codeVerifier)
        val state = generateRandomBase64Url(24)

        prefs.edit()
            .putString(KEY_ENC_PKCE_VERIFIER, cryptoManager.encrypt(codeVerifier))
            .putString(KEY_ENC_OAUTH_STATE, cryptoManager.encrypt(state))
            .apply()

        val authUri = Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", SCOPES)
            .build()

        _authState.value = SpotifyAuthState.Connecting

        return try {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
            customTabsIntent.launchUrl(launcherContext, authUri)
            Result.success(Unit)
        } catch (_: Exception) {
            try {
                val fallbackIntent = Intent(Intent.ACTION_VIEW, authUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launcherContext.startActivity(fallbackIntent)
                Result.success(Unit)
            } catch (e: Exception) {
                loadStoredSession()
                Result.failure(e)
            }
        }
    }

    fun isAuthRedirectUri(uri: Uri?): Boolean {
        if (uri == null) return false
        return uri.scheme == context.packageName && uri.host == "spotify-callback"
    }

    suspend fun handleAuthRedirect(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isAuthRedirectUri(uri)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid Spotify callback URI"))
        }

        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            loadStoredSession()
            val msg = if (error == "access_denied") {
                "Spotify login was cancelled."
            } else {
                "Spotify login failed: $error"
            }
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val returnedState = uri.getQueryParameter("state")
        val code = uri.getQueryParameter("code")
        val expectedState = prefs.getString(KEY_ENC_OAUTH_STATE, null)?.let { cryptoManager.decrypt(it) }
        val codeVerifier = prefs.getString(KEY_ENC_PKCE_VERIFIER, null)?.let { cryptoManager.decrypt(it) }

        prefs.edit()
            .remove(KEY_ENC_OAUTH_STATE)
            .remove(KEY_ENC_PKCE_VERIFIER)
            .apply()

        if (returnedState.isNullOrBlank() || expectedState.isNullOrBlank() || returnedState != expectedState) {
            loadStoredSession()
            return@withContext Result.failure(SecurityException("Spotify OAuth state mismatch. Please try again."))
        }
        if (code.isNullOrBlank() || codeVerifier.isNullOrBlank()) {
            loadStoredSession()
            return@withContext Result.failure(IllegalStateException("Missing Spotify authorization code."))
        }

        val clientId = getEffectiveClientId()
        if (clientId.isBlank()) {
            loadStoredSession()
            return@withContext Result.failure(IllegalStateException("Spotify Client ID is not configured."))
        }

        return@withContext tokenMutex.withLock {
            try {
                val formBody = FormBody.Builder()
                    .add("grant_type", "authorization_code")
                    .add("code", code)
                    .add("redirect_uri", redirectUri)
                    .add("client_id", clientId)
                    .add("code_verifier", codeVerifier)
                    .build()

                val request = Request.Builder()
                    .url(TOKEN_ENDPOINT)
                    .post(formBody)
                    .build()

                val responseBody = okHttpClient.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val desc = parseTokenError(body) ?: "HTTP ${resp.code}"
                        throw IOException("Spotify token exchange failed: $desc")
                    }
                    body
                }

                persistTokenResponse(responseBody)
                _authState.value = SpotifyAuthState.Connected(readStoredProfile())
                Result.success(Unit)
            } catch (e: Exception) {
                loadStoredSession()
                Result.failure(e)
            }
        }
    }

    suspend fun getValidAccessToken(forceRefresh: Boolean = false): String? = withContext(Dispatchers.IO) {
        tokenMutex.withLock {
            val currentAccess = cachedAccessToken
            val now = System.currentTimeMillis()
            if (!forceRefresh && !currentAccess.isNullOrBlank() && now < (cachedExpiresAtMs - 60_000L)) {
                return@withLock currentAccess
            }

            val refreshToken = cachedRefreshToken
            val clientId = getEffectiveClientId()
            if (refreshToken.isNullOrBlank() || clientId.isBlank()) {
                return@withLock null
            }

            try {
                val formBody = FormBody.Builder()
                    .add("grant_type", "refresh_token")
                    .add("refresh_token", refreshToken)
                    .add("client_id", clientId)
                    .build()

                val request = Request.Builder()
                    .url(TOKEN_ENDPOINT)
                    .post(formBody)
                    .build()

                okHttpClient.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        if (resp.code == 400 || resp.code == 401) {
                            clearTokensLocked()
                        }
                        return@withLock null
                    }
                    persistTokenResponse(body, fallbackRefreshToken = refreshToken)
                    return@withLock cachedAccessToken
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    fun disconnect() {
        cachedAccessToken = null
        cachedRefreshToken = null
        cachedExpiresAtMs = 0L
        prefs.edit()
            .remove(KEY_ENC_ACCESS_TOKEN)
            .remove(KEY_ENC_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT_MS)
            .remove(KEY_ENC_PKCE_VERIFIER)
            .remove(KEY_ENC_OAUTH_STATE)
            .remove(KEY_USER_ID)
            .remove(KEY_USER_NAME)
            .remove(KEY_USER_AVATAR)
            .apply()
        _authState.value = SpotifyAuthState.LoggedOut
    }

    private fun clearTokensLocked() {
        cachedAccessToken = null
        cachedRefreshToken = null
        cachedExpiresAtMs = 0L
        prefs.edit()
            .remove(KEY_ENC_ACCESS_TOKEN)
            .remove(KEY_ENC_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT_MS)
            .apply()
        _authState.value = SpotifyAuthState.LoggedOut
    }

    private fun persistTokenResponse(responseBody: String, fallbackRefreshToken: String? = null) {
        val obj = json.parseToJsonElement(responseBody).jsonObject
        val accessToken = obj["access_token"]?.jsonPrimitive?.contentOrNull
            ?: throw IOException("Spotify response missing access_token")
        val refreshToken = obj["refresh_token"]?.jsonPrimitive?.contentOrNull ?: fallbackRefreshToken
        val expiresInSec = obj["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600L
        val expiresAtMs = System.currentTimeMillis() + (expiresInSec * 1000L)

        cachedAccessToken = accessToken
        cachedRefreshToken = refreshToken
        cachedExpiresAtMs = expiresAtMs

        val editor = prefs.edit()
            .putString(KEY_ENC_ACCESS_TOKEN, cryptoManager.encrypt(accessToken))
            .putLong(KEY_EXPIRES_AT_MS, expiresAtMs)
        if (!refreshToken.isNullOrBlank()) {
            editor.putString(KEY_ENC_REFRESH_TOKEN, cryptoManager.encrypt(refreshToken))
        }
        editor.apply()
    }

    private fun parseTokenError(body: String): String? {
        return try {
            val obj = json.parseToJsonElement(body).jsonObject
            obj["error_description"]?.jsonPrimitive?.contentOrNull
                ?: obj["error"]?.jsonPrimitive?.contentOrNull
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val PREFS_NAME = "victustune_spotify_auth"
        private const val KEY_CUSTOM_CLIENT_ID = "custom_client_id"
        private const val KEY_ENC_ACCESS_TOKEN = "enc_access_token"
        private const val KEY_ENC_REFRESH_TOKEN = "enc_refresh_token"
        private const val KEY_EXPIRES_AT_MS = "expires_at_ms"
        private const val KEY_ENC_PKCE_VERIFIER = "enc_pkce_verifier"
        private const val KEY_ENC_OAUTH_STATE = "enc_oauth_state"
        private const val KEY_USER_ID = "spotify_user_id"
        private const val KEY_USER_NAME = "spotify_user_name"
        private const val KEY_USER_AVATAR = "spotify_user_avatar"

        private const val AUTH_ENDPOINT = "https://accounts.spotify.com/authorize"
        private const val TOKEN_ENDPOINT = "https://accounts.spotify.com/api/token"
        private const val SCOPES = "playlist-read-private playlist-read-collaborative user-library-read"

        internal fun generateRandomBase64Url(byteCount: Int): String {
            val bytes = ByteArray(byteCount)
            SecureRandom().nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        internal fun computeS256Challenge(verifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(verifier.toByteArray(Charsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }
    }
}
