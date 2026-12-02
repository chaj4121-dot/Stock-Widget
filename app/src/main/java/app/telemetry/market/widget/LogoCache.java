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
 * - Equities: real company logos via FMP CDN (cached in LruCache + disk)
 * - Crypto (*-USD): real coin icons via cryptocurrency-icons CDN (cached in LruCache + disk)
 * - Commodities, FX, Yields, Indices: standard Android Vector Drawables (res/drawable/ic_ind_*.xml)
 *   rendered on clean, flat matte circles without hardcoded Canvas clip-art.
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

        // Non-crypto indicators (commodities, FX, yields, indices) use clean Android Vector Drawables.
        boolean isCrypto = inst.assetClass == Instrument.AssetClass.CRYPTO && canonical.endsWith("-USD");
        if (!isCrypto && (inst.isIndicator() || canonical.contains(".") || canonical.contains("=") || canonical.startsWith("^"))) {
            Bitmap badge = renderVectorIcon(ctx, inst, size);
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
            String url = isCrypto ? cryptoIconUrl(canonical) : equityIconUrl(canonical);
            raw = download(url, file);
            if (raw == null) {
                NEGATIVE_CACHE.put(canonical, System.currentTimeMillis());
            }
        }

        Bitmap out;
        if (raw != null) {
            out = circle(raw, size);
            if (raw != out) raw.recycle();
        } else if (isCrypto) {
            out = renderVectorIcon(ctx, inst, size);
        } else {
            out = letter(canonical, size);
        }
        MEM.put(cacheKey, out);
        return out;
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

    private static String equityIconUrl(String symbol) {
        try {
            return "https://financialmodelingprep.com/image-stock/"
                    + URLEncoder.encode(symbol, StandardCharsets.UTF_8.name()) + ".png";
        } catch (Exception e) {
            return "https://financialmodelingprep.com/image-stock/" + symbol + ".png";
        }
    }

    private static String cryptoIconUrl(String canonical) {
        String coin = canonical.substring(0, canonical.length() - 4).toLowerCase(Locale.US);
        return "https://cdn.jsdelivr.net/gh/spothq/cryptocurrency-icons@master/128/color/" + coin + ".png";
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
        if (inst.assetClass == Instrument.AssetClass.COMMODITY && !"ES=F".equals(s) && !"NQ=F".equals(s)) {
            return R.drawable.ic_ind_metal;
        }
        return R.drawable.ic_ind_index;
    }

    private static int matteColorFor(Instrument inst) {
        if (inst == null) return Color.rgb(66, 78, 92);
        String s = inst.yahooSymbol == null ? "" : inst.yahooSymbol.toUpperCase(Locale.US);
        if ("HG=F".equals(s)) return Color.rgb(168, 93, 56);      // matte copper terracotta
        if ("GC=F".equals(s)) return Color.rgb(166, 137, 54);     // matte warm gold
        if ("SI=F".equals(s)) return Color.rgb(112, 125, 139);    // matte silver slate
        if ("CL=F".equals(s) || "BZ=F".equals(s)) return Color.rgb(44, 54, 66); // matte crude charcoal
        if ("NG=F".equals(s)) return Color.rgb(42, 108, 148);     // matte gas blue
        if ("DX-Y.NYB".equals(s)) return Color.rgb(38, 86, 78);   // matte dollar green-slate
        if ("^VIX".equals(s)) return Color.rgb(122, 52, 58);      // matte muted crimson
        switch (inst.assetClass) {
            case FX:
                return Color.rgb(45, 76, 118);                    // matte FX navy
            case YIELD:
                return Color.rgb(78, 62, 114);                    // matte treasury plum
            case COMMODITY:
                return Color.rgb(142, 94, 54);
            case CRYPTO:
                return Color.rgb(186, 118, 36);
            case INDEX:
            default:
                return Color.rgb(46, 80, 106);                    // matte steel blue
        }
    }

    /**
     * Renders a crisp flat Android Vector Drawable centered on a calm matte circle.
     */
    private static Bitmap renderVectorIcon(Context ctx, Instrument inst, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float r = size / 2f;

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(matteColorFor(inst));
        c.drawCircle(r, r, r - 1f, bg);

        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(Color.argb(45, 255, 255, 255));
        ring.setStrokeWidth(Math.max(1f, size * 0.028f));
        c.drawCircle(r, r, r - ring.getStrokeWidth(), ring);

        Drawable d = AppCompatResources.getDrawable(ctx.getApplicationContext(), vectorResFor(inst));
        if (d != null) {
            Drawable copy = d.mutate();
            int pad = Math.round(size * 0.19f);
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

    private static Bitmap download(String urlStr, File dest) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(4500);
            conn.setReadTimeout(4500);
            conn.setRequestProperty("User-Agent", "MarketTelemetry/2.2");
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
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(Color.argb(38, 255, 255, 255));
        ring.setStrokeWidth(Math.max(1f, size * 0.025f));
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
        t.setTextSize(size * 0.45f);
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
