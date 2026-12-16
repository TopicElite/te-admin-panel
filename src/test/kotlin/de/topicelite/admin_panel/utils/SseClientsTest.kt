package de.topicelite.admin_panel.utils

import org.junit.jupiter.api.Test
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SseClientsTest {

    @Test
    fun `a client that cannot be sent to is dropped`() {
        val clients = SseClients()
        val closed = clients.register()
        clients.register()
        closed.complete()

        val removed = clients.sendToAll { SseEmitter.event().name("x").data("1") }

        assertEquals(1, removed)
        assertEquals(1, clients.size)
    }

    @Test
    fun `every client gets its own event builder`() {
        val clients = SseClients()
        repeat(3) { clients.register() }
        var built = 0

        clients.sendToAll { built++; SseEmitter.event().comment("keepalive") }

        assertEquals(3, built)
    }

    @Test
    fun `remove and keepalive on an empty list`() {
        val clients = SseClients()
        val emitter = clients.register()
        clients.remove(emitter)
        clients.keepalive()
        assertTrue(clients.isEmpty())
    }
}
