package com.example.scanpro.core.plan

import com.example.scanpro.feature.tools.ALL_TOOLS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** F813: the app ships with one plan, under which every tool is free and nothing is for sale. */
class PlanTest {
    @Test fun `every tool is free under the plan the app ships with`() {
        assertTrue(ALL_TOOLS.isNotEmpty())
        ALL_TOOLS.forEach { assertTrue(it.id, FreePlan.allows(it.id)) }
        assertTrue("a tool added later too", FreePlan.allows("a_tool_added_later"))
        assertFalse(FreePlan.owned.value)
        assertNull("no price: nothing is sold", FreePlan.price.value)
    }
}
