package app.telemetry.market.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import androidx.appcompat.content.res.AppCompatResources;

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

import app.telemetry.market.R;
import app.telemetry.market.quote.Instrument;
import app.telemetry.market.quote.InstrumentCatalog;

/**
 * Multi-tier icon & logo cache:
 * - Equities: real company logos via FMP CDN
 * - Crypto (*-USD): real coin icons via cryptocurrency-icons CDN
 * - FX, Country Indices, Sovereign Yields, DXY: real country flags via FlagCDN (ISO-derived, no hardcoding)
 * - Metals (Copper/Gold/Silver/Platinum): crisp bold periodic-table element tiles (Cu, Au, Ag, Pt)
 * - Energy & VIX: bold full-bleed Android Vector Drawables
 */
public final class LogoCache {
    private static final long DISK_TTL_MS = 7L * 24 * 3600 * 1000L;
    private static final long MISS_TTL_MS = 15L * 60 * 1000L;
    private static final int MAX_MEMORY_KB = 6 * 1024; // 6 MB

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
        int size = Math.max(48, Math.min(256, sizePx));
        String canonical = InstrumentCatalog.resolveSymbol(symbol);
        if (canonical == null) canonical = symbol == null ? "?" : symbol.trim().toUpperCase(Locale.US);

        String cacheKey = canonical + "@" + size;
        Bitmap cached = MEM.get(cacheKey);
        if (cached != null && !cached.isRecycled()) return cached;

        Instrument inst = InstrumentCatalog.of(canonical);
        String remoteUrl = remoteIconUrl(canonical, inst);

        if (remoteUrl == null) {
            Bitmap local = renderLocalIndicator(ctx, inst, size);
            MEM.put(cacheKey, local);
            return local;
        }

        File dir = new File(ctx.getApplicationContext().getCacheDir(), "logos_v3");
        if (!dir.exists()) dir.mkdirs();
        File file = new File(dir, safeFileName(canonical) + ".png");

        Bitmap raw = null;
        boolean diskExists = file.exists();
        boolean diskFresh = diskExists && (System.currentTimeMillis() - file.lastModified() < DISK_TTL_MS);
        if (diskFresh || (diskExists && !network)) {
            raw = BitmapFactory.decodeFile(file.getAbsolutePath());
        }
        if (raw == null && network && !isRecentlyMissed(canonical)) {
            raw = download(canonical, remoteUrl, file);
        }
        if (raw == null && diskExists) {
            raw = BitmapFactory.decodeFile(file.getAbsolutePath());
        }

        if (raw != null) {
            Bitmap out = circle(raw, size);
            if (raw != out) raw.recycle();
            MEM.put(cacheKey, out);
            return out;
        }

        // Never cache fallback placeholders in MEM: otherwise Phase 1 (network=false)
        // poisons MEM and prevents Phase 3 (network=true) from downloading real logos.
        return inst.isIndicator()
                ? renderLocalIndicator(ctx, inst, size)
                : letter(canonical, size);
    }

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

    /**
     * Resolves a dynamic CDN icon URL for equities, crypto, FX, country indices, and sovereign yields.
     * Returns null for commodities & VIX which render crisp local periodic-table / vector marks.
     */
    static String remoteIconUrl(String canonical, Instrument inst) {
        if (canonical == null || canonical.isEmpty()) return null;

        // Crypto (*-USD): official coin PNG
        if (inst.assetClass == Instrument.AssetClass.CRYPTO && canonical.endsWith("-USD") && canonical.length() > 4) {
            String coin = canonical.substring(0, canonical.length() - 4).toLowerCase(Locale.US);
            return "https://cdn.jsdelivr.net/gh/spothq/cryptocurrency-icons@master/128/color/" + coin + ".png";
        }

        // FX pairs, sovereign yields, country indices, DXY: real country flag PNG via FlagCDN
        String cc = countryCodeFor(canonical, inst);
        if (cc != null) {
            return "https://flagcdn.com/w160/" + cc + ".png";
        }

        // Individual equities (US & global, e.g. NVDA, GOOGL, BRK-B, 005930.KS): company logo PNG
        if (!inst.isIndicator() && !canonical.contains("=") && !canonical.startsWith("^")) {
            try {
                return "https://financialmodelingprep.com/image-stock/"
                        + URLEncoder.encode(canonical, StandardCharsets.UTF_8.name()) + ".png";
            } catch (Exception e) {
                return "https://financialmodelingprep.com/image-stock/" + canonical + ".png";
            }
        }
        return null;
    }

    /**
     * Derives ISO 3166-1 alpha-2 country code from FX currency symbols, regional indices, and US yields/DXY.
     */
    static String countryCodeFor(String canonical, Instrument inst) {
        String s = canonical.toUpperCase(Locale.US);

        // FX pairs: e.g. KRW=X -> kr, JPY=X -> jp, EURUSD=X -> eu, GBPUSD=X -> gb
        if (s.endsWith("=X")) {
            String root = s.substring(0, s.length() - 2);
            if (root.length() >= 3) {
                String iso3 = root.substring(0, 3);
                if (iso3.matches("[A-Z]{3}")) {
                    return iso3.substring(0, 2).toLowerCase(Locale.US);
                }
            }
        }

        // Regional indices
        if (s.equals("^KS11") || s.equals("^KQ11")) return "kr";
        if (s.equals("^N225")) return "jp";
        // US macro indices, DXY, Treasury yields, and US index futures
        if (s.equals("DX-Y.NYB") || s.equals("^GSPC") || s.equals("^IXIC") || s.equals("^DJI")
                || s.equals("^SOX") || s.equals("ES=F") || s.equals("NQ=F")
                || inst.assetClass == Instrument.AssetClass.YIELD) {
            return "us";
        }
        return null;
    }

    private static Bitmap renderLocalIndicator(Context ctx, Instrument inst, int size) {
        String s = inst == null || inst.yahooSymbol == null ? "" : inst.yahooSymbol.toUpperCase(Locale.US);

        // Metals & agricultural commodities: bold periodic-table / short mark (TradingView style)
        if ("HG=F".equals(s)) return elementCircle("Cu", Color.rgb(201, 104, 50), size);
        if ("GC=F".equals(s)) return elementCircle("Au", Color.rgb(207, 160, 28), size);
        if ("SI=F".equals(s)) return elementCircle("Ag", Color.rgb(130, 146, 162), size);
        if ("PL=F".equals(s)) return elementCircle("Pt", Color.rgb(92, 108, 124), size);
        if ("PA=F".equals(s)) return elementCircle("Pd", Color.rgb(84, 94, 108), size);

        // Oil, Natural Gas, VIX, and offline fallbacks: bold full-bleed Android Vector Drawables
        int resId = vectorResFor(inst);
        int bgColor = solidColorFor(inst);
        return renderVectorIcon(ctx, resId, bgColor, size);
    }

    private static Bitmap elementCircle(String element, int bgColor, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float r = size / 2f;

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(bgColor);
        c.drawCircle(r, r, r - 1f, bg);

        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(Color.argb(95, 255, 255, 255));
        ring.setStrokeWidth(Math.max(1.4f, size * 0.036f));
        c.drawCircle(r, r, r - ring.getStrokeWidth(), ring);

        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(Color.WHITE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setTextAlign(Paint.Align.CENTER);
        t.setTextSize(size * 0.52f);
        t.setShadowLayer(1.5f, 0f, 1f, Color.argb(95, 0, 0, 0));
        Paint.FontMetrics fm = t.getFontMetrics();
        float cy = r - (fm.ascent + fm.descent) / 2f;
        c.drawText(element, r, cy, t);
        return out;
    }

    private static int vectorResFor(Instrument inst) {
        if (inst == null) return R.drawable.ic_ind_index;
        String s = inst.yahooSymbol == null ? "" : inst.yahooSymbol.toUpperCase(Locale.US);
        if (inst.assetClass == Instrument.AssetClass.FX) return R.drawable.ic_ind_fx;
        if (inst.assetClass == Instrument.AssetClass.YIELD) return R.drawable.ic_ind_yield;
        if (inst.assetClass == Instrument.AssetClass.CRYPTO) return R.drawable.ic_ind_crypto;
        if ("DX-Y.NYB".equals(s)) return R.drawable.ic_ind_dollar;
        if ("^VIX".equals(s)) return R.drawable.ic_ind_vix;
        if ("CL=F".equals(s) || "BZ=F".equals(s)) return R.drawable.ic_ind_oil;
        if ("NG=F".equals(s)) return R.drawable.ic_ind_gas;
        if (inst.assetClass == Instrument.AssetClass.COMMODITY) return R.drawable.ic_ind_metal;
        return R.drawable.ic_ind_index;
    }

    private static int solidColorFor(Instrument inst) {
        if (inst == null) return Color.rgb(66, 78, 92);
        String s = inst.yahooSymbol == null ? "" : inst.yahooSymbol.toUpperCase(Locale.US);
        if ("CL=F".equals(s) || "BZ=F".equals(s)) return Color.rgb(34, 42, 52);
        if ("NG=F".equals(s)) return Color.rgb(14, 132, 199);
        if ("^VIX".equals(s)) return Color.rgb(185, 38, 46);
        switch (inst.assetClass) {
            case FX: return Color.rgb(37, 90, 168);
            case YIELD: return Color.rgb(92, 68, 152);
            case COMMODITY: return Color.rgb(168, 108, 44);
            case CRYPTO: return Color.rgb(214, 132, 24);
            default: return Color.rgb(42, 92, 132);
        }
    }

    private static Bitmap renderVectorIcon(Context ctx, int resId, int bgColor, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float r = size / 2f;

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(bgColor);
        c.drawCircle(r, r, r - 1f, bg);

        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(Color.argb(90, 255, 255, 255));
        ring.setStrokeWidth(Math.max(1.4f, size * 0.035f));
        c.drawCircle(r, r, r - ring.getStrokeWidth(), ring);

        Drawable d = AppCompatResources.getDrawable(ctx.getApplicationContext(), resId);
        if (d != null) {
            Drawable copy = d.mutate();
            int pad = Math.round(size * 0.11f);
            copy.setBounds(pad, pad, size - pad, size - pad);
            copy.draw(c);
        }
        return out;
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

    private static Bitmap download(String canonical, String urlStr, File dest) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(4500);
            conn.setReadTimeout(4500);
            conn.setRequestProperty("User-Agent", "MarketTelemetry/2.2");
            int code = conn.getResponseCode();
            if (code == 404 || code == 410) {
                NEGATIVE_CACHE.put(canonical, System.currentTimeMillis());
                return null;
            }
            if (code != 200) return null;
            try (InputStream in = conn.getInputStream()) {
                Bitmap bmp = BitmapFactory.decodeStream(in);
                if (bmp == null) return null;
                try (FileOutputStream out = new FileOutputStream(dest)) {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                NEGATIVE_CACHE.remove(canonical);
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
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float scale = Math.max(size / (float) Math.max(1, src.getWidth()), size / (float) Math.max(1, src.getHeight()));
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate((size - src.getWidth() * scale) / 2f, (size - src.getHeight() * scale) / 2f);
        BitmapShader shader = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(m);
        p.setShader(shader);
        c.drawCircle(size / 2f, size / 2f, size / 2f - 1f, p);
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(Color.argb(85, 255, 255, 255));
        ring.setStrokeWidth(Math.max(1.4f, size * 0.032f));
        c.drawCircle(size / 2f, size / 2f, size / 2f - ring.getStrokeWidth(), ring);
        return out;
    }

    private static Bitmap letter(String symbol, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float r = size / 2f;
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(tint(symbol));
        c.drawCircle(r, r, r - 1f, bg);

        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(Color.WHITE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setTextAlign(Paint.Align.CENTER);
        t.setTextSize(size * 0.48f);
        String mark = symbol.startsWith("^") && symbol.length() > 1
                ? symbol.substring(1, 2)
                : (symbol.isEmpty() ? "?" : symbol.substring(0, 1));
        Paint.FontMetrics fm = t.getFontMetrics();
        float cy = r - (fm.ascent + fm.descent) / 2f;
        c.drawText(mark, r, cy, t);
        return out;
    }

    private static int tint(String symbol) {
        switch (symbol) {
            case "GOOGL":
            case "GOOG":
                return Color.rgb(66, 133, 244);
            case "META":
                return Color.rgb(6, 104, 225);
            case "AMZN":
                return Color.rgb(218, 132, 18);
            case "UNH":
                return Color.rgb(24, 58, 128);
            case "AAPL":
                return Color.rgb(122, 130, 138);
            case "MSFT":
                return Color.rgb(16, 134, 198);
            case "NVDA":
                return Color.rgb(98, 156, 22);
            case "TSLA":
                return Color.rgb(196, 42, 46);
            case "NFLX":
                return Color.rgb(196, 24, 32);
            default:
                return Color.rgb(86, 98, 112);
        }
    }
}
