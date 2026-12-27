package com.callmetrinity.fuoco

import android.content.Context
import com.callmetrinity.fuoco.account.Account
import com.callmetrinity.fuoco.account.Api
import com.callmetrinity.fuoco.account.EncryptedSessionStore
import com.callmetrinity.fuoco.account.Synchronizer
import com.callmetrinity.fuoco.data.Backup
import com.callmetrinity.fuoco.data.DatabaseFactory
import com.callmetrinity.fuoco.data.Settings
import com.callmetrinity.fuoco.data.TrackRegistry
import com.callmetrinity.fuoco.db.FuocoDatabase
import com.callmetrinity.fuoco.history.PlaysRepository
import com.callmetrinity.fuoco.library.CoverStore
import com.callmetrinity.fuoco.library.FavoritesRepository
import com.callmetrinity.fuoco.library.LibraryRepository
import com.callmetrinity.fuoco.library.LibraryScanner
import com.callmetrinity.fuoco.library.MediaStoreReader
import com.callmetrinity.fuoco.loudness.LoudnessRepository
import com.callmetrinity.fuoco.player.PlaybackSession
import com.callmetrinity.fuoco.player.Player
import com.callmetrinity.fuoco.playlists.PlaylistsRepository
import com.callmetrinity.fuoco.soundmap.SoundMapRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Les objets qui vivent aussi longtemps que l'app. */
class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val database = FuocoDatabase(DatabaseFactory.driver(context))
    private val settings = Settings(database)
    private val registry = TrackRegistry(database)
    private val covers = CoverStore(File(context.cacheDir, "track-covers"))
    private val scanner =
        LibraryScanner(database, MediaStoreReader(context), covers, registry, Dispatchers.IO)

    val library = LibraryRepository(database, settings, scanner, covers, scope)
    val favorites = FavoritesRepository(database, scope)
    val playlists = PlaylistsRepository(database, registry, scope)
    val plays = PlaysRepository(database, registry)
    val loudness = LoudnessRepository(context, library.library, scope)
    val player = Player(context, scope, settings, PlaybackSession(settings), plays, loudness::gain)
    val backup = Backup(database, registry)
    val soundMap = SoundMapRepository(context, library.library, scope)

    val api = Api(BuildConfig.API_URL)
    val account = Account(database, api, EncryptedSessionStore(context), scope)
    val sync = Synchronizer(database, registry, api, account, scope)

    init {
        sync.start()
        loudness.start(player.state)
        scope.launch {
            val loaded = library.library.first { it.isLoaded }
            player.restore(loaded.byId)
        }
    }
}
