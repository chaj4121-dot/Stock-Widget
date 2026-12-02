package app.telemetry.market.widget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.List;
import java.util.Map;

import app.telemetry.market.quote.InstrumentCatalog;
import app.telemetry.market.quote.PriceFormatter;
import app.telemetry.market.quote.Quote;
import app.telemetry.market.quote.QuoteFetcher;
import app.telemetry.market.quote.SessionClock;

public final class WidgetRenderer {
    private WidgetRenderer() {}

    public static Bitmap render(
            int width, int height, float density, WidgetPrefs prefs,
            List<Quote> quotes, Map<String, Bitmap> logos) {
        return render(width, height, density, prefs, quotes, logos, null, false);
    }

    public static Bitmap render(
            int width, int height, float density, WidgetPrefs prefs,
            List<Quote> quotes, Map<String, Bitmap> logos, Bitmap reuse) {
        return render(width, height, density, prefs, quotes, logos, reuse, "compact".equals(prefs.size));
    }

    public static Bitmap render(
            int width, int height, float density, WidgetPrefs prefs,
            List<Quote> quotes, Map<String, Bitmap> logos, Bitmap reuse, boolean halfBar) {
        return render(width, height, density, prefs, quotes, logos, reuse, halfBar, 0f);
    }

    public static Bitmap render(
            int width, int height, float density, WidgetPrefs prefs,
            List<Quote> quotes, Map<String, Bitmap> logos, Bitmap reuse, boolean halfBar,
            float marqueeOffset) {
        return render(width, height, density, prefs, quotes, logos, reuse, halfBar, marqueeOffset, false);
    }

    public static Bitmap render(
            int width, int height, float density, WidgetPrefs prefs,
            List<Quote> quotes, Map<String, Bitmap> logos, Bitmap reuse, boolean halfBar,
            float marqueeOffset, boolean liveTape) {
        int w = Math.max(480, Math.min(1800, width));
        int h = Math.max(80, Math.min(500, height));
        Bitmap bmp;
        if (reuse != null && !reuse.isRecycled() && reuse.getWidth() == w && reuse.getHeight() == h) {
            reuse.eraseColor(Color.TRANSPARENT);
            bmp = reuse;
        } else {
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        }
        Canvas c = new Canvas(bmp);
        TextInk.use(prefs.textHalo);
        try {
            boolean compact = halfBar || "compact".equals(prefs.size);
            boolean wideRow = (float) w / Math.max(1, h) >= 3.2f;
            boolean large = !compact && "large".equals(prefs.size);
            boolean dark = prefs.darkText();
            float tickerS = RenderStyle.clamp(prefs.tickerScale <= 0 ? 1.25f : prefs.tickerScale, 0.5f, 2.5f);
            float priceS = RenderStyle.clamp(prefs.fontScale, 0.5f, 2.5f);
            float dp = density <= 0 ? 3f : density;

            // --- Standby (관망 / 미사용) Mode ---
            if (prefs.isStandby()) {
                drawStandby(c, w, h, dp, prefs, compact, wideRow, large, halfBar, dark);
                return bmp;
            }

            String[] activeTickers = prefs.activeTickers();
            float headerPx = 9f * dp * tickerS;
            float symbolPx = (compact ? 13.5f : 15f) * dp * tickerS;
            float pricePx = (compact ? 15f : 17f) * dp * priceS;
            float pctPx = 10f * dp * priceS;
            float pad = (compact ? 6f : large ? 12f : 8f) * dp;
            float gap = 2.5f * dp;
            float logo = prefs.showLogos ? symbolPx * 1.2f : 0;
            int total = Math.max(1, Math.min(InstrumentCatalog.MAX_TICKERS,
                    activeTickers.length > 0 ? activeTickers.length : (quotes == null ? 1 : quotes.size())));
            boolean spark = prefs.showSparklines && !compact && (large || h > 100 * dp);
            float sparkH = spark ? (large ? 14f : 11f) * dp : 0;
            boolean header = prefs.showHeader;

            boolean anyMoveVisible = false;
            for (int i = 0; i < Math.min(4, total); i++) {
                String sym = i < activeTickers.length ? activeTickers[i] : null;
                Quote q = RenderStyle.quoteOf(quotes, sym, i);
                if (QuoteFetcher.isMoveVisible(q, sym, prefs.hideMoveWhenClosed)) {
                    anyMoveVisible = true;
                    break;
                }
            }
            if (!prefs.hideMoveWhenClosed) anyMoveVisible = true;

            float gapY = compact ? 2.2f * dp : 5f * dp;
            float descent = pricePx * 0.34f;
            float bodyH = Math.max(logo, symbolPx) + sparkH + gapY + pricePx + descent
                    + (anyMoveVisible ? pctPx + 6f * dp : 8f * dp);
            float headH = header ? headerPx + gap * 1.6f : 0;
            float avail = h - pad * 2f - headH - 4f;
            if (halfBar) avail = Math.min(avail, h * 0.50f - pad * 2f - headH);
            if (avail > 40 && bodyH > avail) {
                float s = avail / bodyH;
                logo *= s;
                symbolPx *= s;
                pricePx *= s;
                pctPx *= s;
                sparkH *= s;
                bodyH = avail;
            }
            float contentH = pad * 2 + headH + bodyH;
            if (halfBar) contentH = Math.min(contentH, h * 0.50f);
            else if (wideRow) contentH = Math.min(contentH, h * 0.92f);
            else if ("compact".equals(prefs.size)) contentH = Math.min(contentH, h * 0.66f);
            else if (!large) contentH = Math.min(contentH, h * 0.88f);
            contentH = Math.min(contentH, h);

            float top = computeTop(h, contentH, prefs.alignV);
            float radius = prefs.cornerPx(dp, contentH);

            if (prefs.glassOn) drawGlass(c, w, top, contentH, radius, prefs);

            int fg = RenderStyle.fg(dark);
            int muted = RenderStyle.muted(dark);
            int upC = RenderStyle.up(dark);
            int downC = RenderStyle.down(dark);

            float left = pad;
            float edge = w - pad;
            float right = edge;
            float extraY = Math.max(0, contentH - pad * 2 - headH - bodyH);
            float bodyTop = top + pad + headH;
            if ("center".equals(prefs.alignV)) bodyTop += extraY / 2f;
            else if ("bottom".equals(prefs.alignV)) bodyTop += extraY;

            if (header) {
                Paint text = RenderStyle.textPaint(fg, headerPx, "medium", dark);
                TextInk.draw(c, "TELEMETRY · " + prefs.groupBadgeLabel(), left, top + pad + headerPx, text);
                if (!prefs.showSessionClock) {
                    Paint meta = RenderStyle.textPaint(muted, headerPx, "regular", dark);
                    meta.setTextAlign(Paint.Align.RIGHT);
                    TextInk.draw(c, QuoteFetcher.sessionLabel() + "  " + QuoteFetcher.nyTime(), edge, top + pad + headerPx, meta);
                }
            }

            if (activeTickers.length > 4) {
                if (!liveTape) {
                    drawMarqueeStrip(c, quotes, logos, prefs, activeTickers, left, right, bodyTop,
                            fg, upC, downC, dark, dp, symbolPx, pricePx, marqueeOffset);
                    drawPinnedClock(c, prefs, edge, h, dp, dark);
                }
                return bmp;
            }

            if (wideRow) {
                float rowH = Math.max(1, contentH - pad * 2f - headH);
                float symPx = rowH * 0.30f * tickerS;
                float prcPx = rowH * 0.34f * priceS;
                float pctPxW = rowH * 0.24f * priceS;
                float logoSz = prefs.showLogos ? rowH * 0.58f : 0;
                float colW2 = (right - left) / Math.max(1, total);
                float yBase = bodyTop + rowH * 0.62f;
                Paint div = new Paint();
                div.setColor(RenderStyle.divider(dark));
                div.setStrokeWidth(dp);

                for (int i = 0; i < total; i++) {
                    String symbol = i < activeTickers.length ? activeTickers[i] : "—";
                    String label = InstrumentCatalog.displayLabel(symbol);
                    Quote q = RenderStyle.quoteOf(quotes, symbol, i);
                    boolean showMove = QuoteFetcher.isMoveVisible(q, symbol, prefs.hideMoveWhenClosed);
                    float x = left + colW2 * i;
                    if (prefs.showDividers && i > 0) {
                        c.drawLine(x, bodyTop + rowH * 0.1f, x, bodyTop + rowH * 0.9f, div);
                    }
                    Bitmap logoBmp = logos == null ? null : logos.get(symbol);
                    Paint mt = RenderStyle.textPaint(fg, symPx, "medium", dark);
                    Paint mp = RenderStyle.textPaint(fg, prcPx, prefs.fontWeight, dark);
                    boolean upv = q != null && q.changePct >= 0;
                    Paint mc = RenderStyle.textPaint(upv ? upC : downC, pctPxW, "medium", dark);
                    String pTxt = formatPrice(symbol, q, prefs.decimals);
                    float gapw = 8f * dp;
                    float liveW = liveMarkerWidth(mt, q, prefs.showLiveBadge, dp);
                    boolean showInlineSpark = prefs.showSparklines && q != null && q.spark != null && q.spark.length > 1;
                    float inlineSparkW = showInlineSpark ? Math.max(28f * dp, prcPx * 1.9f) : 0f;
                    float need = (logoSz > 0 && logoBmp != null ? logoSz + gapw : 0)
                            + mt.measureText(label) + liveW + gapw + mp.measureText(pTxt)
                            + (showMove ? gapw + moveWidth(mc, upv, q.changePct, prefs.decimals) : 0)
                            + (showInlineSpark ? gapw + inlineSparkW : 0);
                    float f = need > colW2 * 0.92f ? (colW2 * 0.92f) / need : 1f;
                    drawWideCol(c, q, symbol, label, x + colW2 * 0.04f, yBase, colW2 * 0.92f, prefs, showMove,
                            fg, upC, downC, dark, dp, symPx * f, prcPx * f, pctPxW * f, logoBmp, logoSz * f,
                            showInlineSpark ? inlineSparkW * f : 0f, Math.max(12f * dp, rowH * 0.48f) * f);
                }
                drawPinnedClock(c, prefs, edge, h, dp, dark);
                return bmp;
            }

            float colW = (right - left) / Math.max(1, total);
            float bottomLine = top + contentH - pad * 0.45f;
            Paint div = new Paint();
            div.setColor(RenderStyle.divider(dark));
            div.setStrokeWidth(Math.max(1f, dp * 0.7f));
            for (int i = 0; i < total; i++) {
                String symbol = i < activeTickers.length ? activeTickers[i] : "—";
                String label = InstrumentCatalog.displayLabel(symbol);
                Quote q = RenderStyle.quoteOf(quotes, symbol, i);
                boolean showMove = QuoteFetcher.isMoveVisible(q, symbol, prefs.hideMoveWhenClosed);
                float x = left + colW * i;
                if (prefs.showDividers && i > 0) {
                    c.drawLine(x, bodyTop, x, bottomLine, div);
                }
                Bitmap logoBmp = logos == null ? null : logos.get(symbol);
                drawCol(c, q, symbol, label, x + colW * 0.05f, bodyTop, colW * 0.90f, prefs, spark, showMove,
                        fg, upC, downC, dark, dp, symbolPx, pricePx, pctPx, logoBmp, logo, sparkH);
            }
            drawPinnedClock(c, prefs, edge, h, dp, dark);
            return bmp;
        } finally {
            TextInk.clear();
        }
    }

    /**
     * Calm, distraction-free view for Standby / 관망 모드.
     */
    private static void drawStandby(
            Canvas c, int w, int h, float dp, WidgetPrefs prefs,
            boolean compact, boolean wideRow, boolean large, boolean halfBar, boolean dark) {
        float contentH;
        if (halfBar) contentH = Math.min(h * 0.46f, 44f * dp);
        else if (wideRow) contentH = Math.min(h * 0.78f, 52f * dp);
        else if (compact) contentH = Math.min(h * 0.56f, 54f * dp);
        else contentH = Math.min(h * (large ? 0.78f : 0.68f), 68f * dp);
        contentH = Math.max(Math.min(h, 30f * dp), Math.min(contentH, h));

        float top = computeTop(h, contentH, prefs.alignV);
        float radius = prefs.cornerPx(dp, contentH);
        if (prefs.glassOn) drawGlass(c, w, top, contentH, radius, prefs);

        float pad = 14f * dp;
        float centerY = top + contentH / 2f;
        float titleSize = Math.min(contentH * 0.34f, 13.5f * dp);
        float subSize = Math.min(contentH * 0.25f, 10.5f * dp);

        int fg = RenderStyle.fg(dark);
        int muted = RenderStyle.muted(dark);
        Paint title = RenderStyle.textPaint(fg, titleSize, "medium", dark);
        Paint sub = RenderStyle.textPaint(muted, subSize, "regular", dark);

        String titleTxt = "관망 중";
        String subTxt = "미사용 모드 · 탭하여 그룹 전환";

        float dotR = Math.max(3f * dp, titleSize * 0.22f);
        float gap = 8f * dp;
        float titleW = title.measureText(titleTxt);
        float subW = sub.measureText(subTxt);
        boolean showSub = (w - pad * 2f) >= (dotR * 2f + gap * 2.5f + titleW + subW);

        float totalW = dotR * 2f + gap + titleW + (showSub ? gap * 1.4f + subW : 0f);
        float startX;
        if ("center".equals(prefs.alignH)) startX = Math.max(pad, (w - totalW) / 2f);
        else if ("right".equals(prefs.alignH)) startX = Math.max(pad, w - pad - totalW);
        else startX = pad;

        // Calm amber/slate standby dot
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(dark ? Color.argb(180, 100, 116, 139) : Color.argb(210, 148, 163, 184));
        c.drawCircle(startX + dotR, centerY, dotR, dot);

        Paint.FontMetrics fm = title.getFontMetrics();
        float baseline = centerY - (fm.ascent + fm.descent) / 2f;
        float tx = startX + dotR * 2f + gap;
        TextInk.draw(c, titleTxt, tx, baseline, title);

        if (showSub) {
            TextInk.draw(c, subTxt, tx + titleW + gap * 1.4f, baseline, sub);
        }
    }

    private static float computeTop(int h, float contentH, String alignV) {
        if ("top".equals(alignV)) return 0;
        if ("bottom".equals(alignV)) return Math.max(0, h - contentH);
        return Math.max(0, (h - contentH) / 2f);
    }

    private static void drawGlass(Canvas c, int w, float top, float contentH, float radius, WidgetPrefs prefs) {
        float alpha = prefs.alpha();
        RectF box = new RectF(2, top + 2, w - 2, top + contentH - 2);
        int fill;
        switch (prefs.glassStyle) {
            case "dark":
            case "night":
                fill = Color.argb(Math.round(alpha * 255f), 10, 18, 26);
                break;
            case "tint":
                fill = Color.argb(Math.round(alpha * 255f), 186, 214, 230);
                break;
            case "edge":
            default:
                fill = Color.argb(Math.round(alpha * 255f), 255, 255, 255);
        }
        Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
        glass.setColor(fill);
        c.drawRoundRect(box, radius, radius, glass);

        if (!"edge".equals(prefs.glassStyle) && !"clear".equals(prefs.glassStyle)) {
            int hi = ("dark".equals(prefs.glassStyle) || "night".equals(prefs.glassStyle))
                    ? Color.argb(46, 255, 255, 255)
                    : Color.argb(Math.round(70 + alpha * 35), 255, 255, 255);
            Paint frost = new Paint(Paint.ANTI_ALIAS_FLAG);
            frost.setShader(new LinearGradient(
                    0, box.top, 0, box.top + contentH * 0.48f,
                    hi, Color.argb(0, 255, 255, 255),
                    Shader.TileMode.CLAMP));
            c.drawRoundRect(box, radius, radius, frost);
        }

        boolean stroke = prefs.showBorder || "edge".equals(prefs.glassStyle) || "night".equals(prefs.glassStyle);
        if (stroke) {
            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth("edge".equals(prefs.glassStyle) ? 2.2f : 1.4f);
            int lc = "night".equals(prefs.glassStyle)
                    ? Color.argb(160, 46, 230, 198)
                    : Color.argb("edge".equals(prefs.glassStyle) ? 150 : 110, 255, 255, 255);
            line.setColor(lc);
            c.drawRoundRect(box, radius, radius, line);
        }
    }

    private static void drawCol(
            Canvas c, Quote q, String symbol, String label, float x, float y, float w, WidgetPrefs prefs,
            boolean spark, boolean showMove,
            int fg, int upC, int downC, boolean dark, float dp,
            float symbolPx, float pricePx, float pctPx, Bitmap logo, float logoSize, float sparkH) {
        boolean up = q != null && q.changePct >= 0;
        int tone = up ? upC : downC;
        String priceTxt = formatPrice(symbol, q, prefs.decimals);
        float gap = 7f * dp / 3f;

        // Auto-fit column contents if label or price is wider than column width.
        Paint t = RenderStyle.textPaint(fg, symbolPx, "medium", dark);
        Paint price = RenderStyle.textPaint(fg, pricePx, prefs.fontWeight, dark);
        Paint ch = RenderStyle.textPaint(tone, pctPx, "medium", dark);

        float logoW = (logo != null && !logo.isRecycled() && prefs.showLogos) ? Math.round(logoSize) : 0;
        float liveW = liveMarkerWidth(t, q, prefs.showLiveBadge, dp);
        float row1 = (logoW > 0 ? logoW + gap : 0) + t.measureText(label) + liveW;
        if (row1 > w && row1 > 1f) {
            float s1 = Math.max(0.60f, w / row1);
            symbolPx *= s1;
            logoSize *= s1;
            logoW = logoW > 0 ? Math.round(logoSize) : 0;
            t.setTextSize(symbolPx);
            liveW = liveMarkerWidth(t, q, prefs.showLiveBadge, dp);
            row1 = (logoW > 0 ? logoW + gap : 0) + t.measureText(label) + liveW;
        }

        float row2 = price.measureText(priceTxt);
        if (row2 > w && row2 > 1f) {
            float s2 = Math.max(0.58f, w / row2);
            pricePx *= s2;
            price.setTextSize(pricePx);
            row2 = price.measureText(priceTxt);
        }

        float row3 = showMove ? moveWidth(ch, up, q.changePct, prefs.decimals) : 0;
        if (row3 > w && row3 > 1f) {
            float s3 = Math.max(0.65f, w / row3);
            pctPx *= s3;
            ch.setTextSize(pctPx);
            row3 = moveWidth(ch, up, q.changePct, prefs.decimals);
        }

        float block = Math.max(row1, Math.max(row2, row3));
        float ox = 0;
        if ("center".equals(prefs.alignH)) ox = Math.max(0, (w - block) / 2f);
        else if ("right".equals(prefs.alignH)) ox = Math.max(0, w - block);
        float bx = x + ox;

        float textX = bx;
        if (logoW > 0) {
            Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(logo, null, new RectF(bx, y, bx + logoW, y + logoW), bp);
            textX = bx + logoW + gap;
        }
        float baseline = y + Math.max(logoSize, symbolPx) * 0.76f;
        TextInk.draw(c, label, textX, baseline, t);
        if (liveW > 0f) {
            drawLiveMarker(c, textX + t.measureText(label), baseline, t, q, prefs.showLiveBadge, dark, prefs.textHalo, dp);
        }

        float cursor = y + Math.max(logoSize, symbolPx) + 3f * dp;
        if (spark && q != null && q.spark != null && q.spark.length > 1) {
            SparklineDrawer.draw(c, q.spark, bx, cursor, Math.min(w, Math.max(block, w * 0.75f)), sparkH,
                    q.isSparkUp() ? upC : downC, dark, prefs.textHalo);
            cursor += sparkH + 2f * dp;
        }
        TextInk.draw(c, priceTxt, bx, cursor + pricePx, price);
        if (showMove) {
            drawMove(c, bx, cursor + pricePx + pctPx + 3f * dp, ch, up, q.changePct, prefs.decimals);
        }
    }

    private static void drawWideCol(
            Canvas c, Quote q, String symbol, String label, float x, float yBase, float w,
            WidgetPrefs prefs, boolean showMove, int fg, int upC, int downC, boolean dark, float dp,
            float symPx, float prcPx, float pctPx, Bitmap logo, float logoSize,
            float sparkW, float sparkH) {
        boolean up = q != null && q.changePct >= 0;
        Paint t = RenderStyle.textPaint(fg, symPx, "medium", dark);
        Paint price = RenderStyle.textPaint(fg, prcPx, prefs.fontWeight, dark);
        Paint ch = RenderStyle.textPaint(up ? upC : downC, pctPx, "medium", dark);
        String priceTxt = formatPrice(symbol, q, prefs.decimals);
        float gap = 8f * dp;
        float logoW = (logo != null && !logo.isRecycled() && prefs.showLogos) ? logoSize : 0;
        float liveW = liveMarkerWidth(t, q, prefs.showLiveBadge, dp);
        boolean hasSpark = sparkW > 0f && q != null && q.spark != null && q.spark.length > 1;
        float block = logoW + (logoW > 0 ? gap : 0) + t.measureText(label) + liveW + gap
                + price.measureText(priceTxt)
                + (showMove ? gap + moveWidth(ch, up, q.changePct, prefs.decimals) : 0)
                + (hasSpark ? gap + sparkW : 0);
        float cx = x;
        if ("center".equals(prefs.alignH)) cx = x + Math.max(0, (w - block) / 2f);
        else if ("right".equals(prefs.alignH)) cx = x + Math.max(0, w - block);
        if (logoW > 0) {
            c.drawBitmap(logo, null, new RectF(cx, yBase - logoSize * 0.84f, cx + logoSize, yBase - logoSize * 0.84f + logoSize),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            cx += logoSize + gap;
        }
        TextInk.draw(c, label, cx, yBase, t);
        cx += t.measureText(label);
        if (liveW > 0f) {
            drawLiveMarker(c, cx, yBase, t, q, prefs.showLiveBadge, dark, prefs.textHalo, dp);
            cx += liveW;
        }
        cx += gap;
        TextInk.draw(c, priceTxt, cx, yBase, price);
        cx += price.measureText(priceTxt);
        if (showMove) {
            cx += gap;
            drawMove(c, cx, yBase, ch, up, q.changePct, prefs.decimals);
            cx += moveWidth(ch, up, q.changePct, prefs.decimals);
        }
        if (hasSpark) {
            cx += gap;
            SparklineDrawer.draw(c, q.spark, cx, yBase - sparkH * 0.84f, sparkW, sparkH,
                    q.isSparkUp() ? upC : downC, dark, prefs.textHalo);
        }
    }

    private static void drawMarqueeStrip(
            Canvas c, List<Quote> quotes, Map<String, Bitmap> logos, WidgetPrefs prefs,
            String[] activeTickers, float left, float right, float y,
            int fg, int upC, int downC, boolean dark, float dp,
            float symbolPx, float pricePx, float offset) {
        Paint sym = RenderStyle.textPaint(fg, symbolPx, "medium", dark);
        Paint prc = RenderStyle.textPaint(fg, pricePx, prefs.fontWeight, dark);
        Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);
        float pctSize = Math.max(10f * dp, pricePx * 0.62f);
        Paint chUp = RenderStyle.textPaint(upC, pctSize, "medium", dark);
        Paint chDown = RenderStyle.textPaint(downC, pctSize, "medium", dark);

        float logoS = prefs.showLogos ? Math.max(symbolPx * 1.55f, pricePx * 1.42f) : 0;
        boolean wantSpark = prefs.showSparklines;
        float sparkW = wantSpark ? Math.max(36f * dp, pricePx * 2.25f) : 0f;
        float sparkH = wantSpark ? Math.max(logoS * 0.82f, pricePx * 1.05f) : 0f;
        float segPad = 26f * dp;
        float logoPad = 7f * dp;

        float stripW = 0;
        for (int i = 0; i < activeTickers.length; i++) {
            String symbol = activeTickers[i];
            String label = InstrumentCatalog.displayLabel(symbol);
            Quote q = RenderStyle.quoteOf(quotes, symbol, i);
            boolean showMove = QuoteFetcher.isMoveVisible(q, symbol, prefs.hideMoveWhenClosed);
            boolean hasSpark = wantSpark && q != null && q.spark != null && q.spark.length > 1;
            boolean up = q != null && q.changePct >= 0;
            String priceTxt = formatPrice(symbol, q, prefs.decimals);
            float liveW = liveMarkerWidth(sym, q, prefs.showLiveBadge, dp);
            float w = sym.measureText(label) + liveW + 7f * dp + prc.measureText(priceTxt) + segPad;
            if (showMove) {
                w += 7f * dp + moveWidth(up ? chUp : chDown, up, q.changePct, prefs.decimals);
            }
            if (hasSpark) w += 8f * dp + sparkW;
            if (logoS > 0) w += logoS + logoPad;
            stripW += w;
        }
        if (stripW <= 0) return;

        float baseline = y + Math.max(logoS, pricePx) * 0.80f;
        float x0 = left - (offset % stripW);

        for (int pass = 0; pass < 2; pass++) {
            float cx = x0 + pass * stripW;
            if (cx > right) break;
            for (int i = 0; i < activeTickers.length; i++) {
                String symbol = activeTickers[i];
                String label = InstrumentCatalog.displayLabel(symbol);
                Quote q = RenderStyle.quoteOf(quotes, symbol, i);
                boolean showMove = QuoteFetcher.isMoveVisible(q, symbol, prefs.hideMoveWhenClosed);
                boolean hasSpark = wantSpark && q != null && q.spark != null && q.spark.length > 1;
                boolean up = q != null && q.changePct >= 0;
                String priceTxt = formatPrice(symbol, q, prefs.decimals);
                Paint ch = up ? chUp : chDown;
                Bitmap lg = logos == null ? null : logos.get(symbol);
                float textMidY = baseline - pricePx * 0.36f;
                if (logoS > 0) {
                    if (lg != null && !lg.isRecycled()) {
                        float logoTop = textMidY - logoS * 0.5f;
                        c.drawBitmap(lg, null, new RectF(cx, logoTop, cx + logoS, logoTop + logoS), bp);
                    }
                    cx += logoS + logoPad;
                }
                TextInk.draw(c, label, cx, baseline, sym);
                cx += sym.measureText(label);
                float liveW = liveMarkerWidth(sym, q, prefs.showLiveBadge, dp);
                if (liveW > 0f) {
                    drawLiveMarker(c, cx, baseline, sym, q, prefs.showLiveBadge, dark, prefs.textHalo, dp);
                    cx += liveW;
                }
                cx += 7f * dp;
                TextInk.draw(c, priceTxt, cx, baseline, prc);
                cx += prc.measureText(priceTxt);
                if (showMove) {
                    cx += 7f * dp;
                    drawMove(c, cx, baseline, ch, up, q.changePct, prefs.decimals);
                    cx += moveWidth(ch, up, q.changePct, prefs.decimals);
                }
                if (hasSpark) {
                    cx += 8f * dp;
                    SparklineDrawer.draw(c, q.spark, cx, textMidY - sparkH * 0.5f, sparkW, sparkH,
                            q.isSparkUp() ? upC : downC, dark, prefs.textHalo);
                    cx += sparkW;
                }
                cx += segPad;
            }
        }
    }

    public static Bitmap clockBitmap(WidgetPrefs prefs, float density) {
        if (prefs == null || !prefs.showSessionClock || prefs.isStandby()) return null;
        float dp = density <= 0 ? 3f : density;
        boolean dark = prefs.darkText();
        TextInk.use(prefs.textHalo);
        try {
            SessionClock.Badge b = SessionClock.badge();
            float size = clockSize(prefs, dp);
            Paint tag = clockTag(size, dark, b.tag);
            Paint val = clockValue(size, dark);
            float gap = 4f * dp;
            float pad = Math.max(2f * dp, size * 0.12f);
            int width = Math.max(1, Math.round(tag.measureText(b.tag) + gap + val.measureText(b.value) + pad));
            int height = Math.max(1, Math.round(size + pad));
            Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            drawClockText(new Canvas(bmp), b, pad * 0.15f, size + pad * 0.2f, gap, tag, val);
            return bmp;
        } finally {
            TextInk.clear();
        }
    }

    private static float clockSize(WidgetPrefs prefs, float dp) {
        float scale = prefs.clockScale <= 0 ? 1f : prefs.clockScale;
        return 11.5f * dp * RenderStyle.clamp(scale, 0.7f, 1.9f);
    }

    private static int sessionColor(String tag, boolean dark) {
        if ("PRE".equals(tag)) return dark ? Color.rgb(176, 112, 18) : Color.rgb(255, 186, 72);
        if (tag != null && tag.startsWith("24H")) return dark ? Color.rgb(98, 64, 168) : Color.rgb(196, 168, 255);
        if ("CLOSES".equals(tag)) return dark ? Color.rgb(10, 112, 98) : Color.rgb(94, 234, 212);
        if ("AFTER".equals(tag)) return dark ? Color.rgb(168, 58, 68) : Color.rgb(255, 140, 150);
        return dark ? Color.rgb(42, 78, 156) : Color.rgb(150, 188, 255);
    }

    private static Paint clockTag(float size, boolean dark, String tag) {
        Paint tagPaint = RenderStyle.textPaint(sessionColor(tag, dark), size, "bold", dark);
        tagPaint.setLetterSpacing(0.04f);
        return tagPaint;
    }

    private static Paint clockValue(float size, boolean dark) {
        return RenderStyle.textPaint(RenderStyle.fg(dark), size, "medium", dark);
    }

    private static void drawClockText(
            Canvas c, SessionClock.Badge b, float x, float baseline, float gap, Paint tag, Paint val) {
        TextInk.draw(c, b.tag, x, baseline, tag);
        TextInk.draw(c, b.value, x + tag.measureText(b.tag) + gap, baseline, val);
    }

    private static void drawPinnedClock(
            Canvas c, WidgetPrefs prefs, float edge, float height, float dp, boolean dark) {
        if (!prefs.showSessionClock) return;
        SessionClock.Badge b = SessionClock.badge();
        float size = clockSize(prefs, dp);
        Paint tag = clockTag(size, dark, b.tag);
        Paint val = clockValue(size, dark);
        float gap = 4f * dp;
        float width = tag.measureText(b.tag) + gap + val.measureText(b.value);
        float shift = RenderStyle.clamp(prefs.clockShift, 0f, 1f);
        float baseline = shift * Math.max(0f, height - size - 2f * dp) + size + dp;
        drawClockText(c, b, edge - width, baseline, gap, tag, val);
    }

    static String formatPrice(String symbol, Quote q, int decimals) {
        if (q == null || !q.isValid()) return "—";
        return PriceFormatter.formatPrice(symbol, q.price, decimals, q.currency);
    }

    static String formatPrice(String symbol, double price, int decimals) {
        return PriceFormatter.formatPrice(symbol, price, decimals, null);
    }

    static boolean sharpMove(double pct) {
        return PriceFormatter.isSharpMove(pct);
    }

    static float moveWidth(Paint paint, boolean up, double pct, int decimals) {
        String num = PriceFormatter.formatPercentAbs(pct, decimals);
        if (!sharpMove(pct)) return paint.measureText((up ? "▲ " : "▼ ") + num);
        Paint mini = arrowPaint(paint);
        return mini.measureText(up ? "▲" : "▼") + paint.measureText(" ") + paint.measureText(num);
    }

    static void drawMove(Canvas c, float x, float baseline, Paint paint, boolean up, double pct, int decimals) {
        String arrow = up ? "▲" : "▼";
        String num = PriceFormatter.formatPercentAbs(pct, decimals);
        if (!sharpMove(pct)) {
            TextInk.draw(c, arrow + " " + num, x, baseline, paint);
            return;
        }
        Paint mini = arrowPaint(paint);
        float aw = mini.measureText(arrow);
        float lift = paint.getTextSize() * 0.30f;
        TextInk.draw(c, arrow, x, baseline - lift, mini);
        TextInk.draw(c, arrow, x, baseline + lift * 0.42f, mini);
        TextInk.draw(c, num, x + aw + paint.measureText(" "), baseline, paint);
    }

    private static Paint arrowPaint(Paint paint) {
        Paint mini = new Paint(paint);
        mini.setTextSize(paint.getTextSize() * 0.58f);
        return mini;
    }

    static int liveColor(Quote q, boolean dark) {
        if (q == null || !q.live) return Color.TRANSPARENT;
        if ("OVERNIGHT".equals(q.session)) return dark ? Color.rgb(109, 40, 217) : Color.rgb(196, 168, 255);
        if ("PRE".equals(q.session)) return dark ? Color.rgb(180, 108, 12) : Color.rgb(255, 196, 78);
        if ("POST".equals(q.session)) return dark ? Color.rgb(184, 48, 62) : Color.rgb(255, 146, 158);
        return dark ? Color.rgb(10, 128, 96) : Color.rgb(52, 211, 153);
    }

    static float liveMarkerWidth(Paint symPaint, Quote q, boolean enabled, float dp) {
        if (!enabled || q == null || !q.isValid() || !q.live) return 0f;
        float symSize = symPaint.getTextSize();
        float r = Math.max(2.2f * dp, symSize * 0.145f);
        float w = 3.5f * dp + r * 2f;
        String tag = q.liveTag();
        if (!tag.isEmpty()) {
            Paint tp = liveTagPaint(symPaint, Color.WHITE);
            w += 2.2f * dp + tp.measureText(tag);
        }
        return w;
    }

    static void drawLiveMarker(
            Canvas c, float x, float baseline, Paint symPaint, Quote q,
            boolean enabled, boolean dark, boolean halo, float dp) {
        if (!enabled || q == null || !q.isValid() || !q.live) return;
        int color = liveColor(q, dark);
        float symSize = symPaint.getTextSize();
        float r = Math.max(2.2f * dp, symSize * 0.145f);
        float cx = x + 3.5f * dp + r;
        float cy = baseline - symSize * 0.42f;

        if (halo) {
            Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
            outline.setColor(dark ? Color.argb(170, 255, 255, 255) : Color.argb(185, 0, 0, 0));
            c.drawCircle(cx, cy, r + Math.max(1f, dp * 0.55f), outline);
        }
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(color);
        c.drawCircle(cx, cy, r, dot);

        String tag = q.liveTag();
        if (!tag.isEmpty()) {
            Paint tp = liveTagPaint(symPaint, color);
            float tx = cx + r + 2.2f * dp;
            float tagBase = baseline - symSize * 0.22f;
            TextInk.draw(c, tag, tx, tagBase, tp);
        }
    }

    private static Paint liveTagPaint(Paint symPaint, int color) {
        Paint tp = new Paint(symPaint);
        tp.setColor(color);
        tp.setTextSize(symPaint.getTextSize() * 0.54f);
        tp.setTypeface(RenderStyle.typeface("bold"));
        tp.setLetterSpacing(0.03f);
        return tp;
    }
}
