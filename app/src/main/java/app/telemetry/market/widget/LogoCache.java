package app.telemetry.market.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import app.telemetry.market.quote.Instrument;
import app.telemetry.market.quote.InstrumentCatalog;

/**
 * Multi-tier logo & indicator icon cache:
 * 1. In-memory LruCache (fast, zero disk I/O on repeated previews/renders)
 * 2. Bespoke offline metallic/vector badges for commodities (Copper, Gold, Oil), FX, Yields, Indices, Crypto
 * 3. Sanitized disk cache + negative 404 cache for equities downloaded in parallel
 */
public final class LogoCache {
    private static final long DISK_TTL_MS = 7L * 24 * 3600 * 1000L;
    private static final long MISS_TTL_MS = 6L * 3600 * 1000L;
    private static final int MAX_MEMORY_KB = 4 * 1024; // 4 MB

    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>(MAX_MEMORY_KB) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    private static final ConcurrentHashMap<String, Long> NEGATIVE_CACHE = new ConcurrentHashMap<>();

    private static final ExecutorService LOGO_POOL = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "logo-fetch");
        t.setDaemon(true);
        return t;
    });

    private LogoCache() {}

    public static Bitmap get(Context ctx, String symbol, int sizePx) {
        return get(ctx, symbol, sizePx, true);
    }

    public static Bitmap get(Context ctx, String symbol, int sizePx, boolean network) {
        int size = Math.max(24, Math.min(256, sizePx));
        String canonical = InstrumentCatalog.resolveSymbol(symbol);
        if (canonical == null) canonical = symbol == null ? "?" : symbol.trim().toUpperCase(Locale.US);

        String cacheKey = canonical + "@" + size;
        Bitmap cached = MEM.get(cacheKey);
        if (cached != null && !cached.isRecycled()) return cached;

        Instrument inst = InstrumentCatalog.of(canonical);

        // Commodities, FX, Yields, Indices, Crypto, and non-US equities get crisp bespoke badges immediately
        // without wasting HTTP round-trips against a US-equity logo host.
        if (inst.isIndicator() || canonical.contains(".") || canonical.contains("=") || canonical.startsWith("^")) {
            Bitmap badge = indicatorBadge(inst, size);
            MEM.put(cacheKey, badge);
            return badge;
        }

        File dir = new File(ctx.getApplicationContext().getCacheDir(), "logos");
        if (!dir.exists()) dir.mkdirs();
        File file = new File(dir, safeFileName(canonical) + ".png");

        Bitmap raw = null;
        if (file.exists() && System.currentTimeMillis() - file.lastModified() < DISK_TTL_MS) {
            raw = BitmapFactory.decodeFile(file.getAbsolutePath());
        }
        if (raw == null && network && !isRecentlyMissed(canonical)) {
            raw = download(canonical, file);
            if (raw == null) {
                NEGATIVE_CACHE.put(canonical, System.currentTimeMillis());
            }
        }

        Bitmap out = raw != null ? circle(raw, size) : letter(canonical, size);
        if (raw != null && raw != out) raw.recycle();
        MEM.put(cacheKey, out);
        return out;
    }

    /**
     * Fetches logos for multiple symbols in parallel and returns a symbol -> Bitmap map.
     */
    public static Map<String, Bitmap> prefetch(Context ctx, Collection<String> symbols, int sizePx, boolean network) {
        Map<String, Bitmap> result = new LinkedHashMap<>();
        if (ctx == null || symbols == null || symbols.isEmpty()) return result;

        Set<String> unique = new LinkedHashSet<>();
        for (String s : symbols) {
            if (s != null && !s.trim().isEmpty()) unique.add(s);
        }
        if (!network || unique.size() <= 1) {
            for (String s : unique) {
                result.put(s, get(ctx, s, sizePx, network));
            }
            return result;
        }

        List<String> ordered = new ArrayList<>(unique);
        List<Callable<Bitmap>> tasks = new ArrayList<>(ordered.size());
        for (String s : ordered) {
            tasks.add(() -> get(ctx, s, sizePx, true));
        }
        try {
            List<Future<Bitmap>> futures = LOGO_POOL.invokeAll(tasks, 8, TimeUnit.SECONDS);
            for (int i = 0; i < ordered.size(); i++) {
                String sym = ordered.get(i);
                Bitmap b = null;
                try {
                    Future<Bitmap> f = futures.get(i);
                    if (f.isDone() && !f.isCancelled()) b = f.get();
                } catch (Exception ignored) {
                }
                result.put(sym, b != null ? b : get(ctx, sym, sizePx, false));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            for (String s : ordered) result.put(s, get(ctx, s, sizePx, false));
        }
        return result;
    }

    private static boolean isRecentlyMissed(String canonical) {
        Long ts = NEGATIVE_CACHE.get(canonical);
        if (ts == null) return false;
        if (System.currentTimeMillis() - ts < MISS_TTL_MS) return true;
        NEGATIVE_CACHE.remove(canonical);
        return false;
    }

    private static String safeFileName(String symbol) {
        StringBuilder sb = new StringBuilder(symbol.length() + 8);
        for (int i = 0; i < symbol.length(); i++) {
            char ch = symbol.charAt(i);
            if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '-') {
                sb.append(ch);
            } else {
                sb.append('_').append(Integer.toHexString(ch));
            }
        }
        return sb.toString();
    }

    private static Bitmap download(String symbol, File dest) {
        HttpURLConnection conn = null;
        try {
            String enc = URLEncoder.encode(symbol, StandardCharsets.UTF_8.name());
            URL url = new URL("https://financialmodelingprep.com/image-stock/" + enc + ".png");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(4500);
            conn.setReadTimeout(4500);
            conn.setRequestProperty("User-Agent", "MarketTelemetry/2.1");
            if (conn.getResponseCode() != 200) return null;
            try (InputStream in = conn.getInputStream()) {
                Bitmap bmp = BitmapFactory.decodeStream(in);
                if (bmp == null) return null;
                try (FileOutputStream out = new FileOutputStream(dest)) {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                return bmp;
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static Bitmap circle(Bitmap src, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float scale = Math.max(size / (float) Math.max(1, src.getWidth()), size / (float) Math.max(1, src.getHeight()));
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate((size - src.getWidth() * scale) / 2f, (size - src.getHeight() * scale) / 2f);
        BitmapShader shader = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(m);
        p.setShader(shader);
        c.drawCircle(size / 2f, size / 2f, size / 2f - 1f, p);
        drawRing(c, size, Color.argb(42, 255, 255, 255));
        return out;
    }

    /**
     * Draws a crisp circular metallic/tinted badge for commodities, FX, yields, indices, and crypto.
     */
    private static Bitmap indicatorBadge(Instrument inst, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float r = size / 2f;
        int base = inst.badgeColor;
        int topColor = lighten(base, 0.22f);
        int bottomColor = darken(base, 0.20f);

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, size, size, topColor, bottomColor, Shader.TileMode.CLAMP));
        c.drawCircle(r, r, r - 1f, bg);

        // Subtle upper gloss sheen
        Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
        gloss.setShader(new LinearGradient(
                0, 0, 0, r * 1.15f,
                Color.argb(64, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                Shader.TileMode.CLAMP));
        c.drawCircle(r, r, r - 1.5f, gloss);

        drawRing(c, size, Color.argb(90, 255, 255, 255));

        String glyph = (inst.badgeGlyph == null || inst.badgeGlyph.isEmpty())
                ? inst.displayLabel.substring(0, 1)
                : inst.badgeGlyph;
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(Color.WHITE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setTextAlign(Paint.Align.CENTER);
        float ratio = glyph.length() == 1 ? 0.50f : glyph.length() == 2 ? 0.40f : 0.31f;
        t.setTextSize(size * ratio);
        t.setShadowLayer(1.5f, 0f, 1f, Color.argb(90, 0, 0, 0));

        Paint.FontMetrics fm = t.getFontMetrics();
        float cy = r - (fm.ascent + fm.descent) / 2f;
        c.drawText(glyph, r, cy, t);
        return out;
    }

    private static Bitmap letter(String symbol, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float r = size / 2f;
        int base = tint(symbol);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, size, size, lighten(base, 0.16f), darken(base, 0.16f), Shader.TileMode.CLAMP));
        c.drawCircle(r, r, r - 1f, bg);
        drawRing(c, size, Color.argb(46, 255, 255, 255));

        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(Color.WHITE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setTextAlign(Paint.Align.CENTER);
        t.setTextSize(size * 0.46f);
        String mark = symbol.startsWith("^") && symbol.length() > 1
                ? symbol.substring(1, 2)
                : (symbol.isEmpty() ? "?" : symbol.substring(0, 1));
        Paint.FontMetrics fm = t.getFontMetrics();
        float cy = r - (fm.ascent + fm.descent) / 2f;
        c.drawText(mark, r, cy, t);
        return out;
    }

    private static void drawRing(Canvas c, int size, int color) {
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(color);
        ring.setStrokeWidth(Math.max(1.2f, size * 0.03f));
        c.drawCircle(size / 2f, size / 2f, size / 2f - ring.getStrokeWidth(), ring);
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

    private static int tint(String symbol) {
        switch (symbol) {
            case "GOOGL":
            case "GOOG":
                return Color.rgb(66, 133, 244);
            case "META":
                return Color.rgb(6, 104, 225);
            case "AMZN":
                return Color.rgb(255, 153, 0);
            case "UNH":
                return Color.rgb(0, 38, 119);
            case "AAPL":
                return Color.rgb(142, 150, 156);
            case "MSFT":
                return Color.rgb(0, 164, 239);
            case "NVDA":
                return Color.rgb(118, 185, 0);
            case "TSLA":
                return Color.rgb(232, 33, 39);
            case "NFLX":
                return Color.rgb(229, 9, 20);
            default:
                return Color.rgb(100, 116, 139);
        }
    }
}
