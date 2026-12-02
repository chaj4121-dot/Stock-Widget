package app.telemetry.market.widget;

import org.junit.Test;

import app.telemetry.market.quote.InstrumentCatalog;

import static org.junit.Assert.assertEquals;

public class IndicatorIconRendererTest {

    @Test
    public void mapsCommoditiesFxYieldsIndicesAndCryptoToDistinctPictograms() {
        assertEquals(IndicatorIconRenderer.IconStyle.COPPER_INGOT,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("HG=F")));
        assertEquals(IndicatorIconRenderer.IconStyle.GOLD_BULLION,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("GC=F")));
        assertEquals(IndicatorIconRenderer.IconStyle.SILVER_INGOT,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("SI=F")));
        assertEquals(IndicatorIconRenderer.IconStyle.OIL_DROP,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("CL=F")));
        assertEquals(IndicatorIconRenderer.IconStyle.OIL_DROP,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("BZ=F")));
        assertEquals(IndicatorIconRenderer.IconStyle.GAS_FLAME,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("NG=F")));
        assertEquals(IndicatorIconRenderer.IconStyle.FX_EXCHANGE,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("KRW=X")));
        assertEquals(IndicatorIconRenderer.IconStyle.FX_EXCHANGE,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("JPY=X")));
        assertEquals(IndicatorIconRenderer.IconStyle.FX_EXCHANGE,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("EURUSD=X")));
        assertEquals(IndicatorIconRenderer.IconStyle.DOLLAR_GLOBE,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("DX-Y.NYB")));
        assertEquals(IndicatorIconRenderer.IconStyle.TREASURY_BOND,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("^TNX")));
        assertEquals(IndicatorIconRenderer.IconStyle.VIX_PULSE,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("^VIX")));
        assertEquals(IndicatorIconRenderer.IconStyle.SEMI_CHIP,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("^SOX")));
        assertEquals(IndicatorIconRenderer.IconStyle.INDEX_CHART,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("^GSPC")));
        assertEquals(IndicatorIconRenderer.IconStyle.INDEX_CHART,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("^KS11")));
        assertEquals(IndicatorIconRenderer.IconStyle.CRYPTO_BTC,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("BTC-USD")));
        assertEquals(IndicatorIconRenderer.IconStyle.CRYPTO_ETH,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("ETH-USD")));
        assertEquals(IndicatorIconRenderer.IconStyle.CRYPTO_SOL,
                IndicatorIconRenderer.styleFor(InstrumentCatalog.of("SOL-USD")));
    }
}
