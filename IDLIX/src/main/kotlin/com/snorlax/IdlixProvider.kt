package com.snorlax

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addImdbId
import com.lagradost.cloudstream3.LoadResponse.Companion.addTMDbId
import com.lagradost.cloudstream3.network.WebViewResolver
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * IDLIX (idlixku.com): films, series, anime and Korean dramas with Indonesian subtitles, all TMDB titles.
 *
 * Its catalogue is a JSON API (Cloudflare turns curl away but lets an app's HTTP client through):
 *  - /api/movies?page=&limit= and /api/series?page=&limit= (newest first; &country=KR, &genre={slug}),
 *    each {data:[…], pagination:{page, totalPages}};
 *  - /api/search?q= → {results:[{contentType, slug, title, posterPath, …}]};
 *  - /api/movies/{slug}; /api/series/{slug} (its seasons, and defaultSeason with episodes);
 *    /api/series/{slug}/season/{n} → {season:{episodes:[…]}}.
 *
 * Playing is guarded twice, on purpose: a gate ticket that unlocks after a countdown, and a Cloudflare robot
 * check (Turnstile, action "play") on every play; without the check the site answers 403 "Playback
 * verification required". This source never answers that check itself: on Play, IDLIX's own page opens in
 * a window ([PlayWindow]), the person presses Play and passes the check there, and the video the page then
 * loads is handed to CloudStream. Apps that can't show a page (SkyStream, StreamLah) can browse but not play.
 *
 * Title URLs are the site's own pages: {mainUrl}/movie/{slug}, {mainUrl}/series/{slug}; episode data is the
 * episode's page, {mainUrl}/series/{slug}/season/{n}/episode/{e}.
 */
class IdlixProvider : MainAPI() {
    override var mainUrl = "https://z4.idlixku.com"
    override var name = "IDLIX"
    override var lang = "id"
    override val hasMainPage = true
    override val hasQuickSearch = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries, TvType.AsianDrama, TvType.Anime)

    private val mapper = ObjectMapper()

    /**
     * Katalog halaman (/anime, /korean-drama, ...) sebagai filter /api/browse atau endpoint path=.
     * Format: slug to (label to queryFilter)
     */
    private val catalogues = listOf(
        "trending-24h" to ("Trending Now" to "path=api/trending/top&limit=15&period=24h&contentType=mixed"),
        "trending-movies-24h" to ("Trending in Movies" to "path=api/trending/top&limit=15&period=24h&contentType=movie"),
        "trending-series-24h" to ("Trending in TV Series" to "path=api/trending/top&limit=15&period=24h&contentType=tv_series"),
        "anime" to ("Anime" to "genre=animation&country=JP&language=ja"),
        "korean-drama" to ("Korean Drama" to "genre=drama&country=KR&language=ko"),
        "chinese-drama" to ("Chinese Drama" to "genre=drama&country=CN&language=zh"),
        "japanese-drama" to ("Japanese Drama" to "genre=drama&excludeGenre=animation&country=JP&language=ja"),
        "thai-drama" to ("Thai Drama" to "genre=drama&country=TH&language=th"),
        "netflix" to ("Netflix" to "network=netflix&sort=latest"),
        "hbo" to ("HBO" to "network=hbo&sort=latest"),
        "prime-video" to ("Prime Video" to "network=prime-video&sort=latest"),
        "disney-plus" to ("Disney+" to "network=disney-plus&sort=latest"),
        "apple-tv-plus" to ("Apple TV+" to "network=apple-tv-plus&sort=latest"),
    )

    /** The site's Networks page, in its order: slug to name. */
    private val networks = listOf(
        "netflix" to "Netflix",
        "hbo" to "HBO",
        "prime-video" to "Prime Video",
        "disney-plus" to "Disney+",
        "apple-tv-plus" to "Apple TV+",
        "tencent-video" to "Tencent Video",
        "tvn" to "tvN",
        "iqiyi" to "iQIYI",
        "sbs" to "SBS",
        "mbc" to "MBC",
        "tv-tokyo" to "TV Tokyo",
        "kbs" to "KBS",
        "jtbc" to "JTBC",
        "fuji-tv" to "Fuji TV",
        "youku" to "Youku",
        "nbc" to "NBC",
        "tving" to "TVING",
        "paramount-plus" to "Paramount+",
        "mango-tv" to "Mango TV",
        "bbc" to "BBC",
        "wavve" to "Wavve",
        "fox" to "FOX",
        "peacock" to "Peacock",
        "cbs" to "CBS",
        "youtube" to "YouTube",
        "bilibili" to "bilibili",
        "showtime" to "Showtime",
        "cartoon-network" to "Cartoon Network",
        "starz" to "STARZ",
        "sky" to "Sky",
        "channel-4" to "Channel 4",
        "crunchyroll" to "Crunchyroll",
    )

    /** Opsi pengurutan kategori; item pertama adalah default. */
    private val sorts = listOf(
        "latest" to "Latest",
        "popular" to "Popular",
        "rating" to "Top Rated",
        "views" to "Most Viewed",
        "release" to "Release Date",
    )

    // Katalog beranda mengikuti urutan Idlix.kt, dengan Recently Added Movies & Series di paling bawah.
    override val mainPage = buildList {
        catalogues.forEach { (slug, v) ->
            val filter = v.second
            val dataKey = when {
                filter.startsWith("path=") -> slug
                filter.contains("sort=") -> "browse&$filter"
                else -> "browse&$filter&sort=latest"
            }
            add(MainPageData(v.first, dataKey))
        }
        add(MainPageData("Recently Added Movies", "movies"))
        add(MainPageData("Recently Added Series", "series"))
    }

    /**
     * Kontrak kategori untuk aplikasi klien yang mendukung `cs3engine.categories`
     * (tanpa dependensi com.csasian.shared). Dipanggil lewat reflection sehingga public & non-suspending.
     */
    fun csCategories(): String {
        val sortsArray = JSONArray().apply {
            sorts.forEach { (value, label) ->
                put(JSONObject().put("value", value).put("label", label))
            }
        }
        val categories = JSONArray()
        val networkOptions = JSONArray().apply {
            networks.forEach { (slug, label) ->
                put(JSONObject().put("value", slug).put("label", label))
            }
        }
        val networkFilter = JSONObject()
            .put("key", "network")
            .put("name", "Network")
            .put("options", networkOptions)
        // Urutan Kategori: Networks, Anime, Korean Drama, Chinese Drama, Japanese Drama, Thai Drama
        categories.put(
            JSONObject()
                .put("id", "network")
                .put("name", "Networks")
                .put("filters", JSONArray().put(networkFilter))
                .put("sorts", sortsArray),
        )
        catalogues.forEach { (slug, v) ->
            // Katalog Trending (path=) dan 5 network utama (network=) hanya tampil di beranda.
            if (v.second.startsWith("path=") || v.second.startsWith("network=")) return@forEach
            categories.put(
                JSONObject()
                    .put("id", slug)
                    .put("name", v.first)
                    .put("filters", JSONArray())
                    .put("sorts", sortsArray),
            )
        }
        return categories.toString()
    }

    /**
     * Mengambil satu halaman dari menu Kategori (`cs3engine.categories`).
     * Dipanggil lewat reflection sehingga public & non-suspending.
     */
    fun csCategoryPage(
        categoryId: String,
        filtersJson: String,
        query: String,
        page: Int,
    ): SearchResponseList = runBlocking {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isNotEmpty()) {
            val items = if (page <= 1) search(trimmedQuery) else emptyList()
            return@runBlocking newSearchResponseList(items.distinctBy { it.url }, false)
        }
        val chosen = parseChosenFilters(filtersJson)
        val sort = chosen["sort"]?.takeIf { s -> sorts.any { it.first == s } } ?: "latest"
        val rawFilter = when (categoryId) {
            "network" -> {
                val selectedNet = chosen["network"]
                    ?.takeIf { n -> networks.any { it.first == n } }
                    ?: networks.first().first
                "network=$selectedNet"
            }
            else -> {
                catalogues.firstOrNull { it.first == categoryId }?.second?.second
                    ?.takeUnless { it.startsWith("path=") || it.startsWith("network=") }
                    ?: throw ErrorLoadingException("Kategori tidak ditemukan: $categoryId")
            }
        }
        val (items, more) = browsePage("$rawFilter&sort=$sort", page.coerceAtLeast(1))
        val distinct = items.distinctBy { it.url }
        newSearchResponseList(distinct, more && distinct.isNotEmpty())
    }

    private fun parseChosenFilters(filtersJson: String): Map<String, String> = try {
        val obj = JSONObject(filtersJson.ifBlank { "{}" })
        val out = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (obj.isNull(key)) continue
            val value = obj.optString(key, "").trim()
            if (value.isNotEmpty()) out[key] = value
        }
        out
    } catch (_: Exception) {
        emptyMap()
    }

    /** One page of /api/browse with [query] (its filters and sort), and whether another follows. */
    private suspend fun browsePage(query: String, page: Int): Pair<List<SearchResponse>, Boolean> {
        val o = json("/api/browse?page=$page&limit=36&$query")
        val items = o.get("data")?.mapNotNull { card(it, if (it.text("contentType") == "movie") "movie" else "series") }
            ?.distinctBy { it.url } ?: emptyList()
        return items to (page < (o.get("pagination")?.get("totalPages")?.asInt(1) ?: 1))
    }

    private suspend fun json(path: String): JsonNode {
        val res = app.get(mainUrl + path, headers = mapOf("User-Agent" to USER_AGENT, "Accept" to "application/json", "Referer" to "$mainUrl/"), timeout = 30L)
        return runCatching { mapper.readTree(res.text) }.getOrNull()
            ?: throw ErrorLoadingException("IDLIX didn't answer (${res.code})")
    }

    // ---------------------------------------------------------------- lists

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val dataKey = request.data
        val rawPath = catalogues.firstOrNull { it.first == dataKey }?.second?.second
            ?.takeIf { it.startsWith("path=") }
            ?: dataKey.takeIf { it.startsWith("path=") }
        if (rawPath != null) {
            if (page > 1) return newHomePageResponse(HomePageList(request.name, emptyList()), false)
            val raw = rawPath.removePrefix("path=")
            val apiPath = raw.substringBefore("&")
            val queryParams = raw.substringAfter("&", "")
            val path = "/$apiPath" + if (queryParams.isNotBlank()) "?$queryParams" else ""
            val o = json(path)
            val arr = if (o.isArray) o else (o.get("data") ?: o.get("items") ?: o.get("results"))
            val items = arr?.mapNotNull { card(it, if (it.text("contentType") == "movie") "movie" else "series") }
                ?.distinctBy { it.url } ?: emptyList()
            return newHomePageResponse(HomePageList(request.name, items), false)
        }
        if (dataKey.startsWith("browse&")) {
            val (items, more) = browsePage(dataKey.removePrefix("browse&"), page)
            return newHomePageResponse(HomePageList(request.name, items), more)
        }
        val kind = dataKey.substringBefore('&')
        val extra = dataKey.substringAfter('&', "").let { if (it.isEmpty()) "" else "&$it" }
        val o = json("/api/$kind?page=$page&limit=30$extra")
        val items = o.get("data")?.mapNotNull { card(it, if (kind == "movies") "movie" else "series") }
            ?.distinctBy { it.url } ?: emptyList()
        val pages = o.get("pagination")?.get("totalPages")?.asInt(1) ?: 1
        return newHomePageResponse(HomePageList(request.name, items), page < pages)
    }

    override suspend fun quickSearch(query: String): List<SearchResponse> = search(query)

    override suspend fun search(query: String): List<SearchResponse> {
        val q = query.trim().ifEmpty { return emptyList() }
        return json("/api/search?q=${URLEncoder.encode(q, "UTF-8")}").get("results")
            ?.mapNotNull { card(it, it.text("contentType")) }
            ?.distinctBy { it.url } ?: emptyList()
    }

    private fun card(i: JsonNode, type: String?): SearchResponse? {
        val slug = i.text("slug") ?: return null
        val title = i.text("title") ?: return null
        val poster = image(i.text("posterPath"), "w342")
        val isMovie = type.equals("movie", ignoreCase = true)
        val score = i.text("voteAverage")?.toDoubleOrNull()?.takeIf { it > 0.0 }
        val year = (if (isMovie) i.text("releaseDate") ?: i.text("firstAirDate") else i.text("firstAirDate") ?: i.text("releaseDate"))
            ?.take(4)?.toIntOrNull()
        return if (isMovie) {
            newMovieSearchResponse(title, "$mainUrl/movie/$slug", TvType.Movie) {
                posterUrl = poster
                score?.let { this.score = Score.from10(it) }
                this.year = year
            }
        } else {
            newTvSeriesSearchResponse(title, "$mainUrl/series/$slug", TvType.TvSeries) {
                posterUrl = poster
                score?.let { this.score = Score.from10(it) }
                this.year = year
            }
        }
    }

    // ---------------------------------------------------------------- a title

    override suspend fun load(url: String): LoadResponse {
        val slug = url.trimEnd('/').substringAfterLast('/')
        val isMovie = "/movie/" in url
        val d = json(if (isMovie) "/api/movies/$slug" else "/api/series/$slug")
        val title = d.text("title") ?: throw ErrorLoadingException("Title not found")
        val year = (d.text("releaseDate") ?: d.text("firstAirDate"))?.take(4)?.toIntOrNull()
        val tags = d.get("genres")?.mapNotNull { it.text("name") }
        val score = d.text("voteAverage")?.toDoubleOrNull()?.takeIf { it > 0.0 }
        val recs = runCatching {
            json(if (isMovie) "/api/movies/$slug/related" else "/api/series/$slug/related").let { r ->
                (r.get("data") ?: r).mapNotNull { card(it, it.text("contentType") ?: if (isMovie) "movie" else "series") }
            }
        }.getOrNull()
        if (isMovie) {
            return newMovieLoadResponse(title, url, TvType.Movie, "$mainUrl/movie/$slug") {
                posterUrl = image(d.text("posterPath"), "w500")
                backgroundPosterUrl = image(d.text("backdropPath"), "w1280")
                plot = d.text("overview")
                this.year = year
                this.tags = tags
                duration = d.get("runtime")?.asInt(0)?.takeIf { it > 0 }
                score?.let { this.score = Score.from10(it) }
                addImdbId(d.text("imdbId"))
                addTMDbId(d.text("tmdbId"))
                recommendations = recs
            }
        }
        // The default season comes with its episodes; the others are asked for one by one.
        val defaultSeason = d.get("defaultSeason")
        val numbers = d.get("seasons")?.mapNotNull { it.get("seasonNumber")?.asInt() }?.filter { it > 0 }?.sorted() ?: emptyList()
        val episodes = numbers.flatMap { n ->
            val season = if (defaultSeason?.get("seasonNumber")?.asInt() == n) defaultSeason
            else runCatching { json("/api/series/$slug/season/$n").get("season") }.getOrNull()
            season?.get("episodes")?.mapNotNull { e ->
                val number = e.get("episodeNumber")?.asInt() ?: return@mapNotNull null
                if (e.get("hasVideo")?.asBoolean(true) == false) return@mapNotNull null
                newEpisode("$mainUrl/series/$slug/season/$n/episode/$number") {
                    this.season = n
                    episode = number
                    name = e.text("name")
                    description = e.text("overview")
                    posterUrl = image(e.text("stillPath"), "w300")
                    runTime = e.get("runtime")?.asInt(0)?.takeIf { it > 0 }
                    addDate(e.text("airDate"))
                }
            } ?: emptyList()
        }
        val type = if (d.text("country") == "KR" || d.text("originalLanguage") in setOf("ko", "zh", "th", "ja")) TvType.AsianDrama else TvType.TvSeries
        return newTvSeriesLoadResponse(title, url, type, episodes) {
            posterUrl = image(d.text("posterPath"), "w500")
            backgroundPosterUrl = image(d.text("backdropPath"), "w1280")
            plot = d.text("overview")
            this.year = year
            this.tags = tags
            score?.let { this.score = Score.from10(it) }
            addImdbId(d.text("imdbId"))
            addTMDbId(d.text("tmdbId"))
            recommendations = recs
        }
    }

    // ---------------------------------------------------------------- playing

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        // Saved episodes may name an older address of the site (z3.idlixku.com): play them at the current one.
        val data = Regex("""^https?://[^/]*idlixku\.com""").replace(data, mainUrl)
        // CloudStream: IDLIX's page in a window of ours. Elsewhere (StreamLah, SkyStream): the app's own browser,
        // through CloudStream's WebViewResolver; the app shows the page to the person if its check wants one.
        val got = (if (PlayWindow.canShow()) PlayWindow.watch(data) else inAppBrowser(data))
            ?: throw ErrorLoadingException("IDLIX gave no video: its countdown or robot check didn't finish")
        remember(got.video)
        got.subtitles.forEach { (label, url) -> subtitleCallback(newSubtitleFile(label, url)) }
        callback(
            newExtractorLink(name, "$name ${got.quality}".trim(), got.video, if (got.hls) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO) {
                referer = "$mainUrl/"
                headers = mapOf("User-Agent" to (got.headers["User-Agent"] ?: USER_AGENT))
            },
        )
        return true
    }

    /**
     * IDLIX's page loaded by the app (WebViewResolver), its Play pressed by a script, its requests watched: the
     * player service's playlist (…/config-{n}.json), then a few seconds for its subtitle (…/i18n/{lang}/….vtt).
     */
    private suspend fun inAppBrowser(page: String): PlayWindow.Got? {
        var playlist: String? = null
        var playlistAt = 0L
        val subtitles = LinkedHashMap<String, String>()
        val resolver = WebViewResolver(
            interceptUrl = Regex("""^never-matches$"""),
            additionalUrls = listOf(PLAYLIST, SUBTITLE, Regex("""/v/[^/]+/""")),
            script = PRESS_PLAY,
            // An advert (up to a minute) and, on some devices, a check the person answers: the app keeps
            // the unseen part shorter (StreamLah: 90 s) and gives the rest once the page is shown.
            timeout = 180_000L,
        )
        // No name of another browser for the page: Cloudflare's check fails a browser that says it is another
        // (WebKit on a Mac or iPhone calling itself Android Chrome), however the person answers it.
        resolver.resolveUsingWebView(page, "$mainUrl/", emptyMap(), "GET") { request ->
            val url = request.url.toString()
            val path = request.url.encodedPath
            when {
                PLAYLIST.containsMatchIn(path) && playlist == null -> { playlist = url; playlistAt = System.currentTimeMillis() }
                SUBTITLE.containsMatchIn(path) -> if (!subtitles.containsKey(url)) subtitles[url] = PlayWindow.label(url)
            }
            // Done once the subtitle is in, or a few seconds after the playlist (the video's own pieces keep coming).
            playlist != null && (subtitles.isNotEmpty() || System.currentTimeMillis() - playlistAt > 4000)
        }
        val video = playlist ?: return null
        return PlayWindow.Got(video, true, mapOf("User-Agent" to USER_AGENT), subtitles.entries.map { it.value to it.key })
    }

    /**
     * IDLIX's player service lists its child playlists and video pieces without the access token the page's
     * player adds to every request (?t=…&pm=browser); without it each answers 401. The token of a played
     * video is kept by its playlist's folder (/v/{video}/, earlier /v/{zone}/{video}/) and added to every request
     * under it that lacks one.
     */
    private val tokens = ConcurrentHashMap<String, String>()

    private fun remember(video: String) {
        val path = java.net.URI(video).rawPath.substringBeforeLast('/') + "/"
        if (!path.startsWith("/v/")) return
        video.substringAfter('?', "").takeIf { "t=" in it }?.let { tokens[path] = it }
    }

    override fun getVideoInterceptor(extractorLink: ExtractorLink): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val url = request.url
        val path = url.encodedPath
        val token = tokens.entries.filter { path.startsWith(it.key) }.maxByOrNull { it.key.length }?.value
        if (token == null || url.queryParameter("t") != null) chain.proceed(request)
        else {
            val query = listOfNotNull(url.encodedQuery?.ifEmpty { null }, token).joinToString("&")
            chain.proceed(request.newBuilder().url(url.newBuilder().encodedQuery(query).build()).build())
        }
    }

    // ---------------------------------------------------------------- bits

    private fun JsonNode.text(k: String): String? = get(k)?.takeIf { !it.isNull }?.asText()?.trim()?.ifEmpty { null }

    private fun image(path: String?, size: String) = path?.let { if (it.startsWith("http")) it else "https://image.tmdb.org/t/p/$size$it" }

    companion object {
        private val PLAYLIST = Regex("""/v/(?:[^/]+/)+config-\d+\.json$""")
        private val SUBTITLE = Regex("""\.vtt$""")
        /**
         * IDLIX's own Play button, pressed once (the script runs again and again while the page loads), and the
         * page's own videos (its advert first) started muted: where an app's hidden page doesn't play video by
         * itself (a Mac's and an iPhone's WebKit), the player otherwise waits on the advert for ever.
         */
        private const val PRESS_PLAY =
            "(function(){Array.prototype.forEach.call(document.querySelectorAll('video'),function(v){if(v.paused){v.muted=true;var p=v.play();if(p&&p.catch)p.catch(function(){})}});" +
                "if(window.__csPlay)return 'pressed';var b=document.querySelector('button[aria-label=\"Play\"]');if(!b)return 'waiting';window.__csPlay=1;b.click();return 'pressed'})()"
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}