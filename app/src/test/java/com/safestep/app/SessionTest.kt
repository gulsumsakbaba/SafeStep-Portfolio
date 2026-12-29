package com.safestep.app

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SessionTest {
    private val address = "test@example.org"
    private val auth = object : AuthRepository {
        override var email: String? = null
        var registration: Boolean? = null
        var synced = false

        override suspend fun authenticate(email: String, password: String, register: Boolean) {
            check(password == "correct")
            registration = register
            this.email = email
        }

        override suspend fun syncProfile() { synced = true }
        override fun logout() { email = null }
    }

    private fun model() = SafeStepModel(RuntimeEnvironment.getApplication(), auth, null)

    @Test fun loginOpensMapAndSyncsProfile() {
        val model = model()
        assertFalse(model.showPlanner)
        model.login(address, "correct", false)
        assertEquals(false, auth.registration)
        assertEquals(address, model.email)
        assertTrue(model.showPlanner && model.profileReady && auth.synced)
    }

    @Test fun registrationReplacesGuestSession() {
        val model = model()
        model.continueAsGuest()
        assertTrue(model.showPlanner && model.guest)
        assertFalse(model.profileReady)
        assertNull(auth.registration)
        model.login(address, "correct", true)
        assertEquals(true, auth.registration)
        assertFalse(model.guest)
        assertTrue(model.profileReady && model.showPlanner)
    }

    @Test fun guestCannotWriteReports() {
        val reports = object : HazardRepository {
            override fun latest() = kotlinx.coroutines.flow.emptyFlow<List<Hazard>>()
            override suspend fun add(point: Point, description: String) = fail("Misafir ekleyemez")
            override suspend fun edit(id: String, description: String) = fail("Misafir düzenleyemez")
            override suspend fun delete(id: String) = fail("Misafir silemez")
        }
        val model = SafeStepModel(RuntimeEnvironment.getApplication(), auth, reports)
        model.continueAsGuest()
        model.save(null, "Buz") { fail() }
        assertNotNull(model.error)
        model.save("id", "Buz") { fail() }
        assertNotNull(model.error)
        model.delete("id")
        assertNotNull(model.error)
        assertTrue(model.guest)
    }

    @Test fun existingSessionSkipsLogin() {
        auth.email = address
        val model = model()
        assertTrue(model.showPlanner)
        assertNull(auth.registration)
        assertTrue(auth.synced)
    }

    @Test fun logoutReturnsToLoginEvenAfterGuestUpgrade() {
        val model = model()
        model.continueAsGuest()
        model.login(address, "correct", false)
        assertTrue(model.profileReady)
        model.logout()
        assertNull(auth.email)
        assertFalse(model.showPlanner)
        assertFalse(model.profileReady)
        assertFalse(model().showPlanner)
    }

    @Test fun failedLoginAllowsRetry() {
        val model = model()
        model.login(address, "incorrect", false)
        assertNotNull(model.error)
        assertFalse(model.busy || model.showPlanner)
        model.login(address, "correct", false)
        assertNull(model.error)
        assertTrue(model.showPlanner)
    }
}
