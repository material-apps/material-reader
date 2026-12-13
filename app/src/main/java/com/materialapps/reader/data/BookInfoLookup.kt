package com.materialapps.reader.data

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A single search-result candidate from Open Library search. */
data class OlCandidate(
    val workKey: String,
    val title: String,
    val author: String?,
    val year: Int?,
    val coverUrl: String?,
    val isbn: String?,
    val editionCount: Int?
)

/** Edition-level details as returned by `/isbn/<isbn>.json`. */
data class OlEdition(
    val key: String?,
    val isbn13: String?,
    val isbn10: String?,
    val title: String?,
    val publisher: String?,
    val publishDate: String?,
    val pages: Int?
)

/**
 * Merged work + edition details for display/caching. Field names align with
 * [BookInfoCache]: workKey/title/author/description/subjects/
 * firstPublishYear/ratingAvg/ratingsCount/coverUrl map across, and [edition]
 * carries the edition key, ISBNs, publisher, publish date and page count.
 */
data class OlDetails(
    val workKey: String?,
    val title: String?,
    val author: String?,
    val description: String?,
    val subjects: List<String>,
    val firstPublishYear: Int?,
    val ratingAvg: Float?,
    val ratingsCount: Int?,
    val coverUrl: String?,
    val edition: OlEdition?
)

/** Author record from Open Library author search / author detail endpoints. */
data class OlAuthor(
    val key: String,
    val name: String,
    val bio: String?,
    val birthDate: String?,
    val deathDate: String?,
    val photoUrl: String?
)

/**
 * Network failure from [BookInfoLookup]. [httpCode] is the HTTP status when
 * the server responded (429 is surfaced as message `rate_limited`), or null
 * for connect/read failures (message `network`).
 */
class BookInfoNetworkException(message: String, val httpCode: Int? = null) : IOException(message)

/**
 * Manual, user-initiated Open Library lookups for the Book Info screen.
 *
 * Privacy/fair-use notes: every function here is only ever called in
 * response to an explicit user tap (after the consent prompt in
 * [BookInfoConsent]); nothing is sent automatically on import or in the
 * background. A lookup sends only the book's ISBN, or its title/author
 * query, to openlibrary.org — no accounts, keys, tracking or identifiers.
 * Results are cached locally by the caller/UI. Requests are throttled to
 * at most one per second out of politeness to the Open Library API.
 *
 * All functions perform blocking IO and must be called from
 * `Dispatchers.IO` only. Single-flight (one lookup at a time, cancelling
 * superseded ones) is the caller's/UI's job; this object only serializes
 * request starts via the throttle.
 *
 * Author names: work records link authors by key and resolving names would
 * need extra fetches per author, so author is taken from the `by_statement`
 * byline when present and is otherwise null (the UI falls back to the
 * author already embedded in the book).
 */
object BookInfoLookup {

    private const val USER_AGENT =
        "MaterialReader/1.0 (Android; github.com/material-apps/material-reader)"
    private const val BASE_URL = "https://openlibrary.org"
    private const val COVER_BASE_URL = "https://covers.openlibrary.org/b/id"

    private val throttleLock = Any()
    private var lastRequestAtMs = 0L

    /** Enforces >=1000ms between request starts. Called at the start of every GET. */
    private fun throttle() {
        synchronized(throttleLock) {
            val now = System.currentTimeMillis()
            val wait = 1000 - (now - lastRequestAtMs)
            if (lastRequestAtMs > 0 && wait > 0) Thread.sleep(wait)
            lastRequestAtMs = System.currentTimeMillis()
        }
    }

    /**
     * Looks up an edition by ISBN (`<isbn>.json`), then merges in its work
     * (description, subjects, first publish year, ratings) when the edition
     * links to one. Work fields win for description/subjects/firstPublishYear
     * and author; edition fields win for publisher/date/pages/ISBN; the cover
     * is edition-first, falling back to the work cover. Returns null when the
     * ISBN is unknown (404) or the response cannot be parsed.
     */
    fun searchByIsbn(isbn: String): OlDetails? {
        val normalized = isbn.filter { it.isDigit() }
        if (normalized.isBlank()) return null
        val text = try {
            getText("$BASE_URL/isbn/$normalized.json")
        } catch (e: BookInfoNetworkException) {
            if (e.httpCode == 404) return null
            throw e
        }
        val editionObj = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return null
        }
        val edition = parseEdition(editionObj)
        val workKey = editionObj.optJSONArray("works")
            ?.firstStringFieldOrNull("key")
        val work = workKey?.let { fetchWorkDetails(it) }
            ?: return OlDetails(
                workKey = null,
                title = edition.title,
                author = editionObj.optStringOrNull("by_statement"),
                description = null,
                subjects = emptyList(),
                firstPublishYear = null,
                ratingAvg = null,
                ratingsCount = null,
                coverUrl = coverUrlFrom(editionObj),
                edition = edition
            )
        return OlDetails(
            workKey = work.workKey ?: workKey,
            title = edition.title ?: work.title,
            author = work.author ?: editionObj.optStringOrNull("by_statement"),
            description = work.description,
            subjects = work.subjects,
            firstPublishYear = work.firstPublishYear,
            ratingAvg = work.ratingAvg,
            ratingsCount = work.ratingsCount,
            coverUrl = coverUrlFrom(editionObj) ?: work.coverUrl,
            edition = edition
        )
    }

    /**
     * Searches works by title (and author when given) via `/search.json`
     * (limit 10). Documents missing a key or title are skipped.
     */
    fun searchByTitleAuthor(title: String, author: String?): List<OlCandidate> {
        if (title.isBlank() && author.isNullOrBlank()) return emptyList()
        val query = StringBuilder()
        if (title.isNotBlank()) {
            query.append("title=").append(URLEncoder.encode(title, "UTF-8"))
        }
        if (!author.isNullOrBlank()) {
            if (query.isNotEmpty()) query.append("&")
            query.append("author=").append(URLEncoder.encode(author, "UTF-8"))
        }
        query.append("&limit=10")
        query.append("&fields=key,title,author_name,first_publish_year,cover_i,isbn,edition_count")
        val text = getText("$BASE_URL/search.json?$query")
        return parseSearchCandidates(text)
    }

    /**
     * Free-text search via `/search.json?q=...` (limit 20). [sort] is passed
     * through when non-blank; omitting it sorts by relevance (the API
     * default). Verified sort values (Open Library search docs and
     * `works.py` sorts mapping): `new` (`first_publish_year desc`), `old`
     * (earliest first), `rating` (`ratings_sortable desc`), plus `random`
     * and `key` among others.
     */
    fun searchBooks(query: String, sort: String? = null): List<OlCandidate> {
        if (query.isBlank()) return emptyList()
        val qb = StringBuilder()
        qb.append("q=").append(URLEncoder.encode(query, "UTF-8"))
        qb.append("&limit=20")
        qb.append("&fields=key,title,author_name,first_publish_year,cover_i,isbn,edition_count")
        if (!sort.isNullOrBlank()) {
            qb.append("&sort=").append(URLEncoder.encode(sort, "UTF-8"))
        }
        val text = getText("$BASE_URL/search.json?$qb")
        return parseSearchCandidates(text)
    }

    /** Parses a `/search.json` response body into candidates, skipping doc entries without key/title. */
    private fun parseSearchCandidates(text: String): List<OlCandidate> {
        val docs = try {
            JSONObject(text).optJSONArray("docs")
        } catch (e: JSONException) {
            return emptyList()
        } ?: return emptyList()
        val candidates = mutableListOf<OlCandidate>()
        for (i in 0 until docs.length()) {
            val doc = docs.optJSONObject(i) ?: continue
            candidateFromDoc(doc)?.let { candidates.add(it) }
        }
        return candidates
    }

    private fun candidateFromDoc(doc: JSONObject): OlCandidate? {
        val workKey = doc.optStringOrNull("key") ?: return null
        val docTitle = doc.optStringOrNull("title") ?: return null
        val coverId = doc.optIntOrNull("cover_i")
        return OlCandidate(
            workKey = workKey,
            title = docTitle,
            author = doc.optJSONArray("author_name")?.firstStringOrNull(),
            year = doc.optIntOrNull("first_publish_year"),
            coverUrl = coverId?.takeIf { it > 0 }?.let { coverUrlForId(it.toString()) },
            isbn = doc.optJSONArray("isbn")?.firstStringOrNull(),
            editionCount = doc.optIntOrNull("edition_count")
        )
    }

    /**
     * Fetches a work record (`<workKey>.json`) plus its ratings
     * (`<workKey>/ratings.json`). [workKey] may be a full key such as
     * `/works/OL123W` or a bare key such as `OL123W`. Ratings failures yield
     * null rating fields rather than failing the whole lookup. Returns null
     * on 404 or unparseable responses; [OlDetails.edition] is null here.
     */
    fun fetchWorkDetails(workKey: String): OlDetails? {
        val base = if (workKey.startsWith("/")) workKey else "/works/$workKey"
        val text = try {
            getText("$BASE_URL$base.json")
        } catch (e: BookInfoNetworkException) {
            if (e.httpCode == 404) return null
            throw e
        }
        val obj = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return null
        }
        val (ratingAvg, ratingsCount) = fetchRatings(base)
        val subjects = mutableListOf<String>()
        val subjectsArray = obj.optJSONArray("subjects")
        if (subjectsArray != null) {
            for (i in 0 until subjectsArray.length()) {
                subjectsArray.optString(i).takeIf { it.isNotBlank() }?.let { subjects.add(it) }
            }
        }
        val firstPublishYear = extractYear(obj.optStringOrNull("first_publish_date"))
            ?: obj.optIntOrNull("first_publish_year")
        return OlDetails(
            workKey = obj.optStringOrNull("key") ?: base,
            title = obj.optStringOrNull("title"),
            author = obj.optStringOrNull("by_statement"),
            description = parseDescription(obj),
            subjects = subjects,
            firstPublishYear = firstPublishYear,
            ratingAvg = ratingAvg,
            ratingsCount = ratingsCount,
            coverUrl = coverUrlFrom(obj),
            edition = null
        )
    }

    /**
     * Searches authors by name via `/search/authors.json` (limit 10).
     * Documents missing a key or name are skipped. [OlAuthor.photoUrl] and
     * bio are null here; use [fetchAuthor] for full detail.
     */
    fun searchAuthors(query: String): List<OlAuthor> {
        if (query.isBlank()) return emptyList()
        val text = getText(
            "$BASE_URL/search/authors.json?q=${URLEncoder.encode(query, "UTF-8")}&limit=10"
        )
        val docs = try {
            JSONObject(text).optJSONArray("docs")
        } catch (e: JSONException) {
            return emptyList()
        } ?: return emptyList()
        val authors = mutableListOf<OlAuthor>()
        for (i in 0 until docs.length()) {
            val doc = docs.optJSONObject(i) ?: continue
            val key = doc.optStringOrNull("key") ?: continue
            val name = doc.optStringOrNull("name") ?: continue
            authors.add(
                OlAuthor(
                    key = key,
                    name = name,
                    bio = null,
                    birthDate = doc.optStringOrNull("birth_date"),
                    deathDate = doc.optStringOrNull("death_date"),
                    photoUrl = null
                )
            )
        }
        return authors
    }

    /**
     * Fetches a full author record (`/authors/<key>.json`). [key] may be a
     * full key such as `/authors/OL123A` or a bare key such as `OL123A`.
     * Returns null on 404 or unparseable responses. `bio` may be a plain
     * string or a `{value, type}` object. The photo id is taken defensively
     * from `photos` (array of ids, or a single string/number) or a single
     * `photo` string/number, and mapped to the covers author-image URL.
     */
    fun fetchAuthor(key: String): OlAuthor? {
        val normalized = key.removePrefix("/authors/").removePrefix("/")
        if (normalized.isBlank()) return null
        val text = try {
            getText("$BASE_URL/authors/$normalized.json")
        } catch (e: BookInfoNetworkException) {
            if (e.httpCode == 404) return null
            throw e
        }
        val obj = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return null
        }
        val bio = when (val raw = obj.opt("bio")) {
            is String -> raw.takeIf { it.isNotBlank() }
            is JSONObject -> raw.optStringOrNull("value")
            else -> null
        }
        val photoId = authorPhotoId(obj)
        return OlAuthor(
            key = obj.optStringOrNull("key") ?: normalized,
            name = obj.optStringOrNull("name") ?: normalized,
            bio = bio,
            birthDate = obj.optStringOrNull("birth_date"),
            deathDate = obj.optStringOrNull("death_date"),
            photoUrl = photoId?.let {
                "https://covers.openlibrary.org/a/id/$it-M.jpg?default=false"
            }
        )
    }

    /**
     * Lists editions of a work via `<workKey>/editions.json` (limit 50).
     * The live endpoint returns edition records under `entries` (verified);
     * `docs` is accepted as a fallback. Best effort: any network failure
     * returns an empty list so the caller UI stays simple. Array fields
     * (`publishers`, `isbn_13`, `isbn_10`) may be single strings on some
     * records; those are handled too.
     */
    fun fetchEditions(workKey: String): List<OlEdition> {
        val base = if (workKey.startsWith("/")) workKey else "/works/$workKey"
        val text = try {
            getText("$BASE_URL$base/editions.json?limit=50")
        } catch (e: BookInfoNetworkException) {
            return emptyList()
        }
        val docs = try {
            val editionsRoot = JSONObject(text)
            editionsRoot.optJSONArray("entries") ?: editionsRoot.optJSONArray("docs")
        } catch (e: JSONException) {
            return emptyList()
        } ?: return emptyList()
        val editions = mutableListOf<OlEdition>()
        for (i in 0 until docs.length()) {
            val doc = docs.optJSONObject(i) ?: continue
            editions.add(
                OlEdition(
                    key = doc.optStringOrNull("key"),
                    isbn13 = doc.optStringArrayFirst("isbn_13"),
                    isbn10 = doc.optStringArrayFirst("isbn_10"),
                    title = doc.optStringOrNull("title"),
                    publisher = doc.optStringArrayFirst("publishers"),
                    publishDate = doc.optStringOrNull("publish_date"),
                    pages = doc.optIntOrNull("number_of_pages")
                )
            )
        }
        return editions
    }

    /** Searches works by author name, reusing the title/author search. */
    fun searchWorksByAuthor(name: String): List<OlCandidate> =
        searchByTitleAuthor("", name)

    /**
     * Downloads cover image bytes from an https URL, giving up (null) on any
     * non-200 response, any IO failure, or a body larger than [maxBytes].
     * Covers are best-effort and never fail the surrounding lookup.
     */
    fun downloadCover(url: String, maxBytes: Int = 750_000): ByteArray? {
        if (!url.startsWith("https://")) return null
        throttle()
        var connection: HttpURLConnection? = null
        try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = true
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "image/*")
            if (connection.responseCode != 200) return null
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            connection.inputStream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) return null
                    out.write(buffer, 0, read)
                }
            }
            return out.toByteArray()
        } catch (e: IOException) {
            return null
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Blocking throttled GET of a JSON text resource. Throws
     * [BookInfoNetworkException] with `rate_limited`/429 on HTTP 429,
     * `http_<code>` on other non-2xx codes, and `network` (cause preserved)
     * on connect/read failures. HTTPS only.
     */
    private fun getText(url: String): String {
        throttle()
        if (!url.startsWith("https://")) throw BookInfoNetworkException("network")
        var connection: HttpURLConnection? = null
        try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = true
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.readBytes()?.decodeToString() ?: ""
            if (code == 429) throw BookInfoNetworkException("rate_limited", 429)
            if (code !in 200..299) throw BookInfoNetworkException("http_$code", code)
            return body
        } catch (e: BookInfoNetworkException) {
            throw e
        } catch (e: IOException) {
            throw BookInfoNetworkException("network").apply { initCause(e) }
        } finally {
            connection?.disconnect()
        }
    }

    /** Second, best-effort request for a work's ratings summary. */
    private fun fetchRatings(base: String): Pair<Float?, Int?> {
        return try {
            val summary = JSONObject(getText("$BASE_URL$base/ratings.json"))
                .optJSONObject("summary") ?: return null to null
            val average = if (summary.has("average") && !summary.isNull("average")) {
                summary.optDouble("average").toFloat().takeIf { it.isFinite() }
            } else {
                null
            }
            val count = if (summary.has("count") && !summary.isNull("count")) {
                try {
                    summary.getInt("count")
                } catch (e: Exception) {
                    null
                }
            } else {
                null
            }
            average to count
        } catch (e: Exception) {
            null to null
        }
    }

    private fun parseEdition(obj: JSONObject): OlEdition {
        return OlEdition(
            key = obj.optStringOrNull("key"),
            isbn13 = obj.optJSONArray("isbn_13")?.firstStringOrNull(),
            isbn10 = obj.optJSONArray("isbn_10")?.firstStringOrNull(),
            title = obj.optStringOrNull("title"),
            publisher = obj.optJSONArray("publishers")?.firstStringOrNull(),
            publishDate = obj.optStringOrNull("publish_date"),
            pages = obj.optIntOrNull("number_of_pages")
        )
    }

    /** `description` is a plain string on some records, `{value, type}` on others. */
    private fun parseDescription(obj: JSONObject): String? {
        return when (val raw = obj.opt("description")) {
            is String -> raw.takeIf { it.isNotBlank() }
            is JSONObject -> raw.optStringOrNull("value")
            else -> null
        }
    }

    private fun coverUrlForId(id: String): String =
        "$COVER_BASE_URL/$id-M.jpg?default=false"

    /** Cover URL from a record's `covers[0]` id, or null when absent/blank. */
    private fun coverUrlFrom(obj: JSONObject): String? {
        val covers = obj.optJSONArray("covers") ?: return null
        if (covers.length() == 0) return null
        val id = when (val raw = covers.opt(0)) {
            is Number -> raw.toLong().toString()
            is String -> raw
            else -> null
        } ?: return null
        if (id.isBlank() || id == "0" || id == "-1") return null
        return coverUrlForId(id)
    }

    private fun extractYear(text: String?): Int? =
        text?.let { Regex("\\d{4}").find(it)?.value?.toIntOrNull() }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONObject.optIntOrNull(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return try {
            getInt(key)
        } catch (e: Exception) {
            try {
                optInt(key)
            } catch (ignored: Exception) {
                null
            }
        }
    }

    private fun JSONArray.firstStringOrNull(): String? {
        if (length() == 0) return null
        return optString(0).takeIf { it.isNotBlank() }
    }

    /**
     * First entry of an array field, tolerating a plain string/number value
     * where an array is expected (and vice versa).
     */
    private fun JSONObject.optStringArrayFirst(key: String): String? {
        return when (val raw = opt(key)) {
            is JSONArray -> raw.firstStringOrNull()
            is String -> raw.takeIf { it.isNotBlank() }
            is Number -> raw.toString().takeIf { it.isNotBlank() }
            else -> null
        }
    }

    /** First author photo id from `photos` (array or single value) or `photo`, if usable. */
    private fun authorPhotoId(obj: JSONObject): String? {
        val rawId: Any? = when (val photos = obj.opt("photos")) {
            is JSONArray -> if (photos.length() == 0) null else photos.opt(0)
            is String, is Number -> photos
            else -> obj.opt("photo")
        }
        val id = when (rawId) {
            is Number -> rawId.toLong().toString()
            is String -> rawId
            else -> null
        } ?: return null
        if (id.isBlank() || id == "0" || id == "-1") return null
        return id
    }

    /** First element's [field] string, for arrays of small objects (e.g. `works`). */
    private fun JSONArray.firstStringFieldOrNull(field: String): String? {
        if (length() == 0) return null
        return optJSONObject(0)?.optStringOrNull(field)
    }
}

/** Persisted first-time consent for sending lookups to openlibrary.org. */
object BookInfoConsent {

    private const val PREFS_NAME = "book_info_prefs"
    private const val KEY_CONSENTED = "consented_v1"

    fun hasConsented(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_CONSENTED, false)

    fun setConsented(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CONSENTED, true)
            .apply()
    }
}
