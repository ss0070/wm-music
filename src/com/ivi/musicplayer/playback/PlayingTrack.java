package com.ivi.musicplayer.playback;

import android.os.Parcel;
import android.os.Parcelable;

import com.ivi.musicplayer.MusicListItem;

public class PlayingTrack implements Parcelable {
    public int audioSessionId;
    public int indexOfPlayList;
    public MusicListItem.Media media;
    public String quality;
    public String sheetId;

    public PlayingTrack() {
    }

    protected PlayingTrack(Parcel in) {
        this.media = (MusicListItem.Media) in.readParcelable(MusicListItem.Media.class.getClassLoader());
        this.audioSessionId = in.readInt();
        this.quality = in.readString();
        this.indexOfPlayList = in.readInt();
        this.sheetId = in.readString();
    }

    public static final Creator<PlayingTrack> CREATOR = new Creator<PlayingTrack>() {
        @Override
        public PlayingTrack createFromParcel(Parcel in) {
            return new PlayingTrack(in);
        }

        @Override
        public PlayingTrack[] newArray(int size) {
            return new PlayingTrack[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeParcelable(this.media, flags);
        dest.writeInt(this.audioSessionId);
        dest.writeString(this.quality);
        dest.writeInt(this.indexOfPlayList);
        dest.writeString(this.sheetId);
    }
}
