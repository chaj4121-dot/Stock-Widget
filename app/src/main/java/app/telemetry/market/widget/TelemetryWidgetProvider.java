package app.telemetry.market.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import app.telemetry.market.R;
import app.telemetry.market.config.ConfigActivity;
import app.telemetry.market.quote.Quote;
import app.telemetry.market.quote.QuoteCache;
import app.telemetry.market.quote.QuoteFetcher;
import app.telemetry.market.work.MarqueeScheduler;
import app.telemetry.market.work.QuoteScheduler;

public class TelemetryWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_REFRESH = "app.telemetry.market.ACTION_REFRESH";

    /**
     * Monotonic refresh generation. Any older in-flight network fetch whose generation
     * no longer matches drops its result instead of overwriting newer user settings.
     */
    private static final AtomicInteger REFRESH_GEN = new AtomicInteger(0);

    private static final ExecutorService IO = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "widget-io");
        t.setDaemon(true);
        return t;
    });

    @Override
    public void onEnabled(Context context) {
        QuoteScheduler.ensure(context);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        QuoteScheduler.ensure(context);
        if (ids == null || ids.length == 0) return;
        PendingResult pending = goAsync();
        final Context app = context.getApplicationContext();
        final int[] copy = ids.clone();
        IO.execute(() -> {
            try {
                refreshIdsSync(app, copy);
            } finally {
                if (pending != null) pending.finish();
            }
        });
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle newOptions) {
        updateOne(context, manager, id, false);
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        if (ids != null) {
            for (int id : ids) WidgetPrefs.delete(context, id);
        }
        if (!MarqueeScheduler.anyActive(context)) MarqueeScheduler.stop(context);
        QuoteScheduler.ensure(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent == null ? null : intent.getAction();
        if (ACTION_REFRESH.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            PendingResult pending = goAsync();
            final Context app = context.getApplicationContext();
            IO.execute(() -> {
                try {
                    refreshAllSync(app);
                    QuoteScheduler.ensure(app);
                } finally {
                    if (pending != null) pending.finish();
                }
            });
        }
    }

    /**
     * Immediately repaints every placed widget synchronously from cached quotes + freshly
     * committed settings (so home-screen changes apply on the very first save), then kicks
     * off a non-blocking network refresh guarded by {@link #REFRESH_GEN}.
     */
    public static void applyAndRefreshAll(Context context) {
        final Context app = context.getApplicationContext();
        final int[] ids = allPlacedWidgetIds(app);
        final int gen = REFRESH_GEN.incrementAndGet();
        if (ids.length == 0) return;

        final Map<String, Set<String>> symbolsByRange = pushCachedIds(app, ids);
        if (symbolsByRange.isEmpty()) return;

        IO.execute(() -> {
            fetchAndPushFresh(app, ids, symbolsByRange, gen);
            QuoteScheduler.ensure(app);
        });
    }

    /**
     * Immediate paint + async network refresh for all placed widgets (e.g. from UI actions).
     */
    public static void updateAll(Context context) {
        applyAndRefreshAll(context);
    }

    /**
     * Synchronous, deduplicated batch refresh of every placed widget across all 3 providers.
     * Safe to invoke from background worker threads and BroadcastReceiver goAsync() blocks.
     */
    public static void refreshAllSync(Context context) {
        Context app = context.getApplicationContext();
        int[] ids = allPlacedWidgetIds(app);
        if (ids.length == 0) return;
        refreshIdsSync(app, ids);
    }

    private static int[] allPlacedWidgetIds(Context app) {
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        List<Integer> allIds = new ArrayList<>();
        Class<?>[] providers = {TelemetryWidgetProvider.class, SlimWidgetProvider.class, Wide4WidgetProvider.class};
        for (Class<?> cls : providers) {
            int[] ids = manager.getAppWidgetIds(new ComponentName(app, cls));
            if (ids != null) {
                for (int id : ids) allIds.add(id);
            }
        }
        int[] arr = new int[allIds.size()];
        for (int i = 0; i < allIds.size(); i++) arr[i] = allIds.get(i);
        return arr;
    }

    private static void refreshIdsSync(Context app, int[] ids) {
        if (ids == null || ids.length == 0) return;
        final int gen = REFRESH_GEN.incrementAndGet();
        Map<String, Set<String>> symbolsByRange = pushCachedIds(app, ids);
        if (symbolsByRange.isEmpty()) return;
        fetchAndPushFresh(app, ids, symbolsByRange, gen);
    }

    private static Map<String, Set<String>> pushCachedIds(Context app, int[] ids) {
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        DisplayMetrics dm = app.getResources().getDisplayMetrics();
        Map<String, Set<String>> symbolsByRange = new java.util.LinkedHashMap<>();
        boolean needLegacyMarquee = false;
        List<Quote> cachedAll = QuoteCache.load(app);

        for (int id : ids) {
            WidgetPrefs prefs = WidgetPrefs.load(app, id);
            int[] wh = sizePx(manager, id, dm);
            WidgetPrefs.saveSize(app, id, wh[0], wh[1], dm.density);

            float offset = WidgetPrefs.offsetOf(app, id);
            PendingIntent cfgPi = activityPi(app, ConfigActivity.class, id, id);
            if (prefs.isStandby()) {
                push(app, manager, id, wh[0], wh[1], dm.density, prefs, Collections.emptyList(), cfgPi, false, offset);
            } else {
                String[] active = prefs.activeTickers();
                String range = prefs.activeChartRange();
                if (Build.VERSION.SDK_INT < 31 && active.length > 4) needLegacyMarquee = true;
                symbolsByRange.computeIfAbsent(range, k -> new LinkedHashSet<>()).addAll(Arrays.asList(active));
                List<Quote> cached = QuoteCache.merge(active, null, cachedAll, range);
                push(app, manager, id, wh[0], wh[1], dm.density, prefs, cached, cfgPi, false, offset);
            }
        }

        if (Build.VERSION.SDK_INT >= 31) MarqueeScheduler.stop(app);
        else if (needLegacyMarquee) MarqueeScheduler.start(app);
        else if (!MarqueeScheduler.anyActive(app)) MarqueeScheduler.stop(app);

        return symbolsByRange;
    }

    private static void fetchAndPushFresh(
            Context app, int[] ids, Map<String, Set<String>> symbolsByRange, int gen) {
        List<Quote> allFresh = new ArrayList<>();
        for (Map.Entry<String, Set<String>> entry : symbolsByRange.entrySet()) {
            if (gen != REFRESH_GEN.get()) return;
            Set<String> syms = entry.getValue();
            if (syms.isEmpty()) continue;
            List<Quote> fetched = QuoteFetcher.fetch(syms.toArray(new String[0]), entry.getKey());
            if (!fetched.isEmpty()) {
                QuoteCache.save(app, fetched);
                allFresh.addAll(fetched);
            }
        }
        if (gen != REFRESH_GEN.get()) return;

        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        DisplayMetrics dm = app.getResources().getDisplayMetrics();
        List<Quote> latestAll = QuoteCache.load(app);

        // Reload fresh WidgetPrefs for each widget so concurrent setting saves are never overwritten.
        for (int id : ids) {
            if (gen != REFRESH_GEN.get()) return;
            WidgetPrefs prefs = WidgetPrefs.load(app, id);
            if (prefs.isStandby()) continue;
            int[] wh = sizePx(manager, id, dm);
            float offset = WidgetPrefs.offsetOf(app, id);
            PendingIntent cfgPi = activityPi(app, ConfigActivity.class, id, id);
            List<Quote> merged = QuoteCache.merge(prefs.activeTickers(), allFresh, latestAll, prefs.activeChartRange());
            if (gen != REFRESH_GEN.get()) return;
            push(app, manager, id, wh[0], wh[1], dm.density, prefs, merged, cfgPi, true, offset);
        }
    }

    public static void updateOne(Context context, AppWidgetManager manager, int id) {
        updateOne(context, manager, id, true);
    }

    public static void updateOne(Context context, AppWidgetManager manager, int id, boolean network) {
        Context app = context.getApplicationContext();
        WidgetPrefs prefs = WidgetPrefs.load(app, id);
        float marqueeOffset = WidgetPrefs.offsetOf(app, id);
        String[] active = prefs.activeTickers();
        String range = prefs.activeChartRange();
        if (Build.VERSION.SDK_INT >= 31) MarqueeScheduler.stop(app);
        else if (!prefs.isStandby() && active.length > 4) MarqueeScheduler.start(app);

        DisplayMetrics dm = app.getResources().getDisplayMetrics();
        int[] wh = sizePx(manager, id, dm);
        int w = wh[0];
        int h = wh[1];
        WidgetPrefs.saveSize(app, id, w, h, dm.density);
        PendingIntent cfgPi = activityPi(app, ConfigActivity.class, id, id);

        if (prefs.isStandby()) {
            push(app, manager, id, w, h, dm.density, prefs, Collections.emptyList(), cfgPi, false, marqueeOffset);
            return;
        }

        List<Quote> cached = QuoteCache.merge(active, null, QuoteCache.load(app), range);
        push(app, manager, id, w, h, dm.density, prefs, cached, cfgPi, false, marqueeOffset);

        if (!network) return;
        final int gen = REFRESH_GEN.get();
        final int fw = w;
        final int fh = h;
        final float density = dm.density;
        IO.execute(() -> {
            List<Quote> fresh = QuoteFetcher.fetch(active, range);
            if (!fresh.isEmpty()) QuoteCache.save(app, fresh);
            if (gen != REFRESH_GEN.get()) return;
            WidgetPrefs latestPrefs = WidgetPrefs.load(app, id);
            if (latestPrefs.isStandby()) return;
            List<Quote> merged = QuoteCache.merge(
                    latestPrefs.activeTickers(), fresh, QuoteCache.load(app), latestPrefs.activeChartRange());
            if (gen != REFRESH_GEN.get()) return;
            push(app, manager, id, fw, fh, density, latestPrefs, merged, cfgPi, true, marqueeOffset);
        });
    }

    private static int[] sizePx(AppWidgetManager manager, int id, DisplayMetrics dm) {
        Bundle opts = manager.getAppWidgetOptions(id);
        int minW = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 360);
        int maxW = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minW);
        int minH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 56);
        int maxH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minH);
        int dpW = Math.max(minW, maxW);
        int dpH = Math.max(minH, maxH);
        int w = Math.max(640, Math.min(1600, Math.round(dpW * dm.density)));
        int h = Math.max(100, Math.min(400, Math.round(Math.max(40, dpH) * dm.density)));
        return new int[]{w, h};
    }

    private static PendingIntent activityPi(Context context, Class<?> cls, int widgetId, int request) {
        Intent i = new Intent(context, cls);
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(
                context, request, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void push(
            Context context, AppWidgetManager manager, int id,
            int w, int h, float density, WidgetPrefs prefs, List<Quote> quotes,
            PendingIntent cfgPi, boolean networkLogos, float marqueeOffset) {
        try {
            String[] active = prefs.activeTickers();
            boolean standby = prefs.isStandby();
            boolean flow = !standby && active.length > 4 && Build.VERSION.SDK_INT >= 31;
            boolean slim = halfBar(manager, id, prefs);
            Map<String, Bitmap> logos = new HashMap<>();
            if (!standby && prefs.showLogos) {
                int size = flow
                        ? TapeComposer.logoPx(prefs, density, slim)
                        : Math.max(48, Math.round(28f * density));
                Set<String> need = new LinkedHashSet<>(Arrays.asList(active));
                if (quotes != null) {
                    for (Quote q : quotes) {
                        if (q != null && q.symbol != null && !q.symbol.isEmpty()) need.add(q.symbol);
                    }
                }
                logos = LogoCache.prefetch(context, need, size, networkLogos);
            }

            Bitmap bmp = WidgetRenderer.render(w, h, density, prefs, quotes, logos, null, slim, marqueeOffset, flow);
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_telemetry);
            views.setImageViewBitmap(R.id.widget_bitmap, bmp);
            views.removeAllViews(R.id.widget_tape_slot);

            if (flow && prefs.showSessionClock) {
                Bitmap clock = WidgetRenderer.clockBitmap(prefs, density);
                views.setImageViewBitmap(R.id.widget_clock, clock);
                int room = Math.max(0, h - (clock == null ? 0 : clock.getHeight()));
                int shift = Math.round(Math.max(0f, Math.min(1f, prefs.clockShift)) * room);
                views.setViewPadding(R.id.widget_clock, 0, shift, 0, 0);
                views.setViewVisibility(R.id.widget_clock, View.VISIBLE);
            } else {
                views.setViewVisibility(R.id.widget_clock, View.GONE);
            }

            if (flow) {
                int viewport = Math.max(1, w - Math.round(16f * density));
                TapeComposer.Tape tape = TapeComposer.compose(prefs, quotes, logos, density, viewport, slim);
                RemoteViews host = new RemoteViews(context.getPackageName(), TapeComposer.layoutRes(tape.durationMs));
                host.setImageViewBitmap(R.id.widget_tape, tape.bitmap);
                host.setViewLayoutWidth(R.id.widget_tape, tape.widthPx, TypedValue.COMPLEX_UNIT_PX);
                host.setViewLayoutHeight(R.id.widget_tape, tape.heightPx, TypedValue.COMPLEX_UNIT_PX);
                host.setViewPadding(R.id.widget_tape_host, 0, tape.padTopPx, 0, 0);
                views.addView(R.id.widget_tape_slot, host);
            }
            views.setOnClickPendingIntent(R.id.widget_root, cfgPi);
            views.setOnClickPendingIntent(R.id.widget_tape_slot, cfgPi);
            manager.updateAppWidget(id, views);
        } catch (Throwable t) {
            try {
                Bitmap bmp = Bitmap.createBitmap(Math.max(480, w), Math.max(120, h), Bitmap.Config.ARGB_8888);
                android.graphics.Canvas c = new android.graphics.Canvas(bmp);
                c.drawColor(Color.argb(150, 6, 16, 24));
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                p.setColor(Color.WHITE);
                p.setTextSize(34);
                String[] active = prefs.activeTickers();
                String line = prefs.isStandby()
                        ? "관망 중"
                        : (active.length == 0 ? "Market Telemetry" : String.join("   ", active));
                c.drawText(line, 24, Math.max(70, h / 2f), p);
                RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_telemetry);
                views.setImageViewBitmap(R.id.widget_bitmap, bmp);
                views.setOnClickPendingIntent(R.id.widget_root, cfgPi);
                manager.updateAppWidget(id, views);
            } catch (Throwable ignored) {
            }
        }
    }

    static boolean halfBar(AppWidgetManager manager, int id, WidgetPrefs prefs) {
        if ("compact".equals(prefs.size)) return true;
        try {
            AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
            if (info != null && info.provider != null) {
                String name = info.provider.getClassName();
                return name != null && name.contains("Slim");
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
