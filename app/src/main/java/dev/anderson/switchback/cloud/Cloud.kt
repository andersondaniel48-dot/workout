package dev.anderson.switchback.cloud

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dev.anderson.switchback.BuildConfig
import dev.anderson.switchback.SwitchbackApp
import dev.anderson.switchback.data.AppJson
import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.Store
import dev.anderson.switchback.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class CloudUser(val name: String?, val email: String?)

/**
 * Google sign-in (Credential Manager + Firebase Auth), a Firestore backup of the
 * whole training state, and a topic subscription for "new version" pushes.
 * Everything here is inert until google-services.json is added to the build.
 */
object Cloud {
    private val _user = MutableStateFlow<CloudUser?>(null)
    val user: StateFlow<CloudUser?> = _user.asStateFlow()

    private val _lastSync = MutableStateFlow<Long?>(null)
    val lastSync: StateFlow<Long?> = _lastSync.asStateFlow()

    fun available(ctx: Context): Boolean = runCatching { FirebaseApp.getApps(ctx).isNotEmpty() }.getOrDefault(false)

    @OptIn(FlowPreview::class)
    fun init(app: SwitchbackApp, store: Store, scope: CoroutineScope) {
        if (!available(app)) return
        FirebaseAuth.getInstance().addAuthStateListener { auth ->
            _user.value = auth.currentUser?.let { CloudUser(it.displayName, it.email) }
        }
        runCatching { FirebaseMessaging.getInstance().subscribeToTopic(UPDATE_TOPIC) }
        scope.launch {
            store.state.map { it.updatedAt }.distinctUntilChanged().drop(1).debounce(4_000).collect {
                if (FirebaseAuth.getInstance().currentUser != null) {
                    runCatching { push(store.state.value) }
                }
            }
        }
    }

    private fun webClientId(ctx: Context): String? {
        val id = ctx.resources.getIdentifier("default_web_client_id", "string", ctx.packageName)
        return if (id != 0) ctx.getString(id) else null
    }

    /** Returns null on success, or a message to show. */
    suspend fun signIn(activity: Activity, store: Store): String? {
        if (!available(activity)) return "Google sign-in needs the Firebase setup from the README."
        val clientId = webClientId(activity) ?: return "Google sign-in needs the Firebase setup from the README."
        return try {
            val option = GetSignInWithGoogleOption.Builder(clientId).build()
            val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
            val result = CredentialManager.create(activity).getCredential(activity, request)
            val credential = result.credential
            if (credential !is CustomCredential ||
                credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                return "Google returned an unexpected credential. Try again."
            }
            val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
            FirebaseAuth.getInstance()
                .signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                .await()
            restoreOrBackup(store)
            null
        } catch (e: GetCredentialCancellationException) {
            null
        } catch (e: Exception) {
            "Sign-in failed: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    suspend fun signOut(ctx: Context) {
        if (!available(ctx)) return
        FirebaseAuth.getInstance().signOut()
        runCatching { CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest()) }
    }

    private suspend fun restoreOrBackup(store: Store) {
        val local = store.state.value
        val remote = runCatching { pull() }.getOrNull()
        val remoteIsRicher = remote != null && remote.onboarded &&
            (remote.log.size > local.log.size ||
                (remote.log.size == local.log.size && remote.updatedAt > local.updatedAt))
        if (remoteIsRicher && remote != null) store.replace(remote) else push(local)
    }

    private fun doc() = FirebaseAuth.getInstance().currentUser?.uid?.let {
        FirebaseFirestore.getInstance().collection("users").document(it)
    }

    suspend fun push(state: AppState) {
        val d = doc() ?: return
        d.set(
            mapOf(
                "state" to AppJson.encodeToString(AppState.serializer(), state),
                "updatedAt" to state.updatedAt,
                "appVersion" to BuildConfig.VERSION_CODE,
            )
        ).await()
        _lastSync.value = System.currentTimeMillis()
    }

    private suspend fun pull(): AppState? {
        val d = doc() ?: return null
        val json = d.get().await().getString("state") ?: return null
        return AppJson.decodeFromString(AppState.serializer(), json)
    }

    const val UPDATE_TOPIC = "updates"
}

/** Data-only pushes: "update" means a new release is on GitHub. */
class PushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        when (message.data["type"]) {
            "update" -> Updater.enqueueNow(applicationContext)
        }
    }

    override fun onNewToken(token: String) {
        runCatching { FirebaseMessaging.getInstance().subscribeToTopic(Cloud.UPDATE_TOPIC) }
    }
}
