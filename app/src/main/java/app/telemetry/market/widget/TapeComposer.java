package app.telemetry.market.widget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.List;
import java.util.Map;

import app.telemetry.market.quote.InstrumentCatalog;
import app.telemetry.market.quote.Quote;
import app.telemetry.market.quote.QuoteFetcher;

/**
 * One wide bitmap of the chyron, drawn twice so a -50% slide loops cleanly.
 * Logos and inline intraday sparklines are drawn directly onto the bitmap so
 * they scroll smoothly inside the launcher.
 * Guards bitmap dimensions and byte footprint to avoid RemoteViews Binder IPC crashes.
 */
public final class TapeComposer {
    public static final float BASE_DP_PER_SEC = 160f;
    // API 31+ GPUs support >=8192px textures and 15MB+ RemoteViews budgets; avoid blurry downscaling.
    private static final int MAX_BITMAP_WIDTH_PX = 8192;
    private static final long MAX_BITMAP_BYTES = 4_800_000L;

    public static final int[] DURATIONS_MS = {
            700, 1000, 1400, 2000, 2800, 4000, 5600, 8000, 11000, 16000,
            24000, 36000, 52000, 80000, 120000, 180000, 240000
    };

    public static final class Tape {
        public Bitmap bitmap;
        public int widthPx;
        public int heightPx;
        public int durationMs;
        public int padTopPx;
    }

    private TapeComposer() {}

    public static int logoPx(WidgetPrefs prefs, float density, boolean halfBar) {
        float dp = density <= 0 ? 3f : density;
        float tickerS = RenderStyle.clamp(prefs.tickerScale <= 0 ? 1.25f : prefs.tickerScale, 0.5f, 2.5f);
        float priceS = RenderStyle.clamp(prefs.fontScale, 0.5f, 2.5f);
        boolean compact = halfBar || "compact".equals(prefs.size);
        float symbolPx = (compact ? 13.5f : 15f) * dp * tickerS;
        float pricePx = (compact ? 15f : 17f) * dp * priceS;
        float logoS = Math.max(symbolPx * 1.55f, pricePx * 1.42f);
        return Math.max(64, Math.round(logoS * 1.25f));
    }

    public static int layoutRes(int durationMs) {
        switch (durationMs) {
            case 700: return app.telemetry.market.R.layout.tape_host_700;
            case 1000: return app.telemetry.market.R.layout.tape_host_1000;
            case 1400: return app.telemetry.market.R.layout.tape_host_1400;
            case 2000: return app.telemetry.market.R.layout.tape_host_2000;
            case 2800: return app.telemetry.market.R.layout.tape_host_2800;
            case 4000: return app.telemetry.market.R.layout.tape_host_4000;
            case 5600: return app.telemetry.market.R.layout.tape_host_5600;
            case 8000: return app.telemetry.market.R.layout.tape_host_8000;
            case 11000: return app.telemetry.market.R.layout.tape_host_11000;
            case 16000: return app.telemetry.market.R.layout.tape_host_16000;
            case 24000: return app.telemetry.market.R.layout.tape_host_24000;
            case 36000: return app.telemetry.market.R.layout.tape_host_36000;
            case 52000: return app.telemetry.market.R.layout.tape_host_52000;
            case 80000: return app.telemetry.market.R.layout.tape_host_80000;
            case 120000: return app.telemetry.market.R.layout.tape_host_120000;
            case 180000: return app.telemetry.market.R.layout.tape_host_180000;
            default: return app.telemetry.market.R.layout.tape_host_240000;
        }
    }

    public static Tape compose(
            WidgetPrefs prefs, List<Quote> quotes, Map<String, Bitmap> logos,
            float density, int viewWidthPx, boolean halfBar) {
        TextInk.use(prefs.textHalo);
        try {
            float dp = density <= 0 ? 3f : density;
            float tickerS = RenderStyle.clamp(prefs.tickerScale <= 0 ? 1.25f : prefs.tickerScale, 0.5f, 2.5f);
            float priceS = RenderStyle.clamp(prefs.fontScale, 0.5f, 2.5f);
            boolean compact = halfBar || "compact".equals(prefs.size);
            float symbolPx = (compact ? 13.5f : 15f) * dp * tickerS;
            float pricePx = (compact ? 15f : 17f) * dp * priceS;
            float pctSize = Math.max(10f * dp, pricePx * 0.62f);
            boolean dark = prefs.darkText();
            int fg = RenderStyle.fg(dark);
            int upC = RenderStyle.up(dark);
            int downC = RenderStyle.down(dark);
            boolean wantLogo = prefs.showLogos;
            float logoS = wantLogo ? Math.max(symbolPx * 1.55f, pricePx * 1.42f) : 0f;
            boolean wantSpark = prefs.showSparklines;
            float sparkW = wantSpark ? Math.max(36f * dp, pricePx * 2.25f) : 0f;
            float sparkH = wantSpark ? Math.max(logoS * 0.82f, pricePx * 1.05f) : 0f;

            Paint symPaint = RenderStyle.textPaint(fg, symbolPx, "medium", dark);
            Paint prcPaint = RenderStyle.textPaint(fg, pricePx, prefs.fontWeight, dark);
            Paint chUpPaint = RenderStyle.textPaint(upC, pctSize, "medium", dark);
            Paint chDownPaint = RenderStyle.textPaint(downC, pctSize, "medium", dark);
            Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

            String[] tickers = prefs.activeTickers();
            float unitW = 0f;
            for (int i = 0; i < tickers.length; i++) {
                String sym = tickers[i];
                Quote q = RenderStyle.quoteOf(quotes, sym, i);
                boolean showMove = QuoteFetcher.isMoveVisible(q, sym, prefs.hideMoveWhenClosed);
                boolean hasSpark = wantSpark && q != null && q.spark != null && q.spark.length > 1;
                unitW += segmentWidth(sym, q, symPaint, prcPaint, chUpPaint, chDownPaint,
                        dp, logoS, showMove, prefs.showLiveBadge, hasSpark ? sparkW : 0f, prefs.decimals);
            }
            if (unitW < 8f) unitW = 8f;

            int viewport = Math.max(1, viewWidthPx);
            int reps = 1;
            while (unitW * reps < viewport && reps < 6) reps++;
            int logicalPeriodPx = Math.max(1, Math.round(unitW * reps));
            int logicalFull = logicalPeriodPx * 2;

            float row = Math.max(Math.max(logoS, sparkH), Math.max(symbolPx, pricePx));
            int logicalHeight = Math.max(1, Math.round(row + 10f * dp));
            float baseline = (logicalHeight + pricePx * 0.72f) / 2f;

            // Guard bitmap memory & texture width for RemoteViews Binder limits.
            float bmpScale = 1f;
            if (logicalFull > MAX_BITMAP_WIDTH_PX) {
                bmpScale = Math.min(bmpScale, MAX_BITMAP_WIDTH_PX / (float) logicalFull);
            }
            long rawBytes = (long) logicalFull * logicalHeight * 4L;
            if (rawBytes > MAX_BITMAP_BYTES) {
                bmpScale = Math.min(bmpScale, (float) Math.sqrt((double) MAX_BITMAP_BYTES / rawBytes));
            }
            bmpScale = Math.max(0.35f, bmpScale);

            int bmpW = Math.max(2, Math.round(logicalFull * bmpScale));
            int bmpH = Math.max(2, Math.round(logicalHeight * bmpScale));

            Bitmap bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            if (bmpScale < 0.999f) {
                canvas.scale(bmpScale, bmpScale);
            }

            for (int copy = 0; copy < 2; copy++) {
                float x = copy * logicalPeriodPx;
                for (int r = 0; r < reps; r++) {
                    for (int i = 0; i < tickers.length; i++) {
                        String symbol = tickers[i] == null ? "—" : tickers[i];
                        Quote q = RenderStyle.quoteOf(quotes, symbol, i);
                        boolean showMove = QuoteFetcher.isMoveVisible(q, symbol, prefs.hideMoveWhenClosed);
                        boolean hasSpark = wantSpark && q != null && q.spark != null && q.spark.length > 1;
                        x = drawSegment(canvas, x, symbol, q, logos,
                                symPaint, prcPaint, chUpPaint, chDownPaint, bmpPaint,
                                upC, downC, dark, prefs.textHalo, prefs.showLiveBadge,
                                dp, logoS, baseline, showMove,
                                hasSpark ? sparkW : 0f, sparkH, prefs.decimals);
                    }
                }
            }

            float speed = BASE_DP_PER_SEC * dp * RenderStyle.clamp(prefs.marqueeSpeed, 0.1f, 4f);
            Tape tape = new Tape();
            tape.bitmap = bitmap;
            tape.widthPx = logicalFull;
            tape.heightPx = logicalHeight;
            tape.durationMs = nearest(Math.round(logicalPeriodPx / Math.max(40f, speed) * 1000f));
            float headerPx = 9f * dp * tickerS;
            tape.padTopPx = prefs.showHeader ? Math.round(headerPx + 6f * dp) : 0;
            return tape;
        } finally {
            TextInk.clear();
        }
    }

    private static float segmentWidth(
            String symbol, Quote q, Paint symPaint, Paint prcPaint, Paint chUp, Paint chDown,
            float dp, float logoS, boolean showMove, boolean showLive, float sparkW, int decimals) {
        String label = InstrumentCatalog.displayLabel(symbol);
        String priceTxt = WidgetRenderer.formatPrice(symbol, q, decimals);
        float liveW = WidgetRenderer.liveMarkerWidth(symPaint, q, showLive, dp);
        float w = symPaint.measureText(label) + liveW + 7f * dp + prcPaint.measureText(priceTxt);
        if (showMove && q != null && q.isValid()) {
            boolean up = q.changePct >= 0;
            w += 7f * dp + WidgetRenderer.moveWidth(up ? chUp : chDown, up, q.changePct, decimals);
        }
        if (sparkW > 0f) {
            w += 8f * dp + sparkW;
        }
        w += 26f * dp;
        if (logoS > 0f) w += logoS + 7f * dp;
        return w;
    }

    private static float drawSegment(
            Canvas c, float x, String symbol, Quote q, Map<String, Bitmap> logos,
            Paint symPaint, Paint prcPaint, Paint chUp, Paint chDown, Paint bmpPaint,
            int upC, int downC, boolean dark, boolean halo, boolean showLive,
            float dp, float logoS, float baseline, boolean showMove,
            float sparkW, float sparkH, int decimals) {
        if (logoS > 0f) {
            Bitmap lg = logos == null ? null : logos.get(symbol);
            if (lg != null && !lg.isRecycled()) {
                float textMidY = baseline - prcPaint.getTextSize() * 0.36f;
                float logoTop = textMidY - logoS * 0.5f;
                c.drawBitmap(lg, null, new RectF(x, logoTop, x + logoS, logoTop + logoS), bmpPaint);
            }
            x += logoS + 7f * dp;
        }
        String label = InstrumentCatalog.displayLabel(symbol);
        TextInk.draw(c, label, x, baseline, symPaint);
        x += symPaint.measureText(label);
        float liveW = WidgetRenderer.liveMarkerWidth(symPaint, q, showLive, dp);
        if (liveW > 0f) {
            WidgetRenderer.drawLiveMarker(c, x, baseline, symPaint, q, showLive, dark, halo, dp);
            x += liveW;
        }
        x += 7f * dp;
        String priceTxt = WidgetRenderer.formatPrice(symbol, q, decimals);
        TextInk.draw(c, priceTxt, x, baseline, prcPaint);
        x += prcPaint.measureText(priceTxt);
        boolean up = q != null && q.changePct >= 0;
        if (showMove && q != null && q.isValid()) {
            Paint ch = up ? chUp : chDown;
            x += 7f * dp;
            WidgetRenderer.drawMove(c, x, baseline, ch, up, q.changePct, decimals);
            x += WidgetRenderer.moveWidth(ch, up, q.changePct, decimals);
        }
        if (sparkW > 0f && q != null && q.spark != null && q.spark.length > 1) {
            x += 8f * dp;
            float textMidY = baseline - prcPaint.getTextSize() * 0.36f;
            float sparkTop = textMidY - sparkH * 0.5f;
            SparklineDrawer.draw(c, q.spark, x, sparkTop, sparkW, sparkH,
                    q.isSparkUp() ? upC : downC, dark, halo);
            x += sparkW;
        }
        return x + 26f * dp;
    }

    private static int nearest(int want) {
        int best = DURATIONS_MS[0];
        int bestDiff = Math.abs(want - best);
        for (int d : DURATIONS_MS) {
            int diff = Math.abs(want - d);
            if (diff < bestDiff) {
                best = d;
                bestDiff = diff;
            }
        }
        return best;
    }
}
