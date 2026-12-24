package cn.ss0070;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.Base64;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LyricsView extends View {
    private static final Pattern TIME_TAG = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern META_TAG = Pattern.compile("^\\[[a-zA-Z#]+:[^\\]]*\\]$");

    private static final class LyricLine {
        final long timeMs;
        final String text;

        LyricLine(long timeMs, String text) {
            this.timeMs = timeMs;
            this.text = text;
        }
    }

    private static final class DrawLine {
        String text;
        int logicalIndex;
        float y;
        float height;
    }

    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint inactivePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint placeholderTitlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint placeholderHintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final List<LyricLine> lines = new ArrayList<>();
    private final List<DrawLine> drawLines = new ArrayList<>();

    private boolean compact;
    private boolean large;
    private int activeIndex = -1;
    private long lastPositionMs;
    private long durationMs;

    private float contentHeight;
    private float activeCenterY;
    private boolean hasActive;
    private float scrollY;
    private float targetScrollY;
    private boolean geometryDirty = true;
    private boolean pendingAnimate;
    private ValueAnimator scrollAnimator;

    LyricsView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        activePaint.setTypeface(Ui.medium());
        inactivePaint.setTypeface(Ui.regular());
        placeholderTitlePaint.setTypeface(Ui.medium());
        placeholderHintPaint.setTypeface(Ui.regular());
        placeholderTitlePaint.setTextAlign(Paint.Align.CENTER);
        placeholderHintPaint.setTextAlign(Paint.Align.CENTER);
        activePaint.setTextAlign(Paint.Align.CENTER);
        inactivePaint.setTextAlign(Paint.Align.CENTER);
        applyTextSizes();
    }

    void setCompact(boolean compact) {
        if (this.compact == compact) {
            return;
        }
        this.compact = compact;
        applyTextSizes();
        geometryDirty = true;
        rebuildGeometry(false);
        invalidate();
    }

    void setLarge(boolean large) {
        if (this.large == large) {
            return;
        }
        this.large = large;
        applyTextSizes();
        geometryDirty = true;
        rebuildGeometry(false);
        invalidate();
    }

    private void applyTextSizes() {
        Context context = getContext();
        activePaint.setTextSize(Ui.sp(context, compact ? 14.5f : (large ? 22f : 16f)));
        inactivePaint.setTextSize(Ui.sp(context, compact ? 11.5f : (large ? 17f : 13f)));
        placeholderTitlePaint.setTextSize(Ui.sp(context, compact ? 14f : (large ? 20f : 15f)));
        placeholderHintPaint.setTextSize(Ui.sp(context, compact ? 11f : (large ? 14f : 12f)));
    }

    void setLyricsBase64(String base64, long durationMs) {
        this.durationMs = Math.max(0L, durationMs);
        this.lastPositionMs = 0L;
        lines.clear();
        String text = decodeBase64(base64);
        if (!text.isEmpty()) {
            parseLyrics(text, this.durationMs);
        }
        activeIndex = findActiveIndex(0L);
        geometryDirty = true;
        rebuildGeometry(false);
        invalidate();
    }

    void setPosition(long positionMs, long durationMs) {
        if (durationMs > 0) {
            this.durationMs = durationMs;
        }
        this.lastPositionMs = Math.max(0L, positionMs);
        int newActive = findActiveIndex(this.lastPositionMs);
        if (newActive != activeIndex) {
            activeIndex = newActive;
            geometryDirty = true;
            rebuildGeometry(true);
            invalidate();
        }
    }

    private String decodeBase64(String base64) {
        if (base64 == null) {
            return "";
        }
        String value = base64.trim();
        if (value.isEmpty()) {
            return "";
        }
        try {
            byte[] data = Base64.decode(value, Base64.DEFAULT);
            String text = new String(data, Charset.forName("UTF-8"));
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
                text = text.substring(1);
            }
            return text.replace("\r\n", "\n").replace('\r', '\n');
        } catch (Exception e) {
            return "";
        }
    }

    private void parseLyrics(String raw, long durationMs) {
        List<LyricLine> timed = new ArrayList<>();
        List<String> plain = new ArrayList<>();
        String[] rawLines = raw.split("\n");
        for (String rawLine : rawLines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher matcher = TIME_TAG.matcher(line);
            List<Long> times = new ArrayList<>();
            StringBuilder remaining = new StringBuilder();
            int lastEnd = 0;
            while (matcher.find()) {
                timeMatcher(matcher, times);
                remaining.append(line, lastEnd, matcher.start());
                lastEnd = matcher.end();
            }
            if (!times.isEmpty()) {
                remaining.append(line.substring(lastEnd));
                String text = remaining.toString().trim();
                if (!text.isEmpty()) {
                    for (Long time : times) {
                        timed.add(new LyricLine(time, text));
                    }
                }
                continue;
            }
            if (META_TAG.matcher(line).matches()) {
                continue;
            }
            plain.add(line);
        }

        if (!timed.isEmpty()) {
            Collections.sort(timed, new Comparator<LyricLine>() {
                @Override
                public int compare(LyricLine a, LyricLine b) {
                    if (a.timeMs < b.timeMs) {
                        return -1;
                    }
                    if (a.timeMs > b.timeMs) {
                        return 1;
                    }
                    return 0;
                }
            });
            lines.addAll(timed);
            return;
        }

        if (!plain.isEmpty()) {
            long step = durationMs > 0 ? Math.max(1200L, durationMs / plain.size()) : 4000L;
            for (int i = 0; i < plain.size(); i++) {
                lines.add(new LyricLine(i * step, plain.get(i)));
            }
        }
    }

    private static void timeMatcher(Matcher matcher, List<Long> out) {
        try {
            long minutes = Long.parseLong(matcher.group(1));
            long seconds = Long.parseLong(matcher.group(2));
            String frac = matcher.group(3);
            long millis = 0L;
            if (frac != null && !frac.isEmpty()) {
                if (frac.length() == 1) {
                    millis = Long.parseLong(frac) * 100L;
                } else if (frac.length() == 2) {
                    millis = Long.parseLong(frac) * 10L;
                } else {
                    millis = Long.parseLong(frac.substring(0, 3));
                }
            }
            out.add(minutes * 60000L + seconds * 1000L + millis);
        } catch (NumberFormatException ignored) {
        }
    }

    private int findActiveIndex(long positionMs) {
        if (lines.isEmpty()) {
            return -1;
        }
        long adjusted = positionMs + 80L;
        int result = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).timeMs <= adjusted) {
                result = i;
            } else {
                break;
            }
        }
        return result;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        geometryDirty = true;
        rebuildGeometry(false);
    }

    private void rebuildGeometry(boolean animate) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            pendingAnimate = animate;
            return;
        }
        pendingAnimate = false;
        geometryDirty = false;
        drawLines.clear();
        contentHeight = 0f;
        activeCenterY = 0f;
        hasActive = false;
        if (lines.isEmpty()) {
            cancelScrollAnimator();
            scrollY = 0f;
            targetScrollY = 0f;
            return;
        }

        Context context = getContext();
        float padH = Ui.dp(context, compact ? 6f : (large ? 24f : 10f));
        float maxWidth = Math.max(1f, w - padH * 2f);
        float gap = Ui.sp(context, compact ? 7f : (large ? 14f : 9f));
        float activeGap = Ui.sp(context, compact ? 10f : (large ? 20f : 13f));

        float y = 0f;
        for (int i = 0; i < lines.size(); i++) {
            boolean isActive = i == activeIndex;
            Paint paint = isActive ? activePaint : inactivePaint;
            float lineHeight = paint.getTextSize() * (isActive ? 1.38f : 1.5f);
            if (i > 0) {
                boolean adjacentActive = isActive || (i - 1 == activeIndex);
                y += adjacentActive ? activeGap : gap;
            }
            float blockTop = y;
            List<String> wrapped = wrapText(paint, lines.get(i).text, maxWidth);
            for (String sub : wrapped) {
                DrawLine drawLine = new DrawLine();
                drawLine.text = sub;
                drawLine.logicalIndex = i;
                drawLine.y = y;
                drawLine.height = lineHeight;
                drawLines.add(drawLine);
                y += lineHeight;
            }
            if (isActive) {
                hasActive = true;
                activeCenterY = (blockTop + y) * 0.5f;
            }
        }
        contentHeight = y;

        float viewportHeight = h;
        float topPad = viewportHeight * 0.40f;
        float bottomPad = viewportHeight * 0.45f;
        float maxScroll = Math.max(0f, topPad + contentHeight + bottomPad - viewportHeight);
        float target;
        if (hasActive) {
            float centerRatio = compact ? 0.44f : (large ? 0.48f : 0.46f);
            target = topPad + activeCenterY - viewportHeight * centerRatio;
        } else {
            target = topPad - viewportHeight * 0.20f;
        }
        if (target < 0f) {
            target = 0f;
        }
        if (target > maxScroll) {
            target = maxScroll;
        }
        targetScrollY = target;
        if (animate && !geometryDirty) {
            animateScrollTo(target);
        } else {
            cancelScrollAnimator();
            scrollY = target;
        }
    }

    private void animateScrollTo(float target) {
        if (scrollAnimator != null) {
            scrollAnimator.cancel();
            scrollAnimator = null;
        }
        if (Math.abs(target - scrollY) < 1f) {
            scrollY = target;
            invalidate();
            return;
        }
        scrollAnimator = ValueAnimator.ofFloat(scrollY, target);
        scrollAnimator.setDuration(380L);
        scrollAnimator.setInterpolator(new DecelerateInterpolator());
        scrollAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                scrollY = (Float) animation.getAnimatedValue();
                invalidate();
            }
        });
        scrollAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                scrollAnimator = null;
            }
        });
        scrollAnimator.start();
    }

    private void cancelScrollAnimator() {
        if (scrollAnimator != null) {
            scrollAnimator.cancel();
            scrollAnimator = null;
        }
    }

    private static List<String> wrapText(Paint paint, String text, float maxWidth) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            result.add("");
            return result;
        }
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            current.append(c);
            if (paint.measureText(current.toString()) > maxWidth && current.length() > 1) {
                current.setLength(current.length() - 1);
                result.add(current.toString());
                current.setLength(0);
                current.append(c);
            }
        }
        if (current.length() > 0) {
            result.add(current.toString());
        }
        if (result.isEmpty()) {
            result.add("");
        }
        return result;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        if (geometryDirty) {
            rebuildGeometry(pendingAnimate);
        }
        if (lines.isEmpty()) {
            drawPlaceholder(canvas, w, h);
            return;
        }
        float topPad = h * 0.40f;
        for (DrawLine drawLine : drawLines) {
            int logical = drawLine.logicalIndex;
            Paint paint;
            if (logical == activeIndex) {
                activePaint.setColor(Ui.TEXT_PRIMARY);
                paint = activePaint;
            } else {
                int distance = Math.abs(logical - activeIndex);
                float alpha;
                if (activeIndex < 0) {
                    alpha = 0.82f;
                } else if (distance <= 1) {
                    alpha = 0.88f;
                } else if (distance == 2) {
                    alpha = 0.62f;
                } else {
                    alpha = 0.42f;
                }
                inactivePaint.setColor(Ui.blendColor(Ui.TEXT_SECONDARY, alpha));
                paint = inactivePaint;
            }
            float baselineY = topPad + drawLine.y - scrollY;
            if (baselineY + drawLine.height < -Ui.dp(getContext(), 8f)
                    || baselineY > h + Ui.dp(getContext(), 8f)) {
                continue;
            }
            Paint.FontMetrics fm = paint.getFontMetrics();
            float baseline = baselineY + (drawLine.height - (fm.descent - fm.ascent)) * 0.5f - fm.ascent;
            canvas.drawText(drawLine.text, w * 0.5f, baseline, paint);
        }
    }

    private void drawPlaceholder(Canvas canvas, int w, int h) {
        Context context = getContext();
        float centerX = w * 0.5f;
        float baseY = h * 0.45f;
        placeholderTitlePaint.setColor(Ui.blendColor(Ui.TEXT_SECONDARY, 0.9f));
        canvas.drawText("暂无歌词", centerX, baseY, placeholderTitlePaint);
        placeholderHintPaint.setColor(Ui.TEXT_TERTIARY);
        float hintY = baseY + Ui.dp(context, compact ? 22f : (large ? 36f : 26f));
        String hint = "播放本地歌曲或带歌词的蓝牙音乐时显示";
        float maxWidth = w - Ui.dp(context, 24f);
        if (placeholderHintPaint.measureText(hint) <= maxWidth) {
            canvas.drawText(hint, centerX, hintY, placeholderHintPaint);
        } else {
            String first = "播放本地歌曲或带歌词的";
            String second = "蓝牙音乐时显示";
            canvas.drawText(first, centerX, hintY, placeholderHintPaint);
            canvas.drawText(second, centerX, hintY + Ui.dp(context, 17f), placeholderHintPaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        cancelScrollAnimator();
    }
}
