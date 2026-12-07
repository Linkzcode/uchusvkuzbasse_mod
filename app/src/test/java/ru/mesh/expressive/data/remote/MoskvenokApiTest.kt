package ru.mesh.expressive.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoskvenokApiTest {

    @Test
    fun `enabling a doc keeps every already connected service`() {
        val current = MoskvenokSettings(
            profile = listOf(1, 7, 22),
            favorites = listOf(2, 7)
        )

        val updated = MoskvenokApi.withDocEnabled(current, docId = 31)

        assertEquals(listOf(1, 7, 22, 31), updated.profile)
        assertEquals(listOf(2, 7, 31), updated.favorites)
    }

    @Test
    fun `enabling an already connected doc does not duplicate it`() {
        val current = MoskvenokSettings(
            profile = listOf(1, 22),
            favorites = listOf(22)
        )

        val updated = MoskvenokApi.withDocEnabled(current)

        assertEquals(listOf(1, 22), updated.profile)
        assertEquals(listOf(22), updated.favorites)
    }

    @Test
    fun `missing lists are treated as empty but still preserve the new doc`() {
        val updated = MoskvenokApi.withDocEnabled(MoskvenokSettings())

        assertEquals(listOf(MoskvenokApi.MOSKVENOK_DOC_ID), updated.profile)
        assertEquals(listOf(MoskvenokApi.MOSKVENOK_DOC_ID), updated.favorites)
    }

    @Test
    fun `enabled check uses the selected profile list`() {
        assertTrue(MoskvenokApi.isDocEnabled(MoskvenokSettings(profile = listOf(1, 22))))
        assertFalse(MoskvenokApi.isDocEnabled(MoskvenokSettings(profile = listOf(1, 7))))
        assertFalse(MoskvenokApi.isDocEnabled(null))
    }

    @Test
    fun `settings without either list are rejected before saving`() {
        assertFalse(MoskvenokApi.canMergeSettings(null))
        assertFalse(MoskvenokApi.canMergeSettings(MoskvenokSettings()))
        assertTrue(MoskvenokApi.canMergeSettings(MoskvenokSettings(profile = emptyList())))
        assertTrue(MoskvenokApi.canMergeSettings(MoskvenokSettings(favorites = emptyList())))
    }
}
