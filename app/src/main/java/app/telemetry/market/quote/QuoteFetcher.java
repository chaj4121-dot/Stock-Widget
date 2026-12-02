package app.telemetry.market.quote;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

public final class QuoteFetcher {
    private static final String UA =
            "Mozilla/5.0 (Linux; Android 15; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final String HOST_PRIMARY = "https://query1.finance.yahoo.com";
    private static final String HOST_SECONDARY = "https://query2.finance.yahoo.com";
    private static final int CONNECT_TIMEOUT_MS = 6000;
    private static final int READ_TIMEOUT_MS = 6000;
    private static final int MAX_BODY_CHARS = 512 * 1024;

    private static final ExecutorService POOL = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "quote-fetch");
        t.setDaemon(true);
        return t;
    });

    private QuoteFetcher() {}

    public static List<Quote> fetch(String[] symbols) {
        return fetch(symbols, "1d");
    }

    /**
     * Fetches live quotes for all symbols concurrently.
     * When {@code chartRange} is not "1d" (e.g. "5d", "1mo", "3mo", "6mo", "1y"),
     * fetches the multi-period sparkline curve in parallel while preserving exact
     * live price, session, and daily % change from the 1d endpoint.
     */
    public static List<Quote> fetch(String[] symbols, String chartRange) {
        if (symbols == null || symbols.length == 0) return new ArrayList<>();
        Set<String> unique = new LinkedHashSet<>();
        for (String raw : symbols) {
            String resolved = InstrumentCatalog.resolveSymbol(raw);
            if (resolved != null) unique.add(resolved);
        }
        if (unique.isEmpty()) return new ArrayList<>();

        String range = normalizeRange(chartRange);
        Map<String, Quote> collected = new LinkedHashMap<>();
        List<String> pending = new ArrayList<>(unique);

        pending = fetchBatch(pending, HOST_PRIMARY, "1m", "1d", collected);
        if (!pending.isEmpty()) {
            sleep(180);
            pending = fetchBatch(pending, HOST_SECONDARY, "1m", "1d", collected);
        }
        if (!pending.isEmpty()) {
            sleep(180);
            fetchBatch(pending, HOST_PRIMARY, "5m", "5d", collected);
        }

        // Overlay multi-period sparklines concurrently when user selected 5d / 1mo / 3mo / 6mo / 1y.
        if (!"1d".equals(range) && !collected.isEmpty()) {
            String interval = intervalForRange(range);
            List<String> syms = new ArrayList<>(collected.keySet());
            Map<String, float[]> sparks = fetchSparkBatch(syms, interval, range);
            for (String sym : syms) {
                Quote q = collected.get(sym);
                float[] sp = sparks.get(sym);
                if (q != null && sp != null && sp.length >= 2) {
                    collected.put(sym, q.withSpark(sp, range));
                }
            }
        }

        List<Quote> ordered = new ArrayList<>(collected.size());
        for (String sym : unique) {
            Quote q = collected.get(sym);
            if (q != null && q.isValid()) ordered.add(q);
        }
        return ordered;
    }

    public static String normalizeRange(String range) {
        if (range == null) return "1d";
        switch (range) {
            case "5d":
            case "1mo":
            case "3mo":
            case "6mo":
            case "1y":
                return range;
            default:
                return "1d";
        }
    }

    public static String intervalForRange(String range) {
        switch (normalizeRange(range)) {
            case "5d":
                return "15m";
            case "1mo":
            case "3mo":
            case "6mo":
                return "1d";
            case "1y":
                return "1wk";
            default:
                return "1m";
        }
    }

    private static Map<String, float[]> fetchSparkBatch(List<String> symbols, String interval, String range) {
        Map<String, float[]> out = new LinkedHashMap<>();
        List<Callable<float[]>> tasks = new ArrayList<>(symbols.size());
        for (String sym : symbols) {
            tasks.add(() -> {
                float[] sp = safeFetchSpark(sym, HOST_PRIMARY, interval, range);
                if (sp.length < 2) sp = safeFetchSpark(sym, HOST_SECONDARY, interval, range);
                return sp;
            });
        }
        try {
            List<Future<float[]>> futures = POOL.invokeAll(tasks, 12, TimeUnit.SECONDS);
            for (int i = 0; i < symbols.size(); i++) {
                try {
                    Future<float[]> f = futures.get(i);
                    if (f.isDone() && !f.isCancelled()) {
                        float[] sp = f.get();
                        if (sp != null && sp.length >= 2) out.put(symbols.get(i), sp);
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return out;
    }

    private static float[] safeFetchSpark(String symbol, String host, String interval, String range) {
        try {
            String body = httpGetChart(symbol, host, interval, range, false);
            return body == null ? new float[0] : QuoteParser.parseSparkOnly(body);
        } catch (Exception ignored) {
            return new float[0];
        }
    }

    private static List<String> fetchBatch(
            List<String> symbols, String host, String interval, String range, Map<String, Quote> collected) {
        List<String> failed = new ArrayList<>();
        if (symbols.size() == 1) {
            String sym = symbols.get(0);
            Quote q = safeFetchOne(sym, host, interval, range);
            if (q != null && q.isValid()) collected.put(sym, q);
            else failed.add(sym);
            return failed;
        }

        List<Callable<Quote>> tasks = new ArrayList<>(symbols.size());
        for (String sym : symbols) {
            tasks.add(() -> safeFetchOne(sym, host, interval, range));
        }

        try {
            List<Future<Quote>> futures = POOL.invokeAll(tasks, 12, TimeUnit.SECONDS);
            for (int i = 0; i < symbols.size(); i++) {
                String sym = symbols.get(i);
                Quote q = null;
                try {
                    Future<Quote> f = futures.get(i);
                    if (f.isDone() && !f.isCancelled()) {
                        q = f.get();
                    }
                } catch (Exception ignored) {
                }
                if (q != null && q.isValid()) {
                    collected.put(sym, q);
                } else {
                    failed.add(sym);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            failed.addAll(symbols);
        }
        return failed;
    }

    private static Quote safeFetchOne(String symbol, String host, String interval, String range) {
        try {
            String body = httpGetChart(symbol, host, interval, range, true);
            if (body == null) return null;
            return QuoteParser.parseChartResponse(symbol, body, System.currentTimeMillis() / 1000L);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String httpGetChart(
            String symbol, String host, String interval, String range, boolean includePrePost) throws Exception {
        String path = host + "/v8/finance/chart/"
                + URLEncoder.encode(symbol, "UTF-8")
                + "?interval=" + interval + "&range=" + range
                + (includePrePost ? "&includePrePost=true" : "");
        HttpURLConnection conn = (HttpURLConnection) new URL(path).openConnection();
        try {
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Accept-Encoding", "gzip");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            int code = conn.getResponseCode();
            if (code != 200) {
                drainQuietly(conn.getErrorStream());
                return null;
            }
            return readBody(conn);
        } finally {
            conn.disconnect();
        }
    }

    private static String readBody(HttpURLConnection conn) throws Exception {
        InputStream raw = conn.getInputStream();
        String encoding = conn.getContentEncoding();
        InputStream stream = "gzip".equalsIgnoreCase(encoding) ? new GZIPInputStream(raw) : raw;
        StringBuilder sb = new StringBuilder(4096);
        try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            char[] buf = new char[4096];
            int n;
            while ((n = br.read(buf)) != -1) {
                sb.append(buf, 0, n);
                if (sb.length() >= MAX_BODY_CHARS) break;
            }
        }
        return sb.toString();
    }

    private static void drainQuietly(InputStream in) {
        if (in == null) return;
        try (InputStream s = in) {
            byte[] buf = new byte[512];
            while (s.read(buf) != -1) {
                // drain to keep connection pool clean
            }
        } catch (Exception ignored) {
        }
    }

    private static void sleep(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public static boolean isClosedSession() {
        return SessionClock.isClosedUsCashAndExtended();
    }

    public static boolean isClosedSession(long epochMs) {
        return SessionClock.isClosedUsCashAndExtended(epochMs);
    }

    public static boolean isMoveVisible(Quote q, String symbol, boolean hideMoveWhenClosed) {
        if (q == null || !q.isValid()) return false;
        if (!hideMoveWhenClosed) return true;
        if (q.live) return true;
        Instrument.AssetClass ac = InstrumentCatalog.of(symbol).assetClass;
        return !SessionClock.isClosedFor(ac, System.currentTimeMillis());
    }

    public static String sessionLabel() {
        return SessionClock.sessionLabel();
    }

    public static String sessionLabel(long epochMs) {
        return SessionClock.sessionLabel(epochMs);
    }

    public static String nyTime() {
        return SessionClock.nyTime();
    }

    public static String nyTime(long epochMs) {
        return SessionClock.nyTime(epochMs);
    }
}
