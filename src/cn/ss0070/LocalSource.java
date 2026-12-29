package cn.ss0070;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class LocalSource implements MediaSource {
    private static final String TAG = "BtAutoSwitch";
    private static final long PROGRESS_INTERVAL_MS = 500;
    private static final int MAX_SCAN_FILES = 3000;
    private static final int MAX_LRC_BYTES = 1024 * 1024;
    private static final int MAX_ARTWORK_BYTES = 8 * 1024 * 1024;
    private static final int ARTWORK_SIZE = 400;
    private static final String LIBRARY_CACHE_FILE = "local_library_cache.tsv";
    private static final String LIBRARY_CACHE_HEADER = "WM-MUSIC-LIBRARY-2";
    private static final String LEGACY_LIBRARY_CACHE_HEADER = "WM-MUSIC-LIBRARY-1";

    public static final class Track {
        public final String path;
        public final String title;
        public final String artist;
        public final String album;
        public final String mediaId;
        public final long durationMs;
        public final long fileSize;
        public final long lastModified;
        public final String folder;
        public final int trackNumber;

        Track(String path, String title, String artist, String album,
              String mediaId, long durationMs, long fileSize, long lastModified,
              int trackNumber) {
            this.path = path != null ? path : "";
            this.title = title != null ? title : "";
            this.artist = artist != null ? artist : "";
            this.album = album != null ? album : "";
            this.mediaId = mediaId != null ? mediaId : "local:" + this.path;
            this.durationMs = durationMs;
            this.fileSize = fileSize;
            this.lastModified = lastModified;
            this.trackNumber = Math.max(0, trackNumber);
            String parent = new File(this.path).getParent();
            this.folder = parent != null ? parent : "";
        }

        public static int compareOrder(Track a, Track b) {
            boolean numberedA = a.trackNumber > 0;
            boolean numberedB = b.trackNumber > 0;
            if (numberedA && numberedB && a.trackNumber != b.trackNumber) {
                return a.trackNumber < b.trackNumber ? -1 : 1;
            }
            if (numberedA != numberedB) {
                return numberedA ? -1 : 1;
            }
            int result = a.title.compareToIgnoreCase(b.title);
            if (result != 0) {
                return result;
            }
            return a.path.compareToIgnoreCase(b.path);
        }

        public String folderLabel() {
            if (folder.length() == 0) {
                return "未知目录";
            }
            if ("/storage/emulated/0".equals(folder)
                    || "/storage/self/primary".equals(folder)
                    || "/storage/emulated/legacy".equals(folder)) {
                return "内部存储";
            }
            String[] roots = new String[]{
                    "/storage/emulated/0/", "/storage/self/primary/",
                    "/storage/emulated/legacy/", "/storage/",
                    "/mnt/media_rw/", "/mnt/usb/", "/mnt/usbhost/",
                    "/mnt/usbhost1/", "/mnt/udisk/"
            };
            for (String root : roots) {
                if (folder.startsWith(root)) {
                    String label = folder.substring(root.length());
                    return label.length() > 0 ? label : "根目录";
                }
            }
            return folder;
        }

        @Override
        public String toString() {
            if (artist.length() > 0) {
                return title + " - " + artist;
            }
            return title;
        }
    }

    interface LibraryListener {
        void onLibraryChanged(List<Track> tracks, String status);
    }

    private final Context context;
    private final Handler mainHandler;
    private final Handler workerHandler;

    private Listener listener;
    private LibraryListener libraryListener;

    private volatile boolean active;
    private volatile boolean released;
    private boolean scanning;

    private List<Track> tracks = new ArrayList<>();
    private List<Track> queue = new ArrayList<>();
    private String libraryStatus = "尚未扫描本地音乐";

    private int currentIndex = -1;
    private Track currentTrack;
    private String currentLyrics = "";
    private String currentArtworkUrl = "";
    private String lastWaitingMessage = "";
    private MediaPlayer player;
    private boolean playing;

    private final Runnable progressTask = new Runnable() {
        @Override
        public void run() {
            if (!active || released || !playing) {
                return;
            }
            emitState();
            mainHandler.postDelayed(this, PROGRESS_INTERVAL_MS);
        }
    };

    LocalSource(Context context, Handler mainHandler, Handler workerHandler) {
        this.context = context.getApplicationContext();
        this.mainHandler = mainHandler;
        this.workerHandler = workerHandler;
        loadLibraryCache();
    }

    @Override
    public SourceType type() {
        return SourceType.LOCAL;
    }

    @Override
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    void setLibraryListener(LibraryListener listener) {
        this.libraryListener = listener;
    }

    @Override
    public void activate() {
        if (released || active) {
            return;
        }
        active = true;
        lastWaitingMessage = "";
        if (tracks.isEmpty()) {
            if (!hasStoragePermission()) {
                libraryStatus = "请授予存储权限以扫描本地音乐";
                emitLibrary();
                emitWaiting(libraryStatus);
            } else {
                rescan();
            }
        } else if (currentTrack != null) {
            emitState();
        } else {
            if (queue.isEmpty()) {
                queue = new ArrayList<>(tracks);
            }
            emitWaiting("请选择本地歌曲");
        }
    }

    @Override
    public void deactivate() {
        if (!active) {
            return;
        }
        active = false;
        mainHandler.removeCallbacks(progressTask);
        if (player != null && playing) {
            try {
                player.pause();
            } catch (Throwable ignored) {
            }
        }
        playing = false;
    }

    @Override
    public void play() {
        if (released) {
            return;
        }
        if (player != null) {
            if (!playing) {
                try {
                    player.start();
                    playing = true;
                    emitState();
                    scheduleProgress();
                } catch (Throwable t) {
                    Log.w(TAG, "Local resume failed", t);
                }
            }
            return;
        }
        if (queue.isEmpty() && !tracks.isEmpty()) {
            queue = new ArrayList<>(tracks);
        }
        if (!queue.isEmpty()) {
            int index = currentIndex >= 0 && currentIndex < queue.size() ? currentIndex : 0;
            playTrack(index);
        }
    }

    @Override
    public void pause() {
        mainHandler.removeCallbacks(progressTask);
        if (player != null && playing) {
            try {
                player.pause();
            } catch (Throwable ignored) {
            }
            playing = false;
            emitState();
        }
    }

    @Override
    public void stop() {
        mainHandler.removeCallbacks(progressTask);
        if (player != null) {
            try {
                player.stop();
            } catch (Throwable ignored) {
            }
            releasePlayer();
        }
        if (playing) {
            playing = false;
        }
        if (active && currentTrack != null) {
            emitState();
        }
    }

    @Override
    public void next() {
        if (queue.isEmpty()) {
            return;
        }
        int index = currentIndex + 1;
        if (index >= queue.size()) {
            index = 0;
        }
        playTrack(index);
    }

    @Override
    public void previous() {
        if (queue.isEmpty()) {
            return;
        }
        int index = currentIndex - 1;
        if (index < 0) {
            index = queue.size() - 1;
        }
        playTrack(index);
    }

    @Override
    public void seek(long positionMs) {
        if (player == null) {
            return;
        }
        int target = (int) Math.max(0, Math.min(Integer.MAX_VALUE, positionMs));
        try {
            player.seekTo(target);
            emitState();
        } catch (Throwable t) {
            Log.w(TAG, "Local seek failed", t);
        }
    }

    @Override
    public void destroy() {
        released = true;
        active = false;
        mainHandler.removeCallbacks(progressTask);
        releasePlayer();
        listener = null;
        libraryListener = null;
    }

    boolean hasCurrentTrack() {
        return currentTrack != null;
    }

    List<Track> getTracks() {
        return new ArrayList<>(tracks);
    }

    String getStatus() {
        return libraryStatus;
    }

    void rescan() {
        if (released) {
            return;
        }
        if (!hasStoragePermission()) {
            libraryStatus = "请授予存储权限以扫描本地音乐";
            emitLibrary();
            if (active) {
                emitWaiting(libraryStatus);
            }
            return;
        }
        if (scanning) {
            return;
        }
        scanning = true;
        libraryStatus = "正在扫描本地音乐…";
        emitLibrary();
        if (active) {
            emitWaiting(libraryStatus);
        }
        workerHandler.post(new Runnable() {
            @Override
            public void run() {
                final List<Track> found = scanStorage();
                saveLibraryCache(found);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (released) {
                            return;
                        }
                        scanning = false;
                        String currentPath = currentTrack != null ? currentTrack.path : null;
                        tracks = found;
                        queue = new ArrayList<>(found);
                        if (currentPath != null) {
                            boolean retained = false;
                            for (int i = 0; i < queue.size(); i++) {
                                if (currentPath.equals(queue.get(i).path)) {
                                    currentTrack = queue.get(i);
                                    currentIndex = i;
                                    retained = true;
                                    break;
                                }
                            }
                            if (!retained) {
                                currentIndex = -1;
                            }
                        }
                        if (found.isEmpty()) {
                            libraryStatus = "未找到本地音乐文件";
                        } else {
                            libraryStatus = "共找到 " + found.size() + " 首本地音乐";
                        }
                        emitLibrary();
                        if (active && currentTrack == null) {
                            emitWaiting(found.isEmpty() ? libraryStatus : "请选择本地歌曲");
                        }
                    }
                });
            }
        });
    }

    boolean playQueue(List<String> paths, String startPath) {
        if (released || paths == null || paths.isEmpty()) {
            return false;
        }
        Map<String, Track> byPath = new HashMap<>();
        for (Track track : tracks) {
            if (track != null) {
                byPath.put(track.path, track);
            }
        }
        List<Track> newQueue = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int startIndex = -1;
        for (String path : paths) {
            if (path == null || !seen.add(path)) {
                continue;
            }
            Track track = byPath.get(path);
            if (track == null) {
                continue;
            }
            if (path.equals(startPath)) {
                startIndex = newQueue.size();
            }
            newQueue.add(track);
        }
        if (newQueue.isEmpty()) {
            return false;
        }
        queue = newQueue;
        if (startIndex < 0 && startPath != null) {
            for (int i = 0; i < queue.size(); i++) {
                if (startPath.equals(queue.get(i).path)) {
                    startIndex = i;
                    break;
                }
            }
        }
        if (startIndex < 0) {
            startIndex = 0;
        }
        playTrack(startIndex);
        return true;
    }

    void playTrack(int index) {
        if (released || index < 0 || index >= queue.size()) {
            return;
        }
        currentIndex = index;
        currentTrack = queue.get(index);
        currentLyrics = "";
        currentArtworkUrl = "";
        mainHandler.removeCallbacks(progressTask);
        releasePlayer();
        playing = false;

        MediaPlayer mp = null;
        try {
            mp = new MediaPlayer();
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            mp.setDataSource(currentTrack.path);
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mediaPlayer) {
                    handleCompletion();
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer mediaPlayer, int what, int extra) {
                    Log.w(TAG, "Local player error what=" + what + " extra=" + extra);
                    playing = false;
                    mainHandler.removeCallbacks(progressTask);
                    emitState();
                    return true;
                }
            });
            player = mp;
            mp.prepare();
            mp.start();
            playing = true;
            currentLyrics = loadLyricsBase64(currentTrack.path);
            currentArtworkUrl = loadArtworkUri(currentTrack, currentLyrics.length() > 0);
            Log.d(TAG, "Lyrics b64 len=" + currentLyrics.length()
                    + " head=" + currentLyrics.substring(0, Math.min(24, currentLyrics.length())));
            lastWaitingMessage = "";
            emitState();
            scheduleProgress();
        } catch (Throwable t) {
            Log.w(TAG, "Local play failed path=" + currentTrack.path, t);
            if (mp != null) {
                try {
                    mp.release();
                } catch (Throwable ignored) {
                }
            }
            if (player == mp) {
                player = null;
            }
            playing = false;
            emitWaiting("播放失败: " + currentTrack.title);
        }
    }

    void onAudioFocusChanged(int focusChange) {
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS
                || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            pause();
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            setVolume(0.2f);
        } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
            setVolume(1.0f);
        }
    }

    private void setVolume(float volume) {
        if (player != null) {
            try {
                player.setVolume(volume, volume);
            } catch (Throwable ignored) {
            }
        }
    }

    private void handleCompletion() {
        mainHandler.removeCallbacks(progressTask);
        playing = false;
        if (!active || released) {
            return;
        }
        int nextIndex = currentIndex + 1;
        if (nextIndex >= 0 && nextIndex < queue.size()) {
            playTrack(nextIndex);
        } else {
            emitState();
        }
    }

    private void scheduleProgress() {
        mainHandler.removeCallbacks(progressTask);
        mainHandler.postDelayed(progressTask, PROGRESS_INTERVAL_MS);
    }

    private void emitState() {
        if (!active || currentTrack == null) {
            return;
        }
        NowPlaying state = new NowPlaying(SourceType.LOCAL);
        state.title = currentTrack.title;
        state.artist = currentTrack.artist;
        state.album = currentTrack.album;
        state.mediaId = currentTrack.mediaId;
        state.lyricsBase64 = currentLyrics;
        state.artworkUrl = currentArtworkUrl;
        long duration = currentTrack.durationMs;
        if (duration <= 0 && player != null) {
            try {
                duration = player.getDuration();
            } catch (Throwable ignored) {
            }
        }
        state.durationMs = Math.max(0, duration);
        long position = 0;
        if (player != null) {
            try {
                position = Math.max(0, player.getCurrentPosition());
            } catch (Throwable ignored) {
            }
        }
        if (state.durationMs > 0 && position > state.durationMs) {
            position = state.durationMs;
        }
        state.positionMs = position;
        state.playing = playing;
        emit(state);
    }

    private void emitWaiting(String message) {
        if (message.equals(lastWaitingMessage)) {
            return;
        }
        lastWaitingMessage = message;
        NowPlaying state = new NowPlaying(SourceType.LOCAL);
        state.message = message;
        emit(state);
    }

    private void emitLibrary() {
        if (libraryListener != null) {
            libraryListener.onLibraryChanged(new ArrayList<>(tracks), libraryStatus);
        }
    }

    private void emit(NowPlaying state) {
        if (listener != null) {
            listener.onNowPlaying(this, state);
        }
    }

    private void releasePlayer() {
        if (player != null) {
            try {
                player.reset();
                player.release();
            } catch (Throwable ignored) {
            }
            player = null;
        }
    }

    private boolean hasStoragePermission() {
        return context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private List<Track> scanStorage() {
        Map<String, Track> existing = new HashMap<>();
        for (Track track : tracks) {
            if (track != null) {
                existing.put(track.path, track);
            }
        }
        Map<String, Track> byPath = new LinkedHashMap<>();
        queryMediaStore(byPath);
        Set<String> visited = new HashSet<>();
        int[] fileBudget = new int[]{MAX_SCAN_FILES};

        File external = Environment.getExternalStorageDirectory();
        if (external != null && external.exists()) {
            scanDirectory(external, 3, byPath, visited, fileBudget, existing);
        }
        File storage = new File("/storage");
        File[] storageChildren = safeList(storage);
        if (storageChildren != null) {
            for (File child : storageChildren) {
                String name = child.getName();
                if ("emulated".equals(name) || "self".equals(name)) {
                    continue;
                }
                scanDirectory(child, 4, byPath, visited, fileBudget, existing);
            }
        }
        File mediaRw = new File("/mnt/media_rw");
        File[] mediaRwChildren = safeList(mediaRw);
        if (mediaRwChildren != null) {
            for (File child : mediaRwChildren) {
                scanDirectory(child, 5, byPath, visited, fileBudget, existing);
            }
        }
        String[] extraRoots = new String[]{
                "/mnt/usb", "/mnt/usbhost", "/mnt/usbhost1",
                "/mnt/udisk", "/storage/udisk0"
        };
        for (String root : extraRoots) {
            File f = new File(root);
            if (f.exists()) {
                scanDirectory(f, 4, byPath, visited, fileBudget, existing);
            }
        }

        List<Track> result = new ArrayList<>(byPath.values());
        sortTracks(result);
        return result;
    }

    private void queryMediaStore(Map<String, Track> byPath) {
        Cursor cursor = null;
        try {
            Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] projection = new String[]{
                    MediaStore.Audio.Media.DATA,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.TRACK
            };
            cursor = context.getContentResolver().query(
                    uri, projection,
                    MediaStore.Audio.Media.IS_MUSIC + " != 0",
                    null,
                    MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC");
            if (cursor == null) {
                return;
            }
            int dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);
            int titleIdx = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
            int artistIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
            int albumIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM);
            int durationIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION);
            int trackIdx = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK);
            while (cursor.moveToNext()) {
                String path = dataIdx >= 0 ? cursor.getString(dataIdx) : null;
                if (path == null || path.length() == 0 || byPath.containsKey(path)) {
                    continue;
                }
                if (!isAudioFile(path)) {
                    continue;
                }
                File file = new File(path);
                if (!file.exists()) {
                    continue;
                }
                String title = cleanMeta(titleIdx >= 0 ? cursor.getString(titleIdx) : null);
                if (title.length() == 0) {
                    title = baseName(path);
                }
                String artist = cleanMeta(artistIdx >= 0 ? cursor.getString(artistIdx) : null);
                String album = cleanMeta(albumIdx >= 0 ? cursor.getString(albumIdx) : null);
                long duration = durationIdx >= 0 ? cursor.getLong(durationIdx) : 0;
                if (duration < 0) {
                    duration = 0;
                }
                int trackNumber = parseTrackNumberFromName(file.getName());
                if (trackNumber <= 0 && trackIdx >= 0) {
                    trackNumber = cursor.getInt(trackIdx);
                }
                byPath.put(path, new Track(path, title, artist, album,
                        "local:" + path, duration, file.length(), file.lastModified(),
                        trackNumber));
            }
        } catch (Throwable t) {
            Log.w(TAG, "MediaStore audio query failed", t);
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void scanDirectory(File dir, int depth, Map<String, Track> byPath,
                               Set<String> visited, int[] fileBudget,
                               Map<String, Track> existingByPath) {
        if (dir == null || depth < 0 || fileBudget[0] <= 0) {
            return;
        }
        String dirPath;
        try {
            dirPath = dir.getCanonicalPath();
        } catch (Throwable t) {
            dirPath = dir.getAbsolutePath();
        }
        if (!visited.add(dirPath)) {
            return;
        }
        File[] files = safeList(dir);
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (fileBudget[0] <= 0) {
                return;
            }
            String name = file.getName();
            if (name.startsWith(".")) {
                continue;
            }
            if (file.isDirectory()) {
                if (depth > 0 && !"Android".equals(name)) {
                    scanDirectory(file, depth - 1, byPath, visited, fileBudget, existingByPath);
                }
                continue;
            }
            if (!file.isFile() || !isAudioFile(name)) {
                continue;
            }
            String path = file.getAbsolutePath();
            if (byPath.containsKey(path)) {
                continue;
            }
            fileBudget[0]--;
            long size = file.length();
            long modified = file.lastModified();
            Track cached = existingByPath != null ? existingByPath.get(path) : null;
            if (cached != null && size > 0 && cached.fileSize == size
                    && cached.lastModified == modified) {
                byPath.put(path, cached);
                continue;
            }
            Track track = readTrackFromFile(file);
            if (track != null) {
                byPath.put(path, track);
            }
        }
    }

    private Track readTrackFromFile(File file) {
        String path = file.getAbsolutePath();
        String title = baseName(path);
        String artist = "";
        String album = "";
        long duration = 0;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(path);
            title = firstNonEmpty(cleanMeta(retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_TITLE)), title);
            artist = cleanMeta(retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_ARTIST));
            album = cleanMeta(retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_ALBUM));
            String durationText = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (durationText != null) {
                try {
                    duration = Math.max(0, Long.parseLong(durationText));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (Throwable t) {
            Log.d(TAG, "Metadata read failed: " + path);
        } finally {
            try {
                retriever.release();
            } catch (Throwable ignored) {
            }
        }
        return new Track(path, title, artist, album, "local:" + path, duration,
                file.length(), file.lastModified(), readTrackNumberFromFile(file));
    }

    private static int readTrackNumberFromFile(File file) {
        int trackNumber = parseTrackNumberFromName(file.getName());
        if (trackNumber > 0) {
            return trackNumber;
        }
        String path = file.getAbsolutePath();
        String lower = path.toLowerCase(Locale.US);
        if (lower.endsWith(".flac")) {
            return extractFlacTrackNumber(path);
        }
        if (lower.endsWith(".mp3")) {
            return extractId3TrackNumber(path);
        }
        return 0;
    }

    private static int parseTrackNumberFromName(String name) {
        if (name == null) {
            return 0;
        }
        String base = name;
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        int len = base.length();
        int i = 0;
        while (i < len && base.charAt(i) == ' ') {
            i++;
        }
        int start = i;
        int value = 0;
        while (i < len && i - start < 3) {
            char c = base.charAt(i);
            if (c < '0' || c > '9') {
                break;
            }
            value = value * 10 + (c - '0');
            i++;
        }
        if (i == start) {
            return 0;
        }
        if (i < len) {
            char next = base.charAt(i);
            if (next >= '0' && next <= '9') {
                return 0;
            }
            boolean separated = next == ' ' || next == '-' || next == '_'
                    || next == '.' || next == '、' || next == ')' || next == ']';
            if (!separated) {
                return 0;
            }
        }
        return value;
    }

    private static int extractFlacTrackNumber(String path) {
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(path, "r");
            byte[] magic = new byte[4];
            if (raf.read(magic) != 4 || magic[0] != 'f' || magic[1] != 'L'
                    || magic[2] != 'a' || magic[3] != 'C') {
                return 0;
            }
            while (true) {
                int b0 = raf.read();
                int b1 = raf.read();
                int b2 = raf.read();
                int b3 = raf.read();
                if ((b0 | b1 | b2 | b3) < 0) {
                    return 0;
                }
                boolean last = (b0 & 0x80) != 0;
                int type = b0 & 0x7F;
                int length = (b1 << 16) | (b2 << 8) | b3;
                if (type == 4) {
                    if (length > 0 && length <= 1024 * 1024) {
                        byte[] block = new byte[length];
                        raf.readFully(block);
                        return parseVorbisTrackNumber(block);
                    }
                    return 0;
                }
                skipFully(raf, length);
                if (last) {
                    return 0;
                }
            }
        } catch (Throwable t) {
            Log.d(TAG, "FLAC track number read failed: " + path);
            return 0;
        } finally {
            closeQuietly(raf);
        }
    }

    private static int parseVorbisTrackNumber(byte[] block) {
        try {
            if (block == null || block.length < 8) {
                return 0;
            }
            int pos = 0;
            int vendorLen = readIntLE(block, pos);
            pos += 4;
            if (vendorLen < 0 || pos + vendorLen + 4 > block.length) {
                return 0;
            }
            pos += vendorLen;
            int count = readIntLE(block, pos);
            pos += 4;
            for (int i = 0; i < count; i++) {
                if (pos + 4 > block.length) {
                    return 0;
                }
                int len = readIntLE(block, pos);
                pos += 4;
                if (len < 0 || pos + len > block.length) {
                    return 0;
                }
                int eq = -1;
                for (int j = pos; j < pos + len; j++) {
                    if (block[j] == '=') {
                        eq = j;
                        break;
                    }
                }
                if (eq > pos) {
                    String key = new String(block, pos, eq - pos,
                            Charset.forName("UTF-8")).trim();
                    if ("TRACKNUMBER".equalsIgnoreCase(key)) {
                        String value = new String(block, eq + 1, pos + len - eq - 1,
                                Charset.forName("UTF-8"));
                        int number = parseLeadingNumber(value);
                        if (number > 0) {
                            return number;
                        }
                    }
                }
                pos += len;
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private static int extractId3TrackNumber(String path) {
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(path, "r");
            byte[] header = new byte[10];
            raf.readFully(header);
            if (header[0] != 'I' || header[1] != 'D' || header[2] != '3') {
                return 0;
            }
            int version = header[3] & 0xFF;
            if (version < 2 || version > 4) {
                return 0;
            }
            int tagSize = ((header[6] & 0x7F) << 21)
                    | ((header[7] & 0x7F) << 14)
                    | ((header[8] & 0x7F) << 7)
                    | (header[9] & 0x7F);
            if (tagSize <= 0 || tagSize > 16 * 1024 * 1024) {
                return 0;
            }
            byte[] tag = new byte[tagSize];
            raf.readFully(tag);
            int pos = 0;
            while (pos < tag.length) {
                if (version == 2) {
                    if (pos + 6 > tag.length || tag[pos] == 0) {
                        break;
                    }
                    String id = ascii(tag, pos, 3);
                    int size = ((tag[pos + 3] & 0xFF) << 16)
                            | ((tag[pos + 4] & 0xFF) << 8)
                            | (tag[pos + 5] & 0xFF);
                    if (size <= 0 || pos + 6 + size > tag.length) {
                        break;
                    }
                    if ("TRK".equals(id)) {
                        int number = parseId3TextNumber(tag, pos + 6, size);
                        if (number > 0) {
                            return number;
                        }
                    }
                    pos += 6 + size;
                } else {
                    if (pos + 10 > tag.length || tag[pos] == 0) {
                        break;
                    }
                    String id = ascii(tag, pos, 4);
                    int size = version == 4
                            ? readSynchsafe(tag, pos + 4)
                            : readIntBE(tag, pos + 4);
                    if (size <= 0 || pos + 10 + size > tag.length) {
                        break;
                    }
                    if ("TRCK".equals(id)) {
                        int number = parseId3TextNumber(tag, pos + 10, size);
                        if (number > 0) {
                            return number;
                        }
                    }
                    pos += 10 + size;
                }
            }
        } catch (Throwable t) {
            Log.d(TAG, "ID3 track number read failed: " + path);
        } finally {
            closeQuietly(raf);
        }
        return 0;
    }

    private static int parseId3TextNumber(byte[] data, int off, int len) {
        try {
            if (len <= 1) {
                return 0;
            }
            int encoding = data[off] & 0xFF;
            int start = off + 1;
            int count = off + len - start;
            String text;
            if (encoding == 2) {
                text = new String(data, start, count, Charset.forName("UTF-16BE"));
            } else if (encoding == 1) {
                text = new String(data, start, count, Charset.forName("UTF-16"));
            } else if (encoding == 3) {
                text = new String(data, start, count, Charset.forName("UTF-8"));
            } else {
                text = new String(data, start, count, Charset.forName("ISO-8859-1"));
            }
            return parseLeadingNumber(text);
        } catch (Throwable t) {
            return 0;
        }
    }

    private static int parseLeadingNumber(String value) {
        if (value == null) {
            return 0;
        }
        int len = value.length();
        int i = 0;
        while (i < len && value.charAt(i) == ' ') {
            i++;
        }
        int start = i;
        int number = 0;
        while (i < len && i - start < 4) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                break;
            }
            number = number * 10 + (c - '0');
            i++;
        }
        return i > start ? number : 0;
    }

    private static int readIntLE(byte[] data, int off) {
        return (data[off] & 0xFF)
                | ((data[off + 1] & 0xFF) << 8)
                | ((data[off + 2] & 0xFF) << 16)
                | ((data[off + 3] & 0xFF) << 24);
    }

    private static void sortTracks(List<Track> list) {
        Collections.sort(list, new Comparator<Track>() {
            @Override
            public int compare(Track a, Track b) {
                int result = a.folder.compareToIgnoreCase(b.folder);
                if (result != 0) {
                    return result;
                }
                return Track.compareOrder(a, b);
            }
        });
    }

    private void loadLibraryCache() {
        File file = new File(context.getFilesDir(), LIBRARY_CACHE_FILE);
        if (!file.exists()) {
            return;
        }
        List<Track> loaded = new ArrayList<>();
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(file), Charset.forName("UTF-8")));
            String header = reader.readLine();
            if (header == null) {
                return;
            }
            String trimmedHeader = header.trim();
            if (!LIBRARY_CACHE_HEADER.equals(trimmedHeader)
                    && !LEGACY_LIBRARY_CACHE_HEADER.equals(trimmedHeader)) {
                Log.w(TAG, "Local library cache header mismatch");
                return;
            }
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.length() == 0 || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split("\t", -1);
                if (parts.length < 8) {
                    continue;
                }
                try {
                    String path = decodeField(parts[0]);
                    if (path.length() == 0 || !isAudioFile(path)) {
                        continue;
                    }
                    String title = decodeField(parts[1]);
                    String artist = decodeField(parts[2]);
                    String album = decodeField(parts[3]);
                    String mediaId = decodeField(parts[4]);
                    long duration = Long.parseLong(parts[5]);
                    long size = Long.parseLong(parts[6]);
                    long modified = Long.parseLong(parts[7]);
                    int trackNumber = parseTrackNumberFromName(new File(path).getName());
                    if (trackNumber <= 0 && parts.length >= 9) {
                        trackNumber = Integer.parseInt(parts[8]);
                    }
                    loaded.add(new Track(path, title, artist, album, mediaId,
                            Math.max(0, duration), size, modified, trackNumber));
                } catch (Throwable t) {
                    Log.d(TAG, "Skip malformed library cache row");
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Local library cache load failed", t);
            return;
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Throwable ignored) {
                }
            }
        }
        sortTracks(loaded);
        tracks = loaded;
        queue = new ArrayList<>(loaded);
        if (!loaded.isEmpty()) {
            libraryStatus = "共找到 " + loaded.size() + " 首本地音乐";
        }
        Log.d(TAG, "Local library cache loaded count=" + loaded.size());
    }

    private void saveLibraryCache(List<Track> list) {
        File target = new File(context.getFilesDir(), LIBRARY_CACHE_FILE);
        File temp = new File(context.getFilesDir(), LIBRARY_CACHE_FILE + ".tmp");
        BufferedWriter writer = null;
        try {
            writer = new BufferedWriter(new OutputStreamWriter(
                    new FileOutputStream(temp), Charset.forName("UTF-8")));
            writer.write(LIBRARY_CACHE_HEADER);
            writer.newLine();
            if (list != null) {
                for (Track track : list) {
                    if (track == null) {
                        continue;
                    }
                    writer.write(encodeField(track.path));
                    writer.write('\t');
                    writer.write(encodeField(track.title));
                    writer.write('\t');
                    writer.write(encodeField(track.artist));
                    writer.write('\t');
                    writer.write(encodeField(track.album));
                    writer.write('\t');
                    writer.write(encodeField(track.mediaId));
                    writer.write('\t');
                    writer.write(Long.toString(track.durationMs));
                    writer.write('\t');
                    writer.write(Long.toString(track.fileSize));
                    writer.write('\t');
                    writer.write(Long.toString(track.lastModified));
                    writer.write('\t');
                    writer.write(Integer.toString(track.trackNumber));
                    writer.newLine();
                }
            }
            writer.flush();
            writer.close();
            writer = null;
            if (!temp.renameTo(target)) {
                if (target.exists()) {
                    target.delete();
                }
                if (!temp.renameTo(target)) {
                    temp.delete();
                    Log.w(TAG, "Local library cache rename failed");
                    return;
                }
            }
            Log.d(TAG, "Local library cache saved count="
                    + (list != null ? list.size() : 0));
        } catch (Throwable t) {
            Log.w(TAG, "Local library cache save failed", t);
            if (writer != null) {
                try {
                    writer.close();
                } catch (Throwable ignored) {
                }
            }
            temp.delete();
        }
    }

    private static String encodeField(String value) {
        String safe = value != null ? value : "";
        return Base64.encodeToString(safe.getBytes(Charset.forName("UTF-8")),
                Base64.NO_WRAP);
    }

    private static String decodeField(String value) {
        if (value == null || value.length() == 0) {
            return "";
        }
        return new String(Base64.decode(value, Base64.NO_WRAP), Charset.forName("UTF-8"));
    }

    private static File[] safeList(File dir) {
        try {
            return dir.listFiles();
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean isAudioFile(String path) {
        if (path == null) {
            return false;
        }
        int dot = path.lastIndexOf('.');
        if (dot < 0 || dot == path.length() - 1) {
            return false;
        }
        String ext = path.substring(dot + 1).toLowerCase(Locale.US);
        return "mp3".equals(ext)
                || "flac".equals(ext)
                || "wav".equals(ext)
                || "m4a".equals(ext)
                || "aac".equals(ext)
                || "ogg".equals(ext)
                || "oga".equals(ext)
                || "opus".equals(ext);
    }

    private static String baseName(String path) {
        String name = new File(path).getName();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String cleanMeta(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() == 0 || "<unknown>".equalsIgnoreCase(trimmed)) {
            return "";
        }
        return trimmed;
    }

    private static String firstNonEmpty(String value, String fallback) {
        return value.length() > 0 ? value : fallback;
    }

    private String loadArtworkUri(Track track, boolean lyricsPresent) {
        File cacheDir = context.getCacheDir();
        if (cacheDir == null) {
            return "";
        }
        try {
            cacheDir = cacheDir.getCanonicalFile();
        } catch (Throwable ignored) {
        }
        if (!cacheDir.exists() && !cacheDir.mkdirs()) {
            return "";
        }
        byte[] image = extractEmbeddedArtwork(track.path);
        if (image == null || image.length == 0 || image.length > MAX_ARTWORK_BYTES) {
            image = findLocalArtwork(track.path);
        }
        if (image != null && image.length > 0 && image.length <= MAX_ARTWORK_BYTES) {
            File out = new File(cacheDir, "cover_" + hashArtwork(track, image) + ".jpg");
            boolean ok = writeArtwork(out, image);
            Log.d(TAG, "Artwork image bytes=" + image.length + " write=" + ok
                    + " uri=" + Uri.fromFile(out));
            if (ok) {
                return Uri.fromFile(out).toString();
            }
        }
        if (lyricsPresent) {
            File placeholder = new File(cacheDir, "cover_placeholder_v1.jpg");
            boolean ok = writePlaceholder(placeholder);
            Log.d(TAG, "Artwork placeholder write=" + ok + " uri=" + Uri.fromFile(placeholder));
            if (ok) {
                return Uri.fromFile(placeholder).toString();
            }
        }
        Log.d(TAG, "Artwork none image=" + (image == null ? -1 : image.length)
                + " lyrics=" + lyricsPresent);
        return "";
    }

    private static byte[] extractEmbeddedArtwork(String path) {
        String lower = path.toLowerCase(Locale.US);
        if (lower.endsWith(".flac")) {
            byte[] flac = extractFlacArtwork(path);
            if (flac != null && flac.length > 0) {
                return flac;
            }
        }
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(path);
            byte[] picture = retriever.getEmbeddedPicture();
            if (picture != null && picture.length > 0) {
                return picture;
            }
        } catch (Throwable t) {
            Log.d(TAG, "Embedded artwork read failed: " + path);
        } finally {
            try {
                retriever.release();
            } catch (Throwable ignored) {
            }
        }
        if (lower.endsWith(".mp3")) {
            return extractId3Artwork(path);
        }
        return null;
    }

    private static byte[] extractFlacArtwork(String path) {
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(path, "r");
            byte[] magic = new byte[4];
            if (raf.read(magic) != 4 || magic[0] != 'f' || magic[1] != 'L'
                    || magic[2] != 'a' || magic[3] != 'C') {
                return null;
            }
            while (true) {
                int b0 = raf.read();
                int b1 = raf.read();
                int b2 = raf.read();
                int b3 = raf.read();
                if ((b0 | b1 | b2 | b3) < 0) {
                    return null;
                }
                boolean last = (b0 & 0x80) != 0;
                int type = b0 & 0x7F;
                int length = (b1 << 16) | (b2 << 8) | b3;
                if (type == 6) {
                    if (length > 0 && length <= MAX_ARTWORK_BYTES + 1024) {
                        byte[] block = new byte[length];
                        raf.readFully(block);
                        return parseFlacPicture(block);
                    }
                    skipFully(raf, length);
                } else {
                    skipFully(raf, length);
                }
                if (last) {
                    return null;
                }
            }
        } catch (Throwable t) {
            Log.d(TAG, "FLAC artwork read failed: " + path);
            return null;
        } finally {
            closeQuietly(raf);
        }
    }

    private static byte[] parseFlacPicture(byte[] block) {
        try {
            int pos = 0;
            if (block.length < 8) {
                return null;
            }
            pos += 4;
            int mimeLen = readIntBE(block, pos);
            pos += 4;
            if (mimeLen < 0 || pos + mimeLen > block.length) {
                return null;
            }
            pos += mimeLen;
            if (pos + 4 > block.length) {
                return null;
            }
            int descLen = readIntBE(block, pos);
            pos += 4;
            if (descLen < 0 || pos + descLen > block.length) {
                return null;
            }
            pos += descLen;
            if (pos + 20 > block.length) {
                return null;
            }
            pos += 16;
            int dataLen = readIntBE(block, pos);
            pos += 4;
            if (dataLen <= 0 || dataLen > MAX_ARTWORK_BYTES || pos + dataLen > block.length) {
                return null;
            }
            byte[] image = new byte[dataLen];
            System.arraycopy(block, pos, image, 0, dataLen);
            return image;
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] extractId3Artwork(String path) {
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(path, "r");
            byte[] header = new byte[10];
            raf.readFully(header);
            if (header[0] != 'I' || header[1] != 'D' || header[2] != '3') {
                return null;
            }
            int version = header[3] & 0xFF;
            if (version < 2 || version > 4) {
                return null;
            }
            int tagSize = ((header[6] & 0x7F) << 21)
                    | ((header[7] & 0x7F) << 14)
                    | ((header[8] & 0x7F) << 7)
                    | (header[9] & 0x7F);
            if (tagSize <= 0 || tagSize > 16 * 1024 * 1024) {
                return null;
            }
            byte[] tag = new byte[tagSize];
            raf.readFully(tag);
            int pos = 0;
            while (pos < tag.length) {
                if (version == 2) {
                    if (pos + 6 > tag.length || tag[pos] == 0) {
                        break;
                    }
                    String id = ascii(tag, pos, 3);
                    int size = ((tag[pos + 3] & 0xFF) << 16)
                            | ((tag[pos + 4] & 0xFF) << 8)
                            | (tag[pos + 5] & 0xFF);
                    if (size <= 0 || pos + 6 + size > tag.length) {
                        break;
                    }
                    if ("PIC".equals(id)) {
                        return parseId3v22Picture(tag, pos + 6, size);
                    }
                    pos += 6 + size;
                } else {
                    if (pos + 10 > tag.length || tag[pos] == 0) {
                        break;
                    }
                    String id = ascii(tag, pos, 4);
                    int size = version == 4
                            ? readSynchsafe(tag, pos + 4)
                            : readIntBE(tag, pos + 4);
                    if (size <= 0 || pos + 10 + size > tag.length) {
                        break;
                    }
                    if ("APIC".equals(id)) {
                        return parseId3Picture(tag, pos + 10, size);
                    }
                    pos += 10 + size;
                }
            }
        } catch (Throwable t) {
            Log.d(TAG, "ID3 artwork read failed: " + path);
        } finally {
            closeQuietly(raf);
        }
        return null;
    }

    private static byte[] parseId3Picture(byte[] data, int off, int len) {
        try {
            int end = off + len;
            int pos = off;
            if (pos >= end) {
                return null;
            }
            int encoding = data[pos++] & 0xFF;
            while (pos < end && data[pos] != 0) {
                pos++;
            }
            if (pos >= end) {
                return null;
            }
            pos++;
            if (pos >= end) {
                return null;
            }
            pos++;
            if (encoding == 1 || encoding == 2) {
                while (pos + 1 < end && (data[pos] != 0 || data[pos + 1] != 0)) {
                    pos += 2;
                }
                if (pos + 1 >= end) {
                    return null;
                }
                pos += 2;
            } else {
                while (pos < end && data[pos] != 0) {
                    pos++;
                }
                if (pos >= end) {
                    return null;
                }
                pos++;
            }
            int size = end - pos;
            if (size <= 0 || size > MAX_ARTWORK_BYTES) {
                return null;
            }
            byte[] image = new byte[size];
            System.arraycopy(data, pos, image, 0, size);
            return image;
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] parseId3v22Picture(byte[] data, int off, int len) {
        try {
            int end = off + len;
            int pos = off;
            if (pos + 5 > end) {
                return null;
            }
            int encoding = data[pos] & 0xFF;
            pos += 5;
            if (encoding == 1 || encoding == 2) {
                while (pos + 1 < end && (data[pos] != 0 || data[pos + 1] != 0)) {
                    pos += 2;
                }
                if (pos + 1 >= end) {
                    return null;
                }
                pos += 2;
            } else {
                while (pos < end && data[pos] != 0) {
                    pos++;
                }
                if (pos >= end) {
                    return null;
                }
                pos++;
            }
            int size = end - pos;
            if (size <= 0 || size > MAX_ARTWORK_BYTES) {
                return null;
            }
            byte[] image = new byte[size];
            System.arraycopy(data, pos, image, 0, size);
            return image;
        } catch (Throwable t) {
            return null;
        }
    }

    private static int readIntBE(byte[] data, int off) {
        return ((data[off] & 0xFF) << 24)
                | ((data[off + 1] & 0xFF) << 16)
                | ((data[off + 2] & 0xFF) << 8)
                | (data[off + 3] & 0xFF);
    }

    private static int readSynchsafe(byte[] data, int off) {
        return ((data[off] & 0x7F) << 21)
                | ((data[off + 1] & 0x7F) << 14)
                | ((data[off + 2] & 0x7F) << 7)
                | (data[off + 3] & 0x7F);
    }

    private static String ascii(byte[] data, int off, int len) {
        try {
            return new String(data, off, len, Charset.forName("ISO-8859-1"));
        } catch (Throwable t) {
            return "";
        }
    }

    private static void skipFully(RandomAccessFile raf, long count) throws IOException {
        long remaining = count;
        while (remaining > 0) {
            long skipped = raf.skipBytes((int) Math.min(Integer.MAX_VALUE, remaining));
            if (skipped > 0) {
                remaining -= skipped;
            } else if (raf.read() < 0) {
                throw new EOFException();
            } else {
                remaining--;
            }
        }
    }

    private static void closeQuietly(RandomAccessFile raf) {
        if (raf != null) {
            try {
                raf.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static byte[] findLocalArtwork(String audioPath) {
        File audio = new File(audioPath);
        File dir = audio.getParentFile();
        if (dir == null) {
            return null;
        }
        File[] siblings = safeList(dir);
        if (siblings == null) {
            return null;
        }
        String base = baseName(audioPath);
        String[] candidates = new String[]{
                base + ".jpg", base + ".jpeg", base + ".png",
                "cover.jpg", "cover.jpeg", "cover.png",
                "folder.jpg", "folder.jpeg", "folder.png"
        };
        for (String candidate : candidates) {
            for (File sibling : siblings) {
                if (sibling.isFile() && sibling.getName().equalsIgnoreCase(candidate)
                        && sibling.length() > 0 && sibling.length() <= MAX_ARTWORK_BYTES) {
                    return readFileLimited(sibling, MAX_ARTWORK_BYTES);
                }
            }
        }
        return null;
    }

    private static String hashArtwork(Track track, byte[] image) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update("v1|".getBytes(Charset.forName("UTF-8")));
            digest.update(track.path.getBytes(Charset.forName("UTF-8")));
            File source = new File(track.path);
            digest.update((source.length() + "|" + source.lastModified() + "|")
                    .getBytes(Charset.forName("UTF-8")));
            digest.update(image);
            byte[] bytes = digest.digest();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12 && i < bytes.length; i++) {
                sb.append(String.format(Locale.US, "%02x", bytes[i] & 0xFF));
            }
            return sb.toString();
        } catch (Throwable t) {
            return Integer.toHexString(track.path.hashCode() ^ image.length);
        }
    }

    private boolean writeArtwork(File out, byte[] image) {
        if (out.isFile() && out.length() > 0) {
            out.setReadable(true, false);
            return true;
        }
        Bitmap decoded = null;
        Bitmap rendered = null;
        try {
            decoded = decodeArtwork(image);
            if (decoded == null) {
                return false;
            }
            rendered = renderSquareArtwork(decoded);
            return writeBitmap(rendered, out);
        } catch (Throwable t) {
            Log.w(TAG, "Artwork processing failed", t);
            return false;
        } finally {
            if (rendered != null && !rendered.isRecycled()) {
                rendered.recycle();
            }
            if (decoded != null && decoded != rendered && !decoded.isRecycled()) {
                decoded.recycle();
            }
        }
    }

    private static Bitmap decodeArtwork(byte[] data) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            int sample = 1;
            int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxSide / (sample * 2) >= ARTWORK_SIZE) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        } catch (Throwable t) {
            Log.w(TAG, "Artwork decode failed", t);
            return null;
        }
    }

    private static Bitmap renderSquareArtwork(Bitmap source) {
        Bitmap out = Bitmap.createBitmap(ARTWORK_SIZE, ARTWORK_SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(Color.rgb(23, 33, 54));
        int sw = source.getWidth();
        int sh = source.getHeight();
        int side = Math.min(sw, sh);
        int sx = (sw - side) / 2;
        int sy = (sh - side) / 2;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(source,
                new Rect(sx, sy, sx + side, sy + side),
                new Rect(0, 0, ARTWORK_SIZE, ARTWORK_SIZE),
                paint);
        return out;
    }

    private static boolean writePlaceholder(File out) {
        if (out.isFile() && out.length() > 0) {
            out.setReadable(true, false);
            return true;
        }
        try {
            Bitmap bitmap = Bitmap.createBitmap(ARTWORK_SIZE, ARTWORK_SIZE, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Color.rgb(23, 33, 54));
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.rgb(44, 124, 181));
            canvas.drawCircle(200, 200, 136, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setColor(Color.rgb(225, 238, 250));
            canvas.drawCircle(200, 200, 136, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(176);
            canvas.drawText("\u266A", 200, 262, paint);
            boolean ok = writeBitmap(bitmap, out);
            bitmap.recycle();
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "Placeholder artwork failed", t);
            return false;
        }
    }

    private static boolean writeBitmap(Bitmap bitmap, File out) {
        File tmp = new File(out.getParentFile(), out.getName() + ".tmp");
        FileOutputStream sink = null;
        try {
            sink = new FileOutputStream(tmp);
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, sink)) {
                return false;
            }
            sink.flush();
            sink.close();
            sink = null;
            if (out.exists() && !out.delete()) {
                return false;
            }
            if (!tmp.renameTo(out)) {
                return false;
            }
            out.setReadable(true, false);
            return out.isFile() && out.length() > 0;
        } catch (Throwable t) {
            Log.w(TAG, "Artwork write failed: " + out.getName(), t);
            return false;
        } finally {
            if (sink != null) {
                try {
                    sink.close();
                } catch (Throwable ignored) {
                }
            }
            if (tmp.exists()) {
                try {
                    tmp.delete();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private String loadLyricsBase64(String audioPath) {
        try {
            File audio = new File(audioPath);
            File dir = audio.getParentFile();
            if (dir == null) {
                return "";
            }
            String base = baseName(audioPath);
            File lrc = new File(dir, base + ".lrc");
            if (!lrc.isFile()) {
                File[] siblings = safeList(dir);
                if (siblings != null) {
                    String target = base + ".lrc";
                    for (File sibling : siblings) {
                        if (sibling.isFile() && sibling.getName().equalsIgnoreCase(target)) {
                            lrc = sibling;
                            break;
                        }
                    }
                }
            }
            if (!lrc.isFile() || lrc.length() <= 0 || lrc.length() > MAX_LRC_BYTES) {
                return "";
            }
            byte[] data = readFile(lrc);
            if (data == null || data.length == 0) {
                return "";
            }
            String text = decodeLyrics(data);
            if (text.length() == 0) {
                return "";
            }
            text = text.replace("\r\n", "\n").replace('\r', '\n');
            text = text.replace("\n", "\r\n");
            String payload = "\uFEFF" + text;
            return Base64.encodeToString(payload.getBytes(Charset.forName("UTF-8")), Base64.NO_WRAP);
        } catch (Throwable t) {
            Log.d(TAG, "Lyrics load failed for " + audioPath);
            return "";
        }
    }

    private static String decodeLyrics(byte[] data) {
        int offset = 0;
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF
                && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            offset = 3;
        }
        try {
            CharsetDecoder decoder = Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            return decoder.decode(ByteBuffer.wrap(data, offset, data.length - offset)).toString();
        } catch (Throwable ignored) {
        }
        try {
            return new String(data, offset, data.length - offset, Charset.forName("GB18030"));
        } catch (Throwable ignored) {
            return new String(data, offset, data.length - offset, Charset.forName("UTF-8"));
        }
    }

    private static byte[] readFile(File file) {
        return readFileLimited(file, MAX_LRC_BYTES);
    }

    private static byte[] readFileLimited(File file, int maxBytes) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(file);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            int total = 0;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > maxBytes) {
                    return null;
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
