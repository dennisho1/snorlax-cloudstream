package com.snorlax

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.AppUtils.tryParseJson
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import com.lagradost.nicehttp.JsonAsString
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

class MovieBox : MainAPI() {
    override var mainUrl = "https://themoviebox.org"
    private val apiBase = "https://h5-api.aoneroom.com"
    private val playApiBase = "https://h5.aoneroom.com"

    override var name = "MovieBox"
    override val hasMainPage = true
    override var lang = "id"
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries, TvType.Anime)

    private var bearerToken: String? = null

    // "rank:<id>" = a curated ranking list from the site's home page.
    // "filter:<channelId>|<classify>|<country>|<genre>|<sort>|<year>|<subjectTypes>" = the site's category filter
    // (channelId 1 = movies, 2 = series, 1006 = anime/animation).
    // Year "now" = the current year.
    override val mainPage = mainPageOf(
        "rank:872031290915189720" to "Trending",
        "rank:4019055174353407000" to "Baru Ditambahkan",
        "filter:2|Original Audio|Korea|Drama|Latest|All|2" to "Drakor Terbaru",
        "filter:2|Original Audio|China|Drama|Latest|All|2" to "Drachin Terbaru",
        "filter:2|Original Audio|Indonesia|Drama|Latest|All|2" to "Series Indonesia Terbaru",
        "filter:2|Original Audio|United States|Drama|Latest|All|1,2" to "Western Terbaru",
        "filter:1006|Original Audio|All|All|Latest|All|1,2" to "Anime Terbaru",
        "filter:1|Original Audio|All|All|Hottest|now|1" to "Film Populer Tahun Ini",
        "filter:1|Original Audio|Indonesia|All|Hottest|All|1" to "Film Indonesia",
        "rank:4380734070238626200" to "K-Drama: New Release",
        "rank:5283462032510044280" to "Trending Drama Indonesia",
        "rank:6528093688173053896" to "Trending Film Indonesia",
        "rank:1164329479448281992" to "Thai Drama",
        "rank:4133256925603588432" to "Japanese Drama",
        "rank:8617025562613270856" to "Animeverse",
        "rank:5549742004948601072" to "Dubbing Indonesia",
        "rank:5848753831881965888" to "Horor Indonesia",
    )

    private val filterSorts = listOf(
        "Latest" to "Latest",
        "Hottest" to "Hottest",
        "ForYou" to "ForYou",
    )

    private val filterGenres = listOf(
        "Action" to "Action",
        "Adventure" to "Adventure",
        "Animation" to "Animation",
        "Biography" to "Biography",
        "Comedy" to "Comedy",
        "Crime" to "Crime",
        "Documentary" to "Documentary",
        "Drama" to "Drama",
        "Family" to "Family",
        "Fantasy" to "Fantasy",
        "Film-Noir" to "Film-Noir",
        "Game-Show" to "Game-Show",
        "History" to "History",
        "Horror" to "Horror",
        "Music" to "Music",
        "Musical" to "Musical",
        "Mystery" to "Mystery",
        "News" to "News",
        "Reality-TV" to "Reality-TV",
        "Romance" to "Romance",
        "Sci-Fi" to "Sci-Fi",
        "Short" to "Short",
        "Sport" to "Sport",
        "Talk-Show" to "Talk-Show",
        "Thriller" to "Thriller",
        "War" to "War",
        "Western" to "Western",
        "Other" to "Other",
    )

    private val filterCountries = listOf(
        "United States" to "United States",
        "United Kingdom" to "United Kingdom",
        "Korea" to "Korea",
        "Japan" to "Japan",
        "Bangladesh" to "Bangladesh",
        "China" to "China",
        "Egypt" to "Egypt",
        "France" to "France",
        "Germany" to "Germany",
        "India" to "India",
        "Indonesia" to "Indonesia",
        "Iraq" to "Iraq",
        "Italy" to "Italy",
        "Ivory Coast" to "Ivory Coast",
        "Kenya" to "Kenya",
        "Lebanon" to "Lebanon",
        "Mexico" to "Mexico",
        "Morocco" to "Morocco",
        "Nigeria" to "Nigeria",
        "Pakistan" to "Pakistan",
        "Philippines" to "Philippines",
        "Russia" to "Russia",
        "Saudi Arabia" to "Saudi Arabia",
        "South Africa" to "South Africa",
        "Spain" to "Spain",
        "Syria" to "Syria",
        "Thailand" to "Thailand",
        "Malaysia" to "Malaysia",
        "Turkey" to "Turkey",
        "Other" to "Other",
    )

    private val filterYears = listOf(
        "2027" to "2027",
        "2026" to "2026",
        "2025" to "2025",
        "2024" to "2024",
        "2023" to "2023",
        "2022" to "2022",
        "2021" to "2021",
        "2020" to "2020",
        "2010s" to "2010s",
        "2000s" to "2000s",
        "1990s" to "1990s",
        "1980s" to "1980s",
        "Other" to "Other",
    )

    private val filterLanguages = listOf(
        "Original Audio" to "Original Audio",
        "Indonesian dub" to "Indonesian dub",
        "English dub" to "English dub",
    )

    private val animeCountries = listOf(
        "United States" to "United States",
        "United Kingdom" to "United Kingdom",
        "France" to "France",
        "Japan" to "Japan",
        "China" to "China",
        "Korea" to "Korea",
        "Other" to "Other",
    )

    private val animeLanguages = listOf(
        "Original Audio" to "Original Audio",
    )

    private val shortTvKeywords = listOf(
        "CEO" to "CEO",
        "Sweet Love" to "Sweet Love",
        "Hidden Identity" to "Hidden Identity",
        "Weak to Strong" to "Weak to Strong",
        "Revenge" to "Revenge",
        "Strong Woman" to "Strong Woman",
        "Cut Babies" to "Cut Babies",
        "Abusive Love" to "Abusive Love",
        "Love After Marriage" to "Love After Marriage",
        "Werewolf&Vampire" to "Werewolf&Vampire",
    )

    private val shortTvGenres = listOf(
        "Modern" to "Modern",
        "Time Travelling" to "Time Travelling",
        "Era" to "Era",
        "Fantasy" to "Fantasy",
        "Family" to "Family",
        "Suspense" to "Suspense",
    )

    private val shortTvCountries = listOf(
        "Asia" to "Asia",
        "United States" to "United States",
    )

    private val shortTvLanguages = listOf(
        "Original Audio" to "Original Audio",
        "Indonesian dub" to "Indonesian dub",
        "English dub" to "English dub",
        "Female" to "Female",
        "Male" to "Male",
        "Gender" to "Gender",
    )

    /**
     * Kontrak kategori untuk aplikasi klien yang mendukung `cs3engine.categories`
     * (seperti SkyStream Dev / StreamLah), menghasilkan baris pill "Kategori" di atas beranda.
     * Dipanggil lewat reflection sehingga harus public & non-suspending.
     */
    fun csCategories(): String {
        fun buildOptions(list: List<Pair<String, String>>) = JSONArray().apply {
            list.forEach { (id, label) ->
                put(JSONObject().put("value", id).put("label", label))
            }
        }
        fun mediaCategory(id: String, name: String) = JSONObject()
            .put("id", id)
            .put("name", name)
            .put(
                "filters",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("key", "genre")
                            .put("name", "Genre")
                            .put("options", buildOptions(filterGenres))
                    )
                    .put(
                        JSONObject()
                            .put("key", "country")
                            .put("name", "Country")
                            .put("options", buildOptions(filterCountries))
                    )
                    .put(
                        JSONObject()
                            .put("key", "year")
                            .put("name", "Year")
                            .put("options", buildOptions(filterYears))
                    )
                    .put(
                        JSONObject()
                            .put("key", "classify")
                            .put("name", "Language")
                            .put("options", buildOptions(filterLanguages))
                    )
            )
            .put("sorts", buildOptions(filterSorts))

        val categories = JSONArray()
        categories.put(mediaCategory("movies", "Movies"))
        categories.put(mediaCategory("series", "Series"))
        categories.put(
            JSONObject()
                .put("id", "anime")
                .put("name", "Anime")
                .put(
                    "filters",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("key", "country")
                                .put("name", "Country")
                                .put("options", buildOptions(animeCountries))
                        )
                        .put(
                            JSONObject()
                                .put("key", "year")
                                .put("name", "Year")
                                .put("options", buildOptions(filterYears))
                        )
                        .put(
                            JSONObject()
                                .put("key", "classify")
                                .put("name", "Language")
                                .put("options", buildOptions(animeLanguages))
                        )
                )
                .put("sorts", buildOptions(filterSorts))
        )
        categories.put(
            JSONObject()
                .put("id", "short-tv")
                .put("name", "Short TV")
                .put(
                    "filters",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("key", "tag")
                                .put("name", "Keyword")
                                .put("options", buildOptions(shortTvKeywords))
                        )
                        .put(
                            JSONObject()
                                .put("key", "genre")
                                .put("name", "Genre")
                                .put("options", buildOptions(shortTvGenres))
                        )
                        .put(
                            JSONObject()
                                .put("key", "country")
                                .put("name", "Country")
                                .put("options", buildOptions(shortTvCountries))
                        )
                        .put(
                            JSONObject()
                                .put("key", "classify")
                                .put("name", "Language")
                                .put("options", buildOptions(shortTvLanguages))
                        )
                )
                .put("sorts", buildOptions(filterSorts))
        )
        return categories.toString()
    }

    /**
     * Mengambil satu halaman dari menu Kategori (`cs3engine.categories`).
     * Dipanggil lewat reflection sehingga harus public & non-suspending.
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
        val currentPage = page.coerceAtLeast(1)
        val raw = when (categoryId) {
            "movies", "series" -> {
                val channelId = if (categoryId == "movies") 1 else 2
                val sort = chosen["sort"]?.takeIf { s -> filterSorts.any { it.first == s } } ?: "Latest"
                val genre = chosen["genre"]?.takeIf { g -> filterGenres.any { it.first == g } } ?: "All"
                val country = chosen["country"]?.takeIf { c -> filterCountries.any { it.first == c } } ?: "All"
                val year = chosen["year"]?.takeIf { y -> filterYears.any { it.first == y } } ?: "All"
                val classify = chosen["classify"]?.takeIf { l -> filterLanguages.any { it.first == l } } ?: "All"
                val body = """{"channelId":$channelId,"classify":"$classify","country":"$country","genre":"$genre","sort":"$sort","year":"$year","payType":"All","page":$currentPage,"perPage":24}"""
                apiPost("/wefeed-h5api-bff/subject/filter", body)
            }
            "anime" -> {
                val sort = chosen["sort"]?.takeIf { s -> filterSorts.any { it.first == s } } ?: "Latest"
                val country = chosen["country"]?.takeIf { c -> animeCountries.any { it.first == c } } ?: "All"
                val year = chosen["year"]?.takeIf { y -> filterYears.any { it.first == y } } ?: "All"
                val classify = chosen["classify"]?.takeIf { l -> animeLanguages.any { it.first == l } } ?: "All"
                val body = """{"channelId":1006,"classify":"$classify","country":"$country","genre":"All","sort":"$sort","year":"$year","payType":"All","page":$currentPage,"perPage":24}"""
                apiPost("/wefeed-h5api-bff/subject/filter", body)
            }
            "short-tv" -> {
                val sort = chosen["sort"]?.takeIf { s -> filterSorts.any { it.first == s } } ?: "Latest"
                val tag = chosen["tag"]?.takeIf { t -> shortTvKeywords.any { it.first == t } } ?: "All"
                val genre = chosen["genre"]?.takeIf { g -> shortTvGenres.any { it.first == g } } ?: "All"
                val country = chosen["country"]?.takeIf { c -> shortTvCountries.any { it.first == c } } ?: "All"
                val classify = chosen["classify"]?.takeIf { l -> shortTvLanguages.any { it.first == l } } ?: "All"
                val body = """{"channelId":"7","classify":"$classify","country":"$country","genre":"$genre","tag":"$tag","sort":"$sort","page":$currentPage,"perPage":24}"""
                apiPost("/wefeed-h5api-bff/subject/filter", body)
            }
            else -> throw ErrorLoadingException("Kategori tidak ditemukan: $categoryId")
        }
        val items = toSubjectList(raw)
            .mapNotNull { toSearchResponseFromSubject(it) }
            .distinctBy { it.url }
        val pager = (tryParseJson<Map<String, Any?>>(raw)?.get("data") as? Map<*, *>)
            ?.get("pager") as? Map<*, *>
        val hasNext = (pager?.get("hasMore") as? Boolean) ?: items.isNotEmpty()
        newSearchResponseList(items, hasNext && items.isNotEmpty())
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

    private val baseHeaders = mapOf(
        "Accept" to "application/json",
        "User-Agent" to USER_AGENT,
        "X-Client-Info" to "{\"timezone\":\"Asia/Jakarta\"}"
    )

    private fun clientTimeToken(): String {
        val ts = (System.currentTimeMillis() / 1000).toInt()
        val rev = ts.toString().reversed()
        val md5 = MessageDigest.getInstance("MD5").digest(rev.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return "$ts,$md5"
    }

    private suspend fun apiGet(path: String): String {
        return app.get("$apiBase$path", headers = baseHeaders).text
    }

    private suspend fun apiPost(path: String, data: String): String {
        val headers = baseHeaders + mapOf(
            "Content-Type" to "application/json",
            "Authorization" to "",
            "X-Request-Lang" to "en",
            "X-Client-Token" to clientTimeToken()
        )
        return app.post("$apiBase$path", json = JsonAsString(data), headers = headers, referer = "$mainUrl/").text
    }

    private suspend fun getBearerToken(): String {
        bearerToken?.let { return it }
        val headers = baseHeaders + mapOf(
            "Authorization" to "",
            "X-Request-Lang" to "en",
            "X-Client-Token" to clientTimeToken()
        )
        val resp = app.get("$apiBase/wefeed-h5api-bff/home?host=themoviebox.org", headers = headers, referer = "$mainUrl/")
        val xUser = resp.headers["x-user"] ?: ""
        val token = tryParseJson<Map<String, Any?>>(xUser)?.get("token")?.toString()
        if (!token.isNullOrBlank()) {
            bearerToken = token
        }
        return bearerToken ?: ""
    }

    private suspend fun apiGetWithToken(path: String): String {
        val headers = baseHeaders + mapOf(
            "Authorization" to "",
            "X-Request-Lang" to "en",
            "X-Client-Token" to clientTimeToken()
        )
        return app.get("$apiBase$path", headers = headers, referer = "$mainUrl/").text
    }

    private suspend fun tokenGet(path: String): String {
        return app.get("$mainUrl$path", headers = baseHeaders).text
    }

    private fun detailPathFromUrl(url: String): String {
        return url.substringBefore("?").substringAfterLast("/")
    }

    private fun toTvType(subjectType: Int?): TvType = when (subjectType) {
        2 -> TvType.Anime
        3 -> TvType.TvSeries
        else -> TvType.Movie
    }

    private fun toInt(v: Any?): Int? = when (v) {
        is Int -> v
        is Long -> v.toInt()
        is Double -> v.toInt()
        is Float -> v.toInt()
        is String -> v.toIntOrNull()
        else -> null
    }

    private fun toSubjectList(raw: String): List<Map<String, Any?>> {
        val root = tryParseJson<Map<String, Any?>>(raw) ?: return emptyList()
        val data = root["data"] as? Map<*, *> ?: return emptyList()
        val list = (data["subjectList"] ?: data["items"]) as? List<*> ?: return emptyList()
        return list.mapNotNull { item ->
            (item as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value }
        }
    }

    private fun toSearchResponseFromSubject(s: Map<String, Any?>): SearchResponse? {
        val path = s["detailPath"]?.toString()?.ifBlank { null } ?: return null
        val title = s["title"]?.toString()?.ifBlank { null } ?: return null
        val subjectType = toInt(s["subjectType"])
        val tvType = toTvType(subjectType)
        val cover = (s["cover"] as? Map<*, *>)?.get("url")?.toString()
        val imdbRating = s["imdbRatingValue"]?.toString()?.toDoubleOrNull()

        return when (tvType) {
            TvType.TvSeries -> newTvSeriesSearchResponse(title, "$mainUrl/moviesDetail/$path", TvType.TvSeries) {
                this.posterUrl = cover
                this.score = Score.from10(imdbRating)
            }
            TvType.Anime -> newAnimeSearchResponse(title, "$mainUrl/moviesDetail/$path", TvType.Anime) {
                this.posterUrl = cover
                this.score = Score.from10(imdbRating)
            }
            else -> newMovieSearchResponse(title, "$mainUrl/moviesDetail/$path", TvType.Movie) {
                this.posterUrl = cover
                this.score = Score.from10(imdbRating)
            }
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val subjects = if (request.data.startsWith("filter:")) {
            val f = request.data.removePrefix("filter:").split("|")
            val channelId = f[0]
            val classify = f[1]
            val country = f[2]
            val genre = f[3]
            val sort = f[4]
            val yearRaw = f[5]
            val types = f.getOrElse(6) { "1,2" }
            val year = if (yearRaw == "now") java.util.Calendar.getInstance().get(java.util.Calendar.YEAR).toString() else yearRaw
            val allowed = types.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
            val body = """{"channelId":$channelId,"classify":"$classify","country":"$country","genre":"$genre","sort":"$sort","year":"$year","payType":"All","page":$page,"perPage":24}"""
            toSubjectList(apiPost("/wefeed-h5api-bff/subject/filter", body))
                .filter { toInt(it["subjectType"]) in allowed }
        } else {
            val rankingId = request.data.removePrefix("rank:")
            toSubjectList(apiGetWithToken("/wefeed-h5api-bff/ranking-list/content?id=$rankingId&page=$page&perPage=12"))
        }
        val items = subjects
            .mapNotNull { toSearchResponseFromSubject(it) }
            .distinctBy { it.url }

        return newHomePageResponse(request.name, items)
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val token = getBearerToken()
        if (token.isNotBlank()) {
            val headers = baseHeaders + mapOf(
                "Content-Type" to "application/json",
                "Authorization" to "Bearer $token",
                "X-Request-Lang" to "en"
            )
            val allItems = mutableListOf<Map<String, Any?>>()
            var page = 1
            val maxPages = 10
            var hasMore = true

            while (page <= maxPages && hasMore) {
                val body = """{"keyword":"$query","page":$page,"perPage":28,"subjectType":0}"""
                val raw = app.post("$apiBase/wefeed-h5api-bff/subject/search", json = JsonAsString(body), headers = headers, referer = "$mainUrl/").text
                val root = tryParseJson<Map<String, Any?>>(raw)
                val data = root?.get("data") as? Map<*, *> ?: break
                val pager = data["pager"] as? Map<*, *>
                hasMore = pager?.get("hasMore") as? Boolean ?: false
                val items = data["items"] as? List<*> ?: emptyList<Any>()
                if (items.isEmpty()) break
                allItems.addAll(items.mapNotNull { item ->
                    (item as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value }
                })
                page++
            }

            if (allItems.isNotEmpty()) {
                return allItems
                    .distinctBy { it["detailPath"]?.toString() }
                    .filter { it["detailPath"]?.toString()?.isNotBlank() == true }
                    .mapNotNull { toSearchResponseFromSubject(it) }
            }
        }

        val pools = mainPage.filter { it.data.startsWith("rank:") }.flatMap { page ->
            val r = apiGetWithToken("/wefeed-h5api-bff/ranking-list/content?id=${page.data.removePrefix("rank:")}&page=1&perPage=20")
            toSubjectList(r)
        }

        return pools
            .distinctBy { it["detailPath"]?.toString() }
            .filter { (it["title"]?.toString() ?: "").contains(query, ignoreCase = true) }
            .mapNotNull { toSearchResponseFromSubject(it) }
    }

    private suspend fun fetchDetailData(detailPath: String): Map<*, *>? {
        try {
            val raw = apiGetWithToken("/wefeed-h5api-bff/detail?detailPath=$detailPath")
            val data = tryParseJson<Map<String, Any?>>(raw)?.get("data") as? Map<*, *>
            if (data != null && data["subject"] is Map<*, *>) return data
        } catch (_: Exception) {}

        return try {
            val fallbackRaw = app.get(
                "$playApiBase/wefeed-h5-bff/web/subject/detail?detailPath=$detailPath",
                headers = baseHeaders + mapOf("Referer" to "https://123movienow.cc/")
            ).text
            val fallbackData = tryParseJson<Map<String, Any?>>(fallbackRaw)?.get("data") as? Map<*, *>
            if (fallbackData != null && fallbackData["subject"] is Map<*, *>) fallbackData else null
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun load(url: String): LoadResponse {
        val detailPath = detailPathFromUrl(url)
        val data = fetchDetailData(detailPath) ?: throw ErrorLoadingException("Missing data")
        val subject = data["subject"] as? Map<*, *> ?: throw ErrorLoadingException("Missing subject")
        val resource = data["resource"] as? Map<*, *>

        val title = subject["title"]?.toString() ?: throw ErrorLoadingException("Title not found")
        val subjectId = subject["subjectId"]?.toString().orEmpty()
        val tvType = toTvType(toInt(subject["subjectType"]))
        val imdbRating = subject["imdbRatingValue"]?.toString()?.toDoubleOrNull()
        val plot = subject["description"]?.toString()
        val poster = (subject["cover"] as? Map<*, *>)?.get("url")?.toString()
        val tags = subject["genre"]?.toString()?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        val year = subject["releaseDate"]?.toString()?.take(4)?.toIntOrNull()
        val dubs = (subject["dubs"] as? List<*>)?.mapNotNull { it as? Map<*, *> }.orEmpty()

        val seasons = (resource?.get("seasons") as? List<*>)
            ?.mapNotNull { it as? Map<*, *> }
            .orEmpty()

        val isSeriesLike = seasons.isNotEmpty() && (toInt(seasons.first()["maxEp"]) ?: 0) > 1

        if (isSeriesLike) {
            val episodes = mutableListOf<Episode>()

            val primaryDubs = dubs.filter { it["type"] as? Int == 5 || it["type"] as? Int == 0 }
            val primaryDub = primaryDubs.firstOrNull()
            val dubSubjectId = primaryDub?.get("subjectId")?.toString() ?: subjectId

            seasons.forEach { s ->
                val seasonNo = toInt(s["se"]) ?: return@forEach
                val allEp = s["allEp"]?.toString()
                val eps = if (!allEp.isNullOrBlank()) {
                    allEp.split(',').mapNotNull { it.trim().toIntOrNull() }
                } else {
                    val max = toInt(s["maxEp"]) ?: 0
                    (1..max).toList()
                }

                eps.forEach { ep ->
                    episodes.add(newEpisode("$mainUrl/moviesDetail/$detailPath?sid=$dubSubjectId&se=$seasonNo&ep=$ep") {
                        this.season = seasonNo
                        this.episode = ep
                        this.name = "Episode $ep"
                    })
                }
            }

            return newTvSeriesLoadResponse(title, url, tvType, episodes) {
                this.posterUrl = poster
                this.plot = plot
                this.tags = tags
                this.year = year
                this.score = Score.from10(imdbRating)
            }
        }

        val firstSeason = seasons.firstOrNull()
        val defaultSe = toInt(firstSeason?.get("se")) ?: 0
        val defaultEp = if ((toInt(firstSeason?.get("maxEp")) ?: 0) >= 1) 1 else 0

        return newMovieLoadResponse(title, url, tvType, "$mainUrl/movies/$detailPath?id=$subjectId&type=/movie/detail&detailSe=$defaultSe&detailEp=$defaultEp&lang=en") {
            this.posterUrl = poster
            this.plot = plot
            this.tags = tags
            this.year = year
            this.score = Score.from10(imdbRating)
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val detailPath = detailPathFromUrl(data)
        val sid = Regex("[?&](sid|id)=([^&]+)").find(data)?.groupValues?.getOrNull(2)
        var se = Regex("[?&](?:se|detailSe)=(\\d+)").find(data)?.groupValues?.getOrNull(1) ?: "0"
        var ep = Regex("[?&](?:ep|detailEp)=(\\d+)").find(data)?.groupValues?.getOrNull(1) ?: "0"

        val detData = fetchDetailData(detailPath)
        val detSubject = detData?.get("subject") as? Map<*, *>
        val detResource = detData?.get("resource") as? Map<*, *>

        val subjectId = if (!sid.isNullOrBlank()) sid else detSubject?.get("subjectId")?.toString().orEmpty()
        if (subjectId.isBlank()) return false

        if (se == "0" && ep == "0") {
            val rSeasons = (detResource?.get("seasons") as? List<*>)?.mapNotNull { it as? Map<*, *> }.orEmpty()
            val firstS = rSeasons.firstOrNull()
            if (firstS != null && (toInt(firstS["se"]) ?: 0) >= 1) {
                se = (toInt(firstS["se"]) ?: 1).toString()
                ep = if ((toInt(firstS["maxEp"]) ?: 0) >= 1) "1" else "0"
            }
        }

        val dubs = (detSubject?.get("dubs") as? List<*>)
            ?.mapNotNull { it as? Map<*, *> }
            .orEmpty()

        val allDubs = dubs.ifEmpty {
            listOf(mapOf<String, Any?>("subjectId" to subjectId, "lanName" to "Original"))
        }

        var found = false
        val seenSubs = mutableSetOf<String>()

        for (dub in allDubs) {
            val dubId = dub["subjectId"]?.toString() ?: continue
            val dubName = dub["lanName"]?.toString() ?: "Unknown"

            val tryConfigs = mutableListOf(Pair(se, ep))
            if (se == "0" && ep == "0") {
                tryConfigs.add(Pair("1", "1"))
            } else {
                tryConfigs.add(Pair("0", "0"))
            }

            for ((curSe, curEp) in tryConfigs) {
                val spaReferer = "https://123movienow.cc/spa/videoPlayPage/movies/$detailPath?id=$dubId&type=/movie/detail&detailSe=$curSe&detailEp=$curEp&lang=en"
                val headers = mapOf(
                    "Accept" to "application/json",
                    "User-Agent" to USER_AGENT,
                    "X-Client-Info" to "{\"timezone\":\"Asia/Jakarta\"}",
                    "X-Vip-Restrict" to "0",
                    "Referer" to spaReferer
                )

                val playRaw = try {
                    app.get(
                        "$playApiBase/wefeed-h5-bff/web/subject/play?subjectId=$dubId&se=$curSe&ep=$curEp&detail_path=$detailPath",
                        headers = headers
                    ).text
                } catch (_: Exception) {
                    continue
                }

                val playRoot = tryParseJson<Map<String, Any?>>(playRaw) ?: continue
                val playData = playRoot["data"] as? Map<*, *> ?: continue
                val hasResource = playData["hasResource"] as? Boolean ?: false
                if (!hasResource) continue

                val streams = (playData["streams"] as? List<*>)?.mapNotNull { it as? Map<*, *> }.orEmpty()
                val hls = (playData["hls"] as? List<*>)?.mapNotNull { it as? Map<*, *> }.orEmpty()
                val dash = (playData["dash"] as? List<*>)?.mapNotNull { it as? Map<*, *> }.orEmpty()
                val all = streams + hls + dash
                if (all.isEmpty()) continue

                var dubFound = false
                all.forEach { item ->
                    val u = item["url"]?.toString()?.takeIf { it.startsWith("http") } ?: return@forEach
                    val res = item["resolutions"]?.toString()

                    val label = if (dubs.isNotEmpty()) "$dubName ${res ?: "Auto"}" else "${res ?: "Auto"}"

                    val q = when {
                        (res ?: "").contains("1080") || u.contains("1080", true) -> Qualities.P1080.value
                        (res ?: "").contains("720") || u.contains("720", true) -> Qualities.P720.value
                        (res ?: "").contains("480") || u.contains("480", true) -> Qualities.P480.value
                        (res ?: "").contains("360") || u.contains("360", true) -> Qualities.P360.value
                        else -> Qualities.Unknown.value
                    }

                    callback(newExtractorLink(name, label, u) {
                        this.quality = q
                        this.referer = "https://123movienow.cc/"
                    })
                    found = true
                    dubFound = true
                }

                val captionStreamId = all.firstNotNullOfOrNull { it["id"]?.toString()?.takeIf { id -> id.isNotBlank() } }
                if (dubFound && captionStreamId != null) {
                    try {
                        val capRaw = app.get(
                            "$playApiBase/wefeed-h5-bff/web/subject/caption?format=MP4&id=$captionStreamId&subjectId=$dubId&detail_path=$detailPath",
                            headers = headers
                        ).text
                        val capRoot = tryParseJson<Map<String, Any?>>(capRaw)
                        val capData = capRoot?.get("data") as? Map<*, *>
                        val captions = capData?.get("captions") as? List<*>
                        captions?.forEach { cap ->
                            val capMap = cap as? Map<*, *> ?: return@forEach
                            val capUrl = capMap["url"]?.toString()?.takeIf { it.isNotBlank() } ?: return@forEach
                            val capLang = capMap["lanName"]?.toString() ?: capMap["lan"]?.toString() ?: "Unknown"
                            if (seenSubs.add(capUrl)) {
                                subtitleCallback(newSubtitleFile(capLang, capUrl))
                            }
                        }
                    } catch (_: Exception) {}
                }

                if (dubFound) break
            }
        }

        return found
    }
}