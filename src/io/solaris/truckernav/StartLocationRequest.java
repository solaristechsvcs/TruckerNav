package io.solaris.truckernav;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.concurrent.TimeUnit;

final class StartLocationRequest implements LocationListener {
    interface Result { void complete(StartFix fix, String message); }

    private final LocationManager manager;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Result result;
    private boolean closed;
    private final Runnable timeout = () -> finish(null,
            "Couldn't get a precise location. Try with a clear view of the sky, or enter the start address.");

    StartLocationRequest(Context context, Result result) {
        this.manager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        this.result = result;
    }

    void start() {
        boolean available = false;
        if (Build.VERSION.SDK_INT >= 31) available = listen(LocationManager.FUSED_PROVIDER);
        available |= listen(LocationManager.GPS_PROVIDER);
        available |= listen(LocationManager.NETWORK_PROVIDER);
        if (available) {
            main.postDelayed(timeout, 24_000);
        } else {
            finish(null, "No location provider is available. Turn on Location or enter the start address.");
        }
    }

    private boolean listen(String provider) {
        if (manager == null) return false;
        try {
            if (!manager.isProviderEnabled(provider)) return false;
            manager.requestLocationUpdates(provider, 1000L, 0f, this, Looper.getMainLooper());
            return true;
        } catch (SecurityException | IllegalArgumentException error) {
            return false;
        }
    }

    @Override public void onLocationChanged(Location location) {
        if (closed || !location.hasAccuracy()) return;
        try {
            StartFix fix = StartFix.from(location.getLatitude(), location.getLongitude(), location.getAccuracy(),
                    TimeUnit.NANOSECONDS.toMillis(location.getElapsedRealtimeNanos()), SystemClock.elapsedRealtime());
            if (fix != null) finish(fix, null);
        } catch (IllegalArgumentException ignored) {
            // Wait for a usable fix instead of turning an invalid reading into a route origin.
        }
    }

    void cancel() {
        if (closed) return;
        closed = true;
        main.removeCallbacks(timeout);
        if (manager != null) manager.removeUpdates(this);
    }

    private void finish(StartFix fix, String message) {
        if (closed) return;
        cancel();
        result.complete(fix, message);
    }

    @Override public void onProviderEnabled(String provider) {}
    @Override public void onProviderDisabled(String provider) {}
    @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
}
