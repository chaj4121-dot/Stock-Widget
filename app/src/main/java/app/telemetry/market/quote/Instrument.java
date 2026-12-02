package app.telemetry.market.quote;

/**
 * Immutable metadata describing a market instrument (stock, commodity future,
 * macro index, currency pair, bond yield, or cryptocurrency).
 */
public final class Instrument {
    public enum AssetClass {
        EQUITY,
        COMMODITY,
        INDEX,
        FX,
        YIELD,
        CRYPTO
    }

    public enum PriceStyle {
        USD,
        CENTS,
        KRW,
        JPY,
        EUR,
        GBP,
        PERCENT,
        POINTS
    }

    public final String yahooSymbol;
    public final String displayLabel;
    public final String koreanName;
    public final String unitHint;
    public final AssetClass assetClass;
    public final PriceStyle priceStyle;
    public final int defaultDecimals;
    public final String badgeGlyph;
    public final int badgeColor;
    public final String category;

    public Instrument(
            String yahooSymbol,
            String displayLabel,
            String koreanName,
            String unitHint,
            AssetClass assetClass,
            PriceStyle priceStyle,
            int defaultDecimals,
            String badgeGlyph,
            int badgeColor,
            String category) {
        this.yahooSymbol = yahooSymbol;
        this.displayLabel = displayLabel;
        this.koreanName = koreanName;
        this.unitHint = unitHint;
        this.assetClass = assetClass;
        this.priceStyle = priceStyle;
        this.defaultDecimals = defaultDecimals;
        this.badgeGlyph = badgeGlyph;
        this.badgeColor = badgeColor;
        this.category = category;
    }

    public boolean isIndicator() {
        return assetClass != AssetClass.EQUITY;
    }

    public boolean tradesOutsideUsCashHours() {
        return assetClass == AssetClass.COMMODITY
                || assetClass == AssetClass.FX
                || assetClass == AssetClass.CRYPTO;
    }
}
