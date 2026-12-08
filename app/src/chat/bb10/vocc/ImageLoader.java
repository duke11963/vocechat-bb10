package chat.bb10.vocc;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.AsyncTask;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
/**
 * Loads VoceChat file resources (images) off the UI thread with a small
 * memory cache. /api/resource/file is public on the server, but we send the
 * token anyway in case the deployment requires it.
 */
final class ImageLoader {

    private static final LruCache<String, Bitmap> CACHE =
            new LruCache<String, Bitmap>(8 * 1024 * 1024) {
                protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };

    private ImageLoader() {
    }

    static boolean isImage(Session.Message m) {
        if (m == null || !"vocechat/file".equals(m.contentType)) return false;
        String mime = m.fileMime;
        if (mime != null && mime.toLowerCase().startsWith("image/")) return true;
        String name = m.fileName;
        if (name == null || name.length() == 0) name = m.content;
        if (name == null) return false;
        String lower = name.toLowerCase();
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".gif") || lower.endsWith(".webp") || lower.endsWith(".bmp");
    }

    static String resourceUrl(Session session, String path, boolean thumbnail) {
        String encoded;
        try {
            encoded = URLEncoder.encode(path == null ? "" : path, "UTF-8");
        } catch (Exception e) {
            encoded = path == null ? "" : path;
        }
        return session.getServer() + "/api/resource/file?file_path=" + encoded
                + (thumbnail ? "&thumbnail=true" : "");
    }

    static void load(final Session session, final String path, final boolean thumbnail,
                     final ImageView view, final TextView placeholder,
                     final int maxWidth, final int maxHeight) {
        final String key = (thumbnail ? "t:" : "f:") + path;
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            show(view, placeholder, cached);
            return;
        }
        view.setTag(key);
        new AsyncTask<Void, Void, Bitmap>() {
            protected Bitmap doInBackground(Void... params) {
                try {
                    byte[] data = download(session, resourceUrl(session, path, thumbnail));
                    if (data == null && thumbnail) {
                        data = download(session, resourceUrl(session, path, false));
                    }
                    if (data == null) return null;
                    return decode(data, maxWidth, maxHeight);
                } catch (Exception e) {
                    return null;
                }
            }

            protected void onPostExecute(Bitmap bitmap) {
                if (bitmap != null) CACHE.put(key, bitmap);
                if (!key.equals(view.getTag())) return;
                if (bitmap != null) {
                    show(view, placeholder, bitmap);
                } else if (placeholder != null) {
                    placeholder.setText(L.t("图片加载失败", "Image failed to load"));
                    placeholder.setVisibility(View.VISIBLE);
                }
            }
        }.execute();
    }

    private static void show(ImageView view, TextView placeholder, Bitmap bitmap) {
        view.setImageBitmap(bitmap);
        view.setVisibility(View.VISIBLE);
        if (placeholder != null) placeholder.setVisibility(View.GONE);
    }

    private static byte[] download(Session session, String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setUseCaches(false);
            String token = session.getToken();
            if (token != null && token.length() > 0) {
                conn.setRequestProperty("X-API-Key", token);
            }
            int code = Net.responseCode(conn);
            if (code != 200) return null;
            InputStream in = conn.getInputStream();
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) >= 0) {
                    out.write(buffer, 0, n);
                }
                return out.toByteArray();
            } finally {
                Net.closeQuietly(in);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static Bitmap decode(byte[] data, int maxWidth, int maxHeight) {
        if (maxWidth < 1) maxWidth = 320;
        if (maxHeight < 1) maxHeight = 320;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

        int sample = 1;
        while ((bounds.outWidth / sample) > maxWidth
                || (bounds.outHeight / sample) > maxHeight) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        try {
            return BitmapFactory.decodeByteArray(data, 0, data.length, options);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }
}
