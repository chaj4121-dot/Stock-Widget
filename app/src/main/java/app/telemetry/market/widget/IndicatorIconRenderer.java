package app.telemetry.market.widget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Locale;

import app.telemetry.market.quote.Instrument;

/**
 * Draws unmistakable, high-contrast vector pictograms for commodities, FX rates,
 * bond yields, volatility, indices, and crypto so each asset is recognizable at a
 * glance even at 20-28dp over complex photo wallpapers.
 */
public final class IndicatorIconRenderer {

    public enum IconStyle {
        COPPER_INGOT,
        GOLD_BULLION,
        SILVER_INGOT,
        OIL_DROP,
        GAS_FLAME,
        PLATINUM_GEM,
        GRAIN_STALK,
        FX_EXCHANGE,
        DOLLAR_GLOBE,
        TREASURY_BOND,
        VIX_PULSE,
        SEMI_CHIP,
        INDEX_CHART,
        CRYPTO_BTC,
        CRYPTO_ETH,
        CRYPTO_SOL,
        GENERIC_BADGE
    }

    private IndicatorIconRenderer() {}

    /**
     * Resolves the dedicated visual pictogram style for any market instrument.
     */
    public static IconStyle styleFor(Instrument inst) {
        if (inst == null || inst.yahooSymbol == null) return IconStyle.GENERIC_BADGE;
        String s = inst.yahooSymbol.toUpperCase(Locale.US);
        switch (s) {
            case "HG=F":
                return IconStyle.COPPER_INGOT;
            case "GC=F":
                return IconStyle.GOLD_BULLION;
            case "SI=F":
                return IconStyle.SILVER_INGOT;
            case "CL=F":
            case "BZ=F":
                return IconStyle.OIL_DROP;
            case "NG=F":
                return IconStyle.GAS_FLAME;
            case "PL=F":
            case "PA=F":
                return IconStyle.PLATINUM_GEM;
            case "ZC=F":
            case "ZW=F":
                return IconStyle.GRAIN_STALK;
            case "DX-Y.NYB":
                return IconStyle.DOLLAR_GLOBE;
            case "^VIX":
                return IconStyle.VIX_PULSE;
            case "^SOX":
                return IconStyle.SEMI_CHIP;
            case "BTC-USD":
                return IconStyle.CRYPTO_BTC;
            case "ETH-USD":
                return IconStyle.CRYPTO_ETH;
            case "SOL-USD":
                return IconStyle.CRYPTO_SOL;
            default:
                break;
        }
        if (inst.assetClass == Instrument.AssetClass.FX) return IconStyle.FX_EXCHANGE;
        if (inst.assetClass == Instrument.AssetClass.YIELD) return IconStyle.TREASURY_BOND;
        if (inst.assetClass == Instrument.AssetClass.INDEX) return IconStyle.INDEX_CHART;
        if (inst.assetClass == Instrument.AssetClass.COMMODITY && (s.equals("ES=F") || s.equals("NQ=F"))) {
            return IconStyle.INDEX_CHART;
        }
        if (inst.assetClass == Instrument.AssetClass.COMMODITY) return IconStyle.COPPER_INGOT;
        return IconStyle.GENERIC_BADGE;
    }

    public static Bitmap render(Instrument inst, int sizePx) {
        int size = Math.max(32, Math.min(256, sizePx));
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        IconStyle style = styleFor(inst);

        switch (style) {
            case COPPER_INGOT:
                drawCopperIngot(c, size);
                break;
            case GOLD_BULLION:
                drawGoldBullion(c, size);
                break;
            case SILVER_INGOT:
                drawSilverIngot(c, size);
                break;
            case OIL_DROP:
                drawOilDrop(c, size, "BZ=F".equalsIgnoreCase(inst.yahooSymbol));
                break;
            case GAS_FLAME:
                drawGasFlame(c, size);
                break;
            case PLATINUM_GEM:
                drawPlatinumGem(c, size);
                break;
            case GRAIN_STALK:
                drawGrainStalk(c, size);
                break;
            case FX_EXCHANGE:
                drawFxExchange(c, size, inst);
                break;
            case DOLLAR_GLOBE:
                drawDollarGlobe(c, size);
                break;
            case TREASURY_BOND:
                drawTreasuryBond(c, size);
                break;
            case VIX_PULSE:
                drawVixPulse(c, size);
                break;
            case SEMI_CHIP:
                drawSemiChip(c, size);
                break;
            case INDEX_CHART:
                drawIndexChart(c, size, inst);
                break;
            case CRYPTO_BTC:
                drawBitcoin(c, size);
                break;
            case CRYPTO_ETH:
                drawEthereum(c, size);
                break;
            case CRYPTO_SOL:
                drawSolana(c, size);
                break;
            case GENERIC_BADGE:
            default:
                drawGenericBadge(c, size, inst);
                break;
        }
        return out;
    }

    /**
     * Draws a rich circular medallion with dark outer contrast edge + colored metallic rim
     * so every icon stays sharp over both bright sky and dark photo wallpapers.
     */
    private static void drawMedallion(Canvas c, float s, int centerColor, int edgeColor, int rimColor) {
        float r = s / 2f;
        // Subtle dark outer halo for bright-wallpaper separation
        Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        halo.setColor(Color.argb(120, 0, 0, 0));
        c.drawCircle(r, r, r - 0.5f, halo);

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new RadialGradient(r * 0.72f, r * 0.55f, r * 1.15f,
                centerColor, edgeColor, Shader.TileMode.CLAMP));
        c.drawCircle(r, r, r - s * 0.04f, bg);

        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1.6f, s * 0.055f));
        rim.setColor(rimColor);
        c.drawCircle(r, r, r - s * 0.055f, rim);
    }

    /**
     * 3D Copper Ingot Bar (구리괴) + gleaming rose-copper facets & subtle Cu stamp.
     */
    private static void drawCopperIngot(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(74, 34, 15), Color.rgb(32, 14, 6), Color.rgb(236, 151, 90));

        // Top beveled copper face
        Path topFace = new Path();
        topFace.moveTo(s * 0.28f, s * 0.34f);
        topFace.lineTo(s * 0.72f, s * 0.34f);
        topFace.lineTo(s * 0.80f, s * 0.53f);
        topFace.lineTo(s * 0.20f, s * 0.53f);
        topFace.close();
        Paint pTop = new Paint(Paint.ANTI_ALIAS_FLAG);
        pTop.setShader(new LinearGradient(s * 0.2f, s * 0.34f, s * 0.8f, s * 0.53f,
                Color.rgb(255, 191, 140), Color.rgb(214, 114, 52), Shader.TileMode.CLAMP));
        c.drawPath(topFace, pTop);

        // Front deep rose-copper face
        Path frontFace = new Path();
        frontFace.moveTo(s * 0.20f, s * 0.53f);
        frontFace.lineTo(s * 0.80f, s * 0.53f);
        frontFace.lineTo(s * 0.84f, s * 0.69f);
        frontFace.lineTo(s * 0.16f, s * 0.69f);
        frontFace.close();
        Paint pFront = new Paint(Paint.ANTI_ALIAS_FLAG);
        pFront.setShader(new LinearGradient(0, s * 0.53f, 0, s * 0.70f,
                Color.rgb(198, 92, 34), Color.rgb(122, 46, 14), Shader.TileMode.CLAMP));
        c.drawPath(frontFace, pFront);

        // Specular diagonal metallic shine across the bar
        Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
        shine.setColor(Color.argb(140, 255, 240, 224));
        shine.setStrokeWidth(Math.max(1.5f, s * 0.045f));
        shine.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(s * 0.34f, s * 0.37f, s * 0.27f, s * 0.51f, shine);
        c.drawLine(s * 0.23f, s * 0.53f, s * 0.77f, s * 0.53f,
                strokePaint(Color.argb(180, 255, 214, 178), Math.max(1f, s * 0.025f)));

        // Crisp embossed "Cu" label stamped on top/center for instant certainty
        Paint stamp = new Paint(Paint.ANTI_ALIAS_FLAG);
        stamp.setColor(Color.rgb(66, 24, 6));
        stamp.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        stamp.setTextAlign(Paint.Align.CENTER);
        stamp.setTextSize(s * 0.21f);
        c.drawText("Cu", s * 0.52f, s * 0.495f, stamp);
    }

    /**
     * Stacked 3D Gold Bullion Ingots (금괴).
     */
    private static void drawGoldBullion(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(68, 48, 8), Color.rgb(28, 19, 3), Color.rgb(250, 204, 21));

        // Bottom two bars
        drawSingleGoldBar(c, s * 0.14f, s * 0.54f, s * 0.36f, s * 0.20f);
        drawSingleGoldBar(c, s * 0.50f, s * 0.54f, s * 0.36f, s * 0.20f);
        // Top centered bar
        drawSingleGoldBar(c, s * 0.31f, s * 0.31f, s * 0.38f, s * 0.21f);

        // Sparkle star at top right
        drawSparkle(c, s * 0.74f, s * 0.28f, s * 0.085f, Color.rgb(254, 249, 195));
    }

    private static void drawSingleGoldBar(Canvas c, float x, float y, float w, float h) {
        Path top = new Path();
        top.moveTo(x + w * 0.16f, y);
        top.lineTo(x + w * 0.84f, y);
        top.lineTo(x + w, y + h * 0.52f);
        top.lineTo(x, y + h * 0.52f);
        top.close();
        Paint pTop = new Paint(Paint.ANTI_ALIAS_FLAG);
        pTop.setShader(new LinearGradient(x, y, x + w, y + h * 0.5f,
                Color.rgb(254, 243, 160), Color.rgb(234, 179, 8), Shader.TileMode.CLAMP));
        c.drawPath(top, pTop);

        Path front = new Path();
        front.moveTo(x, y + h * 0.52f);
        front.lineTo(x + w, y + h * 0.52f);
        front.lineTo(x + w * 0.96f, y + h);
        front.lineTo(x + w * 0.04f, y + h);
        front.close();
        Paint pFront = new Paint(Paint.ANTI_ALIAS_FLAG);
        pFront.setShader(new LinearGradient(x, y + h * 0.52f, x, y + h,
                Color.rgb(202, 138, 4), Color.rgb(133, 77, 14), Shader.TileMode.CLAMP));
        c.drawPath(front, pFront);
    }

    /**
     * Polished 3D Silver Ingot Bar (은괴).
     */
    private static void drawSilverIngot(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(51, 65, 85), Color.rgb(15, 23, 42), Color.rgb(226, 232, 240));

        Path top = new Path();
        top.moveTo(s * 0.28f, s * 0.34f);
        top.lineTo(s * 0.72f, s * 0.34f);
        top.lineTo(s * 0.81f, s * 0.53f);
        top.lineTo(s * 0.19f, s * 0.53f);
        top.close();
        Paint pTop = new Paint(Paint.ANTI_ALIAS_FLAG);
        pTop.setShader(new LinearGradient(s * 0.2f, s * 0.34f, s * 0.8f, s * 0.53f,
                Color.WHITE, Color.rgb(186, 198, 212), Shader.TileMode.CLAMP));
        c.drawPath(top, pTop);

        Path front = new Path();
        front.moveTo(s * 0.19f, s * 0.53f);
        front.lineTo(s * 0.81f, s * 0.53f);
        front.lineTo(s * 0.84f, s * 0.69f);
        front.lineTo(s * 0.16f, s * 0.69f);
        front.close();
        Paint pFront = new Paint(Paint.ANTI_ALIAS_FLAG);
        pFront.setShader(new LinearGradient(0, s * 0.53f, 0, s * 0.70f,
                Color.rgb(148, 163, 184), Color.rgb(71, 85, 105), Shader.TileMode.CLAMP));
        c.drawPath(front, pFront);

        drawSparkle(c, s * 0.72f, s * 0.29f, s * 0.08f, Color.WHITE);

        Paint stamp = new Paint(Paint.ANTI_ALIAS_FLAG);
        stamp.setColor(Color.rgb(30, 41, 59));
        stamp.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        stamp.setTextAlign(Paint.Align.CENTER);
        stamp.setTextSize(s * 0.20f);
        c.drawText("Ag", s * 0.50f, s * 0.49f, stamp);
    }

    /**
     * Glossy Obsidian Oil Droplet (원유 방울) over high-contrast amber/sky medallion.
     */
    private static void drawOilDrop(Canvas c, float s, boolean brent) {
        if (brent) {
            drawMedallion(c, s, Color.rgb(56, 189, 248), Color.rgb(3, 105, 161), Color.rgb(186, 230, 253));
        } else {
            drawMedallion(c, s, Color.rgb(251, 191, 36), Color.rgb(180, 83, 9), Color.rgb(254, 243, 199));
        }

        // Classic teardrop silhouette
        Path drop = new Path();
        drop.moveTo(s * 0.50f, s * 0.17f);
        drop.cubicTo(s * 0.52f, s * 0.26f, s * 0.74f, s * 0.48f, s * 0.74f, s * 0.61f);
        drop.cubicTo(s * 0.74f, s * 0.76f, s * 0.63f, s * 0.84f, s * 0.50f, s * 0.84f);
        drop.cubicTo(s * 0.37f, s * 0.84f, s * 0.26f, s * 0.76f, s * 0.26f, s * 0.61f);
        drop.cubicTo(s * 0.26f, s * 0.48f, s * 0.48f, s * 0.26f, s * 0.50f, s * 0.17f);
        drop.close();

        Paint pDrop = new Paint(Paint.ANTI_ALIAS_FLAG);
        pDrop.setShader(new LinearGradient(s * 0.3f, s * 0.2f, s * 0.7f, s * 0.84f,
                Color.rgb(42, 48, 56), Color.rgb(8, 12, 16), Shader.TileMode.CLAMP));
        c.drawPath(drop, pDrop);

        // Crisp specular crescent inside droplet
        Paint glint = strokePaint(Color.argb(220, 255, 255, 255), Math.max(1.6f, s * 0.05f));
        RectF arc = new RectF(s * 0.34f, s * 0.49f, s * 0.56f, s * 0.75f);
        c.drawArc(arc, 140f, 68f, false, glint);
    }

    /**
     * Layered Electric Blue Gas Flame (천연가스 불꽃).
     */
    private static void drawGasFlame(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(12, 45, 84), Color.rgb(7, 20, 42), Color.rgb(56, 189, 248));

        Path outer = new Path();
        outer.moveTo(s * 0.50f, s * 0.17f);
        outer.cubicTo(s * 0.66f, s * 0.33f, s * 0.77f, s * 0.48f, s * 0.73f, s * 0.66f);
        outer.cubicTo(s * 0.70f, s * 0.78f, s * 0.61f, s * 0.84f, s * 0.50f, s * 0.84f);
        outer.cubicTo(s * 0.39f, s * 0.84f, s * 0.30f, s * 0.78f, s * 0.27f, s * 0.66f);
        outer.cubicTo(s * 0.23f, s * 0.48f, s * 0.38f, s * 0.35f, s * 0.50f, s * 0.17f);
        outer.close();
        Paint pOuter = new Paint(Paint.ANTI_ALIAS_FLAG);
        pOuter.setShader(new LinearGradient(0, s * 0.17f, 0, s * 0.84f,
                Color.rgb(125, 211, 252), Color.rgb(2, 132, 199), Shader.TileMode.CLAMP));
        c.drawPath(outer, pOuter);

        Path inner = new Path();
        inner.moveTo(s * 0.50f, s * 0.43f);
        inner.cubicTo(s * 0.60f, s * 0.54f, s * 0.64f, s * 0.64f, s * 0.60f, s * 0.74f);
        inner.cubicTo(s * 0.57f, s * 0.80f, s * 0.43f, s * 0.80f, s * 0.40f, s * 0.74f);
        inner.cubicTo(s * 0.36f, s * 0.64f, s * 0.41f, s * 0.54f, s * 0.50f, s * 0.43f);
        inner.close();
        Paint pInner = new Paint(Paint.ANTI_ALIAS_FLAG);
        pInner.setColor(Color.rgb(224, 242, 254));
        c.drawPath(inner, pInner);
    }

    /**
     * Faceted Platinum Diamond (백금/팔라듐).
     */
    private static void drawPlatinumGem(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(51, 65, 85), Color.rgb(15, 23, 42), Color.rgb(186, 230, 253));

        Path gem = new Path();
        gem.moveTo(s * 0.32f, s * 0.26f);
        gem.lineTo(s * 0.68f, s * 0.26f);
        gem.lineTo(s * 0.82f, s * 0.44f);
        gem.lineTo(s * 0.50f, s * 0.80f);
        gem.lineTo(s * 0.18f, s * 0.44f);
        gem.close();

        Paint pGem = new Paint(Paint.ANTI_ALIAS_FLAG);
        pGem.setShader(new LinearGradient(s * 0.2f, s * 0.26f, s * 0.8f, s * 0.80f,
                Color.rgb(240, 249, 255), Color.rgb(125, 211, 252), Shader.TileMode.CLAMP));
        c.drawPath(gem, pGem);

        Paint facet = strokePaint(Color.argb(150, 30, 58, 138), Math.max(1f, s * 0.025f));
        c.drawLine(s * 0.18f, s * 0.44f, s * 0.82f, s * 0.44f, facet);
        c.drawLine(s * 0.36f, s * 0.44f, s * 0.50f, s * 0.80f, facet);
        c.drawLine(s * 0.64f, s * 0.44f, s * 0.50f, s * 0.80f, facet);
    }

    /**
     * Golden Grain Ear (옥수수/밀).
     */
    private static void drawGrainStalk(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(113, 63, 18), Color.rgb(42, 24, 6), Color.rgb(250, 204, 21));

        Paint stalk = strokePaint(Color.rgb(254, 240, 138), Math.max(1.6f, s * 0.05f));
        c.drawLine(s * 0.50f, s * 0.22f, s * 0.50f, s * 0.80f, stalk);

        Paint kernel = new Paint(Paint.ANTI_ALIAS_FLAG);
        kernel.setColor(Color.rgb(250, 204, 21));
        for (int i = 0; i < 3; i++) {
            float y = s * (0.32f + i * 0.14f);
            c.save();
            c.rotate(-32f, s * 0.39f, y);
            c.drawOval(new RectF(s * 0.31f, y - s * 0.055f, s * 0.47f, y + s * 0.055f), kernel);
            c.restore();

            c.save();
            c.rotate(32f, s * 0.61f, y);
            c.drawOval(new RectF(s * 0.53f, y - s * 0.055f, s * 0.69f, y + s * 0.055f), kernel);
            c.restore();
        }
    }

    /**
     * Unmistakable Currency Exchange (환율) Emblem:
     * Bi-directional circular exchange arrows (cyan + gold) wrapping a bold currency glyph (₩ / ¥ / €).
     */
    private static void drawFxExchange(Canvas c, float s, Instrument inst) {
        String sym = inst.yahooSymbol == null ? "" : inst.yahooSymbol.toUpperCase(Locale.US);
        int centerC;
        int edgeC;
        int rimC;
        String glyph;
        if (sym.contains("KRW")) {
            centerC = Color.rgb(37, 99, 235);
            edgeC = Color.rgb(15, 36, 94);
            rimC = Color.rgb(147, 197, 253);
            glyph = "₩";
        } else if (sym.contains("JPY")) {
            centerC = Color.rgb(190, 24, 52);
            edgeC = Color.rgb(88, 12, 26);
            rimC = Color.rgb(253, 164, 175);
            glyph = "¥";
        } else if (sym.contains("EUR")) {
            centerC = Color.rgb(29, 78, 216);
            edgeC = Color.rgb(17, 24, 78);
            rimC = Color.rgb(253, 224, 71);
            glyph = "€";
        } else {
            centerC = Color.rgb(15, 118, 110);
            edgeC = Color.rgb(12, 46, 52);
            rimC = Color.rgb(94, 234, 212);
            glyph = "$";
        }
        drawMedallion(c, s, centerC, edgeC, rimC);

        // Two bold circular exchange arrows around the perimeter (upper arc + lower arc)
        float inset = s * 0.17f;
        RectF arcBox = new RectF(inset, inset, s - inset, s - inset);
        float strokeW = Math.max(1.8f, s * 0.068f);

        // Upper arc (mint cyan) sweeping left -> right
        Paint topArc = strokePaint(Color.rgb(94, 234, 212), strokeW);
        c.drawArc(arcBox, 210f, 118f, false, topArc);
        // Arrowhead at ~328 deg (top right)
        drawArrowHead(c, s * 0.77f, s * 0.33f, 52f, s * 0.105f, Color.rgb(94, 234, 212));

        // Lower arc (warm gold) sweeping right -> left
        Paint botArc = strokePaint(Color.rgb(253, 224, 71), strokeW);
        c.drawArc(arcBox, 30f, 118f, false, botArc);
        // Arrowhead at ~148 deg (bottom left)
        drawArrowHead(c, s * 0.23f, s * 0.67f, 232f, s * 0.105f, Color.rgb(253, 224, 71));

        // Bold crisp currency symbol dead-center
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.WHITE);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(s * 0.44f);
        text.setShadowLayer(2f, 0f, 1f, Color.argb(140, 0, 0, 0));
        Paint.FontMetrics fm = text.getFontMetrics();
        float cy = s * 0.50f - (fm.ascent + fm.descent) / 2f;
        c.drawText(glyph, s * 0.50f, cy, text);
    }

    /**
     * Global US Dollar Index (DXY) — Emerald globe grid with bold white $.
     */
    private static void drawDollarGlobe(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(16, 145, 118), Color.rgb(6, 56, 48), Color.rgb(110, 231, 183));

        // Subtle globe meridians & equator
        Paint grid = strokePaint(Color.argb(105, 209, 250, 229), Math.max(1f, s * 0.028f));
        c.drawOval(new RectF(s * 0.30f, s * 0.15f, s * 0.70f, s * 0.85f), grid);
        c.drawLine(s * 0.15f, s * 0.50f, s * 0.85f, s * 0.50f, grid);
        c.drawArc(new RectF(s * 0.18f, s * 0.22f, s * 0.82f, s * 0.46f), 15f, 150f, false, grid);
        c.drawArc(new RectF(s * 0.18f, s * 0.54f, s * 0.82f, s * 0.78f), 195f, 150f, false, grid);

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.WHITE);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(s * 0.52f);
        text.setShadowLayer(2.5f, 0f, 1.2f, Color.argb(170, 0, 0, 0));
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText("$", s * 0.50f, s * 0.50f - (fm.ascent + fm.descent) / 2f, text);
    }

    /**
     * US Treasury Yield (미국채 금리) — Classical 3-pillar Treasury facade + gold roof accent.
     */
    private static void drawTreasuryBond(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(109, 40, 217), Color.rgb(46, 16, 101), Color.rgb(221, 214, 254));

        // Classical pediment roof (gold-white)
        Path roof = new Path();
        roof.moveTo(s * 0.50f, s * 0.20f);
        roof.lineTo(s * 0.80f, s * 0.38f);
        roof.lineTo(s * 0.20f, s * 0.38f);
        roof.close();
        Paint pRoof = new Paint(Paint.ANTI_ALIAS_FLAG);
        pRoof.setColor(Color.rgb(253, 224, 71));
        c.drawPath(roof, pRoof);

        // Three classical columns
        Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
        white.setColor(Color.WHITE);
        float colW = s * 0.085f;
        float[] xs = {s * 0.27f, s * 0.457f, s * 0.645f};
        for (float x : xs) {
            c.drawRoundRect(new RectF(x, s * 0.42f, x + colW, s * 0.69f), s * 0.02f, s * 0.02f, white);
        }

        // Base plinth
        c.drawRoundRect(new RectF(s * 0.20f, s * 0.71f, s * 0.80f, s * 0.78f), s * 0.025f, s * 0.025f, white);
    }

    /**
     * Volatility VIX (공포지수) — Sharp glowing ECG / volatility spike.
     */
    private static void drawVixPulse(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(185, 28, 28), Color.rgb(69, 10, 10), Color.rgb(252, 165, 165));

        Path pulse = new Path();
        pulse.moveTo(s * 0.16f, s * 0.54f);
        pulse.lineTo(s * 0.31f, s * 0.54f);
        pulse.lineTo(s * 0.40f, s * 0.26f);
        pulse.lineTo(s * 0.53f, s * 0.76f);
        pulse.lineTo(s * 0.65f, s * 0.42f);
        pulse.lineTo(s * 0.73f, s * 0.54f);
        pulse.lineTo(s * 0.84f, s * 0.54f);

        // Glow + crisp line
        Paint glow = strokePaint(Color.argb(120, 254, 240, 138), Math.max(3f, s * 0.11f));
        c.drawPath(pulse, glow);
        Paint core = strokePaint(Color.rgb(254, 249, 195), Math.max(1.8f, s * 0.065f));
        c.drawPath(pulse, core);
    }

    /**
     * Semiconductor Index (필라델피아 반도체) — Microchip die with glowing pins.
     */
    private static void drawSemiChip(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(67, 56, 202), Color.rgb(24, 21, 68), Color.rgb(165, 180, 252));

        Paint pin = strokePaint(Color.rgb(94, 234, 212), Math.max(1.4f, s * 0.048f));
        float[] pos = {s * 0.36f, s * 0.50f, s * 0.64f};
        for (float p : pos) {
            c.drawLine(p, s * 0.18f, p, s * 0.29f, pin);
            c.drawLine(p, s * 0.71f, p, s * 0.82f, pin);
            c.drawLine(s * 0.18f, p, s * 0.29f, p, pin);
            c.drawLine(s * 0.71f, p, s * 0.82f, p, pin);
        }

        Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        body.setColor(Color.rgb(15, 23, 42));
        c.drawRoundRect(new RectF(s * 0.29f, s * 0.29f, s * 0.71f, s * 0.71f), s * 0.07f, s * 0.07f, body);

        Paint border = strokePaint(Color.WHITE, Math.max(1.4f, s * 0.042f));
        c.drawRoundRect(new RectF(s * 0.29f, s * 0.29f, s * 0.71f, s * 0.71f), s * 0.07f, s * 0.07f, border);

        Paint die = new Paint(Paint.ANTI_ALIAS_FLAG);
        die.setColor(Color.rgb(56, 189, 248));
        c.drawRoundRect(new RectF(s * 0.40f, s * 0.40f, s * 0.60f, s * 0.60f), s * 0.04f, s * 0.04f, die);
    }

    /**
     * Major Equity Index (S&P 500, NASDAQ, KOSPI, DOW) — 3 ascending bars + crisp trend arrow.
     */
    private static void drawIndexChart(Canvas c, float s, Instrument inst) {
        String sym = inst.yahooSymbol == null ? "" : inst.yahooSymbol.toUpperCase(Locale.US);
        boolean korea = sym.equals("^KS11") || sym.equals("^KQ11");
        boolean nasdaq = sym.equals("^IXIC") || sym.equals("NQ=F");
        if (korea) {
            drawMedallion(c, s, Color.rgb(190, 18, 60), Color.rgb(56, 16, 48), Color.rgb(253, 164, 175));
        } else if (nasdaq) {
            drawMedallion(c, s, Color.rgb(8, 145, 178), Color.rgb(12, 46, 68), Color.rgb(103, 232, 249));
        } else {
            drawMedallion(c, s, Color.rgb(2, 132, 199), Color.rgb(12, 42, 86), Color.rgb(125, 211, 252));
        }

        Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        bar.setColor(Color.argb(235, 255, 255, 255));
        float bw = s * 0.12f;
        float rad = s * 0.03f;
        c.drawRoundRect(new RectF(s * 0.23f, s * 0.56f, s * 0.23f + bw, s * 0.76f), rad, rad, bar);
        c.drawRoundRect(new RectF(s * 0.44f, s * 0.45f, s * 0.44f + bw, s * 0.76f), rad, rad, bar);
        bar.setColor(korea ? Color.rgb(96, 165, 250) : Color.rgb(94, 234, 212));
        c.drawRoundRect(new RectF(s * 0.65f, s * 0.34f, s * 0.65f + bw, s * 0.76f), rad, rad, bar);

        // Crisp upward trend arrow over bars
        Paint trend = strokePaint(Color.rgb(254, 240, 138), Math.max(1.5f, s * 0.052f));
        c.drawLine(s * 0.24f, s * 0.44f, s * 0.72f, s * 0.24f, trend);
        drawArrowHead(c, s * 0.73f, s * 0.24f, -22f, s * 0.10f, Color.rgb(254, 240, 138));
    }

    /**
     * Bitcoin Coin — Vivid #F7931A coin + recessed ring + tilted bold ₿.
     */
    private static void drawBitcoin(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(251, 166, 44), Color.rgb(217, 119, 6), Color.rgb(254, 240, 138));
        Paint innerRing = strokePaint(Color.argb(90, 255, 255, 255), Math.max(1f, s * 0.026f));
        c.drawCircle(s * 0.5f, s * 0.5f, s * 0.37f, innerRing);

        c.save();
        c.rotate(12f, s * 0.5f, s * 0.5f);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.WHITE);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(s * 0.54f);
        text.setShadowLayer(2f, 0f, 1f, Color.argb(110, 0, 0, 0));
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText("₿", s * 0.50f, s * 0.50f - (fm.ascent + fm.descent) / 2f, text);
        c.restore();
    }

    /**
     * Ethereum Octahedron Diamond — Iconic two-tone faceted crystal.
     */
    private static void drawEthereum(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(99, 102, 241), Color.rgb(30, 27, 75), Color.rgb(199, 210, 254));

        // Upper left bright facet
        Path ul = new Path();
        ul.moveTo(s * 0.50f, s * 0.17f);
        ul.lineTo(s * 0.28f, s * 0.52f);
        ul.lineTo(s * 0.50f, s * 0.62f);
        ul.close();
        Paint pUl = new Paint(Paint.ANTI_ALIAS_FLAG);
        pUl.setColor(Color.rgb(238, 242, 255));
        c.drawPath(ul, pUl);

        // Upper right shaded facet
        Path ur = new Path();
        ur.moveTo(s * 0.50f, s * 0.17f);
        ur.lineTo(s * 0.72f, s * 0.52f);
        ur.lineTo(s * 0.50f, s * 0.62f);
        ur.close();
        Paint pUr = new Paint(Paint.ANTI_ALIAS_FLAG);
        pUr.setColor(Color.rgb(199, 210, 254));
        c.drawPath(ur, pUr);

        // Lower diamond
        Path bot = new Path();
        bot.moveTo(s * 0.28f, s * 0.57f);
        bot.lineTo(s * 0.50f, s * 0.67f);
        bot.lineTo(s * 0.72f, s * 0.57f);
        bot.lineTo(s * 0.50f, s * 0.84f);
        bot.close();
        Paint pBot = new Paint(Paint.ANTI_ALIAS_FLAG);
        pBot.setColor(Color.WHITE);
        c.drawPath(bot, pBot);
    }

    /**
     * Solana — 3 iconic slanted neon gradient bars.
     */
    private static void drawSolana(Canvas c, float s) {
        drawMedallion(c, s, Color.rgb(30, 27, 56), Color.rgb(10, 10, 22), Color.rgb(192, 132, 252));

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(s * 0.22f, s * 0.25f, s * 0.78f, s * 0.75f,
                Color.rgb(153, 69, 255), Color.rgb(20, 241, 149), Shader.TileMode.CLAMP));

        drawSlantedBar(c, s * 0.26f, s * 0.30f, s * 0.50f, s * 0.10f, s * 0.06f, p);
        drawSlantedBar(c, s * 0.24f, s * 0.45f, s * 0.50f, s * 0.10f, -s * 0.06f, p);
        drawSlantedBar(c, s * 0.26f, s * 0.60f, s * 0.50f, s * 0.10f, s * 0.06f, p);
    }

    private static void drawSlantedBar(Canvas c, float x, float y, float w, float h, float skew, Paint p) {
        Path path = new Path();
        path.moveTo(x + Math.max(0, skew), y);
        path.lineTo(x + w + Math.max(0, skew), y);
        path.lineTo(x + w + Math.max(0, -skew), y + h);
        path.lineTo(x + Math.max(0, -skew), y + h);
        path.close();
        c.drawPath(path, p);
    }

    private static void drawGenericBadge(Canvas c, float s, Instrument inst) {
        int base = inst == null ? Color.rgb(100, 116, 139) : inst.badgeColor;
        drawMedallion(c, s, base, darken(base, 0.45f), lighten(base, 0.45f));
        String glyph = (inst == null || inst.badgeGlyph == null || inst.badgeGlyph.isEmpty())
                ? "?" : inst.badgeGlyph;
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(Color.WHITE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setTextAlign(Paint.Align.CENTER);
        float ratio = glyph.length() == 1 ? 0.48f : glyph.length() == 2 ? 0.38f : 0.30f;
        t.setTextSize(s * ratio);
        Paint.FontMetrics fm = t.getFontMetrics();
        c.drawText(glyph, s * 0.5f, s * 0.5f - (fm.ascent + fm.descent) / 2f, t);
    }

    private static void drawArrowHead(Canvas c, float tipX, float tipY, float angleDeg, float len, int color) {
        double rad = Math.toRadians(angleDeg);
        double a1 = rad + Math.toRadians(145);
        double a2 = rad - Math.toRadians(145);
        Path head = new Path();
        head.moveTo(tipX, tipY);
        head.lineTo((float) (tipX + Math.cos(a1) * len), (float) (tipY + Math.sin(a1) * len));
        head.lineTo((float) (tipX + Math.cos(a2) * len), (float) (tipY + Math.sin(a2) * len));
        head.close();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        c.drawPath(head, p);
    }

    private static void drawSparkle(Canvas c, float cx, float cy, float r, int color) {
        Path star = new Path();
        star.moveTo(cx, cy - r);
        star.quadTo(cx, cy, cx + r, cy);
        star.quadTo(cx, cy, cx, cy + r);
        star.quadTo(cx, cy, cx - r, cy);
        star.quadTo(cx, cy, cx, cy - r);
        star.close();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        c.drawPath(star, p);
    }

    private static Paint strokePaint(int color, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(color);
        return p;
    }

    private static int lighten(int color, float amount) {
        int r = Math.min(255, Math.round(Color.red(color) + (255 - Color.red(color)) * amount));
        int g = Math.min(255, Math.round(Color.green(color) + (255 - Color.green(color)) * amount));
        int b = Math.min(255, Math.round(Color.blue(color) + (255 - Color.blue(color)) * amount));
        return Color.rgb(r, g, b);
    }

    private static int darken(int color, float amount) {
        int r = Math.max(0, Math.round(Color.red(color) * (1f - amount)));
        int g = Math.max(0, Math.round(Color.green(color) * (1f - amount)));
        int b = Math.max(0, Math.round(Color.blue(color) * (1f - amount)));
        return Color.rgb(r, g, b);
    }
}
