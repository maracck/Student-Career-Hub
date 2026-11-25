package com.example.studentcareerhub.data.local;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface JobDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void saveJob(JobEntity job);

    @Delete
    void unsaveJob(JobEntity job);

    @Query("SELECT * FROM saved_jobs ORDER BY createdAtMillis DESC")
    LiveData<List<JobEntity>> getAllSavedJobs();

    @Query("SELECT * FROM saved_jobs ORDER BY createdAtMillis DESC")
    List<JobEntity> getAllSavedJobsSync();

    @Query("SELECT EXISTS(SELECT 1 FROM saved_jobs WHERE jobId = :jobId)")
    LiveData<Boolean> isJobSaved(String jobId);

    @Query("SELECT EXISTS(SELECT 1 FROM saved_jobs WHERE jobId = :jobId)")
    boolean isJobSavedSync(String jobId);

    @Query("SELECT COUNT(*) FROM saved_jobs")
    LiveData<Integer> getSavedJobCount();

    @Query("DELETE FROM saved_jobs WHERE jobId = :jobId")
    void deleteByJobId(String jobId);

    @Query("DELETE FROM saved_jobs")
    void clearAll();
}
