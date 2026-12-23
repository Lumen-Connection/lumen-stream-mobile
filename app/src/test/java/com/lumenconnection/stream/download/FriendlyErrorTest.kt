package com.lumenconnection.stream.download

import com.lumenconnection.stream.R
import org.junit.Assert.assertEquals
import org.junit.Test

class FriendlyErrorTest {

    private fun res(stderr: String) = FriendlyError.map(stderr).resId

    @Test
    fun `desconfianca do YouTube nao vira video privado`() {
        assertEquals(R.string.err_bot, res("ERROR: [youtube] x: Sign in to confirm you’re not a bot. Use --cookies"))
        assertEquals(R.string.err_age, res("ERROR: Sign in to confirm your age"))
        assertEquals(R.string.err_private, res("ERROR: Private video"))
    }
}
