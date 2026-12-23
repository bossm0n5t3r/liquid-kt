package com.m0n5t3r.boss.liquid.spec

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

object LiquidSpecServer {
    private val session = LiquidSpecSession()

    fun run() {
        val reader = BufferedReader(InputStreamReader(System.`in`, Charsets.UTF_8))
        val writer = OutputStreamWriter(System.out, Charsets.UTF_8)
        writer.use { out ->
            var running = true
            while (running) {
                val line = reader.readLine() ?: break
                when (val result = processLine(line, session)) {
                    is ProcessResult.Quit -> running = false
                    is ProcessResult.Response -> {
                        out.write(Json.encodeToString(JsonElement.serializer(), result.element))
                        out.write("\n")
                        out.flush()
                    }

                    is ProcessResult.None -> Unit
                }
            }
        }
    }
}

fun main() {
    LiquidSpecServer.run()
}
