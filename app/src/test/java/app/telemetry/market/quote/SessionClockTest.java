package app.telemetry.market.quote;

import org.junit.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SessionClockTest {
    private static final ZoneId NY = ZoneId.of("America/New_York");

    private static long nyEpochMs(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, NY).toInstant().toEpochMilli();
    }

    @Test
    public void badgesMatchUsMarketSessionsIncludingFridayNightFix() {
        // Wednesday 08:30 ET -> PRE (1h to 09:30 open)
        long wedPre = nyEpochMs(2026, 7, 15, 8, 30);
        SessionClock.Badge pre = SessionClock.badge(wedPre);
        assertEquals("PRE", pre.tag);
        assertEquals("1h", pre.value);

        // Wednesday 12:00 ET -> CLOSES (4h to 16:00 close)
        long wedOpen = nyEpochMs(2026, 7, 15, 12, 0);
        SessionClock.Badge open = SessionClock.badge(wedOpen);
        assertEquals("CLOSES", open.tag);
        assertEquals("4h", open.value);

        // Wednesday 17:30 ET -> AFTER (2h 30m to 20:00)
        long wedAfter = nyEpochMs(2026, 7, 15, 17, 30);
        SessionClock.Badge after = SessionClock.badge(wedAfter);
        assertEquals("AFTER", after.tag);
        assertEquals("2h 30m", after.value);

        // Wednesday 21:00 ET -> 24H OPEN
        long wedNight = nyEpochMs(2026, 7, 15, 21, 0);
        assertEquals("24H OPEN", SessionClock.badge(wedNight).tag);

        // Friday 21:00 ET -> OPENS (weekend close, NOT 24H OPEN!)
        long friNight = nyEpochMs(2026, 7, 17, 21, 0);
        assertEquals("OPENS", SessionClock.badge(friNight).tag);
        assertEquals("CLOSED", SessionClock.sessionLabel(friNight));

        // Saturday 12:00 ET -> OPENS
        long satNoon = nyEpochMs(2026, 7, 18, 12, 0);
        assertEquals("OPENS", SessionClock.badge(satNoon).tag);

        // Sunday 21:00 ET -> 24H OPEN
        long sunNight = nyEpochMs(2026, 7, 19, 21, 0);
        assertEquals("24H OPEN", SessionClock.badge(sunNight).tag);
    }

    @Test
    public void assetClassClosureRespectsCryptoAndCommodities() {
        // Wednesday 22:00 ET: US stocks closed, CME copper & crypto open!
        long wedLate = nyEpochMs(2026, 7, 15, 22, 0);
        assertTrue(SessionClock.isClosedFor(Instrument.AssetClass.EQUITY, wedLate));
        assertFalse(SessionClock.isClosedFor(Instrument.AssetClass.COMMODITY, wedLate));
        assertFalse(SessionClock.isClosedFor(Instrument.AssetClass.FX, wedLate));
        assertFalse(SessionClock.isClosedFor(Instrument.AssetClass.CRYPTO, wedLate));

        // Saturday 12:00 ET: equities and CME commodities closed, crypto still open!
        long satNoon = nyEpochMs(2026, 7, 18, 12, 0);
        assertTrue(SessionClock.isClosedFor(Instrument.AssetClass.EQUITY, satNoon));
        assertTrue(SessionClock.isClosedFor(Instrument.AssetClass.COMMODITY, satNoon));
        assertFalse(SessionClock.isClosedFor(Instrument.AssetClass.CRYPTO, satNoon));
    }

    @Test
    public void nyTimeUsesAccurateDstAbbreviation() {
        long winter = nyEpochMs(2026, 1, 15, 10, 5);
        long summer = nyEpochMs(2026, 7, 15, 10, 5);
        assertEquals("10:05 EST", SessionClock.nyTime(winter));
        assertEquals("10:05 EDT", SessionClock.nyTime(summer));
    }
}
