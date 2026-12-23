package cn.ss0070;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

final class BackdropView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private android.graphics.LinearGradient baseGradient;
    private android.graphics.RadialGradient tealGlow;
    private android.graphics.RadialGradient blueGlow;

    BackdropView(Context context) {
        super(context);
        setContentDescription("背景");
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) {
            return;
        }
        baseGradient = new android.graphics.LinearGradient(
                0f, 0f, 0f, h,
                new int[]{Ui.BG_TOP, 0xFF10172A, Ui.BG_BOTTOM},
                new float[]{0f, 0.55f, 1f},
                android.graphics.Shader.TileMode.CLAMP);
        float maxDim = Math.max(w, h);
        tealGlow = new android.graphics.RadialGradient(
                w * 0.10f, h * 0.02f, maxDim * 0.62f,
                new int[]{0x3037D6C4, 0x1437D6C4, 0x00000000},
                new float[]{0f, 0.45f, 1f},
                android.graphics.Shader.TileMode.CLAMP);
        blueGlow = new android.graphics.RadialGradient(
                w * 0.94f, h * 0.98f, maxDim * 0.58f,
                new int[]{0x2A4C8DFF, 0x104C8DFF, 0x00000000},
                new float[]{0f, 0.5f, 1f},
                android.graphics.Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        paint.setShader(baseGradient);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(tealGlow);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(blueGlow);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
    }
}
