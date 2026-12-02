package app.telemetry.market.quote;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;

/**
 * Pure JSON parser for Yahoo Finance v8 chart responses.
 * Accurately distinguishes live sessions (REGULAR, PRE, POST, 24H OVERNIGHT ATS)
 * from CLOSED (last close) quotes across equities, commodities, FX, yields, indices, and crypto.
 */
public final class QuoteParser {
    private static final int MAX_SPARK_POINTS = 48;

    private QuoteParser() {}

    public static Quote parseChartResponse(String requestedSymbol, String jsonBody, long nowEpochSec) {
        if (jsonBody == null || jsonBody.isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(jsonBody);
            JSONObject chart = root.optJSONObject("chart");
            if (chart == null) return null;
            JSONArray results = chart.optJSONArray("result");
            if (results == null || results.length() == 0) return null;
            JSONObject result = results.optJSONObject(0);
            if (result == null) return null;
            JSONObject meta = result.optJSONObject("meta");
            if (meta == null) return null;

            double regular = finiteDouble(meta, "regularMarketPrice", 0);
            if (regular <= 0) regular = finiteDouble(meta, "chartPreviousClose", 0);
            if (regular <= 0) regular = finiteDouble(meta, "previousClose", 0);
            if (regular <= 0) return null;

            JSONArray ts = result.optJSONArray("timestamp");
            JSONArray close = extractCloses(result);

            JSONObject periods = meta.optJSONObject("currentTradingPeriod");
            long[] preP = period(periods, "pre");
            long[] regularP = period(periods, "regular");
            long[] postP = period(periods, "post");

            Double pre = lastIn(ts, close, preP);
            Double post = lastIn(ts, close, postP);

            String instrumentType = meta.optString("instrumentType", "");
            boolean extendedSupported = isExtendedHoursAsset(instrumentType);
            boolean isCrypto = "CRYPTOCURRENCY".equalsIgnoreCase(instrumentType);
            double fullDay = finiteDouble(meta, "fulldayPrice", 0);
            boolean fullMoved = fullDay > 0
                    && Math.abs(fullDay - regular) > Math.max(0.01, regular * 0.00005);

            long nowMs = nowEpochSec * 1000L;
            String session;
            boolean live;

            if (isCrypto) {
                session = "REGULAR";
                live = true;
            } else if (extendedSupported) {
                if (in(nowEpochSec, regularP)) {
                    session = "REGULAR";
                    live = true;
                } else if (in(nowEpochSec, preP)) {
                    session = "PRE";
                    live = true;
                } else if (in(nowEpochSec, postP)) {
                    session = "POST";
                    live = true;
                } else if (SessionClock.isOvernightUsEquityWindow(nowMs) && fullMoved) {
                    // Active 24H overnight ATS (e.g. Blue Ocean / daytime Korea trading)
                    session = "OVERNIGHT";
                    live = true;
                } else {
                    session = "CLOSED";
                    live = false;
                }
            } else {
                // Futures, FX, Indices, Yields: live when inside Yahoo's current regular trading window.
                if (in(nowEpochSec, regularP)) {
                    session = "REGULAR";
                    live = true;
                } else {
                    session = "CLOSED";
                    live = false;
                }
            }

            double price = regular;
            if (extendedSupported) {
                if ("OVERNIGHT".equals(session)) {
                    price = fullDay;
                } else if ("PRE".equals(session) || "POST".equals(session)) {
                    double extended = "PRE".equals(session)
                            ? (pre != null ? pre : 0)
                            : (post != null ? post : 0);
                    if (fullMoved) price = fullDay;
                    else if (extended > 0) price = extended;
                    else if (fullDay > 0) price = fullDay;
                }
            }
            if (!Double.isFinite(price) || price <= 0) return null;

            // During pre-market and 24H overnight ATS, brokers mark the move against the
            // most recent regular cash close (regularMarketPrice). During regular/post/closed,
            // compare against the prior trading day's close.
            double baseline = ("PRE".equals(session) || "OVERNIGHT".equals(session))
                    ? regular
                    : priorClose(meta, regular);
            double pct = baseline <= 0 ? 0 : (price - baseline) / baseline * 100.0;
            if (("REGULAR".equals(session) || "CLOSED".equals(session)) && meta.has("regularMarketChangePercent")) {
                double apiPct = finiteDouble(meta, "regularMarketChangePercent", Double.NaN);
                if (Double.isFinite(apiPct)) {
                    pct = apiPct;
                }
            }
            if (!Double.isFinite(pct)) pct = 0;

            String canonical = InstrumentCatalog.resolveSymbol(requestedSymbol);
            String symbol = canonical != null
                    ? canonical
                    : meta.optString("symbol", requestedSymbol == null ? "" : requestedSymbol);
            String shortName = meta.optString("shortName", "");
            if (shortName.isEmpty()) shortName = meta.optString("longName", symbol);

            return new Quote(
                    symbol,
                    shortName,
                    price,
                    pct,
                    downsample(close),
                    "1d",
                    session,
                    live,
                    finiteDouble(meta, "fiftyTwoWeekHigh", 0),
                    finiteDouble(meta, "fiftyTwoWeekLow", 0),
                    meta.optString("currency", ""),
                    instrumentType,
                    nowMs
            );
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Extracts only the downsampled close series from a Yahoo Finance chart response
     * (used to overlay 5d / 1mo / 3mo / 6mo / 1y sparklines onto live 1d quotes).
     */
    public static float[] parseSparkOnly(String jsonBody) {
        if (jsonBody == null || jsonBody.isEmpty()) return new float[0];
        try {
            JSONObject root = new JSONObject(jsonBody);
            JSONObject chart = root.optJSONObject("chart");
            if (chart == null) return new float[0];
            JSONArray results = chart.optJSONArray("result");
            if (results == null || results.length() == 0) return new float[0];
            JSONObject result = results.optJSONObject(0);
            if (result == null) return new float[0];
            return downsample(extractCloses(result));
        } catch (Exception ignored) {
            return new float[0];
        }
    }

    private static boolean isExtendedHoursAsset(String instrumentType) {
        if (instrumentType == null || instrumentType.isEmpty()) return true;
        return "EQUITY".equalsIgnoreCase(instrumentType) || "ETF".equalsIgnoreCase(instrumentType);
    }

    private static JSONArray extractCloses(JSONObject result) {
        JSONObject indicators = result.optJSONObject("indicators");
        if (indicators == null) return null;
        JSONArray quoteArr = indicators.optJSONArray("quote");
        if (quoteArr == null || quoteArr.length() == 0) return null;
        JSONObject quoteObj = quoteArr.optJSONObject(0);
        if (quoteObj == null) return null;
        return quoteObj.optJSONArray("close");
    }

    private static double priorClose(JSONObject meta, double regular) {
        if (meta.has("regularMarketChangePercent") && regular > 0) {
            double rpct = finiteDouble(meta, "regularMarketChangePercent", Double.NaN);
            if (Double.isFinite(rpct)) {
                double denom = 1.0 + rpct / 100.0;
                if (denom > 0.2 && denom < 5.0) return regular / denom;
            }
        }
        double prevClose = finiteDouble(meta, "previousClose", 0);
        if (prevClose > 0) return prevClose;
        double chartPrev = finiteDouble(meta, "chartPreviousClose", 0);
        if (chartPrev > 0) return chartPrev;
        return regular;
    }

    private static long[] period(JSONObject periods, String key) {
        if (periods == null || !periods.has(key)) return null;
        JSONObject p = periods.optJSONObject(key);
        if (p == null) return null;
        long start = p.optLong("start", 0);
        long end = p.optLong("end", 0);
        if (end <= start) return null;
        return new long[]{start, end};
    }

    private static boolean in(long now, long[] p) {
        return p != null && now >= p[0] && now < p[1];
    }

    private static Double lastIn(JSONArray ts, JSONArray close, long[] p) {
        if (ts == null || close == null || p == null) return null;
        Double last = null;
        int n = Math.min(ts.length(), close.length());
        for (int i = 0; i < n; i++) {
            if (close.isNull(i)) continue;
            long t = ts.optLong(i, -1);
            double v = close.optDouble(i, Double.NaN);
            if (!Double.isFinite(v) || v <= 0) continue;
            if (t >= p[0] && t < p[1]) last = v;
        }
        return last;
    }

    static float[] downsample(JSONArray arr) {
        if (arr == null) return new float[0];
        ArrayList<Float> nums = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            if (arr.isNull(i)) continue;
            double d = arr.optDouble(i, Double.NaN);
            if (Double.isFinite(d) && d > 0) nums.add((float) d);
        }
        int n = nums.size();
        if (n == 0) return new float[0];
        if (n <= MAX_SPARK_POINTS) {
            float[] out = new float[n];
            for (int i = 0; i < n; i++) out[i] = nums.get(i);
            return out;
        }
        float[] out = new float[MAX_SPARK_POINTS];
        double step = (n - 1) / (double) (MAX_SPARK_POINTS - 1);
        for (int i = 0; i < MAX_SPARK_POINTS; i++) {
            out[i] = nums.get((int) Math.round(i * step));
        }
        return out;
    }

    private static double finiteDouble(JSONObject obj, String key, double fallback) {
        if (obj == null || obj.isNull(key)) return fallback;
        double v = obj.optDouble(key, fallback);
        return Double.isFinite(v) ? v : fallback;
    }
}
