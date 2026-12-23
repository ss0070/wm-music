package cn.ss0070;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

final class SourceTabView extends LinearLayout {
    private final IconView iconView;
    private final TextView labelView;
    private final TextView badgeView;
    private final String label;
    private final boolean hasBadge;
    private final int radiusPx;
    private boolean active;

    SourceTabView(Context context, int icon, String label, boolean hasBadge, boolean compact) {
        super(context);
        this.label = label;
        this.hasBadge = hasBadge;
        this.radiusPx = Ui.dp(context, 18f);

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        setClickable(true);
        setFocusable(true);
        int padH = Ui.dp(context, compact ? 6f : 10f);
        setPadding(padH, 0, padH, 0);

        iconView = new IconView(context);
        iconView.setIcon(icon);
        if (compact) {
            iconView.setVisibility(GONE);
            addView(iconView, new LayoutParams(0, 0));
        } else {
            LayoutParams iconLp = new LayoutParams(Ui.dp(context, 15f), Ui.dp(context, 15f));
            addView(iconView, iconLp);
        }

        labelView = Ui.text(context, label, compact ? 11f : 12.5f,
                Ui.TEXT_SECONDARY, Ui.medium());
        Ui.singleLine(labelView);
        LayoutParams labelLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        labelLp.leftMargin = compact ? 0 : Ui.dp(context, 5f);
        addView(labelView, labelLp);

        int badgePadH = Ui.dp(context, compact ? 2f : 5f);
        badgeView = Ui.text(context, "稍后上线", compact ? 8f : 9f, Ui.ACCENT, Ui.medium());
        badgeView.setPadding(badgePadH, Ui.dp(context, 2f), badgePadH, Ui.dp(context, 2f));
        badgeView.setVisibility(hasBadge ? VISIBLE : GONE);
        LayoutParams badgeLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        badgeLp.leftMargin = Ui.dp(context, compact ? 2f : 4f);
        addView(badgeView, badgeLp);

        setContentDescription(label + (hasBadge ? "，稍后上线" : ""));
        applyState(true);
    }

    void setActive(boolean active) {
        if (this.active == active) {
            return;
        }
        this.active = active;
        applyState(true);
    }

    private void applyState(boolean forceBackground) {
        Context context = getContext();
        int contentColor = active ? Ui.DARK_TEXT : Ui.TEXT_SECONDARY;
        iconView.setColor(contentColor);
        labelView.setTextColor(contentColor);
        if (hasBadge) {
            if (active) {
                badgeView.setTextColor(Ui.DARK_TEXT);
                badgeView.setBackground(Ui.rounded(0x3305171E, Ui.dp(context, 7f)));
            } else {
                badgeView.setTextColor(Ui.ACCENT);
                badgeView.setBackground(Ui.rounded(Ui.ACCENT_SOFT, Ui.dp(context, 7f)));
            }
        }
        if (forceBackground || active) {
            Drawable content;
            if (active) {
                content = Ui.gradient(Ui.ACCENT, 0xFF4FB8F8, radiusPx, GradientDrawable.Orientation.LEFT_RIGHT);
            } else {
                content = Ui.rounded(Color.TRANSPARENT, radiusPx);
            }
            setBackground(Ui.ripple(context, content, radiusPx, false));
        }
    }
}
