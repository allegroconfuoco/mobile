package com.callmetrinity.fuoco

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.callmetrinity.fuoco.account.EncryptedSessionStore
import com.callmetrinity.fuoco.account.Session
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Le chiffrement passe par le Keystore, absent des tests JVM. */
@RunWith(AndroidJUnit4::class)
class SessionStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = File(context.noBackupFilesDir, "session")
    private val store = EncryptedSessionStore(context)
    private var existing: ByteArray? = null

    /** La session de l'app installée est remise en place après le test. */
    @Before
    fun setAside() {
        existing = file.takeIf { it.exists() }?.readBytes()
    }

    @After
    fun putBack() {
        existing?.let(file::writeBytes) ?: file.delete()
    }

    @Test
    fun keepsTheSessionEncrypted() {
        val session = Session("été@fuoco.local", "acces-secret", "renouvellement-secret")
        store.save(session)
        assertEquals(session, EncryptedSessionStore(context).load())
        assertFalse("secret" in file.readBytes().decodeToString())
        store.save(null)
        assertNull(store.load())
    }

    @Test
    fun aDamagedFileMeansSignedOut() {
        store.save(Session("a", "b", "c"))
        file.writeBytes(file.readBytes().also { it[it.lastIndex] = (it.last() + 1).toByte() })
        assertNull(store.load())
        file.writeBytes(ByteArray(3))
        assertNull(store.load())
    }
}
