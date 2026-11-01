package com.avtgelt.marmaroty

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.util.SessionCipher
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The Avar session is stored encrypted (SessionCipher); runs on a device, on the app's own prefs. */
@RunWith(AndroidJUnit4::class)
class SessionStorageTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("avar_id_prefs", Context.MODE_PRIVATE)
    private var saved: Map<String, *> = emptyMap<String, Any>()

    @Before fun keepRealSession() { saved = prefs.all.toMap() }

    @After fun restoreRealSession() {
        val editor = prefs.edit().clear()
        saved.forEach { (k, v) -> if (v is String) editor.putString(k, v) }
        editor.commit()
    }

    @Test fun sealOpenRoundTrip() {
        val sealed = SessionCipher.seal("eyJhbGciOi.test.token")
        assertTrue(SessionCipher.isSealed(sealed))
        assertFalse(sealed.contains("eyJhbGciOi"))
        assertEquals("eyJhbGciOi.test.token", SessionCipher.open(sealed))
        // Two seals of the same value differ (fresh IV)
        assertFalse(sealed == SessionCipher.seal("eyJhbGciOi.test.token"))
    }

    @Test fun tamperedValueIsRejected() {
        val sealed = SessionCipher.seal("secret")
        val last = sealed.last()
        val tampered = sealed.dropLast(1) + (if (last == 'A') 'B' else 'A')
        assertNull(SessionCipher.open(tampered))
    }

    @Test fun sessionIsStoredEncrypted() {
        val repo = AvarIdRepository(context)
        repo.saveSession("access-123", "refresh-456", JSONObject().put("handle", "test").put("user_id", "u1"))
        prefs.all.values.forEach { assertTrue(SessionCipher.isSealed(it as String)) }
        assertFalse(prefs.all.values.any { (it as String).contains("refresh-456") })
        assertEquals("refresh-456", repo.getRefreshToken())
        assertEquals("test", repo.getSavedUser()?.username)
    }

    @Test fun oldPlainSessionIsEncryptedOnFirstRead() {
        prefs.edit().clear().putString("refresh_token", "plain-refresh").commit()
        assertEquals("plain-refresh", AvarIdRepository(context).getRefreshToken())
        val stored = prefs.getString("refresh_token", null)!!
        assertTrue(SessionCipher.isSealed(stored))
        assertEquals("plain-refresh", AvarIdRepository(context).getRefreshToken())
    }

    @Test fun unreadableValueEndsTheSession() {
        prefs.edit().clear().putString("refresh_token", "k1:bad:value").putString("access_token", "k1:bad:value").commit()
        assertNull(AvarIdRepository(context).getRefreshToken())
        assertNull(prefs.getString("access_token", null))
    }
}
