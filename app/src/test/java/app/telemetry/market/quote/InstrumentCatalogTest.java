package app.telemetry.market.quote;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class InstrumentCatalogTest {

    @Test
    public void resolvesCopperAndCommodityAliases() {
        assertEquals("HG=F", InstrumentCatalog.resolveSymbol("구리"));
        assertEquals("HG=F", InstrumentCatalog.resolveSymbol("구리가격"));
        assertEquals("HG=F", InstrumentCatalog.resolveSymbol("copper"));
        assertEquals("HG=F", InstrumentCatalog.resolveSymbol("CU"));
        assertEquals("HG=F", InstrumentCatalog.resolveSymbol("hg=f"));

        Instrument cu = InstrumentCatalog.of("HG=F");
        assertEquals("COPPER", cu.displayLabel);
        assertEquals("구리", cu.koreanName);
        assertEquals(Instrument.AssetClass.COMMODITY, cu.assetClass);
        assertTrue(cu.isIndicator());
        assertTrue(cu.tradesOutsideUsCashHours());
    }

    @Test
    public void resolvesMacroFxYieldIndexAndCryptoAliases() {
        assertEquals("GC=F", InstrumentCatalog.resolveSymbol("금"));
        assertEquals("SI=F", InstrumentCatalog.resolveSymbol("은"));
        assertEquals("CL=F", InstrumentCatalog.resolveSymbol("유가"));
        assertEquals("KRW=X", InstrumentCatalog.resolveSymbol("원달러"));
        assertEquals("KRW=X", InstrumentCatalog.resolveSymbol("USD/KRW"));
        assertEquals("DX-Y.NYB", InstrumentCatalog.resolveSymbol("DXY"));
        assertEquals("DX-Y.NYB", InstrumentCatalog.resolveSymbol("DX-Y.NYB"));
        assertEquals("^TNX", InstrumentCatalog.resolveSymbol("미10년금리"));
        assertEquals("^VIX", InstrumentCatalog.resolveSymbol("공포지수"));
        assertEquals("BTC-USD", InstrumentCatalog.resolveSymbol("비트코인"));
    }

    @Test
    public void preservesExchangeSuffixesWhileNormalizingUsShareClasses() {
        assertEquals("BRK-B", InstrumentCatalog.resolveSymbol("BRK.B"));
        assertEquals("BF-A", InstrumentCatalog.resolveSymbol("BF.A"));
        assertEquals("005930.KS", InstrumentCatalog.resolveSymbol("005930.KS"));
        assertEquals("7203.T", InstrumentCatalog.resolveSymbol("7203.T"));
        assertEquals("DX-Y.NYB", InstrumentCatalog.resolveSymbol("DX-Y.NYB"));
    }

    @Test
    public void infersUnlistedFuturesFxCryptoAndKoreanEquities() {
        Instrument sugar = InstrumentCatalog.of("SB=F");
        assertEquals(Instrument.AssetClass.COMMODITY, sugar.assetClass);
        assertEquals("SB", sugar.displayLabel);

        Instrument doge = InstrumentCatalog.of("DOGE-USD");
        assertEquals(Instrument.AssetClass.CRYPTO, doge.assetClass);
        assertEquals("DOGE", doge.displayLabel);

        Instrument samsung = InstrumentCatalog.of("005930.KS");
        assertEquals(Instrument.AssetClass.EQUITY, samsung.assetClass);
        assertEquals(Instrument.PriceStyle.KRW, samsung.priceStyle);
        assertEquals("005930", samsung.displayLabel);
    }

    @Test
    public void parsesMixedKoreanAndYahooTickerListWithDedupAndLimit() {
        String[] parsed = InstrumentCatalog.parseTickerList(
                "META, 구리, HG=F, 금, 원달러, ^TNX, BRK.B, 005930.KS", 12);
        assertArrayEquals(
                new String[]{"META", "HG=F", "GC=F", "KRW=X", "^TNX", "BRK-B", "005930.KS"},
                parsed);
    }

    @Test
    public void fallsBackToMetaOnEmptyInputAndRejectsInvalidTokens() {
        assertArrayEquals(new String[]{"META"}, InstrumentCatalog.parseTickerList("   ,,,  ", 12));
        assertEquals(0, InstrumentCatalog.parseTickerListAllowEmpty("   ,,,  ", 12).length);
        assertNull(InstrumentCatalog.resolveSymbol("!!!"));
        assertFalse(InstrumentCatalog.quickAddPresets().isEmpty());
        assertEquals("HG=F", InstrumentCatalog.quickAddPresets().get(0).yahooSymbol);
    }
}
