package io.solaris.truckernav;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.UUID;

final class HereMapImage {
    final Bitmap bitmap;
    final MapViewport viewport;

    private HereMapImage(Bitmap bitmap, MapViewport viewport) {
        this.bitmap = bitmap;
        this.viewport = viewport;
    }

    static HereMapImage load(MapViewport wanted, int width, int height, String key) throws IOException {
        UUID reference = UUID.randomUUID();
        HttpURLConnection connection = (HttpURLConnection) new URL(
                HereMapRequest.url(wanted, width, height, key)).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(7500);
            connection.setReadTimeout(8500);
            connection.setRequestProperty("Accept", "image/png");
            connection.setRequestProperty("X-Request-ID", reference.toString());
            int status = connection.getResponseCode();
            if (status != 200) throw new IOException(HereMapRequest.error(status, reference));
            final MapViewport actual;
            try {
                actual = MapViewport.fromHeaders(connection.getHeaderField("Viewport-Bottom-Left"),
                        connection.getHeaderField("Viewport-Top-Right"));
            } catch (IllegalArgumentException error) {
                throw new IOException("HERE didn't confirm the map bounds. Showing route only.");
            }
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                for (int n; (n = input.read(buffer)) != -1; ) {
                    if (output.size() + n > 2_000_000) throw new IOException("Map image was too large.");
                    output.write(buffer, 0, n);
                }
                byte[] bytes = output.toByteArray();
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                if (options.outWidth != width || options.outHeight != height) {
                    throw new IOException("HERE returned an unexpected map size.");
                }
                options.inJustDecodeBounds = false;
                Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                if (bitmap == null) throw new IOException("HERE returned an unreadable street map.");
                return new HereMapImage(bitmap, actual);
            }
        } finally {
            connection.disconnect();
        }
    }
}
