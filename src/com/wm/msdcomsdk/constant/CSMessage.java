package com.wm.msdcomsdk.constant;

import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;

public class CSMessage implements Parcelable {
    public static final Parcelable.Creator<CSMessage> CREATOR = new Parcelable.Creator<CSMessage>() {
        @Override
        public CSMessage createFromParcel(Parcel in) {
            return new CSMessage(in);
        }

        @Override
        public CSMessage[] newArray(int size) {
            return new CSMessage[size];
        }
    };

    private String CID;
    private String ClusterID;
    private String Cmd;
    private Bundle DataRaw;
    private int Display;
    private int MsgId;
    private long Priority;
    private String Theme;
    private int Type;
    private String TypeOrder;

    public CSMessage() {
        this.MsgId = 0;
        this.CID = "";
        this.ClusterID = "";
        this.Cmd = "";
        this.TypeOrder = "";
        this.Theme = "";
        this.Priority = 190L;
        this.Type = 1;
        this.Display = 1;
        this.DataRaw = new Bundle();
    }

    protected CSMessage(Parcel in) {
        this.MsgId = in.readInt();
        this.CID = in.readString();
        this.ClusterID = in.readString();
        this.Cmd = in.readString();
        this.TypeOrder = in.readString();
        this.Theme = in.readString();
        this.Priority = in.readLong();
        this.Type = in.readInt();
        this.Display = in.readInt();
        this.DataRaw = in.readBundle(getClass().getClassLoader());
        if (this.DataRaw == null) {
            this.DataRaw = new Bundle();
        }
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeInt(this.MsgId);
        dest.writeString(this.CID);
        dest.writeString(this.ClusterID);
        dest.writeString(this.Cmd);
        dest.writeString(this.TypeOrder);
        dest.writeString(this.Theme);
        dest.writeLong(this.Priority);
        dest.writeInt(this.Type);
        dest.writeInt(this.Display);
        dest.writeBundle(this.DataRaw);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public int getMsgId() { return this.MsgId; }
    public void setMsgId(int msgId) { this.MsgId = msgId; }
    public String getCID() { return this.CID; }
    public void setCID(String CID) { this.CID = CID; }
    public String getClusterID() { return this.ClusterID; }
    public void setClusterID(String ClusterID) { this.ClusterID = ClusterID; }
    public String getCmd() { return this.Cmd; }
    public void setCmd(String Cmd) { this.Cmd = Cmd; }
    public String getTypeOrder() { return this.TypeOrder; }
    public void setTypeOrder(String TypeOrder) { this.TypeOrder = TypeOrder; }
    public String getTheme() { return this.Theme; }
    public void setTheme(String Theme) { this.Theme = Theme; }
    public long getPriority() { return this.Priority; }
    public void setPriority(long Priority) { this.Priority = Priority; }
    public int getType() { return this.Type; }
    public void setType(int Type) { this.Type = Type; }
    public int getDisplay() { return this.Display; }
    public void setDisplay(int Display) { this.Display = Display; }
    public Bundle getDataRaw() { return this.DataRaw; }
    public void setDataRaw(Bundle DataRaw) { this.DataRaw = DataRaw; }

    @Override
    public String toString() {
        return "CSMessage{MsgId=" + this.MsgId
                + ", CID=" + this.CID
                + ", ClusterID=" + this.ClusterID
                + ", Cmd=" + this.Cmd
                + ", TypeOrder=" + this.TypeOrder
                + ", Theme=" + this.Theme
                + ", Priority=" + this.Priority
                + ", Type=" + this.Type
                + ", Display=" + this.Display
                + ", DataRaw=" + this.DataRaw + "}";
    }
}
