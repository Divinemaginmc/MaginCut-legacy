package com.example.engine.identity

import android.app.ActivityManager
import android.content.Context
import com.example.core.telemetry.SupabaseRpc
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.auth
import com.google.firebase.Firebase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * ⚑ LANDMARK Identity engine · Account deletion (v-2:2, Settings → Account and Help & data).
 * 1. Server: telemetry, progress, the encrypted MAGIN-X memory vault (`delete_my_data`).
 * 2. The Google/Firebase account record of this app.
 * 3. Everything on this phone (app data, keys in the Keystore, caches) — the app closes afterwards.
 * If Firebase needs a fresh sign-in first, nothing local is wiped and the user is told what to do.
 */
object AccountDeletion {
    sealed class Result {
        data object Done : Result()
        data class NeedsRecentLogin(val message: String) : Result()
        data class Failed(val message: String) : Result()
    }

    suspend fun deleteEverything(context: Context): Result = withContext(Dispatchers.IO) {
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
        val uid = user?.uid ?: runCatching { com.example.core.telemetry.Telemetry.identity().uid }.getOrDefault("")
        if (uid.isNotBlank()) {
            val slot = runCatching { com.example.ai.magin.MaginMemoryCloud.slot(uid) }.getOrDefault("")
            val raw = SupabaseRpc.rpc("delete_my_data", JSONObject().put("p_uid", uid).put("p_slot", slot))
            val ok = raw != null && runCatching { JSONObject(raw).optBoolean("ok") }.getOrDefault(false)
            if (!ok) return@withContext Result.Failed("Couldn't reach the server. Check your connection and try again.")
        }
        Handles.releaseMine(context)   // free my @handle for someone else
        if (user != null) {
            try {
                user.delete().await()
            } catch (e: FirebaseAuthRecentLoginRequiredException) {
                return@withContext Result.NeedsRecentLogin("For safety, sign out, sign in again, then tap Delete account once more. Your server data is already deleted.")
            } catch (e: Exception) {
                return@withContext Result.Failed(e.localizedMessage ?: "Couldn't delete the account.")
            }
        }
        wipeLocal(context)
        Result.Done
    }

    /** Clears all app data on this phone; Android closes the app. */
    fun wipeLocal(context: Context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am?.clearApplicationUserData() != true) {
            // Fallback: delete what we can.
            runCatching { context.cacheDir.deleteRecursively() }
            runCatching { context.filesDir.deleteRecursively() }
            runCatching { java.io.File(context.applicationInfo.dataDir, "shared_prefs").deleteRecursively() }
            runCatching { context.databaseList().forEach { context.deleteDatabase(it) } }
        }
    }
}
