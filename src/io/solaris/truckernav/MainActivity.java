package io.solaris.truckernav;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LinearLayout content;
    private TextView result;
    private SharedPreferences preferences;
    private EditText heightFeet;
    private EditText heightInches;
    private EditText lengthFeet;
    private EditText lengthInches;
    private EditText loadedWeight;
    private EditText ratedWeight;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("truck", MODE_PRIVATE);
        ScrollView scroll = new ScrollView(this);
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
        scroll.addView(content);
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
        EditText origin = field("Start street address, city, PA ZIP", InputType.TYPE_CLASS_TEXT, null);
        EditText destination = field("Destination street address, city, PA ZIP", InputType.TYPE_CLASS_TEXT, null);
        EditText key = field("HERE API key · used for this session",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, null);
        key.setSaveEnabled(false);
        Button plan = button("Preview truck route");
        result = text("", 17, false);
        result.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);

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
            try {
                TruckProfile truck = profile();
                if (truck.requiresHeightPermit()) {
                    throw new IllegalArgumentException("Above 13 ft 6 in. Use your approved permit route.");
                }
                String start = value(origin);
                String end = value(destination);
                String credential = value(key);
                if (start.isEmpty() || end.isEmpty() || credential.isEmpty()) {
                    throw new IllegalArgumentException("Enter both Pennsylvania addresses and a HERE API key.");
                }
                plan.setEnabled(false);
                result.setText("Checking mapped truck restrictions…");
                worker.execute(() -> {
                    String message;
                    try {
                        message = HereRouting.preview(start, end, truck, credential);
                    } catch (IOException error) {
                        message = error.getClass() == IOException.class
                                ? error.getMessage() : "Could not reach the routing service. Check your connection.";
                    } catch (Exception error) {
                        message = "The routing service returned an unreadable response.";
                    }
                    String preview = message;
                    runOnUiThread(() -> {
                        if (!isDestroyed()) {
                            plan.setEnabled(true);
                            result.setText(preview);
                            result.requestRectangleOnScreen(new android.graphics.Rect(0, 0, 1, dp(48)));
                        }
                    });
                });
            } catch (IllegalArgumentException error) {
                result.setText(error.getMessage());
            }
        });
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
        worker.shutdownNow();
        super.onDestroy();
    }
}
