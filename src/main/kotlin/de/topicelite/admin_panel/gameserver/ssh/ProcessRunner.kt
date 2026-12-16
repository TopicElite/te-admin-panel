package de.topicelite.admin_panel.gameserver.ssh

import org.springframework.stereotype.Component
import java.io.IOException
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

class ProcessResult(val exitCode: Int, val stdout: ByteArray, val stderr: String)

class ProcessTimeoutException(command: String) : IOException("Timeout: $command")

/** Runs one command without a shell. Open for tests that must not start real processes. */
@Component
class ProcessRunner {

    fun run(command: List<String>, stdin: ByteArray, timeout: Duration): ProcessResult {
        val process = ProcessBuilder(command).start()
        // Both outputs are read while the process runs, otherwise a full pipe buffer blocks it. A shared pool
        // is not enough: on one or two CPUs the blocking readers take its only thread and stdin is never written.
        val stdout = CompletableFuture.supplyAsync({ process.inputStream.readBytes() }, IO)
        val stderr = CompletableFuture.supplyAsync({ process.errorStream.bufferedReader().readText() }, IO)
        CompletableFuture.runAsync({ feed(process, stdin) }, IO)
        if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly()
            throw ProcessTimeoutException(command.first())
        }
        return ProcessResult(process.exitValue(), stdout.get(), stderr.get())
    }

    /** A process that exits early closes its input; its exit code says why. */
    private fun feed(process: Process, stdin: ByteArray) {
        try {
            process.outputStream.use { it.write(stdin) }
        } catch (_: IOException) {
            return
        }
    }

    /** Hands over every line of both outputs while the process runs; a carriage return ends a line, too. */
    fun stream(command: List<String>, onLine: (String) -> Unit): Int {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        try {
            process.outputStream.close()
            process.inputStream.bufferedReader().forEachLine(onLine)
            return process.waitFor()
        } finally {
            process.destroy()
        }
    }

    private companion object {
        /** One new virtual thread per stream; never shared, so no reader can starve another. */
        val IO = Executor { Thread.ofVirtual().name("process-io").start(it) }
    }
}
