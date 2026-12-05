package io.solaris.truckernav;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

final class LiveGuidance implements LocationListener {
    interface Display {
        void show(String instruction);
        void ended(String message);
    }

    private final LocationManager locations;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final RouteProgress progress;
    private final Display display;
    private TextToSpeech voice;
    private boolean speechReady, closed;
    private long lastFresh;
    private int spokenTurn = -1, spokenStage;
    private boolean receivedFix;
    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            if (closed) return;
            long idle = SystemClock.elapsedRealtime() - lastFresh;
            if (idle > (receivedFix ? 12000 : 45000)) {
                finish("No usable GPS signal. Stop safely before trying again.");
                return;
            }
            if (receivedFix && idle > 5000) {
                quiet();
                display.show("Guidance paused: waiting for GPS.");
            }
            main.postDelayed(this, 1000);
        }
    };

    LiveGuidance(Context context, NavigationRoute route, Display display) {
        this.context = context;
        this.locations = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        this.progress = new RouteProgress(route);
        this.display = display;
    }

    void start() {
        if (locations == null || !locations.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            finish("Turn on your device's location service before starting.");
            return;
        }
        display.show("Waiting for precise GPS near the route start…");
        lastFresh = SystemClock.elapsedRealtime();
        try {
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException error) {
            finish("GPS is unavailable. Check precise location permission and try again.");
            return;
        }
        main.postDelayed(watchdog, 1000);
        voice = new TextToSpeech(context.getApplicationContext(), state -> main.post(() -> {
            if (closed || state != TextToSpeech.SUCCESS || voice == null) return;
            Set<Voice> voices = voice.getVoices();
            if (voices == null) return;
            Voice fallback = null;
            for (Voice candidate : voices) {
                if (candidate.isNetworkConnectionRequired() || !"en".equals(candidate.getLocale().getLanguage())
                        || (candidate.getFeatures() != null
                                && candidate.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))) {
                    continue;
                }
                if (fallback == null || "US".equals(candidate.getLocale().getCountry())) fallback = candidate;
            }
            if (fallback == null) return;
            voice.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            speechReady = voice.setVoice(fallback) == TextToSpeech.SUCCESS;
        }));
    }

    @Override public void onLocationChanged(Location location) {
        if (closed) return;
        long now = SystemClock.elapsedRealtime();
        long age = now - TimeUnit.NANOSECONDS.toMillis(location.getElapsedRealtimeNanos());
        if (age > 4500 || age < -500 || !location.hasAccuracy() || location.getAccuracy() > 25
                || location.getAccuracy() <= 0) {
            quiet();
            display.show("Guidance paused: waiting for a fresh, accurate GPS fix.");
            return;
        }
        receivedFix = true;
        lastFresh = now;
        double speed = location.hasSpeed() ? location.getSpeed() : 0;
        double heading = speed >= 2.5 && location.hasBearing()
                && (!location.hasBearingAccuracy() || location.getBearingAccuracyDegrees() <= 40)
                ? location.getBearing() : Double.NaN;
        RouteProgress.Update update = progress.fix(new NavigationRoute.Point(location.getLatitude(),
                location.getLongitude()), location.getAccuracy(), heading, speed, now);
        if (update.stop) {
            finish(update.status);
        } else if (update.status != null) {
            quiet();
            display.show(update.status);
        } else if (update.arrived) {
            finish("Arrived near the destination. The GPS test has ended.");
        } else {
            String distance = distanceLabel(update.meters);
            display.show("Next: " + distance + "\n\n" + update.turn.instruction
                    + (speechReady ? "" : "\n\nVoice needs an installed offline English Android voice."));
            announce(update, speed, distance);
        }
    }

    private void announce(RouteProgress.Update update, double speed, String distance) {
        if (!speechReady || "arrive".equals(update.turn.kind) || speed < 1.5 || update.meters <= 0) return;
        if (spokenTurn != update.turnId) {
            spokenTurn = update.turnId;
            spokenStage = 0;
        }
        double early = Math.max(110, Math.min(450, speed * 13));
        double late = Math.max(28, Math.min(140, speed * 4));
        int stage = update.meters <= late ? 2 : update.meters <= early ? 1 : 0;
        if (stage > spokenStage) {
            spokenStage = stage;
            String words = (update.meters >= 16 ? "In " + distance + ", " : "") + update.turn.instruction;
            voice.speak(words, TextToSpeech.QUEUE_FLUSH, null, "turn-" + spokenTurn + "-" + stage);
        }
    }

    private static String distanceLabel(double meters) {
        double feet = meters * 3.280839895;
        if (feet >= 1000) return String.format(Locale.US, "%.1f miles", feet / 5280);
        if (feet < 25) return "nearby";
        return Math.round(feet / 25) * 25 + " feet";
    }

    private void quiet() { if (voice != null) voice.stop(); }

    private void finish(String message) {
        stop();
        display.ended(message);
    }

    void stop() {
        if (closed) return;
        closed = true;
        main.removeCallbacksAndMessages(null);
        if (locations != null) locations.removeUpdates(this);
        if (voice != null) {
            quiet();
            voice.shutdown();
        }
    }

    @Override public void onProviderDisabled(String provider) {
        if (!closed) finish("GPS is off. Stop safely and turn location on before trying again.");
    }
    @Override public void onProviderEnabled(String provider) {}
    @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
}
