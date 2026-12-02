package app.telemetry.market.widget;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import java.util.List;

import app.telemetry.market.quote.InstrumentCatalog;
import app.telemetry.market.quote.Quote;

/**
 * Shared typography, color palette, and quote-lookup helpers for widget and marquee rendering.
 * Caches Typeface instances statically to eliminate repeated font lookup overhead.
 */
final class RenderStyle {
    private static final Typeface TYPE_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface TYPE_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface TYPE_BOLD = Typeface.create("sans-serif-medium", Typeface.BOLD);

    private RenderStyle() {}

    static int fg(boolean dark) {
        return dark ? Color.rgb(18, 26, 34) : Color.rgb(248, 251, 253);
    }

    static int muted(boolean dark) {
        return dark ? Color.argb(170, 18, 26, 34) : Color.argb(200, 248, 251, 253);
    }

    static int up(boolean dark) {
        return dark ? Color.rgb(12, 118, 104) : Color.rgb(94, 234, 212);
    }

    static int down(boolean dark) {
        return dark ? Color.rgb(196, 52, 56) : Color.rgb(240, 113, 120);
    }

    static int divider(boolean dark) {
        return dark ? Color.argb(28, 18, 26, 34) : Color.argb(40, 255, 255, 255);
    }

    static Typeface typeface(String weight) {
        if ("bold".equals(weight)) return TYPE_BOLD;
        if ("medium".equals(weight)) return TYPE_MEDIUM;
        return TYPE_REGULAR;
    }

    static Paint textPaint(int color, float size, String weight, boolean dark) {
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(color);
        t.setTextSize(size);
        t.setLinearText(true);
        t.setSubpixelText(false);
        t.setLetterSpacing(0.01f);
        t.setTypeface(typeface(weight));
        if (!dark) t.setShadowLayer(2.2f, 0, 1f, Color.argb(70, 0, 0, 0));
        return t;
    }

    static Quote quoteOf(List<Quote> quotes, String symbol, int index) {
        if (quotes == null || quotes.isEmpty()) return null;
        if (symbol != null) {
            String canonical = InstrumentCatalog.resolveSymbol(symbol);
            for (Quote q : quotes) {
                if (q == null || q.symbol == null) continue;
                if (symbol.equalsIgnoreCase(q.symbol)
                        || (canonical != null && canonical.equalsIgnoreCase(q.symbol))) {
                    return q;
                }
            }
        }
        return index >= 0 && index < quotes.size() ? quotes.get(index) : null;
    }

    static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
