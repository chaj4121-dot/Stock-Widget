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

    private static final ExecutorService POOL = Executors.newFixedThreadPool(5, r -> {
        Thread t = new Thread(r, "quote-fetch");
        t.setDaemon(true);
        return t;
    });

    private QuoteFetcher() {}

    /**
     * Fetches quotes for all given symbols concurrently with per-symbol tiered fallback:
     * Pass 1: query1 (1m / 1d)
     * Pass 2: failed symbols only -> query2 (1m / 1d)
     * Pass 3: still-failed symbols only -> query1 (5m / 5d)
     */
    public static List<Quote> fetch(String[] symbols) {
        if (symbols == null || symbols.length == 0) return new ArrayList<>();
        Set<String> unique = new LinkedHashSet<>();
        for (String raw : symbols) {
            String resolved = InstrumentCatalog.resolveSymbol(raw);
            if (resolved != null) unique.add(resolved);
        }
        if (unique.isEmpty()) return new ArrayList<>();

        Map<String, Quote> collected = new LinkedHashMap<>();
        List<String> pending = new ArrayList<>(unique);

        pending = fetchBatch(pending, HOST_PRIMARY, "1m", "1d", collected);
        if (!pending.isEmpty()) {
            sleep(200);
            pending = fetchBatch(pending, HOST_SECONDARY, "1m", "1d", collected);
        }
        if (!pending.isEmpty()) {
            sleep(200);
            fetchBatch(pending, HOST_PRIMARY, "5m", "5d", collected);
        }

        List<Quote> ordered = new ArrayList<>(collected.size());
        for (String sym : unique) {
            Quote q = collected.get(sym);
            if (q != null && q.isValid()) ordered.add(q);
        }
        return ordered;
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
            return fetchOne(symbol, host, interval, range);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Quote fetchOne(String symbol, String host, String interval, String range) throws Exception {
        String path = host + "/v8/finance/chart/"
                + URLEncoder.encode(symbol, "UTF-8")
                + "?interval=" + interval + "&range=" + range + "&includePrePost=true";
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
            String body = readBody(conn);
            return QuoteParser.parseChartResponse(symbol, body, System.currentTimeMillis() / 1000L);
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

    /**
     * Returns whether US cash + extended equities sessions (Mon–Fri 04:00–20:00 ET) are closed.
     */
    public static boolean isClosedSession() {
        return SessionClock.isClosedUsCashAndExtended();
    }

    public static boolean isClosedSession(long epochMs) {
        return SessionClock.isClosedUsCashAndExtended(epochMs);
    }

    /**
     * Decides whether the daily move indicator should be displayed for a specific quote.
     * Uses asset-class-aware market hours so Copper, Gold, Oil, FX, and Crypto show live
     * moves outside US equity cash hours.
     */
    public static boolean isMoveVisible(Quote q, String symbol, boolean hideMoveWhenClosed) {
        if (q == null || !q.isValid()) return false;
        if (!hideMoveWhenClosed) return true;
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
