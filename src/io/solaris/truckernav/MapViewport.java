package io.solaris.truckernav;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MapViewport {
    private static final Pattern CORNER = Pattern.compile(
            "^\\s*Lat:\\s*([-+0-9.eE]+)\\s*,\\s*Lon:\\s*([-+0-9.eE]+)\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final double WORLD_METERS = 40075016.6856;
    private final double left, top, right, bottom;

    private MapViewport(double left, double top, double right, double bottom) {
        if (!(left < right && top < bottom) || !Double.isFinite(left) || !Double.isFinite(right)
                || !Double.isFinite(top) || !Double.isFinite(bottom)) {
            throw new IllegalArgumentException("Invalid map viewport");
        }
        this.left = left; this.top = top; this.right = right; this.bottom = bottom;
    }

    static MapViewport overview(List<NavigationRoute.Point> points, double widthOverHeight) {
        double left = 1, top = 1, right = 0, bottom = 0;
        for (NavigationRoute.Point p : points) {
            double x = projectX(p.lng), y = projectY(p.lat);
            left = Math.min(left, x); right = Math.max(right, x);
            top = Math.min(top, y); bottom = Math.max(bottom, y);
        }
        return fit((left + right) / 2, (top + bottom) / 2,
                Math.max(150 / WORLD_METERS, (right - left) * 1.27),
                Math.max(150 / WORLD_METERS, (bottom - top) * 1.27), widthOverHeight);
    }

    static MapViewport near(NavigationRoute.Point point, double widthOverHeight) {
        double width = 1400 / (WORLD_METERS * Math.cos(Math.toRadians(point.lat)));
        return fit(projectX(point.lng), projectY(point.lat), width, width * 0.58, widthOverHeight);
    }

    private static MapViewport fit(double x, double y, double width, double height, double ratio) {
        width = Math.max(width, height * ratio);
        height = Math.max(height, width / ratio);
        return new MapViewport(x - width / 2, y - height / 2, x + width / 2, y + height / 2);
    }

    float x(double lng, int pixels) { return (float) ((projectX(lng) - left) / (right - left) * pixels); }
    float y(double lat, int pixels) { return (float) ((projectY(lat) - top) / (bottom - top) * pixels); }

    String bbox() {
        return String.format(Locale.US, "bbox:%.8f,%.8f,%.8f,%.8f",
                left * 360 - 180, inverseY(bottom), right * 360 - 180, inverseY(top));
    }

    static MapViewport fromHeaders(String bottomLeft, String topRight) {
        NavigationRoute.Point sw = corner(bottomLeft), ne = corner(topRight);
        return new MapViewport(projectX(sw.lng), projectY(ne.lat), projectX(ne.lng), projectY(sw.lat));
    }

    private static NavigationRoute.Point corner(String value) {
        Matcher match = CORNER.matcher(value == null ? "" : value);
        if (!match.matches()) throw new IllegalArgumentException("Missing map viewport");
        return new NavigationRoute.Point(Double.parseDouble(match.group(1)), Double.parseDouble(match.group(2)));
    }

    private static double projectX(double lng) { return (lng + 180) / 360; }

    private static double projectY(double lat) {
        double rad = Math.toRadians(Math.max(-85.05112878, Math.min(85.05112878, lat)));
        return (1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2;
    }

    private static double inverseY(double y) {
        return Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y))));
    }
}
