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
    val finding: String, val completed: Int, val total: Int, val recordedAt: Long,
    @ColumnInfo(defaultValue = "''") val vehicleId: String = "",
    @ColumnInfo(defaultValue = "''") val tripId: String = "",
    @ColumnInfo(defaultValue = "''") val phase: String = "")
@Entity(tableName = "journeys")
data class JourneyRow(@PrimaryKey val slot: Int = 1, val destination: String, val startedAt: Long,
    @ColumnInfo(defaultValue = "''") val origin: String = "",
    @ColumnInfo(defaultValue = "''") val stops: String = "",
    @ColumnInfo(defaultValue = "''") val vehicleId: String = "",
    @ColumnInfo(defaultValue = "''") val vehicleName: String = "",
    @ColumnInfo(defaultValue = "''") val departure: String = "",
    @ColumnInfo(defaultValue = "''") val terrain: String = "",
    @ColumnInfo(defaultValue = "''") val distanceKm: String = "",
    @ColumnInfo(defaultValue = "''") val routePreference: String = "",
    @ColumnInfo(defaultValue = "''") val tripId: String = "")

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
    @ColumnInfo(defaultValue = "''") val routePreference: String = "",
    @ColumnInfo(defaultValue = "''") val tripId: String = "")

@Entity(tableName = "planned_trips")
data class PlannedTripRow(@PrimaryKey val id: String, val origin: String, val destination: String,
    val vehicleId: String, val vehicleName: String, val departure: String, val stops: String,
    val terrain: String, val distanceKm: String, val routePreference: String) {
    fun active(startedAt: Long) = JourneyRow(destination=destination, startedAt=startedAt, origin=origin,
        stops=stops, vehicleId=vehicleId, vehicleName=vehicleName, departure=departure,
        terrain=terrain, distanceKm=distanceKm, routePreference=routePreference, tripId=id)
}
@Entity(tableName="trip_events", indices=[Index(value=["tripId","recordedAt"])])
data class TripEventRow(@PrimaryKey(autoGenerate=true) val id:Long=0,val tripId:String,val vehicleId:String,
    val phase:String,val kind:String,val source:String,val recordedAt:Long,val detail:String)

@Entity(tableName="telemetry_samples", indices=[Index(value=["tripId","recordedAt"])])
data class TelemetryRow(@PrimaryKey(autoGenerate=true) val id:Long=0,val tripId:String,val vehicleId:String,
    val phase:String,val metric:String,val value:Double,val unit:String,val recordedAt:Long,val source:String)

@Dao
abstract class LocalDao {
    @Query("SELECT * FROM planned_trips ORDER BY departure, id") abstract fun plannedTrips(): Flow<List<PlannedTripRow>>
    @Upsert abstract suspend fun savePlan(row: PlannedTripRow)
    @Query("SELECT * FROM trip_events WHERE tripId = :tripId ORDER BY recordedAt, id") abstract fun tripEvents(tripId:String): Flow<List<TripEventRow>>
    @Insert protected abstract suspend fun appendEvent(event:TripEventRow)
    @Query("SELECT * FROM planned_trips WHERE id = :id") protected abstract suspend fun planById(id:String):PlannedTripRow?
    @Query("DELETE FROM trip_events") protected abstract suspend fun clearEvents()
    @Transaction open suspend fun saveOfflineStop(tripId:String,note:OfflineStop) {
        check(OfflineNotePolicy.valid(note))
        val plan=planById(tripId)
        val active=activeJourney()?.takeIf{it.tripId==tripId}
        val vehicle=plan?.vehicleId ?: active?.vehicleId ?: error("Trip unavailable")
        check(tripId.isNotBlank()&&vehicle.isNotBlank())
        // Existing append-only evidence store; user-authored notes remain distinguishable from provider results.
        val detail=org.json.JSONObject().put("category",note.category.name).put("name",note.name).put("area",note.area).put("note",note.note).toString()
        appendEvent(TripEventRow(tripId=tripId,vehicleId=vehicle,phase=if(plan!=null)"BEFORE" else "DURING",kind="OFFLINE_STOP_NOTE",source="USER",recordedAt=note.savedAt,detail=detail))
    }
    @Transaction open suspend fun recordRouteAction(tripId:String,kind:String,detail:String,now:Long) {
        val plan=planById(tripId)
        val active=activeJourney()?.takeIf{it.tripId==tripId}
        val vehicle=plan?.vehicleId ?: active?.vehicleId ?: error("Trip unavailable")
        check(tripId.isNotBlank() && vehicle.isNotBlank() && now>0)
        check(kind in setOf("MAP_HANDOFF_REQUESTED","FACILITY_SEARCH_REQUESTED","MANUAL_ADVANCE_REVIEW"))
        check(detail.isNotBlank() && detail.length<=500)
        appendEvent(TripEventRow(tripId=tripId,vehicleId=vehicle,phase=if(plan!=null)"BEFORE" else "DURING",kind=kind,source="USER",recordedAt=now,detail=detail))
    }
    @Query("SELECT * FROM telemetry_samples WHERE tripId=:tripId ORDER BY recordedAt DESC,id DESC") abstract fun telemetry(tripId:String):Flow<List<TelemetryRow>>
    @Insert protected abstract suspend fun insertTelemetry(rows:List<TelemetryRow>)
    @Query("DELETE FROM telemetry_samples") protected abstract suspend fun clearTelemetry()
    @Transaction open suspend fun recordDiagnosticSnapshot(rows:List<TelemetryRow>,tripId:String,vehicleId:String,phase:String,result:DtcReadResult,observedAt:Long) {
        val expected=when(phase){"BEFORE"->planById(tripId)?.vehicleId;"DURING"->activeJourney()?.takeIf{it.tripId==tripId}?.vehicleId;else->null}
        check(tripId.isNotBlank() && expected!=null && expected==vehicleId && observedAt>0)
        check(rows.all{it.tripId==tripId&&it.vehicleId==vehicleId&&it.phase==phase})
        check(result.codes.size<=32 && result.codes.all{it.matches(Regex("[PCBU][0-3][0-9A-F]{3}"))} && (result.state==DtcReadState.RECEIVED || result.codes.isEmpty()))
        recordTelemetry(rows)
        val codeText=if(result.state==DtcReadState.UNAVAILABLE)"Unavailable" else if(result.codes.isEmpty())"None reported" else result.codes.joinToString(", ")
        appendEvent(TripEventRow(tripId=tripId,vehicleId=vehicleId,phase=phase,kind="OBD_STORED_CODES",source="OBD_SPP_UNVERIFIED",recordedAt=observedAt,detail=codeText+" | "+DiagnosticSnapshotPolicy.VERSION+" | "+DiagnosticSnapshotPolicy.guidance(result)))
    }
    @Transaction open suspend fun recordTelemetry(rows:List<TelemetryRow>) {
        if(rows.isEmpty())return
        val first=rows.first()
        val expected=when(first.phase){
            "BEFORE" -> planById(first.tripId)?.vehicleId
            "DURING" -> activeJourney()?.takeIf{it.tripId==first.tripId}?.vehicleId
            else -> null
        }
        check(expected!=null && expected==first.vehicleId && first.tripId.isNotBlank())
        check(rows.all{it.tripId==first.tripId && it.vehicleId==first.vehicleId && it.phase==first.phase && it.recordedAt>0 && it.value.isFinite() && it.source=="OBD_SPP_UNVERIFIED" && ReadMetric.entries.any{metric->metric.name==it.metric && metric.unit==it.unit}})
        insertTelemetry(rows)
        appendEvent(TripEventRow(tripId=first.tripId,vehicleId=first.vehicleId,phase=first.phase,kind="OBD_SNAPSHOT",source=first.source,recordedAt=first.recordedAt,detail="Received "+rows.size+" decoded readings from user-selected adapter. Vehicle identity and adapter compatibility not independently verified."))
    }
    @Transaction open suspend fun savePlanWithEvidence(row:PlannedTripRow,now:Long) {
        savePlan(row)
        appendEvent(TripEventRow(tripId=row.id,vehicleId=row.vehicleId,phase="BEFORE",kind="PLAN_SAVED",source="APP",recordedAt=now,detail="Trip plan saved locally."))
    }
    @Transaction open suspend fun recordTripCheck(row:InspectionRow) {
        if(row.tripId.isNotBlank()) {
            val expected=when(row.phase) {
                "BEFORE" -> planById(row.tripId)?.vehicleId
                "DURING" -> activeJourney()?.takeIf{it.tripId==row.tripId}?.vehicleId
                else -> null
            }
            check(expected!=null && expected==row.vehicleId)
            appendEvent(TripEventRow(tripId=row.tripId,vehicleId=row.vehicleId,phase=row.phase,kind="CHECK_RECORDED",source="MANUAL",recordedAt=row.recordedAt,detail=SafetyPolicy.advice(Finding.valueOf(row.finding))))
        }
        record(row)
    }
    @Transaction open suspend fun recordOfflineReview(tripId:String,now:Long) {
        val plan=planById(tripId)
        val active=activeJourney()?.takeIf{it.tripId==tripId}
        val vehicle=plan?.vehicleId ?: active?.vehicleId ?: error("Trip unavailable")
        appendEvent(TripEventRow(tripId=tripId,vehicleId=vehicle,phase=if(plan!=null)"BEFORE" else "DURING",kind="OFFLINE_GUIDANCE_REVIEWED",source="USER",recordedAt=now,detail="Local emergency guidance reviewed; no offline map or facility pack verified."))
    }
    @Query("DELETE FROM planned_trips WHERE id = :id") abstract suspend fun deletePlan(id: String)
    @Query("DELETE FROM planned_trips") protected abstract suspend fun clearPlans()
    @Transaction open suspend fun beginPlan(row: PlannedTripRow, startedAt: Long) {
        check(start(row.active(startedAt)) != -1L)
        appendEvent(TripEventRow(tripId=row.id,vehicleId=row.vehicleId,phase="DURING",kind="TRIP_STARTED",source="APP",recordedAt=startedAt,detail="Local trip started; live navigation and OBD not connected."))
        deletePlan(row.id)
    }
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
        archive(CompletedJourneyRow(destination = active.destination, startedAt = active.startedAt, endedAt = endedAt, origin = active.origin, stops = active.stops, vehicleId = active.vehicleId, vehicleName = active.vehicleName, departure = active.departure, terrain = active.terrain, distanceKm = active.distanceKm, routePreference = active.routePreference, tripId = active.tripId))
        if(active.tripId.isNotBlank()) appendEvent(TripEventRow(tripId=active.tripId,vehicleId=active.vehicleId,phase="AFTER",kind="TRIP_ENDED",source="APP",recordedAt=endedAt,detail="Local trip ended; arrival not independently verified."))
        clearActiveJourney()
    }
    @Query("DELETE FROM vehicles") protected abstract suspend fun clearVehicles()
    @Query("DELETE FROM inspections") protected abstract suspend fun clearInspections()
    @Query("DELETE FROM inspections WHERE tripId != '' AND tripId IN (SELECT tripId FROM completed_journeys WHERE tripId != '') AND tripId NOT IN (SELECT id FROM planned_trips)")
    protected abstract suspend fun clearCompletedInspections()
    @Query("DELETE FROM trip_events WHERE tripId != '' AND tripId IN (SELECT tripId FROM completed_journeys WHERE tripId != '') AND tripId NOT IN (SELECT id FROM planned_trips)")
    protected abstract suspend fun clearCompletedEvents()
    @Query("DELETE FROM telemetry_samples WHERE tripId != '' AND tripId IN (SELECT tripId FROM completed_journeys WHERE tripId != '') AND tripId NOT IN (SELECT id FROM planned_trips)")
    protected abstract suspend fun clearCompletedTelemetry()
    @Transaction open suspend fun clearCompletedHistory(){
        check(activeJourney()==null){"End the active trip first"}
        clearCompletedInspections()
        clearCompletedEvents()
        clearCompletedTelemetry()
        clearCompletedJourneys()
    }
    @Transaction open suspend fun clearInactiveLocalRecords() {
        check(activeJourney()==null){"End the active trip before clearing local records"}
        clearAll()
    }
    @Transaction open suspend fun clearAll() {
        clearVehicles()
        clearInspections()
        clearActiveJourney()
        clearContacts()
        clearCompletedJourneys()
        clearPlans()
        clearEvents()
        clearTelemetry()
    }
}

@Database(entities = [VehicleRow::class, InspectionRow::class, JourneyRow::class, TrustedContactRow::class, CompletedJourneyRow::class, PlannedTripRow::class, TripEventRow::class, TelemetryRow::class], version = 7, exportSchema = true)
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
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE inspections ADD COLUMN vehicleId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE inspections ADD COLUMN tripId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE inspections ADD COLUMN phase TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE journeys ADD COLUMN tripId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE completed_journeys ADD COLUMN tripId TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE TABLE IF NOT EXISTS planned_trips (id TEXT NOT NULL PRIMARY KEY, origin TEXT NOT NULL, destination TEXT NOT NULL, vehicleId TEXT NOT NULL, vehicleName TEXT NOT NULL, departure TEXT NOT NULL, stops TEXT NOT NULL, terrain TEXT NOT NULL, distanceKm TEXT NOT NULL, routePreference TEXT NOT NULL)")
            }
        }
        val MIGRATION_5_6 = object : Migration(5,6) {
            override fun migrate(db:SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS trip_events (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, tripId TEXT NOT NULL, vehicleId TEXT NOT NULL, phase TEXT NOT NULL, kind TEXT NOT NULL, source TEXT NOT NULL, recordedAt INTEGER NOT NULL, detail TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_trip_events_tripId_recordedAt ON trip_events (tripId, recordedAt)")
            }
        }
        val MIGRATION_6_7 = object : Migration(6,7) {
            override fun migrate(db:SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS telemetry_samples (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, tripId TEXT NOT NULL, vehicleId TEXT NOT NULL, phase TEXT NOT NULL, metric TEXT NOT NULL, value REAL NOT NULL, unit TEXT NOT NULL, recordedAt INTEGER NOT NULL, source TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_telemetry_samples_tripId_recordedAt ON telemetry_samples (tripId, recordedAt)")
            }
        }
        @Volatile private var instance: LocalDatabase? = null
        fun get(context: Context): LocalDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, LocalDatabase::class.java,
                "tripguard-local.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7).build().also { instance = it }
        }
    }
}
