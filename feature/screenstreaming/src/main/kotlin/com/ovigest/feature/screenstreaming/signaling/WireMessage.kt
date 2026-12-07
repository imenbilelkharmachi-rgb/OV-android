package com.ovigest.feature.screenstreaming.signaling

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Protocole de signalisation LAN (JSON, discriminant "type"). Aucun média ne transite ici. */
@Serializable
sealed interface WireMessage {

    @Serializable @SerialName("hello")
    data class Hello(val agent: String) : WireMessage

    @Serializable @SerialName("welcome")
    data class Welcome(
        val control: Boolean,
        val mode: String,
        val paused: Boolean,
        val width: Int,
        val height: Int,
    ) : WireMessage

    @Serializable @SerialName("offer")
    data class Offer(val sdp: String) : WireMessage

    @Serializable @SerialName("answer")
    data class Answer(val sdp: String) : WireMessage

    @Serializable @SerialName("ice")
    data class Ice(val candidate: String, val mid: String, val index: Int) : WireMessage

    /** Commande de contrôle : coordonnées normalisées 0..1 relatives à l'image capturée. */
    @Serializable @SerialName("input")
    data class Input(
        val action: String,
        val x: Double? = null,
        val y: Double? = null,
        val x2: Double? = null,
        val y2: Double? = null,
        val durationMs: Int? = null,
        val text: String? = null,
        val key: String? = null,
        val scale: Double? = null,
    ) : WireMessage

    @Serializable @SerialName("state")
    data class State(val control: Boolean, val mode: String, val paused: Boolean) : WireMessage

    @Serializable @SerialName("bye")
    data class Bye(val reason: String? = null) : WireMessage

    @Serializable @SerialName("error")
    data class Error(val code: String) : WireMessage
}