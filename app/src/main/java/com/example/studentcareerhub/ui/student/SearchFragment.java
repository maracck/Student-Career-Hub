package com.example.studentcareerhub.ui.student;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.local.AppDatabase;
import com.example.studentcareerhub.data.local.JobDao;
import com.example.studentcareerhub.data.local.JobEntity;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentSearchBinding;
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;
import com.example.studentcareerhub.service.schedule.StudentScheduleLoader;
import com.example.studentcareerhub.ui.adapter.JobAdapter;
import com.example.studentcareerhub.util.MapTileHelper;
import com.example.studentcareerhub.util.MatchingUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.tabs.TabLayout;
import com.google.firebase.firestore.DocumentSnapshot;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.CopyrightOverlay;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SearchFragment extends Fragment implements JobAdapter.OnJobClickListener {

    private static final int TAB_BROWSE = 0;
    private static final int TAB_SAVED = 1;

    private FragmentSearchBinding binding;
    private JobAdapter jobAdapter;
    private JobDao jobDao;
    private ExecutorService dbExecutor;

    private final List<Job> allActiveJobs = new ArrayList<>();
    private final List<Job> filteredBrowseJobs = new ArrayList<>();
    private final List<Job> savedJobs = new ArrayList<>();
    private final Set<String> savedJobIds = new HashSet<>();
    private final List<Application> studentApplications = new ArrayList<>();
    private final Map<String, MatchingUtil.MatchResult> matchResultsByJobId = new HashMap<>();

    private FilterBottomSheet.FilterState filterState = new FilterBottomSheet.FilterState();
    private Student currentStudent;
    private int currentTab = TAB_BROWSE;
    private boolean isMapView = false;

    private boolean mapInitialized = false;
    private boolean hasLoadedOnce = false;
    private boolean hasActiveJobsSnapshot = false;
    private double userLat = AppConstants.DEFAULT_LAT;
    private double userLng = AppConstants.DEFAULT_LNG;

    private final ActivityResultLauncher<String> locationPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (!isAdded() || binding == null) return;
                if (isGranted) {
                    resolveUserLocation();
                } else {
                    userLat = AppConstants.DEFAULT_LAT;
                    userLng = AppConstants.DEFAULT_LNG;
                    SnackbarHelper.show(binding.getRoot(),
                            "Location permission denied. Using Daet center.");
                }
                applyFiltersAndDisplay();
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentSearchBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        jobDao = AppDatabase.getInstance(requireContext()).jobDao();
        dbExecutor = Executors.newSingleThreadExecutor();

        setupRecyclerView();
        binding.swipeRefresh.setOnRefreshListener(() -> {
            loadStudentScheduleContext();
            loadActiveJobs();
        });
        setupTabs();
        setupSearchAndButtons();
        observeSavedJobs();
        loadStudentScheduleContext();
        loadActiveJobs();
    }

    private void setupRecyclerView() {
        jobAdapter = new JobAdapter(this);
        binding.rvSearchJobs.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvSearchJobs.setAdapter(jobAdapter);
    }

    private void setupTabs() {
        binding.tabLayoutSearch.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                currentTab = tab.getPosition();
                if (currentTab == TAB_SAVED) {
                    if (isMapView) {
                        isMapView = false;
                        binding.mapContainer.setVisibility(View.GONE);
                        binding.rvSearchJobs.setVisibility(View.VISIBLE);
                    }
                    binding.btnMapToggle.setVisibility(View.GONE);
                    binding.btnFilters.setVisibility(View.GONE);
                } else {
                    binding.btnMapToggle.setVisibility(View.VISIBLE);
                    binding.btnFilters.setVisibility(View.VISIBLE);
                }
                applyFiltersAndDisplay();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
            }
        });
    }

    private void setupSearchAndButtons() {
        binding.etSearchQuery.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFiltersAndDisplay();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        binding.btnFilters.setOnClickListener(v -> {
            List<String> studentSchedules = currentStudent != null ? currentStudent.scheduleAvailable : null;
            boolean hasDetailedSchedule = currentStudent != null
                    && ((currentStudent.availability != null && !currentStudent.availability.isEmpty())
                    || (currentStudent.classSchedule != null && !currentStudent.classSchedule.isEmpty()));
            FilterBottomSheet sheet = FilterBottomSheet.newInstance(
                    filterState, studentSchedules, hasDetailedSchedule);
            sheet.setOnFiltersAppliedListener(newState -> {
                filterState = newState;
                if (filterState.sortBy == FilterBottomSheet.SortBy.NEAREST) {
                    ensureLocationForAction();
                } else {
                    applyFiltersAndDisplay();
                }
            });
            sheet.show(getChildFragmentManager(), "FilterBottomSheet");
        });

        binding.btnMapToggle.setOnClickListener(v -> {
            isMapView = !isMapView;
            if (isMapView) {
                binding.rvSearchJobs.setVisibility(View.GONE);
                binding.tvEmptySearch.setVisibility(View.GONE);
                binding.mapContainer.setVisibility(View.VISIBLE);
                ensureLocationForAction();
                initMapIfNeeded();
            } else {
                binding.mapContainer.setVisibility(View.GONE);
                binding.rvSearchJobs.setVisibility(View.VISIBLE);
                applyFiltersAndDisplay();
            }
        });
    }

    private void observeSavedJobs() {
        jobDao.getAllSavedJobs().observe(getViewLifecycleOwner(), entities -> {
            savedJobIds.clear();
            savedJobs.clear();
            if (entities != null) {
                for (JobEntity entity : entities) {
                    savedJobIds.add(entity.jobId);
                    savedJobs.add(entityToJob(entity));
                }
            }
            for (Job job : allActiveJobs) {
                job.isSaved = savedJobIds.contains(job.jobId);
            }
            applyFiltersAndDisplay();
        });
    }

    private void loadStudentScheduleContext() {
        StudentScheduleLoader.loadForCurrentStudent((student, applications) -> {
            if (!isAdded() || binding == null) return;
            currentStudent = student;
            studentApplications.clear();
            studentApplications.addAll(applications);
            recomputeMatchScores();
            applyFiltersAndDisplay();
        });
    }

    private void recomputeMatchScores() {
        matchResultsByJobId.clear();
        if (!allActiveJobs.isEmpty()) {
            matchResultsByJobId.putAll(MatchingUtil.rankJobsByMatch(
                    currentStudent, allActiveJobs, studentApplications, new Date()));
        }
        if (jobAdapter != null) {
            jobAdapter.setMatchResults(matchResultsByJobId);
        }
    }

    private void loadActiveJobs() {
        if (!isAdded() || binding == null)
            return;
        if (!hasLoadedOnce) {
            com.example.studentcareerhub.util.SkeletonHelper.show(binding.rvSearchJobs, 4);
        } else {
            binding.progressBar.setVisibility(View.VISIBLE);
        }

        FirestoreHelper.getInstance().jobsCol()
                .whereEqualTo("jobState", AppConstants.JOB_STATE_ACTIVE)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (!isAdded() || binding == null)
                        return;
                    hasLoadedOnce = true;
                    hasActiveJobsSnapshot = true;
                    com.example.studentcareerhub.util.SkeletonHelper.hide(binding.rvSearchJobs);
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    allActiveJobs.clear();
                    Date now = new Date();
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Job job = FirestoreHelper.safeToObject(doc, Job.class);
                        if (job != null) {
                            job.jobId = doc.getId();
                            if (!MatchingUtil.isJobOpenForStudents(job, now)) {
                                continue;
                            }
                            job.isSaved = savedJobIds.contains(job.jobId);
                            allActiveJobs.add(job);
                        }
                    }
                    recomputeMatchScores();
                    applyFiltersAndDisplay();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null)
                        return;
                    hasLoadedOnce = true;
                    hasActiveJobsSnapshot = true;
                    com.example.studentcareerhub.util.SkeletonHelper.hide(binding.rvSearchJobs);
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    com.google.android.material.snackbar.Snackbar.make(binding.getRoot(),
                            "Failed to load jobs",
                            com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                            .setAction("Retry", v -> loadActiveJobs())
                            .show();
                    applyFiltersAndDisplay();
                });
    }

    private void applyFiltersAndDisplay() {
        if (binding == null)
            return;

        String query = binding.etSearchQuery.getText() != null
                ? binding.etSearchQuery.getText().toString().trim().toLowerCase(Locale.getDefault())
                : "";

        if (currentTab == TAB_SAVED) {
            List<Job> displayedSaved = new ArrayList<>();
            Date savedNow = new Date();
            if (hasActiveJobsSnapshot) {
                Map<String, Job> activeJobsById = new HashMap<>();
                for (Job activeJob : allActiveJobs) {
                    if (activeJob.jobId != null) {
                        activeJobsById.put(activeJob.jobId, activeJob);
                    }
                }
                for (Job savedJob : savedJobs) {
                    if (savedJob.jobId == null) continue;
                    Job liveJob = activeJobsById.get(savedJob.jobId);
                    if (liveJob != null
                            && MatchingUtil.isJobOpenForStudents(liveJob, savedNow)
                            && matchesKeyword(liveJob, query)) {
                        liveJob.isSaved = true;
                        displayedSaved.add(liveJob);
                    }
                }
            } else {
                for (Job job : savedJobs) {
                    if (MatchingUtil.isJobOpenForStudents(job, savedNow)
                            && matchesKeyword(job, query)) {
                        displayedSaved.add(job);
                    }
                }
            }
            jobAdapter.setJobs(displayedSaved);
            binding.tvEmptySearch.setText(query.isEmpty()
                    ? "No saved jobs yet. Tap the star on any job to save it."
                    : "No saved jobs match \"" + query + "\".");
            binding.tvEmptySearch.setVisibility(displayedSaved.isEmpty() ? View.VISIBLE : View.GONE);
            binding.rvSearchJobs.setVisibility(displayedSaved.isEmpty() ? View.GONE : View.VISIBLE);
            return;
        }

        // Browse tab filtering
        Date now = new Date();
        filteredBrowseJobs.clear();
        for (Job job : allActiveJobs) {
            if (!MatchingUtil.isJobOpenForStudents(job, now))
                continue;
            if (!matchesKeyword(job, query))
                continue;
            if (!matchesCategory(job))
                continue;
            double effectivePay = job.payAmount > 0 ? job.payAmount : job.salary;
            if (effectivePay < filterState.minSalary)
                continue;
            if (filterState.verifiedOnly && !job.isVerified)
                continue;
            if (!matchesSchedule(job, now))
                continue;
            filteredBrowseJobs.add(job);
        }

        sortBrowseJobs();

        if (isMapView) {
            binding.rvSearchJobs.setVisibility(View.GONE);
            binding.tvEmptySearch.setVisibility(View.GONE);
            binding.mapContainer.setVisibility(View.VISIBLE);
            updateMapMarkers();
        } else {
            binding.mapContainer.setVisibility(View.GONE);
            jobAdapter.setJobs(new ArrayList<>(filteredBrowseJobs));
            binding.tvEmptySearch.setText("No jobs found matching your criteria.");
            binding.tvEmptySearch.setVisibility(filteredBrowseJobs.isEmpty() ? View.VISIBLE : View.GONE);
            binding.rvSearchJobs.setVisibility(filteredBrowseJobs.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    private boolean matchesKeyword(Job job, String query) {
        if (query.isEmpty())
            return true;
        return containsIgnoreCase(job.title, query)
                || containsIgnoreCase(job.description, query)
                || containsIgnoreCase(job.employerName, query)
                || containsIgnoreCase(job.location, query)
                || containsIgnoreCase(job.category, query);
    }

    private boolean containsIgnoreCase(@Nullable String field, String query) {
        return field != null && field.toLowerCase(Locale.getDefault()).contains(query);
    }

    private boolean matchesCategory(Job job) {
        if (filterState.category == null || "All Categories".equals(filterState.category)) {
            return true;
        }
        return filterState.category.equalsIgnoreCase(job.category != null ? job.category.trim() : "");
    }

    private boolean matchesSchedule(Job job, Date now) {
        if (filterState.matchMySchedule
                && !MatchingUtil.matchesStudentAvailability(currentStudent, job, studentApplications, now)) {
            return false;
        }
        List<String> targetSchedules = new ArrayList<>(filterState.selectedSchedules);
        if (targetSchedules.isEmpty()) {
            return true;
        }

        List<String> jobSchedules = job.getScheduleList();
        for (String jobTag : jobSchedules) {
            String trimmedJobTag = jobTag.trim();
            for (String target : targetSchedules) {
                if (trimmedJobTag.equalsIgnoreCase(target.trim())) {
                    return true;
                }
            }
        }
        // Fallback: match against structured workDays when job has no legacy scheduleText
        if (jobSchedules.isEmpty() && job.workDays != null && !job.workDays.isEmpty()) {
            Set<String> normalizedJobDays = ScheduleTimeUtil.normalizeDays(job.workDays);
            for (String target : targetSchedules) {
                String trimmedTarget = target.trim();
                if ("Saturday".equalsIgnoreCase(trimmedTarget) && normalizedJobDays.contains("SAT")) return true;
                if ("Sunday".equalsIgnoreCase(trimmedTarget) && normalizedJobDays.contains("SUN")) return true;
                if ("Weekends (Flexible)".equalsIgnoreCase(trimmedTarget)
                        && (normalizedJobDays.contains("SAT") || normalizedJobDays.contains("SUN"))) return true;
                if ("Weekdays (Flexible)".equalsIgnoreCase(trimmedTarget)
                        && (normalizedJobDays.contains("MON") || normalizedJobDays.contains("TUE")
                        || normalizedJobDays.contains("WED") || normalizedJobDays.contains("THU")
                        || normalizedJobDays.contains("FRI"))) return true;
                if (trimmedTarget.startsWith("MWF")
                        && (normalizedJobDays.contains("MON") || normalizedJobDays.contains("WED") || normalizedJobDays.contains("FRI"))) {
                    return true;
                }
                if (trimmedTarget.startsWith("TTh")
                        && (normalizedJobDays.contains("TUE") || normalizedJobDays.contains("THU"))) {
                    return true;
                }
            }
        }
        return filterState.matchMySchedule && jobSchedules.isEmpty();
    }

    private void sortBrowseJobs() {
        if (filterState.sortBy == FilterBottomSheet.SortBy.BEST_MATCH) {
            MatchingUtil.sortJobsByMatch(filteredBrowseJobs, matchResultsByJobId);
        } else if (filterState.sortBy == FilterBottomSheet.SortBy.SALARY_DESC) {
            Collections.sort(filteredBrowseJobs, (firstJob, secondJob) -> {
                double firstPay = firstJob.payAmount > 0 ? firstJob.payAmount : firstJob.salary;
                double secondPay = secondJob.payAmount > 0 ? secondJob.payAmount : secondJob.salary;
                return Double.compare(secondPay, firstPay);
            });
        } else if (filterState.sortBy == FilterBottomSheet.SortBy.NEAREST) {
            Collections.sort(filteredBrowseJobs, (a, b) -> {
                float distA = distanceToJobMeters(a);
                float distB = distanceToJobMeters(b);
                return Float.compare(distA, distB);
            });
        } else {
            Collections.sort(filteredBrowseJobs, (a, b) -> {
                long timeA = a.createdAt != null ? a.createdAt.getTime() : 0L;
                long timeB = b.createdAt != null ? b.createdAt.getTime() : 0L;
                return Long.compare(timeB, timeA);
            });
        }
    }

    private float distanceToJobMeters(Job job) {
        if (job.latitude == 0.0 && job.longitude == 0.0) {
            return Float.MAX_VALUE;
        }
        float[] results = new float[1];
        Location.distanceBetween(userLat, userLng, job.latitude, job.longitude, results);
        return results[0];
    }

    private void ensureLocationForAction() {
        if (!isAdded()) return;
        if (ContextCompat.checkSelfPermission(requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            resolveUserLocation();
            applyFiltersAndDisplay();
        } else {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION);
        }
    }

    private void resolveUserLocation() {
        if (!isAdded()) return;
        if (ContextCompat.checkSelfPermission(requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            userLat = AppConstants.DEFAULT_LAT;
            userLng = AppConstants.DEFAULT_LNG;
            return;
        }
        LocationManager lm = (LocationManager) requireContext().getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            userLat = AppConstants.DEFAULT_LAT;
            userLng = AppConstants.DEFAULT_LNG;
            return;
        }
        Location best = null;
        for (String provider : new String[] {
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER }) {
            if (lm.isProviderEnabled(provider)) {
                Location loc = lm.getLastKnownLocation(provider);
                if (loc != null && (best == null || loc.getAccuracy() < best.getAccuracy())) {
                    best = loc;
                }
            }
        }
        if (best != null) {
            userLat = best.getLatitude();
            userLng = best.getLongitude();
        } else {
            userLat = AppConstants.DEFAULT_LAT;
            userLng = AppConstants.DEFAULT_LNG;
        }
    }

    private void initMapIfNeeded() {
        if (binding == null)
            return;
        if (!mapInitialized) {
            binding.mapView.setTileSource(MapTileHelper.getDefaultTileSource());
            binding.mapView.setMultiTouchControls(true);
            mapInitialized = true;
        }
        updateMapMarkers();
    }

    private void updateMapMarkers() {
        if (!isAdded() || binding == null)
            return;
        if (!mapInitialized) {
            binding.mapView.setTileSource(MapTileHelper.getDefaultTileSource());
            binding.mapView.setMultiTouchControls(true);
            mapInitialized = true;
        }
        binding.mapView.getOverlays().clear();
        binding.mapView.getOverlays().add(new CopyrightOverlay(requireContext())); // required attribution

        NumberFormat nf = NumberFormat.getInstance(new Locale("en", "PH"));
        double maxDistanceMeters = AppConstants.DEFAULT_RADIUS_KM * 1000.0;
        int nearbyCount = 0;

        for (Job job : filteredBrowseJobs) {
            if (job.latitude == 0.0 && job.longitude == 0.0)
                continue;
            float distance = distanceToJobMeters(job);
            if (distance <= maxDistanceMeters) {
                nearbyCount++;
                GeoPoint pos = new GeoPoint(job.latitude, job.longitude);
                Marker marker = new Marker(binding.mapView);
                marker.setPosition(pos);
                marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
                marker.setTitle(job.title);
                marker.setSnippet("₱" + nf.format(job.salary) + "/day • " +
                        (job.employerName != null ? job.employerName : ""));
                marker.setOnMarkerClickListener((clickedMarker, mapView) -> {
                    if (job.jobId != null) {
                        openJobDetail(job.jobId);
                    }
                    return true;
                });
                binding.mapView.getOverlays().add(marker);
            }
        }

        binding.tvEmptyMap.setVisibility(nearbyCount == 0 ? View.VISIBLE : View.GONE);
        GeoPoint center = new GeoPoint(userLat, userLng);
        binding.mapView.getController().setZoom(AppConstants.DEFAULT_MAP_ZOOM);
        binding.mapView.getController().setCenter(center);
        binding.mapView.invalidate();
    }

    @Override
    public void onJobClick(Job job) {
        if (job != null && job.jobId != null) {
            openJobDetail(job.jobId);
        }
    }

    @Override
    public void onSaveClick(Job job, int position) {
        if (job == null || job.jobId == null)
            return;
        boolean targetSaved = !job.isSaved;
        job.isSaved = targetSaved;
        jobAdapter.updateJob(position, job);

        JobEntity entity = jobToEntity(job);
        dbExecutor.execute(() -> {
            if (targetSaved) {
                jobDao.saveJob(entity);
            } else {
                jobDao.deleteByJobId(job.jobId);
            }
        });
    }

    private void openJobDetail(String jobId) {
        if (!isAdded()) return;
        Intent intent = new Intent(requireContext(), JobDetailActivity.class);
        intent.putExtra(JobDetailActivity.EXTRA_JOB_ID, jobId);
        startActivity(intent);
    }

    private JobEntity jobToEntity(Job job) {
        JobEntity entity = new JobEntity();
        entity.jobId = job.jobId;
        entity.title = job.title;
        entity.description = job.description;
        entity.salary = job.salary;
        entity.scheduleText = job.scheduleText;
        entity.location = job.location;
        entity.category = job.category;
        entity.employerId = job.employerId;
        entity.employerName = job.employerName;
        entity.isVerified = job.isVerified;
        entity.status = job.status;
        entity.createdAtMillis = job.createdAt != null ? job.createdAt.getTime() : System.currentTimeMillis();
        entity.latitude = job.latitude;
        entity.longitude = job.longitude;
        return entity;
    }

    private Job entityToJob(JobEntity entity) {
        Job job = new Job();
        job.jobId = entity.jobId;
        job.title = entity.title;
        job.description = entity.description;
        job.salary = entity.salary;
        job.scheduleText = entity.scheduleText;
        job.location = entity.location;
        job.category = entity.category;
        job.employerId = entity.employerId;
        job.employerName = entity.employerName;
        job.isVerified = entity.isVerified;
        job.status = entity.status;
        job.jobState = AppConstants.JOB_ACTIVE.equals(entity.status)
                ? AppConstants.JOB_STATE_ACTIVE
                : entity.status;
        job.createdAt = entity.createdAtMillis > 0 ? new Date(entity.createdAtMillis) : null;
        job.latitude = entity.latitude;
        job.longitude = entity.longitude;
        job.isSaved = true;
        return job;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (hasLoadedOnce) {
            loadStudentScheduleContext();
        }
        if (binding != null && mapInitialized) {
            binding.mapView.onResume();
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (binding != null && mapInitialized) {
            binding.mapView.onPause();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (dbExecutor != null) {
            dbExecutor.shutdown();
        }
        if (binding != null && mapInitialized) {
            binding.mapView.onDetach();
        }
        mapInitialized = false;
        binding = null;
    }
}
