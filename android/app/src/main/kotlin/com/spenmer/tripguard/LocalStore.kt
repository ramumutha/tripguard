package com.spenmer.tripguard

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "vehicles")
data class VehicleRow(@PrimaryKey val id: String, val name: String, val kind: String, val propulsion: String,
    @ColumnInfo(defaultValue = "''") val registration: String = "",
    @ColumnInfo(defaultValue = "''") val make: String = "",
    @ColumnInfo(defaultValue = "''") val model: String = "",
    @ColumnInfo(defaultValue = "''") val variant: String = "",
    @ColumnInfo(defaultValue = "''") val year: String = "",
    @ColumnInfo(defaultValue = "''") val odometer: String = "",
    @ColumnInfo(defaultValue = "''") val insuranceExpiry: String = "",
    @ColumnInfo(defaultValue = "''") val pucExpiry: String = "",
    @ColumnInfo(defaultValue = "''") val fitnessExpiry: String = "",
    @ColumnInfo(defaultValue = "''") val serviceNotes: String = "") {
    fun domain() = Vehicle(id, name, VehicleClass.valueOf(kind), Propulsion.valueOf(propulsion))
}
@Entity(tableName = "inspections")
data class InspectionRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val vehicle: String,
    val finding: String, val completed: Int, val total: Int, val recordedAt: Long)
@Entity(tableName = "journeys")
data class JourneyRow(@PrimaryKey val slot: Int = 1, val destination: String, val startedAt: Long,
    @ColumnInfo(defaultValue = "''") val origin: String = "",
    @ColumnInfo(defaultValue = "''") val stops: String = "",
    @ColumnInfo(defaultValue = "''") val vehicleId: String = "",
    @ColumnInfo(defaultValue = "''") val vehicleName: String = "",
    @ColumnInfo(defaultValue = "''") val departure: String = "",
    @ColumnInfo(defaultValue = "''") val terrain: String = "",
    @ColumnInfo(defaultValue = "''") val distanceKm: String = "",
    @ColumnInfo(defaultValue = "''") val routePreference: String = "")

@Entity(tableName = "trusted_contacts")
data class TrustedContactRow(@PrimaryKey val id: String, val name: String, val phone: String)

@Entity(tableName = "completed_journeys")
data class CompletedJourneyRow(@PrimaryKey(autoGenerate = true) val id: Long = 0,
    val destination: String, val startedAt: Long, val endedAt: Long,
    @ColumnInfo(defaultValue = "''") val origin: String = "",
    @ColumnInfo(defaultValue = "''") val stops: String = "",
    @ColumnInfo(defaultValue = "''") val vehicleId: String = "",
    @ColumnInfo(defaultValue = "''") val vehicleName: String = "",
    @ColumnInfo(defaultValue = "''") val departure: String = "",
    @ColumnInfo(defaultValue = "''") val terrain: String = "",
    @ColumnInfo(defaultValue = "''") val distanceKm: String = "",
    @ColumnInfo(defaultValue = "''") val routePreference: String = "")

@Dao
abstract class LocalDao {
    @Query("SELECT * FROM vehicles ORDER BY name, id") abstract fun vehicles(): Flow<List<VehicleRow>>
    @Query("SELECT * FROM inspections ORDER BY id") abstract fun inspections(): Flow<List<InspectionRow>>
    @Query("SELECT * FROM journeys WHERE slot = 1") abstract fun journey(): Flow<JourneyRow?>
    @Query("SELECT * FROM trusted_contacts ORDER BY name, id") abstract fun contacts(): Flow<List<TrustedContactRow>>
    @Query("SELECT * FROM completed_journeys ORDER BY id DESC") abstract fun completedJourneys(): Flow<List<CompletedJourneyRow>>
    @Upsert abstract suspend fun saveContact(row: TrustedContactRow)
    @Query("DELETE FROM trusted_contacts WHERE id = :id") abstract suspend fun deleteContact(id: String)
    @Query("SELECT * FROM journeys WHERE slot = 1") protected abstract suspend fun activeJourney(): JourneyRow?
    @Insert protected abstract suspend fun archive(row: CompletedJourneyRow)
    @Upsert abstract suspend fun saveVehicle(row: VehicleRow)
    @Query("DELETE FROM vehicles WHERE id = :id") abstract suspend fun deleteVehicle(id: String)
    @Insert abstract suspend fun record(row: InspectionRow)
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun start(row: JourneyRow): Long
    @Query("DELETE FROM journeys") protected abstract suspend fun clearActiveJourney()
    @Query("DELETE FROM trusted_contacts") protected abstract suspend fun clearContacts()
    @Query("DELETE FROM completed_journeys") protected abstract suspend fun clearCompletedJourneys()
    @Transaction open suspend fun end(endedAt: Long) {
        val active = activeJourney() ?: return
        archive(CompletedJourneyRow(destination = active.destination, startedAt = active.startedAt, endedAt = endedAt, origin = active.origin, stops = active.stops, vehicleId = active.vehicleId, vehicleName = active.vehicleName, departure = active.departure, terrain = active.terrain, distanceKm = active.distanceKm, routePreference = active.routePreference))
        clearActiveJourney()
    }
    @Query("DELETE FROM vehicles") protected abstract suspend fun clearVehicles()
    @Query("DELETE FROM inspections") protected abstract suspend fun clearInspections()
    @Transaction open suspend fun clearAll() {
        clearVehicles()
        clearInspections()
        clearActiveJourney()
        clearContacts()
        clearCompletedJourneys()
    }
}

@Database(entities = [VehicleRow::class, InspectionRow::class, JourneyRow::class, TrustedContactRow::class, CompletedJourneyRow::class], version = 4, exportSchema = true)
abstract class LocalDatabase : RoomDatabase() {
    abstract fun dao(): LocalDao
    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `trusted_contacts` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `phone` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `completed_journeys` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `destination` TEXT NOT NULL, `startedAt` INTEGER NOT NULL, `endedAt` INTEGER NOT NULL)")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vehicles ADD COLUMN `registration` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vehicles ADD COLUMN `make` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vehicles ADD COLUMN `model` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vehicles ADD COLUMN `variant` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vehicles ADD COLUMN `year` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vehicles ADD COLUMN `odometer` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vehicles ADD COLUMN `insuranceExpiry` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vehicles ADD COLUMN `pucExpiry` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vehicles ADD COLUMN `fitnessExpiry` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vehicles ADD COLUMN `serviceNotes` TEXT NOT NULL DEFAULT ''")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE journeys ADD COLUMN `origin` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE journeys ADD COLUMN `stops` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE journeys ADD COLUMN `vehicleId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE journeys ADD COLUMN `vehicleName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE journeys ADD COLUMN `departure` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE journeys ADD COLUMN `terrain` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE journeys ADD COLUMN `distanceKm` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE journeys ADD COLUMN `routePreference` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE completed_journeys ADD COLUMN `origin` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE completed_journeys ADD COLUMN `stops` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE completed_journeys ADD COLUMN `vehicleId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE completed_journeys ADD COLUMN `vehicleName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE completed_journeys ADD COLUMN `departure` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE completed_journeys ADD COLUMN `terrain` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE completed_journeys ADD COLUMN `distanceKm` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE completed_journeys ADD COLUMN `routePreference` TEXT NOT NULL DEFAULT ''")
            }
        }
        @Volatile private var instance: LocalDatabase? = null
        fun get(context: Context): LocalDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, LocalDatabase::class.java,
                "tripguard-local.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
        }
    }
}
