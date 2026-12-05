package io.solaris.truckernav;

import java.util.Locale;

/** A recent on-device position explicitly selected for the start of a trip. */
final class StartFix {
    static final float MAX_ACCURACY_METERS = 35;
    final NavigationRoute.Point point;
    final float accuracy;
    private final long measuredAt;

    private StartFix(NavigationRoute.Point point, float accuracy, long measuredAt) {
        this.point = point;
        this.accuracy = accuracy;
        this.measuredAt = measuredAt;
    }

    static StartFix from(double lat, double lng, float accuracy, long measuredAt, long now) {
        if (!(accuracy > 0 && accuracy <= MAX_ACCURACY_METERS)
                || measuredAt <= 0 || now - measuredAt < 0 || now - measuredAt > 8000) return null;
        return new StartFix(new NavigationRoute.Point(lat, lng), accuracy, measuredAt);
    }

    boolean usableForPreview(long now) {
        return now >= measuredAt && now - measuredAt <= 90_000;
    }

    String waypoint() { return String.format(Locale.US, "%.6f,%.6f", point.lat, point.lng); }

    boolean nearRouteStart(NavigationRoute route) {
        return NavigationRoute.meters(point, route.points.get(0)) <= 85;
    }
}
