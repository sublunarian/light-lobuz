package com.sublunar.amp.source.qobuz

import com.sublunar.amp.data.Album
import com.sublunar.amp.data.ArtistRef
import com.sublunar.amp.data.Catalogue
import com.sublunar.amp.data.CatalogueArtist
import com.sublunar.amp.data.CatalogueFilter
import com.sublunar.amp.data.CatalogueHit
import com.sublunar.amp.data.CatalogueLibrary
import com.sublunar.amp.data.CataloguePage
import com.sublunar.amp.data.CatalogueProfile
import com.sublunar.amp.data.CatalogueServer
import com.sublunar.amp.data.LikeTarget
import com.sublunar.amp.data.MusicFolder
import com.sublunar.amp.data.MusicServer
import com.sublunar.amp.data.RADIO_LENGTH
import com.sublunar.amp.data.Playlist
import com.sublunar.amp.data.Starred
import com.sublunar.amp.data.StreamFormat
import com.sublunar.amp.data.TimelineState
import com.sublunar.amp.data.KnownStream
import com.sublunar.amp.data.Track
import com.sublunar.amp.data.isReorderOf
import com.sublunar.amp.data.placementMoves
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.source.ServerHttp
import com.sublunar.amp.source.serverJson
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * One Qobuz account, as a library: its favorites and its playlists.
 *
 * The library is what the account has favorited — albums, the albums of
 * favorited tracks, so those tracks have somewhere to live — and every album
 * whole. Streams are asked for at play time, since Qobuz's file URLs expire,
 * and every play is reported back as the web player reports it.
 */
class QobuzClient(
    token: String,
    private val userId: String,
) : MusicServer, CatalogueServer {

    private val http = ServerHttp()
    private val api = QobuzApi(http, token)

    override fun close() = http.close()

    /** Cheap, and needs the account: an expired sign-in answers 401 here. */
    override suspend fun ping() {
        api.get("favorite/getUserFavoriteIds", quick = true)
    }

    // --- Library ---------------------------------------------------------------

    /** One library per account: Qobuz has no shelves to choose between. */
    override suspend fun getMusicFolders(): List<MusicFolder> = emptyList()

    override suspend fun getAllAlbums(musicFolderId: String?): List<Album> {
        // A sync is the network back: plays that couldn't be reported go now.
        QobuzOutbox.flush(userId, ::deliver)
        QobuzKeyStore.recheck()
        val favorites = favorites()
        val liked = favorites.albums.map { it.toAlbum(liked = true) }
        val likedIds = liked.mapTo(HashSet()) { it.id }
        val ofLikedTracks = favorites.tracks.mapNotNull { it.album }
            .filter { it.id.isNotBlank() && it.id !in likedIds }
            .map { it.toAlbum(liked = false) }
        return (liked + ofLikedTracks).distinctBy { it.id }
    }

    /** The whole album. Since July 2026 Qobuz lists an album's tracks only when asked for a page of them. */
    override suspend fun getAlbumTracks(albumId: String): List<Track> {
        val tracks = mutableListOf<Track>()
        var offset = 0
        do {
            val album = serverJson.decodeFromString<QobuzAlbum>(
                api.get("album/get", listOf("album_id" to albumId, "offset" to "$offset", "limit" to "$ALBUM_PAGE")),
            )
            val page = album.tracks ?: break
            tracks += page.items.filter { it.playable }.map { it.toTrack(onAlbum = album) }
            offset += page.items.size
        } while (page.items.isNotEmpty() && offset < page.total)
        return tracks
    }

    override suspend fun getStarred(musicFolderId: String?): Starred {
        val favorites = favorites()
        return Starred(
            songIds = favorites.tracks.mapTo(HashSet()) { it.id.toString() },
            albumIds = favorites.albums.mapTo(HashSet()) { it.id },
            artistNames = favorites.artists.mapNotNullTo(HashSet()) { it.name },
        )
    }

    /** The followed artists, and those of favorited albums: the ones a like can name. */
    override suspend fun getArtistIndex(musicFolderId: String?): List<ArtistRef> {
        val favorites = favorites()
        val artists = favorites.artists + favorites.albums.mapNotNull { it.artist }
        return artists.filter { it.id != 0L && !it.name.isNullOrBlank() }
            .distinctBy { it.id }
            .map { ArtistRef(id = it.id.toString(), name = it.name.orEmpty(), imageId = it.image?.large) }
    }

    override suspend fun setLiked(target: LikeTarget, id: String, liked: Boolean) {
        val field = when (target) {
            LikeTarget.SONG -> "track_ids"
            LikeTarget.ALBUM -> "album_ids"
            LikeTarget.ARTIST -> "artist_ids"
        }
        api.postForm(if (liked) "favorite/create" else "favorite/delete", form = listOf(field to id))
        favoritesLock.withLock { favoritesRead = null }
        Catalogue.libraryChanged()
    }

    override suspend fun getPlaylists(): List<Playlist> = userPlaylists().map { it.toPlaylist(userId) }

    private suspend fun userPlaylists(): List<QobuzPlaylist> {
        val playlists = mutableListOf<QobuzPlaylist>()
        var offset = 0
        do {
            val page = serverJson.decodeFromString<QobuzUserPlaylists>(
                api.get("playlist/getUserPlaylists", listOf("offset" to "$offset", "limit" to "$LIST_PAGE")),
            ).playlists ?: break
            playlists += page.items
            offset += page.items.size
        } while (page.items.isNotEmpty() && offset < page.total)
        return playlists
    }

    override suspend fun getPlaylistTracks(id: String): List<Track> =
        playlistEntries(id).filter { it.playable }.map { it.toTrack() }

    /** Everything in a playlist as Qobuz holds it, in order, the entries that won't play included. */
    private suspend fun playlistEntries(id: String): List<QobuzTrack> {
        val tracks = mutableListOf<QobuzTrack>()
        var offset = 0
        do {
            val playlist = serverJson.decodeFromString<QobuzPlaylist>(
                api.get(
                    "playlist/get",
                    listOf("playlist_id" to id, "extra" to "tracks", "offset" to "$offset", "limit" to "$LIST_PAGE"),
                ),
            )
            val page = playlist.tracks ?: break
            tracks += page.items
            offset += page.items.size
        } while (page.items.isNotEmpty() && offset < page.total)
        return tracks
    }

    // --- Playlist edits, as the web player makes them ------------------------------

    /** Private, as a new playlist in Qobuz's own apps starts; [songIds] added once it is made. */
    override suspend fun createPlaylist(name: String, songIds: List<String>): String? {
        val made = serverJson.decodeFromString<QobuzPlaylist>(
            api.postForm(
                "playlist/create",
                form = listOf("name" to name.trim(), "description" to "", "is_public" to "false", "is_collaborative" to "false"),
            ),
        )
        val id = made.id.takeIf { it != 0L }?.toString()
        if (songIds.isNotEmpty()) {
            id ?: throw QobuzException("Qobuz made the playlist without saying which, so its songs weren't added", null)
            addToPlaylist(id, songIds)
        }
        return id
    }

    /** The rest sent back as it was: Qobuz's update takes the whole description and sharing with the name. */
    override suspend fun renamePlaylist(id: String, name: String) {
        val now = serverJson.decodeFromString<QobuzPlaylist>(api.get("playlist/get", listOf("playlist_id" to id)))
        api.postForm(
            "playlist/update",
            form = listOf(
                "playlist_id" to id,
                "name" to name.trim(),
                "description" to now.description.orEmpty(),
                "is_public" to "${now.isPublic}",
                "is_collaborative" to "${now.isCollaborative}",
            ),
        )
    }

    /** The account's own is deleted; another listener's, followed, is unfollowed: Qobuz deletes only its owner's. */
    override suspend fun deletePlaylist(id: String) {
        val owner = serverJson.decodeFromString<QobuzPlaylist>(api.get("playlist/get", listOf("playlist_id" to id))).owner
        val path = if (owner != null && owner.id.toString() != userId) "playlist/unsubscribe" else "playlist/delete"
        api.postForm(path, form = listOf("playlist_id" to id))
    }

    /** A song already in the playlist is added again, as on every other server. */
    override suspend fun addToPlaylist(id: String, songIds: List<String>) {
        api.postForm(
            "playlist/addTracks",
            form = listOf("playlist_id" to id, "track_ids" to songIds.joinToString(","), "no_duplicate" to "false"),
        )
    }

    override suspend fun playlistIdsPerRequest(): Int = PLAYLIST_ADD_MAX

    /**
     * Qobuz removes entries by their own ids, so the positions are read
     * against the playlist as it stands now, the songs that won't play left
     * out as [getPlaylistTracks] leaves them, and each checked for the song
     * the caller saw there.
     */
    override suspend fun removeFromPlaylistAt(id: String, at: Map<Int, String>): Boolean {
        if (at.isEmpty()) return true
        val shown = playlistEntries(id).filter { it.playable }
        val entryIds = at.map { (index, songId) ->
            shown.getOrNull(index)?.takeIf { it.id.toString() == songId }?.playlistTrackId ?: return false
        }
        api.postForm("playlist/deleteTracks", form = listOf("playlist_id" to id, "playlist_track_ids" to entryIds.joinToString(",")))
        return true
    }

    /**
     * One move at a time, the fewest that make the order, each putting an
     * entry before a place in the list as it stands. Read once more after, as
     * a move a place off would otherwise pass for the order asked.
     */
    override suspend fun reorderPlaylist(id: String, orderedSongIds: List<String>): Boolean {
        val all = playlistEntries(id)
        // Qobuz's places count the entries this app doesn't show: with any, the order can't be the one asked.
        if (all.any { !it.playable }) return false
        if (!isReorderOf(orderedSongIds, all.map { it.id.toString() })) return false
        val entries = all.map { it.playlistTrackId ?: return false }
        // A song twice is two entries: its copies handed out in their order.
        val pool = all.indices.groupBy({ all[it].id.toString() }, { entries[it] }).mapValues { ArrayDeque(it.value) }
        val wanted = orderedSongIds.map { pool.getValue(it).removeFirst() }
        val local = entries.toMutableList()
        var moved = false
        for ((entry, after) in placementMoves(entries, wanted)) {
            val to = if (after == null) 0 else local.indexOf(after) + 1
            if (local.getOrNull(to) == entry) continue
            // Counted from 1, the moved entry still in its old place: the web player's own sum.
            api.postForm(
                "playlist/updateTracksPosition",
                form = listOf("playlist_id" to id, "playlist_track_ids" to "$entry", "insert_before" to "${to + 1}"),
            )
            local.remove(entry)
            local.add(if (after == null) 0 else local.indexOf(after) + 1, entry)
            moved = true
        }
        if (!moved) return true
        return playlistEntries(id).map { it.id.toString() } == orderedSongIds
    }

    // --- Favorites, read once for a sync's several questions --------------------

    private class Favorites(
        val albums: List<QobuzAlbum>,
        val tracks: List<QobuzTrack>,
        val artists: List<QobuzArtist>,
        val labels: List<QobuzLabel>,
    )

    private val favoritesLock = Mutex()
    private var favoritesRead: Pair<Long, Favorites>? = null

    private suspend fun favorites(): Favorites = favoritesLock.withLock {
        favoritesRead?.takeIf { System.currentTimeMillis() - it.first < FAVORITES_FRESH_MS }?.let { return it.second }
        val read = Favorites(
            albums = favoritePages("albums") { it.albums },
            tracks = favoritePages("tracks") { it.tracks },
            artists = favoritePages("artists") { it.artists },
            // Followed labels are the library home's alone: a failure there costs nothing else.
            labels = runCatching { favoritePages("labels") { it.labels } }.getOrDefault(emptyList()),
        )
        favoritesRead = System.currentTimeMillis() to read
        read
    }

    private suspend fun <T> favoritePages(
        type: String,
        endpoint: String = "favorite/getUserFavorites",
        pick: (QobuzFavorites) -> QobuzPage<T>?,
    ): List<T> {
        val items = mutableListOf<T>()
        var offset = 0
        do {
            val page = pick(
                serverJson.decodeFromString<QobuzFavorites>(
                    api.get(endpoint, listOf("type" to type, "offset" to "$offset", "limit" to "$LIST_PAGE")),
                ),
            ) ?: break
            items += page.items
            offset += page.items.size
        } while (page.items.isNotEmpty() && offset < page.total)
        return items
    }

    // --- Media -----------------------------------------------------------------

    /**
     * Not an address yet: what to ask Qobuz for when the stream is opened —
     * see [resolveStreamUrl]. Qobuz's own addresses expire, and a queue lives
     * for hours.
     */
    override fun streamUrl(
        track: Track,
        format: StreamFormat,
        timeOffsetSeconds: Int,
        estimateContentLength: Boolean,
        sessionId: String?,
    ): String = "$STREAM_SCHEME${track.id}/${formatId(format)}"

    override val resolvesStreams: Boolean get() = true

    // Qobuz's files, as they are, with byte ranges: a speaker needs no probe,
    // which the address above couldn't answer anyway.
    override fun knownStream(track: Track, format: StreamFormat): KnownStream =
        KnownStream(mime = if (formatId(format) == MP3_320) "audio/mpeg" else "audio/flac", ranges = true)

    override suspend fun resolveStreamUrl(url: String, fresh: Boolean): String {
        val (trackId, format) = url.removePrefix(STREAM_SCHEME).split('/').let { it[0] to it[1].toInt() }
        return QobuzStreams.address(trackId, format, fresh) {
            serverJson.decodeFromString<QobuzFileUrl>(
                api.signedGet(
                    "track",
                    "getFileUrl",
                    listOf("track_id" to trackId, "format_id" to "$format", "intent" to "stream"),
                ),
            )
        }
    }

    override fun coverArtUrl(coverArtId: String?): String? = coverArtId

    /** Qobuz keeps each cover at a few fixed sizes, named in the file: the smallest that covers [maxSizePx]. */
    override fun coverArtUrl(coverArtId: String?, maxSizePx: Int): String? {
        coverArtId ?: return null
        val size = COVER_SIZES.firstOrNull { it >= maxSizePx } ?: COVER_SIZES.last()
        return COVER_SIZE.replace(coverArtId) { "_$size.${it.groupValues[2]}" }
    }

    /** A Qobuz cover's address names the release, which a new picture would replace. */
    override fun coverIdVersioned(coverArtId: String): Boolean = true

    // --- Catalogue ---------------------------------------------------------------

    override suspend fun searchCatalogue(query: String, filter: CatalogueFilter, offset: Int): CataloguePage {
        val params = buildList {
            add("query" to query)
            searchType(filter)?.let { add("type" to it) }
            add("offset" to "$offset")
            add("limit" to "$SEARCH_PAGE")
        }
        val (hits, total) = serverJson.decodeFromString<QobuzSearch>(api.get("catalog/search", params)).toHits(filter, userId)
        Catalogue.keep(hits.mapNotNull { (it as? CatalogueHit.OfRelease)?.album })
        // Top Results is one page; the rest page on, by Qobuz's count, whatever was left out of this one.
        val next = (offset + SEARCH_PAGE).takeIf { filter != CatalogueFilter.TOP && it < total }
        return CataloguePage(hits, next)
    }

    override suspend fun catalogueAlbum(id: String): Album? {
        Catalogue.album(id)?.let { return it }
        val album = serverJson.decodeFromString<QobuzAlbum>(
            api.get("album/get", listOf("album_id" to id, "offset" to "0", "limit" to "1")),
        )
        if (album.id.isBlank()) return null
        return album.toAlbum(liked = false).also { Catalogue.keep(listOf(it)) }
    }

    override suspend fun catalogueArtist(id: String): CatalogueProfile = coroutineScope {
        val similar = async { similarArtists(id, SIMILAR_ARTISTS) }
        val awarded = async { awardedReleases(id) }
        val page = serverJson.decodeFromString<QobuzArtistPage>(
            api.get("artist/page", listOf("artist_id" to id, "sort" to "relevant")),
        )
        page.toPage(similar.await(), awarded.await()).also { profile ->
            // Followed from this page by name, as the library follows: this one, not another of the name.
            if (profile.name.isNotBlank()) artistIds[profile.name] = id
            Catalogue.keep(profile.sections.flatMap { it.albums } + profile.awarded?.albums.orEmpty() + listOfNotNull(profile.latest))
        }
    }

    override suspend fun catalogueReleases(artistId: String, key: String): List<Album> {
        val all = ArrayList<QobuzPageAlbum>()
        do {
            val page = releaseList(artistId, key, offset = all.size, limit = RELEASES_PAGE)
            all += page.items
        } while (page.hasMore && page.items.isNotEmpty() && all.size < RELEASES_MAX)
        return QobuzReleaseList(items = all).toAlbums().also { Catalogue.keep(it) }
    }

    override suspend fun catalogueSimilarArtists(artistId: String): List<CatalogueArtist> =
        similarArtists(artistId, SIMILAR_ARTISTS_ALL)

    /** One page of an artist's releases of one type, newest first. */
    private suspend fun releaseList(artistId: String, type: String, offset: Int, limit: Int): QobuzReleaseList =
        serverJson.decodeFromString<QobuzReleaseList>(
            api.get(
                "artist/getReleasesList",
                listOf(
                    "artist_id" to artistId,
                    "release_type" to type,
                    "offset" to "$offset",
                    "limit" to "$limit",
                    "sort" to "release_date",
                    "order" to "desc",
                ),
            ),
        )

    /** The critics' picks among [artistId]'s releases, for their page; none when Qobuz won't say. */
    private suspend fun awardedReleases(artistId: String): List<QobuzPageAlbum> = try {
        releaseList(artistId, AWARDED_RELEASES, offset = 0, limit = AWARDED_SHOWN).items
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("AmpSync", "Qobuz critics' picks not read: ${e.logName()}")
        emptyList()
    }

    /** The artists Qobuz pairs with [id]'s, as its apps list them under an artist; none when it won't say. */
    private suspend fun similarArtists(id: String, limit: Int): List<CatalogueArtist> = try {
        serverJson.decodeFromString<QobuzSimilarArtists>(
            api.get("artist/getSimilarArtists", listOf("artist_id" to id, "limit" to "$limit", "offset" to "0")),
        ).artists?.items.orEmpty()
            .filter { it.id != 0L && !it.name.isNullOrBlank() }
            .map { it.toCatalogueArtist() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("AmpSync", "Qobuz similar artists not read: ${e.logName()}")
        emptyList()
    }

    /**
     * The artist's id by name: from the favorites first, where the library's
     * artists come from, then the catalogue's artists, only one named exactly so.
     */
    override suspend fun catalogueArtistId(name: String): String? {
        artistIds[name]?.let { return it }
        val favorites = favorites()
        val known = favorites.artists + favorites.albums.mapNotNull { it.artist } +
            favorites.tracks.flatMap { listOfNotNull(it.performer, it.album?.artist) }
        val id = known.firstOrNull { it.id != 0L && it.name.equals(name, ignoreCase = true) }?.id
            ?: serverJson.decodeFromString<QobuzSearch>(
                api.get("catalog/search", listOf("query" to name, "type" to "artists", "offset" to "0", "limit" to "$SEARCH_PAGE")),
            ).artists?.items.orEmpty().firstOrNull { it.id != 0L && it.name.equals(name, ignoreCase = true) }?.id
        return id?.toString()?.also { artistIds[name] = it }
    }

    private val artistIds = java.util.concurrent.ConcurrentHashMap<String, String>()

    override suspend fun catalogueLabel(id: String): CatalogueProfile {
        val page = serverJson.decodeFromString<QobuzLabelPage>(api.get("label/page", listOf("label_id" to id)))
        val all = runCatching {
            serverJson.decodeFromString<QobuzReleaseList>(
                api.get("label/getAlbums", listOf("label_id" to id, "offset" to "0", "limit" to "$RELEASES_PAGE")),
            ).items
        }.getOrDefault(emptyList())
        return page.toPage(all).also { Catalogue.keep(it.sections.flatMap { section -> section.albums }) }
    }

    /**
     * The library as Qobuz's apps list it, newest first: what was added, the
     * artists followed and those of what was added, and what is followed.
     */
    override suspend fun catalogueLibrary(): CatalogueLibrary {
        val favorites = favorites()
        val tracks = favorites.tracks.filter { it.playable }.sortedByDescending { it.favoritedAt ?: 0 }
        val releases = favorites.albums.filter { it.streamable }.sortedByDescending { it.favoritedAt ?: 0 }
        val followed = favorites.artists.sortedByDescending { it.favoritedAt ?: 0 }
        val labels = favorites.labels.sortedByDescending { it.favoritedAt ?: 0 }
        val trackRows = tracks.map { CatalogueHit.OfTrack(it.toTrack(liked = true)) to (it.favoritedAt ?: 0) }
        val releaseRows = releases.map { CatalogueHit.OfRelease(it.toAlbum(liked = true)) to (it.favoritedAt ?: 0) }
        Catalogue.keep(releaseRows.map { it.first.album })
        // An artist as recent as the latest thing of theirs added, or their following.
        val artists = (
            followed.map { it to (it.favoritedAt ?: 0) } +
                releases.mapNotNull { album -> album.artist?.let { it to (album.favoritedAt ?: 0) } } +
                tracks.mapNotNull { track -> (track.performer ?: track.album?.artist)?.let { it to (track.favoritedAt ?: 0) } }
            )
            .filter { it.first.id != 0L && !it.first.name.isNullOrBlank() }
            .sortedByDescending { it.second }
            .distinctBy { it.first.id }
            .map { it.first.toCatalogueArtist() }
        val following = (
            followed.map { CatalogueHit.OfArtist(it.toCatalogueArtist()) to (it.favoritedAt ?: 0) } +
                labels.map { CatalogueHit.OfLabel(it.toCatalogueLabel()) to (it.favoritedAt ?: 0) }
            ).sortedByDescending { it.second }.map { it.first }
        return CatalogueLibrary(
            tracks = trackRows.map { it.first.track },
            releases = releaseRows.map { it.first.album },
            artists = artists,
            favorites = (trackRows + releaseRows).sortedByDescending { it.second }.map { it.first },
            following = following,
        )
    }

    /**
     * As Qobuz's library opens, before a filter is picked: everything added
     * and followed, and the playlists, newest first. A playlist dates from its
     * subscribing, or its making when it is the account's own.
     */
    override suspend fun catalogueRecent(): List<CatalogueHit> = coroutineScope {
        val playlists = async { userPlaylists() }
        val library = catalogueLibrary()
        val favorites = favorites()
        val added = HashMap<String, Long>()
        favorites.tracks.forEach { added["tr-${it.id}"] = it.favoritedAt ?: 0 }
        favorites.albums.forEach { added["al-${it.id}"] = it.favoritedAt ?: 0 }
        favorites.artists.forEach { added["ar-${it.id}"] = it.favoritedAt ?: 0 }
        favorites.labels.forEach { added["lb-${it.id}"] = it.favoritedAt ?: 0 }
        val lists = playlists.await().map { playlist ->
            CatalogueHit.OfPlaylist(playlist.toPlaylist(userId), playlist.owner?.name.orEmpty())
                .also { added[it.key] = playlist.subscribedAt ?: playlist.createdAt }
        }
        (library.favorites + library.following + lists).sortedByDescending { added[it.key] ?: 0 }
    }

    /** What the account bought, as Qobuz's Purchases lists it: releases and tracks together, newest first. */
    override suspend fun cataloguePurchases(): List<CatalogueHit> = coroutineScope {
        val albums = async { favoritePages("albums", endpoint = PURCHASES) { it.albums } }
        val tracks = async { favoritePages("tracks", endpoint = PURCHASES) { it.tracks } }
        val favorites = favorites()
        val likedAlbums = favorites.albums.mapTo(HashSet()) { it.id }
        val likedTracks = favorites.tracks.mapTo(HashSet()) { it.id }
        val releaseRows = albums.await().filter { it.streamable }
            .map { CatalogueHit.OfRelease(it.toAlbum(liked = it.id in likedAlbums)) to (it.purchasedAt ?: 0) }
        val trackRows = tracks.await().filter { it.playable }
            .map { CatalogueHit.OfTrack(it.toTrack(liked = it.id in likedTracks)) to (it.purchasedAt ?: 0) }
        Catalogue.keep(releaseRows.map { it.first.album })
        (releaseRows + trackRows).sortedByDescending { it.second }.map { it.first }
    }

    // --- Radio ---------------------------------------------------------------------

    /** Qobuz's radio for one song — see [catalogueRadio]. */
    override suspend fun getSimilarSongs(songId: String): List<Track> =
        catalogueRadio(listOf(songId), exclude = listOf(songId), limit = RADIO_LENGTH)

    /**
     * What Qobuz's apps play once a queue runs out (dynamic/suggest). Each seed
     * goes with its artist, label and genre, read from the track, as the web
     * player sends them; the songs already heard are named so none comes back.
     */
    override suspend fun catalogueRadio(seeds: List<String>, exclude: Collection<String>, limit: Int): List<Track> {
        val tracks = coroutineScope { seeds.map { async { trackOf(it) } }.awaitAll() }.filterNotNull()
        if (tracks.isEmpty()) return emptyList()
        val body = buildJsonObject {
            put("limit", limit)
            putJsonArray("listened_tracks_ids") { exclude.toList().takeLast(RADIO_EXCLUDED).forEach { id -> id.toLongOrNull()?.let { add(it) } } }
            putJsonArray("track_to_analysed") {
                tracks.forEach { track ->
                    addJsonObject {
                        put("track_id", track.id)
                        put("artist_id", track.performer?.id ?: track.album?.artist?.id ?: 0L)
                        put("label_id", track.album?.label?.id ?: 0L)
                        put("genre_id", track.album?.genre?.id ?: 0L)
                    }
                }
            }
        }
        val answer = serverJson.decodeFromString<QobuzSuggestions>(api.postJson("dynamic/suggest", body.toString()))
        val excluded = exclude.toHashSet()
        return answer.tracks?.items.orEmpty()
            .filter { it.playable && it.id.toString() !in excluded }
            .distinctBy { it.id }
            .map { it.toTrack() }
    }

    /** One track's record, or null when Qobuz has none to give. */
    private suspend fun trackOf(id: String): QobuzTrack? = try {
        serverJson.decodeFromString<QobuzTrack>(api.get("track/get", listOf("track_id" to id))).takeIf { it.id != 0L }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("AmpSync", "Qobuz track not read for radio: ${e.logName()}")
        null
    }

    // --- Reporting plays ---------------------------------------------------------

    override suspend fun reportTimeline(
        sessionId: String,
        songId: String,
        state: TimelineState,
        positionMs: Long,
        durationMs: Long,
    ) {
        QobuzPlays.heard(sessionId, songId, state, positionMs, durationMs).forEach { send(it) }
    }

    /** Through the outbox: a report that can't go now is kept and sent again — see [QobuzOutbox]. */
    private suspend fun send(report: QobuzPlays.Report) {
        val now = System.currentTimeMillis()
        val pending = when (report) {
            is QobuzPlays.Report.Start -> {
                val events = buildJsonArray {
                    addJsonObject {
                        put("track_id", report.trackId.toLongOrNull() ?: 0L)
                        put("date", report.startedAtS)
                        put("user_id", userId.toLongOrNull() ?: 0L)
                        put("format_id", report.formatId)
                    }
                }
                QobuzOutbox.Pending(userId, REPORT_START, form = events.toString(), atMs = now)
            }
            is QobuzPlays.Report.End -> {
                val payload = buildJsonObject {
                    putJsonArray("events") {
                        addJsonObject {
                            put("blob", report.blob)
                            put("track_context_uuid", report.contextId)
                            put("start_stream", report.startedAtIso)
                            put("online", true)
                            put("local", false)
                            put("duration", report.listenedS)
                        }
                    }
                    putJsonObject("renderer_context") { put("software_version", SOFTWARE_VERSION) }
                }
                QobuzOutbox.Pending(userId, REPORT_END, json = payload.toString(), atMs = now)
            }
        }
        QobuzOutbox.send(pending, ::deliver)
    }

    private suspend fun deliver(report: QobuzOutbox.Pending) {
        when {
            report.form != null -> api.postForm(report.path, form = listOf("events" to report.form))
            report.json != null -> api.postJson(report.path, report.json)
        }
        Log.i("AmpSession", "Qobuz play ${if (report.path == REPORT_START) "start" else "end"} reported")
    }

    companion object {
        /** What [streamUrl] hands out: a track and a format, for the door to turn into Qobuz's address. */
        const val STREAM_SCHEME = "qobuz:"

        /** Qobuz's own numbers: MP3 at 320 kbps, and FLAC at CD quality — the most the LP3 can play. */
        fun formatId(format: StreamFormat): Int = if (format == StreamFormat.MP3) MP3_320 else FLAC_CD

        const val MP3_320 = 5
        const val FLAC_CD = 6

        private const val ALBUM_PAGE = 100
        private const val SEARCH_PAGE = 30
        private const val RELEASES_PAGE = 100
        private const val LIST_PAGE = 500
        private const val PURCHASES = "purchase/getUserPurchases"
        private const val PLAYLIST_ADD_MAX = 200
        private const val SIMILAR_ARTISTS = 10
        private const val SIMILAR_ARTISTS_ALL = 50

        /** An artist's releases of one type, at most: five pages. */
        private const val RELEASES_MAX = 500

        /** As many critics' picks as their row on the page shows before See All. */
        private const val AWARDED_SHOWN = 20

        /** The most songs a radio request names as heard: the latest of them. */
        private const val RADIO_EXCLUDED = 200
        private const val FAVORITES_FRESH_MS = 60_000L
        private const val SOFTWARE_VERSION = "Lobuz"
        private const val REPORT_START = "track/reportStreamingStart"
        private const val REPORT_END = "track/reportStreamingEndJson"
        private val COVER_SIZES = listOf(230, 600)
        private val COVER_SIZE = Regex("""_(\d+|max|org)\.(jpg|jpeg|png)$""")
    }
}

/**
 * Qobuz's file addresses, kept for the few minutes they stay good, so the
 * player's reads ahead and the door's pickups don't each ask again; and the
 * blob each came with, which the play is reported with afterwards.
 */
internal object QobuzStreams {
    private class Known(val url: String, val atMs: Long, val sample: Boolean)

    private val known = HashMap<String, Known>()
    private val blobs = object : LinkedHashMap<String, Pair<String, Int>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, Int>>?) = size > BLOBS_KEPT
    }

    suspend fun address(trackId: String, format: Int, fresh: Boolean, ask: suspend () -> QobuzFileUrl): String {
        val key = "$trackId/$format"
        if (!fresh) synchronized(this) { known[key] }?.takeIf { System.currentTimeMillis() - it.atMs < GOOD_FOR_MS }?.let { return it.url }
        val answer = ask()
        val url = answer.url?.takeIf { it.isNotBlank() }
            ?: throw QobuzException("Qobuz won't stream this track (${answer.restrictions.mapNotNull { it.code }.joinToString().ifEmpty { "no reason given" }})", 403)
        if (answer.sample) Log.i("AmpSession", "Qobuz offers only the 30-second preview of this track")
        synchronized(this) {
            known[key] = Known(url, System.currentTimeMillis(), answer.sample)
            answer.blob?.let { blobs[trackId] = it to (answer.formatId ?: format) }
        }
        return url
    }

    /** The blob and the format Qobuz last streamed [trackId] in, for its play report. */
    fun blobFor(trackId: String): Pair<String, Int>? = synchronized(this) { blobs[trackId] }

    private const val GOOD_FOR_MS = 10 * 60_000L
    private const val BLOBS_KEPT = 64
}

/**
 * Plays as Qobuz counts them, as its web player reports them: a start when a
 * song begins to sound, and an end for each stretch of it heard unbroken,
 * closed by a pause, a seek or the song's end. A song paused halfway is
 * counted when it is paused, not only if it is ever finished. Kept across
 * clients, so a client rebuilt mid-song still reports the end of a play
 * another one started.
 */
internal object QobuzPlays {
    sealed interface Report {
        data class Start(val trackId: String, val startedAtS: Long, val formatId: Int) : Report
        data class End(val blob: String, val contextId: String, val startedAtIso: String, val listenedS: Long) : Report
    }

    /** One stretch of a play, and the time it has sounded; a wait for the network doesn't count. */
    private class Stretch(val startedAtMs: Long) {
        var listenedMs = 0L
        var soundingSinceMs: Long? = null
    }

    private class Play(val trackId: String, val contextId: String) {
        var startSent = false
        var stretch: Stretch? = null
        var positionMs = 0L
        var positionAtMs = 0L
    }

    private val plays = HashMap<String, Play>()

    /** What to tell Qobuz now that session [sessionId] of [trackId] is in [state] at [positionMs], oldest first. */
    @Synchronized
    fun heard(
        sessionId: String,
        trackId: String,
        state: TimelineState,
        positionMs: Long,
        durationMs: Long,
        now: Long = System.currentTimeMillis(),
    ): List<Report> {
        val play = plays.getOrPut(sessionId) { Play(trackId, java.util.UUID.randomUUID().toString()) }
        val stretch = play.stretch
        // A seek while it sounds: the place moved further than the time that passed.
        val sounding = stretch?.soundingSinceMs
        val jumped = sounding != null && abs(positionMs - (play.positionMs + now - play.positionAtMs)) > SEEK_JUMP_MS
        if (stretch != null && sounding != null) {
            stretch.listenedMs += now - sounding
            stretch.soundingSinceMs = null
        }
        play.positionMs = positionMs
        play.positionAtMs = now
        val reports = mutableListOf<Report>()
        when (state) {
            TimelineState.PLAYING -> {
                if (!play.startSent) {
                    play.startSent = true
                    val format = QobuzStreams.blobFor(trackId)?.second ?: QobuzClient.FLAC_CD
                    reports += Report.Start(trackId, now / 1000, format)
                }
                if (jumped) end(play, durationMs)?.let { reports += it }
                (play.stretch ?: Stretch(now).also { play.stretch = it }).soundingSinceMs = now
            }
            // The stretch goes on once the sound comes back; the wait isn't listening.
            TimelineState.BUFFERING -> Unit
            TimelineState.PAUSED -> end(play, durationMs)?.let { reports += it }
            TimelineState.STOPPED -> {
                end(play, durationMs)?.let { reports += it }
                plays.remove(sessionId)
            }
        }
        return reports
    }

    /** The end of [play]'s stretch, if one was going and it was heard for a second or more. */
    private fun end(play: Play, durationMs: Long): Report.End? {
        val stretch = play.stretch ?: return null
        play.stretch = null
        val listened = stretch.listenedMs.coerceAtMost(durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE) / 1000
        if (!play.startSent || listened <= 0) return null
        val blob = QobuzStreams.blobFor(play.trackId)?.first
        if (blob == null) {
            Log.w("AmpSession", "Qobuz play not reported: no blob came with its stream")
            return null
        }
        return Report.End(blob, play.contextId, isoMillis(stretch.startedAtMs), listened)
    }

    /** The web player's own timestamps: UTC, always with the milliseconds, which Instant.toString() leaves out at .000. */
    internal fun isoMillis(atMs: Long): String = ISO_MILLIS.format(java.time.Instant.ofEpochMilli(atMs))

    private val ISO_MILLIS = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
        .withZone(java.time.ZoneOffset.UTC)

    /** Further than this from where the time passed would have the song is a seek; heartbeats come every 10 s. */
    private const val SEEK_JUMP_MS = 4_000L
}
