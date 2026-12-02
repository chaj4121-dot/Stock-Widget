package app.telemetry.market;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.telemetry.market.config.ConfigActivity;
import app.telemetry.market.quote.Instrument;
import app.telemetry.market.quote.InstrumentCatalog;
import app.telemetry.market.quote.PriceFormatter;
import app.telemetry.market.quote.Quote;
import app.telemetry.market.quote.QuoteCache;
import app.telemetry.market.quote.QuoteFetcher;
import app.telemetry.market.quote.SessionClock;
import app.telemetry.market.widget.LogoCache;
import app.telemetry.market.widget.TelemetryWidgetProvider;
import app.telemetry.market.widget.WidgetPrefs;
import app.telemetry.market.work.QuoteScheduler;

public class MainActivity extends AppCompatActivity {
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "main-dashboard");
        t.setDaemon(true);
        return t;
    });

    private int loadGeneration = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Button open = findViewById(R.id.open_config);
        open.setOnClickListener(v -> startActivity(new Intent(this, ConfigActivity.class)));

        findViewById(R.id.btn_refresh).setOnClickListener(v -> {
            TelemetryWidgetProvider.updateAll(this);
            reloadDashboard(true);
        });

        findViewById(R.id.main_tab_standby).setOnClickListener(v -> switchMode(WidgetPrefs.GROUP_STANDBY));
        findViewById(R.id.main_tab_group1).setOnClickListener(v -> switchMode(WidgetPrefs.GROUP_1));
        findViewById(R.id.main_tab_group2).setOnClickListener(v -> switchMode(WidgetPrefs.GROUP_2));
        findViewById(R.id.main_tab_group3).setOnClickListener(v -> switchMode(WidgetPrefs.GROUP_3));
    }

    @Override
    protected void onResume() {
        super.onResume();
        reloadDashboard(true);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private void switchMode(int group) {
        WidgetPrefs.switchActiveGroupForAll(this, group);
        TelemetryWidgetProvider.updateAll(this);
        QuoteScheduler.ensure(this);
        reloadDashboard(group != WidgetPrefs.GROUP_STANDBY);
    }

    private void reloadDashboard(boolean fetchNetwork) {
        WidgetPrefs prefs = WidgetPrefs.load(this, 0);
        updateHeader(prefs);
        updateTabs(prefs);

        if (prefs.isStandby()) {
            renderStandbyCard();
            return;
        }

        String[] active = prefs.activeTickers();
        String range = prefs.activeChartRange();
        List<Quote> cached = QuoteCache.merge(active, null, QuoteCache.load(this), range);
        renderQuoteCards(prefs, active, cached, new LinkedHashMap<>());

        if (!fetchNetwork || active.length == 0) return;

        final int gen = ++loadGeneration;
        final int logoSize = Math.max(72, Math.round(getResources().getDisplayMetrics().density * 34f));
        executor.execute(() -> {
            List<Quote> fresh = QuoteFetcher.fetch(active, range);
            if (!fresh.isEmpty()) QuoteCache.save(MainActivity.this, fresh);
            List<Quote> merged = QuoteCache.merge(active, fresh, QuoteCache.load(MainActivity.this), range);
            Map<String, Bitmap> logos = LogoCache.prefetch(MainActivity.this, Arrays.asList(active), logoSize, true);

            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed() || gen != loadGeneration) return;
                WidgetPrefs current = WidgetPrefs.load(MainActivity.this, 0);
                if (current.isStandby()) return;
                updateHeader(current);
                renderQuoteCards(current, current.activeTickers(), merged, logos);
            });
        });
    }

    private void updateHeader(WidgetPrefs prefs) {
        SessionClock.Badge badge = SessionClock.badge();
        TextView sessionLine = findViewById(R.id.session_line);
        sessionLine.setText(badge.tag + " " + badge.value + "  ·  " + QuoteFetcher.nyTime());

        TextView status = findViewById(R.id.status);
        if (prefs.isStandby()) {
            status.setText("관망 중 · 시세 갱신 정지");
        } else {
            status.setText(prefs.groupBadgeLabel()
                    + " · 그래프 " + WidgetPrefs.chartRangeLabel(prefs.activeChartRange()));
        }
    }

    private void updateTabs(WidgetPrefs prefs) {
        int[] ids = {R.id.main_tab_standby, R.id.main_tab_group1, R.id.main_tab_group2, R.id.main_tab_group3};
        for (int g = 0; g < ids.length; g++) {
            TextView tv = findViewById(ids[g]);
            if (g == WidgetPrefs.GROUP_STANDBY) {
                tv.setText("미사용\n관망");
            } else {
                String n = prefs.groupName(g);
                if (n.length() > 7) n = n.substring(0, 7);
                tv.setText("그룹 " + g + "\n" + n);
            }
            if (g == prefs.activeGroup) {
                tv.setBackgroundResource(g == WidgetPrefs.GROUP_STANDBY
                        ? R.drawable.bg_tab_standby_active
                        : R.drawable.bg_tab_active);
                tv.setTextColor(getColor(R.color.paper));
            } else {
                tv.setBackgroundResource(R.drawable.bg_tab_idle);
                tv.setTextColor(getColor(R.color.steel));
            }
        }
    }

    private void renderStandbyCard() {
        LinearLayout container = findViewById(R.id.quotes_container);
        container.removeAllViews();
        float dp = getResources().getDisplayMetrics().density;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        int p = Math.round(18 * dp);
        card.setPadding(p, p, p, p);

        TextView title = new TextView(this);
        title.setText("관망 중");
        title.setTextColor(getColor(R.color.paper));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(title);

        TextView desc = new TextView(this);
        desc.setText("그룹 1~3 탭을 누르면 홈 위젯에 바로 반영됩니다.");
        desc.setTextColor(getColor(R.color.steel));
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Math.round(6 * dp);
        card.addView(desc, dlp);

        container.addView(card);
    }

    private void renderQuoteCards(WidgetPrefs prefs, String[] symbols, List<Quote> quotes, Map<String, Bitmap> logos) {
        LinearLayout container = findViewById(R.id.quotes_container);
        container.removeAllViews();
        float dp = getResources().getDisplayMetrics().density;

        for (int i = 0; i < symbols.length; i++) {
            String symbol = symbols[i];
            Quote q = findQuote(quotes, symbol);
            Instrument inst = InstrumentCatalog.of(symbol);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.bg_card);
            row.setPadding(Math.round(14 * dp), Math.round(12 * dp), Math.round(14 * dp), Math.round(12 * dp));

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Math.round(8 * dp);

            // Icon
            ImageView icon = new ImageView(this);
            int iconSize = Math.round(34 * dp);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(iconSize, iconSize);
            ilp.rightMargin = Math.round(12 * dp);
            Bitmap bmp = logos.get(symbol);
            if (bmp == null || bmp.isRecycled()) {
                bmp = LogoCache.get(this, symbol, Math.max(64, iconSize), false);
            }
            icon.setImageBitmap(bmp);
            row.addView(icon, ilp);

            // Left column: Display label + Korean name / raw symbol
            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView labelTv = new TextView(this);
            labelTv.setText(inst.displayLabel);
            labelTv.setTextColor(getColor(R.color.paper));
            labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            labelTv.setTypeface(null, android.graphics.Typeface.BOLD);
            titleRow.addView(labelTv);

            if (q != null && q.isValid()) {
                TextView liveTv = new TextView(this);
                String tag;
                int tagColor;
                if (q.live) {
                    if ("OVERNIGHT".equals(q.session)) {
                        tag = "● 24H";
                        tagColor = Color.rgb(196, 168, 255);
                    } else if ("PRE".equals(q.session)) {
                        tag = "● PRE";
                        tagColor = Color.rgb(255, 196, 78);
                    } else if ("POST".equals(q.session)) {
                        tag = "● EXT";
                        tagColor = Color.rgb(255, 146, 158);
                    } else {
                        tag = "● LIVE";
                        tagColor = Color.rgb(52, 211, 153);
                    }
                } else {
                    tag = "마감";
                    tagColor = getColor(R.color.steel);
                }
                liveTv.setText(tag);
                liveTv.setTextColor(tagColor);
                liveTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                liveTv.setTypeface(null, android.graphics.Typeface.BOLD);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                tlp.leftMargin = Math.round(6 * dp);
                titleRow.addView(liveTv, tlp);
            }
            left.addView(titleRow);

            String sub = InstrumentCatalog.friendlyName(symbol);
            if (sub.equalsIgnoreCase(inst.displayLabel) && q != null && q.name != null && !q.name.isEmpty()) {
                sub = q.name;
            }
            if (!inst.displayLabel.equalsIgnoreCase(symbol)) {
                sub = sub + " · " + symbol;
            }
            TextView subTv = new TextView(this);
            subTv.setText(sub);
            subTv.setTextColor(getColor(R.color.steel));
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            subTv.setSingleLine(true);
            left.addView(subTv);
            row.addView(left, llp);

            // Middle: mini sparkline graph
            if (q != null && q.spark != null && q.spark.length > 1) {
                int sw = Math.round(62 * dp);
                int sh = Math.round(28 * dp);
                Bitmap spBmp = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
                android.graphics.Canvas spCanvas = new android.graphics.Canvas(spBmp);
                int spColor = getColor(q.isSparkUp() ? R.color.up : R.color.coral);
                app.telemetry.market.widget.SparklineDrawer.draw(
                        spCanvas, q.spark, 2f * dp, 2f * dp, sw - 4f * dp, sh - 4f * dp,
                        spColor, false, false);
                ImageView sparkIv = new ImageView(this);
                sparkIv.setImageBitmap(spBmp);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(sw, sh);
                slp.rightMargin = Math.round(10 * dp);
                row.addView(sparkIv, slp);
            }

            // Right column: Price + Change %
            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.END);

            String priceTxt = (q != null && q.isValid())
                    ? PriceFormatter.formatPrice(symbol, q.price, prefs.decimals, q.currency)
                    : "불러오는 중…";
            TextView priceTv = new TextView(this);
            priceTv.setText(priceTxt);
            priceTv.setTextColor(getColor(R.color.paper));
            priceTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            priceTv.setTypeface(null, android.graphics.Typeface.BOLD);
            right.addView(priceTv);

            if (q != null && q.isValid()) {
                boolean up = q.changePct >= 0;
                String arrow = PriceFormatter.isSharpMove(q.changePct)
                        ? (up ? "▲▲ " : "▼▼ ")
                        : (up ? "▲ " : "▼ ");
                TextView chTv = new TextView(this);
                chTv.setText(arrow + PriceFormatter.formatPercentAbs(q.changePct, prefs.decimals));
                chTv.setTextColor(getColor(up ? R.color.up : R.color.coral));
                chTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                chTv.setTypeface(null, android.graphics.Typeface.BOLD);
                right.addView(chTv);
            }
            row.addView(right);

            container.addView(row, rlp);
        }
    }

    private static Quote findQuote(List<Quote> list, String symbol) {
        if (list == null || symbol == null) return null;
        for (Quote q : list) {
            if (q != null && symbol.equalsIgnoreCase(q.symbol)) return q;
        }
        return null;
    }
}
