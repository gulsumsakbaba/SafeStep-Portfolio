package com.safestep.app

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.time.Instant

data class Hazard(
    val id: String, val point: Point, val description: String,
    val createdAt: Instant, val mine: Boolean
)

interface HazardRepository {
    fun latest(): Flow<List<Hazard>>
    suspend fun add(point: Point, description: String)
    suspend fun edit(id: String, description: String)
    suspend fun delete(id: String)
}

internal fun reportText(value: String) = value.trim().also { require(it.length in 1..200) }

interface AuthRepository {
    val email: String?
    suspend fun authenticate(email: String, password: String, register: Boolean)
    suspend fun syncProfile()
    fun logout()
}

// E-posta yalnızca kullanıcıya özel belgede tutulur.
class Accounts(private val auth: FirebaseAuth, private val db: FirebaseFirestore) : AuthRepository {
    override val email get() = user?.email
    val user get() = auth.currentUser

    override suspend fun authenticate(email: String, password: String, register: Boolean) {
        if (register) auth.createUserWithEmailAndPassword(email.trim(), password).await()
        else auth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    override suspend fun syncProfile() {
        val account = checkNotNull(user)
        db.collection("users").document(account.uid)
            .set(mapOf("email" to account.email), SetOptions.merge()).await()
    }

    override fun logout() = auth.signOut()
}

class FirestoreHazards(
    db: FirebaseFirestore, private val auth: FirebaseAuth
) : HazardRepository {
    private val reports = db.collection("hazards")
    private val uid get() = checkNotNull(auth.currentUser).uid

    // Harita ve liste aynı akışı izler. Ekran kapanınca dinleyici kaldırılır.
    override fun latest(): Flow<List<Hazard>> = callbackFlow {
        val viewer = uid
        val listener = reports.orderBy("createdAt", Query.Direction.DESCENDING).limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val items = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    val time = doc.getTimestamp("createdAt") ?: return@mapNotNull null
                    val lat = doc.getDouble("latitude") ?: return@mapNotNull null
                    val lon = doc.getDouble("longitude") ?: return@mapNotNull null
                    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@mapNotNull null
                    Hazard(doc.id, Point(lat, lon), doc.getString("description") ?: return@mapNotNull null,
                        Instant.ofEpochSecond(time.seconds), doc.getString("owner") == viewer)
                }
                trySend(items)
            }
        awaitClose { listener.remove() }
    }

    override suspend fun add(point: Point, description: String) {
        reports.add(mapOf(
            "owner" to uid, "description" to reportText(description),
            "latitude" to point.latitude, "longitude" to point.longitude,
            "createdAt" to FieldValue.serverTimestamp()
        )).await()
    }

    override suspend fun edit(id: String, description: String) {
        reports.document(id).update("description", reportText(description)).await()
    }

    override suspend fun delete(id: String) {
        reports.document(id).delete().await()
    }
}
