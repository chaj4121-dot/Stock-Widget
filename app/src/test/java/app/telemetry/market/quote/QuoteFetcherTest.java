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
}
