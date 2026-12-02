package app.telemetry.market.quote;

import java.util.Locale;

/**
 * Single source of truth for formatting prices and percent changes across
 * widgets, marquee tapes, and activities.
 */
public final class PriceFormatter {
    private PriceFormatter() {}

    public static String formatPrice(String symbol, double price, int userDecimals) {
        return formatPrice(symbol, price, userDecimals, null);
    }

    public static String formatPrice(String symbol, double price, int userDecimals, String apiCurrency) {
        if (!Double.isFinite(price) || price <= 0) return "—";
        Instrument inst = InstrumentCatalog.of(symbol);
        Instrument.PriceStyle style = resolveStyle(inst, apiCurrency);
        int d = effectiveDecimals(inst, style, price, userDecimals);

        switch (style) {
            case PERCENT:
                return String.format(Locale.US, "%." + d + "f%%", price);
            case POINTS:
                return String.format(Locale.US, "%,." + d + "f", price);
            case CENTS:
                return String.format(Locale.US, "%,." + d + "f¢", price);
            case KRW:
                return String.format(Locale.US, "₩%,." + d + "f", price);
            case JPY:
                return String.format(Locale.US, "¥%,." + d + "f", price);
            case EUR:
                return String.format(Locale.US, "€%,." + d + "f", price);
            case GBP:
                return String.format(Locale.US, "£%,." + d + "f", price);
            case USD:
            default:
                return String.format(Locale.US, "$%,." + d + "f", price);
        }
    }

    public static String formatPercentAbs(double pct, int userDecimals) {
        if (!Double.isFinite(pct)) return "0.00%";
        int d = clampUserDecimals(userDecimals);
        return String.format(Locale.US, "%." + d + "f%%", Math.abs(pct));
    }

    public static String formatSignedPercent(double pct, int userDecimals) {
        if (!Double.isFinite(pct)) return "0.00%";
        int d = clampUserDecimals(userDecimals);
        return String.format(Locale.US, "%+." + d + "f%%", pct);
    }

    public static boolean isSharpMove(double pct) {
        return Double.isFinite(pct) && Math.abs(pct) >= 5.0;
    }

    private static Instrument.PriceStyle resolveStyle(Instrument inst, String apiCurrency) {
        if (inst.isIndicator() && inst.priceStyle != Instrument.PriceStyle.USD) {
            return inst.priceStyle;
        }
        if (apiCurrency != null) {
            switch (apiCurrency.toUpperCase(Locale.US)) {
                case "KRW":
                    return Instrument.PriceStyle.KRW;
                case "JPY":
                    return Instrument.PriceStyle.JPY;
                case "EUR":
                    return Instrument.PriceStyle.EUR;
                case "GBP":
                    return Instrument.PriceStyle.GBP;
                case "USX":
                    return Instrument.PriceStyle.CENTS;
                default:
                    break;
            }
        }
        return inst.priceStyle;
    }

    private static int effectiveDecimals(
            Instrument inst, Instrument.PriceStyle style, double price, int userDecimals) {
        int base = clampUserDecimals(userDecimals);
        // Micro-priced assets (e.g., sub-$1 crypto or FX like EUR/USD) need extra precision
        // when the user didn't explicitly ask for 0 decimals.
        if (inst.assetClass == Instrument.AssetClass.FX && inst.defaultDecimals >= 4 && base >= 2) {
            return 4;
        }
        if (price < 1.0 && base >= 2) {
            return 4;
        }
        // High-value KRW/JPY stocks (e.g. Samsung Electronics ₩72,500) look cleanest without decimals.
        if ((style == Instrument.PriceStyle.KRW || style == Instrument.PriceStyle.JPY)
                && inst.assetClass == Instrument.AssetClass.EQUITY
                && price >= 100.0) {
            return 0;
        }
        // Large integers like BTC ($96,420) or KOSPI/S&P when user selected 0 stay 0;
        // otherwise honor user's decimal preference.
        return base;
    }

    private static int clampUserDecimals(int decimals) {
        if (decimals <= 0) return 0;
        if (decimals == 1) return 1;
        return 2;
    }
}
