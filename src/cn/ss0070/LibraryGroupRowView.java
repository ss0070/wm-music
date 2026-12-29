package cn.ss0070;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

final class LibraryGroupRowView extends FrameLayout {
    static final int KIND_ALL = 0;
    static final int KIND_FOLDER = 1;
    static final int KIND_ARTIST = 2;
    static final int KIND_ALBUM = 3;

    private final View accentBar;
    private final IconView iconView;
    private final FrameLayout thumbView;
    private final TextView titleView;
    private final TextView countView;
    private final Drawable selectedBg;
    private final Drawable inactiveBg;
    private final GradientDrawable[] thumbBackgrounds;

    private boolean boundSelected;

    LibraryGroupRowView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);

        float radius = Ui.dp(context, 12f);
        GradientDrawable selected = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x2B37D6C4, 0x0F37D6C4});
        selected.setShape(GradientDrawable.RECTANGLE);
        selected.setCornerRadius(radius);
        selected.setStroke(Math.max(1, Ui.dp(context, 1f)), 0x4D37D6C4);
        selectedBg = Ui.ripple(context, selected, radius, false);
        inactiveBg = Ui.rippleRound(context, 0x00000000, 0, 12f, 0f);
        setBackground(inactiveBg);
        boundSelected = false;

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setPadding(Ui.dp(context, 8f), 0, Ui.dp(context, 9f), 0);
        addView(content, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        iconView = new IconView(context);
        int iconSize = Ui.dp(context, 18f);
        LinearLayout.LayoutParams iconLp =
                new LinearLayout.LayoutParams(iconSize, iconSize);
        iconLp.rightMargin = Ui.dp(context, 7f);
        content.addView(iconView, iconLp);

        int thumbSize = Ui.dp(context, 23f);
        thumbView = new FrameLayout(context);
        LinearLayout.LayoutParams thumbLp =
                new LinearLayout.LayoutParams(thumbSize, thumbSize);
        thumbLp.rightMargin = Ui.dp(context, 7f);
        content.addView(thumbView, thumbLp);

        IconView thumbIcon = new IconView(context);
        thumbIcon.setIcon(IconView.NOTE);
        thumbIcon.setColor(0xE6FFFFFF);
        int thumbIconSize = Ui.dp(context, 11f);
        thumbView.addView(thumbIcon, new FrameLayout.LayoutParams(
                thumbIconSize, thumbIconSize, Gravity.CENTER));

        thumbBackgrounds = new GradientDrawable[]{
                albumThumb(context, 0xFF2D6BFF, 0xFF37B6C4),
                albumThumb(context, 0xFF6D4DFF, 0xFF35C4B5),
                albumThumb(context, 0xFF2F52C9, 0xFF39C7E0)
        };

        titleView = Ui.text(context, "", 10.5f, 0xFFD6E1F3, Ui.regular());
        Ui.singleLine(titleView);
        content.addView(titleView, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1f));

        countView = Ui.text(context, "", 8.5f, Ui.TEXT_TERTIARY, Ui.regular());
        Ui.singleLine(countView);
        LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        countLp.leftMargin = Ui.dp(context, 6f);
        content.addView(countView, countLp);

        accentBar = new View(context);
        accentBar.setBackground(Ui.rounded(Ui.ACCENT, Ui.dp(context, 2f)));
        addView(accentBar, new FrameLayout.LayoutParams(
                Ui.dp(context, 3f), Ui.dp(context, 29f),
                Gravity.START | Gravity.CENTER_VERTICAL));
    }

    private static GradientDrawable albumThumb(Context context, int startColor, int endColor) {
        GradientDrawable drawable = Ui.gradient(startColor, endColor,
                Ui.dp(context, 7f), GradientDrawable.Orientation.TL_BR);
        drawable.setStroke(Math.max(1, Ui.dp(context, 1f)), 0x1AFFFFFF);
        return drawable;
    }

    void bind(String title, int count, boolean selected, int kind, int thumbIndex,
              final OnClickListener listener) {
        String safeTitle = title != null && title.length() > 0 ? title : "未命名";
        titleView.setText(safeTitle);
        countView.setText(String.valueOf(Math.max(0, count)));

        boolean album = kind == KIND_ALBUM;
        iconView.setVisibility(album ? GONE : VISIBLE);
        thumbView.setVisibility(album ? VISIBLE : GONE);
        if (album) {
            thumbView.setBackground(thumbBackgrounds[
                    Math.abs(thumbIndex) % thumbBackgrounds.length]);
        } else {
            int icon;
            if (kind == KIND_ALL) {
                icon = IconView.GRID;
            } else if (kind == KIND_ARTIST) {
                icon = IconView.ARTIST;
            } else {
                icon = IconView.FOLDER;
            }
            iconView.setIcon(icon);
        }

        int accentBright = 0xFF58E8D7;
        iconView.setColor(selected ? accentBright : 0xFF7890BC);
        titleView.setTextColor(selected ? 0xFFF4FCFF : 0xFFD6E1F3);
        titleView.setTypeface(selected ? Ui.medium() : Ui.regular());
        countView.setTextColor(selected ? accentBright : Ui.TEXT_TERTIARY);
        accentBar.setVisibility(selected ? VISIBLE : INVISIBLE);

        if (boundSelected != selected) {
            boundSelected = selected;
            setBackground(selected ? selectedBg : inactiveBg);
        }
        setContentDescription(safeTitle + "，" + count + " 首"
                + (selected ? "，已选中" : ""));
        setOnClickListener(listener);
    }

    static AbsListView.LayoutParams createListParams(Context context) {
        return new AbsListView.LayoutParams(
                LayoutParams.MATCH_PARENT,
                Ui.dp(context, 59f));
    }
}
