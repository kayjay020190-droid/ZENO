package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Per-user cloud persistence repository backed by the provisioned named Firestore database.
 * Strictly isolated under /users/{uid} and /users/{uid}/messages so every customer account
 * operates independently across devices.
 */
class UserCloudRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing cloud storage.")
        }
        return uid
    }

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureProfileExists(
        displayName: String,
        email: String,
        photoUrl: String?,
        preferredProvider: AiProvider,
        customInstructions: String,
        onboardingCompleted: Boolean
    ): Result<UserProfile> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserProfile(userId = uid)
                val patch = mutableMapOf<String, Any?>(
                    "displayName" to displayName.take(120),
                    "email" to email.take(200),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!photoUrl.isNullOrBlank()) {
                    patch["photoUrl"] = photoUrl.take(600)
                }
                ref.update(patch.filterValues { it != null }).await()
                Result.success(existing.copy(displayName = displayName, email = email, photoUrl = photoUrl ?: existing.photoUrl))
            } else {
                val payload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "displayName" to displayName.ifBlank { "Zeno User" }.take(120),
                    "email" to email.take(200),
                    "photoUrl" to photoUrl?.takeIf { it.isNotBlank() }?.take(600),
                    "preferredProvider" to preferredProvider.name,
                    "customInstructions" to customInstructions.take(2000),
                    "subscriptionTier" to "free",
                    "subscriptionActive" to false,
                    "onboardingCompleted" to onboardingCompleted,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
                Result.success(
                    UserProfile(
                        id = uid,
                        userId = uid,
                        displayName = displayName.ifBlank { "Zeno User" },
                        email = email,
                        photoUrl = photoUrl,
                        preferredProvider = preferredProvider.name,
                        customInstructions = customInstructions,
                        subscriptionTier = "free",
                        subscriptionActive = false,
                        onboardingCompleted = onboardingCompleted
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePreferences(
        preferredProvider: AiProvider? = null,
        customInstructions: String? = null,
        onboardingCompleted: Boolean? = null
    ): Result<Unit> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val patch = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (preferredProvider != null) patch["preferredProvider"] = preferredProvider.name
            if (customInstructions != null) patch["customInstructions"] = customInstructions.take(2000)
            if (onboardingCompleted != null) patch["onboardingCompleted"] = onboardingCompleted
            ref.update(patch).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun syncSubscriptionEntitlement(
        active: Boolean,
        productId: String?
    ): Result<Unit> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val patch = mutableMapOf<String, Any?>(
                "subscriptionTier" to if (active) "pro" else "free",
                "subscriptionActive" to active,
                "subscriptionProductId" to if (active) productId?.take(128) else null,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.update(patch).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeMessages(userId: String): Flow<List<ChatMessage>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        val path = "users/$userId/messages"
        emitAll(
            db.collection("users").document(userId).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(80)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { doc ->
                            val sender = enumValues<MessageSender>().firstOrNull { it.name == doc.sender }
                                ?: MessageSender.NORA
                            val act = if (!doc.actionLabel.isNullOrBlank() && !doc.actionType.isNullOrBlank()) {
                                ExecutedAction(
                                    actionType = doc.actionType,
                                    label = doc.actionLabel,
                                    detail = doc.actionDetail.orEmpty(),
                                    succeeded = doc.actionSucceeded ?: true,
                                    timestampMs = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                                )
                            } else null
                            ChatMessage(
                                id = doc.id,
                                sender = sender,
                                text = doc.text,
                                timestampMs = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                                executedAction = act,
                                isError = doc.errorFlag
                            )
                        }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addMessage(message: ChatMessage): Result<Unit> {
        var path = "users/unauthenticated/messages"
        return try {
            val uid = requireUserId()
            val safeText = message.text.trim().take(4000)
            if (safeText.isEmpty()) return Result.success(Unit)
            val col = db.collection("users").document(uid).collection("messages")
            val docRef = col.document()
            path = docRef.path
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "sender" to message.sender.name,
                "text" to safeText,
                "actionLabel" to message.executedAction?.label?.take(120),
                "actionDetail" to message.executedAction?.detail?.take(240),
                "actionType" to message.executedAction?.actionType?.take(64),
                "actionSucceeded" to message.executedAction?.succeeded,
                "errorFlag" to message.isError,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearMessages(): Result<Unit> {
        var path = "users/unauthenticated/messages"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("messages")
            path = col.path
            val snap = col.get().await()
            if (snap.isEmpty) return Result.success(Unit)
            val batch = db.batch()
            snap.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
