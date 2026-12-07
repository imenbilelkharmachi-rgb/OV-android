package com.ovigest.feature.screenstreaming.signaling

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Codec tolérant : tout message inconnu/malformé est ignoré (jamais de crash réseau). */
object WireCodec {

    val json: Json = Json {
        classDiscriminator = "type"
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encode(message: WireMessage): String =
        json.encodeToString(WireMessage.serializer(), message)

    fun decode(raw: String): WireMessage? = try {
        json.decodeFromString(WireMessage.serializer(), raw)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}