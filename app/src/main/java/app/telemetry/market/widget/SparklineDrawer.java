package app.telemetry.market.widget;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

/**
 * Renders high-contrast intraday mini sparklines with:
 * - subtle open-price dashed baseline
 * - soft translucent area gradient fill under the curve
 * - optional dark/light contrast halo so lines stay crisp over bright photo wallpapers
 * - glowing latest-price endpoint dot
 */
public final class SparklineDrawer {
    private SparklineDrawer() {}

    public static void draw(
            Canvas c, float[] values, float x, float y, float w, float h,
            int lineColor, boolean darkText, boolean halo) {
        if (c == null || values == null || values.length < 2 || w < 8f || h < 6f) return;

        float min = values[0];
        float max = values[0];
        for (float v : values) {
            if (v < min) min = v;
            if (v > max) max = v;
        }
        float span = max - min;
        if (span <= 1e-6f) span = 1f;

        float padY = Math.max(2f, h * 0.14f);
        float innerH = Math.max(2f, h - padY * 2f);
        float bottomY = y + h;

        // Faint dashed reference line at opening price (values[0])
        float openY = y + padY + innerH * (1f - (values[0] - min) / span);
        Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
        base.setStyle(Paint.Style.STROKE);
        base.setStrokeWidth(Math.max(1f, h * 0.045f));
        base.setColor(darkText ? Color.argb(65, 18, 26, 34) : Color.argb(85, 255, 255, 255));
        base.setPathEffect(new DashPathEffect(new float[]{Math.max(3f, w * 0.05f), Math.max(3f, w * 0.05f)}, 0f));
        c.drawLine(x, openY, x + w, openY, base);

        Path linePath = new Path();
        Path areaPath = new Path();
        float lastX = x;
        float lastY = openY;
        int n = values.length;
        for (int i = 0; i < n; i++) {
            float px = x + (w * i / (float) (n - 1));
            float py = y + padY + innerH * (1f - (values[i] - min) / span);
            if (i == 0) {
                linePath.moveTo(px, py);
                areaPath.moveTo(px, bottomY);
                areaPath.lineTo(px, py);
            } else {
                linePath.lineTo(px, py);
                areaPath.lineTo(px, py);
            }
            lastX = px;
            lastY = py;
        }
        areaPath.lineTo(lastX, bottomY);
        areaPath.close();

        // Soft vertical translucent area fill
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setStyle(Paint.Style.FILL);
        int topFill = Color.argb(darkText ? 68 : 82, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor));
        int botFill = Color.argb(0, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor));
        fill.setShader(new LinearGradient(0f, y, 0f, bottomY, topFill, botFill, Shader.TileMode.CLAMP));
        c.drawPath(areaPath, fill);

        float strokeW = Math.max(2.0f, h * 0.11f);

        // Contrast halo behind trend line so it never disappears on bright clouds or dark steel
        if (halo) {
            Paint back = new Paint(Paint.ANTI_ALIAS_FLAG);
            back.setStyle(Paint.Style.STROKE);
            back.setStrokeWidth(strokeW + Math.max(2.2f, h * 0.09f));
            back.setStrokeJoin(Paint.Join.ROUND);
            back.setStrokeCap(Paint.Cap.ROUND);
            back.setColor(darkText ? Color.argb(150, 255, 255, 255) : Color.argb(155, 0, 0, 0));
            c.drawPath(linePath, back);
        }

        // Crisp main trend curve
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(strokeW);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(lineColor);
        c.drawPath(linePath, stroke);

        // Glowing endpoint pulse dot
        float dotR = Math.max(2.2f, strokeW * 1.05f);
        Paint dotGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        dotGlow.setColor(Color.argb(115, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor)));
        c.drawCircle(lastX, lastY, dotR * 1.9f, dotGlow);

        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(lineColor);
        c.drawCircle(lastX, lastY, dotR, dot);
    }
}
