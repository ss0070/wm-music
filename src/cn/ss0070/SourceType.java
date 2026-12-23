package cn.ss0070;

public enum SourceType {
    BLUETOOTH("bluetooth", "蓝牙音乐"),
    LOCAL("local", "本地音乐"),
    RADIO("radio", "广播");

    public final String key;
    public final String label;

    SourceType(String key, String label) {
        this.key = key;
        this.label = label;
    }

    public static SourceType fromKey(String key) {
        if (key != null) {
            for (SourceType type : values()) {
                if (type.key.equals(key)) {
                    return type;
                }
            }
        }
        return BLUETOOTH;
    }
}
