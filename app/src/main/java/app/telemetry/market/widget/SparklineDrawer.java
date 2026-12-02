package app.telemetry.market.widget;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

/**
 * Renders clean, understated financial sparklines:
 * - thin dotted start-of-period reference line
 * - subtle low-alpha area wash
 * - crisp anti-aliased line with optional contrast outline for bright wallpapers
 * - small solid endpoint dot (no neon glow)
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

        // Subtle dotted reference line at period start (values[0])
        float openY = y + padY + innerH * (1f - (values[0] - min) / span);
        Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
        base.setStyle(Paint.Style.STROKE);
        base.setStrokeWidth(Math.max(1f, h * 0.04f));
        base.setColor(darkText ? Color.argb(48, 18, 26, 34) : Color.argb(56, 255, 255, 255));
        base.setPathEffect(new DashPathEffect(new float[]{Math.max(2.5f, w * 0.045f), Math.max(2.5f, w * 0.045f)}, 0f));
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

        // Restrained translucent area wash
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setStyle(Paint.Style.FILL);
        int topFill = Color.argb(darkText ? 34 : 38, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor));
        int botFill = Color.argb(0, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor));
        fill.setShader(new LinearGradient(0f, y, 0f, bottomY, topFill, botFill, Shader.TileMode.CLAMP));
        c.drawPath(areaPath, fill);

        float strokeW = Math.max(1.8f, h * 0.095f);

        if (halo) {
            Paint back = new Paint(Paint.ANTI_ALIAS_FLAG);
            back.setStyle(Paint.Style.STROKE);
            back.setStrokeWidth(strokeW + Math.max(1.6f, h * 0.065f));
            back.setStrokeJoin(Paint.Join.ROUND);
            back.setStrokeCap(Paint.Cap.ROUND);
            back.setColor(darkText ? Color.argb(120, 255, 255, 255) : Color.argb(125, 0, 0, 0));
            c.drawPath(linePath, back);
        }

        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(strokeW);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(lineColor);
        c.drawPath(linePath, stroke);

        // Clean small solid endpoint dot (no glow aura)
        float dotR = Math.max(1.8f, strokeW * 0.85f);
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(lineColor);
        c.drawCircle(lastX, lastY, dotR, dot);
    }
}
