package cn.ss0070;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class RadioPanel extends LinearLayout {
    interface Callback {
        void onPlayPause();

        void onPrevious();

        void onNext();

        void onScanToggle();

        void onBandSelected(int band);

        void onStep(int direction);

        void onStationSelected(int freq);
    }

    private final boolean landscape;
    private final Callback callback;

    private TextView bandBadge;
    private TextView freqValueView;
    private TextView freqUnitView;
    private TextView stationNameView;
    private TextView metaView;
    private FrameLayout playButton;
    private IconView playIcon;
    private TextView fmChip;
    private TextView amChip;
    private TextView scanButton;
    private TextView listCountView;
    private TextView listEmptyView;
    private ListView stationListView;
    private StationAdapter stationAdapter;

    private RadioState currentState;
    private boolean lastFmActive;
    private boolean lastAmActive;
    private boolean scanInitialized;
    private boolean lastScanActive;
    private String lastListKey = "";
    private String lastEmptyText = "";
    private String lastCountText = "";

    RadioPanel(Context context, boolean landscape, Callback callback) {
        super(context);
        this.landscape = landscape;
        this.callback = callback;
        setOrientation(landscape ? HORIZONTAL : VERTICAL);
        setBackgroundColor(Color.TRANSPARENT);
        build();
        update(new RadioState());
    }

    private void build() {
        Context ctx = getContext();
        if (landscape) {
            LinearLayout hero = buildHeroCard();
            LayoutParams heroLp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 0.36f);
            addView(hero, heroLp);

            LinearLayout tune = buildTuneCard();
            LayoutParams tuneLp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 0.27f);
            tuneLp.leftMargin = Ui.dp(ctx, 14f);
            addView(tune, tuneLp);

            LinearLayout list = buildListCard();
            LayoutParams listLp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 0.37f);
            listLp.leftMargin = Ui.dp(ctx, 14f);
            addView(list, listLp);
        } else {
            LinearLayout hero = buildHeroCard();
            addView(hero, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            LinearLayout tune = buildTuneCard();
            LayoutParams tuneLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            tuneLp.topMargin = Ui.dp(ctx, 10f);
            addView(tune, tuneLp);

            LinearLayout list = buildListCard();
            LayoutParams listLp = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
            listLp.topMargin = Ui.dp(ctx, 10f);
            addView(list, listLp);
        }
    }

    private LinearLayout buildCard() {
        Context ctx = getContext();
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(VERTICAL);
        card.setBackground(Ui.card(ctx, 20f));
        int padding = Ui.dp(ctx, landscape ? 16f : 10f);
        card.setPadding(padding, padding, padding, padding);
        return card;
    }

    private LinearLayout buildHeroCard() {
        Context ctx = getContext();
        LinearLayout card = buildCard();
        card.setGravity(Gravity.CENTER);

        bandBadge = Ui.text(ctx, "广播", landscape ? 11f : 10.5f, Ui.ACCENT, Ui.medium());
        bandBadge.setGravity(Gravity.CENTER);
        int badgePadH = Ui.dp(ctx, landscape ? 10f : 8f);
        int badgePadV = Ui.dp(ctx, landscape ? 4f : 3f);
        bandBadge.setPadding(badgePadH, badgePadV, badgePadH, badgePadV);
        bandBadge.setBackground(Ui.rounded(Ui.ACCENT_SOFT, Ui.dp(ctx, 10f)));
        card.addView(bandBadge, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        LinearLayout freqRow = new LinearLayout(ctx);
        freqRow.setOrientation(HORIZONTAL);
        freqRow.setGravity(Gravity.CENTER);
        freqValueView = Ui.text(ctx, "--", landscape ? 40f : 38f, Ui.TEXT_PRIMARY, Ui.bold());
        freqValueView.setGravity(Gravity.CENTER);
        freqRow.addView(freqValueView, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        freqUnitView = Ui.text(ctx, "", landscape ? 13f : 14f, Ui.TEXT_SECONDARY, Ui.medium());
        LayoutParams unitLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        unitLp.leftMargin = Ui.dp(ctx, 5f);
        unitLp.bottomMargin = Ui.dp(ctx, landscape ? 9f : 10f);
        freqRow.addView(freqUnitView, unitLp);
        card.addView(freqRow, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        stationNameView = Ui.text(ctx, "正在连接广播服务…", landscape ? 16f : 16f,
                Ui.TEXT_PRIMARY, Ui.medium());
        stationNameView.setGravity(Gravity.CENTER);
        Ui.singleLine(stationNameView);
        LayoutParams nameLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nameLp.topMargin = Ui.dp(ctx, landscape ? 4f : 4f);
        card.addView(stationNameView, nameLp);

        metaView = Ui.text(ctx, "本地 FM / AM 收音", landscape ? 11f : 10.5f,
                Ui.TEXT_SECONDARY, Ui.regular());
        metaView.setGravity(Gravity.CENTER);
        metaView.setMaxLines(2);
        metaView.setLineSpacing(Ui.dp(ctx, 2f), 1f);
        LayoutParams metaLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = Ui.dp(ctx, landscape ? 5f : 4f);
        card.addView(metaView, metaLp);

        int smallSize = Ui.dp(ctx, landscape ? 54f : 50f);
        int playSize = Ui.dp(ctx, landscape ? 70f : 68f);
        int gap = Ui.dp(ctx, landscape ? 18f : 20f);
        LinearLayout controls = new LinearLayout(ctx);
        controls.setOrientation(HORIZONTAL);
        controls.setGravity(Gravity.CENTER);

        FrameLayout previous = buildGhostButton(IconView.PREVIOUS, smallSize, "上一个电台");
        previous.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (callback != null) {
                    callback.onPrevious();
                }
            }
        });
        controls.addView(previous, new LayoutParams(smallSize, smallSize));

        playButton = new FrameLayout(ctx);
        playButton.setClickable(true);
        playButton.setFocusable(true);
        playButton.setBackground(Ui.ripple(ctx, Ui.gradientOval(Ui.ACCENT, Ui.ACCENT_2), 0f, true));
        playIcon = new IconView(ctx);
        playIcon.setIcon(IconView.PLAY);
        playIcon.setColor(Ui.DARK_TEXT);
        int iconSize = Math.round(playSize * 0.44f);
        playButton.addView(playIcon, new LayoutParams(iconSize, iconSize, Gravity.CENTER));
        playButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (callback != null) {
                    callback.onPlayPause();
                }
            }
        });
        LayoutParams playLp = new LayoutParams(playSize, playSize);
        playLp.leftMargin = gap;
        playLp.rightMargin = gap;
        controls.addView(playButton, playLp);

        FrameLayout next = buildGhostButton(IconView.NEXT, smallSize, "下一个电台");
        next.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (callback != null) {
                    callback.onNext();
                }
            }
        });
        controls.addView(next, new LayoutParams(smallSize, smallSize));

        LayoutParams controlsLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        controlsLp.topMargin = Ui.dp(ctx, landscape ? 8f : 8f);
        card.addView(controls, controlsLp);
        return card;
    }

    private FrameLayout buildGhostButton(int iconType, int size, String description) {
        Context ctx = getContext();
        FrameLayout button = new FrameLayout(ctx);
        button.setClickable(true);
        button.setFocusable(true);
        button.setContentDescription(description);
        button.setBackground(Ui.rippleCircle(ctx, 0x1AFFFFFF));
        IconView icon = new IconView(ctx);
        icon.setIcon(iconType);
        icon.setColor(Ui.TEXT_PRIMARY);
        int iconSize = Math.round(size * 0.44f);
        button.addView(icon, new LayoutParams(iconSize, iconSize, Gravity.CENTER));
        return button;
    }

    private LinearLayout buildTuneCard() {
        Context ctx = getContext();
        LinearLayout card = buildCard();
        card.setGravity(Gravity.CENTER);

        TextView title = Ui.text(ctx, "调谐控制", landscape ? 15f : 13.5f, Ui.TEXT_PRIMARY, Ui.medium());
        Ui.singleLine(title);
        card.addView(title, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        if (landscape) {
            TextView bandLabel = Ui.text(ctx, "波段", 11.5f, Ui.TEXT_SECONDARY, Ui.regular());
            Ui.singleLine(bandLabel);
            LayoutParams bandLabelLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            bandLabelLp.topMargin = Ui.dp(ctx, 10f);
            card.addView(bandLabel, bandLabelLp);
        }

        LinearLayout bandRow = new LinearLayout(ctx);
        bandRow.setOrientation(HORIZONTAL);
        int chipHeight = Ui.dp(ctx, landscape ? 38f : 32f);
        fmChip = buildChip("FM");
        fmChip.setContentDescription("切换到 FM 波段");
        fmChip.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (callback != null) {
                    callback.onBandSelected(0);
                }
            }
        });
        LayoutParams fmLp = new LayoutParams(0, chipHeight, 1f);
        fmLp.rightMargin = Ui.dp(ctx, 5f);
        bandRow.addView(fmChip, fmLp);

        amChip = buildChip("AM");
        amChip.setContentDescription("切换到 AM 波段");
        amChip.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (callback != null) {
                    callback.onBandSelected(1);
                }
            }
        });
        LayoutParams amLp = new LayoutParams(0, chipHeight, 1f);
        amLp.leftMargin = Ui.dp(ctx, 5f);
        bandRow.addView(amChip, amLp);
        LayoutParams bandRowLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bandRowLp.topMargin = Ui.dp(ctx, landscape ? 5f : 6f);
        card.addView(bandRow, bandRowLp);

        if (landscape) {
            TextView stepLabel = Ui.text(ctx, "微调频率", 11.5f, Ui.TEXT_SECONDARY, Ui.regular());
            Ui.singleLine(stepLabel);
            LayoutParams stepLabelLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            stepLabelLp.topMargin = Ui.dp(ctx, 10f);
            card.addView(stepLabel, stepLabelLp);
        }

        LinearLayout stepRow = new LinearLayout(ctx);
        stepRow.setOrientation(HORIZONTAL);
        int stepHeight = Ui.dp(ctx, landscape ? 38f : 32f);
        TextView stepDown = buildActionButton("− 微调");
        stepDown.setContentDescription("向低频微调一步");
        stepDown.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (callback != null) {
                    callback.onStep(-1);
                }
            }
        });
        LayoutParams downLp = new LayoutParams(0, stepHeight, 1f);
        downLp.rightMargin = Ui.dp(ctx, 5f);
        stepRow.addView(stepDown, downLp);

        TextView stepUp = buildActionButton("＋ 微调");
        stepUp.setContentDescription("向高频微调一步");
        stepUp.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (callback != null) {
                    callback.onStep(1);
                }
            }
        });
        LayoutParams upLp = new LayoutParams(0, stepHeight, 1f);
        upLp.leftMargin = Ui.dp(ctx, 5f);
        stepRow.addView(stepUp, upLp);
        LayoutParams stepRowLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        stepRowLp.topMargin = Ui.dp(ctx, landscape ? 5f : 6f);
        card.addView(stepRow, stepRowLp);

        scanButton = Ui.text(ctx, "自动搜台", landscape ? 13f : 12.5f, Ui.TEXT_PRIMARY, Ui.medium());
        scanButton.setGravity(Gravity.CENTER);
        scanButton.setClickable(true);
        scanButton.setFocusable(true);
        scanButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (callback != null) {
                    callback.onScanToggle();
                }
            }
        });
        LayoutParams scanLp = new LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(ctx, landscape ? 42f : 38f));
        scanLp.topMargin = Ui.dp(ctx, landscape ? 12f : 8f);
        card.addView(scanButton, scanLp);
        return card;
    }

    private TextView buildChip(String label) {
        Context ctx = getContext();
        TextView chip = Ui.text(ctx, label, landscape ? 13f : 13.5f, Ui.TEXT_SECONDARY, Ui.medium());
        chip.setGravity(Gravity.CENTER);
        chip.setClickable(true);
        chip.setFocusable(true);
        return chip;
    }

    private TextView buildActionButton(String label) {
        Context ctx = getContext();
        TextView button = Ui.text(ctx, label, 12.5f, Ui.TEXT_PRIMARY, Ui.medium());
        button.setGravity(Gravity.CENTER);
        button.setClickable(true);
        button.setFocusable(true);
        button.setBackground(Ui.rippleRound(ctx, 0x99151E33, 0x447C9CC7, 14f, 1f));
        return button;
    }

    private LinearLayout buildListCard() {
        Context ctx = getContext();
        LinearLayout card = buildCard();

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(ctx, "电台列表", 15f, Ui.TEXT_PRIMARY, Ui.medium());
        Ui.singleLine(title);
        header.addView(title, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        listCountView = Ui.text(ctx, "共 0 个电台", 10.5f, Ui.TEXT_TERTIARY, Ui.regular());
        listCountView.setGravity(Gravity.END);
        Ui.singleLine(listCountView);
        LayoutParams countLp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        countLp.leftMargin = Ui.dp(ctx, 8f);
        header.addView(listCountView, countLp);
        card.addView(header, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        FrameLayout listWrap = new FrameLayout(ctx);
        stationListView = new ListView(ctx);
        stationListView.setDivider(null);
        stationListView.setDividerHeight(0);
        stationListView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        stationListView.setCacheColorHint(Color.TRANSPARENT);
        stationListView.setVerticalScrollBarEnabled(false);
        stationListView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        stationListView.setPadding(0, Ui.dp(ctx, 4f), 0, 0);
        stationListView.setClipToPadding(false);
        stationAdapter = new StationAdapter();
        stationListView.setAdapter(stationAdapter);

        listEmptyView = Ui.text(ctx, "正在连接广播服务…", 12f, Ui.TEXT_SECONDARY, Ui.regular());
        listEmptyView.setGravity(Gravity.CENTER);
        listEmptyView.setLineSpacing(Ui.dp(ctx, 4f), 1f);
        listEmptyView.setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 12f), Ui.dp(ctx, 12f), Ui.dp(ctx, 12f));
        listWrap.addView(stationListView, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        listWrap.addView(listEmptyView, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        stationListView.setEmptyView(listEmptyView);

        LayoutParams listLp = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        listLp.topMargin = Ui.dp(ctx, 6f);
        card.addView(listWrap, listLp);
        return card;
    }

    void update(RadioState state) {
        if (state == null || bandBadge == null) {
            return;
        }
        currentState = state;
        boolean connected = state.connected;
        boolean scanning = connected && state.isScanning();

        if (!connected) {
            bandBadge.setText("广播");
            freqValueView.setText("--");
            freqUnitView.setText("");
            String message = clean(state.message);
            stationNameView.setText(message.length() > 0 ? message : "正在连接广播服务…");
            metaView.setText("本地 FM / AM 收音");
        } else {
            bandBadge.setText(state.bandLabel());
            boolean hasFreq = state.freq > 0;
            freqValueView.setText(hasFreq ? state.formatFreqValue() : "--");
            freqUnitView.setText(hasFreq ? state.unit() : "");
            String name = clean(state.stationName);
            if (name.length() == 0) {
                name = hasFreq ? "未命名电台" : "正在调谐…";
            }
            stationNameView.setText(name);
            metaView.setText(buildMeta(state));
        }

        updateChip(fmChip, connected && state.band == 0, true);
        updateChip(amChip, connected && state.band == 1, false);

        boolean playing = state.isPlaying();
        playIcon.setIcon(playing ? IconView.PAUSE : IconView.PLAY);
        playButton.setContentDescription(playing ? "暂停广播" : "播放广播");
        updateScanButton(scanning);
        updateStations(state);
    }

    private String buildMeta(RadioState state) {
        StringBuilder builder = new StringBuilder();
        if (state.isScanning()) {
            builder.append("正在搜索电台…");
        } else if (state.isSeeking()) {
            builder.append("正在寻找电台…");
        } else {
            builder.append(signalLabel(state.signal));
            builder.append(state.stereo ? " · 立体声" : " · 单声道");
            if (state.muted) {
                builder.append(" · 已静音");
            }
        }
        String message = clean(state.message);
        if (message.length() > 0) {
            if (builder.length() > 0) {
                builder.append(" · ");
            }
            builder.append(message);
        }
        return builder.toString();
    }

    private static String signalLabel(int signal) {
        if (signal <= 0) {
            return "无信号";
        }
        if (signal == 1) {
            return "信号较弱";
        }
        if (signal == 2) {
            return "信号一般";
        }
        if (signal == 3) {
            return "信号良好";
        }
        return "信号很强";
    }

    private void updateChip(TextView chip, boolean active, boolean fm) {
        if (chip == null) {
            return;
        }
        boolean changed;
        if (fm) {
            changed = lastFmActive != active || chip.getBackground() == null;
            lastFmActive = active;
        } else {
            changed = lastAmActive != active || chip.getBackground() == null;
            lastAmActive = active;
        }
        if (!changed) {
            return;
        }
        Context ctx = getContext();
        if (active) {
            float radius = Ui.dp(ctx, 14f);
            Drawable background = Ui.ripple(ctx,
                    Ui.gradient(Ui.ACCENT, 0xFF4FB8F8, radius, GradientDrawable.Orientation.LEFT_RIGHT),
                    radius, false);
            chip.setBackground(background);
            chip.setTextColor(Ui.DARK_TEXT);
        } else {
            chip.setBackground(Ui.rippleRound(ctx, 0x99151E33, 0x447C9CC7, 14f, 1f));
            chip.setTextColor(Ui.TEXT_PRIMARY);
        }
    }

    private void updateScanButton(boolean scanning) {
        if (scanButton == null) {
            return;
        }
        if (scanInitialized && lastScanActive == scanning) {
            return;
        }
        scanInitialized = true;
        lastScanActive = scanning;
        Context ctx = getContext();
        scanButton.setText(scanning ? "停止搜索" : "自动搜台");
        scanButton.setContentDescription(scanning ? "停止自动搜台" : "开始自动搜台");
        if (scanning) {
            float radius = Ui.dp(ctx, 16f);
            scanButton.setTextColor(Ui.DARK_TEXT);
            scanButton.setBackground(Ui.ripple(ctx,
                    Ui.gradient(Ui.ACCENT, 0xFF4FB8F8, radius, GradientDrawable.Orientation.LEFT_RIGHT),
                    radius, false));
        } else {
            scanButton.setTextColor(Ui.TEXT_PRIMARY);
            scanButton.setBackground(Ui.rippleRound(ctx, 0x99151E33, 0x557C9CC7, 16f, 1f));
        }
    }

    private void updateStations(RadioState state) {
        if (stationAdapter == null) {
            return;
        }
        List<RadioClient.Station> stations = state.stations != null
                ? state.stations : Collections.<RadioClient.Station>emptyList();
        String key = buildListKey(state, stations);
        if (!key.equals(lastListKey)) {
            lastListKey = key;
            stationAdapter.setData(stations, state.freq, state.isPlaying());
        }

        String countText;
        if (!state.connected) {
            countText = "未连接";
        } else if (state.isScanning()) {
            countText = "正在搜索…";
        } else {
            countText = "共 " + stations.size() + " 个电台";
        }
        if (!countText.equals(lastCountText)) {
            lastCountText = countText;
            listCountView.setText(countText);
        }

        String emptyText;
        if (!state.connected) {
            String message = clean(state.message);
            emptyText = (message.length() > 0 ? message : "正在连接广播服务…")
                    + "\n连接后可扫描并收听本地广播";
        } else if (state.isScanning()) {
            emptyText = "正在自动搜台…\n搜索完成后会列出可用电台";
        } else if (stations.isEmpty()) {
            emptyText = "当前波段暂无电台\n点击上方「自动搜台」开始扫描";
        } else {
            emptyText = "";
        }
        if (!emptyText.equals(lastEmptyText)) {
            lastEmptyText = emptyText;
            listEmptyView.setText(emptyText);
        }
    }

    private static String buildListKey(RadioState state, List<RadioClient.Station> stations) {
        StringBuilder builder = new StringBuilder();
        builder.append(state.band).append('|').append(state.freq).append('|')
                .append(state.isPlaying()).append('|');
        for (RadioClient.Station station : stations) {
            builder.append(station.freq).append(':').append(station.name).append(';');
        }
        return builder.toString();
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private final class StationAdapter extends BaseAdapter {
        private List<RadioClient.Station> items = Collections.emptyList();
        private int currentFreq = -1;
        private boolean playing;

        void setData(List<RadioClient.Station> list, int currentFreq, boolean playing) {
            items = list != null ? new ArrayList<>(list) : new ArrayList<RadioClient.Station>();
            this.currentFreq = currentFreq;
            this.playing = playing;
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            RowHolder holder;
            if (convertView == null) {
                holder = new RowHolder();
                convertView = holder.row;
                convertView.setTag(holder);
            } else {
                holder = (RowHolder) convertView.getTag();
            }
            RadioClient.Station station = items.get(position);
            holder.bind(station, station.freq == currentFreq,
                    station.freq == currentFreq && playing);
            return convertView;
        }
    }

    private final class RowHolder {
        final LinearLayout row;
        final View bar;
        final TextView freqView;
        final TextView nameView;
        final TextView badgeView;

        RowHolder() {
            Context ctx = getContext();
            LinearLayout container = new LinearLayout(ctx);
            container.setOrientation(HORIZONTAL);
            container.setGravity(Gravity.CENTER_VERTICAL);
            int padH = Ui.dp(ctx, 8f);
            container.setPadding(padH, 0, padH, 0);
            container.setLayoutParams(new AbsListView.LayoutParams(
                    LayoutParams.MATCH_PARENT, Ui.dp(ctx, landscape ? 52f : 46f)));

            bar = new View(ctx);
            bar.setBackground(Ui.rounded(Ui.ACCENT, Ui.dp(ctx, 1.5f)));
            LayoutParams barLp = new LayoutParams(Ui.dp(ctx, 3f), Ui.dp(ctx, 24f));
            barLp.rightMargin = Ui.dp(ctx, 8f);
            container.addView(bar, barLp);

            freqView = Ui.text(ctx, "", 13f, Ui.TEXT_PRIMARY, Ui.medium());
            Ui.singleLine(freqView);
            container.addView(freqView, new LayoutParams(Ui.dp(ctx, 76f), LayoutParams.WRAP_CONTENT));

            nameView = Ui.text(ctx, "", 13f, Ui.TEXT_PRIMARY, Ui.regular());
            Ui.singleLine(nameView);
            LayoutParams nameLp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            nameLp.leftMargin = Ui.dp(ctx, 4f);
            container.addView(nameView, nameLp);

            badgeView = Ui.text(ctx, "当前", 10f, Ui.ACCENT, Ui.medium());
            int badgeH = Ui.dp(ctx, 7f);
            int badgeV = Ui.dp(ctx, 3f);
            badgeView.setPadding(badgeH, badgeV, badgeH, badgeV);
            badgeView.setBackground(Ui.rounded(Ui.ACCENT_SOFT, Ui.dp(ctx, 8f)));
            container.addView(badgeView, new LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            row = container;
        }

        void bind(final RadioClient.Station station, boolean current, boolean playingNow) {
            Context ctx = getContext();
            int band = currentState != null ? currentState.band : station.band;
            int step = currentState != null ? currentState.step : 10;
            String freqText = RadioState.formatFrequencyValue(band, station.freq, step);
            freqView.setText(freqText);
            String name = clean(station.name);
            if (name.length() == 0) {
                name = "未命名电台";
            }
            nameView.setText(name);
            bar.setVisibility(current ? VISIBLE : INVISIBLE);
            badgeView.setVisibility(current ? VISIBLE : GONE);
            if (current) {
                row.setBackground(Ui.rippleRound(ctx, 0x2637D6C4, 0x3337D6C4, 12f, 1f));
            } else {
                row.setBackground(Ui.rippleRound(ctx, 0x00000000, 0, 12f, 0f));
            }
            row.setContentDescription("调谐到 " + freqText + " " + name
                    + (playingNow ? "，正在播放" : ""));
            row.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (callback != null) {
                        callback.onStationSelected(station.freq);
                    }
                }
            });
        }
    }
}
