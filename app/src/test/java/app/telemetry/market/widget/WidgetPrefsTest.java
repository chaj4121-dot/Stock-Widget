package app.telemetry.market.widget;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WidgetPrefsTest {

    @Test
    public void defaultsHaveGroup1EquitiesAndGroup2CommoditiesAndGroup3Macro() {
        WidgetPrefs p = new WidgetPrefs();
        assertEquals(WidgetPrefs.GROUP_1, p.activeGroup);
        assertFalse(p.isStandby());
        assertArrayEquals(new String[]{"GOOGL", "META", "AMZN", "UNH"}, p.tickersOfGroup(1));
        assertArrayEquals(new String[]{"HG=F", "GC=F", "CL=F", "^TNX"}, p.tickersOfGroup(2));
        assertArrayEquals(new String[]{"^GSPC", "^IXIC", "^VIX", "KRW=X"}, p.tickersOfGroup(3));
        assertArrayEquals(p.tickersOfGroup(1), p.activeTickers());
    }

    @Test
    public void standbyModeReturnsEmptyActiveTickersWithoutLosingGroups() {
        WidgetPrefs p = new WidgetPrefs();
        p.setGroupTickers(1, new String[]{"NVDA", "AAPL"});
        p.setGroupTickers(2, new String[]{"HG=F", "GC=F", "CL=F"});
        p.activeGroup = WidgetPrefs.GROUP_STANDBY;
        p.syncActiveTickers();

        String json = p.toJson();
        WidgetPrefs restored = WidgetPrefs.fromJson(json);

        assertTrue(restored.isStandby());
        assertEquals(0, restored.activeTickers().length);
        assertArrayEquals(new String[]{"NVDA", "AAPL"}, restored.tickersOfGroup(1));
        assertArrayEquals(new String[]{"HG=F", "GC=F", "CL=F"}, restored.tickersOfGroup(2));
        assertEquals("관망 중", restored.groupBadgeLabel());
    }

    @Test
    public void roundTripsAllThreeGroupsAndCustomGroupNames() {
        WidgetPrefs p = new WidgetPrefs();
        p.setGroupTickers(1, new String[]{"META", "TSLA"});
        p.setGroupTickers(2, new String[]{"HG=F", "SI=F", "DX-Y.NYB", "^TNX"});
        p.setGroupTickers(3, new String[]{"BTC-USD", "ETH-USD", "KRW=X"});
        p.setGroupName(1, "미국주식");
        p.setGroupName(2, "원자재");
        p.setGroupName(3, "코인·환율");
        p.setGroupChartRange(1, "1d");
        p.setGroupChartRange(2, "6mo");
        p.setGroupChartRange(3, "1y");
        p.activeGroup = WidgetPrefs.GROUP_2;
        p.syncActiveTickers();

        WidgetPrefs restored = WidgetPrefs.fromJson(p.toJson());
        assertEquals(WidgetPrefs.GROUP_2, restored.activeGroup);
        assertFalse(restored.isStandby());
        assertArrayEquals(new String[]{"HG=F", "SI=F", "DX-Y.NYB", "^TNX"}, restored.activeTickers());
        assertArrayEquals(new String[]{"META", "TSLA"}, restored.tickersOfGroup(1));
        assertArrayEquals(new String[]{"BTC-USD", "ETH-USD", "KRW=X"}, restored.tickersOfGroup(3));
        assertEquals("미국주식", restored.groupName(1));
        assertEquals("원자재", restored.groupName(2));
        assertEquals("코인·환율", restored.groupName(3));
        assertEquals("1d", restored.chartRangeOfGroup(1));
        assertEquals("6mo", restored.chartRangeOfGroup(2));
        assertEquals("1y", restored.chartRangeOfGroup(3));
        assertEquals("6mo", restored.activeChartRange());
        assertEquals("6개월", WidgetPrefs.chartRangeLabel(restored.activeChartRange()));
        assertEquals("G2 · 원자재", restored.groupBadgeLabel());
    }

    @Test
    public void migratesLegacySingleTickerListIntoGroup1PreservingGroup2Defaults() {
        String legacyJson = "{\"tickers\":[\"NVDA\",\"PLTR\",\"^TNX\"],\"decimals\":1,\"glassOn\":false}";
        WidgetPrefs migrated = WidgetPrefs.fromJson(legacyJson);

        assertEquals(WidgetPrefs.GROUP_1, migrated.activeGroup);
        assertArrayEquals(new String[]{"NVDA", "PLTR", "^TNX"}, migrated.tickersOfGroup(1));
        assertArrayEquals(WidgetPrefs.DEFAULT_GROUP_2, migrated.tickersOfGroup(2));
        assertArrayEquals(WidgetPrefs.DEFAULT_GROUP_3, migrated.tickersOfGroup(3));
        assertEquals(1, migrated.decimals);
        assertFalse(migrated.glassOn);
    }

    @Test
    public void sliderOpacityPreservesConfiguredValueWhenGlassIsOff() {
        WidgetPrefs p = new WidgetPrefs();
        p.glassOn = false;
        p.opacityMode = "custom";
        p.customOpacity = 0.35f;

        assertEquals(0f, p.alpha(), 0.0001f);
        assertEquals(35, p.sliderOpacityPct());

        WidgetPrefs restored = WidgetPrefs.fromJson(p.toJson());
        assertFalse(restored.glassOn);
        assertEquals(0f, restored.alpha(), 0.0001f);
        assertEquals(35, restored.sliderOpacityPct());

        restored.glassOn = true;
        assertEquals(0.35f, restored.alpha(), 0.0001f);
    }

    @Test
    public void roundTripsShowLiveBadgeOption() {
        WidgetPrefs p = new WidgetPrefs();
        assertTrue(p.showLiveBadge);
        p.showLiveBadge = false;

        WidgetPrefs restored = WidgetPrefs.fromJson(p.toJson());
        assertFalse(restored.showLiveBadge);
    }
}
