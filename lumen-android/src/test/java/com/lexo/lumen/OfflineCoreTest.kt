package com.lexo.lumen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineCoreTest {
    @Test fun greetingWorksWithoutModel() {
        val reply = OfflineCore.respond("Oi")
        assertEquals("greeting", reply?.intent)
        assertTrue(reply?.text?.contains("AURION") == true)
    }

    @Test fun arithmeticUsesOperatorPrecedence() {
        val reply = OfflineCore.respond("quanto é 12 + 3 * 4")
        assertEquals("arithmetic", reply?.intent)
        assertTrue(reply?.text?.contains("24") == true)
    }

    @Test fun arithmeticSupportsParenthesesAndDivision() {
        val reply = OfflineCore.respond("calcule (20 - 8) / 3")
        assertEquals("arithmetic", reply?.intent)
        assertTrue(reply?.text?.contains("4") == true)
    }

    @Test fun divisionByZeroIsHandledExplicitly() {
        val reply = OfflineCore.respond("calcule 10 / 0")
        assertEquals("math_error", reply?.intent)
    }

    @Test fun openEndedPromptIsNotPretendedToBeSolved() {
        assertNull(OfflineCore.respond("Crie um plano de negócios completo para mim"))
    }

    @Test fun recallOnlyUsesSuppliedContext() {
        val reply = OfflineCore.respond("O que você sabe sobre meu projeto?", "Projeto: AURION Android")
        assertEquals("context_recall", reply?.intent)
        assertTrue(reply?.text?.contains("AURION") == true)
    }
}
