package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.repository.PortfolioRepository
import com.example.util.AutoBackupManager
import com.example.util.BackupHistory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupHistoryTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun daily(date: LocalDate) = "portfolio_backup_$date.json"
    private fun folder(parent: File) = File(parent, AutoBackupManager.FOLDER_NAME).apply { mkdirs() }

    @Test fun rotationIsCalendarBasedAndStrictAboutFileNames() {
        val today = LocalDate.parse("2024-03-14")
        assertTrue(BackupHistory.expired("portfolio_backup_2024-02-28.json", today))
        assertTrue(BackupHistory.expired("portfolio_backup_2023-12-31.json", today))
        listOf("portfolio_backup_2024-02-29.json", daily(today), daily(today.plusDays(1)),
            "portfolio_backup_latest.json", "before_restore_1680000000000.json",
            "portfolio_backup_2023-02-29.json", "portfolio_backup_2023-01-01 (1).json",
            "my_portfolio_backup_2020-01-01.json", "manual.json").forEach {
            assertFalse(it, BackupHistory.expired(it, today))
        }
    }

    @Test fun restoreListUsesOriginalDatesAcrossFoldersAndDoesNotPruneOnRead() {
        val local = folder(context.filesDir)
        val external = folder(requireNotNull(context.getExternalFilesDir(null)))
        val day = LocalDate.parse("2024-01-01")
        val time = day.atTime(12, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val copied = File(local, daily(day.minusDays(1))).apply { writeText("old") }
        val recovery = "before_restore_$time.json"
        File(local, recovery).writeText("recovery")
        File(external, daily(day.plusDays(1))).writeText("new")
        File(local, daily(day.plusDays(1))).writeText("mirror")
        val manual = File(local, "manual.json").apply {
            writeText("export")
            assertTrue(setLastModified(time - 60_000))
        }
        val expected = listOf(daily(day.plusDays(1)), recovery, manual.name, copied.name)
        val backups = AutoBackupManager.getBackupFiles(context).filter { it.fileName in expected }
        assertEquals(expected, backups.map { it.fileName })
        assertTrue(backups.zipWithNext().all { (a, b) -> a.timestamp >= b.timestamp })
        assertTrue(copied.exists())
    }

    @Test fun successfulFullBackupRotatesEachMirrorButFailedExportKeepsHistory() = runBlocking {
        val today = LocalDate.now()
        val folders = listOf(folder(context.filesDir), folder(requireNotNull(context.getExternalFilesDir(null))))
        val old = daily(today.minusDays(15))
        val keep = daily(today.minusDays(14))
        val protected = listOf("before_restore_1600000000000.json", "manual.json", keep)
        folders.forEach { dir ->
            (protected + old).forEach { File(dir, it).writeText("untouched") }
        }
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = PortfolioRepository(db)
        try {
            val result = AutoBackupManager.checkAndPerformDailyBackup(context, repo, force = true)
            assertTrue(result.message, result.success)
            folders.forEach { dir ->
                assertFalse(File(dir, old).exists())
                protected.forEach { assertEquals("untouched", File(dir, it).readText()) }
                val latest = File(dir, "portfolio_backup_latest.json").readText()
                assertTrue(latest.contains("FULL_MASTER_BACKUP"))
                assertEquals(latest, File(dir, daily(today)).readText())
                File(dir, old).writeText("retain on failure")
            }
            // An existing directory cannot be read as a profile photo, so export must fail.
            context.getSharedPreferences("user_profile_prefs", Context.MODE_PRIVATE).edit()
                .putString("profile_image_path", context.filesDir.absolutePath).commit()
            assertFalse(AutoBackupManager.checkAndPerformDailyBackup(context, repo, force = true).success)
            folders.forEach { assertEquals("retain on failure", File(it, old).readText()) }
        } finally {
            db.close()
        }
    }
}
