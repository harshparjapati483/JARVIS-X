package com.jarvisx.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import android.provider.AlarmClock
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.time.Instant

data class PlannedAction(
    val name: String,
    val arguments: JSONObject,
    val callId: String,
    val responseId: String
)

class ToolRegistry(private val context: Context) {
    fun definitions(): JSONArray = JSONArray().apply {
        put(function("get_current_time", "Get the current date and time.", emptyArray()))
        put(function("get_device_info", "Get basic Android device model and version information.", emptyArray()))
        put(function("open_website", "Open a website in the browser.", arrayOf("url" to "string")))
        put(function("web_search", "Search the web in the browser.", arrayOf("query" to "string")))
        put(function("dial_number", "Open the dialler with a phone number filled in; do not place a call.", arrayOf("number" to "string")))
        put(function("prepare_sms", "Open the SMS composer with a recipient and message for the user to review.", arrayOf("number" to "string", "message" to "string")))
        put(function("create_alarm", "Open the system alarm interface prefilled with an alarm.", arrayOf("hour" to "integer", "minute" to "integer", "label" to "string")))
        put(function("prepare_calendar_event", "Open the calendar event form prefilled for user review. Times must be ISO-8601.", arrayOf("title" to "string", "start_iso" to "string", "end_iso" to "string", "location" to "string")))
        put(function("open_settings", "Open a supported Android settings screen.", arrayOf("screen" to "string")))
        put(function("open_app", "Open an installed app by its visible name when resolvable.", arrayOf("name" to "string")))
    }

    fun execute(action: PlannedAction): String {
        val args = action.arguments
        val intent = when (action.name) {
            "get_current_time" -> return SimpleDateFormat("EEEE, MMMM d, yyyy 'at' h:mm a", Locale.getDefault()).format(Date())
            "get_device_info" -> return "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
            "open_website" -> {
                val raw = args.getString("url")
                val uri = Uri.parse(if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw")
                Intent(Intent.ACTION_VIEW, uri)
            }
            "web_search" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(args.getString("query"))}"))
            "dial_number" -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(args.getString("number"))}"))
            "prepare_sms" -> Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", args.getString("number"), null))
                .putExtra("sms_body", args.getString("message"))
            "create_alarm" -> {
                val hour = args.getInt("hour")
                val minute = args.getInt("minute")
                require(hour in 0..23 && minute in 0..59) { "The alarm time is invalid." }
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "JARVIS X"))
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            }
            "prepare_calendar_event" -> {
                val start = Instant.parse(args.getString("start_iso")).toEpochMilli()
                val end = Instant.parse(args.getString("end_iso")).toEpochMilli()
                require(end > start) { "The event end must be after its start." }
                Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, args.getString("title"))
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
                    .putExtra(CalendarContract.Events.EVENT_LOCATION, args.optString("location"))
            }
            "open_settings" -> when (args.getString("screen").lowercase(Locale.ROOT)) {
                "wifi", "internet" -> Intent(Settings.ACTION_WIFI_SETTINGS)
                "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                "display" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
                "sound" -> Intent(Settings.ACTION_SOUND_SETTINGS)
                "apps" -> Intent(Settings.ACTION_APPLICATION_SETTINGS)
                else -> Intent(Settings.ACTION_SETTINGS)
            }
            "open_app" -> findAppIntent(args.getString("name"))
            else -> error("Unsupported action.")
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            return "This action is not available on this device."
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return when (action.name) {
            "dial_number" -> "The dialler is open with the number. The call has not been placed."
            "prepare_sms" -> "The message composer is open for your review. Nothing has been sent."
            "create_alarm" -> "The system alarm screen was opened with the requested details. Please save it there."
            "prepare_calendar_event" -> "The calendar event form is open for your review. Please save it there."
            "open_website", "web_search", "open_app", "open_settings" -> "The requested app or screen was opened."
            else -> "Done."
        }
    }

    private fun findAppIntent(name: String): Intent {
        val pm = context.packageManager
        val launchables = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val match = launchables.firstOrNull {
            it.loadLabel(pm).toString().contains(name, ignoreCase = true)
        } ?: throw IllegalArgumentException("I couldn't find an installed app named $name.")
        return pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: throw IllegalArgumentException("That app cannot be opened.")
    }

    private fun function(name: String, description: String, fields: Array<Pair<String, String>>): JSONObject {
        val properties = JSONObject()
        fields.forEach { (key, type) ->
            properties.put(key, JSONObject().put("type", type).put("description", key))
        }
        return JSONObject()
            .put("type", "function")
            .put("name", name)
            .put("description", description)
            .put("parameters", JSONObject()
                .put("type", "object")
                .put("properties", properties)
                .put("required", JSONArray(fields.map { it.first }))
                .put("additionalProperties", false))
            .put("strict", true)
    }
}
