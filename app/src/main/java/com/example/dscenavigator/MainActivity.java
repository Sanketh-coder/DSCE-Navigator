package com.example.dscenavigator;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.GravityCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.XYTileSource;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.CustomZoomButtonsController;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider;
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private MapView map;
    private MyLocationNewOverlay myLocationOverlay;
    private Polyline routeLine;
    private TextView infoText;

    // Highlight ring and name label for the selected place
    private Marker selectedHalo;
    private Marker selectedLabelMarker;

    private final List<Place> places = new ArrayList<>();

    // Same walkway network and route rules as the 3D map
    private final CampusGraph graph = CampusData.buildGraph();
    private final HashMap<String, String> viaOf = CampusData.getViaRules();
    private final HashMap<String, double[]> backGateOf = CampusData.getBackGates();
    private final HashMap<String, String> aliasOf = CampusData.getAliases();

    // Current selection
    private Place selectedPlace;
    private CampusBuildings.Building selectedBuilding;
    private String selectedLabel = "";
    private String highlightDept = null;

    // Side panel (building details)
    private DrawerLayout drawer;
    private TextView drawerBadge, drawerTitle, drawerSub, drawerBack;
    private LinearLayout drawerContent;
    private View btnNavigate;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable updater = new Runnable() {
        @Override
        public void run() {
            updateRoute();
            handler.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // osmdroid setup (must come before setContentView)
        Configuration.getInstance().load(getApplicationContext(),
                getSharedPreferences("osmdroid", MODE_PRIVATE));
        Configuration.getInstance().setUserAgentValue("DSCENavigator/1.0 (college lab project)");
        File base = new File(getCacheDir(), "osmdroid_new");
        Configuration.getInstance().setOsmdroidBasePath(base);
        Configuration.getInstance().setOsmdroidTileCache(new File(base, "tiles"));

        setContentView(R.layout.activity_main);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnClear).setOnClickListener(v -> clearSelection());
        infoText = findViewById(R.id.infoText);

        // Map
        map = findViewById(R.id.map);
        map.setTileSource(new XYTileSource(
                "OsmFranceHot", 0, 19, 256, ".png",
                new String[]{
                        "https://a.tile.openstreetmap.fr/hot/",
                        "https://b.tile.openstreetmap.fr/hot/",
                        "https://c.tile.openstreetmap.fr/hot/"
                },
                "© OpenStreetMap contributors, Tiles: Humanitarian OSM Team"));
        map.setTilesScaledToDpi(true);
        map.setMultiTouchControls(true);
        map.getZoomController().setVisibility(CustomZoomButtonsController.Visibility.NEVER);
        map.getController().setZoom(18.0);
        map.getController().setCenter(new GeoPoint(12.909473, 77.566848));

        // Route line
        routeLine = new Polyline();
        routeLine.getOutlinePaint().setColor(Color.parseColor("#7C3AED"));
        routeLine.getOutlinePaint().setStrokeWidth(10f);
        map.getOverlays().add(routeLine);

        places.addAll(CampusData.getPlaces());
        addPlaceMarkers();
        setupDrawer();

        // Live location
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            enableLocation();
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
        }

        setupSearch();

        // If another screen sent a place name, select it
        String wanted = getIntent().getStringExtra("place_name");
        if (wanted != null) {
            selectByName(wanted);
        }
    }

    // ---------- Markers ----------

    // Numbered pins for buildings, orange dots for other places, plus the
    // highlight ring and label that follow the selected place
    private void addPlaceMarkers() {
        // 1. Orange dots: places that are NOT part of a numbered building
        for (Place p : places) {
            if (CampusBuildings.forPlaceName(p.name) != null) {
                continue;
            }
            Marker dot = new Marker(map);
            dot.setPosition(new GeoPoint(p.lat, p.lon));
            dot.setIcon(bubble("", Color.parseColor("#F97316"), 22));
            dot.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
            dot.setInfoWindow(null);
            dot.setOnMarkerClickListener((marker, mapView) -> {
                selectByName(p.name);
                return true;
            });
            map.getOverlays().add(dot);
        }

        // 2. Highlight ring (hidden until something is selected)
        selectedHalo = new Marker(map);
        selectedHalo.setIcon(bubble("", Color.parseColor("#667C3AED"), 52));
        selectedHalo.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
        selectedHalo.setInfoWindow(null);
        selectedHalo.setEnabled(false);
        map.getOverlays().add(selectedHalo);

        // 3. Numbered building pins (drawn above the ring)
        for (CampusBuildings.Building b : CampusBuildings.all()) {
            Place anchor = findPlace(b.anchor());
            if (anchor == null) {
                continue;
            }
            Marker pin = new Marker(map);
            pin.setPosition(new GeoPoint(anchor.lat, anchor.lon));
            pin.setIcon(bubble(String.valueOf(b.no), Color.parseColor("#4338CA"), 30));
            pin.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
            pin.setInfoWindow(null);
            pin.setOnMarkerClickListener((marker, mapView) -> {
                chooseDestination(b, b.title, b.anchor());
                drawer.openDrawer(GravityCompat.START); // same as the 3D map
                return true;
            });
            map.getOverlays().add(pin);
        }

        // 4. Label above the selected place
        selectedLabelMarker = new Marker(map);
        selectedLabelMarker.setTextLabelFontSize(30);
        selectedLabelMarker.setTextLabelBackgroundColor(Color.argb(230, 255, 255, 255));
        selectedLabelMarker.setTextLabelForegroundColor(Color.parseColor("#3730A3"));
        selectedLabelMarker.setAnchor(Marker.ANCHOR_CENTER, 1.9f);
        selectedLabelMarker.setInfoWindow(null);
        selectedLabelMarker.setEnabled(false);
        map.getOverlays().add(selectedLabelMarker);
    }

    // Round pin with an optional number in the middle
    private BitmapDrawable bubble(String text, int color, int dp) {
        float density = getResources().getDisplayMetrics().density;
        int size = (int) (dp * density);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        c.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        paint.setColor(color);
        c.drawCircle(size / 2f, size / 2f, size / 2f - 2 * density, paint);
        if (!text.isEmpty()) {
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setFakeBoldText(true);
            paint.setTextSize(size * 0.48f);
            float y = size / 2f - (paint.descent() + paint.ascent()) / 2f;
            c.drawText(text, size / 2f, y, paint);
        }
        return new BitmapDrawable(getResources(), bmp);
    }

    // Moves the ring and label to the chosen place
    private void showSelected(Place p, String label) {
        GeoPoint pos = new GeoPoint(p.lat, p.lon);
        selectedHalo.setPosition(pos);
        selectedHalo.setEnabled(true);
        selectedLabelMarker.setPosition(pos);
        selectedLabelMarker.setTextIcon(label);
        selectedLabelMarker.setEnabled(true);
        map.invalidate();
    }

    private void hideSelected() {
        selectedHalo.setEnabled(false);
        selectedLabelMarker.setEnabled(false);
        map.invalidate();
    }

    // ---------- Search and selecting a place (same logic as the 3D map) ----------

    private void setupSearch() {
        AutoCompleteTextView searchBox = findViewById(R.id.searchBox);
        searchBox.setThreshold(1);

        // Building names, department aliases, building numbers and departments
        List<String> names = new ArrayList<>();
        for (Place p : places) {
            names.add(p.name);
        }
        for (String alias : aliasOf.keySet()) {
            if (!names.contains(alias)) {
                names.add(alias);
            }
        }
        for (String n : CampusBuildings.searchNames()) {
            if (!names.contains(n)) {
                names.add(n);
            }
        }

        searchBox.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, names));

        searchBox.setOnItemClickListener((parent, view, position, id) -> {
            String chosen = (String) parent.getItemAtPosition(position);
            selectByName(chosen);
            searchBox.clearFocus();
            InputMethodManager imm =
                    (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(searchBox.getWindowToken(), 0);
        });
    }

    // Works out which building / place a name means, then selects it.
    // The name can be a department, a building number, a building name or a place.
    private void selectByName(String name) {
        String label = name;
        String placeName;
        CampusBuildings.Building b = CampusBuildings.forDept(name);
        int number = CampusBuildings.parseBuildingNumber(name);

        if (b != null) {
            placeName = CampusBuildings.placeForDept(name, b);
        } else if (number > 0 && CampusBuildings.byNumber(number) != null) {
            b = CampusBuildings.byNumber(number);
            label = b.title;
            placeName = b.anchor();
        } else if (CampusBuildings.forTitle(name) != null) {
            b = CampusBuildings.forTitle(name);
            label = b.title;
            placeName = b.anchor();
        } else {
            placeName = aliasOf.containsKey(name) ? aliasOf.get(name) : name;
            b = CampusBuildings.forPlaceName(placeName);
        }
        chooseDestination(b, label, placeName);
    }

    private Place findPlace(String name) {
        if (name == null) {
            return null;
        }
        for (Place p : places) {
            if (p.name.equals(name)) {
                return p;
            }
        }
        return null;
    }

    private void chooseDestination(CampusBuildings.Building b, String label, String placeName) {
        Place found = findPlace(placeName);
        if (found == null && b != null) {
            found = findPlace(b.anchor());
        }
        if (found == null && b == null) {
            return; // nothing we know about
        }

        selectedBuilding = b;
        selectedPlace = found;
        selectedLabel = label;

        // Is the label a department inside the building? Then highlight it in the panel
        highlightDept = null;
        if (b != null) {
            for (String dept : b.depts) {
                if (dept.equalsIgnoreCase(label)) {
                    highlightDept = dept;
                }
            }
            showBuildingDetail(b, highlightDept);
        } else {
            showBuildingList();
        }

        if (found == null) {
            // On the key map, but it has no GPS position yet
            infoText.setText(label + " (Bldg " + b.no + "): not placed on the map yet");
            routeLine.setPoints(new ArrayList<>());
            hideSelected();
            drawer.openDrawer(GravityCompat.START);
            return;
        }

        if (myLocationOverlay != null) {
            myLocationOverlay.disableFollowLocation();
        }
        infoText.setText(displayName());
        showSelected(found, label);
        map.getController().animateTo(new GeoPoint(found.lat, found.lon));
        updateRoute();
    }

    private String displayName() {
        String base = selectedLabel.isEmpty() ? selectedPlace.name : selectedLabel;
        if (selectedBuilding != null) {
            return base + " (Bldg " + selectedBuilding.no + ")";
        }
        return base;
    }

    private void clearSelection() {
        selectedPlace = null;
        selectedBuilding = null;
        selectedLabel = "";
        highlightDept = null;
        hideSelected();
        routeLine.setPoints(new ArrayList<>());
        map.invalidate();
        infoText.setText("Search or tap a place");
        showBuildingList();
        AutoCompleteTextView box = findViewById(R.id.searchBox);
        box.setText("", false);
    }

    // ---------- Route (same rules as the 3D map) ----------

    private void updateRoute() {
        if (selectedPlace == null) {
            return;
        }
        if (myLocationOverlay == null) {
            infoText.setText(displayName() + "\nAllow location to see the route");
            return;
        }
        GeoPoint me = myLocationOverlay.getMyLocation();
        if (me == null) {
            infoText.setText(displayName() + ": finding your location...\nKeep GPS on and wait a few seconds");
            return;
        }

        GeoPoint dest = new GeoPoint(selectedPlace.lat, selectedPlace.lon);

        // Joint building: go through the other building first (for example AIML via CSE)
        GeoPoint via = null;
        String viaName = viaOf.get(selectedPlace.name);
        if (viaName != null) {
            Place viaPlace = findPlace(viaName);
            if (viaPlace != null) {
                via = new GeoPoint(viaPlace.lat, viaPlace.lon);
            }
        }

        // A building with a back gate: use it when the user is closer to it
        double[] gate = backGateOf.get(selectedPlace.name);
        if (gate != null && via != null) {
            GeoPoint backGate = new GeoPoint(gate[0], gate[1]);
            if (me.distanceToAsDouble(backGate) < me.distanceToAsDouble(via)) {
                via = backGate;
            }
        }
        GeoPoint pathEnd = (via != null) ? via : dest;

        int startNode = graph.nearestNode(me);
        int endNode = graph.nearestNode(pathEnd);
        List<Integer> nodePath = graph.shortestPath(startNode, endNode);

        if (nodePath.isEmpty()) {
            routeLine.setPoints(new ArrayList<>());
            map.invalidate();
            infoText.setText("No walkway connection found to " + displayName());
            return;
        }

        List<GeoPoint> points = new ArrayList<>();
        points.add(me);
        for (int idx : nodePath) {
            points.add(graph.getPoint(idx));
        }
        if (via != null) {
            points.add(via);
        }
        points.add(dest);

        // Drop path points we have already passed
        while (points.size() > 3 && points.get(0).distanceToAsDouble(points.get(2))
                < points.get(1).distanceToAsDouble(points.get(2))) {
            points.remove(1);
        }

        routeLine.setPoints(points);
        map.invalidate();

        double meters = 0;
        for (int i = 0; i < points.size() - 1; i++) {
            meters += points.get(i).distanceToAsDouble(points.get(i + 1));
        }

        if (meters < 15) {
            infoText.setText("You have arrived at " + displayName());
        } else {
            String distance = (meters < 1000)
                    ? Math.round(meters) + " m"
                    : String.format("%.2f km", meters / 1000);
            int minutes = (int) Math.max(1, Math.ceil(meters / 84.0)); // about 5 km/h
            infoText.setText(displayName() + ": " + distance + " | " + minutes + " min walk");
        }
    }

    // ---------- Side panel: buildings and their departments (same as the 3D map) ----------

    private void setupDrawer() {
        drawer = findViewById(R.id.drawerLayout);
        drawerBadge = findViewById(R.id.drawerBadge);
        drawerTitle = findViewById(R.id.drawerTitle);
        drawerSub = findViewById(R.id.drawerSub);
        drawerBack = findViewById(R.id.drawerBack);
        drawerContent = findViewById(R.id.drawerContent);
        btnNavigate = findViewById(R.id.btnNavigate);

        // Keep the map visible behind the panel
        drawer.setScrimColor(Color.TRANSPARENT);

        // Keep the panel header clear of the status bar
        View header = findViewById(R.id.drawerHeader);
        ViewCompat.setOnApplyWindowInsetsListener(header, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(v.getPaddingLeft(), bars.top, v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });

        findViewById(R.id.btnBuildings).setOnClickListener(v -> drawer.openDrawer(GravityCompat.START));
        findViewById(R.id.btnInfo).setOnClickListener(v -> drawer.openDrawer(GravityCompat.START));
        drawerBack.setOnClickListener(v -> showBuildingList());
        btnNavigate.setOnClickListener(v -> {
            drawer.closeDrawer(GravityCompat.START);
            if (selectedPlace != null) {
                map.getController().animateTo(
                        new GeoPoint(selectedPlace.lat, selectedPlace.lon));
                updateRoute();
            }
        });

        // Back button closes the panel first
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (drawer.isDrawerOpen(GravityCompat.START)) {
                    drawer.closeDrawer(GravityCompat.START);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        showBuildingList();
    }

    private boolean isMapped(CampusBuildings.Building b) {
        return b.anchor() != null && findPlace(b.anchor()) != null;
    }

    // All buildings, in number order, with what is inside each one
    private void showBuildingList() {
        drawerBadge.setText("🏢");
        drawerTitle.setText("Campus Buildings");
        drawerSub.setText(CampusBuildings.all().size() + " buildings  •  tap one for details");
        drawerBack.setVisibility(View.GONE);
        btnNavigate.setVisibility(View.GONE);
        drawerContent.removeAllViews();

        for (CampusBuildings.Building b : CampusBuildings.all()) {
            View row = getLayoutInflater().inflate(R.layout.item_building_row, drawerContent, false);
            ((TextView) row.findViewById(R.id.rowNumber)).setText(String.valueOf(b.no));
            ((TextView) row.findViewById(R.id.rowTitle)).setText(b.title);
            ((TextView) row.findViewById(R.id.rowSub)).setText(
                    b.depts.length == 0 ? "Nothing listed yet" : TextUtils.join(", ", b.depts));
            row.setOnClickListener(v -> chooseDestination(b, b.title, b.anchor()));
            drawerContent.addView(row);
        }
    }

    // One building: its number and everything inside it
    private void showBuildingDetail(CampusBuildings.Building b, String dept) {
        drawerBadge.setText(String.valueOf(b.no));
        drawerTitle.setText(b.title);
        int n = b.depts.length;
        drawerSub.setText(n + (n == 1 ? " place inside" : " places inside"));
        drawerBack.setVisibility(View.VISIBLE);
        btnNavigate.setVisibility(isMapped(b) ? View.VISIBLE : View.GONE);
        drawerContent.removeAllViews();

        addSection("INSIDE THIS BUILDING");
        if (n == 0) {
            addInfoLine("Nothing listed yet", "");
        }
        for (String name : b.depts) {
            TextView row = (TextView) getLayoutInflater()
                    .inflate(R.layout.item_dept_row, drawerContent, false);
            boolean match = name.equals(dept);
            row.setText((match ? "📍  " : "•  ") + name);
            if (match) {
                row.setBackgroundResource(R.drawable.bg_icon_blue);
                row.setTypeface(row.getTypeface(), android.graphics.Typeface.BOLD);
            }
            row.setOnClickListener(v -> chooseDestination(b, name, CampusBuildings.placeForDept(name, b)));
            drawerContent.addView(row);
        }

        if (!isMapped(b)) {
            addSection("NOTE");
            addInfoLine("Not placed on the map yet", "");
        }
        if (!b.info.isEmpty()) {
            addSection("MORE");
            addInfoLine(b.info, "");
        }
    }

    private void addSection(String title) {
        TextView t = (TextView) getLayoutInflater()
                .inflate(R.layout.item_section_title, drawerContent, false);
        t.setText(title);
        drawerContent.addView(t);
    }

    private void addInfoLine(String label, String value) {
        TextView t = (TextView) getLayoutInflater()
                .inflate(R.layout.item_dept_row, drawerContent, false);
        t.setText(value.isEmpty() ? label : label + ":  " + value);
        t.setClickable(false);
        t.setFocusable(false);
        drawerContent.addView(t);
    }

    // ---------- Location ----------

    private void enableLocation() {
        myLocationOverlay = new MyLocationNewOverlay(new GpsMyLocationProvider(this), map);
        myLocationOverlay.enableMyLocation();
        if (selectedPlace == null) {
            myLocationOverlay.enableFollowLocation();
        }
        map.getOverlays().add(myLocationOverlay);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 1 && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            enableLocation();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        map.onResume();
        handler.post(updater);
    }

    @Override
    protected void onPause() {
        super.onPause();
        map.onPause();
        handler.removeCallbacks(updater);
    }
}