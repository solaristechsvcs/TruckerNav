package io.solaris.truckernav;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.view.View;
import android.view.WindowManager;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService mapWorker = Executors.newSingleThreadExecutor();
    private LinearLayout content;
    private TextView result;
    private SharedPreferences preferences;
    private EditText heightFeet;
    private EditText heightInches;
    private EditText lengthFeet;
    private EditText lengthInches;
    private EditText loadedWeight;
    private EditText ratedWeight;
    private LinearLayout setupPanel, guidancePanel;
    private ScrollView scroll;
    private Button startGuidance, startReplay, endGuidance;
    private TextView liveResult, guidanceTitle, guidanceNotice;
    private StartFix plannedGpsStart;
    private NavigationRoute plannedRoute;
    private LiveGuidance guidance;
    private boolean guidanceReplay;
    private int inputRevision;
    private static final int GPS_PERMISSION = 17;
    private static final int GPS_START_PERMISSION = 18;
    private StartLocationRequest startLocationRequest;
    private StartFix gpsStart;
    private Button useLocation, useAddress;
    private EditText origin;
    private TextView locationStatus;
    private LinearLayout previewMapPanel;
    private RouteMapView previewMap, liveMap;
    private Button previewStreet, liveStreet, cameraMode;
    private String plannedMapKey;
    private boolean streetMapsEnabled;
    private ClearanceIndex clearance;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("truck", MODE_PRIVATE);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(16, 23, 30));
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            int top;
            int bottom;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
                view.setPadding(0, top, 0, bottom);
            }
            return insets;
        });
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(22), dp(20), dp(22), dp(28));
        content.setFocusableInTouchMode(true);
        setupPanel = content;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(setupPanel);
        scroll.addView(root);
        setContentView(scroll);

        text("TruckerNav", 34, true);
        text("Pennsylvania box truck route preview", 16, false);
        text("Truck profile", 23, true);
        heightFeet = field("Loaded height · feet", InputType.TYPE_CLASS_NUMBER, "heightFeet");
        heightInches = field("Loaded height · inches", InputType.TYPE_CLASS_NUMBER, "heightInches");
        lengthFeet = field("Bumper-to-bumper length · feet", InputType.TYPE_CLASS_NUMBER, "lengthFeet");
        lengthInches = field("Bumper-to-bumper length · inches", InputType.TYPE_CLASS_NUMBER, "lengthInches");
        loadedWeight = field("Actual loaded weight · pounds", InputType.TYPE_CLASS_NUMBER, "weight");
        ratedWeight = field("Gross vehicle weight rating (GVWR) · pounds",
                InputType.TYPE_CLASS_NUMBER, "ratedWeight");
        text("Use the manufacturer's GVWR, usually on the driver-door label.", 13, false);
        Button save = button("Save truck profile");

        text("Plan a trip", 23, true);
        origin = field("Start street address, city, PA ZIP", InputType.TYPE_CLASS_TEXT, null);
        useLocation = button("Use my location");
        useAddress = button("Use street address instead");
        useAddress.setVisibility(View.GONE);
        locationStatus = text("If selected, your GPS start is sent to HERE when you preview the route.", 13, false);
        locationStatus.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        useLocation.setOnClickListener(view -> requestStartLocation());
        useAddress.setOnClickListener(view -> resetGpsStart());
        EditText destination = field("Destination street address, city, PA ZIP", InputType.TYPE_CLASS_TEXT, null);
        EditText key = field("HERE API key · used for this session",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, null);
        key.setSaveEnabled(false);
        Button plan = button("Preview truck route");
        previewMapPanel = new LinearLayout(this);
        previewMapPanel.setOrientation(LinearLayout.VERTICAL);
        previewMapPanel.setVisibility(View.GONE);
        setupPanel.addView(previewMapPanel);
        content = previewMapPanel;
        text("Route map", 21, true);
        TextView previewMapStatus = new TextView(this);
        previewMap = addMap(previewMapStatus, 245);
        previewStreet = button("Load HERE street map");
        previewStreet.setOnClickListener(view -> toggleStreetMap());
        mapNotices();
        content = setupPanel;
        startGuidance = button("Start GPS test");
        startReplay = button("Replay route while parked");
        showGuidanceChoices(false);
        startReplay.setOnClickListener(view -> startGuidanceScreen(true));
        result = text("", 17, false);
        result.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);

        guidancePanel = new LinearLayout(this);
        guidancePanel.setOrientation(LinearLayout.VERTICAL);
        guidancePanel.setPadding(dp(22), dp(20), dp(22), dp(28));
        guidancePanel.setVisibility(View.GONE);
        root.addView(guidancePanel);
        content = guidancePanel;
        guidanceTitle = text("", 27, true);
        guidanceNotice = text("", 15, false);
        liveResult = text("", 23, true);
        TextView liveMapStatus = new TextView(this);
        liveMap = addMap(liveMapStatus, 290);
        cameraMode = button("Show full route");
        cameraMode.setOnClickListener(view -> {
            liveMap.setFollow(!liveMap.follows());
            cameraMode.setText(liveMap.follows() ? "Show full route" : "Follow route");
        });
        liveStreet = button("Load HERE street map");
        liveStreet.setOnClickListener(view -> toggleStreetMap());
        endGuidance = button("End test");
        endGuidance.setOnClickListener(view -> stopGuidance("Test ended."));
        content = setupPanel;

        for (EditText field : new EditText[]{heightFeet, heightInches, lengthFeet, lengthInches,
                loadedWeight, ratedWeight, origin, destination, key}) {
            field.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                    tripChanged();
                }
                @Override public void afterTextChanged(android.text.Editable text) {}
            });
        }
        startGuidance.setOnClickListener(view -> {
            if (plannedRoute == null || !plannedRoute.canGuide()) return;
            new AlertDialog.Builder(this).setTitle("Start experimental GPS test?")
                    .setMessage("Test as a passenger on a known route. The app keeps your live GPS fixes on this phone, "
                            + "gives no background guidance, and stops rather than rerouting if you leave the route. "
                            + "Never use this test as your only navigation aid.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Start test", (dialog, which) -> requestGuidance()).show();
        });

        save.setOnClickListener(view -> {
            try {
                TruckProfile truck = profile();
                preferences.edit().putInt("heightFeet", truck.heightInches / 12)
                        .putInt("heightInches", truck.heightInches % 12)
                        .putInt("lengthFeet", truck.lengthInches / 12)
                        .putInt("lengthInches", truck.lengthInches % 12)
                        .putInt("weight", truck.loadedPounds)
                        .putInt("ratedWeight", truck.ratedPounds).apply();
                String message = truck.requiresHeightPermit()
                        ? "Profile saved. A permit route is required above 13 ft 6 in."
                        : "Truck profile saved.";
                android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
            } catch (IllegalArgumentException error) {
                android.widget.Toast.makeText(this, error.getMessage(), android.widget.Toast.LENGTH_LONG).show();
            }
        });
        plan.setOnClickListener(view -> {
            plannedRoute = null;
            clearPreviewMap();
            showGuidanceChoices(false);
            try {
                if (startLocationRequest != null) {
                    throw new IllegalArgumentException("Wait for the phone to find your starting location.");
                }
                StartFix selectedStart = gpsStart;
                if (selectedStart != null && !selectedStart.usableForPreview(SystemClock.elapsedRealtime())) {
                    throw new IllegalArgumentException("GPS start is stale. Tap Refresh my location before previewing.");
                }
                TruckProfile truck = profile();
                if (truck.requiresHeightPermit()) {
                    throw new IllegalArgumentException("Above 13 ft 6 in. Use your approved permit route.");
                }
                String start = value(origin);
                String end = value(destination);
                String credential = value(key);
                if ((selectedStart == null && start.isEmpty()) || end.isEmpty() || credential.isEmpty()) {
                    throw new IllegalArgumentException("Choose a GPS start or enter a start address, then enter a Pennsylvania destination and HERE key.");
                }
                final int requestRevision = inputRevision;
                plan.setEnabled(false);
                result.setText("Checking truck restrictions and comparing route bends…");
                worker.execute(() -> {
                    String message;
                    NavigationRoute route = null;
                    try {
                        if (clearance == null) {
                            try (InputStreamReader data = new InputStreamReader(
                                    getAssets().open("pa-height.tsv"), StandardCharsets.UTF_8)) {
                                clearance = ClearanceIndex.read(data);
                            } catch (IOException error) {
                                throw new IOException("The bundled clearance file could not be loaded. Preview stopped.");
                            }
                        }
                        route = HereRouting.preview(start, selectedStart, end, truck, credential, clearance);
                        message = route.preview + (route.pennsylvania && !route.canGuide()
                                ? "\n\nGPS test unavailable for these directions." : "");
                    } catch (IOException error) {
                        message = error.getClass() == IOException.class
                                ? error.getMessage() : "Could not reach the routing service. Check your connection.";
                    } catch (Exception error) {
                        message = "The routing service returned an unreadable response.";
                    }
                    String preview = message;
                    NavigationRoute completedRoute = route;
                    runOnUiThread(() -> {
                        if (!isDestroyed()) {
                            plan.setEnabled(true);
                            boolean current = requestRevision == inputRevision;
                            plannedRoute = current ? completedRoute : null;
                            plannedGpsStart = plannedRoute == null ? null : selectedStart;
                            if (plannedRoute != null) {
                                plannedMapKey = credential;
                                previewMapPanel.setVisibility(View.VISIBLE);
                                previewMap.setRoute(plannedRoute, false);
                                updateStreetButtons();
                            }
                            showGuidanceChoices(plannedRoute != null && plannedRoute.canGuide());
                            result.setText(current ? preview : "Trip details changed. Preview the route again.");
                            View completed = plannedRoute == null ? result : previewMapPanel;
                            completed.post(() -> completed.requestRectangleOnScreen(new android.graphics.Rect(0, 0, 1, dp(48))));
                        }
                    });
                });
            } catch (IllegalArgumentException error) {
                result.setText(error.getMessage());
            }
        });
    }

    private void tripChanged() {
        inputRevision++;
        if (plannedRoute != null) {
            plannedRoute = null;
            clearPreviewMap();
            showGuidanceChoices(false);
            result.setText("Trip details changed. Preview the route again.");
        }
    }

    private void requestStartLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            findStartLocation();
        } else {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, GPS_START_PERMISSION);
        }
    }

    private void findStartLocation() {
        resetGpsStart();
        useLocation.setEnabled(false);
        locationStatus.setText("Getting your current location…");
        startLocationRequest = new StartLocationRequest(this, (fix, message) -> {
            startLocationRequest = null;
            useLocation.setEnabled(true);
            if (fix == null) {
                locationStatus.setText(message);
                return;
            }
            gpsStart = fix;
            origin.setEnabled(false);
            useLocation.setText("Refresh my location");
            useAddress.setVisibility(View.VISIBLE);
            locationStatus.setText("GPS start ready (accuracy about "
                    + Math.round(fix.accuracy * 3.28084) + " ft). Tap Preview truck route to send it to HERE.");
            tripChanged();
        });
        startLocationRequest.start();
    }

    private void resetGpsStart() {
        if (startLocationRequest != null) startLocationRequest.cancel();
        startLocationRequest = null;
        gpsStart = null;
        origin.setEnabled(true);
        useLocation.setEnabled(true);
        useLocation.setText("Use my location");
        useAddress.setVisibility(View.GONE);
        locationStatus.setText("If selected, your GPS start is sent to HERE when you preview the route.");
        tripChanged();
    }

    private void requestGuidance() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startGps();
        } else {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, GPS_PERMISSION);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == GPS_START_PERMISSION) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                findStartLocation();
            } else {
                locationStatus.setText("Use Precise location while testing, or enter a start address.");
            }
            return;
        }
        if (requestCode != GPS_PERMISSION) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startGps();
        } else {
            result.setText("The GPS test needs precise location while the app is open.");
        }
    }

    private RouteMapView addMap(TextView status, int heightDp) {
        RouteMapView map = new RouteMapView(this, mapWorker, status::setText);
        content.addView(map, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp)));
        status.setTextSize(12);
        status.setTextColor(Color.rgb(192, 211, 221));
        status.setPadding(0, dp(6), 0, dp(3));
        content.addView(status);
        return map;
    }

    private void mapNotices() {
        TextView notice = text("HERE map data notices", 12, false);
        android.text.SpannableString linked = new android.text.SpannableString(notice.getText());
        linked.setSpan(new android.text.style.URLSpan(
                "https://legal.here.com/en-gb/terms/general-content-supplier-terms-and-notices"),
                0, linked.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        notice.setText(linked);
        notice.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
    }

    private void toggleStreetMap() {
        if (plannedRoute == null || plannedMapKey == null) return;
        if (streetMapsEnabled) {
            applyStreetMap(false);
        } else {
            new AlertDialog.Builder(this).setTitle("Load HERE street map?")
                    .setMessage("Street maps use your HERE key and its map quota. Follow view requests map images "
                            + "around sections of the planned route. Your live GPS readings stay on the phone.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Load map", (dialog, which) -> applyStreetMap(true)).show();
        }
    }

    private void applyStreetMap(boolean enabled) {
        if (plannedRoute == null) return;
        streetMapsEnabled = enabled;
        updateStreetButtons();
        RouteMapView current = guidance == null ? previewMap : liveMap;
        current.setStreetKey(enabled ? plannedMapKey : null);
    }

    private void updateStreetButtons() {
        String label = streetMapsEnabled ? "Hide HERE street map" : "Load HERE street map";
        previewStreet.setText(label);
        liveStreet.setText(label);
    }

    private void clearPreviewMap() {
        previewMapPanel.setVisibility(View.GONE);
        previewMap.setRoute(null, false);
        plannedMapKey = null;
        streetMapsEnabled = false;
    }

    private void showGuidanceChoices(boolean visible) {
        int visibility = visible ? View.VISIBLE : View.GONE;
        startGuidance.setVisibility(visibility);
        startReplay.setVisibility(visibility);
    }

    private void startGps() {
        startGuidanceScreen(false);
    }

    private void startGuidanceScreen(boolean replay) {
        if (guidance != null || plannedRoute == null || !plannedRoute.canGuide()) return;
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(scroll.getWindowToken(), 0);
        guidanceReplay = replay;
        setupPanel.setVisibility(View.GONE);
        guidanceTitle.setText(replay ? "TruckerNav · Route replay" : "TruckerNav · GPS test");
        guidanceNotice.setText(replay ? "Simulation only. Keep parked. Directions are not based on your location."
                : "Test as a passenger on a known route. Follow posted signs. Keep this screen open; no automatic rerouting.");
        endGuidance.setText(replay ? "End replay" : "End GPS test");
        guidancePanel.setVisibility(View.VISIBLE);
        liveMap.setRoute(plannedRoute, true);
        cameraMode.setText("Show full route");
        updateStreetButtons();
        if (streetMapsEnabled && plannedMapKey != null) liveMap.setStreetKey(plannedMapKey);
        scroll.post(() -> scroll.scrollTo(0, 0));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        StartFix start = !replay && plannedGpsStart != null
                && plannedGpsStart.usableForPreview(SystemClock.elapsedRealtime()) ? plannedGpsStart : null;
        guidance = new LiveGuidance(this, plannedRoute, start, new LiveGuidance.Display() {
            @Override public void show(String instruction) {
                if (!instruction.contentEquals(liveResult.getText())) liveResult.setText(instruction);
            }
            @Override public void routePosition(double meters, int nextPoint) { liveMap.position(meters, nextPoint); }
            @Override public void ended(String message) { stopGuidance(message); }
        });
        if (replay) guidance.startReplay();
        else guidance.start();
    }

    private void stopGuidance(String message) {
        if (guidance != null) guidance.stop();
        guidance = null;
        liveMap.setRoute(null, false);
        if (!guidanceReplay) {
            plannedRoute = null;
            plannedGpsStart = null;
            clearPreviewMap();
        } else if (streetMapsEnabled && plannedMapKey != null) {
            previewMap.setStreetKey(plannedMapKey);
        } else {
            previewMap.setStreetKey(null);
        }
        guidanceReplay = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        guidancePanel.setVisibility(View.GONE);
        setupPanel.setVisibility(View.VISIBLE);
        showGuidanceChoices(plannedRoute != null && plannedRoute.canGuide());
        result.setText(plannedRoute == null ? message : message + "\n\n" + plannedRoute.preview);
        result.post(() -> result.requestRectangleOnScreen(new android.graphics.Rect(0, 0, 1, dp(44))));
    }

    @Override protected void onPause() {
        if (startLocationRequest != null) resetGpsStart();
        if (guidance != null) stopGuidance("Test ended when the app left the foreground. Preview again to restart.");
        super.onPause();
    }

    private TruckProfile profile() {
        try {
            return new TruckProfile(Integer.parseInt(value(heightFeet)), optionalInches(heightInches),
                    Integer.parseInt(value(lengthFeet)), optionalInches(lengthInches),
                    Integer.parseInt(value(loadedWeight)), Integer.parseInt(value(ratedWeight)));
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Enter whole numbers for height, overall length, actual loaded weight, and GVWR.");
        }
    }

    private static int optionalInches(EditText field) {
        String text = value(field);
        return text.isEmpty() ? 0 : Integer.parseInt(text);
    }

    private static String value(EditText field) {
        return field.getText().toString().trim();
    }

    private TextView text(String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(Color.rgb(233, 240, 244));
        view.setTextSize(size);
        view.setPadding(0, dp(10), 0, dp(4));
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        content.addView(view);
        return view;
    }

    private EditText field(String label, int type, String savedKey) {
        TextView caption = text(label, 14, false);
        EditText field = new EditText(this);
        field.setId(android.view.View.generateViewId());
        caption.setLabelFor(field.getId());
        field.setSingleLine(true);
        field.setInputType(type);
        field.setTextColor(Color.WHITE);
        field.setBackgroundTintList(ColorStateList.valueOf(Color.rgb(113, 154, 165)));
        if (savedKey != null && preferences.contains(savedKey)) {
            field.setText(String.valueOf(preferences.getInt(savedKey, 0)));
        }
        content.addView(field);
        return field;
    }

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(Color.rgb(12, 27, 31));
        button.setBackgroundTintList(ColorStateList.valueOf(Color.rgb(118, 216, 202)));
        content.addView(button);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        previewMap.setRoute(null, false);
        liveMap.setRoute(null, false);
        mapWorker.shutdownNow();
        worker.shutdownNow();
        super.onDestroy();
    }
}
