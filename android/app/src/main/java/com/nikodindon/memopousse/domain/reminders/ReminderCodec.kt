package com.nikodindon.memopousse.domain.reminders

import java.io.*
import java.time.*

/** Strict local format, NOT a portable pedagogical backup. No arbitrary text fields. */
object ReminderCodec {
    const val MAX_BYTES = 512
    fun encode(p: ReminderPreferences): ByteArray = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).use { out ->
            out.writeInt(1); out.writeUTF(p.policyVersion); out.writeBoolean(p.enabled)
            out.writeInt(p.preferredTime.toSecondOfDay() / 60); out.writeInt(p.allowedDaysMask)
            out.writeBoolean(p.quietEnabled); out.writeInt(p.quietStart.toSecondOfDay() / 60); out.writeInt(p.quietEnd.toSecondOfDay() / 60)
            out.writeLong(p.snoozeUntil?.toEpochMilli() ?: -1)
            out.writeBoolean(p.vacationEnabled)
            out.writeLong(p.vacationFrom?.toEpochDay() ?: Long.MIN_VALUE)
            out.writeLong(p.vacationThrough?.toEpochDay() ?: Long.MIN_VALUE)
        }
    }.toByteArray()
    fun decode(bytes: ByteArray): ReminderPreferences {
        require(bytes.size in 1..MAX_BYTES)
        return DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readInt() == 1)
            fun boolean(): Boolean = input.readUnsignedByte().also { require(it in 0..1) } == 1
            val version = input.readUTF(); val enabled = boolean()
            fun time(): LocalTime { val n = input.readInt(); require(n in 0..1439); return LocalTime.of(n / 60, n % 60) }
            val preferred = time(); val days = input.readInt(); val quiet = boolean()
            val start = time(); val end = time(); val until = input.readLong(); require(until >= -1)
            val vacation = boolean()
            fun date(): LocalDate? = input.readLong().let { if (it == Long.MIN_VALUE) null else LocalDate.ofEpochDay(it) }
            val from = date(); val through = date(); require(input.available() == 0)
            ReminderPreferences(enabled, preferred, days, quiet, start, end,
                if (until == -1L) null else Instant.ofEpochMilli(until), vacation, from, through, version)
        }
    }
}
