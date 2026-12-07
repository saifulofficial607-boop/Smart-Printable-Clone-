package com.example.firebase

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(
    error: Exception,
    operationType: OperationType,
    path: String?,
    auth: FirebaseAuth = Firebase.auth
): Nothing {
    val user = auth.currentUser
    val providers = JSONArray().apply {
        user?.providerData?.forEach { p ->
            put(
                JSONObject()
                    .put("providerId", p.providerId)
                    .put("displayName", p.displayName ?: JSONObject.NULL)
                    .put("email", p.email ?: JSONObject.NULL)
                    .put("photoUrl", p.photoUrl?.toString() ?: JSONObject.NULL)
            )
        }
    }
    val errInfo = JSONObject()
        .put("error", error.message ?: error.toString())
        .put("operationType", operationType.value)
        .put("path", path ?: JSONObject.NULL)
        .put(
            "authInfo",
            JSONObject()
                .put("userId", user?.uid ?: JSONObject.NULL)
                .put("email", user?.email ?: JSONObject.NULL)
                .put("emailVerified", user?.isEmailVerified ?: false)
                .put("isAnonymous", user?.isAnonymous ?: false)
                .put("tenantId", user?.tenantId ?: JSONObject.NULL)
                .put("providerInfo", providers)
        )
    Log.e("FirestoreError", "Firestore Error: $errInfo", error)
    throw error
}
