package cn.ss0070;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class ArtworkLoader {
    interface Callback {
        void onArtworkLoaded(String url, Bitmap bitmap);
    }

    private static final int MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024;
    private static final int MAX_DECODE_DIMENSION = 900;

    private static ArtworkLoader instance;

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> memoryCache;
    private final Map<String, List<Callback>> pending = new HashMap<>();

    static synchronized ArtworkLoader get(Context context) {
        if (instance == null) {
            instance = new ArtworkLoader(context.getApplicationContext());
        }
        return instance;
    }

    private ArtworkLoader(Context appContext) {
        this.appContext = appContext;
        int maxKb = (int) Math.min(24 * 1024, Runtime.getRuntime().maxMemory() / 1024 / 6);
        memoryCache = new LruCache<String, Bitmap>(Math.max(4 * 1024, maxKb)) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return Math.max(1, value.getByteCount() / 1024);
            }
        };
    }

    void load(String rawUrl, Callback callback) {
        final String key = normalize(rawUrl);
        if (key.isEmpty()) {
            callback.onArtworkLoaded(key, null);
            return;
        }
        Bitmap cached = memoryCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            callback.onArtworkLoaded(key, cached);
            return;
        }
        boolean shouldSubmit = false;
        synchronized (pending) {
            List<Callback> callbacks = pending.get(key);
            if (callbacks == null) {
                callbacks = new ArrayList<>();
                pending.put(key, callbacks);
                shouldSubmit = true;
            }
            if (!callbacks.contains(callback)) {
                callbacks.add(callback);
            }
        }
        if (shouldSubmit) {
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    Bitmap bitmap = decode(key);
                    if (bitmap != null) {
                        memoryCache.put(key, bitmap);
                    }
                    List<Callback> callbacks;
                    synchronized (pending) {
                        callbacks = pending.remove(key);
                    }
                    final Bitmap result = bitmap;
                    if (callbacks != null) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                for (Callback cb : callbacks) {
                                    cb.onArtworkLoaded(key, result);
                                }
                            }
                        });
                    }
                }
            });
        }
    }

    private static String normalize(String rawUrl) {
        return rawUrl == null ? "" : rawUrl.trim();
    }

    private Bitmap decode(String url) {
        byte[] data = null;
        if (url.startsWith("http://") || url.startsWith("https://")) {
            File cachedFile = diskCacheFile(url);
            if (cachedFile != null && cachedFile.isFile() && cachedFile.length() > 0) {
                data = readFileBytes(cachedFile);
            }
            if (data == null || data.length == 0) {
                data = download(url);
                if (data != null && data.length > 0 && cachedFile != null) {
                    writeCacheFile(cachedFile, data);
                }
            }
        } else {
            data = readLocalBytes(url);
        }
        if (data == null || data.length == 0) {
            return null;
        }
        return decodeBytes(data);
    }

    private byte[] readLocalBytes(String url) {
        try {
            Uri uri = Uri.parse(url);
            String scheme = uri.getScheme();
            if (scheme == null) {
                File file = new File(url);
                if (!file.isFile()) {
                    return null;
                }
                return readFileBytes(file);
            }
            if ("file".equals(scheme)) {
                String path = uri.getPath();
                if (path == null) {
                    return null;
                }
                File file = new File(path);
                if (!file.isFile()) {
                    return null;
                }
                return readFileBytes(file);
            }
            if ("content".equals(scheme) || "android.resource".equals(scheme)) {
                InputStream in = appContext.getContentResolver().openInputStream(uri);
                if (in == null) {
                    return null;
                }
                try {
                    return readStreamBytes(in);
                } finally {
                    closeQuietly(in);
                }
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    private byte[] download(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(7000);
            connection.setReadTimeout(12000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "cn.ss0070.MusicBridge/5.0");
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                return null;
            }
            InputStream in = connection.getInputStream();
            if (in == null) {
                return null;
            }
            try {
                return readStreamBytes(in);
            } finally {
                closeQuietly(in);
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private byte[] readFileBytes(File file) {
        try {
            if (file.length() <= 0 || file.length() > MAX_DOWNLOAD_BYTES) {
                return null;
            }
            InputStream in = new java.io.FileInputStream(file);
            try {
                return readStreamBytes(in);
            } finally {
                closeQuietly(in);
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private byte[] readStreamBytes(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > MAX_DOWNLOAD_BYTES) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private Bitmap decodeBytes(byte[] data) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            int sample = 1;
            int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxSide / sample > MAX_DECODE_DIMENSION) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeByteArray(data, 0, data.length, options);
        } catch (OutOfMemoryError e) {
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private File diskCacheFile(String url) {
        File dir = new File(appContext.getCacheDir(), "artwork_cache");
        if (!dir.exists() && !dir.mkdirs()) {
            return null;
        }
        return new File(dir, sha1(url) + ".img");
    }

    private static void writeCacheFile(File file, byte[] data) {
        FileOutputStream out = null;
        try {
            File tmp = new File(file.getAbsolutePath() + ".tmp");
            out = new FileOutputStream(tmp);
            out.write(data);
            out.close();
            out = null;
            if (file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            if (!tmp.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Exception ignored) {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored2) {
                }
            }
        }
    }

    private static void closeQuietly(InputStream in) {
        if (in != null) {
            try {
                in.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static String sha1(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] bytes = digest.digest(text.getBytes(java.nio.charset.Charset.forName("UTF-8")));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(Character.forDigit((b >> 4) & 0x0F, 16));
                sb.append(Character.forDigit(b & 0x0F, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }
}
