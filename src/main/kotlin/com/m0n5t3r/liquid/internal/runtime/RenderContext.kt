package com.m0n5t3r.liquid.internal.runtime

internal class RenderContext(private val environment: Map<String, Any?>) {
    private val scopes = mutableListOf<Map<String, Any?>>()

    fun get(name: String): Any? {
        for (index in scopes.indices.reversed()) {
            val scope = scopes[index]
            if (scope.containsKey(name)) return scope[name]
        }
        return environment[name]
    }

    fun push(scope: Map<String, Any?>) {
        scopes.add(scope)
    }

    fun pop() {
        scopes.removeAt(scopes.lastIndex)
    }
}
