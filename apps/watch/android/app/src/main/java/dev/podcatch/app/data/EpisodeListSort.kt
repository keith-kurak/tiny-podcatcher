package dev.podcatch.app.data

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The order of the episode list below the Up Next group. */
enum class EpisodeSort(val storedName: String, val label: String) {
    /** The order the phone sent, which is the order the episodes were added. */
    ADDED("added", "Download order"),

    /** Newest publish date first. */
    LATEST_FIRST("latestFirst", "Latest episode first"),
}

/**
 * How the episode list is sorted.
 *
 * **Watch-only**, as [UpNextQueue] is. Nothing crosses the Data Layer and the phone has no
 * notion of it. It changes only what this watch displays: the stored list, the download
 * order, and the Up Next queue are not touched. See docs/watch-sync.md.
 */
object EpisodeListSort {
    private const val PREFS_NAME = "episode-list"
    private const val KEY_SORT = "sort"

    private var prefs: SharedPreferences? = null

    private val _sort = MutableStateFlow(EpisodeSort.ADDED)
    val sort: StateFlow<EpisodeSort> = _sort.asStateFlow()

    @Synchronized
    fun load(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        val stored = p.getString(KEY_SORT, null)
        // An unknown name is a value a newer build wrote. Fall back to the default.
        _sort.value = EpisodeSort.entries.firstOrNull { it.storedName == stored } ?: EpisodeSort.ADDED
    }

    fun set(sort: EpisodeSort) {
        if (_sort.value == sort) return
        _sort.value = sort
        prefs?.edit()?.putString(KEY_SORT, sort.storedName)?.apply()
    }

    /**
     * [episodes] in the given order. The sort is stable, so episodes with the same date,
     * and episodes with no usable date, keep the order the phone sent.
     */
    fun apply(episodes: List<WatchEpisode>, sort: EpisodeSort): List<WatchEpisode> =
        when (sort) {
            EpisodeSort.ADDED -> episodes
            // An episode with no usable date goes last. Its age is unknown, and the top of
            // this list is a claim that an episode is new.
            EpisodeSort.LATEST_FIRST ->
                episodes.sortedByDescending { parsePubDate(it.pubDate) ?: Long.MIN_VALUE }
        }

    /**
     * Publish time in epoch milliseconds, or null.
     *
     * The phone sends the feed's own text. RSS uses RFC 822 dates and Atom uses ISO 8601,
     * and feeds are loose with both, so each parser is tried in turn.
     */
    fun parsePubDate(text: String): Long? {
        val value = text.trim()
        if (value.isEmpty()) return null
        runCatching {
            return ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant().toEpochMilli()
        }
        runCatching { return OffsetDateTime.parse(value).toInstant().toEpochMilli() }
        runCatching { return Instant.parse(value).toEpochMilli() }
        // Zone names such as "EST" and "PDT", which the RFC 1123 formatter rejects.
        for (pattern in LENIENT_PATTERNS) {
            runCatching {
                val parsed = SimpleDateFormat(pattern, Locale.US).parse(value)
                if (parsed != null) return parsed.time
            }
        }
        return null
    }

    private val LENIENT_PATTERNS = listOf(
        "EEE, d MMM yyyy HH:mm:ss zzz",
        "EEE, d MMM yyyy HH:mm zzz",
        "d MMM yyyy HH:mm:ss zzz",
    )
}
