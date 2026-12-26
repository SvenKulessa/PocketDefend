package com.example.devicecare

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class DevGuardPolicyTest {
    @Test fun deniesProtectedNames() {
        listOf(".env", "credentials.md", "API_TOKEN.txt", "render.txt", "venv", "id_key.kt", "../x", "a/b", "a\\b").forEach {
            assertTrue(it, DevGuardPolicy.protectedName(it))
            assertFalse(DevGuardPolicy.eligible(it))
        }
    }
    @Test fun allowlistAndScope() {
        assertTrue(DevGuardPolicy.eligible("Main.kt"))
        assertFalse(DevGuardPolicy.eligible("archive.zip"))
        assertTrue(DevGuardPolicy.workspaceIdAllowed("primary:Documents/project"))
        assertFalse(DevGuardPolicy.workspaceIdAllowed("primary:"))
        assertFalse(DevGuardPolicy.workspaceIdAllowed("primary:Documents/.git"))
        assertFalse(DevGuardPolicy.workspaceIdAllowed("primary:Documents/../project"))
        assertTrue(DevGuardPolicy.directChild("primary:Documents/project", "primary:Documents/project/Main.kt", "Main.kt"))
        assertFalse(DevGuardPolicy.directChild("primary:Documents/project", "primary:Documents/other/Main.kt", "Main.kt"))
    }
    @Test fun knownDigest() {
        val data = "abc".toByteArray()
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            DevGuardPolicy.hex(DevGuardPolicy.digest(ByteArrayInputStream(data), 3, 3) {}))
    }
    @Test fun rejectsShortLongAndOverBudget() {
        listOf(2L to 3, 4L to 4, 3L to 2, -1L to 5).forEach { (size, budget) ->
            assertThrows(IllegalArgumentException::class.java) {
                DevGuardPolicy.digest(ByteArrayInputStream("abc".toByteArray()), size, budget) {}
            }
        }
    }
    @Test fun cancellationPropagates() {
        assertThrows(IllegalStateException::class.java) {
            DevGuardPolicy.digest(ByteArrayInputStream(byteArrayOf(1)), 1, 1) { error("cancel") }
        }
    }
}
