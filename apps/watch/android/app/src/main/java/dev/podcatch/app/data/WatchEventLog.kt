package dev.podcatch.app.data

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Things that happened on this watch, for the phone to report as telemetry.
 *
 * The watch has no telemetry of its own. It keeps a short log of events and publishes the
 * whole log watch -> phone on [DataLayerContract.PATH_WATCH_EVENTS]. The phone logs each
 * event it has not seen before. See docs/watch-sync.md.
 *
 * A DataItem and not a message, for the reason playback progress is one: the events that
 * matter most happen when the phone is not connected, and a DataItem replicates later.
 *
 * Persisted, because the code that records an event often runs in a worker process that
 * has no UI, and the process can end before the publish completes. Every publish sends
 * the stored log, so an event that was not delivered goes with the next one.
 *
 * **No personal data.** Record counts, reasons and episode guids. Never a title, a node
 * name, or a URL.
 */
object WatchEventLog {
    private const val TAG = "WatchEventLog"
    private const val PREFS_NAME = "watch-events"
    private const val KEY_EVENTS = "events"
    private const val KEY_SEQUENCE = "sequence"
    private const val KEY_INSTALL_ID = "installId"

    /** The phone needs only what it has not seen. Old events fall off the front. */
    private const val MAX_EVENTS = 50

    // Names. The phone reports each one as `watch.<name>`.
    const val APP_OPENED = "app.opened"
    const val DOWNLOAD_RUN_CRASHED = "download.run_crashed"
    const val DOWNLOAD_BREAKER_RESET = "download.breaker_reset"
    const val DOWNLOAD_FAILED = "download.failed"
    const val DOWNLOAD_OUT_OF_SPACE = "download.out_of_space"
    const val LIST_SORT_CHANGED = "list.sort_changed"

    /**
     * Record an event and publish the log. Safe to call from any thread and any process
     * state. It never throws: telemetry must not break the thing it reports on.
     *
     * @param attributes Strings, numbers and booleans only.
     */
    @Synchronized
    fun record(context: Context, name: String, attributes: Map<String, Any> = emptyMap()) {
        runCatching {
            val prefs = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            // The sequence starts again after a reinstall. The install id keeps the ids
            // of the two installs apart, so the phone does not drop the new events as seen.
            val installId = prefs.getString(KEY_INSTALL_ID, null)
                ?: UUID.randomUUID().toString().take(8)
            val sequence = prefs.getLong(KEY_SEQUENCE, 0L) + 1

            val event = JSONObject().apply {
                put("id", "$installId:$sequence")
                put("name", name)
                put("at", System.currentTimeMillis())
                put("attributes", JSONObject(attributes))
            }
            val stored = JSONArray(prefs.getString(KEY_EVENTS, "[]"))
            val kept = JSONArray()
            val first = maxOf(0, stored.length() + 1 - MAX_EVENTS)
            for (i in first until stored.length()) kept.put(stored.get(i))
            kept.put(event)
            val json = kept.toString()

            // commit, not apply: the process can end, or the device can go down, right
            // after the events this log exists for.
            prefs.edit()
                .putString(KEY_INSTALL_ID, installId)
                .putLong(KEY_SEQUENCE, sequence)
                .putString(KEY_EVENTS, json)
                .commit()

            publish(context, json)
        }.onFailure { e -> Log.w(TAG, "Could not record $name", e) }
    }

    private fun publish(context: Context, json: String) {
        val request = PutDataMapRequest.create(DataLayerContract.PATH_WATCH_EVENTS)
            .apply {
                dataMap.putString(DataLayerContract.KEY_ITEMS, json)
                dataMap.putLong(DataLayerContract.KEY_UPDATED_AT, System.currentTimeMillis())
            }
            .asPutDataRequest()
            .setUrgent()
        Wearable.getDataClient(context.applicationContext).putDataItem(request)
            .addOnFailureListener { e -> Log.w(TAG, "Failed to publish watch events", e) }
    }
}
