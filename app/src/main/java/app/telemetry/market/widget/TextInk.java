package app.telemetry.market.widget;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

/**
 * Optional hairline halo around glyphs. Off draws the fill alone.
 * Reuses a thread-local {@link Paint} instance to avoid per-glyph allocations.
 */
public final class TextInk {
    private static final ThreadLocal<Boolean> ON = new ThreadLocal<>();
    private static final ThreadLocal<Paint> SCRATCH = ThreadLocal.withInitial(Paint::new);

    private TextInk() {}

    public static void use(boolean on) {
        ON.set(on);
    }

    public static void clear() {
        ON.remove();
    }

    public static void draw(Canvas c, String text, float x, float y, Paint fill) {
        if (c == null || text == null || text.isEmpty() || fill == null) return;
        if (!Boolean.TRUE.equals(ON.get())) {
            c.drawText(text, x, y, fill);
            return;
        }
        float size = Math.max(1f, fill.getTextSize());
        boolean light = luminance(fill.getColor()) >= 148;
        Paint ink = SCRATCH.get();
        if (ink == null) {
            ink = new Paint();
            SCRATCH.set(ink);
        }
        ink.set(fill);
        ink.clearShadowLayer();
        float blur = Math.max(1.1f, size * 0.055f);
        int shade = light ? Color.argb(185, 0, 0, 0) : Color.argb(170, 255, 255, 255);
        ink.setShadowLayer(blur, 0f, 0f, shade);
        c.drawText(text, x, y, ink);
    }

    private static int luminance(int color) {
        return (Color.red(color) * 3 + Color.green(color) * 6 + Color.blue(color)) / 10;
    }
}
