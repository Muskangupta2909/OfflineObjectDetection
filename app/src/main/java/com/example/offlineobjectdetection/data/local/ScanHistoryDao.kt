package com.example.offlineobjectdetection.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanHistoryDao {

    @Query("SELECT * FROM scan_history ORDER BY created_at DESC")
    fun observeAll(): Flow<List<ScanHistoryEntity>>

    /** [pattern] is a LIKE pattern; `\` escapes `%` and `_`. Case-insensitive for ASCII. */
    @Query("SELECT * FROM scan_history WHERE labels_text LIKE :pattern ESCAPE '\\' ORDER BY created_at DESC")
    fun observeMatching(pattern: String): Flow<List<ScanHistoryEntity>>

    @Query("SELECT * FROM scan_history ORDER BY created_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ScanHistoryEntity>>

    @Query("SELECT COUNT(*) FROM scan_history")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM scan_history WHERE id = :id")
    fun observeById(id: Long): Flow<ScanHistoryEntity?>

    @Query("SELECT * FROM scan_history WHERE id = :id")
    suspend fun getById(id: Long): ScanHistoryEntity?

    @Query("SELECT * FROM scan_history")
    suspend fun getAll(): List<ScanHistoryEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM scan_history WHERE source_path = :sourcePath)")
    suspend fun existsForSource(sourcePath: String): Boolean

    /** Returns the new row id, or -1 if a scan for the same source file already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(scan: ScanHistoryEntity): Long

    @Query("DELETE FROM scan_history WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM scan_history")
    suspend fun deleteAll()
}
