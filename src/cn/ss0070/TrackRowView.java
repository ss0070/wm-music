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

final class TrackRowView extends LinearLayout {
    private final View accentBar;
    private final FrameLayout thumb;
    private final IconView thumbIcon;
    private final TextView titleView;
    private final TextView subtitleView;
    private final TextView durationView;
    private final EqualizerView equalizerView;
    private final Drawable activeBg;
    private final Drawable inactiveBg;
    private final GradientDrawable[] thumbBackgrounds;

    private boolean boundActive;

    TrackRowView(Context context) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Ui.dp(context, 8f), 0, Ui.dp(context, 10f), 0);
        setClickable(true);
        setFocusable(true);

        activeBg = Ui.rippleRound(context, 0x2637D6C4, 0x3337D6C4, 12f, 1f);
        inactiveBg = Ui.rippleRound(context, 0x00000000, 0, 12f, 0f);
        setBackground(inactiveBg);
        boundActive = false;

        float barWidth = Ui.dp(context, 3f);
        accentBar = new View(context);
        accentBar.setBackground(Ui.rounded(Ui.ACCENT, barWidth * 0.5f));
        LayoutParams barLp = new LayoutParams(Ui.dp(context, 3f), Ui.dp(context, 26f));
        barLp.rightMargin = Ui.dp(context, 8f);
        addView(accentBar, barLp);

        float thumbSize = Ui.dp(context, 42f);
        thumb = new FrameLayout(context);
        LayoutParams thumbLp = new LayoutParams((int) thumbSize, (int) thumbSize);
        thumbLp.rightMargin = Ui.dp(context, 10f);
        addView(thumb, thumbLp);

        thumbIcon = new IconView(context);
        thumbIcon.setIcon(IconView.NOTE);
        thumbIcon.setColor(0xE6FFFFFF);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(
                Ui.dp(context, 18f), Ui.dp(context, 18f), Gravity.CENTER);
        thumb.addView(thumbIcon, iconLp);

        thumbBackgrounds = new GradientDrawable[]{
                Ui.gradient(0xFF2D6BFF, 0xFF37B6C4, Ui.dp(context, 10f), GradientDrawable.Orientation.TL_BR),
                Ui.gradient(0xFF6D4DFF, 0xFF35C4B5, Ui.dp(context, 10f), GradientDrawable.Orientation.TL_BR),
                Ui.gradient(0xFF2F52C9, 0xFF39C7E0, Ui.dp(context, 10f), GradientDrawable.Orientation.TL_BR)
        };

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        LayoutParams textLp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        addView(texts, textLp);

        titleView = Ui.text(context, "", 14f, Ui.TEXT_PRIMARY, Ui.medium());
        Ui.singleLine(titleView);
        texts.addView(titleView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        subtitleView = Ui.text(context, "", 11f, Ui.TEXT_SECONDARY, Ui.regular());
        Ui.singleLine(subtitleView);
        LayoutParams subLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(context, 3f);
        texts.addView(subtitleView, subLp);

        durationView = Ui.text(context, "", 11f, Ui.TEXT_TERTIARY, Ui.regular());
        Ui.singleLine(durationView);
        LayoutParams durLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        durLp.leftMargin = Ui.dp(context, 8f);
        addView(durationView, durLp);

        equalizerView = new EqualizerView(context);
        LayoutParams eqLp = new LayoutParams(Ui.dp(context, 18f), Ui.dp(context, 16f));
        eqLp.leftMargin = Ui.dp(context, 7f);
        addView(equalizerView, eqLp);
    }

    void bind(final LocalSource.Track track, int index, boolean current, boolean playing,
              final OnTrackClickListener listener) {
        String title = track.title == null ? "" : track.title.trim();
        if (title.isEmpty()) {
            title = "未知歌曲";
        }
        String artist = track.artist == null ? "" : track.artist.trim();
        String album = track.album == null ? "" : track.album.trim();
        String subtitle;
        if (!artist.isEmpty()) {
            subtitle = artist;
        } else if (!album.isEmpty()) {
            subtitle = album;
        } else {
            subtitle = "未知歌手";
        }
        titleView.setText(title);
        subtitleView.setText(subtitle);
        durationView.setText(formatDuration(track.durationMs));

        int thumbIndex = Math.abs(index) % thumbBackgrounds.length;
        thumb.setBackground(thumbBackgrounds[thumbIndex]);
        accentBar.setVisibility(current ? VISIBLE : INVISIBLE);
        boolean showEq = current && playing;
        equalizerView.setPlaying(showEq);
        equalizerView.setVisibility(showEq ? VISIBLE : INVISIBLE);

        if (boundActive != current) {
            boundActive = current;
            setBackground(current ? activeBg : inactiveBg);
        }
        setContentDescription("播放 " + title + "，" + subtitle);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) {
                    listener.onTrackClick(track);
                }
            }
        });
    }

    interface OnTrackClickListener {
        void onTrackClick(LocalSource.Track track);
    }

    static AbsListView.LayoutParams createListParams(Context context) {
        return new AbsListView.LayoutParams(
                LayoutParams.MATCH_PARENT,
                Ui.dp(context, 60f));
    }

    private static String formatDuration(long durationMs) {
        if (durationMs <= 0) {
            return "";
        }
        long totalSeconds = durationMs / 1000L;
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        if (minutes >= 100) {
            return minutes + ":" + (seconds < 10 ? "0" : "") + seconds;
        }
        return String.format(java.util.Locale.US, "%d:%02d", minutes, seconds);
    }
}
