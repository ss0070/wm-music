package com.ivi.musicplayer;

import android.os.Parcel;
import android.os.Parcelable;

public class MusicListItem implements Parcelable {
    public Album album;
    public Singer artist;
    public Media media;
    public String specifiedQuality;
    public String source;
    public String historyId;

    public MusicListItem() {
    }

    protected MusicListItem(Parcel in) {
        this.album = (Album) in.readParcelable(Album.class.getClassLoader());
        this.artist = (Singer) in.readParcelable(Singer.class.getClassLoader());
        this.media = (Media) in.readParcelable(Media.class.getClassLoader());
        this.specifiedQuality = in.readString();
        this.source = in.readString();
        this.historyId = in.readString();
    }

    public static final Creator<MusicListItem> CREATOR = new Creator<MusicListItem>() {
        @Override
        public MusicListItem createFromParcel(Parcel in) {
            return new MusicListItem(in);
        }

        @Override
        public MusicListItem[] newArray(int size) {
            return new MusicListItem[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeParcelable(this.album, flags);
        dest.writeParcelable(this.artist, flags);
        dest.writeParcelable(this.media, flags);
        dest.writeString(this.specifiedQuality);
        dest.writeString(this.source);
        dest.writeString(this.historyId);
    }

    public static class Url implements Parcelable {
        public int highQualitySize;
        public String highQualityUrl;
        public int lowQualitySize;
        public String lowQualityUrl;
        public int mediumQualitySize;
        public String mediumQualityUrl;

        public Url() {
        }

        protected Url(Parcel in) {
            this.lowQualityUrl = in.readString();
            this.mediumQualityUrl = in.readString();
            this.highQualityUrl = in.readString();
            this.lowQualitySize = in.readInt();
            this.mediumQualitySize = in.readInt();
            this.highQualitySize = in.readInt();
        }

        public static final Creator<Url> CREATOR = new Creator<Url>() {
            @Override
            public Url createFromParcel(Parcel in) {
                return new Url(in);
            }

            @Override
            public Url[] newArray(int size) {
                return new Url[size];
            }
        };

        @Override
        public int describeContents() {
            return 0;
        }

        @Override
        public void writeToParcel(Parcel dest, int flags) {
            dest.writeString(this.lowQualityUrl);
            dest.writeString(this.mediumQualityUrl);
            dest.writeString(this.highQualityUrl);
            dest.writeInt(this.lowQualitySize);
            dest.writeInt(this.mediumQualitySize);
            dest.writeInt(this.highQualitySize);
        }
    }

    public static class Album implements Parcelable {
        public String cover;
        public int coverType;
        public long dateTime;
        public String id;
        public String name;

        public Album() {
        }

        protected Album(Parcel in) {
            this.id = in.readString();
            this.name = in.readString();
            this.cover = in.readString();
            this.coverType = in.readInt();
            this.dateTime = in.readLong();
        }

        public static final Creator<Album> CREATOR = new Creator<Album>() {
            @Override
            public Album createFromParcel(Parcel in) {
                return new Album(in);
            }

            @Override
            public Album[] newArray(int size) {
                return new Album[size];
            }
        };

        @Override
        public int describeContents() {
            return 0;
        }

        @Override
        public void writeToParcel(Parcel dest, int flags) {
            dest.writeString(this.id);
            dest.writeString(this.name);
            dest.writeString(this.cover);
            dest.writeInt(this.coverType);
            dest.writeLong(this.dateTime);
        }
    }

    public static class Singer implements Parcelable {
        public String id;
        public String name;
        public String pic;

        public Singer() {
        }

        protected Singer(Parcel in) {
            this.id = in.readString();
            this.name = in.readString();
            this.pic = in.readString();
        }

        public static final Creator<Singer> CREATOR = new Creator<Singer>() {
            @Override
            public Singer createFromParcel(Parcel in) {
                return new Singer(in);
            }

            @Override
            public Singer[] newArray(int size) {
                return new Singer[size];
            }
        };

        @Override
        public int describeContents() {
            return 0;
        }

        @Override
        public void writeToParcel(Parcel dest, int flags) {
            dest.writeString(this.id);
            dest.writeString(this.name);
            dest.writeString(this.pic);
        }
    }

    public static class Media implements Parcelable {
        public String apiPlatform;
        public boolean canReqNoVIPUrl;
        public String filePath;
        public String format;
        public String highestQuality;
        public String id;
        public String name;
        public boolean needVIP;
        public String resId;
        public String sheetId;
        public long totalLength;
        public Url url;

        public Media() {
        }

        protected Media(Parcel in) {
            this.id = in.readString();
            this.resId = in.readString();
            this.apiPlatform = in.readString();
            this.sheetId = in.readString();
            this.name = in.readString();
            this.url = (Url) in.readParcelable(Url.class.getClassLoader());
            this.filePath = in.readString();
            this.totalLength = in.readLong();
            this.format = in.readString();
            this.canReqNoVIPUrl = in.readByte() != 0;
            this.needVIP = in.readByte() != 0;
            this.highestQuality = in.readString();
        }

        public static final Creator<Media> CREATOR = new Creator<Media>() {
            @Override
            public Media createFromParcel(Parcel in) {
                return new Media(in);
            }

            @Override
            public Media[] newArray(int size) {
                return new Media[size];
            }
        };

        @Override
        public int describeContents() {
            return 0;
        }

        @Override
        public void writeToParcel(Parcel dest, int flags) {
            dest.writeString(this.id);
            dest.writeString(this.resId);
            dest.writeString(this.apiPlatform);
            dest.writeString(this.sheetId);
            dest.writeString(this.name);
            dest.writeParcelable(this.url, flags);
            dest.writeString(this.filePath);
            dest.writeLong(this.totalLength);
            dest.writeString(this.format);
            dest.writeByte((byte) (this.canReqNoVIPUrl ? 1 : 0));
            dest.writeByte((byte) (this.needVIP ? 1 : 0));
            dest.writeString(this.highestQuality);
        }
    }
}
