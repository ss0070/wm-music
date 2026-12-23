package cn.ss0070;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

final class Ui {
    static final int BG_TOP = 0xFF0B1020;
    static final int BG_BOTTOM = 0xFF141A2E;

    static final int CARD = 0xE61A2238;
    static final int CARD_SOLID = 0xFF1A2238;
    static final int CARD_STROKE = 0x337C9CC7;
    static final int FIELD_BG = 0xFF111A2C;
    static final int CHIP_BG = 0xFF26324D;

    static final int ACCENT = 0xFF37D6C4;
    static final int ACCENT_2 = 0xFF4C8DFF;
    static final int ACCENT_SOFT = 0x2637D6C4;
    static final int DARK_TEXT = 0xFF05171E;

    static final int TEXT_PRIMARY = 0xFFF7FBFF;
    static final int TEXT_SECONDARY = 0xFF9AA9C7;
    static final int TEXT_TERTIARY = 0xFF6F7F9F;

    static final int RIPPLE = 0x40FFFFFF;

    private static final float LAYOUT_SCALE = 1.5f;
    private static final float TEXT_SCALE = 1.3f;

    private Ui() {
    }

    static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value * LAYOUT_SCALE,
                context.getResources().getDisplayMetrics()));
    }

    static float sp(Context context, float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, value * LAYOUT_SCALE * TEXT_SCALE,
                context.getResources().getDisplayMetrics());
    }

    static void textSize(TextView view, Context context, float sizeSp) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(context, sizeSp));
    }

    static Typeface regular() {
        return Typeface.create("sans-serif", Typeface.NORMAL);
    }

    static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    static Typeface bold() {
        return Typeface.create("sans-serif", Typeface.BOLD);
    }

    static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(color);
        drawable.setCornerRadius(radiusPx);
        return drawable;
    }

    static GradientDrawable roundedStroke(int color, float radiusPx, int strokeColor, float strokeWidthPx) {
        GradientDrawable drawable = rounded(color, radiusPx);
        if (strokeWidthPx > 0f) {
            drawable.setStroke(Math.max(1, Math.round(strokeWidthPx)), strokeColor);
        }
        return drawable;
    }

    static GradientDrawable oval(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    static GradientDrawable gradient(int startColor, int endColor, float radiusPx,
                                     GradientDrawable.Orientation orientation) {
        GradientDrawable drawable = new GradientDrawable(
                orientation, new int[]{startColor, endColor});
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radiusPx);
        return drawable;
    }

    static GradientDrawable gradientOval(int startColor, int endColor) {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{startColor, endColor});
        drawable.setShape(GradientDrawable.OVAL);
        return drawable;
    }

    static Drawable ripple(Context context, Drawable content, float radiusPx, boolean circle) {
        Drawable mask = null;
        if (circle) {
            mask = oval(Color.WHITE);
        } else if (radiusPx > 0f) {
            mask = rounded(Color.WHITE, radiusPx);
        }
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE), content, mask);
    }

    static Drawable rippleRound(Context context, int fillColor, int strokeColor,
                                float radiusDp, float strokeDp) {
        float radiusPx = dp(context, radiusDp);
        GradientDrawable content = rounded(fillColor, radiusPx);
        if (strokeDp > 0f) {
            content.setStroke(Math.max(1, dp(context, strokeDp)), strokeColor);
        }
        return ripple(context, content, radiusPx, false);
    }

    static Drawable rippleCircle(Context context, int fillColor) {
        GradientDrawable content = oval(fillColor);
        return ripple(context, content, 0f, true);
    }

    static Drawable card(Context context, float radiusDp) {
        float radiusPx = dp(context, radiusDp);
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xF21D2740, 0xE6161F35});
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radiusPx);
        drawable.setStroke(Math.max(1, dp(context, 1f)), CARD_STROKE);
        return drawable;
    }

    static Drawable cardOpaque(Context context, float radiusDp) {
        float radiusPx = dp(context, radiusDp);
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF1D2740, 0xFF161F35});
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radiusPx);
        drawable.setStroke(Math.max(1, dp(context, 1f)), CARD_STROKE);
        return drawable;
    }

    static TextView text(Context context, CharSequence content, float sizeSp,
                         int color, Typeface typeface) {
        TextView view = new TextView(context);
        view.setText(content);
        textSize(view, context, sizeSp);
        view.setTextColor(color);
        if (typeface != null) {
            view.setTypeface(typeface);
        }
        view.setIncludeFontPadding(false);
        view.setLineSpacing(0f, 1f);
        return view;
    }

    static void singleLine(TextView view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
    }

    static void setMargins(View view, int left, int top, int right, int bottom) {
        if (view.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
            android.view.ViewGroup.MarginLayoutParams lp =
                    (android.view.ViewGroup.MarginLayoutParams) view.getLayoutParams();
            lp.setMargins(left, top, right, bottom);
            view.setLayoutParams(lp);
        }
    }

    static int blendColor(int color, float alpha) {
        int a = Math.round(Color.alpha(color) * alpha);
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }
}
