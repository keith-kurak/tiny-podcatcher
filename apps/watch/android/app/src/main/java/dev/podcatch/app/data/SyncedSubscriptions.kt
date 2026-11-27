package dev.podcatch.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/**
 * The phone's subscriptions, in the order of the phone's Subscriptions tab.
 *
 * The watch uses only the order of the podcast ids, for the "Manual (from phone)" list
 * sort. Persisted, so the sort is right before the Data Layer answers at startup. See
 * docs/watch-sync.md.
 */
object SyncedSubscriptions {
    private const val PREFS_NAME = "subscriptions"
    private const val KEY_ITEMS = "items"

    private var prefs: SharedPreferences? = null

    private val _titles = MutableStateFlow<List<String>>(emptyList())
    val titles: StateFlow<List<String>> = _titles.asStateFlow()

    /** Podcast ids in the phone's order. Empty when the phone has sent none. */
    private val _podcastOrder = MutableStateFlow<List<String>>(emptyList())
    val podcastOrder: StateFlow<List<String>> = _podcastOrder.asStateFlow()

    @Synchronized
    fun load(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        parse(p.getString(KEY_ITEMS, null))
    }

    fun update(json: String?) {
        if (json == null) return
        if (parse(json)) prefs?.edit()?.putString(KEY_ITEMS, json)?.apply()
    }

    /** False when [json] is not a JSON array. The current values are then kept. */
    private fun parse(json: String?): Boolean {
        if (json == null) return false
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return false
        val titles = mutableListOf<String>()
        val ids = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            // Accept either an object with a "title" field or a plain string
            val title = obj?.optString("title") ?: array.optString(i)
            if (title.isNotBlank()) titles.add(title)
            val id = obj?.optString("id").orEmpty()
            if (id.isNotBlank()) ids.add(id)
        }
        _titles.value = titles
        _podcastOrder.value = ids
        return true
    }
}
