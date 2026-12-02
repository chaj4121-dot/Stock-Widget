package app.telemetry.market.quote;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Persistent + in-memory quote cache keyed by (canonical symbol, sparkRange).
 * Saving quotes for one widget/group/range merges into the cache without wiping others.
 */
public final class QuoteCache {
    private static final int MAX_ENTRIES = 96;
    private static final long MAX_AGE_MS = 7L * 24 * 3600 * 1000L;

    private static final Object LOCK = new Object();
    private static Map<String, Quote> memoryCache;

    private QuoteCache() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences("telemetry_quotes", Context.MODE_PRIVATE);
    }

    public static void save(Context ctx, List<Quote> quotes) {
        if (ctx == null || quotes == null || quotes.isEmpty()) return;
        synchronized (LOCK) {
            Map<String, Quote> store = new LinkedHashMap<>(loadMapLocked(ctx));
            long now = System.currentTimeMillis();
            boolean changed = false;
            for (Quote q : quotes) {
                if (q == null || !q.isValid()) continue;
                String key = cacheKey(q.symbol, q.sparkRange);
                if (key.isEmpty()) continue;
                store.put(key, q);
                changed = true;
            }
            if (!changed) return;

            List<Map.Entry<String, Quote>> entries = new ArrayList<>(store.entrySet());
            entries.removeIf(e -> e.getValue().updatedAtMs > 0 && now - e.getValue().updatedAtMs > MAX_AGE_MS);
            if (entries.size() > MAX_ENTRIES) {
                entries.sort((a, b) -> Long.compare(b.getValue().updatedAtMs, a.getValue().updatedAtMs));
                entries = entries.subList(0, MAX_ENTRIES);
            }
            Map<String, Quote> trimmed = new LinkedHashMap<>();
            for (Map.Entry<String, Quote> e : entries) trimmed.put(e.getKey(), e.getValue());
            memoryCache = trimmed;
            persistLocked(ctx, trimmed);
        }
    }

    public static List<Quote> load(Context ctx) {
        if (ctx == null) return new ArrayList<>();
        synchronized (LOCK) {
            return new ArrayList<>(loadMapLocked(ctx).values());
        }
    }

    public static List<Quote> merge(String[] tickers, List<Quote> fresh, List<Quote> cached) {
        return merge(tickers, fresh, cached, "1d");
    }

    public static List<Quote> merge(String[] tickers, List<Quote> fresh, List<Quote> cached, String desiredRange) {
        List<Quote> out = new ArrayList<>();
        if (tickers == null) return out;
        String range = QuoteFetcher.normalizeRange(desiredRange);
        Map<String, Quote> freshExact = indexByKey(fresh);
        Map<String, Quote> cachedExact = indexByKey(cached);
        Map<String, Quote> freshAny = indexBySymbol(fresh);
        Map<String, Quote> cachedAny = indexBySymbol(cached);

        for (String raw : tickers) {
            if (raw == null || raw.trim().isEmpty()) continue;
            String symbol = canonicalSymbol(raw);
            if (symbol.isEmpty()) continue;
            String exact = symbol + "|" + range;
            Quote hit = freshExact.get(exact);
            if (hit == null || !hit.isValid()) hit = cachedExact.get(exact);
            if (hit == null || !hit.isValid()) hit = freshAny.get(symbol);
            if (hit == null || !hit.isValid()) hit = cachedAny.get(symbol);
            if (hit != null && hit.isValid()) out.add(hit);
            else out.add(new Quote(symbol, InstrumentCatalog.friendlyName(symbol), 0, 0, new float[0], "CLOSED"));
        }
        return out;
    }

    private static Map<String, Quote> indexByKey(List<Quote> list) {
        Map<String, Quote> map = new LinkedHashMap<>();
        if (list == null) return map;
        for (Quote q : list) {
            if (q == null || q.symbol == null) continue;
            map.put(cacheKey(q.symbol, q.sparkRange), q);
        }
        return map;
    }

    private static Map<String, Quote> indexBySymbol(List<Quote> list) {
        Map<String, Quote> map = new LinkedHashMap<>();
        if (list == null) return map;
        for (Quote q : list) {
            if (q == null || q.symbol == null) continue;
            String sym = canonicalSymbol(q.symbol);
            Quote prev = map.get(sym);
            if (prev == null || q.updatedAtMs >= prev.updatedAtMs) {
                map.put(sym, q);
            }
        }
        return map;
    }

    private static String cacheKey(String raw, String range) {
        String sym = canonicalSymbol(raw);
        if (sym.isEmpty()) return "";
        return sym + "|" + QuoteFetcher.normalizeRange(range);
    }

    private static String canonicalSymbol(String raw) {
        String resolved = InstrumentCatalog.resolveSymbol(raw);
        if (resolved != null) return resolved;
        return raw == null ? "" : raw.trim().toUpperCase(Locale.US);
    }

    private static Map<String, Quote> loadMapLocked(Context ctx) {
        if (memoryCache != null) return memoryCache;
        Map<String, Quote> out = new LinkedHashMap<>();
        String raw = prefs(ctx).getString("last", null);
        if (raw != null) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    JSONArray spark = o.optJSONArray("spark");
                    float[] s = new float[spark == null ? 0 : spark.length()];
                    for (int j = 0; j < s.length; j++) s[j] = (float) spark.optDouble(j, 0);
                    String sym = canonicalSymbol(o.optString("symbol"));
                    if (sym.isEmpty()) continue;
                    String range = QuoteFetcher.normalizeRange(o.optString("sparkRange", "1d"));
                    String session = o.optString("session", "CLOSED");
                    boolean live = o.optBoolean("live", !"CLOSED".equalsIgnoreCase(session));
                    Quote q = new Quote(
                            sym,
                            o.optString("name", sym),
                            o.optDouble("price", 0),
                            o.optDouble("changePct", 0),
                            s,
                            range,
                            session,
                            live,
                            o.optDouble("weekHigh", 0),
                            o.optDouble("weekLow", 0),
                            o.optString("currency", ""),
                            o.optString("instrumentType", ""),
                            o.optLong("updatedAtMs", 0L)
                    );
                    if (q.isValid()) out.put(sym + "|" + range, q);
                }
            } catch (Exception ignored) {
            }
        }
        memoryCache = out;
        return out;
    }

    private static void persistLocked(Context ctx, Map<String, Quote> store) {
        try {
            JSONArray arr = new JSONArray();
            for (Quote q : store.values()) {
                if (!q.isValid()) continue;
                JSONObject o = new JSONObject();
                o.put("symbol", q.symbol);
                o.put("name", q.name);
                o.put("price", q.price);
                o.put("changePct", q.changePct);
                o.put("sparkRange", q.sparkRange);
                o.put("session", q.session);
                o.put("live", q.live);
                JSONArray spark = new JSONArray();
                if (q.spark != null) {
                    for (float v : q.spark) spark.put(v);
                }
                o.put("spark", spark);
                o.put("weekHigh", q.weekHigh);
                o.put("weekLow", q.weekLow);
                o.put("currency", q.currency);
                o.put("instrumentType", q.instrumentType);
                o.put("updatedAtMs", q.updatedAtMs);
                arr.put(o);
            }
            prefs(ctx).edit().putString("last", arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }
}
