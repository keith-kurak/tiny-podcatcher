package expo.modules.weardatalayer

import android.util.Log
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import expo.modules.kotlin.Promise

class WearDataLayerModule :
    Module(),
    MessageClient.OnMessageReceivedListener,
    DataClient.OnDataChangedListener {
    private var messageClient: MessageClient? = null
    private var dataClient: DataClient? = null

    override fun definition() = ModuleDefinition {
        Name("WearDataLayerModule")

        Events(
            "onWatchDownloadStatus",
            "onWatchEpisodeRemoved",
            "onWatchPlaybackProgress",
            "onWatchEvents",
        )

        OnStartObserving {
            val context = appContext.reactContext ?: return@OnStartObserving
            messageClient = Wearable.getMessageClient(context).also {
                it.addListener(this@WearDataLayerModule)
            }
            dataClient = Wearable.getDataClient(context).also {
                it.addListener(this@WearDataLayerModule)
            }
            Log.d(TAG, "MessageClient and DataClient listeners registered")
        }

        OnStopObserving {
            messageClient?.removeListener(this@WearDataLayerModule)
            messageClient = null
            dataClient?.removeListener(this@WearDataLayerModule)
            dataClient = null
            Log.d(TAG, "MessageClient and DataClient listeners removed")
        }

        AsyncFunction("syncSubscriptions") { json: String, promise: Promise ->
            val context = appContext.reactContext
                ?: return@AsyncFunction promise.reject("ERR", "No context", null)
            val dataClient = Wearable.getDataClient(context)
            val request = PutDataMapRequest.create(PATH_SUBSCRIPTIONS).apply {
                dataMap.putString(KEY_ITEMS, json)
                dataMap.putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(request)
                .addOnSuccessListener {
                    Log.d(TAG, "Subscriptions synced to Data Layer")
                    promise.resolve(null)
                }
                .addOnFailureListener { e ->
                    promise.reject("ERR", e.message ?: "putDataItem failed", e)
                }
        }

        AsyncFunction("syncWatchEpisodes") { json: String, promise: Promise ->
            val context = appContext.reactContext
                ?: return@AsyncFunction promise.reject("ERR", "No context", null)
            val dataClient = Wearable.getDataClient(context)
            val request = PutDataMapRequest.create(PATH_WATCH_EPISODES).apply {
                dataMap.putString(KEY_ITEMS, json)
                dataMap.putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(request)
                .addOnSuccessListener {
                    Log.d(TAG, "Watch episodes synced to Data Layer")
                    promise.resolve(null)
                }
                .addOnFailureListener { e ->
                    promise.reject("ERR", e.message ?: "putDataItem failed", e)
                }
        }

        AsyncFunction("syncSettings") { json: String, promise: Promise ->
            val context = appContext.reactContext
                ?: return@AsyncFunction promise.reject("ERR", "No context", null)
            val dataClient = Wearable.getDataClient(context)
            val request = PutDataMapRequest.create(PATH_SETTINGS).apply {
                dataMap.putString(KEY_ITEMS, json)
                dataMap.putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(request)
                .addOnSuccessListener {
                    Log.d(TAG, "Settings synced to Data Layer")
                    promise.resolve(null)
                }
                .addOnFailureListener { e ->
                    promise.reject("ERR", e.message ?: "putDataItem failed", e)
                }
        }

        AsyncFunction("syncPlaybackProgress") { json: String, promise: Promise ->
            val context = appContext.reactContext
                ?: return@AsyncFunction promise.reject("ERR", "No context", null)
            val dataClient = Wearable.getDataClient(context)
            val request = PutDataMapRequest.create(PATH_PLAYBACK_PROGRESS_PHONE).apply {
                dataMap.putString(KEY_ITEMS, json)
                dataMap.putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(request)
                .addOnSuccessListener {
                    Log.d(TAG, "Playback progress synced to Data Layer")
                    promise.resolve(null)
                }
                .addOnFailureListener { e ->
                    promise.reject("ERR", e.message ?: "putDataItem failed", e)
                }
        }

        AsyncFunction("requestWatchPlaybackProgress") { promise: Promise ->
            readReplicatedPlaybackProgress(promise)
        }

        AsyncFunction("requestWatchEvents") { promise: Promise ->
            readReplicatedWatchEvents(promise)
        }

        AsyncFunction("sendForceDownload") { promise: Promise ->
            val context = appContext.reactContext
                ?: return@AsyncFunction promise.reject("ERR", "No context", null)
            val nodeClient = Wearable.getNodeClient(context)
            val messageClient = Wearable.getMessageClient(context)
            nodeClient.connectedNodes
                .addOnSuccessListener { nodes: MutableList<Node> ->
                    if (nodes.isEmpty()) {
                        promise.resolve(null)
                        return@addOnSuccessListener
                    }
                    var pending = nodes.size
                    for (node in nodes) {
                        messageClient.sendMessage(node.id, PATH_REQUEST_SYNC, ByteArray(0))
                            .addOnSuccessListener {
                                Log.d(TAG, "Sent force-download message to ${node.displayName}")
                                if (--pending == 0) promise.resolve(null)
                            }
                            .addOnFailureListener { e ->
                                Log.e(TAG, "Failed to send message to ${node.displayName}", e)
                                if (--pending == 0) promise.resolve(null)
                            }
                    }
                }
                .addOnFailureListener { e ->
                    promise.reject("ERR", e.message ?: "getConnectedNodes failed", e)
                }
        }

        AsyncFunction("getConnectedNodes") { promise: Promise ->
            val context = appContext.reactContext
                ?: return@AsyncFunction promise.reject("ERR", "No context", null)
            val nodeClient = Wearable.getNodeClient(context)
            nodeClient.connectedNodes
                .addOnSuccessListener { nodes: MutableList<Node> ->
                    val result = nodes.map { node ->
                        mapOf("id" to node.id, "displayName" to node.displayName)
                    }
                    promise.resolve(result)
                }
                .addOnFailureListener { e ->
                    promise.reject("ERR", e.message ?: "getConnectedNodes failed", e)
                }
        }

        AsyncFunction("retryWatchEpisode") { guid: String, promise: Promise ->
            val context = appContext.reactContext
                ?: return@AsyncFunction promise.reject("ERR", "No context", null)
            if (guid.isBlank()) return@AsyncFunction promise.resolve(null)
            val nodeClient = Wearable.getNodeClient(context)
            val msgClient = Wearable.getMessageClient(context)
            val payload = guid.toByteArray()
            nodeClient.connectedNodes
                .addOnSuccessListener { nodes: MutableList<Node> ->
                    if (nodes.isEmpty()) {
                        promise.resolve(null)
                        return@addOnSuccessListener
                    }
                    var pending = nodes.size
                    for (node in nodes) {
                        msgClient.sendMessage(node.id, PATH_RETRY_WATCH_EPISODE, payload)
                            .addOnSuccessListener {
                                Log.d(TAG, "Asked ${node.displayName} to retry $guid")
                                if (--pending == 0) promise.resolve(null)
                            }
                            .addOnFailureListener { e ->
                                Log.e(TAG, "Failed to ask ${node.displayName} to retry", e)
                                if (--pending == 0) promise.resolve(null)
                            }
                    }
                }
                .addOnFailureListener { e ->
                    promise.reject("ERR", e.message ?: "getConnectedNodes failed", e)
                }
        }

        AsyncFunction("requestWatchDownloadStatus") { promise: Promise ->
            val context = appContext.reactContext
                ?: return@AsyncFunction promise.reject("ERR", "No context", null)
            val nodeClient = Wearable.getNodeClient(context)
            val msgClient = Wearable.getMessageClient(context)
            nodeClient.connectedNodes
                .addOnSuccessListener { nodes: MutableList<Node> ->
                    if (nodes.isEmpty()) {
                        promise.resolve(null)
                        return@addOnSuccessListener
                    }
                    var pending = nodes.size
                    for (node in nodes) {
                        msgClient.sendMessage(node.id, PATH_REQUEST_DOWNLOAD_STATUS, ByteArray(0))
                            .addOnSuccessListener {
                                Log.d(TAG, "Requested download status from ${node.displayName}")
                                if (--pending == 0) promise.resolve(null)
                            }
                            .addOnFailureListener { e ->
                                Log.e(TAG, "Failed to request status from ${node.displayName}", e)
                                if (--pending == 0) promise.resolve(null)
                            }
                    }
                }
                .addOnFailureListener { e ->
                    promise.reject("ERR", e.message ?: "getConnectedNodes failed", e)
                }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (messageEvent.path) {
            PATH_WATCH_DOWNLOAD_STATUS -> {
                val json = String(messageEvent.data)
                val statuses = parseStatusJson(json)
                Log.d(TAG, "Watch download status received: ${statuses.size} episodes")
                sendEvent("onWatchDownloadStatus", mapOf("statuses" to statuses))
            }
            PATH_REMOVE_WATCH_EPISODE -> {
                val guid = String(messageEvent.data)
                if (guid.isBlank()) return
                Log.d(TAG, "Watch asked to remove episode $guid")
                sendEvent("onWatchEpisodeRemoved", mapOf("guid" to guid))
            }
        }
    }

    override fun onDataChanged(events: DataEventBuffer) {
        for (event in events) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            // Only the watch's paths. The phone writes the others, and Data Layer
            // delivers a node its own writes back.
            when (event.dataItem.uri.path) {
                PATH_PLAYBACK_PROGRESS_WATCH -> {
                    val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                    emitPlaybackProgress(dataMap.getString(KEY_ITEMS), "live change")
                }
                PATH_WATCH_EVENTS -> {
                    val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                    emitWatchEvents(dataMap.getString(KEY_ITEMS))
                }
            }
        }
    }

    /**
     * Read the watch's event log as it stands right now. Called from JS after it
     * subscribes, for the reason given on [readReplicatedPlaybackProgress]: the events
     * that matter are usually recorded while this app is closed.
     */
    private fun readReplicatedWatchEvents(promise: Promise) {
        val context = appContext.reactContext
            ?: return promise.reject("ERR", "No context", null)
        Wearable.getDataClient(context).dataItems
            .addOnSuccessListener { items ->
                for (item in items) {
                    if (item.uri.path != PATH_WATCH_EVENTS) continue
                    emitWatchEvents(DataMapItem.fromDataItem(item).dataMap.getString(KEY_ITEMS))
                }
                items.release()
                promise.resolve(null)
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Failed to read replicated watch events", e)
                promise.reject("ERR", e.message ?: "getDataItems failed", e)
            }
    }

    /**
     * The JSON goes to JS as it is. JS validates it, so a newer watch can add a field or
     * an event name without a change here.
     */
    private fun emitWatchEvents(json: String?) {
        if (json.isNullOrEmpty()) return
        sendEvent("onWatchEvents", mapOf("json" to json))
    }

    /**
     * Read the watch's progress item as it stands right now.
     *
     * The listener only covers changes that happen while this app is running, and the
     * usual sequence is the opposite: the watch records a position while the phone app is
     * closed, and the DataItem is already sitting replicated when it next opens.
     *
     * Called explicitly from JS rather than from `OnStartObserving`. That hook fires when
     * the *first* listener for any of this module's events is added, which is not
     * necessarily the progress one — the read would then race the subscription it is meant
     * to feed.
     */
    private fun readReplicatedPlaybackProgress(promise: Promise) {
        val context = appContext.reactContext
            ?: return promise.reject("ERR", "No context", null)
        Wearable.getDataClient(context).dataItems
            .addOnSuccessListener { items ->
                for (item in items) {
                    if (item.uri.path != PATH_PLAYBACK_PROGRESS_WATCH) continue
                    val dataMap = DataMapItem.fromDataItem(item).dataMap
                    emitPlaybackProgress(dataMap.getString(KEY_ITEMS), "replicated item")
                }
                items.release()
                promise.resolve(null)
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Failed to read replicated playback progress", e)
                promise.reject("ERR", e.message ?: "getDataItems failed", e)
            }
    }

    private fun emitPlaybackProgress(json: String?, source: String) {
        if (json == null) return
        val entries = parseProgressJson(json)
        if (entries.isEmpty()) return
        Log.d(TAG, "Watch playback progress ($source): ${entries.size} episodes")
        sendEvent("onWatchPlaybackProgress", mapOf("entries" to entries))
    }

    private fun parseProgressJson(json: String): List<Map<String, Any>> {
        val array = org.json.JSONArray(json)
        val result = mutableListOf<Map<String, Any>>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val guid = obj.optString("guid", "")
            if (guid.isEmpty()) continue
            result.add(mapOf(
                "guid" to guid,
                "positionMs" to obj.optLong("positionMs", 0L),
                "durationMs" to obj.optLong("durationMs", 0L),
                "updatedAt" to obj.optLong("updatedAt", 0L),
            ))
        }
        return result
    }

    private fun parseStatusJson(json: String): List<Map<String, Any>> {
        val array = org.json.JSONArray(json)
        val result = mutableListOf<Map<String, Any>>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            result.add(mapOf(
                "guid" to obj.optString("guid", ""),
                "status" to obj.optString("status", "pending"),
                "progress" to obj.optInt("progress", 0),
                // Measured on-watch file size. 0 from an older watch build, or from an
                // episode that has not finished downloading, both meaning "unknown".
                // Long, not Int: a long episode exceeds 2 GB far less often than an Int
                // overflows, but there is no reason to risk it.
                "sizeBytes" to obj.optLong("sizeBytes", 0L),
            ))
        }
        return result
    }

    companion object {
        private const val TAG = "WearDataLayer"
        // Mirrored by hand from packages/shared/src/datalayer.ts and
        // apps/watch/.../DataLayerContract.kt. Change all three together.
        private const val PATH_SUBSCRIPTIONS = "/podcatch/subscriptions"
        private const val PATH_WATCH_EPISODES = "/podcatch/watch-episodes"
        private const val PATH_SETTINGS = "/podcatch/settings"
        private const val PATH_REQUEST_SYNC = "/podcatch/request-sync"
        private const val PATH_REQUEST_DOWNLOAD_STATUS = "/podcatch/request-download-status"
        private const val PATH_WATCH_DOWNLOAD_STATUS = "/podcatch/watch-download-status"
        private const val PATH_REMOVE_WATCH_EPISODE = "/podcatch/remove-watch-episode"
        private const val PATH_RETRY_WATCH_EPISODE = "/podcatch/retry-watch-episode"
        private const val PATH_PLAYBACK_PROGRESS_PHONE = "/podcatch/playback-progress/phone"
        private const val PATH_PLAYBACK_PROGRESS_WATCH = "/podcatch/playback-progress/watch"
        private const val PATH_WATCH_EVENTS = "/podcatch/watch-events"
        private const val KEY_ITEMS = "items"
        private const val KEY_UPDATED_AT = "updatedAt"
    }
}
