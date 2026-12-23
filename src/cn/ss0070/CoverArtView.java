package cn.ss0070;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

final class CoverArtView extends View {
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final RectF cardRect = new RectF();
    private final Rect srcRect = new Rect();
    private final Path notePath = new Path();
    private final RectF noteRect = new RectF();

    private LinearGradient fallbackGradient;
    private Bitmap bitmap;
    private String requestedUrl = "";
    private boolean loading;
    private float radius;
    private float contentSize;

    CoverArtView(Context context) {
        super(context);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        setContentDescription("专辑封面");
        strokePaint.setStyle(Paint.Style.STROKE);
    }

    void setArtworkUrl(String rawUrl) {
        String url = rawUrl == null ? "" : rawUrl.trim();
        if (url.equals(requestedUrl)) {
            return;
        }
        requestedUrl = url;
        bitmap = null;
        loading = false;
        if (url.isEmpty()) {
            invalidate();
            return;
        }
        loading = true;
        invalidate();
        ArtworkLoader.get(getContext()).load(url, new ArtworkLoader.Callback() {
            @Override
            public void onArtworkLoaded(String loadedUrl, Bitmap result) {
                if (!requestedUrl.equals(loadedUrl)) {
                    return;
                }
                loading = false;
                bitmap = result;
                invalidate();
            }
        });
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateGeometry(w, h);
    }

    private void updateGeometry(int w, int h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        float size = Math.min(w, h);
        float inset = size * 0.055f;
        cardRect.set(inset, inset, w - inset, h - inset);
        contentSize = cardRect.width();
        radius = contentSize * 0.075f;
        clipPath.reset();
        clipPath.addRoundRect(cardRect, radius, radius, Path.Direction.CW);
        fallbackGradient = new LinearGradient(
                cardRect.left, cardRect.top, cardRect.right, cardRect.bottom,
                new int[]{0xFF2B3D63, 0xFF1A2440, 0xFF11182C},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || cardRect.isEmpty()) {
            return;
        }

        canvas.save();
        canvas.clipPath(clipPath);
        if (bitmap != null && !bitmap.isRecycled()) {
            drawCenterCrop(canvas);
        } else {
            drawFallback(canvas);
        }
        canvas.restore();

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(Math.max(1f, Ui.dp(getContext(), 1f)));
        strokePaint.setColor(0x55A8D4FF);
        canvas.drawRoundRect(cardRect, radius, radius, strokePaint);

        float innerInset = Math.max(1f, Ui.dp(getContext(), 0.8f));
        strokePaint.setStrokeWidth(innerInset);
        strokePaint.setColor(0x22FFFFFF);
        RectF inner = new RectF(cardRect);
        inner.inset(innerInset * 1.5f, innerInset * 1.5f);
        canvas.drawRoundRect(inner, Math.max(1f, radius - innerInset), Math.max(1f, radius - innerInset), strokePaint);
    }

    private void drawCenterCrop(Canvas canvas) {
        int bw = bitmap.getWidth();
        int bh = bitmap.getHeight();
        if (bw <= 0 || bh <= 0) {
            drawFallback(canvas);
            return;
        }
        float targetRatio = contentSize / Math.max(1f, contentSize);
        float srcRatio = bw / (float) bh;
        if (srcRatio > targetRatio) {
            int cropW = Math.round(bh * targetRatio);
            int left = (bw - cropW) / 2;
            srcRect.set(left, 0, left + cropW, bh);
        } else {
            int cropH = Math.round(bw / targetRatio);
            int top = (bh - cropH) / 2;
            srcRect.set(0, top, bw, top + cropH);
        }
        canvas.drawBitmap(bitmap, srcRect, cardRect, bitmapPaint);

        fillPaint.setShader(null);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(0x14000000);
        canvas.drawRect(cardRect, fillPaint);
    }

    private void drawFallback(Canvas canvas) {
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setShader(fallbackGradient);
        canvas.drawRect(cardRect, fillPaint);
        fillPaint.setShader(null);

        float cx = cardRect.centerX();
        float cy = cardRect.centerY();
        float s = contentSize;

        fillPaint.setColor(0x2237D6C4);
        canvas.drawCircle(cx, cy, s * 0.405f, fillPaint);
        fillPaint.setColor(0x1F4C8DFF);
        canvas.drawCircle(cx, cy, s * 0.34f, fillPaint);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(Math.max(1f, s * 0.006f));
        for (int i = 0; i < 4; i++) {
            float r = s * (0.42f - i * 0.035f);
            strokePaint.setColor(i % 2 == 0 ? 0x3337D6C4 : 0x224C8DFF);
            canvas.drawCircle(cx, cy, r, strokePaint);
        }

        fillPaint.setColor(0x4037D6C4);
        canvas.drawCircle(cx, cy, s * 0.205f, fillPaint);
        strokePaint.setColor(0x6637D6C4);
        strokePaint.setStrokeWidth(Math.max(1f, s * 0.008f));
        canvas.drawCircle(cx, cy, s * 0.205f, strokePaint);

        drawNote(canvas, cx, cy, s * 0.23f, 0xE637D6C4);
    }

    private void drawNote(Canvas canvas, float cx, float cy, float size, int color) {
        canvas.save();
        canvas.translate(cx - size * 0.5f, cy - size * 0.5f);
        canvas.scale(size, size);
        notePath.reset();

        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(color);
        canvas.save();
        canvas.rotate(-22f, 0.36f, 0.70f);
        noteRect.set(0.18f, 0.61f, 0.52f, 0.79f);
        canvas.drawOval(noteRect, fillPaint);
        canvas.restore();

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        strokePaint.setStrokeWidth(0.085f);
        strokePaint.setColor(color);
        notePath.moveTo(0.46f, 0.69f);
        notePath.lineTo(0.46f, 0.19f);
        notePath.lineTo(0.74f, 0.27f);
        notePath.lineTo(0.74f, 0.45f);
        canvas.drawPath(notePath, strokePaint);
        canvas.restore();
    }
}
