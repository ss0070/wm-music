package cn.ss0070;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import java.util.Arrays;
import java.util.Locale;

final class ClusterCardView extends View {
    interface Listener {
        void onPrevious();

        void onPlayPause();

        void onNext();
    }

    private final Listener listener;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint artworkPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint artistPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint chipPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint smallPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint bandPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path cardPath = new Path();
    private final Path coverPath = new Path();
    private final Path iconPath = new Path();
    private final RectF cardRect = new RectF();
    private final RectF coverRect = new RectF();
    private final RectF chipRect = new RectF();
    private final RectF tmpRect = new RectF();
    private final Rect srcRect = new Rect();

    private String title = "";
    private String artist = "";
    private String album = "";
    private String message = "";
    private String sourceLabel = "";
    private String artworkUrl = "";
    private long durationMs;
    private long positionMs;
    private boolean playing;
    private boolean radio;
    private static final int[] BACKGROUND_COLORS = {0xFF26395F, 0xFF192440, 0xFF11182C};
    private static final float[] BACKGROUND_POSITIONS = {0f, 0.55f, 1f};
    private static final int[] COVER_COLORS = {0xFF2B3D63, 0xFF1A2440, 0xFF11182C};
    private static final int[] PROGRESS_COLORS = {0xFF37D6C4, 0xFF4C8DFF};
    private static final int[] PLAY_COLORS = {0xFF4C8DFF, 0xFF37D6C4};

    private Bitmap artwork;
    private Bitmap backgroundBitmap;
    private Bitmap coverBitmap;
    private Bitmap playBitmap;

    ClusterCardView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        setClickable(true);
        setFocusable(false);
        strokePaint.setStyle(Paint.Style.STROKE);
        titlePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titlePaint.setTextSize(27f);
        titlePaint.setColor(0xFFF7FBFF);
        artistPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        artistPaint.setTextSize(18f);
        artistPaint.setColor(0xFF9AA9C7);
        chipPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        chipPaint.setTextSize(15f);
        chipPaint.setColor(0xFF8FF5E9);
        smallPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        smallPaint.setTextSize(13f);
        smallPaint.setColor(0xFF9AA9C7);
        bandPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        bandPaint.setTextSize(46f);
        bandPaint.setTextAlign(Paint.Align.CENTER);
        bandPaint.setColor(0xE6F7FBFF);
    }

    void setState(NowPlaying state) {
        if (state == null) {
            return;
        }
        title = clean(state.title);
        artist = clean(state.artist);
        album = clean(state.album);
        message = clean(state.message);
        sourceLabel = state.source != null ? state.source.label : "";
        radio = state.source == SourceType.RADIO;
        playing = state.playing;
        durationMs = Math.max(0, state.durationMs);
        positionMs = Math.max(0, state.positionMs);
        if (durationMs > 0 && positionMs > durationMs) {
            positionMs = durationMs;
        }
        String url = clean(state.artworkUrl);
        if (!url.equals(artworkUrl)) {
            artworkUrl = url;
            artwork = null;
            if (!url.isEmpty()) {
                ArtworkLoader.get(getContext()).load(url, new ArtworkLoader.Callback() {
                    @Override
                    public void onArtworkLoaded(String loadedUrl, Bitmap result) {
                        if (artworkUrl.equals(loadedUrl)) {
                            artwork = result;
                            invalidate();
                        }
                    }
                });
            }
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        cardRect.set(0f, 0f, w, h);
        float radius = Math.min(w, h) * 0.07f;
        cardPath.reset();
        cardPath.addRoundRect(cardRect, radius, radius, Path.Direction.CW);
        float coverLeft = w * 0.31f;
        float coverTop = h * 0.12f;
        float coverSize = w * 0.38f;
        coverRect.set(coverLeft, coverTop, coverLeft + coverSize, coverTop + coverSize);
        coverPath.reset();
        coverPath.addRoundRect(coverRect, coverSize * 0.12f, coverSize * 0.12f, Path.Direction.CW);
        recycleBitmap(backgroundBitmap);
        recycleBitmap(coverBitmap);
        recycleBitmap(playBitmap);
        backgroundBitmap = createVerticalGradientBitmap(w, h, BACKGROUND_COLORS, BACKGROUND_POSITIONS);
        coverBitmap = createVerticalGradientBitmap(
                Math.max(1, Math.round(coverRect.width())),
                Math.max(1, Math.round(coverRect.height())),
                COVER_COLORS, BACKGROUND_POSITIONS);
        playBitmap = createPlayBitmap(60);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float cx = w * 0.5f;

        fillPaint.setStyle(Paint.Style.FILL);
        if (backgroundBitmap != null && !backgroundBitmap.isRecycled()) {
            canvas.save();
            canvas.clipPath(cardPath);
            canvas.drawBitmap(backgroundBitmap, 0f, 0f, null);
            canvas.restore();
        } else {
            fillPaint.setColor(0xFF192440);
            canvas.drawPath(cardPath, fillPaint);
        }

        strokePaint.setStrokeWidth(1.4f);
        strokePaint.setColor(0x557CA6DC);
        canvas.drawPath(cardPath, strokePaint);

        drawSourceChip(canvas, w);
        drawCover(canvas);
        drawTexts(canvas, w);
        drawFooter(canvas, w, h, cx);
        drawControls(canvas, w, h, cx);
    }

    private void drawSourceChip(Canvas canvas, int w) {
        String text = sourceLabel.length() > 0 ? sourceLabel : "音乐";
        float padH = 12f;
        float chipH = 28f;
        float left = w * 0.06f;
        float top = 22f;
        float textWidth = chipPaint.measureText(text);
        chipRect.set(left, top, left + textWidth + padH * 2f, top + chipH);
        fillPaint.setColor(0x2E37D6C4);
        canvas.drawRoundRect(chipRect, chipH * 0.5f, chipH * 0.5f, fillPaint);
        strokePaint.setStrokeWidth(1f);
        strokePaint.setColor(0x6637D6C4);
        canvas.drawRoundRect(chipRect, chipH * 0.5f, chipH * 0.5f, strokePaint);
        canvas.drawText(text, left + padH, centerBaseline(chipRect, chipPaint), chipPaint);
    }

    private void drawCover(Canvas canvas) {
        if (coverRect.isEmpty()) {
            return;
        }
        canvas.save();
        canvas.clipPath(coverPath);
        if (artwork != null && !artwork.isRecycled()) {
            drawCenterCrop(canvas);
        } else if (radio) {
            drawCoverBackground(canvas);
            String band = radioBand();
            canvas.drawText(band, coverRect.centerX(),
                    centerBaseline(coverRect, bandPaint), bandPaint);
        } else {
            drawCoverBackground(canvas);
            drawFallbackNote(canvas);
        }
        canvas.restore();

        strokePaint.setStrokeWidth(1.2f);
        strokePaint.setColor(0x55A8D4FF);
        canvas.drawPath(coverPath, strokePaint);
    }

    private void drawCenterCrop(Canvas canvas) {
        int bw = artwork.getWidth();
        int bh = artwork.getHeight();
        if (bw <= 0 || bh <= 0) {
            return;
        }
        float srcRatio = bw / (float) bh;
        if (srcRatio > 1f) {
            int cropW = Math.round(bh * 1f);
            int left = (bw - cropW) / 2;
            srcRect.set(left, 0, left + cropW, bh);
        } else {
            int cropH = Math.round(bw / 1f);
            int top = (bh - cropH) / 2;
            srcRect.set(0, top, bw, top + cropH);
        }
        canvas.drawBitmap(artwork, srcRect, coverRect, artworkPaint);
    }

    private void drawCoverBackground(Canvas canvas) {
        if (coverBitmap != null && !coverBitmap.isRecycled()) {
            canvas.drawBitmap(coverBitmap, coverRect.left, coverRect.top, null);
        } else {
            fillPaint.setColor(0xFF1A2440);
            canvas.drawRect(coverRect, fillPaint);
        }
    }

    private void drawFallbackNote(Canvas canvas) {
        float size = coverRect.width() * 0.42f;
        float left = coverRect.centerX() - size * 0.5f;
        float top = coverRect.centerY() - size * 0.5f;
        iconPaint.setColor(0xD9F7FBFF);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
        canvas.save();
        canvas.translate(left, top);
        canvas.scale(size, size);
        iconPaint.setStyle(Paint.Style.FILL);
        canvas.save();
        canvas.rotate(-22f, 0.36f, 0.70f);
        tmpRect.set(0.18f, 0.61f, 0.52f, 0.79f);
        canvas.drawOval(tmpRect, iconPaint);
        canvas.restore();
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeWidth(0.085f);
        iconPath.reset();
        iconPath.moveTo(0.46f, 0.69f);
        iconPath.lineTo(0.46f, 0.19f);
        iconPath.lineTo(0.74f, 0.27f);
        iconPath.lineTo(0.74f, 0.45f);
        canvas.drawPath(iconPath, iconPaint);
        canvas.restore();
    }

    private void drawTexts(Canvas canvas, int w) {
        float maxWidth = w * 0.86f;
        float titleBaseline = getHeight() * 0.535f;
        boolean waiting = title.length() == 0;
        String displayTitle = waiting
                ? (message.length() > 0 ? message : "未在播放")
                : title;
        CharSequence titleText = TextUtils.ellipsize(
                displayTitle, titlePaint, maxWidth, TextUtils.TruncateAt.END);
        titlePaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(titleText.toString(), w * 0.5f, titleBaseline, titlePaint);

        String sub = artist.length() > 0 ? artist : album;
        if (sub.length() == 0 && waiting) {
            sub = "等待播放";
        }
        if (sub.length() > 0) {
            CharSequence subText = TextUtils.ellipsize(
                    sub, artistPaint, maxWidth, TextUtils.TruncateAt.END);
            artistPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(subText.toString(), w * 0.5f, getHeight() * 0.60f, artistPaint);
        }
    }

    private void drawFooter(Canvas canvas, int w, int h, float cx) {
        float left = w * 0.11f;
        float right = w * 0.89f;
        if (radio) {
            String label = "LIVE";
            float textWidth = smallPaint.measureText(label);
            float dotRadius = 3.5f;
            float total = dotRadius * 2f + 7f + textWidth;
            float start = cx - total * 0.5f;
            float y = h * 0.70f;
            fillPaint.setColor(0xFF37D6C4);
            canvas.drawCircle(start + dotRadius, y, dotRadius, fillPaint);
            smallPaint.setColor(0xFF8FF5E9);
            smallPaint.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(label, start + dotRadius * 2f + 7f, y - (smallPaint.ascent() + smallPaint.descent()) * 0.5f, smallPaint);
            smallPaint.setColor(0xFF9AA9C7);
            return;
        }
        if (durationMs <= 0) {
            return;
        }
        float barTop = h * 0.655f;
        float barHeight = 5f;
        float barRadius = barHeight * 0.5f;
        tmpRect.set(left, barTop, right, barTop + barHeight);
        fillPaint.setColor(0x33FFFFFF);
        canvas.drawRoundRect(tmpRect, barRadius, barRadius, fillPaint);
        float ratio = Math.max(0f, Math.min(1f, positionMs / (float) durationMs));
        if (ratio > 0f) {
            float fillRight = left + Math.max(barHeight, (right - left) * ratio);
            tmpRect.set(left, barTop, fillRight, barTop + barHeight);
            fillPaint.setColor(gradientColor(PROGRESS_COLORS, null, ratio * 0.5f));
            canvas.drawRoundRect(tmpRect, barRadius, barRadius, fillPaint);
        }
        smallPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(formatTime(positionMs), left, h * 0.705f, smallPaint);
        smallPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(formatTime(durationMs), right, h * 0.705f, smallPaint);
        smallPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawControls(Canvas canvas, int w, int h, float cx) {
        float cy = h * 0.82f;
        float sideOffset = w * 0.215f;
        iconPaint.setColor(0xF2F7FBFF);
        iconPaint.setStyle(Paint.Style.FILL);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
        drawPreviousIcon(canvas, cx - sideOffset, cy);
        drawNextIcon(canvas, cx + sideOffset, cy);

        if (playBitmap != null && !playBitmap.isRecycled()) {
            canvas.drawBitmap(playBitmap, Math.round(cx) - 30f, Math.round(cy) - 30f, null);
        } else {
            fillPaint.setColor(0xFF3BB4EE);
            canvas.drawCircle(cx, cy, 30f, fillPaint);
        }
        strokePaint.setStrokeWidth(1f);
        strokePaint.setColor(0x40FFFFFF);
        canvas.drawCircle(cx, cy, 30f, strokePaint);

        iconPaint.setColor(0xFF05171E);
        if (playing) {
            tmpRect.set(cx - 9f, cy - 11f, cx - 3f, cy + 11f);
            canvas.drawRoundRect(tmpRect, 1.5f, 1.5f, iconPaint);
            tmpRect.set(cx + 3f, cy - 11f, cx + 9f, cy + 11f);
            canvas.drawRoundRect(tmpRect, 1.5f, 1.5f, iconPaint);
        } else {
            iconPath.reset();
            iconPath.moveTo(cx - 6f, cy - 11f);
            iconPath.lineTo(cx + 12f, cy);
            iconPath.lineTo(cx - 6f, cy + 11f);
            iconPath.close();
            canvas.drawPath(iconPath, iconPaint);
        }
    }

    private void drawPreviousIcon(Canvas canvas, float cx, float cy) {
        float size = 26f;
        canvas.save();
        canvas.translate(cx - size * 0.5f, cy - size * 0.5f);
        canvas.scale(size, size);
        tmpRect.set(0.24f, 0.25f, 0.34f, 0.75f);
        canvas.drawRoundRect(tmpRect, 0.04f, 0.04f, iconPaint);
        iconPath.reset();
        iconPath.moveTo(0.76f, 0.22f);
        iconPath.lineTo(0.76f, 0.78f);
        iconPath.lineTo(0.38f, 0.50f);
        iconPath.close();
        canvas.drawPath(iconPath, iconPaint);
        canvas.restore();
    }

    private void drawNextIcon(Canvas canvas, float cx, float cy) {
        float size = 26f;
        canvas.save();
        canvas.translate(cx - size * 0.5f, cy - size * 0.5f);
        canvas.scale(size, size);
        tmpRect.set(0.66f, 0.25f, 0.76f, 0.75f);
        canvas.drawRoundRect(tmpRect, 0.04f, 0.04f, iconPaint);
        iconPath.reset();
        iconPath.moveTo(0.24f, 0.22f);
        iconPath.lineTo(0.24f, 0.78f);
        iconPath.lineTo(0.62f, 0.50f);
        iconPath.close();
        canvas.drawPath(iconPath, iconPaint);
        canvas.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            return true;
        }
        if (event.getAction() == MotionEvent.ACTION_UP) {
            performClick();
            if (listener != null) {
                float x = event.getX();
                float y = event.getY();
                float cx = getWidth() * 0.5f;
                float cy = getHeight() * 0.82f;
                float dx = x - cx;
                float dy = y - cy;
                if (dx * dx + dy * dy <= 42f * 42f) {
                    listener.onPlayPause();
                } else if (x < cx && y > getHeight() * 0.72f && y < getHeight() * 0.94f) {
                    listener.onPrevious();
                } else if (x > cx && y > getHeight() * 0.72f && y < getHeight() * 0.94f) {
                    listener.onNext();
                }
            }
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private String radioBand() {
        String combined = title + " " + artist;
        if (combined.contains("AM ")) {
            return "AM";
        }
        return "FM";
    }

    private static Bitmap createVerticalGradientBitmap(int width, int height, int[] colors, float[] positions) {
        if (width <= 0 || height <= 0) {
            return null;
        }
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            float t = height == 1 ? 0f : y / (float) (height - 1);
            int color = gradientColor(colors, positions, t);
            Arrays.fill(pixels, y * width, (y + 1) * width, color);
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
        return bitmap;
    }

    private static Bitmap createPlayBitmap(int size) {
        int[] pixels = new int[size * size];
        float center = (size - 1) * 0.5f;
        float radius = size * 0.5f;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - center;
                float dy = y - center;
                float edge = radius - (float) Math.sqrt(dx * dx + dy * dy);
                if (edge <= 0f) {
                    pixels[y * size + x] = 0;
                    continue;
                }
                int alpha = edge >= 1f ? 0xFF : Math.round(edge * 255f);
                float t = (x + y) / (2f * (size - 1));
                int color = gradientColor(PLAY_COLORS, null, t);
                pixels[y * size + x] = (alpha << 24) | (color & 0x00FFFFFF);
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size);
        return bitmap;
    }

    private static int gradientColor(int[] colors, float[] positions, float t) {
        if (colors == null || colors.length == 0) {
            return 0xFF000000;
        }
        if (t <= 0f) {
            return colors[0];
        }
        if (t >= 1f) {
            return colors[colors.length - 1];
        }
        for (int i = 1; i < colors.length; i++) {
            float p0 = positions == null ? (i - 1) / (float) (colors.length - 1) : positions[i - 1];
            float p1 = positions == null ? i / (float) (colors.length - 1) : positions[i];
            if (t <= p1) {
                float f = p1 <= p0 ? 0f : (t - p0) / (p1 - p0);
                return blendColor(colors[i - 1], colors[i], f);
            }
        }
        return colors[colors.length - 1];
    }

    private static int blendColor(int c0, int c1, float f) {
        int a = Math.round(((c0 >>> 24) & 0xFF) + (((c1 >>> 24) & 0xFF) - ((c0 >>> 24) & 0xFF)) * f);
        int r = Math.round(((c0 >>> 16) & 0xFF) + (((c1 >>> 16) & 0xFF) - ((c0 >>> 16) & 0xFF)) * f);
        int g = Math.round(((c0 >>> 8) & 0xFF) + (((c1 >>> 8) & 0xFF) - ((c0 >>> 8) & 0xFF)) * f);
        int b = Math.round((c0 & 0xFF) + ((c1 & 0xFF) - (c0 & 0xFF)) * f);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static void recycleBitmap(Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }

    private static float centerBaseline(RectF rect, Paint paint) {
        return rect.centerY() - (paint.ascent() + paint.descent()) * 0.5f;
    }

    private static String formatTime(long ms) {
        long totalSeconds = Math.max(0, ms) / 1000L;
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
