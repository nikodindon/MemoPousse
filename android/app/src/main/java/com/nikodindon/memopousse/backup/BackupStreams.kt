package com.nikodindon.memopousse.backup

import java.io.InputStream
import java.io.OutputStream

object BackupStreams {
    /** Includes close failures; caller must not report success until this method returns. */
    fun write(input: InputStream, openOutput: () -> OutputStream) {
        input.use { source -> openOutput().use { output ->
            val buffer = ByteArray(8192)
            var count = 0
            while (true) {
                val n = source.read(buffer)
                if (n < 0) break
                if (n > BackupLimits.BYTES - count) throw BackupFailure("LIMIT")
                count += n; output.write(buffer, 0, n)
            }
        } }
    }
}
