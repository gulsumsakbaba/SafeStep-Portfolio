package com.safestep.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class FirebaseIntegrationTest {

    @Test
    fun firebaseInitializationTest() {
        val app = FirebaseApp.getInstance()
        assertNotNull(app)
        assertFalse(app.options.projectId.isNullOrBlank())
    }

    @Test
    fun firebaseAuthInitializationTest() {
        assertNotNull(FirebaseAuth.getInstance())
    }

    @Test
    fun firestoreInitializationTest() {
        assertNotNull(FirebaseFirestore.getInstance())
    }

    @Test
    fun firestoreServerSecurityTest() {
        assertNull(FirebaseAuth.getInstance().currentUser)

        val firestore = FirebaseFirestore.getInstance()

        try {
            Tasks.await(
                firestore.collection("users")
                    .document("safestep-integration-test")
                    .get(Source.SERVER),
                30,
                TimeUnit.SECONDS
            )

            fail("Yetkisiz erisim engellenmeliydi.")

        } catch (e: ExecutionException) {
            val cause = e.cause

            assertTrue(cause is FirebaseFirestoreException)

            assertEquals(
                FirebaseFirestoreException.Code.PERMISSION_DENIED,
                (cause as FirebaseFirestoreException).code
            )
        }
    }
}