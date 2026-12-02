package app.telemetry.market.widget;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;

import app.telemetry.market.quote.InstrumentCatalog;

public final class WidgetPrefs {
    public static final int GROUP_STANDBY = 0;
    public static final int GROUP_1 = 1;
    public static final int GROUP_2 = 2;
    public static final int GROUP_3 = 3;
    public static final int GROUP_COUNT = 3;

    public static final String[] DEFAULT_GROUP_1 = {"GOOGL", "META", "AMZN", "UNH"};
    public static final String[] DEFAULT_GROUP_2 = {"HG=F", "GC=F", "CL=F", "^TNX"};
    public static final String[] DEFAULT_GROUP_3 = {"^GSPC", "^IXIC", "^VIX", "KRW=X"};
    public static final String[] DEFAULT_GROUP_NAMES = {"개별주", "원자재·지표", "지수·환율"};

    public static final String[] CHART_RANGES = {"1d", "5d", "1mo", "3mo", "6mo", "1y"};
    public static final String[] CHART_RANGE_LABELS = {"1일", "5일", "1개월", "3개월", "6개월", "1년"};

    public int activeGroup = GROUP_1;
    public String[][] groupTickers = new String[][]{
            DEFAULT_GROUP_1.clone(),
            DEFAULT_GROUP_2.clone(),
            DEFAULT_GROUP_3.clone()
    };
    public String[] groupNames = DEFAULT_GROUP_NAMES.clone();
    public String[] groupChartRanges = new String[]{"1d", "1d", "1d"};

    /** Always kept in sync with {@link #activeTickers()}. */
    public String[] tickers = DEFAULT_GROUP_1.clone();

    public String opacityMode = "translucent";
    public float customOpacity = 0.30f;
    public String theme = "market";
    public String size = "compact";
    public float fontScale = 1f;
    public float tickerScale = 1.25f;
    public boolean showSparklines = true;
    public boolean showSlogan = false;
    public boolean showBorder = false;
    public boolean showLogos = true;
    public boolean showLiveBadge = true;
    public boolean showHeader = false;
    public boolean glassOn = true;
    public String glassStyle = "frost";
    public String cornerStyle = "round";
    public String fontWeight = "bold";
    public boolean hideMoveWhenClosed = true;
    public boolean showSessionClock = true;
    public float clockScale = 1f;
    public float clockShift = 0.35f;
    public int decimals = 2;
    public String textTone = "light";
    public boolean textHalo = true;
    public boolean showDividers = true;
    public float marqueeSpeed = 1f;
    public String alignH = "left";
    public String alignV = "center";

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences("telemetry_widget", Context.MODE_PRIVATE);
    }

    public boolean isStandby() {
        return activeGroup == GROUP_STANDBY;
    }

    public String[] activeTickers() {
        if (activeGroup < GROUP_1 || activeGroup > GROUP_COUNT) return new String[0];
        String[] list = groupTickers[activeGroup - 1];
        return list == null ? new String[0] : list;
    }

    public String activeChartRange() {
        if (activeGroup < GROUP_1 || activeGroup > GROUP_COUNT) return "1d";
        return chartRangeOfGroup(activeGroup);
    }

    public String chartRangeOfGroup(int group) {
        if (group < GROUP_1 || group > GROUP_COUNT) return "1d";
        return normalizeChartRange(groupChartRanges[group - 1]);
    }

    public void setGroupChartRange(int group, String range) {
        if (group < GROUP_1 || group > GROUP_COUNT) return;
        groupChartRanges[group - 1] = normalizeChartRange(range);
    }

    public static String normalizeChartRange(String range) {
        if (range == null) return "1d";
        for (String r : CHART_RANGES) {
            if (r.equals(range)) return r;
        }
        return "1d";
    }

    public static String chartRangeLabel(String range) {
        String norm = normalizeChartRange(range);
        for (int i = 0; i < CHART_RANGES.length; i++) {
            if (CHART_RANGES[i].equals(norm)) return CHART_RANGE_LABELS[i];
        }
        return "1일";
    }

    public String[] tickersOfGroup(int group) {
        if (group < GROUP_1 || group > GROUP_COUNT) return new String[0];
        String[] list = groupTickers[group - 1];
        return list == null ? defaultTickersOf(group) : list;
    }

    public void setGroupTickers(int group, String[] list) {
        if (group < GROUP_1 || group > GROUP_COUNT) return;
        groupTickers[group - 1] = list == null ? new String[0] : list.clone();
        syncActiveTickers();
    }

    public String groupName(int group) {
        if (group == GROUP_STANDBY) return "미사용";
        if (group < GROUP_1 || group > GROUP_COUNT) return "";
        String n = groupNames[group - 1];
        if (n == null || n.trim().isEmpty()) return DEFAULT_GROUP_NAMES[group - 1];
        return n.trim();
    }

    public void setGroupName(int group, String name) {
        if (group < GROUP_1 || group > GROUP_COUNT) return;
        String clean = name == null ? "" : name.trim();
        groupNames[group - 1] = clean.isEmpty() ? DEFAULT_GROUP_NAMES[group - 1] : clean;
    }

    public String groupTabLabel(int group) {
        if (group == GROUP_STANDBY) return "미사용";
        return "그룹 " + group;
    }

    public String groupBadgeLabel() {
        if (isStandby()) return "관망 중";
        return "G" + activeGroup + " · " + groupName(activeGroup);
    }

    public void syncActiveTickers() {
        this.tickers = activeTickers().clone();
    }

    public static String[] defaultTickersOf(int group) {
        if (group == GROUP_2) return DEFAULT_GROUP_2.clone();
        if (group == GROUP_3) return DEFAULT_GROUP_3.clone();
        return DEFAULT_GROUP_1.clone();
    }

    public static int clampGroup(int group) {
        return Math.max(GROUP_STANDBY, Math.min(GROUP_COUNT, group));
    }

    public static WidgetPrefs load(Context ctx, int appWidgetId) {
        SharedPreferences sp = prefs(ctx);
        String raw = sp.getString(key(appWidgetId), sp.getString("default", null));
        return fromJson(raw);
    }

    public static WidgetPrefs fromJson(String raw) {
        WidgetPrefs p = new WidgetPrefs();
        if (raw == null || raw.isEmpty()) {
            p.syncActiveTickers();
            return p;
        }
        try {
            JSONObject o = new JSONObject(raw);

            // Migrate legacy single-list prefs into Group 1 seamlessly.
            JSONArray legacyTickers = o.optJSONArray("tickers");
            String[] parsedLegacy = parseJsonSymbolArray(legacyTickers);

            JSONArray groupsArr = o.optJSONArray("groups");
            if (groupsArr != null && groupsArr.length() > 0) {
                for (int i = 0; i < GROUP_COUNT; i++) {
                    JSONArray ga = i < groupsArr.length() ? groupsArr.optJSONArray(i) : null;
                    String[] parsed = parseJsonSymbolArray(ga);
                    if (parsed.length > 0) {
                        p.groupTickers[i] = parsed;
                    }
                }
            } else if (parsedLegacy.length > 0) {
                p.groupTickers[0] = parsedLegacy;
            }

            JSONArray namesArr = o.optJSONArray("groupNames");
            if (namesArr != null) {
                for (int i = 0; i < GROUP_COUNT && i < namesArr.length(); i++) {
                    p.setGroupName(i + 1, namesArr.optString(i, DEFAULT_GROUP_NAMES[i]));
                }
            }

            JSONArray rangesArr = o.optJSONArray("groupRanges");
            if (rangesArr != null) {
                for (int i = 0; i < GROUP_COUNT && i < rangesArr.length(); i++) {
                    p.setGroupChartRange(i + 1, rangesArr.optString(i, "1d"));
                }
            }

            p.activeGroup = clampGroup(o.optInt("activeGroup", GROUP_1));
            p.syncActiveTickers();

            p.opacityMode = o.optString("opacityMode", p.opacityMode);
            p.customOpacity = (float) o.optDouble("customOpacity", p.customOpacity);
            p.theme = o.optString("theme", p.theme);
            p.size = o.optString("size", p.size);
            p.fontScale = (float) o.optDouble("fontScale", p.fontScale);
            p.tickerScale = (float) o.optDouble("tickerScale", Math.max(1.2, p.fontScale));
            p.showSparklines = o.optBoolean("showSparklines", true);
            p.showSlogan = o.optBoolean("showSlogan", false);
            p.showBorder = o.optBoolean("showBorder", false);
            p.showLogos = o.optBoolean("showLogos", true);
            p.showLiveBadge = o.optBoolean("showLiveBadge", true);
            p.showHeader = o.optBoolean("showHeader", false);
            p.glassOn = o.optBoolean("glassOn", true);
            p.glassStyle = o.optString("glassStyle", "frost");
            p.cornerStyle = o.optString("cornerStyle", "round");
            p.fontWeight = o.optString("fontWeight", "bold");
            p.hideMoveWhenClosed = o.optBoolean("hideMoveWhenClosed", true);
            p.showSessionClock = o.optBoolean("showSessionClock", true);
            p.clockScale = (float) o.optDouble("clockScale", 1);
            p.clockShift = (float) o.optDouble("clockShift", 0.35);
            if (o.has("decimals")) p.decimals = o.optInt("decimals", 2);
            else if (o.optBoolean("hideDecimals", false)) p.decimals = 0;
            else p.decimals = 2;
            p.textTone = o.optString("textTone", "light");
            p.textHalo = o.optBoolean("textHalo", true);
            p.showDividers = o.optBoolean("showDividers", true);
            p.alignH = o.optString("alignH", "left");
            p.alignV = o.optString("alignV", "center");
            p.marqueeSpeed = (float) o.optDouble("marqueeSpeed", o.optDouble("flowSpeed", 200) / 160.0);
        } catch (Exception ignored) {
            p.syncActiveTickers();
        }
        return p;
    }

    public String toJson() {
        try {
            syncActiveTickers();
            JSONObject o = new JSONObject();
            o.put("activeGroup", clampGroup(activeGroup));

            JSONArray groupsArr = new JSONArray();
            for (int i = 0; i < GROUP_COUNT; i++) {
                JSONArray ga = new JSONArray();
                String[] list = groupTickers[i] == null ? defaultTickersOf(i + 1) : groupTickers[i];
                for (String s : list) ga.put(s);
                groupsArr.put(ga);
            }
            o.put("groups", groupsArr);

            JSONArray namesArr = new JSONArray();
            for (int i = 0; i < GROUP_COUNT; i++) namesArr.put(groupName(i + 1));
            o.put("groupNames", namesArr);

            JSONArray rangesArr = new JSONArray();
            for (int i = 0; i < GROUP_COUNT; i++) rangesArr.put(chartRangeOfGroup(i + 1));
            o.put("groupRanges", rangesArr);

            JSONArray t = new JSONArray();
            for (String s : tickers) t.put(s);
            o.put("tickers", t);

            o.put("opacityMode", opacityMode);
            o.put("customOpacity", customOpacity);
            o.put("theme", theme);
            o.put("size", size);
            o.put("fontScale", fontScale);
            o.put("tickerScale", tickerScale);
            o.put("showSparklines", showSparklines);
            o.put("showSlogan", showSlogan);
            o.put("showBorder", showBorder);
            o.put("showLogos", showLogos);
            o.put("showLiveBadge", showLiveBadge);
            o.put("showHeader", showHeader);
            o.put("glassOn", glassOn);
            o.put("glassStyle", glassStyle);
            o.put("cornerStyle", cornerStyle);
            o.put("fontWeight", fontWeight);
            o.put("hideMoveWhenClosed", hideMoveWhenClosed);
            o.put("showSessionClock", showSessionClock);
            o.put("clockScale", clockScale);
            o.put("clockShift", clockShift);
            o.put("decimals", decimals);
            o.put("textTone", textTone);
            o.put("textHalo", textHalo);
            o.put("showDividers", showDividers);
            o.put("alignH", alignH);
            o.put("alignV", alignV);
            o.put("marqueeSpeed", marqueeSpeed);
            return o.toString();
        } catch (Exception ignored) {
            return "{}";
        }
    }

    public void save(Context ctx, int appWidgetId) {
        saveAndSync(ctx, appWidgetId);
    }

    /**
     * Persists settings synchronously via commit() and keeps App (w_0), default,
     * and placed home-screen widgets consistent so edits take effect on the first save.
     */
    public void saveAndSync(Context ctx, int appWidgetId) {
        String json = toJson();
        SharedPreferences sp = prefs(ctx);
        SharedPreferences.Editor ed = sp.edit();
        ed.putString(key(appWidgetId), json);
        ed.putString(key(0), json);
        ed.putString("default", json);

        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            Class<?>[] providers = {TelemetryWidgetProvider.class, SlimWidgetProvider.class, Wide4WidgetProvider.class};
            for (Class<?> cls : providers) {
                int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, cls));
                if (ids == null) continue;
                for (int id : ids) {
                    if (appWidgetId == 0 || id == appWidgetId) {
                        // Editing from App (id==0) applies to all placed widgets; editing a widget updates itself.
                        ed.putString(key(id), json);
                    } else {
                        // Other placed widgets keep their own visual styling while sharing Groups 1-3 definitions.
                        WidgetPrefs other = fromJson(sp.getString(key(id), json));
                        for (int g = 1; g <= GROUP_COUNT; g++) {
                            other.setGroupTickers(g, tickersOfGroup(g));
                            other.setGroupName(g, groupName(g));
                            other.setGroupChartRange(g, chartRangeOfGroup(g));
                        }
                        other.syncActiveTickers();
                        ed.putString(key(id), other.toJson());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        ed.commit();
    }

    /**
     * Switches the active group (0 = standby, 1..3 = group 1..3) for default settings
     * and every currently placed widget instance synchronously.
     */
    public static void switchActiveGroupForAll(Context ctx, int group) {
        int clamped = clampGroup(group);
        SharedPreferences sp = prefs(ctx);
        SharedPreferences.Editor ed = sp.edit();

        WidgetPrefs def = load(ctx, 0);
        def.activeGroup = clamped;
        def.syncActiveTickers();
        String defJson = def.toJson();
        ed.putString(key(0), defJson);
        ed.putString("default", defJson);

        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            Class<?>[] providers = {TelemetryWidgetProvider.class, SlimWidgetProvider.class, Wide4WidgetProvider.class};
            for (Class<?> cls : providers) {
                int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, cls));
                if (ids == null) continue;
                for (int id : ids) {
                    WidgetPrefs wp = load(ctx, id);
                    wp.activeGroup = clamped;
                    wp.syncActiveTickers();
                    ed.putString(key(id), wp.toJson());
                }
            }
        } catch (Throwable ignored) {
        }
        ed.commit();
    }

    /**
     * Returns true if at least one placed widget is active (not in standby mode).
     */
    public static boolean anyWidgetActive(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            Class<?>[] providers = {TelemetryWidgetProvider.class, SlimWidgetProvider.class, Wide4WidgetProvider.class};
            for (Class<?> cls : providers) {
                for (int id : mgr.getAppWidgetIds(new ComponentName(ctx, cls))) {
                    WidgetPrefs wp = load(ctx, id);
                    if (!wp.isStandby() && wp.activeTickers().length > 0) return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static String[] parseJsonSymbolArray(JSONArray arr) {
        if (arr == null || arr.length() == 0) return new String[0];
        int cap = Math.min(InstrumentCatalog.MAX_TICKERS, arr.length());
        String[] tmp = new String[cap];
        int count = 0;
        for (int i = 0; i < cap; i++) {
            String raw = arr.optString(i, "");
            String resolved = InstrumentCatalog.resolveSymbol(raw);
            if (resolved != null) {
                boolean dup = false;
                for (int j = 0; j < count; j++) {
                    if (tmp[j].equals(resolved)) {
                        dup = true;
                        break;
                    }
                }
                if (!dup) tmp[count++] = resolved;
            }
        }
        return Arrays.copyOf(tmp, count);
    }

    public static void delete(Context ctx, int appWidgetId) {
        prefs(ctx).edit()
                .remove(key(appWidgetId))
                .remove("story_" + appWidgetId)
                .remove("off_" + appWidgetId)
                .remove("mq_s_" + appWidgetId)
                .remove("off_t_" + appWidgetId)
                .remove("sz_w_" + appWidgetId)
                .remove("sz_h_" + appWidgetId)
                .remove("sz_d_" + appWidgetId)
                .apply();
    }

    public static float offsetOf(Context ctx, int appWidgetId) {
        return prefs(ctx).getFloat("off_" + appWidgetId, 0f);
    }

    public static void putOffset(Context ctx, int appWidgetId, float offset) {
        prefs(ctx).edit().putFloat("off_" + appWidgetId, offset).apply();
    }

    public static long marqueeStart(Context ctx, int appWidgetId) {
        return prefs(ctx).getLong("mq_s_" + appWidgetId, 0L);
    }

    public static void putMarqueeStart(Context ctx, int appWidgetId, long at) {
        prefs(ctx).edit().putLong("mq_s_" + appWidgetId, at).commit();
    }

    public static long lastMarqueeAt(Context ctx, int appWidgetId) {
        return prefs(ctx).getLong("off_t_" + appWidgetId, 0L);
    }

    public static void putMarqueeAt(Context ctx, int appWidgetId, long at) {
        prefs(ctx).edit().putLong("off_t_" + appWidgetId, at).apply();
    }

    public static final int[] REFRESH_CHOICES = {1, 2, 5, 10, 15, 30, 60};

    public static int refreshMinutes(Context ctx) {
        int m = prefs(ctx).getInt("refreshMin", 5);
        for (int v : REFRESH_CHOICES) if (v == m) return v;
        return 5;
    }

    public static int refreshIndex(int minutes) {
        for (int i = 0; i < REFRESH_CHOICES.length; i++) {
            if (REFRESH_CHOICES[i] == minutes) return i;
        }
        return 2;
    }

    public static String refreshLabel(int minutes) {
        if (minutes >= 60) return "시세 갱신 " + (minutes / 60) + "시간";
        return "시세 갱신 " + minutes + "분";
    }

    public static void saveRefreshMinutes(Context ctx, int minutes) {
        prefs(ctx).edit().putInt("refreshMin", minutes).commit();
    }

    private static String key(int id) {
        return "w_" + id;
    }

    public static void saveSize(Context ctx, int appWidgetId, int w, int h, float density) {
        prefs(ctx).edit()
                .putInt("sz_w_" + appWidgetId, w)
                .putInt("sz_h_" + appWidgetId, h)
                .putInt("sz_d_" + appWidgetId, Float.floatToIntBits(density))
                .apply();
    }

    public static int[] sizeOf(Context ctx, int appWidgetId) {
        return new int[]{
                prefs(ctx).getInt("sz_w_" + appWidgetId, 720),
                prefs(ctx).getInt("sz_h_" + appWidgetId, 180),
                prefs(ctx).getInt("sz_d_" + appWidgetId, Float.floatToIntBits(3f))
        };
    }

    public float alpha() {
        if (!glassOn) return 0f;
        return configuredAlpha();
    }

    /**
     * Configured opacity percentage (0-90) independent of glassOn toggle,
     * so unchecking and re-checking glass never resets opacity to 0%.
     */
    public int sliderOpacityPct() {
        return Math.max(0, Math.min(90, Math.round(configuredAlpha() * 100f)));
    }

    private float configuredAlpha() {
        switch (opacityMode) {
            case "transparent":
                return 0.05f;
            case "solid":
                return 0.82f;
            case "custom":
                return Math.max(0f, Math.min(0.9f, customOpacity));
            default:
                switch (glassStyle) {
                    case "mist":
                        return 0.16f;
                    case "tint":
                        return 0.38f;
                    case "dark":
                        return 0.42f;
                    case "milk":
                        return 0.52f;
                    case "clear":
                        return 0.08f;
                    case "night":
                        return 0.55f;
                    case "edge":
                        return 0.04f;
                    default:
                        return 0.30f;
                }
        }
    }

    public float cornerPx(float density, float contentH) {
        switch (cornerStyle) {
            case "square":
                return 4f * density;
            case "soft":
                return 12f * density;
            case "pill":
                return contentH / 2f;
            default:
                return 22f * density;
        }
    }

    public boolean darkText() {
        return !"light".equals(textTone);
    }
}
