package app.telemetry.market.config;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.telemetry.market.R;
import app.telemetry.market.quote.Instrument;
import app.telemetry.market.quote.InstrumentCatalog;
import app.telemetry.market.quote.Quote;
import app.telemetry.market.quote.QuoteCache;
import app.telemetry.market.quote.QuoteFetcher;
import app.telemetry.market.widget.LogoCache;
import app.telemetry.market.widget.TelemetryWidgetProvider;
import app.telemetry.market.widget.WidgetPrefs;
import app.telemetry.market.widget.WidgetRenderer;
import app.telemetry.market.work.QuoteScheduler;

public class ConfigActivity extends AppCompatActivity {
    private static final long DEBOUNCE_FETCH_MS = 450L;

    private int appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private int selectedGroup = WidgetPrefs.GROUP_1;
    private final String[][] groupTickers = new String[WidgetPrefs.GROUP_COUNT][];
    private final String[] groupNames = new String[WidgetPrefs.GROUP_COUNT];
    private final String[] groupChartRanges = new String[WidgetPrefs.GROUP_COUNT];

    private volatile List<Quote> previewQuotes = new ArrayList<>();
    private final Map<String, Bitmap> previewLogos = new LinkedHashMap<>();
    private final Map<String, TextView> presetChipViews = new LinkedHashMap<>();
    private final Map<String, TextView> rangeChipViews = new LinkedHashMap<>();
    private Bitmap previewBmp;
    private boolean ready;
    private boolean suppressTextWatcher;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "config-preview");
        t.setDaemon(true);
        return t;
    });
    private Runnable pendingFetch;
    private int fetchGeneration = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setResult(Activity.RESULT_CANCELED);
        setContentView(R.layout.activity_config);

        Intent intent = getIntent();
        Bundle extras = intent.getExtras();
        if (extras != null) {
            appWidgetId = extras.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        }
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) appWidgetId = 0;

        WidgetPrefs prefs = WidgetPrefs.load(this, appWidgetId);
        selectedGroup = prefs.activeGroup;
        for (int i = 0; i < WidgetPrefs.GROUP_COUNT; i++) {
            groupTickers[i] = prefs.tickersOfGroup(i + 1).clone();
            groupNames[i] = prefs.groupName(i + 1);
            groupChartRanges[i] = prefs.chartRangeOfGroup(i + 1);
        }

        bindStaticOptions(prefs);
        buildChartRangeChips();
        buildIndicatorChips();
        bindGroupTabs();
        bindBackdropToggles();
        applyGroupSelectionToUi(selectedGroup);

        previewQuotes = QuoteCache.load(this);
        ready = true;
        bindPreviewListeners();
        refreshPreview();
        scheduleLiveFetch(0L);

        findViewById(R.id.save).setOnClickListener(v -> saveAndFinish());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (pendingFetch != null) mainHandler.removeCallbacks(pendingFetch);
        bgExecutor.shutdownNow();
    }

    private void bindStaticOptions(WidgetPrefs prefs) {
        ((CheckBox) findViewById(R.id.glass_on)).setChecked(prefs.glassOn);
        ((RadioGroup) findViewById(R.id.glass_style)).clearCheck();
        ((RadioGroup) findViewById(R.id.glass_style2)).clearCheck();
        switch (prefs.glassStyle) {
            case "mist": ((RadioButton) findViewById(R.id.glass_mist)).setChecked(true); break;
            case "tint": ((RadioButton) findViewById(R.id.glass_tint)).setChecked(true); break;
            case "dark": ((RadioButton) findViewById(R.id.glass_dark)).setChecked(true); break;
            case "milk": ((RadioButton) findViewById(R.id.glass_milk)).setChecked(true); break;
            case "clear": ((RadioButton) findViewById(R.id.glass_clear)).setChecked(true); break;
            case "night": ((RadioButton) findViewById(R.id.glass_night)).setChecked(true); break;
            case "edge": ((RadioButton) findViewById(R.id.glass_edge)).setChecked(true); break;
            default: ((RadioButton) findViewById(R.id.glass_frost)).setChecked(true);
        }

        switch (prefs.cornerStyle) {
            case "square": ((RadioButton) findViewById(R.id.corner_square)).setChecked(true); break;
            case "soft": ((RadioButton) findViewById(R.id.corner_soft)).setChecked(true); break;
            case "pill": ((RadioButton) findViewById(R.id.corner_pill)).setChecked(true); break;
            default: ((RadioButton) findViewById(R.id.corner_round)).setChecked(true);
        }

        switch (prefs.fontWeight) {
            case "regular": ((RadioButton) findViewById(R.id.weight_regular)).setChecked(true); break;
            case "medium": ((RadioButton) findViewById(R.id.weight_medium)).setChecked(true); break;
            default: ((RadioButton) findViewById(R.id.weight_bold)).setChecked(true);
        }

        SeekBar customOp = findViewById(R.id.custom_opacity);
        TextView opacityLabel = findViewById(R.id.opacity_label);
        int startOp = prefs.sliderOpacityPct();
        customOp.setProgress(startOp);
        opacityLabel.setText(String.format(Locale.US, "투명도 %d%%", startOp));

        switch (prefs.size) {
            case "standard": ((RadioButton) findViewById(R.id.size_standard)).setChecked(true); break;
            case "large": ((RadioButton) findViewById(R.id.size_large)).setChecked(true); break;
            default: ((RadioButton) findViewById(R.id.size_compact)).setChecked(true);
        }

        if ("dark".equals(prefs.textTone)) {
            ((RadioButton) findViewById(R.id.tone_dark)).setChecked(true);
        } else {
            ((RadioButton) findViewById(R.id.tone_light)).setChecked(true);
        }

        SeekBar ticker = findViewById(R.id.ticker_scale);
        ticker.setProgress(Math.max(0, Math.round((prefs.tickerScale - 0.8f) * 100f)));
        ((TextView) findViewById(R.id.ticker_label))
                .setText(String.format(Locale.US, "티커 글씨 %d%%", Math.round(prefs.tickerScale * 100)));

        SeekBar font = findViewById(R.id.font_scale);
        font.setProgress(Math.max(0, Math.round((prefs.fontScale - 0.8f) * 100f)));
        ((TextView) findViewById(R.id.font_label))
                .setText(String.format(Locale.US, "주가 글씨 %d%%", Math.round(prefs.fontScale * 100)));

        SeekBar mSpeed = findViewById(R.id.marquee_speed);
        mSpeed.setProgress(Math.max(0, Math.round((prefs.marqueeSpeed - 0.1f) * 100f)));
        ((TextView) findViewById(R.id.marquee_label))
                .setText(String.format(Locale.US, "흐름 속도 x%.1f", prefs.marqueeSpeed));

        int refreshMin = WidgetPrefs.refreshMinutes(this);
        SeekBar refresh = findViewById(R.id.refresh_min);
        refresh.setProgress(WidgetPrefs.refreshIndex(refreshMin));
        ((TextView) findViewById(R.id.refresh_label)).setText(WidgetPrefs.refreshLabel(refreshMin));

        ((CheckBox) findViewById(R.id.header)).setChecked(prefs.showHeader);
        ((CheckBox) findViewById(R.id.logos)).setChecked(prefs.showLogos);
        ((CheckBox) findViewById(R.id.live_badge)).setChecked(prefs.showLiveBadge);
        ((CheckBox) findViewById(R.id.text_halo)).setChecked(prefs.textHalo);
        ((CheckBox) findViewById(R.id.hide_move)).setChecked(prefs.hideMoveWhenClosed);
        ((CheckBox) findViewById(R.id.session_clock)).setChecked(prefs.showSessionClock);

        SeekBar clock = findViewById(R.id.clock_scale);
        clock.setProgress(Math.max(0, Math.round((prefs.clockScale - 0.7f) * 100f)));
        ((TextView) findViewById(R.id.clock_label))
                .setText(String.format(Locale.US, "장 시간 글씨 %d%%", Math.round(prefs.clockScale * 100)));

        SeekBar shift = findViewById(R.id.clock_shift);
        shift.setProgress(Math.max(0, Math.round(prefs.clockShift * 100f)));
        ((TextView) findViewById(R.id.clock_shift_label)).setText(clockShiftLabel(prefs.clockShift));

        if (prefs.decimals <= 0) ((RadioButton) findViewById(R.id.dec_0)).setChecked(true);
        else if (prefs.decimals == 1) ((RadioButton) findViewById(R.id.dec_1)).setChecked(true);
        else ((RadioButton) findViewById(R.id.dec_2)).setChecked(true);

        ((CheckBox) findViewById(R.id.border)).setChecked(prefs.showBorder);
        ((CheckBox) findViewById(R.id.sparklines)).setChecked(prefs.showSparklines);
        ((CheckBox) findViewById(R.id.dividers)).setChecked(prefs.showDividers);

        if ("center".equals(prefs.alignH)) ((RadioButton) findViewById(R.id.align_h_center)).setChecked(true);
        else if ("right".equals(prefs.alignH)) ((RadioButton) findViewById(R.id.align_right)).setChecked(true);
        else ((RadioButton) findViewById(R.id.align_left)).setChecked(true);

        if ("top".equals(prefs.alignV)) ((RadioButton) findViewById(R.id.align_top)).setChecked(true);
        else if ("bottom".equals(prefs.alignV)) ((RadioButton) findViewById(R.id.align_bottom)).setChecked(true);
        else ((RadioButton) findViewById(R.id.align_v_center)).setChecked(true);
    }

    private void buildChartRangeChips() {
        LinearLayout row = findViewById(R.id.chart_range_row);
        row.removeAllViews();
        rangeChipViews.clear();
        float dp = getResources().getDisplayMetrics().density;

        for (int i = 0; i < WidgetPrefs.CHART_RANGES.length; i++) {
            final String code = WidgetPrefs.CHART_RANGES[i];
            String label = WidgetPrefs.CHART_RANGE_LABELS[i];
            TextView chip = new TextView(this);
            chip.setText(label);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Math.round(13 * dp), Math.round(6 * dp), Math.round(13 * dp), Math.round(6 * dp));
            chip.setBackgroundResource(R.drawable.bg_chip_idle);
            chip.setTextColor(getColor(R.color.steel));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = Math.round(6 * dp);
            row.addView(chip, lp);

            chip.setOnClickListener(v -> {
                if (selectedGroup < WidgetPrefs.GROUP_1) return;
                groupChartRanges[selectedGroup - 1] = code;
                updateRangeChipStyles();
                updatePreviewBadge();
                refreshPreview();
                scheduleLiveFetch(80L);
            });
            rangeChipViews.put(code, chip);
        }
    }

    private void updateRangeChipStyles() {
        if (selectedGroup < WidgetPrefs.GROUP_1) return;
        String activeRange = WidgetPrefs.normalizeChartRange(groupChartRanges[selectedGroup - 1]);
        for (Map.Entry<String, TextView> e : rangeChipViews.entrySet()) {
            boolean on = activeRange.equals(e.getKey());
            e.getValue().setBackgroundResource(on ? R.drawable.bg_chip_selected : R.drawable.bg_chip_idle);
            e.getValue().setTextColor(getColor(on ? R.color.paper : R.color.steel));
        }
    }

    private void bindGroupTabs() {
        findViewById(R.id.tab_standby).setOnClickListener(v -> switchGroup(WidgetPrefs.GROUP_STANDBY));
        findViewById(R.id.tab_group1).setOnClickListener(v -> switchGroup(WidgetPrefs.GROUP_1));
        findViewById(R.id.tab_group2).setOnClickListener(v -> switchGroup(WidgetPrefs.GROUP_2));
        findViewById(R.id.tab_group3).setOnClickListener(v -> switchGroup(WidgetPrefs.GROUP_3));

        findViewById(R.id.reset_group).setOnClickListener(v -> {
            if (selectedGroup < WidgetPrefs.GROUP_1) return;
            int idx = selectedGroup - 1;
            groupTickers[idx] = WidgetPrefs.defaultTickersOf(selectedGroup);
            groupNames[idx] = WidgetPrefs.DEFAULT_GROUP_NAMES[idx];
            groupChartRanges[idx] = "1d";
            applyGroupSelectionToUi(selectedGroup);
            refreshPreview();
            scheduleLiveFetch(150L);
        });
    }

    private void switchGroup(int nextGroup) {
        if (nextGroup == selectedGroup) return;
        commitCurrentGroupEdits();
        selectedGroup = WidgetPrefs.clampGroup(nextGroup);
        applyGroupSelectionToUi(selectedGroup);
        refreshPreview();
        scheduleLiveFetch(150L);
    }

    private void commitCurrentGroupEdits() {
        if (selectedGroup < WidgetPrefs.GROUP_1 || selectedGroup > WidgetPrefs.GROUP_COUNT) return;
        int idx = selectedGroup - 1;
        EditText tickerField = findViewById(R.id.tickers);
        EditText nameField = findViewById(R.id.group_name);
        String[] parsed = InstrumentCatalog.parseTickerListAllowEmpty(
                tickerField.getText().toString(), InstrumentCatalog.MAX_TICKERS);
        if (parsed.length > 0) {
            groupTickers[idx] = parsed;
        }
        String name = nameField.getText().toString().trim();
        groupNames[idx] = name.isEmpty() ? WidgetPrefs.DEFAULT_GROUP_NAMES[idx] : name;
    }

    private void applyGroupSelectionToUi(int group) {
        updateTabStyles(group);
        View standbyPanel = findViewById(R.id.standby_panel);
        View editorPanel = findViewById(R.id.group_editor_panel);

        if (group == WidgetPrefs.GROUP_STANDBY) {
            standbyPanel.setVisibility(View.VISIBLE);
            editorPanel.setVisibility(View.GONE);
            updatePreviewBadge();
            return;
        }

        standbyPanel.setVisibility(View.GONE);
        editorPanel.setVisibility(View.VISIBLE);

        int idx = group - 1;
        suppressTextWatcher = true;
        try {
            EditText nameField = findViewById(R.id.group_name);
            nameField.setText(groupNames[idx]);
            EditText tickerField = findViewById(R.id.tickers);
            tickerField.setText(String.join(", ", groupTickers[idx]));
        } finally {
            suppressTextWatcher = false;
        }
        updatePreviewBadge();
        updateRangeChipStyles();
        updateResolvedSummaryAndChips();
    }

    private void updatePreviewBadge() {
        TextView badge = findViewById(R.id.preview_mode_badge);
        if (selectedGroup == WidgetPrefs.GROUP_STANDBY) {
            badge.setText("관망 중");
            return;
        }
        int idx = selectedGroup - 1;
        badge.setText("G" + selectedGroup + " · " + groupNames[idx]
                + " · " + WidgetPrefs.chartRangeLabel(groupChartRanges[idx]));
    }

    private void updateTabStyles(int active) {
        int[] ids = {R.id.tab_standby, R.id.tab_group1, R.id.tab_group2, R.id.tab_group3};
        for (int g = 0; g < ids.length; g++) {
            TextView tv = findViewById(ids[g]);
            if (g == WidgetPrefs.GROUP_STANDBY) {
                tv.setText("미사용\n관망");
            } else {
                String shortName = groupNames[g - 1];
                if (shortName.length() > 7) shortName = shortName.substring(0, 7);
                tv.setText("그룹 " + g + "\n" + shortName);
            }
            if (g == active) {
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

    private void bindBackdropToggles() {
        FrameLayout backdrop = findViewById(R.id.preview_backdrop);
        TextView slate = findViewById(R.id.bg_slate);
        TextView bright = findViewById(R.id.bg_bright);
        TextView dark = findViewById(R.id.bg_dark);

        View.OnClickListener pick = v -> {
            slate.setBackgroundResource(R.drawable.bg_chip_idle);
            slate.setTextColor(getColor(R.color.steel));
            bright.setBackgroundResource(R.drawable.bg_chip_idle);
            bright.setTextColor(getColor(R.color.steel));
            dark.setBackgroundResource(R.drawable.bg_chip_idle);
            dark.setTextColor(getColor(R.color.steel));

            TextView chosen = (TextView) v;
            chosen.setBackgroundResource(R.drawable.bg_chip_selected);
            chosen.setTextColor(getColor(R.color.paper));

            if (v.getId() == R.id.bg_bright) backdrop.setBackgroundColor(Color.parseColor("#DDE6EE"));
            else if (v.getId() == R.id.bg_dark) backdrop.setBackgroundColor(Color.parseColor("#0B1117"));
            else backdrop.setBackgroundColor(Color.parseColor("#4A6270"));
        };
        slate.setOnClickListener(pick);
        bright.setOnClickListener(pick);
        dark.setOnClickListener(pick);
    }

    private void buildIndicatorChips() {
        LinearLayout container = findViewById(R.id.indicator_chips_container);
        container.removeAllViews();
        presetChipViews.clear();

        Map<String, List<Instrument>> byCategory = new LinkedHashMap<>();
        for (Instrument inst : InstrumentCatalog.quickAddPresets()) {
            byCategory.computeIfAbsent(inst.category, k -> new ArrayList<>()).add(inst);
        }

        float dp = getResources().getDisplayMetrics().density;
        for (Map.Entry<String, List<Instrument>> entry : byCategory.entrySet()) {
            TextView catLabel = new TextView(this);
            catLabel.setText(entry.getKey());
            catLabel.setTextColor(getColor(R.color.steel));
            catLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            LinearLayout.LayoutParams catLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            catLp.topMargin = Math.round(6 * dp);
            catLp.bottomMargin = Math.round(4 * dp);
            container.addView(catLabel, catLp);

            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            hsv.addView(row);

            for (Instrument inst : entry.getValue()) {
                TextView chip = new TextView(this);
                chip.setText(inst.koreanName + " " + inst.displayLabel);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(Math.round(11 * dp), Math.round(6 * dp), Math.round(11 * dp), Math.round(6 * dp));
                chip.setBackgroundResource(R.drawable.bg_chip_idle);
                chip.setTextColor(getColor(R.color.steel));

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = Math.round(6 * dp);
                row.addView(chip, lp);

                final String sym = inst.yahooSymbol;
                chip.setOnClickListener(v -> togglePresetSymbol(sym));
                presetChipViews.put(sym, chip);
            }
            container.addView(hsv);
        }
    }

    private void togglePresetSymbol(String symbol) {
        if (selectedGroup < WidgetPrefs.GROUP_1) return;
        EditText field = findViewById(R.id.tickers);
        List<String> current = new ArrayList<>(Arrays.asList(
                InstrumentCatalog.parseTickerListAllowEmpty(
                        field.getText().toString(), InstrumentCatalog.MAX_TICKERS)));
        if (current.contains(symbol)) {
            current.remove(symbol);
        } else if (current.size() < InstrumentCatalog.MAX_TICKERS) {
            current.add(symbol);
        }
        String joined = String.join(", ", current);
        suppressTextWatcher = true;
        try {
            field.setText(joined);
            field.setSelection(joined.length());
        } finally {
            suppressTextWatcher = false;
        }
        if (!current.isEmpty()) {
            groupTickers[selectedGroup - 1] = current.toArray(new String[0]);
        }
        updateResolvedSummaryAndChips();
        refreshPreview();
        scheduleLiveFetch(220L);
    }

    private void updateResolvedSummaryAndChips() {
        if (selectedGroup < WidgetPrefs.GROUP_1) return;
        EditText field = findViewById(R.id.tickers);
        String[] resolved = InstrumentCatalog.parseTickerListAllowEmpty(
                field.getText().toString(), InstrumentCatalog.MAX_TICKERS);
        Set<String> activeSet = new LinkedHashSet<>(Arrays.asList(resolved));

        for (Map.Entry<String, TextView> e : presetChipViews.entrySet()) {
            boolean on = activeSet.contains(e.getKey());
            e.getValue().setBackgroundResource(on ? R.drawable.bg_chip_selected : R.drawable.bg_chip_idle);
            e.getValue().setTextColor(getColor(on ? R.color.paper : R.color.steel));
        }

        TextView summary = findViewById(R.id.resolved_summary);
        if (resolved.length == 0) {
            summary.setText("");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < resolved.length; i++) {
            if (i > 0) sb.append(" · ");
            String sym = resolved[i];
            String label = InstrumentCatalog.displayLabel(sym);
            sb.append(label);
            if (!label.equalsIgnoreCase(sym)) sb.append("(").append(sym).append(")");
        }
        sb.append("  ").append(resolved.length).append("/").append(InstrumentCatalog.MAX_TICKERS);
        summary.setText(sb.toString());
    }

    private void bindPreviewListeners() {
        View.OnClickListener click = v -> refreshPreview();
        int[] boxes = {
                R.id.text_halo, R.id.glass_on, R.id.header, R.id.logos, R.id.live_badge,
                R.id.hide_move, R.id.session_clock, R.id.border, R.id.sparklines, R.id.dividers
        };
        for (int id : boxes) ((CheckBox) findViewById(id)).setOnClickListener(click);

        int[] groups = {
                R.id.glass_style, R.id.glass_style2, R.id.size, R.id.tone,
                R.id.corner, R.id.weight, R.id.align_h, R.id.align_v, R.id.decimals
        };
        final boolean[] syncingGlass = {false};
        for (int id : groups) {
            ((RadioGroup) findViewById(id)).setOnCheckedChangeListener((g, i) -> {
                if (syncingGlass[0]) return;
                if (g.getId() == R.id.glass_style && i != -1) {
                    syncingGlass[0] = true;
                    try {
                        ((RadioGroup) findViewById(R.id.glass_style2)).clearCheck();
                    } finally {
                        syncingGlass[0] = false;
                    }
                } else if (g.getId() == R.id.glass_style2 && i != -1) {
                    syncingGlass[0] = true;
                    try {
                        ((RadioGroup) findViewById(R.id.glass_style)).clearCheck();
                    } finally {
                        syncingGlass[0] = false;
                    }
                }
                refreshPreview();
            });
        }

        SeekBar.OnSeekBarChangeListener seek = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int id = seekBar.getId();
                if (id == R.id.font_scale) {
                    ((TextView) findViewById(R.id.font_label))
                            .setText(String.format(Locale.US, "주가 글씨 %d%%", 80 + progress));
                } else if (id == R.id.ticker_scale) {
                    ((TextView) findViewById(R.id.ticker_label))
                            .setText(String.format(Locale.US, "티커 글씨 %d%%", 80 + progress));
                } else if (id == R.id.marquee_speed) {
                    ((TextView) findViewById(R.id.marquee_label))
                            .setText(String.format(Locale.US, "흐름 속도 x%.1f", 0.1f + progress / 100f));
                } else if (id == R.id.clock_scale) {
                    ((TextView) findViewById(R.id.clock_label))
                            .setText(String.format(Locale.US, "장 시간 글씨 %d%%", 70 + progress));
                } else if (id == R.id.clock_shift) {
                    ((TextView) findViewById(R.id.clock_shift_label))
                            .setText(clockShiftLabel(progress / 100f));
                } else if (id == R.id.refresh_min) {
                    int idx = Math.max(0, Math.min(progress, WidgetPrefs.REFRESH_CHOICES.length - 1));
                    ((TextView) findViewById(R.id.refresh_label))
                            .setText(WidgetPrefs.refreshLabel(WidgetPrefs.REFRESH_CHOICES[idx]));
                } else {
                    ((TextView) findViewById(R.id.opacity_label))
                            .setText(String.format(Locale.US, "투명도 %d%%", progress));
                }
                refreshPreview();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        };

        ((SeekBar) findViewById(R.id.font_scale)).setOnSeekBarChangeListener(seek);
        ((SeekBar) findViewById(R.id.marquee_speed)).setOnSeekBarChangeListener(seek);
        ((SeekBar) findViewById(R.id.ticker_scale)).setOnSeekBarChangeListener(seek);
        ((SeekBar) findViewById(R.id.custom_opacity)).setOnSeekBarChangeListener(seek);
        ((SeekBar) findViewById(R.id.clock_scale)).setOnSeekBarChangeListener(seek);
        ((SeekBar) findViewById(R.id.clock_shift)).setOnSeekBarChangeListener(seek);
        ((SeekBar) findViewById(R.id.refresh_min)).setOnSeekBarChangeListener(seek);

        ((EditText) findViewById(R.id.tickers)).addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (suppressTextWatcher) return;
                if (selectedGroup >= WidgetPrefs.GROUP_1) {
                    String[] parsed = InstrumentCatalog.parseTickerListAllowEmpty(
                            s.toString(), InstrumentCatalog.MAX_TICKERS);
                    if (parsed.length > 0) groupTickers[selectedGroup - 1] = parsed;
                }
                updateResolvedSummaryAndChips();
                refreshPreview();
                scheduleLiveFetch(DEBOUNCE_FETCH_MS);
            }
        });

        ((EditText) findViewById(R.id.group_name)).addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (suppressTextWatcher || selectedGroup < WidgetPrefs.GROUP_1) return;
                String name = s.toString().trim();
                groupNames[selectedGroup - 1] = name.isEmpty()
                        ? WidgetPrefs.DEFAULT_GROUP_NAMES[selectedGroup - 1]
                        : name;
                updateTabStyles(selectedGroup);
                updatePreviewBadge();
                refreshPreview();
            }
        });
    }

    private void scheduleLiveFetch(long delayMs) {
        if (pendingFetch != null) mainHandler.removeCallbacks(pendingFetch);
        pendingFetch = () -> {
            WidgetPrefs prefs = collect();
            if (prefs.isStandby()) return;
            final String[] symbols = prefs.activeTickers();
            final String range = prefs.activeChartRange();
            if (symbols.length == 0) return;
            final int gen = ++fetchGeneration;
            final int logoSize = Math.max(64, Math.round(getResources().getDisplayMetrics().density * 30f));
            final boolean wantLogos = prefs.showLogos;

            bgExecutor.execute(() -> {
                List<Quote> fresh = QuoteFetcher.fetch(symbols, range);
                if (!fresh.isEmpty()) QuoteCache.save(ConfigActivity.this, fresh);
                List<Quote> merged = QuoteCache.merge(symbols, fresh, QuoteCache.load(ConfigActivity.this), range);
                Map<String, Bitmap> fetchedLogos = wantLogos
                        ? LogoCache.prefetch(ConfigActivity.this, Arrays.asList(symbols), logoSize, true)
                        : new LinkedHashMap<>();

                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed() || gen != fetchGeneration) return;
                    previewQuotes = merged;
                    synchronized (previewLogos) {
                        previewLogos.putAll(fetchedLogos);
                    }
                    refreshPreview();
                });
            });
        };
        mainHandler.postDelayed(pendingFetch, delayMs);
    }

    private void saveAndFinish() {
        commitCurrentGroupEdits();
        WidgetPrefs next = collect();
        next.saveAndSync(this, appWidgetId);
        int refreshIdx = ((SeekBar) findViewById(R.id.refresh_min)).getProgress();
        WidgetPrefs.saveRefreshMinutes(this, WidgetPrefs.REFRESH_CHOICES[refreshIdx]);
        WidgetPrefs.putMarqueeStart(this, appWidgetId, SystemClock.elapsedRealtime());
        TelemetryWidgetProvider.applyAndRefreshAll(this);
        QuoteScheduler.ensure(this);

        if (appWidgetId != 0) {
            Intent result = new Intent();
            result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
            setResult(Activity.RESULT_OK, result);
        }
        finish();
    }

    private WidgetPrefs collect() {
        WidgetPrefs next = new WidgetPrefs();
        next.activeGroup = selectedGroup;
        for (int i = 0; i < WidgetPrefs.GROUP_COUNT; i++) {
            next.groupTickers[i] = groupTickers[i] != null && groupTickers[i].length > 0
                    ? groupTickers[i].clone()
                    : WidgetPrefs.defaultTickersOf(i + 1);
            next.setGroupName(i + 1, groupNames[i]);
            next.setGroupChartRange(i + 1, groupChartRanges[i]);
        }
        if (selectedGroup >= WidgetPrefs.GROUP_1) {
            String raw = ((EditText) findViewById(R.id.tickers)).getText().toString();
            String[] parsed = InstrumentCatalog.parseTickerList(raw, InstrumentCatalog.MAX_TICKERS);
            next.setGroupTickers(selectedGroup, parsed);
        } else {
            next.syncActiveTickers();
        }

        next.theme = "market";
        next.glassOn = ((CheckBox) findViewById(R.id.glass_on)).isChecked();
        if (((RadioButton) findViewById(R.id.glass_mist)).isChecked()) next.glassStyle = "mist";
        else if (((RadioButton) findViewById(R.id.glass_tint)).isChecked()) next.glassStyle = "tint";
        else if (((RadioButton) findViewById(R.id.glass_dark)).isChecked()) next.glassStyle = "dark";
        else if (((RadioButton) findViewById(R.id.glass_milk)).isChecked()) next.glassStyle = "milk";
        else if (((RadioButton) findViewById(R.id.glass_clear)).isChecked()) next.glassStyle = "clear";
        else if (((RadioButton) findViewById(R.id.glass_night)).isChecked()) next.glassStyle = "night";
        else if (((RadioButton) findViewById(R.id.glass_edge)).isChecked()) next.glassStyle = "edge";
        else next.glassStyle = "frost";

        if (((RadioButton) findViewById(R.id.corner_square)).isChecked()) next.cornerStyle = "square";
        else if (((RadioButton) findViewById(R.id.corner_soft)).isChecked()) next.cornerStyle = "soft";
        else if (((RadioButton) findViewById(R.id.corner_pill)).isChecked()) next.cornerStyle = "pill";
        else next.cornerStyle = "round";

        if (((RadioButton) findViewById(R.id.weight_regular)).isChecked()) next.fontWeight = "regular";
        else if (((RadioButton) findViewById(R.id.weight_medium)).isChecked()) next.fontWeight = "medium";
        else next.fontWeight = "bold";

        int op = ((SeekBar) findViewById(R.id.custom_opacity)).getProgress();
        next.customOpacity = op / 100f;
        next.opacityMode = "custom";

        if (((RadioButton) findViewById(R.id.size_standard)).isChecked()) next.size = "standard";
        else if (((RadioButton) findViewById(R.id.size_large)).isChecked()) next.size = "large";
        else next.size = "compact";

        next.textTone = ((RadioButton) findViewById(R.id.tone_dark)).isChecked() ? "dark" : "light";
        next.fontScale = 0.8f + ((SeekBar) findViewById(R.id.font_scale)).getProgress() / 100f;
        next.tickerScale = 0.8f + ((SeekBar) findViewById(R.id.ticker_scale)).getProgress() / 100f;
        next.marqueeSpeed = 0.1f + ((SeekBar) findViewById(R.id.marquee_speed)).getProgress() / 100f;
        next.showHeader = ((CheckBox) findViewById(R.id.header)).isChecked();
        next.showLogos = ((CheckBox) findViewById(R.id.logos)).isChecked();
        next.showLiveBadge = ((CheckBox) findViewById(R.id.live_badge)).isChecked();
        next.textHalo = ((CheckBox) findViewById(R.id.text_halo)).isChecked();
        next.hideMoveWhenClosed = ((CheckBox) findViewById(R.id.hide_move)).isChecked();
        next.showSessionClock = ((CheckBox) findViewById(R.id.session_clock)).isChecked();
        next.clockScale = 0.7f + ((SeekBar) findViewById(R.id.clock_scale)).getProgress() / 100f;
        next.clockShift = ((SeekBar) findViewById(R.id.clock_shift)).getProgress() / 100f;

        if (((RadioButton) findViewById(R.id.dec_0)).isChecked()) next.decimals = 0;
        else if (((RadioButton) findViewById(R.id.dec_1)).isChecked()) next.decimals = 1;
        else next.decimals = 2;

        next.showBorder = ((CheckBox) findViewById(R.id.border)).isChecked();
        next.showSparklines = ((CheckBox) findViewById(R.id.sparklines)).isChecked();
        next.showDividers = ((CheckBox) findViewById(R.id.dividers)).isChecked();

        if (((RadioButton) findViewById(R.id.align_h_center)).isChecked()) next.alignH = "center";
        else if (((RadioButton) findViewById(R.id.align_right)).isChecked()) next.alignH = "right";
        else next.alignH = "left";

        if (((RadioButton) findViewById(R.id.align_top)).isChecked()) next.alignV = "top";
        else if (((RadioButton) findViewById(R.id.align_bottom)).isChecked()) next.alignV = "bottom";
        else next.alignV = "center";

        next.showSlogan = false;
        return next;
    }

    private static String clockShiftLabel(float shift) {
        int pct = Math.round(Math.max(0f, Math.min(1f, shift)) * 100f);
        if (pct <= 0) return "장 시간 높이 맨 위";
        if (pct >= 100) return "장 시간 높이 맨 아래";
        return "장 시간 높이 위에서 " + pct + "%";
    }

    private void refreshPreview() {
        if (!ready) return;
        WidgetPrefs prefs = collect();
        String[] active = prefs.activeTickers();
        String range = prefs.activeChartRange();
        List<Quote> quotes = prefs.isStandby()
                ? new ArrayList<>()
                : QuoteCache.merge(active, previewQuotes, previewQuotes, range);

        Map<String, Bitmap> logos = new LinkedHashMap<>();
        if (!prefs.isStandby() && prefs.showLogos) {
            int size = Math.max(64, Math.round(getResources().getDisplayMetrics().density * 30f));
            synchronized (previewLogos) {
                for (String s : active) {
                    Bitmap b = previewLogos.get(s);
                    if (b == null || b.isRecycled()) {
                        b = LogoCache.get(this, s, size, false);
                        previewLogos.put(s, b);
                    }
                    logos.put(s, b);
                }
            }
        }

        float density = getResources().getDisplayMetrics().density;
        ImageView iv = findViewById(R.id.preview);
        int w = iv.getWidth() > 80
                ? iv.getWidth()
                : Math.max(720, Math.round(getResources().getDisplayMetrics().widthPixels * 0.92f));
        int h = Math.max(iv.getHeight(), Math.round(136 * density));
        boolean half = "compact".equals(prefs.size);
        previewBmp = WidgetRenderer.render(w, h, density, prefs, quotes, logos, previewBmp, half);
        iv.setImageBitmap(previewBmp);
    }
}
