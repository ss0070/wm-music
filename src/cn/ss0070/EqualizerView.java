package cn.ss0070;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

final class EqualizerView extends View {
    private static final float[] WEIGHTS = {0.52f, 0.86f, 0.66f, 1f};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (playing) {
                invalidate();
                postOnAnimation(this);
            }
        }
    };

    private boolean playing;
    private long startTime;

    EqualizerView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setColor(Ui.ACCENT);
    }

    void setPlaying(boolean playing) {
        if (this.playing == playing) {
            return;
        }
        this.playing = playing;
        removeCallbacks(ticker);
        if (playing) {
            startTime = SystemClock.uptimeMillis();
            postOnAnimation(ticker);
        }
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (playing) {
            removeCallbacks(ticker);
            postOnAnimation(ticker);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(ticker);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        int count = WEIGHTS.length;
        float gap = Math.max(1f, w * 0.08f);
        float barWidth = (w - gap * (count - 1)) / count;
        float radius = barWidth * 0.5f;
        float elapsed = (SystemClock.uptimeMillis() - startTime) / 1000f;

        for (int i = 0; i < count; i++) {
            float level = WEIGHTS[i];
            if (playing) {
                float wave = (float) (0.55 + 0.45 * Math.sin(elapsed * 7.5f + i * 1.55f));
                level = Math.max(0.22f, Math.min(1f, level * wave));
            } else {
                level *= 0.45f;
            }
            float barHeight = Math.max(barWidth, h * level);
            float left = i * (barWidth + gap);
            float top = h - barHeight;
            rect.set(left, top, left + barWidth, h);
            canvas.drawRoundRect(rect, radius, radius, paint);
        }
    }
}
