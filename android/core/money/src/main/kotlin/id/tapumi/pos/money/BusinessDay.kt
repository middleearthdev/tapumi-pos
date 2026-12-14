package id.tapumi.pos.money

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Outlet business day: the date rolls over at startsAt local time, not midnight (CLAUDE.md rule 8). */
object BusinessDay {
    fun date(
        epochMillis: Long,
        zone: String,
        startsAt: String
    ): LocalDate {
        val start = LocalTime.parse(startsAt)
        val local = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.of(zone)).toLocalDateTime()
        return local.minusHours(start.hour.toLong()).minusMinutes(start.minute.toLong()).toLocalDate()
    }

    private val yymmdd = DateTimeFormatter.ofPattern("yyMMdd")

    /** A1-261213-0042: device code, business date, per-device daily sequence (docs/ORDERS.md → Nomor struk). */
    fun receiptNumber(
        deviceCode: String,
        businessDate: LocalDate,
        seq: Int
    ): String = "$deviceCode-${businessDate.format(yymmdd)}-${seq.toString().padStart(4, '0')}"
}
