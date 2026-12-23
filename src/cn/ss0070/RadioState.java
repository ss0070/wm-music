package cn.ss0070;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

final class RadioState {
    boolean connected;
    int band;
    int freq;
    int minFreq;
    int maxFreq;
    int step = 10;
    int signal;
    boolean stereo;
    boolean muted = true;
    boolean enabled;
    int action;
    String stationName = "";
    String message = "";
    List<RadioClient.Station> stations = Collections.emptyList();

    RadioState copy() {
        RadioState copy = new RadioState();
        copy.connected = connected;
        copy.band = band;
        copy.freq = freq;
        copy.minFreq = minFreq;
        copy.maxFreq = maxFreq;
        copy.step = step;
        copy.signal = signal;
        copy.stereo = stereo;
        copy.muted = muted;
        copy.enabled = enabled;
        copy.action = action;
        copy.stationName = stationName;
        copy.message = message;
        copy.stations = stations;
        return copy;
    }

    boolean isScanning() {
        return action == 1 || action == 2 || action == 3;
    }

    boolean isSeeking() {
        return action == 4 || action == 5;
    }

    boolean isPlaying() {
        return connected && enabled && !muted;
    }

    String bandLabel() {
        switch (band) {
            case 0:
                return "FM";
            case 1:
                return "AM";
            case 2:
                return "OIRT";
            case 3:
                return "MW";
            case 4:
                return "LW";
            default:
                return "FM";
        }
    }

    String formatFreqValue() {
        return formatFrequencyValue(band, freq, step);
    }

    static String formatFrequencyValue(int band, int freq, int step) {
        if (freq <= 0) {
            return "--";
        }
        if (band == 0) {
            if (step == 10) {
                return String.format(Locale.US, "%.1f", freq / 100.0f);
            }
            return String.format(Locale.US, "%.2f", freq / 100.0f);
        }
        return String.valueOf(freq);
    }

    String unit() {
        return band == 0 ? "MHz" : "kHz";
    }

    String frequencyText() {
        if (freq <= 0) {
            return "--";
        }
        return formatFreqValue() + " " + unit();
    }
}
