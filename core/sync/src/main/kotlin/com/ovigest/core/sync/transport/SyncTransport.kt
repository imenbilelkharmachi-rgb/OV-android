package com.ovigest.core.sync.transport

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import java.io.IOException
import java.io.InputStream

/**
 * Transport ABSTRAIT de synchronisation : messages de contrôle fiables et ordonnés
 * + flux binaires (fichiers, pages surdimensionnées). Implémentations : Nearby
 * (production), Loopback (tests). Le protocole ne connaît jamais le transport concret.
 */
interface SyncTransport {
    val frames: Flow<TransportFrame>
    suspend fun sendControl(bytes: ByteArray)
    suspend fun sendStream(content: InputStream)
    fun close()
}

sealed interface TransportFrame {
    class Control(val bytes: ByteArray) : TransportFrame
    class Stream(val content: InputStream) : TransportFrame
}

/**
 * Transport en mémoire pour les tests bout-en-bout (deux moteurs, une machine).
 * Hooks de panne : coupure après N contrôles, flux qui échoue après N octets
 * (vérification de la reprise sur transferts interrompus).
 */
class LoopbackTransport private constructor(
    private val out: Channel<TransportFrame>,
    private val incoming: Channel<TransportFrame>,
    private val hooks: Hooks,
) : SyncTransport {

    data class Hooks(val cutAfterControls: Int? = null, val failStreamAfterBytes: Int? = null)

    override val frames: Flow<TransportFrame> = incoming.receiveAsFlow()
    private var controlCount = 0

    override suspend fun sendControl(bytes: ByteArray) {
        if (out.isClosedForSend) throw IOException("sync_disconnected")
        out.send(TransportFrame.Control(bytes))
        controlCount++
        if (hooks.cutAfterControls != null && controlCount >= hooks.cutAfterControls) cut()
    }

    override suspend fun sendStream(content: InputStream) {
        if (out.isClosedForSend) throw IOException("sync_disconnected")
        val wrapped = hooks.failStreamAfterBytes?.let { FailingInputStream(content, it) } ?: content
        out.send(TransportFrame.Stream(wrapped))
    }

    override fun close() {
        out.close()
        incoming.close()
    }

    /** Coupure brutale bidirectionnelle : les réceptions en attente lèvent immédiatement. */
    fun cut() {
        val cause = IOException("sync_disconnected")
        out.close(cause)
        incoming.close(cause)
    }

    companion object {
        fun pair(
            hooksA: Hooks = Hooks(),
            hooksB: Hooks = Hooks(),
        ): Pair<LoopbackTransport, LoopbackTransport> {
            val aToB = Channel<TransportFrame>(Channel.UNLIMITED)
            val bToA = Channel<TransportFrame>(Channel.UNLIMITED)
            return LoopbackTransport(aToB, bToA, hooksA) to LoopbackTransport(bToA, aToB, hooksB)
        }
    }
}

private class FailingInputStream(
    private val source: InputStream,
    private val limit: Int,
) : InputStream() {
    private var total = 0
    override fun read(): Int {
        val one = ByteArray(1)
        val n = read(one, 0, 1)
        return if (n == -1) -1 else one[0].toInt() and 0xFF
    }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (total >= limit) throw IOException("sync_disconnected")
        val allowed = minOf(len, limit - total)
        val n = source.read(b, off, allowed)
        if (n > 0) total += n
        return n
    }
}