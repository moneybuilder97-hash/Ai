package com.example.location

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.agent.RoutineManager
import com.example.agent.RoutineStep
import com.example.agent.RoutineStepType
import com.example.data.PermissionChecker
import com.example.data.SecureConfigStore
import com.example.data.local.GeofenceLocationEntity
import com.example.data.local.OmniRepository
import com.example.data.local.RoutineEntity
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class LocationTransitionOutcome(
    val locationName: String,
    val isArrival: Boolean,
    val summaryLogs: List<String>,
    val speechPrompt: String,
    val displayTitle: String,
    val displayBody: String,
)

object GeofenceLocationManager {

    const val ACTION_GEOFENCE_TRANSITION = "com.example.omni.ACTION_GEOFENCE_TRANSITION"
    private const val GEOFENCE_ID_PREFIX = "omni_geo_"

    @SuppressLint("MissingPermission")
    suspend fun getCurrentCoordinates(context: Context): Result<Pair<Double, Double>> =
        withContext(Dispatchers.IO) {
            if (!PermissionChecker.isForegroundLocationGranted(context)) {
                return@withContext Result.failure(IllegalStateException("GPS location permission is not granted yet."))
            }

            val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
            val cts = CancellationTokenSource()

            val current = withTimeoutOrNull(8_000L) {
                suspendCancellableCoroutine<android.location.Location?> { cont ->
                    cont.invokeOnCancellation { cts.cancel() }
                    client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                        .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                }
            }

            if (current != null) {
                return@withContext Result.success(current.latitude to current.longitude)
            }

            val last = withTimeoutOrNull(3_000L) {
                suspendCancellableCoroutine<android.location.Location?> { cont ->
                    client.lastLocation
                        .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                }
            }

            if (last != null) {
                Result.success(last.latitude to last.longitude)
            } else {
                Result.failure(IllegalStateException("Unable to acquire GPS fix right now. Ensure device Location/GPS is turned on."))
            }
        }

    fun defaultStepsForCategory(
        category: String,
        locationName: String,
    ): Pair<String, String> {
        return when (category.uppercase().trim()) {
            "HOME" -> {
                val arrive = RoutineManager.serializeSteps(
                    listOf(
                        RoutineStep(RoutineStepType.SILENT_MODE, mapOf("silent" to "false")),
                        RoutineStep(RoutineStepType.DND, mapOf("enabled" to "false")),
                        RoutineStep(RoutineStepType.VOLUME_BOOST, mapOf("percent" to "80")),
                        RoutineStep(
                            RoutineStepType.SPEAK_BRIEFING,
                            mapOf(
                                "instruction" to "Greet Mubarak Sir warmly on arriving home right now: \"Mubarak Sir, বাসায় স্বাগতম! ফোনের রিংগার ও ভলিউম নরমাল মোডে ফিরিয়ে আনা হয়েছে।\"",
                            ),
                        ),
                    ),
                )
                val depart = RoutineManager.serializeSteps(
                    listOf(
                        RoutineStep(RoutineStepType.VOLUME_BOOST, mapOf("percent" to "95")),
                        RoutineStep(
                            RoutineStepType.SPEAK_BRIEFING,
                            mapOf(
                                "instruction" to "Confirm leaving Home and boosting volume for outdoors in 1 short Jarvis sentence.",
                            ),
                        ),
                    ),
                )
                arrive to depart
            }

            "OFFICE", "COLLEGE", "WORK" -> {
                val arrive = RoutineManager.serializeSteps(
                    listOf(
                        RoutineStep(RoutineStepType.SILENT_MODE, mapOf("silent" to "true")),
                        RoutineStep(RoutineStepType.DND, mapOf("enabled" to "true")),
                        RoutineStep(
                            RoutineStepType.SPEAK_BRIEFING,
                            mapOf(
                                "instruction" to "Quietly confirm arriving at $locationName: \"Mubarak Sir, আপনি $locationName এ পৌঁছেছেন। ফোন সাইলেন্ট ও ডু নট ডিস্টার্ব মোড চালু করা হয়েছে।\"",
                            ),
                        ),
                    ),
                )
                val depart = RoutineManager.serializeSteps(
                    listOf(
                        RoutineStep(RoutineStepType.SILENT_MODE, mapOf("silent" to "false")),
                        RoutineStep(RoutineStepType.DND, mapOf("enabled" to "false")),
                        RoutineStep(
                            RoutineStepType.SPEAK_BRIEFING,
                            mapOf(
                                "instruction" to "Confirm departing $locationName and restoring normal ringer and DND off.",
                            ),
                        ),
                    ),
                )
                arrive to depart
            }

            else -> {
                val arrive = RoutineManager.serializeSteps(
                    listOf(
                        RoutineStep(
                            RoutineStepType.SPEAK_BRIEFING,
                            mapOf(
                                "instruction" to "Announce arrival at $locationName in 1 friendly Jarvis sentence.",
                            ),
                        ),
                    ),
                )
                val depart = RoutineManager.serializeSteps(emptyList())
                arrive to depart
            }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun registerAllGeofences(context: Context, repository: OmniRepository): Boolean =
        withContext(Dispatchers.IO) {
            if (!PermissionChecker.isForegroundLocationGranted(context)) return@withContext false

            val appCtx = context.applicationContext
            val client = LocationServices.getGeofencingClient(appCtx)
            val pendingIntent = buildGeofencePendingIntent(appCtx)

            // Always clear previous geofences first before re-registering current active list
            suspendCancellableCoroutine<Unit> { cont ->
                client.removeGeofences(pendingIntent)
                    .addOnCompleteListener { if (cont.isActive) cont.resume(Unit) }
            }

            val active = repository.getActiveGeofenceLocationsOnce()
            if (active.isEmpty()) return@withContext true

            val geofences = active.map { loc ->
                Geofence.Builder()
                    .setRequestId("$GEOFENCE_ID_PREFIX${loc.id}")
                    .setCircularRegion(
                        loc.latitude,
                        loc.longitude,
                        loc.radiusMeters.coerceIn(80f, 1000f),
                    )
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                    .setNotificationResponsiveness(15_000)
                    .build()
            }

            val request = GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
                .addGeofences(geofences)
                .build()

            suspendCancellableCoroutine { cont ->
                client.addGeofences(request, pendingIntent)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(true) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(false) }
            }
        }

    fun parseLocationIdFromRequestId(requestId: String): Long? {
        return requestId.removePrefix(GEOFENCE_ID_PREFIX).toLongOrNull()
    }

    suspend fun executeLocationTransition(
        context: Context,
        repository: OmniRepository,
        configStore: SecureConfigStore,
        location: GeofenceLocationEntity,
        isArrival: Boolean,
    ): LocationTransitionOutcome {
        val stepsJson = if (isArrival) location.onArriveStepsJson else location.onDepartStepsJson
        val eventLabel = if (isArrival) "Arrived at ${location.name}" else "Left ${location.name}"
        val syntheticRoutine = RoutineEntity(
            id = location.id,
            name = eventLabel,
            triggerPhrases = location.name.lowercase(),
            stepsJson = stepsJson,
            isBuiltIn = false,
        )
        val result = RoutineManager.executeRoutine(context, configStore, repository, syntheticRoutine)
        val body = result.summaryLogs.joinToString(" • ").ifBlank {
            if (isArrival && location.category.equals("HOME", ignoreCase = true)) {
                "Mubarak Sir, বাসায় স্বাগতম!"
            } else {
                "$eventLabel automated actions applied."
            }
        }
        return LocationTransitionOutcome(
            locationName = location.name,
            isArrival = isArrival,
            summaryLogs = result.summaryLogs,
            speechPrompt = result.speechPrompt,
            displayTitle = "Omni Location: $eventLabel",
            displayBody = body,
        )
    }

    private fun buildGeofencePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java).apply {
            action = ACTION_GEOFENCE_TRANSITION
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 7105, intent, flags)
    }
}
