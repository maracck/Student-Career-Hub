package com.example.studentcareerhub.ui.common;

import android.content.Intent;
import android.location.Address;
import android.location.Geocoder;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.databinding.ActivityMapPickerBinding;
import com.example.studentcareerhub.util.MapTileHelper;
import com.example.studentcareerhub.util.ToolbarHelper;

import org.osmdroid.events.MapEventsReceiver;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.overlay.CopyrightOverlay;
import org.osmdroid.views.overlay.MapEventsOverlay;
import org.osmdroid.views.overlay.Marker;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class MapPickerActivity extends AppCompatActivity {

    public static final String EXTRA_LATITUDE = "extra_latitude";
    public static final String EXTRA_LONGITUDE = "extra_longitude";
    public static final String EXTRA_ADDRESS = "extra_address";

    private ActivityMapPickerBinding binding;
    private Marker selectedMarker;
    private GeoPoint selectedGeoPoint;
    private String selectedAddress;

    private final ExecutorService geocoderExecutor = Executors.newSingleThreadExecutor();
    private final AtomicInteger geocodeRequestSeq = new AtomicInteger(0);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMapPickerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot());

        double initialLat = getIntent().getDoubleExtra(EXTRA_LATITUDE, AppConstants.DEFAULT_LAT);
        double initialLng = getIntent().getDoubleExtra(EXTRA_LONGITUDE, AppConstants.DEFAULT_LNG);
        selectedGeoPoint = new GeoPoint(initialLat, initialLng);
        selectedAddress = formatCoordinates(selectedGeoPoint);
        binding.tvSelectedAddress.setText(selectedAddress);

        binding.btnConfirmLocation.setOnClickListener(v -> confirmSelection());

        setupMap();
    }

    private void setupMap() {
        binding.mapView.setTileSource(MapTileHelper.getDefaultTileSource());
        binding.mapView.setMultiTouchControls(true);
        binding.mapView.getController().setZoom(AppConstants.PICKER_MAP_ZOOM);
        binding.mapView.getController().setCenter(selectedGeoPoint);

        selectedMarker = new Marker(binding.mapView);
        selectedMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        binding.mapView.getOverlays().add(selectedMarker);

        binding.mapView.getOverlays().add(new CopyrightOverlay(this));

        MapEventsReceiver tapReceiver = new MapEventsReceiver() {
            @Override
            public boolean singleTapConfirmedHelper(GeoPoint p) {
                updateSelectedLocation(p, true);
                return true;
            }

            @Override
            public boolean longPressHelper(GeoPoint p) {
                return false;
            }
        };
        binding.mapView.getOverlays().add(0, new MapEventsOverlay(tapReceiver));

        updateSelectedLocation(selectedGeoPoint, false);
    }

    private void updateSelectedLocation(@NonNull GeoPoint point, boolean animateCamera) {
        selectedGeoPoint = point;
        selectedMarker.setPosition(point);
        if (animateCamera) {
            binding.mapView.getController().animateTo(point);
        }
        binding.mapView.invalidate();

        selectedAddress = formatCoordinates(point);
        binding.tvSelectedAddress.setText(selectedAddress);
        reverseGeocode(point);
    }

    private void reverseGeocode(@NonNull GeoPoint point) {
        if (!Geocoder.isPresent()) {
            return;
        }

        final int requestId = geocodeRequestSeq.incrementAndGet();
        final String fallback = formatCoordinates(point);
        Geocoder geocoder = new Geocoder(this, Locale.getDefault());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            geocoder.getFromLocation(point.getLatitude(), point.getLongitude(), 1, new Geocoder.GeocodeListener() {
                @Override
                public void onGeocode(@NonNull List<Address> addresses) {
                    String resolved = extractAddressString(addresses, fallback);
                    applyResolvedAddress(requestId, resolved);
                }

                @Override
                public void onError(String errorMessage) {
                    applyResolvedAddress(requestId, fallback);
                }
            });
        } else {
            geocoderExecutor.execute(() -> {
                String resolved = fallback;
                try {
                    @SuppressWarnings("deprecation")
                    List<Address> addresses = geocoder.getFromLocation(point.getLatitude(), point.getLongitude(), 1);
                    resolved = extractAddressString(addresses, fallback);
                } catch (IOException | IllegalArgumentException ignored) {
                    // Fallback to coordinate string
                }
                applyResolvedAddress(requestId, resolved);
            });
        }
    }

    private void applyResolvedAddress(int requestId, @NonNull String addressText) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || requestId != geocodeRequestSeq.get()) {
                return;
            }
            selectedAddress = addressText;
            binding.tvSelectedAddress.setText(addressText);
        });
    }

    @NonNull
    private String extractAddressString(List<Address> addresses, @NonNull String fallback) {
        if (addresses == null || addresses.isEmpty()) {
            return fallback;
        }
        Address address = addresses.get(0);
        if (address == null) {
            return fallback;
        }
        String line = address.getAddressLine(0);
        if (!TextUtils.isEmpty(line)) {
            return line;
        }
        StringBuilder sb = new StringBuilder();
        appendPart(sb, address.getFeatureName());
        appendPart(sb, address.getThoroughfare());
        appendPart(sb, address.getLocality());
        appendPart(sb, address.getAdminArea());
        return sb.length() > 0 ? sb.toString() : fallback;
    }

    private void appendPart(@NonNull StringBuilder sb, String part) {
        if (!TextUtils.isEmpty(part)) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(part);
        }
    }

    @NonNull
    private String formatCoordinates(@NonNull GeoPoint point) {
        return String.format(Locale.US, "%.5f, %.5f", point.getLatitude(), point.getLongitude());
    }

    private void confirmSelection() {
        Intent result = new Intent();
        result.putExtra(EXTRA_LATITUDE, selectedGeoPoint.getLatitude());
        result.putExtra(EXTRA_LONGITUDE, selectedGeoPoint.getLongitude());
        result.putExtra(EXTRA_ADDRESS, selectedAddress);
        setResult(RESULT_OK, result);
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (binding != null) {
            binding.mapView.onResume();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (binding != null) {
            binding.mapView.onPause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        binding.mapView.onDetach();
        geocoderExecutor.shutdownNow();
    }
}
