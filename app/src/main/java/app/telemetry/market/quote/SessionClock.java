package app.telemetry.market.quote;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Market session clock & badge calculator (America/New_York).
 * - PRE: US cash pre-market (Mon–Fri 04:00–09:30 ET)
 * - CLOSES: US regular session (Mon–Fri 09:30–16:00 ET)
 * - AFTER: US after-hours (Mon–Fri 16:00–20:00 ET)
 * - 24H OPEN: Overnight book (Sun 20:00 ET – Fri 04:00 ET outside cash/ext; NOT Fri night!)
 * - OPENS: Full weekend close (Fri 20:00 ET – Sun 20:00 ET)
 */
public final class SessionClock {
    private static final ZoneId NY = ZoneId.of("America/New_York");
    private static final DateTimeFormatter NY_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm z", Locale.US);

    public static final class Badge {
        public final String tag;
        public final String value;

        public Badge(String tag, String value) {
            this.tag = tag;
            this.value = value;
        }
    }

    private SessionClock() {}

    public static Badge badge() {
        return badge(System.currentTimeMillis());
    }

    public static Badge badge(long epochMs) {
        ZonedDateTime now = Instant.ofEpochMilli(epochMs).atZone(NY);
        ZonedDateTime open = at(now, 9, 30);
        ZonedDateTime close = at(now, 16, 0);
        ZonedDateTime afterEnd = at(now, 20, 0);
        ZonedDateTime preStart = at(now, 4, 0);

        DayOfWeek day = now.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY) {
            return new Badge("OPENS", remain(Duration.between(now, nextOpen(now))));
        }
        if (day == DayOfWeek.SUNDAY) {
            if (!now.isBefore(afterEnd)) {
                return new Badge("24H OPEN", remain(Duration.between(now, nextOpen(now))));
            }
            return new Badge("OPENS", remain(Duration.between(now, nextOpen(now))));
        }
        if (!now.isBefore(preStart) && now.isBefore(open)) {
            return new Badge("PRE", remain(Duration.between(now, open)));
        }
        if (!now.isBefore(open) && now.isBefore(close)) {
            return new Badge("CLOSES", remain(Duration.between(now, close)));
        }
        if (!now.isBefore(close) && now.isBefore(afterEnd)) {
            return new Badge("AFTER", remain(Duration.between(now, afterEnd)));
        }
        // Friday >= 20:00 ET is weekend close, not overnight 24H open.
        if (day == DayOfWeek.FRIDAY && !now.isBefore(afterEnd)) {
            return new Badge("OPENS", remain(Duration.between(now, nextOpen(now))));
        }
        return new Badge("24H OPEN", remain(Duration.between(now, nextOpen(now))));
    }

    public static boolean isOvernightUsEquityWindow(long epochMs) {
        Badge b = badge(epochMs);
        return b != null && b.tag != null && b.tag.startsWith("24H");
    }

    public static boolean isClosedUsCashAndExtended() {
        return isClosedUsCashAndExtended(System.currentTimeMillis());
    }

    public static boolean isClosedUsCashAndExtended(long epochMs) {
        ZonedDateTime now = Instant.ofEpochMilli(epochMs).atZone(NY);
        DayOfWeek day = now.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) return true;
        int mins = now.getHour() * 60 + now.getMinute();
        return mins < 4 * 60 || mins >= 20 * 60;
    }

    /**
     * Asset-class aware market closure check:
     * - CRYPTO: never closes (24/7)
     * - COMMODITY / FX: trades Sun 18:00 ET – Fri 17:00 ET (closed Fri 17:00 – Sun 18:00 ET)
     * - EQUITY / INDEX / YIELD: US cash + extended hours (Mon–Fri 04:00–20:00 ET)
     */
    public static boolean isClosedFor(Instrument.AssetClass assetClass, long epochMs) {
        if (assetClass == Instrument.AssetClass.CRYPTO) return false;
        if (assetClass == Instrument.AssetClass.COMMODITY || assetClass == Instrument.AssetClass.FX) {
            ZonedDateTime now = Instant.ofEpochMilli(epochMs).atZone(NY);
            DayOfWeek day = now.getDayOfWeek();
            int mins = now.getHour() * 60 + now.getMinute();
            if (day == DayOfWeek.SATURDAY) return true;
            if (day == DayOfWeek.FRIDAY && mins >= 17 * 60) return true;
            if (day == DayOfWeek.SUNDAY && mins < 18 * 60) return true;
            return false;
        }
        return isClosedUsCashAndExtended(epochMs);
    }

    public static String sessionLabel() {
        return sessionLabel(System.currentTimeMillis());
    }

    public static String sessionLabel(long epochMs) {
        if (isClosedUsCashAndExtended(epochMs)) return "CLOSED";
        ZonedDateTime now = Instant.ofEpochMilli(epochMs).atZone(NY);
        int mins = now.getHour() * 60 + now.getMinute();
        if (mins >= 9 * 60 + 30 && mins < 16 * 60) return "OPEN";
        if (mins >= 4 * 60 && mins < 9 * 60 + 30) return "PRE-MKT";
        if (mins >= 16 * 60 && mins < 20 * 60) return "AFTER-HRS";
        return "CLOSED";
    }

    public static String nyTime() {
        return nyTime(System.currentTimeMillis());
    }

    public static String nyTime(long epochMs) {
        return Instant.ofEpochMilli(epochMs).atZone(NY).format(NY_TIME_FMT);
    }

    private static ZonedDateTime at(ZonedDateTime now, int hour, int minute) {
        return now.truncatedTo(ChronoUnit.DAYS).withHour(hour).withMinute(minute).withSecond(0).withNano(0);
    }

    private static ZonedDateTime nextOpen(ZonedDateTime now) {
        ZonedDateTime cursor = at(now, 9, 30);
        if (!cursor.isAfter(now)) cursor = at(cursor.plusDays(1), 9, 30);
        while (isWeekend(cursor)) cursor = at(cursor.plusDays(1), 9, 30);
        return cursor;
    }

    private static boolean isWeekend(ZonedDateTime t) {
        DayOfWeek d = t.getDayOfWeek();
        return d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY;
    }

    private static String remain(Duration d) {
        long mins = Math.max(0, d.toMinutes());
        long days = mins / (60 * 24);
        long hours = (mins / 60) % 24;
        long m = mins % 60;
        if (mins <= 0) return "now";
        if (days > 0) return hours == 0 ? days + "d " + m + "m" : days + "d " + hours + "h";
        if (hours > 0) return m == 0 ? hours + "h" : hours + "h " + m + "m";
        return mins + "m";
    }
}
