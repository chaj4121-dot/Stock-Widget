package app.telemetry.market.quote;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class QuoteFetcherTest {

    @Test
    public void parsesCopperFutureJsonAccurately() {
        String json = "{"
                + "\"chart\":{\"result\":[{"
                + "  \"meta\":{"
                + "    \"symbol\":\"HG=F\","
                + "    \"shortName\":\"Copper Mar 26\","
                + "    \"currency\":\"USD\","
                + "    \"instrumentType\":\"FUTURE\","
                + "    \"regularMarketPrice\":4.25,"
                + "    \"previousClose\":4.00,"
                + "    \"chartPreviousClose\":3.80,"
                + "    \"fiftyTwoWeekHigh\":5.10,"
                + "    \"fiftyTwoWeekLow\":3.60"
                + "  },"
                + "  \"timestamp\":[1700000000,1700000300,1700000600],"
                + "  \"indicators\":{\"quote\":[{\"close\":[4.10,4.18,4.25]}]}"
                + "}]}}";

        Quote q = QuoteParser.parseChartResponse("HG=F", json, 1700000900L);
        assertNotNull(q);
        assertEquals("HG=F", q.symbol);
        assertEquals(4.25, q.price, 0.0001);
        assertEquals(6.25, q.changePct, 0.01);
        assertEquals("USD", q.currency);
        assertEquals("FUTURE", q.instrumentType);
        assertEquals(3, q.spark.length);
    }

    @Test
    public void parsesUsEquityPreMarketChangeAgainstLastRegularClose() {
        long preStart = 1700038800L;
        long regStart = 1700058600L;
        long regEnd = 1700082000L;
        long nowPre = preStart + 3600L;

        String json = "{"
                + "\"chart\":{\"result\":[{"
                + "  \"meta\":{"
                + "    \"symbol\":\"META\","
                + "    \"shortName\":\"Meta Platforms\","
                + "    \"currency\":\"USD\","
                + "    \"instrumentType\":\"EQUITY\","
                + "    \"regularMarketPrice\":500.0,"
                + "    \"chartPreviousClose\":480.0,"
                + "    \"currentTradingPeriod\":{"
                + "      \"pre\":{\"start\":" + preStart + ",\"end\":" + regStart + "},"
                + "      \"regular\":{\"start\":" + regStart + ",\"end\":" + regEnd + "},"
                + "      \"post\":{\"start\":" + regEnd + ",\"end\":" + (regEnd + 14400) + "}"
                + "    }"
                + "  },"
                + "  \"timestamp\":[" + (preStart + 1800) + "],"
                + "  \"indicators\":{\"quote\":[{\"close\":[510.0]}]}"
                + "}]}}";

        Quote q = QuoteParser.parseChartResponse("META", json, nowPre);
        assertNotNull(q);
        assertEquals("PRE", q.session);
        assertEquals(510.0, q.price, 0.0001);
        assertEquals(2.0, q.changePct, 0.01);
    }

    @Test
    public void returnsNullOnMalformedOrEmptyPayload() {
        assertNull(QuoteParser.parseChartResponse("HG=F", "", 0L));
        assertNull(QuoteParser.parseChartResponse("HG=F", "{\"chart\":{\"result\":[]}}", 0L));
    }

    @Test
    public void parsesMultiRangeSparkOnlyAndTracksPeriodTrend() {
        String sixMonthJson = "{\"chart\":{\"result\":[{\"indicators\":{\"quote\":[{\"close\":[4.1,4.5,5.2,5.6]}]}}]}}";
        float[] sp = QuoteParser.parseSparkOnly(sixMonthJson);
        assertEquals(4, sp.length);
        assertEquals(4.1f, sp[0], 0.001f);
        assertEquals(5.6f, sp[3], 0.001f);

        // Even if today's daily change is slightly negative (-0.5%), a rising 6mo curve is up.
        Quote live = new Quote("HG=F", "Copper", 5.6, -0.5, new float[]{5.65f, 5.6f}, "REGULAR");
        Quote withSixMo = live.withSpark(sp, "6mo");
        assertEquals("6mo", withSixMo.sparkRange);
        org.junit.Assert.assertTrue(withSixMo.isSparkUp());
        org.junit.Assert.assertFalse(live.isSparkUp());
    }

    @Test
    public void detectsLiveOvernightAtsOnWeekdayAndClosedOnWeekend() {
        // Wednesday 01:35 EST (overnight 24H ATS window)
        long wedOvernightSec = java.time.ZonedDateTime.of(2026, 12, 2, 1, 35, 0, 0,
                java.time.ZoneId.of("America/New_York")).toEpochSecond();
        // Saturday 12:00 EST (weekend full close)
        long satNoonSec = java.time.ZonedDateTime.of(2026, 12, 5, 12, 0, 0, 0,
                java.time.ZoneId.of("America/New_York")).toEpochSecond();
        long futurePreStart = wedOvernightSec + 9000;
        long futureRegStart = futurePreStart + 19800;
        long futureRegEnd = futureRegStart + 23400;

        String json = "{"
                + "\"chart\":{\"result\":[{"
                + "  \"meta\":{"
                + "    \"symbol\":\"NVDA\","
                + "    \"shortName\":\"NVIDIA\","
                + "    \"currency\":\"USD\","
                + "    \"instrumentType\":\"EQUITY\","
                + "    \"regularMarketPrice\":150.0,"
                + "    \"regularMarketChangePercent\":2.0,"
                + "    \"fulldayPrice\":153.0,"
                + "    \"currentTradingPeriod\":{"
                + "      \"pre\":{\"start\":" + futurePreStart + ",\"end\":" + futureRegStart + "},"
                + "      \"regular\":{\"start\":" + futureRegStart + ",\"end\":" + futureRegEnd + "},"
                + "      \"post\":{\"start\":" + futureRegEnd + ",\"end\":" + (futureRegEnd + 14400) + "}"
                + "    }"
                + "  }"
                + "}]}}";

        Quote overnight = QuoteParser.parseChartResponse("NVDA", json, wedOvernightSec);
        assertNotNull(overnight);
        assertEquals("OVERNIGHT", overnight.session);
        org.junit.Assert.assertTrue(overnight.live);
        assertEquals("24H", overnight.liveTag());
        assertEquals(153.0, overnight.price, 0.001);
        assertEquals(2.0, overnight.changePct, 0.01);

        Quote weekend = QuoteParser.parseChartResponse("NVDA", json, satNoonSec);
        assertNotNull(weekend);
        assertEquals("CLOSED", weekend.session);
        org.junit.Assert.assertFalse(weekend.live);
        assertEquals("", weekend.liveTag());
        assertEquals(150.0, weekend.price, 0.001);
    }

    @Test
    public void distinguishesLiveFuturesFromClosedYieldIndex() {
        long now = 1796193362L;
        String liveCopper = "{\"chart\":{\"result\":[{\"meta\":{\"symbol\":\"HG=F\",\"instrumentType\":\"FUTURE\","
                + "\"regularMarketPrice\":5.63,\"regularMarketChangePercent\":0.5,"
                + "\"currentTradingPeriod\":{\"regular\":{\"start\":" + (now - 3600) + ",\"end\":" + (now + 3600) + "}}}}]}}";
        Quote cu = QuoteParser.parseChartResponse("HG=F", liveCopper, now);
        assertNotNull(cu);
        org.junit.Assert.assertTrue(cu.live);
        assertEquals("REGULAR", cu.session);
        assertEquals("", cu.liveTag());

        String closedTnx = "{\"chart\":{\"result\":[{\"meta\":{\"symbol\":\"^TNX\",\"instrumentType\":\"INDEX\","
                + "\"regularMarketPrice\":5.05,\"regularMarketChangePercent\":2.6,"
                + "\"currentTradingPeriod\":{\"regular\":{\"start\":" + (now + 24000) + ",\"end\":" + (now + 48000) + "}}}}]}}";
        Quote tnx = QuoteParser.parseChartResponse("^TNX", closedTnx, now);
        assertNotNull(tnx);
        org.junit.Assert.assertFalse(tnx.live);
        assertEquals("CLOSED", tnx.session);
    }
}
