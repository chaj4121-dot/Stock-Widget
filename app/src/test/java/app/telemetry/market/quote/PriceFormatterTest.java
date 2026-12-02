package app.telemetry.market.quote;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PriceFormatterTest {

    @Test
    public void formatsCopperGoldAndEquitiesAsUsd() {
        assertEquals("$4.18", PriceFormatter.formatPrice("HG=F", 4.182, 2));
        assertEquals("$4.2", PriceFormatter.formatPrice("HG=F", 4.182, 1));
        assertEquals("$2,650.50", PriceFormatter.formatPrice("GC=F", 2650.5, 2));
        assertEquals("$612.35", PriceFormatter.formatPrice("META", 612.35, 2));
    }

    @Test
    public void formatsYieldsIndicesFxAndKoreanStocksProperly() {
        assertEquals("4.25%", PriceFormatter.formatPrice("^TNX", 4.25, 2));
        assertEquals("5,980.12", PriceFormatter.formatPrice("^GSPC", 5980.12, 2));
        assertEquals("106.45", PriceFormatter.formatPrice("DX-Y.NYB", 106.45, 2));
        assertEquals("₩1,395.40", PriceFormatter.formatPrice("KRW=X", 1395.4, 2));
        assertEquals("¥154.25", PriceFormatter.formatPrice("JPY=X", 154.25, 2));
        assertEquals("$1.0842", PriceFormatter.formatPrice("EURUSD=X", 1.0842, 2));
        assertEquals("₩72,500", PriceFormatter.formatPrice("005930.KS", 72500.0, 2));
    }

    @Test
    public void preservesPrecisionForMicroPricedAssetsAndHandlesInvalidValues() {
        assertEquals("$0.0842", PriceFormatter.formatPrice("DOGE-USD", 0.0842, 2));
        assertEquals("—", PriceFormatter.formatPrice("HG=F", 0.0, 2));
        assertEquals("—", PriceFormatter.formatPrice("HG=F", Double.NaN, 2));
        assertEquals("—", PriceFormatter.formatPrice("HG=F", -5.0, 2));
    }

    @Test
    public void detectsSharpMovesAndFormatsPercents() {
        assertTrue(PriceFormatter.isSharpMove(5.0));
        assertTrue(PriceFormatter.isSharpMove(-7.2));
        assertFalse(PriceFormatter.isSharpMove(4.99));
        assertEquals("2.35%", PriceFormatter.formatPercentAbs(-2.35, 2));
        assertEquals("+1.50%", PriceFormatter.formatSignedPercent(1.5, 2));
    }
}
