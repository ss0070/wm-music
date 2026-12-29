package cn.ss0070;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.AbsListView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class GroupHeaderView extends LinearLayout {
    private final IconView arrowView;
    private final TextView titleView;
    private final TextView countView;

    GroupHeaderView(Context context) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Ui.dp(context, 8f), 0, Ui.dp(context, 10f), 0);
        setClickable(true);
        setFocusable(true);
        setBackground(Ui.rippleRound(context, 0x1A2B3652, 0, 9f, 0f));

        arrowView = new IconView(context);
        arrowView.setIcon(IconView.CHEVRON_UP);
        arrowView.setColor(Ui.TEXT_TERTIARY);
        int arrowSize = Ui.dp(context, 13f);
        LayoutParams arrowLp = new LayoutParams(arrowSize, arrowSize);
        arrowLp.rightMargin = Ui.dp(context, 6f);
        addView(arrowView, arrowLp);

        titleView = Ui.text(context, "", 12.5f, Ui.TEXT_PRIMARY, Ui.medium());
        Ui.singleLine(titleView);
        addView(titleView, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        countView = Ui.text(context, "", 10.5f, Ui.TEXT_TERTIARY, Ui.regular());
        Ui.singleLine(countView);
        LayoutParams countLp = new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        countLp.leftMargin = Ui.dp(context, 8f);
        addView(countView, countLp);
    }

    void bind(String title, int count, boolean expanded, View.OnClickListener listener) {
        String safeTitle = title != null && title.length() > 0 ? title : "未知分组";
        titleView.setText(safeTitle);
        countView.setText(count + " 首");
        arrowView.setIcon(expanded ? IconView.CHEVRON_UP : IconView.CHEVRON_DOWN);
        setContentDescription(safeTitle + "，" + count + " 首，点击"
                + (expanded ? "收起" : "展开"));
        setOnClickListener(listener);
    }

    static AbsListView.LayoutParams createListParams(Context context) {
        return new AbsListView.LayoutParams(
                LayoutParams.MATCH_PARENT,
                Ui.dp(context, 34f));
    }
}
