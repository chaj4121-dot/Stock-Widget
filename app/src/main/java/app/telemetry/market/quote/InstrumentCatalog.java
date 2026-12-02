package app.telemetry.market.quote;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Central registry for financial instruments and macro/commodity indicators.
 * Resolves user-friendly aliases (including Korean names like "구리", "금", "원달러")
 * to canonical Yahoo Finance symbols, and infers formatting/icon metadata for any
 * unlisted ticker.
 */
public final class InstrumentCatalog {
    public static final int MAX_TICKERS = 12;

    // Matches US share-class dots like BRK.B or BF.A (1-4 letters, dot, 1 letter)
    // while preserving exchange suffixes like DX-Y.NYB, 005930.KS, 7203.T, VOD.L.
    private static final Pattern US_SHARE_CLASS_DOT = Pattern.compile("^[A-Z]{1,4}\\.[A-Z]$");
    private static final Pattern VALID_YAHOO_SYMBOL = Pattern.compile("^[\\^A-Z0-9][\\^A-Z0-9.=\\-/]{0,19}$");

    private static final Map<String, Instrument> BY_SYMBOL = new LinkedHashMap<>();
    private static final Map<String, String> ALIAS_TO_SYMBOL = new LinkedHashMap<>();
    private static final List<Instrument> PRESETS = new ArrayList<>();
    private static final Map<String, String> EQUITY_KOREAN_NAMES = new HashMap<>();

    static {
        // --- 원자재 (Commodities) ---
        register(new Instrument(
                        "HG=F", "COPPER", "구리", "$/lb",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.USD, 2,
                        "Cu", 0xFFC87533, "원자재"),
                true, "COPPER", "CU", "HG", "구리", "구리선물", "구리가격", "동");

        register(new Instrument(
                        "GC=F", "GOLD", "금", "$/oz",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.USD, 2,
                        "Au", 0xFFD4AF37, "원자재"),
                true, "GOLD", "XAU", "XAUUSD", "금", "금값", "금선물");

        register(new Instrument(
                        "SI=F", "SILVER", "은", "$/oz",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.USD, 2,
                        "Ag", 0xFF94A3B8, "원자재"),
                true, "SILVER", "XAG", "XAGUSD", "은", "은값", "은선물");

        register(new Instrument(
                        "CL=F", "WTI", "WTI 유가", "$/bbl",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.USD, 2,
                        "OIL", 0xFF334155, "원자재"),
                true, "WTI", "OIL", "CRUDE", "원유", "유가", "국제유가", "WTI유가");

        register(new Instrument(
                        "BZ=F", "BRENT", "브렌트유", "$/bbl",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.USD, 2,
                        "BRT", 0xFF475569, "원자재"),
                false, "BRENT", "브렌트", "브렌트유");

        register(new Instrument(
                        "NG=F", "NATGAS", "천연가스", "$/MMBtu",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.USD, 2,
                        "NG", 0xFF0EA5E9, "원자재"),
                true, "NATGAS", "천연가스");

        register(new Instrument(
                        "PL=F", "PLAT", "백금", "$/oz",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.USD, 2,
                        "Pt", 0xFF64748B, "원자재"),
                false, "PLATINUM", "백금");

        register(new Instrument(
                        "PA=F", "PALLAD", "팔라듐", "$/oz",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.USD, 2,
                        "Pd", 0xFF52525B, "원자재"),
                false, "PALLADIUM", "팔라듐");

        register(new Instrument(
                        "ZC=F", "CORN", "옥수수", "¢/bu",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.CENTS, 1,
                        "CRN", 0xFFEAB308, "원자재"),
                false, "옥수수");

        register(new Instrument(
                        "ZW=F", "WHEAT", "밀", "¢/bu",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.CENTS, 1,
                        "WHT", 0xFFCA8A04, "원자재"),
                false, "밀");

        // --- 환율·금리 (FX & Yields) ---
        register(new Instrument(
                        "KRW=X", "USD/KRW", "원/달러", "₩",
                        Instrument.AssetClass.FX, Instrument.PriceStyle.KRW, 1,
                        "₩", 0xFF2563EB, "환율·금리"),
                true, "USDKRW", "USD/KRW", "KRW", "원달러", "원/달러", "환율", "달러환율");

        register(new Instrument(
                        "JPY=X", "USD/JPY", "엔/달러", "¥",
                        Instrument.AssetClass.FX, Instrument.PriceStyle.JPY, 2,
                        "¥", 0xFFDC2626, "환율·금리"),
                true, "USDJPY", "USD/JPY", "JPY", "엔달러", "엔/달러", "엔화");

        register(new Instrument(
                        "EURUSD=X", "EUR/USD", "유로/달러", "$",
                        Instrument.AssetClass.FX, Instrument.PriceStyle.USD, 4,
                        "€", 0xFF1D4ED8, "환율·금리"),
                false, "EURUSD", "EUR/USD", "유로", "유로달러");

        register(new Instrument(
                        "DX-Y.NYB", "DXY", "달러인덱스", "pt",
                        Instrument.AssetClass.INDEX, Instrument.PriceStyle.POINTS, 2,
                        "D$", 0xFF0F766E, "환율·금리"),
                true, "DXY", "달러인덱스", "달러지수");

        register(new Instrument(
                        "^TNX", "US10Y", "미 10년금리", "%",
                        Instrument.AssetClass.YIELD, Instrument.PriceStyle.PERCENT, 2,
                        "10Y", 0xFF7C3AED, "환율·금리"),
                true, "US10Y", "10Y", "TNX", "미국채10년", "미10년", "미10년금리", "국채10년", "10년물");

        register(new Instrument(
                        "^FVX", "US5Y", "미 5년금리", "%",
                        Instrument.AssetClass.YIELD, Instrument.PriceStyle.PERCENT, 2,
                        "5Y", 0xFF6D28D9, "환율·금리"),
                false, "US5Y", "5Y", "FVX", "미국채5년", "5년물");

        register(new Instrument(
                        "^TYX", "US30Y", "미 30년금리", "%",
                        Instrument.AssetClass.YIELD, Instrument.PriceStyle.PERCENT, 2,
                        "30Y", 0xFF5B21B6, "환율·금리"),
                false, "US30Y", "30Y", "TYX", "미국채30년", "30년물");

        register(new Instrument(
                        "^IRX", "US3M", "미 3개월금리", "%",
                        Instrument.AssetClass.YIELD, Instrument.PriceStyle.PERCENT, 2,
                        "3M", 0xFF4C1D95, "환율·금리"),
                false, "US3M", "3M", "IRX", "미국채3개월");

        // --- 지수 (Indices & Index Futures) ---
        register(new Instrument(
                        "^VIX", "VIX", "변동성 VIX", "pt",
                        Instrument.AssetClass.INDEX, Instrument.PriceStyle.POINTS, 2,
                        "VX", 0xFFEF4444, "지수"),
                true, "VIX", "빅스", "공포지수", "변동성");

        register(new Instrument(
                        "^GSPC", "S&P", "S&P 500", "pt",
                        Instrument.AssetClass.INDEX, Instrument.PriceStyle.POINTS, 1,
                        "SP", 0xFF0284C7, "지수"),
                true, "SPX", "SP500", "S&P500", "S&P", "에스앤피");

        register(new Instrument(
                        "^IXIC", "NASDAQ", "나스닥", "pt",
                        Instrument.AssetClass.INDEX, Instrument.PriceStyle.POINTS, 1,
                        "NQ", 0xFF06B6D4, "지수"),
                true, "IXIC", "NASDAQ", "나스닥");

        register(new Instrument(
                        "^SOX", "SOX", "필라반도체", "pt",
                        Instrument.AssetClass.INDEX, Instrument.PriceStyle.POINTS, 1,
                        "SOX", 0xFF8B5CF6, "지수"),
                true, "SOX", "반도체", "반도체지수", "필라델피아", "필라반도체");

        register(new Instrument(
                        "^DJI", "DOW", "다우존스", "pt",
                        Instrument.AssetClass.INDEX, Instrument.PriceStyle.POINTS, 1,
                        "DJI", 0xFF0369A1, "지수"),
                false, "DJI", "다우", "다우존스");

        register(new Instrument(
                        "^KS11", "KOSPI", "코스피", "pt",
                        Instrument.AssetClass.INDEX, Instrument.PriceStyle.POINTS, 1,
                        "KS", 0xFFE11D48, "지수"),
                true, "KOSPI", "코스피");

        register(new Instrument(
                        "^KQ11", "KOSDAQ", "코스닥", "pt",
                        Instrument.AssetClass.INDEX, Instrument.PriceStyle.POINTS, 1,
                        "KQ", 0xFFBE123C, "지수"),
                false, "KOSDAQ", "코스닥");

        register(new Instrument(
                        "ES=F", "ES FUT", "S&P 선물", "pt",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.POINTS, 1,
                        "ES", 0xFF0284C7, "지수"),
                false, "SP선물", "S&P선물");

        register(new Instrument(
                        "NQ=F", "NQ FUT", "나스닥 선물", "pt",
                        Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.POINTS, 1,
                        "NQ", 0xFF0891B2, "지수"),
                false, "나스닥선물");

        // --- 암호화폐 (Crypto) ---
        register(new Instrument(
                        "BTC-USD", "BTC", "비트코인", "$",
                        Instrument.AssetClass.CRYPTO, Instrument.PriceStyle.USD, 0,
                        "₿", 0xFFF7931A, "암호화폐"),
                true, "BTC", "BITCOIN", "비트코인", "비트");

        register(new Instrument(
                        "ETH-USD", "ETH", "이더리움", "$",
                        Instrument.AssetClass.CRYPTO, Instrument.PriceStyle.USD, 0,
                        "Ξ", 0xFF627EEA, "암호화폐"),
                true, "ETH", "ETHEREUM", "이더리움", "이더");

        register(new Instrument(
                        "SOL-USD", "SOL", "솔라나", "$",
                        Instrument.AssetClass.CRYPTO, Instrument.PriceStyle.USD, 2,
                        "SOL", 0xFF9945FF, "암호화폐"),
                false, "SOLANA", "솔라나");

        // --- Popular equities Korean names ---
        EQUITY_KOREAN_NAMES.put("META", "메타");
        EQUITY_KOREAN_NAMES.put("NVDA", "엔비디아");
        EQUITY_KOREAN_NAMES.put("AAPL", "애플");
        EQUITY_KOREAN_NAMES.put("MSFT", "마이크로소프트");
        EQUITY_KOREAN_NAMES.put("GOOGL", "알파벳 A");
        EQUITY_KOREAN_NAMES.put("GOOG", "알파벳 C");
        EQUITY_KOREAN_NAMES.put("AMZN", "아마존");
        EQUITY_KOREAN_NAMES.put("TSLA", "테슬라");
        EQUITY_KOREAN_NAMES.put("UNH", "유나이티드헬스");
        EQUITY_KOREAN_NAMES.put("NFLX", "넷플릭스");
        EQUITY_KOREAN_NAMES.put("PLTR", "팔란티어");
        EQUITY_KOREAN_NAMES.put("AVGO", "브로드컴");
        EQUITY_KOREAN_NAMES.put("JPM", "JP모건");
        EQUITY_KOREAN_NAMES.put("SPY", "S&P 500 ETF");
        EQUITY_KOREAN_NAMES.put("QQQ", "나스닥 100 ETF");
        EQUITY_KOREAN_NAMES.put("BRK-B", "버크셔 해서웨이");
        EQUITY_KOREAN_NAMES.put("BRK-A", "버크셔 해서웨이 A");
        EQUITY_KOREAN_NAMES.put("RKLB", "로켓랩");
        EQUITY_KOREAN_NAMES.put("AMD", "AMD");
        EQUITY_KOREAN_NAMES.put("TSM", "TSMC");
        EQUITY_KOREAN_NAMES.put("005930.KS", "삼성전자");
        EQUITY_KOREAN_NAMES.put("000660.KS", "SK하이닉스");
    }

    private InstrumentCatalog() {}

    private static void register(Instrument inst, boolean showAsPreset, String... aliases) {
        String key = inst.yahooSymbol.toUpperCase(Locale.US);
        BY_SYMBOL.put(key, inst);
        ALIAS_TO_SYMBOL.put(normalizeAliasKey(key), key);
        if (aliases != null) {
            for (String a : aliases) {
                if (a != null && !a.trim().isEmpty()) {
                    ALIAS_TO_SYMBOL.put(normalizeAliasKey(a), key);
                }
            }
        }
        if (showAsPreset) {
            PRESETS.add(inst);
        }
    }

    private static String normalizeAliasKey(String token) {
        return token.trim().toUpperCase(Locale.US).replace(" ", "");
    }

    /**
     * Curated quick-add indicator presets shown as interactive chips in ConfigActivity.
     */
    public static List<Instrument> quickAddPresets() {
        return Collections.unmodifiableList(PRESETS);
    }

    /**
     * Resolves a raw user input token (ticker, Yahoo symbol, or English/Korean alias)
     * into a canonical Yahoo Finance symbol, or {@code null} if invalid.
     */
    public static String resolveSymbol(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;

        String aliasHit = ALIAS_TO_SYMBOL.get(normalizeAliasKey(trimmed));
        if (aliasHit != null) return aliasHit;

        String upper = trimmed.toUpperCase(Locale.US);
        if (US_SHARE_CLASS_DOT.matcher(upper).matches()) {
            upper = upper.replace('.', '-');
        }
        if (!VALID_YAHOO_SYMBOL.matcher(upper).matches()) {
            return null;
        }
        return upper;
    }

    /**
     * Parses a comma/whitespace/newline separated ticker string into a deduplicated,
     * canonicalized array of Yahoo Finance symbols (with fallback when empty).
     */
    public static String[] parseTickerList(String raw, int maxCount) {
        String[] parsed = parseTickerListAllowEmpty(raw, maxCount);
        if (parsed.length == 0) return new String[]{"META"};
        return parsed;
    }

    /**
     * Parses a ticker string without inserting a default fallback if empty.
     */
    public static String[] parseTickerListAllowEmpty(String raw, int maxCount) {
        int limit = maxCount > 0 ? maxCount : MAX_TICKERS;
        ArrayList<String> out = new ArrayList<>();
        if (raw != null && !raw.trim().isEmpty()) {
            String[] parts = raw.split("[,\\n\\r\\t\\s]+");
            for (String part : parts) {
                String resolved = resolveSymbol(part);
                if (resolved != null && !out.contains(resolved)) {
                    out.add(resolved);
                    if (out.size() >= limit) break;
                }
            }
        }
        return out.toArray(new String[0]);
    }

    /**
     * Returns metadata for any symbol — from the built-in catalog if registered,
     * otherwise dynamically inferred from Yahoo symbol conventions.
     */
    public static Instrument of(String symbol) {
        if (symbol == null || symbol.trim().isEmpty()) {
            return unknownEquity("—");
        }
        String canonical = resolveSymbol(symbol);
        if (canonical == null) canonical = symbol.trim().toUpperCase(Locale.US);
        Instrument known = BY_SYMBOL.get(canonical);
        if (known != null) return known;
        return infer(canonical);
    }

    /**
     * Compact label for rendering inside widget columns and marquee tapes
     * (e.g., "HG=F" -> "COPPER", "GC=F" -> "GOLD", "KRW=X" -> "USD/KRW", "META" -> "META").
     */
    public static String displayLabel(String symbol) {
        return of(symbol).displayLabel;
    }

    /**
     * Human-readable name (Korean preferred) for lists and config screens.
     */
    public static String friendlyName(String symbol) {
        Instrument inst = of(symbol);
        if (inst.koreanName != null && !inst.koreanName.isEmpty()) {
            return inst.koreanName;
        }
        String stockKr = EQUITY_KOREAN_NAMES.get(inst.yahooSymbol);
        if (stockKr != null) return stockKr;
        return inst.displayLabel;
    }

    private static Instrument infer(String s) {
        // Futures: e.g., ZC=F, PA=F, YM=F
        if (s.endsWith("=F")) {
            String root = s.substring(0, s.length() - 2);
            return new Instrument(
                    s, root, root + " 선물", "$",
                    Instrument.AssetClass.COMMODITY, Instrument.PriceStyle.USD, 2,
                    root.length() <= 3 ? root : root.substring(0, 2),
                    0xFFB45309, "원자재");
        }
        // FX pairs: e.g., GBPUSD=X, CNY=X
        if (s.endsWith("=X")) {
            String root = s.substring(0, s.length() - 2);
            String label = root.length() == 6
                    ? root.substring(0, 3) + "/" + root.substring(3)
                    : "USD/" + root;
            Instrument.PriceStyle style = Instrument.PriceStyle.POINTS;
            int dec = 4;
            if (root.endsWith("KRW")) {
                style = Instrument.PriceStyle.KRW;
                dec = 1;
            } else if (root.endsWith("JPY")) {
                style = Instrument.PriceStyle.JPY;
                dec = 2;
            } else if (root.endsWith("USD")) {
                style = Instrument.PriceStyle.USD;
                dec = 4;
            }
            return new Instrument(
                    s, label, label + " 환율", "",
                    Instrument.AssetClass.FX, style, dec,
                    "FX", 0xFF2563EB, "환율·금리");
        }
        // Crypto pairs: e.g., DOGE-USD, XRP-USD
        if (s.endsWith("-USD") && s.length() > 4) {
            String coin = s.substring(0, s.length() - 4);
            String glyph = coin.length() <= 3 ? coin : coin.substring(0, 3);
            return new Instrument(
                    s, coin, coin, "$",
                    Instrument.AssetClass.CRYPTO, Instrument.PriceStyle.USD, 2,
                    glyph, 0xFFF59E0B, "암호화폐");
        }
        // Indices: e.g., ^N225, ^HSI, ^FTSE
        if (s.startsWith("^")) {
            String clean = s.length() > 1 ? s.substring(1) : s;
            String glyph = clean.length() <= 3 ? clean : clean.substring(0, 2);
            return new Instrument(
                    s, clean, clean + " 지수", "pt",
                    Instrument.AssetClass.INDEX, Instrument.PriceStyle.POINTS, 2,
                    glyph, 0xFF0284C7, "지수");
        }
        // Korean equities: e.g., 005930.KS, 035720.KQ
        if (s.endsWith(".KS") || s.endsWith(".KQ")) {
            String code = s.substring(0, s.length() - 3);
            String kr = EQUITY_KOREAN_NAMES.getOrDefault(s, code);
            return new Instrument(
                    s, code, kr, "₩",
                    Instrument.AssetClass.EQUITY, Instrument.PriceStyle.KRW, 0,
                    "₩", 0xFF334155, "주식");
        }
        // Japanese equities: e.g., 7203.T
        if (s.endsWith(".T")) {
            String code = s.substring(0, s.length() - 2);
            return new Instrument(
                    s, code, code, "¥",
                    Instrument.AssetClass.EQUITY, Instrument.PriceStyle.JPY, 0,
                    "¥", 0xFF334155, "주식");
        }
        return unknownEquity(s);
    }

    private static Instrument unknownEquity(String s) {
        String glyph = s.isEmpty() ? "?" : s.substring(0, 1);
        String kr = EQUITY_KOREAN_NAMES.getOrDefault(s, "");
        return new Instrument(
                s, s, kr, "$",
                Instrument.AssetClass.EQUITY, Instrument.PriceStyle.USD, 2,
                glyph, 0xFF64748B, "주식");
    }
}
