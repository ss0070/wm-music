package com.ivi.musicplayer.playback;

import android.os.Parcel;
import android.os.Parcelable;

public class PlayingState implements Parcelable {
    public int duration;
    public boolean muted;
    public String playingState;
    public int position;
    public PlayingTrack track;

    public PlayingState() {
    }

    protected PlayingState(Parcel in) {
        this.track = (PlayingTrack) in.readParcelable(PlayingTrack.class.getClassLoader());
        this.playingState = in.readString();
        this.muted = in.readByte() != 0;
        this.position = in.readInt();
        this.duration = in.readInt();
    }

    public static final Creator<PlayingState> CREATOR = new Creator<PlayingState>() {
        @Override
        public PlayingState createFromParcel(Parcel in) {
            return new PlayingState(in);
        }

        @Override
        public PlayingState[] newArray(int size) {
            return new PlayingState[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeParcelable(this.track, flags);
        dest.writeString(this.playingState);
        dest.writeByte((byte) (this.muted ? 1 : 0));
        dest.writeInt(this.position);
        dest.writeInt(this.duration);
    }
}
