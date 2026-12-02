package app.telemetry.market.widget;

import org.junit.Test;

import app.telemetry.market.quote.InstrumentCatalog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LogoCacheTest {

    @Test
    public void mapsFxYieldsAndRegionalIndicesToFlagCdnUrls() {
        assertEquals("https://flagcdn.com/w160/kr.png",
                LogoCache.remoteIconUrl("KRW=X", InstrumentCatalog.of("KRW=X")));
        assertEquals("https://flagcdn.com/w160/jp.png",
                LogoCache.remoteIconUrl("JPY=X", InstrumentCatalog.of("JPY=X")));
        assertEquals("https://flagcdn.com/w160/eu.png",
                LogoCache.remoteIconUrl("EURUSD=X", InstrumentCatalog.of("EURUSD=X")));
        assertEquals("https://flagcdn.com/w160/us.png",
                LogoCache.remoteIconUrl("^TNX", InstrumentCatalog.of("^TNX")));
        assertEquals("https://flagcdn.com/w160/us.png",
                LogoCache.remoteIconUrl("DX-Y.NYB", InstrumentCatalog.of("DX-Y.NYB")));
        assertEquals("https://flagcdn.com/w160/kr.png",
                LogoCache.remoteIconUrl("^KS11", InstrumentCatalog.of("^KS11")));
    }

    @Test
    public void mapsCryptoEquitiesAndCommoditiesCorrectly() {
        assertEquals("https://cdn.jsdelivr.net/gh/spothq/cryptocurrency-icons@master/128/color/btc.png",
                LogoCache.remoteIconUrl("BTC-USD", InstrumentCatalog.of("BTC-USD")));
        assertEquals("https://financialmodelingprep.com/image-stock/META.png",
                LogoCache.remoteIconUrl("META", InstrumentCatalog.of("META")));
        assertEquals("https://financialmodelingprep.com/image-stock/NVDA.png",
                LogoCache.remoteIconUrl("NVDA", InstrumentCatalog.of("NVDA")));
        assertEquals("https://financialmodelingprep.com/image-stock/BRK-B.png",
                LogoCache.remoteIconUrl("BRK-B", InstrumentCatalog.of("BRK-B")));
        assertEquals("https://financialmodelingprep.com/image-stock/005930.KS.png",
                LogoCache.remoteIconUrl("005930.KS", InstrumentCatalog.of("005930.KS")));
        assertNull(LogoCache.remoteIconUrl("HG=F", InstrumentCatalog.of("HG=F")));
        assertNull(LogoCache.remoteIconUrl("GC=F", InstrumentCatalog.of("GC=F")));
        assertNull(LogoCache.remoteIconUrl("CL=F", InstrumentCatalog.of("CL=F")));
    }
}
