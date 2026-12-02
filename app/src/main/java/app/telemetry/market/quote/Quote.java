package app.telemetry.market.quote;

public final class Quote {
    public final String symbol;
    public final String name;
    public final double price;
    public final double changePct;
    public final float[] spark;
    public final String sparkRange;
    public final String session;
    public final double weekHigh;
    public final double weekLow;
    public final String currency;
    public final String instrumentType;
    public final long updatedAtMs;

    public Quote(String symbol, String name, double price, double changePct, float[] spark, String session) {
        this(symbol, name, price, changePct, spark, "1d", session, 0, 0, "", "", System.currentTimeMillis());
    }

    public Quote(
            String symbol, String name, double price, double changePct, float[] spark, String session,
            double weekHigh, double weekLow) {
        this(symbol, name, price, changePct, spark, "1d", session, weekHigh, weekLow, "", "", System.currentTimeMillis());
    }

    public Quote(
            String symbol, String name, double price, double changePct, float[] spark, String session,
            double weekHigh, double weekLow, String currency, String instrumentType, long updatedAtMs) {
        this(symbol, name, price, changePct, spark, "1d", session, weekHigh, weekLow, currency, instrumentType, updatedAtMs);
    }

    public Quote(
            String symbol, String name, double price, double changePct, float[] spark, String sparkRange,
            String session, double weekHigh, double weekLow, String currency, String instrumentType, long updatedAtMs) {
        this.symbol = symbol == null ? "" : symbol;
        this.name = name == null ? this.symbol : name;
        this.price = Double.isFinite(price) ? price : 0.0;
        this.changePct = Double.isFinite(changePct) ? changePct : 0.0;
        this.spark = spark == null ? new float[0] : spark;
        this.sparkRange = (sparkRange == null || sparkRange.isEmpty()) ? "1d" : sparkRange;
        this.session = session == null ? "REGULAR" : session;
        this.weekHigh = Double.isFinite(weekHigh) ? weekHigh : 0.0;
        this.weekLow = Double.isFinite(weekLow) ? weekLow : 0.0;
        this.currency = currency == null ? "" : currency;
        this.instrumentType = instrumentType == null ? "" : instrumentType;
        this.updatedAtMs = updatedAtMs;
    }

    public Quote withSpark(float[] newSpark, String range) {
        if (newSpark == null || newSpark.length < 2) return this;
        return new Quote(
                symbol, name, price, changePct, newSpark, range,
                session, weekHigh, weekLow, currency, instrumentType, updatedAtMs);
    }

    public boolean isValid() {
        return Double.isFinite(price) && price > 0.0;
    }

    /**
     * Trend direction for the sparkline curve itself:
     * - For 1d charts: matches daily changePct.
     * - For multi-day charts (5d, 1mo, 3mo, 6mo, 1y): compares end of curve against start of curve.
     */
    public boolean isSparkUp() {
        if (!"1d".equals(sparkRange) && spark.length >= 2) {
            return spark[spark.length - 1] >= spark[0];
        }
        return changePct >= 0;
    }

    public int weekPct() {
        if (weekHigh <= weekLow || price <= 0) return -1;
        return (int) Math.round((price - weekLow) / (weekHigh - weekLow) * 100.0);
    }

    public boolean tradesOutsideUsCashHours() {
        if ("CRYPTOCURRENCY".equalsIgnoreCase(instrumentType)
                || "FUTURE".equalsIgnoreCase(instrumentType)
                || "CURRENCY".equalsIgnoreCase(instrumentType)) {
            return true;
        }
        return InstrumentCatalog.of(symbol).tradesOutsideUsCashHours();
    }
}
