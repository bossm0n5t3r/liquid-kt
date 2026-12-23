package com.m0n5t3r.boss.liquid.internal.runtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RenderContextTest {
    @Test
    fun `innermost bindings win while absent names inherit from outer scopes and environment`() {
        val context = RenderContext(mapOf("name" to "global", "globalOnly" to "environment"))
        context.push(mapOf("name" to "outer", "outerOnly" to 10))
        context.push(mapOf("name" to "inner"))

        assertEquals("inner", context.get("name"))
        assertEquals(10, context.get("outerOnly"))
        assertEquals("environment", context.get("globalOnly"))
        assertNull(context.get("missing"))
    }

    @Test
    fun `explicit null shadows non null values in both the outer scope and environment`() {
        val context = RenderContext(mapOf("name" to "global"))
        context.push(mapOf("name" to "outer"))
        context.push(mapOf("name" to null))

        assertNull(context.get("name"))
    }

    @Test
    fun `false remains a binding rather than falling back to a truthy value`() {
        val context = RenderContext(mapOf("enabled" to true))
        context.push(mapOf("enabled" to false))

        assertEquals(false, context.get("enabled"))
    }

    @Test
    fun `pop removes local names and restores the previous binding in stack order`() {
        val context = RenderContext(mapOf("name" to "global"))
        context.push(mapOf("name" to "outer", "outerOnly" to 10))
        context.push(mapOf("name" to "inner", "innerOnly" to 20))

        context.pop()
        assertEquals("outer", context.get("name"))
        assertNull(context.get("innerOnly"))

        context.push(mapOf("name" to "replacement"))
        assertEquals("replacement", context.get("name"))
        context.pop()
        assertEquals("outer", context.get("name"))
        assertEquals(10, context.get("outerOnly"))

        context.pop()
        assertEquals("global", context.get("name"))
        assertNull(context.get("outerOnly"))
    }

    @Test
    fun `an empty scope still occupies a stack level without hiding inherited bindings`() {
        val context = RenderContext(mapOf("name" to "global"))
        context.push(mapOf("name" to "outer"))
        context.push(emptyMap())

        assertEquals("outer", context.get("name"))
        context.pop()
        assertEquals("outer", context.get("name"))
        context.pop()
        assertEquals("global", context.get("name"))
    }

    @Test
    fun `contexts sharing an environment have independent scope stacks`() {
        val environment = mapOf("name" to "global")
        val first = RenderContext(environment)
        val second = RenderContext(environment)
        first.push(mapOf("name" to "first"))
        second.push(mapOf("name" to "second"))

        assertEquals("first", first.get("name"))
        assertEquals("second", second.get("name"))
        first.pop()
        assertEquals("global", first.get("name"))
        assertEquals("second", second.get("name"))
        second.pop()
        assertEquals("global", second.get("name"))
    }
}
