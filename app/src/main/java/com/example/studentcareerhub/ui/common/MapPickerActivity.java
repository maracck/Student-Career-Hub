package com.example.studentcareerhub.ui.common;

import android.content.Intent;
import android.location.Address;
import android.location.Geocoder;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.databinding.ActivityMapPickerBinding;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class MapPickerActivity extends AppCompatActivity implements OnMapReadyCallback {

    public static final String EXTRA_LATITUDE = "extra_latitude";
    public static final String EXTRA_LONGITUDE = "extra_longitude";
    public static final String EXTRA_ADDRESS = "extra_address";

    private ActivityMapPickerBinding binding;
    private GoogleMap googleMap;
    private Marker selectedMarker;
    private LatLng selectedLatLng;
    private String selectedAddress;

    private final ExecutorService geocoderExecutor = Executors.newSingleThreadExecutor();
    private final AtomicInteger geocodeRequestSeq = new AtomicInteger(0);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMapPickerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setNavigationOnClickListener(v -> finish());

        double initialLat = getIntent().getDoubleExtra(EXTRA_LATITUDE, AppConstants.DEFAULT_LAT);
        double initialLng = getIntent().getDoubleExtra(EXTRA_LONGITUDE, AppConstants.DEFAULT_LNG);
        selectedLatLng = new LatLng(initialLat, initialLng);
        selectedAddress = formatCoordinates(selectedLatLng);
        binding.tvSelectedAddress.setText(selectedAddress);

        binding.btnConfirmLocation.setOnClickListener(v -> confirmSelection());

        SupportMapFragment mapFragment =
                (SupportMapFragment) getSupportFragmentManager().findFragmentById(R.id.mapFragment);
        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }
    }

    @Override
    public void onMapReady(@NonNull GoogleMap map) {
        this.googleMap = map;
        this.googleMap.getUiSettings().setZoomControlsEnabled(true);

        updateSelectedLocation(selectedLatLng, false);
        this.googleMap.moveCamera(
                CameraUpdateFactory.newLatLngZoom(selectedLatLng, AppConstants.DEFAULT_MAP_ZOOM));

        this.googleMap.setOnMapClickListener(latLng -> updateSelectedLocation(latLng, true));
    }

    private void updateSelectedLocation(@NonNull LatLng latLng, boolean animateCamera) {
        selectedLatLng = latLng;

        if (googleMap != null) {
            if (selectedMarker == null) {
                selectedMarker = googleMap.addMarker(new MarkerOptions().position(latLng));
            } else {
                selectedMarker.setPosition(latLng);
            }
            if (animateCamera) {
                googleMap.animateCamera(CameraUpdateFactory.newLatLng(latLng));
            }
        }

        selectedAddress = formatCoordinates(latLng);
        binding.tvSelectedAddress.setText(selectedAddress);
        reverseGeocode(latLng);
    }

    private void reverseGeocode(@NonNull LatLng latLng) {
        if (!Geocoder.isPresent()) {
            return;
        }

        final int requestId = geocodeRequestSeq.incrementAndGet();
        final String fallback = formatCoordinates(latLng);
        Geocoder geocoder = new Geocoder(this, Locale.getDefault());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            geocoder.getFromLocation(latLng.latitude, latLng.longitude, 1, new Geocoder.GeocodeListener() {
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
                    List<Address> addresses = geocoder.getFromLocation(latLng.latitude, latLng.longitude, 1);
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
    private String formatCoordinates(@NonNull LatLng latLng) {
        return String.format(Locale.US, "%.5f, %.5f", latLng.latitude, latLng.longitude);
    }

    private void confirmSelection() {
        Intent result = new Intent();
        result.putExtra(EXTRA_LATITUDE, selectedLatLng.latitude);
        result.putExtra(EXTRA_LONGITUDE, selectedLatLng.longitude);
        result.putExtra(EXTRA_ADDRESS, selectedAddress);
        setResult(RESULT_OK, result);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        geocoderExecutor.shutdownNow();
    }
}
