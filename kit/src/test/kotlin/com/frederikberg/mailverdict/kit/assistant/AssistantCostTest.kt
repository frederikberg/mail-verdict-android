package com.frederikberg.mailverdict.kit.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantCostTest {
    @Test
    fun euroAmountsReadTheSameOnEveryDevice() {
        assertEquals("€0.42", AssistantCost.euros(0.42))
        assertEquals("€1,234.50", AssistantCost.euros(1234.5))
    }
}
