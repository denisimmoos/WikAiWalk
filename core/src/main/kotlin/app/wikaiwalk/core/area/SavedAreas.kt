package app.wikaiwalk.core.area

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.places.isSame
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.wiki.Article
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the user wants besides the map, the articles and the pictures. */
@Serializable
data class AreaWishes(val stories: Boolean = false, val hours: Boolean = false, val mobileData: Boolean = false)

@Serializable
enum class AreaState {
    /** It is being loaded, or waits until it can go on. */
    Loading,

    /** By the user. What is there stays and can be used. */
    Stopped,

    /** The phone has no more room. What is there stays and can be used. */
    Full,
    Saved,

    /** Known from a backup. Nothing of it is on this phone until the user wants it. */
    Listed,
}

/** All that a backup knows of an area. The rest can be loaded again. */
@Serializable
data class AreaPlan(val name: String, val bounds: Bounds, val wishes: AreaWishes = AreaWishes())

@Serializable
data class SavedArea(
    val id: String,
    val name: String,
    val bounds: Bounds,
    val wishes: AreaWishes = AreaWishes(),
    /** When it was saved or updated the last time. */
    val startedAtMillis: Long,
    /** Null until it is complete for the first time. */
    val savedAtMillis: Long? = null,
    val state: AreaState = AreaState.Loading,
    /** Places. */
    val done: Int = 0,
    val total: Int = 0,
    /** Places that could not be loaded. */
    val missing: Int = 0,
    val bytes: Long = 0,
    val hasMap: Boolean = false,
    /** The user has chosen another map, which must not be loaded in advance. */
    val isMapWanted: Boolean = true,
    /** The keys of the articles that get a story. Which ones have it already is known by the stories themselves. */
    val stories: Set<String> = emptySet(),
    /** Why there are not all stories. */
    val storyProblem: AiProblem? = null,
    val hoursProblem: AiProblem? = null,
    /** The languages that could not be loaded for the translator. */
    val untranslated: List<String> = emptyList(),
    /** The rest is there already, and only stories for another profile are written. */
    val storiesOnly: Boolean = false,
    /** It was there already. Then no story is written, unless [isRewrite]. */
    val isRefresh: Boolean = false,
    /** The user wants all stories anew. */
    val isRewrite: Boolean = false,
    /** Those that are done. Nobody pays for them again when it goes on after a break, or after a [storyProblem]. */
    val rewritten: Set<String> = emptySet(),
    /** The settings for which the user doesn't want other stories, see [app.wikaiwalk.core.ai.AiStories.style]. */
    val declinedStyle: Int? = null,
    /** The one of the user, for which the articles were chosen. */
    val language: String = "",
    /** The one of the names on the map, for which the letters were loaded. */
    val mapLanguage: String = "",
    /** When the user was there the last time. */
    val visitedAtMillis: Long = 0,
    /** Since when the user can know that it will be deleted soon. */
    val warnedAtMillis: Long? = null,
    /** The user has seen it. */
    val isWarningRead: Boolean = false,
) {
    val deletedAtMillis: Long get() = maxOf(startedAtMillis, savedAtMillis ?: 0) + SavedAreas.KEPT_MILLIS

    /** Everything that the user wanted is there. */
    val isReady: Boolean get() = state == AreaState.Saved && missing == 0 && (hasMap || !isMapWanted) && untranslated.isEmpty() &&
        (storyProblem == null || !wishes.stories) && (hoursProblem == null || !wishes.hours)
}

/** What is known of the places of an area. */
@Serializable
data class AreaContent(
    val articles: List<Article> = emptyList(),
    val foundAtMillis: Long = 0,
    /** The keys of the articles that are there from the first word to the last. */
    val ready: Set<String> = emptySet(),
    val sights: List<Sight> = emptyList(),
    val sightsAtMillis: Long = 0,
)

/**
 * The areas that the user has saved for a walk without internet, each in its own folder of [root]. The files of an area
 * go when the user deletes it, and by themselves [KEPT_MILLIS] after it was saved or updated, but never without a
 * warning, without internet or while the user is there. Stars, photos and everything else that the user has made are
 * not in here.
 */
class SavedAreas(private val root: File, private val clock: WallClock) {
    private val contents = ConcurrentHashMap<String, AreaContent>()
    private val mutableAll = MutableStateFlow(load())
    private var oldStories: Set<String>? = null

    /** The newest first. */
    val all: StateFlow<List<SavedArea>> = mutableAll

    fun find(id: String): SavedArea? = all.value.firstOrNull { it.id == id }

    internal fun folder(id: String) = AreaFolder(File(root, id))

    /** Throws [NoRoomException] when not even this fits. */
    @Synchronized
    fun add(name: String, bounds: Bounds, wishes: AreaWishes, isMapWanted: Boolean = true): SavedArea {
        val now = clock.epochMillis()
        val taken = all.value.map { it.id }
        val id = generateSequence(now) { it + 1 }.map { "area-$it" }.first { it !in taken }
        return SavedArea(id, name, bounds, wishes, startedAtMillis = now, isMapWanted = isMapWanted).also {
            write(it)
            mutableAll.value = listOf(it) + all.value
        }
    }

    /** Nothing happens when it was deleted in the meantime. On a full phone, the change only counts until the app ends. */
    @Synchronized
    fun change(id: String, how: SavedArea.() -> SavedArea) {
        val old = find(id) ?: return
        val new = old.how()
        mutableAll.value = all.value.map { if (it.id == id) new else it }
        // Counting on is not worth a file for every place.
        if (new.copy(done = old.done) == old && new.done % WRITE_EVERY != 0) return
        try {
            write(new)
        } catch (_: NoRoomException) {
            return
        }
    }

    /** Loads everything once more. What is there can be used until then. [isMapWanted] is true when the user has chosen a map that may be saved. */
    fun update(id: String, isMapWanted: Boolean = false) = change(id) { again(isMapWanted) }

    /** One that is only known from a backup. The wish for stories in it is old, and they cost money, so the user is asked again. */
    fun loadListed(id: String, withStories: Boolean, isMapWanted: Boolean = false) = change(id) { again(isMapWanted).copy(wishes = wishes.copy(stories = withStories)) }

    private fun SavedArea.again(isMapWanted: Boolean) = copy(
        startedAtMillis = clock.epochMillis(), state = AreaState.Loading, done = 0, storiesOnly = false, isRefresh = false, isRewrite = false,
        rewritten = emptySet(), warnedAtMillis = null, isWarningRead = false, isMapWanted = isMapWanted || this.isMapWanted,
    )

    /** From the saved articles, for example for another profile. The other data doesn't get younger by it. */
    fun writeStories(id: String) = change(id) { copy(state = AreaState.Loading, wishes = wishes.copy(stories = true), storiesOnly = savedAtMillis != null) }

    /** After a stop. What is there already is not loaded again. */
    fun goOn(id: String) = change(id) { copy(state = AreaState.Loading) }

    @Synchronized
    fun delete(id: String) {
        // They are tiny, and the user has paid for them.
        find(id)?.stories?.ifEmpty { null }?.let { keepStories(it) }
        contents.remove(id)
        mutableAll.value = all.value.filter { it.id != id }
        val folder = File(root, id)
        // Without its description, the rest is deleted at the next start if the app ends right now.
        File(folder, AREA).delete()
        folder.deleteRecursively()
    }

    /** Whoever is there needs it, also when it is old. True for the first time in half a day. */
    fun onVisit(latitude: Double, longitude: Double): Boolean {
        val now = clock.epochMillis()
        val new = at(latitude, longitude).filter { now - it.visitedAtMillis > DAY_MILLIS / 2 }
        for (area in new) change(area.id) { copy(visitedAtMillis = now) }
        return new.isNotEmpty()
    }

    private fun isVisited(area: SavedArea) = clock.epochMillis() - area.visitedAtMillis <= VISIT_DAYS * DAY_MILLIS

    fun isOld(area: SavedArea) = area.deletedAtMillis <= clock.epochMillis()

    /** The old ones where the user is now. They are loaded again as soon as that is possible. */
    val due: List<SavedArea> get() = all.value.filter { it.state == AreaState.Saved && isOld(it) && isVisited(it) }

    /** Like [update], but without new stories, or with all of them anew. */
    fun refresh(id: String, isRewrite: Boolean = false, isMapWanted: Boolean = false) = change(id) {
        // In one step, because the work may begin at any time, and without isRefresh it would pay for stories.
        again(isMapWanted).copy(isRefresh = true, isRewrite = isRewrite, rewritten = if (isRewrite && storyProblem != null) rewritten else emptySet(), wishes = wishes.copy(stories = wishes.stories || isRewrite))
    }

    /** The complete ones that were loaded for another language of the user, or of the names on the map. */
    fun foreign(settings: Settings): List<SavedArea> = all.value.filter { area ->
        area.state == AreaState.Saved && area.language.isNotEmpty() && (area.language != settings.language ||
            area.hasMap && area.mapLanguage.isNotEmpty() && settings.mapLanguage != null && area.mapLanguage != settings.mapLanguage)
    }

    /** The articles and the letters on the map for another language of the user. The rest stays, and nothing gets younger. */
    fun changeLanguage(id: String) = change(id) { copy(state = AreaState.Loading, done = 0, storiesOnly = false, isRefresh = true, isRewrite = false) }

    /** Those that will be deleted within [WARNING_DAYS], for which nobody has said so yet. From now on, the start page does. */
    fun warn(): List<SavedArea> {
        val now = clock.epochMillis()
        val old = all.value.filter { it.state != AreaState.Listed && it.warnedAtMillis == null && it.deletedAtMillis - now <= WARNING_DAYS * DAY_MILLIS }
        for (area in old) change(area.id) { copy(warnedAtMillis = now) }
        return old
    }

    /** Deletes what is too old, and what was left when the app ended while it was deleting. */
    fun clean(isConnected: Boolean) {
        val now = clock.epochMillis()
        // Without internet, nobody could load it again.
        if (isConnected) all.value.filter { area ->
            area.state != AreaState.Listed && isOld(area) && !isVisited(area) &&
                area.warnedAtMillis?.let { now - it >= DAY_MILLIS } == true
        }.forEach { delete(it.id) }
        val known = all.value.map { it.id }.toSet()
        synchronized(this) { root.listFiles().orEmpty().filter { it.isDirectory && it.name !in known && !File(it, AREA).exists() }.forEach { it.deleteRecursively() } }
    }

    fun content(id: String): AreaContent = contents.getOrPut(id) {
        try {
            folder(id).readText(CONTENT)?.let { tolerantJson.decodeFromString<AreaContent>(it) }
        } catch (_: IllegalArgumentException) {
            null
        } ?: AreaContent()
    }

    internal fun setContent(id: String, content: AreaContent, isWritten: Boolean = true) {
        if (find(id) == null) return
        contents[id] = content
        if (isWritten) folder(id).writeText(CONTENT, Json.encodeToString(content))
    }

    private fun at(latitude: Double, longitude: Double) = all.value.filter { it.bounds.contains(latitude, longitude) }

    /** The newest area around a point. */
    fun areaAt(latitude: Double, longitude: Double): SavedArea? = at(latitude, longitude).firstOrNull()

    fun hasMapAt(latitude: Double, longitude: Double): Boolean = at(latitude, longitude).any { it.hasMap }

    /** The articles within [radius] of a point in a saved area, or null when none is saved there. */
    fun articlesAt(latitude: Double, longitude: Double, radius: Double): List<Article>? = at(latitude, longitude).map { content(it.id) }
        // One that waits for its turn, or is only known from a backup, has nothing to show yet.
        .filter { it.foundAtMillis > 0 }.ifEmpty { null }
        ?.flatMap { it.articles }?.distinctBy { it.wikidataId ?: it.key }?.filter { it.distanceFrom(latitude, longitude) < radius }

    /** Like [articlesAt]. Null also when the user didn't want them, or when they didn't come. */
    fun sightsAt(latitude: Double, longitude: Double, radius: Double): List<Sight>? = at(latitude, longitude).filter { it.wishes.hours }.map { content(it.id) }
        .filter { it.sightsAtMillis > 0 || it.sights.isNotEmpty() }.ifEmpty { null }
        ?.flatMap { it.sights }?.distinctBy { it.id }?.filter { distanceMeters(it.latitude, it.longitude, latitude, longitude) < radius }

    /** The same place on the map of Geoapify, if its hours are known. */
    fun sightOf(article: Article): Sight? = sightsAt(article.latitude, article.longitude, SAME_PLACE_METERS)
        ?.firstOrNull { it.openingHours != null && isSame(article, it) }

    /** The keys of all articles that can be read without internet. */
    val ready: Set<String> get() = all.value.flatMapTo(mutableSetOf()) { content(it.id).ready }

    /** The keys of all stories that belong to an area, or to one that is deleted. */
    val stories: Set<String> get() = all.value.flatMapTo(oldStories().toMutableSet()) { it.stories }

    @Synchronized
    private fun oldStories(): Set<String> = oldStories ?: try {
        AreaFolder(root).readText(STORIES)?.let { tolerantJson.decodeFromString<Set<String>>(it) }
    } catch (_: IllegalArgumentException) {
        null
    }.orEmpty().also { oldStories = it }

    private fun keepStories(keys: Set<String>) {
        val all = oldStories() + keys
        oldStories = all
        try {
            AreaFolder(root).writeText(STORIES, Json.encodeToString(all))
        } catch (_: NoRoomException) {
            return
        }
    }

    /** How much the phone can still take. */
    val freeBytes: Long get() = generateSequence(root) { it.parentFile }.first { it.exists() }.usableSpace

    /** For a backup. */
    val plans: List<AreaPlan> get() = all.value.map { AreaPlan(it.name, it.bounds, it.wishes) }

    /** From a backup. The user loads them again with a tap. */
    @Synchronized
    fun takeOver(plans: List<AreaPlan>) {
        val new = plans.filter { plan -> plan.bounds.isSmallEnough && all.value.none { it.bounds == plan.bounds } }
        try {
            for (plan in new.asReversed()) change(add(plan.name, plan.bounds, plan.wishes).id) { copy(state = AreaState.Listed) }
        } catch (_: NoRoomException) {
            return
        }
    }

    /** What the web has answered for this address, or null. The newest area counts. */
    fun answer(url: String): ByteArray? = all.value.firstNotNullOfOrNull { folder(it.id).read(url) }

    /** Like [answer], for a part of the map. Empty when there is nothing to draw. */
    fun mapPart(url: String): ByteArray? = answer(url)
        // The map leaves out every name of a tile when the letters of a single one are missing.
        ?: ByteArray(0).takeIf { MapParts.isLetters(url) && all.value.any { it.hasMap } }

    private fun load(): List<SavedArea> = root.listFiles().orEmpty().mapNotNull { folder ->
        try {
            AreaFolder(folder).readText(AREA)?.let { tolerantJson.decodeFromString<SavedArea>(it) }?.takeIf { it.id == folder.name }
        } catch (_: IllegalArgumentException) {
            // Nobody could see or delete it any more. Without its description, [clean] deletes the rest.
            null.also { File(folder, AREA).delete() }
        }
    }.sortedByDescending { it.startedAtMillis }

    private fun write(area: SavedArea) = folder(area.id).writeText(AREA, Json.encodeToString(area))

    companion object {
        private const val DAY_MILLIS = 24 * 3_600_000L
        const val KEPT_DAYS = 30

        /** Denis wants old data to go by itself. */
        const val KEPT_MILLIS = KEPT_DAYS * DAY_MILLIS
        const val WARNING_DAYS = 3
        private const val VISIT_DAYS = 2
        internal const val WRITE_EVERY = 10
        private const val STORIES = "stories.json"
        private const val AREA = "area.json"
        private const val CONTENT = "places.json"
        private const val SAME_PLACE_METERS = 500.0
    }
}
