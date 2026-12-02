package app.telemetry.market.quote;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class QuoteCacheTest {

    @Test
    public void mergesFreshOverCachedAndPreservesOrderIncludingCommodities() {
        Quote cachedCopper = new Quote("HG=F", "Copper", 5.20, -0.5, new float[]{5.1f, 5.2f}, "REGULAR", 6.0, 4.0, "USD", "FUTURE", 1000L);
        Quote freshCopper = new Quote("HG=F", "Copper", 5.55, 1.25, new float[]{5.4f, 5.55f}, "REGULAR", 6.0, 4.0, "USD", "FUTURE", 2000L);
        Quote cachedMeta = new Quote("META", "Meta", 610.0, 0.8, new float[]{605f, 610f}, "REGULAR", 650.0, 450.0, "USD", "EQUITY", 1000L);

        List<Quote> merged = QuoteCache.merge(
                new String[]{"구리", "META", "GC=F"},
                Collections.singletonList(freshCopper),
                Arrays.asList(cachedCopper, cachedMeta)
        );

        assertEquals(3, merged.size());
        assertEquals("HG=F", merged.get(0).symbol);
        assertEquals(5.55, merged.get(0).price, 0.001);
        assertEquals("META", merged.get(1).symbol);
        assertEquals(610.0, merged.get(1).price, 0.001);
        assertEquals("GC=F", merged.get(2).symbol);
        assertEquals(0.0, merged.get(2).price, 0.001);
    }
}
