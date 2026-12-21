package com.example.weather

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.agent.OmniRuntimeState
import com.example.data.SecureConfigStore
import com.example.data.local.OmniRepository
import com.example.location.GeofenceLocationManager
import com.example.service.SystemAlertReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class WeatherSentinelWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val appCtx = applicationContext
        val isManualCheck = inputData.getBoolean(KEY_MANUAL_CHECK, false)
        val config = SecureConfigStore(appCtx).current()

        if (!config.weatherSentinelEnabled && !isManualCheck) {
            return@withContext Result.success()
        }

        val resolved = resolveLocation(appCtx, config.weatherCity)
        if (resolved == null) {
            return@withContext Result.success(
                Data.Builder()
                    .putInt(KEY_OUT_RAIN_PROB, -1)
                    .putString(KEY_OUT_PLACE, "")
                    .putString(KEY_OUT_MESSAGE, "No city or GPS location available yet. Set a city or grant Location.")
                    .build(),
            )
        }

        val (lat, lon, placeName) = resolved
        val rainProbability = fetchRainProbability(lat, lon) ?: return@withContext Result.retry()

        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        prefs.edit()
            .putInt(KEY_LAST_CHECK_PROB, rainProbability)
            .putString(KEY_LAST_CHECK_PLACE, placeName)
            .putLong(KEY_LAST_CHECK_TIME, now)
            .apply()

        var alertDispatched = false
        if (rainProbability > RAIN_THRESHOLD_PCT) {
            val lastAlertDate = prefs.getString(KEY_LAST_ALERT_DATE, "")
            val lastAlertTime = prefs.getLong(KEY_LAST_ALERT_TIME, 0L)
            val cooldownElapsed = (now - lastAlertTime) >= ALERT_COOLDOWN_MS
            val shouldAlert = isManualCheck || lastAlertDate != todayIso || cooldownElapsed

            if (shouldAlert) {
                prefs.edit()
                    .putString(KEY_LAST_ALERT_DATE, todayIso)
                    .putLong(KEY_LAST_ALERT_TIME, now)
                    .apply()

                val locationPhrase = if (placeName.isNotBlank()) "$placeName এলাকায়" else "আমাদের এদিকে"
                val spokenMessage =
                    "Mubarak Sir, একটু শুনুন—আজ $locationPhrase বৃষ্টির সম্ভাবনা $rainProbability শতাংশ, বাইরে বের হলে অবশ্যই ছাতা সাথে রাখবেন!"
                val prompt =
                    "WEATHER SENTINEL ALERT (Today's rain probability is $rainProbability% in ${placeName.ifBlank { "your area" }}): " +
                        "Naturally warn Mubarak Sir right now with warmth and your witty JARVIS/Stonic/Archer voice (in Bengali or matching tone), e.g.: \"$spokenMessage\""

                val fgsStarted = SystemAlertReceiver.dispatchProactiveSpeech(
                    context = appCtx,
                    prompt = prompt,
                    statusLabel = "Rain Alert • $rainProbability%",
                )
                if (!fgsStarted || !OmniRuntimeState.status.value.isServiceRunning) {
                    SystemAlertReceiver.postPassiveGuardianNotification(
                        context = appCtx,
                        title = "Omni Weather Sentinel ($rainProbability% Rain)",
                        body = spokenMessage,
                    )
                }
                alertDispatched = true
            }
        }

        val summaryMessage = if (rainProbability > RAIN_THRESHOLD_PCT) {
            "Rain probability $rainProbability% in ${placeName.ifBlank { "your area" }} — umbrella alert triggered!"
        } else {
            "Rain probability $rainProbability% in ${placeName.ifBlank { "your area" }} — clear skies ahead."
        }

        Result.success(
            Data.Builder()
                .putInt(KEY_OUT_RAIN_PROB, rainProbability)
                .putString(KEY_OUT_PLACE, placeName)
                .putBoolean(KEY_OUT_ALERTED, alertDispatched)
                .putString(KEY_OUT_MESSAGE, summaryMessage)
                .build(),
        )
    }

    private suspend fun resolveLocation(
        context: Context,
        configuredCity: String,
    ): Triple<Double, Double, String>? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cleanCity = configuredCity.trim()

        // 1. User-configured city via Open-Meteo Geocoding API
        if (cleanCity.isNotEmpty()) {
            val geocoded = geocodeCity(cleanCity)
            if (geocoded != null) {
                prefs.edit()
                    .putString(KEY_CACHED_LAT, geocoded.first.toString())
                    .putString(KEY_CACHED_LON, geocoded.second.toString())
                    .putString(KEY_CACHED_PLACE, geocoded.third)
                    .apply()
                return geocoded
            }
        }

        // 2. Live GPS coordinates if location permission is granted
        val gpsResult = GeofenceLocationManager.getCurrentCoordinates(context)
        if (gpsResult.isSuccess) {
            val (lat, lon) = gpsResult.getOrThrow()
            val label = cleanCity.ifBlank { "Current Location" }
            prefs.edit()
                .putString(KEY_CACHED_LAT, lat.toString())
                .putString(KEY_CACHED_LON, lon.toString())
                .putString(KEY_CACHED_PLACE, label)
                .apply()
            return Triple(lat, lon, label)
        }

        // 3. Enabled/saved Room geofence location
        val savedLoc = runCatching {
            val all = OmniRepository(context).getAllGeofenceLocationsOnce()
            all.firstOrNull { it.isEnabled } ?: all.firstOrNull()
        }.getOrNull()
        if (savedLoc != null) {
            return Triple(savedLoc.latitude, savedLoc.longitude, savedLoc.name)
        }

        // 4. Last cached coordinates from earlier GPS/geocode fix
        val cachedLat = prefs.getString(KEY_CACHED_LAT, null)?.toDoubleOrNull()
        val cachedLon = prefs.getString(KEY_CACHED_LON, null)?.toDoubleOrNull()
        val cachedPlace = prefs.getString(KEY_CACHED_PLACE, "") ?: ""
        if (cachedLat != null && cachedLon != null) {
            return Triple(cachedLat, cachedLon, cachedPlace.ifBlank { cleanCity })
        }

        return null
    }

    private fun geocodeCity(city: String): Triple<Double, Double, String>? {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(city)}&count=1&language=en&format=json"
        val req = Request.Builder().url(url).get().build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val results = JSONObject(body).optJSONArray("results") ?: return@use null
                if (results.length() == 0) return@use null
                val first = results.optJSONObject(0) ?: return@use null
                val lat = first.optDouble("latitude", Double.NaN)
                val lon = first.optDouble("longitude", Double.NaN)
                if (lat.isNaN() || lon.isNaN()) return@use null
                val name = first.optString("name", city).ifBlank { city }
                Triple(lat, lon, name)
            }
        }.getOrNull()
    }

    private fun fetchRainProbability(lat: Double, lon: Double): Int? {
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&daily=precipitation_probability_max&hourly=precipitation_probability&forecast_days=1&timezone=auto",
            lat,
            lon,
        )
        val req = Request.Builder().url(url).get().build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val root = JSONObject(body)

                val dailyMax = root.optJSONObject("daily")
                    ?.optJSONArray("precipitation_probability_max")
                    ?.optInt(0, 0) ?: 0

                val hourlyArr = root.optJSONObject("hourly")
                    ?.optJSONArray("precipitation_probability")
                val currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
                var upcomingHourlyMax = 0
                if (hourlyArr != null) {
                    for (i in currentHour until hourlyArr.length()) {
                        val p = hourlyArr.optInt(i, 0)
                        if (p > upcomingHourlyMax) upcomingHourlyMax = p
                    }
                }
                maxOf(dailyMax, upcomingHourlyMax).coerceIn(0, 100)
            }
        }.getOrNull()
    }

    companion object {
        const val KEY_MANUAL_CHECK = "key_manual_check"
        const val KEY_OUT_RAIN_PROB = "key_out_rain_prob"
        const val KEY_OUT_PLACE = "key_out_place"
        const val KEY_OUT_ALERTED = "key_out_alerted"
        const val KEY_OUT_MESSAGE = "key_out_message"

        private const val RAIN_THRESHOLD_PCT = 60
        private const val ALERT_COOLDOWN_MS = 6 * 60 * 60 * 1000L
        private const val PREFS_NAME = "omni_weather_sentinel_prefs"
        private const val KEY_LAST_ALERT_DATE = "last_alert_date_iso"
        private const val KEY_LAST_ALERT_TIME = "last_alert_time_ms"
        private const val KEY_LAST_CHECK_PROB = "last_check_prob"
        private const val KEY_LAST_CHECK_PLACE = "last_check_place"
        private const val KEY_LAST_CHECK_TIME = "last_check_time_ms"
        private const val KEY_CACHED_LAT = "cached_lat"
        private const val KEY_CACHED_LON = "cached_lon"
        private const val KEY_CACHED_PLACE = "cached_place"
    }
}

object WeatherSentinelScheduler {

    private const val PERIODIC_WORK_NAME = "omni_weather_sentinel_periodic"
    private const val MANUAL_WORK_NAME = "omni_weather_sentinel_manual"

    fun schedulePeriodic(context: Context) {
        val appCtx = context.applicationContext
        val config = SecureConfigStore(appCtx).current()
        val wm = WorkManager.getInstance(appCtx)
        if (!config.weatherSentinelEnabled) {
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
            return
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<WeatherSentinelWorker>(3, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()

        wm.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun cancelPeriodic(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(PERIODIC_WORK_NAME)
    }

    fun runImmediateCheck(context: Context): OneTimeWorkRequest {
        val appCtx = context.applicationContext
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val input = Data.Builder()
            .putBoolean(WeatherSentinelWorker.KEY_MANUAL_CHECK, true)
            .build()

        val req = OneTimeWorkRequestBuilder<WeatherSentinelWorker>()
            .setConstraints(constraints)
            .setInputData(input)
            .build()

        WorkManager.getInstance(appCtx).enqueueUniqueWork(
            MANUAL_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            req,
        )
        return req
    }
}
