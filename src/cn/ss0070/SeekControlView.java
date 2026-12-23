package cn.ss0070;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

final class SeekControlView extends View {
    interface Listener {
        void onSeekStart();

        void onSeekProgress(int progress);

        void onSeekEnd(int progress);

        void onSeekCancel();
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float thumbRadius;
    private final float trackHeight;

    private int max = 1;
    private int progress;
    private int draggingProgress;
    private boolean tracking;
    private boolean controlEnabled;
    private Listener listener;

    SeekControlView(Context context) {
        super(context);
        thumbRadius = Ui.dp(context, 7f);
        trackHeight = Ui.dp(context, 5f);
        setContentDescription("播放进度");
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    void setControlEnabled(boolean enabled) {
        if (controlEnabled != enabled) {
            controlEnabled = enabled;
            if (!enabled && tracking) {
                tracking = false;
            }
            invalidate();
        }
    }

    boolean isControlEnabled() {
        return controlEnabled;
    }

    int getMax() {
        return max;
    }

    void setMax(int max) {
        this.max = Math.max(1, max);
        if (progress > this.max) {
            progress = this.max;
        }
        if (draggingProgress > this.max) {
            draggingProgress = this.max;
        }
        invalidate();
    }

    int getProgress() {
        return tracking ? draggingProgress : progress;
    }

    void setProgress(int progress) {
        if (tracking) {
            return;
        }
        int clamped = Math.max(0, Math.min(max, progress));
        if (this.progress != clamped) {
            this.progress = clamped;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float left = Math.min(thumbRadius, w * 0.5f);
        float right = Math.max(left, w - thumbRadius);
        float cy = h * 0.5f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF273450);
        rect.set(left, cy - trackHeight * 0.5f, right, cy + trackHeight * 0.5f);
        canvas.drawRoundRect(rect, trackHeight * 0.5f, trackHeight * 0.5f, paint);

        float fraction = max > 0 ? getProgress() / (float) max : 0f;
        fraction = Math.max(0f, Math.min(1f, fraction));
        float thumbX = left + (right - left) * fraction;
        if (thumbX > left) {
            paint.setColor(Ui.ACCENT);
            rect.set(left, cy - trackHeight * 0.5f, thumbX, cy + trackHeight * 0.5f);
            canvas.drawRoundRect(rect, trackHeight * 0.5f, trackHeight * 0.5f, paint);
        }

        paint.setColor(Ui.TEXT_PRIMARY);
        canvas.drawCircle(thumbX, cy, thumbRadius, paint);
        paint.setColor(0xFF1A2238);
        canvas.drawCircle(thumbX, cy, thumbRadius * 0.42f, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!controlEnabled) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tracking = true;
                draggingProgress = progress;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                updateFromTouch(event.getX());
                if (listener != null) {
                    listener.onSeekStart();
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (tracking) {
                    updateFromTouch(event.getX());
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (tracking) {
                    updateFromTouch(event.getX());
                    tracking = false;
                    progress = draggingProgress;
                    invalidate();
                    if (listener != null) {
                        listener.onSeekEnd(progress);
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (tracking) {
                    tracking = false;
                    invalidate();
                    if (listener != null) {
                        listener.onSeekCancel();
                    }
                }
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private void updateFromTouch(float x) {
        float left = Math.min(thumbRadius, getWidth() * 0.5f);
        float right = Math.max(left, getWidth() - thumbRadius);
        float fraction = right > left ? (x - left) / (right - left) : 0f;
        fraction = Math.max(0f, Math.min(1f, fraction));
        int value = Math.round(fraction * max);
        if (value != draggingProgress) {
            draggingProgress = value;
            invalidate();
            if (listener != null) {
                listener.onSeekProgress(draggingProgress);
            }
        }
    }
}
