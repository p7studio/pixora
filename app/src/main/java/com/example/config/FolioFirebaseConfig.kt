package com.example.config

import android.content.Context
import com.example.R
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings

/**
 * Centralized Firebase configuration boundary.
 * All Firebase project identifiers (firestore_database_id, default_web_client_id)
 * are resolved exclusively from generated Android resources (firebase_applet_config.xml
 * and google-services.json), so swapping Firebase projects requires replacing only those
 * config files.
 */
object FolioFirebaseConfig {
    private const val LOCAL_CACHE_SIZE_BYTES = 40L * 1024L * 1024L

    @Volatile
    private var cacheConfigured = false

    fun getDatabaseId(context: Context): String {
        return context.applicationContext.getString(R.string.firestore_database_id)
    }

    fun getFirestore(context: Context): FirebaseFirestore {
        val db = FirebaseFirestore.getInstance(getDatabaseId(context))
        if (!cacheConfigured) {
            synchronized(this) {
                if (!cacheConfigured) {
                    runCatching {
                        val settings = FirebaseFirestoreSettings.Builder()
                            .setLocalCacheSettings(
                                PersistentCacheSettings.newBuilder()
                                    .setSizeBytes(LOCAL_CACHE_SIZE_BYTES)
                                    .build()
                            )
                            .build()
                        db.firestoreSettings = settings
                    }
                    cacheConfigured = true
                }
            }
        }
        return db
    }

    fun getWebClientIdOrNull(context: Context): String? {
        return try {
            context.applicationContext.getString(R.string.default_web_client_id).takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }
}
