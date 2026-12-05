package io.solaris.truckernav;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.View;
import java.io.IOException;
import java.util.Calendar;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

final class RouteMapView extends View {
    interface Status { void show(String message); }

    private static final double FOLLOW_STEP_METERS = 450;
    private final ExecutorService worker;
    private final Status status;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path line = new Path();
    private final float density;
    private NavigationRoute route;
    private NavigationRoute.Point marker;
    private int turn = -1;
    private double meters;
    private int bucket = -1;
    private boolean follow;
    private String streetKey;
    private MapViewport viewport, desired;
    private HereMapImage image;
    private Future<?> request;
    private int revision;

    RouteMapView(Context context, ExecutorService worker, Status status) {
        super(context);
        this.worker = worker;
        this.status = status;
        density = getResources().getDisplayMetrics().density;
        setContentDescription("Truck route map, with start, destination, and position when available.");
    }

    void setRoute(NavigationRoute route, boolean follow) {
        this.route = route;
        this.follow = follow;
        marker = null;
        turn = -1;
        meters = 0;
        streetKey = null;
        refresh();
    }

    boolean follows() { return follow; }

    void setFollow(boolean follow) {
        if (this.follow == follow) return;
        this.follow = follow;
        refresh();
    }

    void setStreetKey(String key) {
        this.streetKey = key;
        refresh();
    }

    void position(double progressMeters, int nextPoint) {
        if (route == null) return;
        if (!Double.isFinite(progressMeters)) {
            marker = null;
            turn = -1;
            invalidate();
            return;
        }
        meters = progressMeters;
        marker = route.pointAt(meters);
        turn = nextPoint;
        if (follow && bucket != (int) (meters / FOLLOW_STEP_METERS)) refresh();
        else invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        super.onSizeChanged(w, h, oldWidth, oldHeight);
        refresh();
    }

    private void refresh() {
        int seq = ++revision;
        if (request != null) request.cancel(true);
        request = null;
        image = null;
        desired = null;
        if (route == null || getWidth() < 64 || getHeight() < 64) {
            viewport = null;
            line.reset();
            invalidate();
            return;
        }
        bucket = (int) (meters / FOLLOW_STEP_METERS);
        double ratio = (double) getWidth() / getHeight();
        desired = follow ? MapViewport.near(route.pointAt(bucket * FOLLOW_STEP_METERS + FOLLOW_STEP_METERS / 2), ratio)
                : MapViewport.overview(route.points, ratio);
        applyViewport(desired);
        if (streetKey == null) {
            status.show("Route sketch only. Enable HERE street map for road names.");
            return;
        }
        final String key = streetKey;
        final MapViewport wanted = desired;
        double shrink = Math.min(1.0, 850.0 / Math.max(getWidth(), getHeight()));
        final int width = Math.max(64, (int) Math.round(getWidth() * shrink));
        final int height = Math.max(64, (int) Math.round(getHeight() * shrink));
        status.show("Loading HERE street map…");
        request = worker.submit(() -> {
            try {
                HereMapImage loaded = HereMapImage.load(wanted, width, height, key);
                post(() -> {
                    if (revision != seq) {
                        loaded.bitmap.recycle();
                        return;
                    }
                    image = loaded;
                    status.show("HERE street map");
                    applyViewport(loaded.viewport);
                });
            } catch (IOException error) {
                post(() -> {
                    if (revision == seq) {
                        String msg = error.getClass() == IOException.class ? error.getMessage()
                                : "Street map could not load. Showing route only.";
                        status.show(msg + " Route line stays visible.");
                    }
                });
            }
        });
    }

    private void applyViewport(MapViewport view) {
        viewport = view;
        line.reset();
        float x0 = 0, y0 = 0;
        for (int i = 0; i < route.points.size(); i++) {
            NavigationRoute.Point p = route.points.get(i);
            float x = view.x(p.lng, getWidth()), y = view.y(p.lat, getHeight());
            if (i == 0) {
                line.moveTo(x, y);
            } else if (Math.hypot(x - x0, y - y0) >= 0.6 || i + 1 == route.points.size()) {
                line.lineTo(x, y);
            } else {
                continue;
            }
            x0 = x; y0 = y;
        }
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(Color.rgb(24, 38, 50));
        if (route == null || viewport == null) return;
        final int w = getWidth(), h = getHeight();
        paint.setStyle(Paint.Style.FILL);
        if (image == null) {
            paint.setColor(Color.rgb(39, 56, 69));
            paint.setStrokeWidth(density);
            for (float at = 30 * density; at < w; at += 30 * density) canvas.drawLine(at, 0, at, h, paint);
            for (float at = 30 * density; at < h; at += 30 * density) canvas.drawLine(0, at, w, at, paint);
        } else {
            paint.setColor(Color.WHITE);
            canvas.drawBitmap(image.bitmap, null, new Rect(0, 0, w, h), paint);
        }
        // Keep the server-rendered copyright strip legible.
        canvas.save();
        canvas.clipRect(0, 0, w, h - 20 * density);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(Color.rgb(18, 38, 75));
        paint.setStrokeWidth(8 * density);
        canvas.drawPath(line, paint);
        paint.setColor(Color.rgb(69, 162, 255));
        paint.setStrokeWidth(5 * density);
        canvas.drawPath(line, paint);
        paint.setStyle(Paint.Style.FILL);

        dot(canvas, route.points.get(0), 6, Color.rgb(37, 155, 103));
        dot(canvas, route.points.get(route.points.size() - 1), 6, Color.rgb(201, 76, 65));
        if (turn >= 0 && turn < route.points.size()) dot(canvas, route.points.get(turn), 4, Color.rgb(240, 164, 56));
        if (marker != null) dot(canvas, marker, 8, Color.rgb(19, 100, 224));
        canvas.restore();
        if (image == null) {
            paint.setColor(Color.rgb(210, 222, 234));
            paint.setTextSize(11 * density);
            canvas.drawText("Route only  •  © " + Calendar.getInstance().get(Calendar.YEAR) + " HERE",
                    8 * density, h - 7 * density, paint);
        }
    }

    private void dot(Canvas canvas, NavigationRoute.Point p, int radius, int color) {
        float x = viewport.x(p.lng, getWidth()), y = viewport.y(p.lat, getHeight());
        paint.setColor(Color.WHITE);
        canvas.drawCircle(x, y, (radius + 2) * density, paint);
        paint.setColor(color);
        canvas.drawCircle(x, y, radius * density, paint);
    }
}
