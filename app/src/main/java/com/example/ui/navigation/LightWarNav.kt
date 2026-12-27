package com.example.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.data.GameRepository
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.ui.arena.ArArenaScreen
import com.example.ui.auth.AuthScreen
import com.example.ui.home.HomeScreen
import com.example.ui.lobby.RoomLobbyScreen
import com.example.ui.viewmodel.ArenaViewModel
import com.example.ui.viewmodel.LobbyViewModel
import com.example.ui.viewmodel.RoomLobbyViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

object LightWarRoutes {
    const val HOME = "home"
    const val LOBBY = "lobby/{roomId}"
    const val ARENA = "arena/{roomId}"

    fun lobbyRoute(roomId: String) = "lobby/$roomId"
    fun arenaRoute(roomId: String) = "arena/$roomId"
}

@Composable
fun LightWarApp() {
    val auth = remember { Firebase.auth }
    var currentUser by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = auth.currentUser })
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedNavHost(
                currentUserId = uid,
                defaultDisplayName = user.displayName
            )
        }
    }
}

@Composable
private fun AuthenticatedNavHost(
    currentUserId: String,
    defaultDisplayName: String?
) {
    val navController = rememberNavController()
    val lobbyViewModel: LobbyViewModel = viewModel(
        key = "lobby_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                LobbyViewModel(GameRepository(db), currentUserId, defaultDisplayName)
            }
        }
    )
    var cachedProfile by remember {
        mutableStateOf(UserProfile(userId = currentUserId, callsign = defaultDisplayName?.substringBefore(" ") ?: "Pilot"))
    }

    NavHost(
        navController = navController,
        startDestination = LightWarRoutes.HOME
    ) {
        composable(LightWarRoutes.HOME) {
            HomeScreen(
                viewModel = lobbyViewModel,
                onLaunchSolo = { profile ->
                    cachedProfile = profile
                    navController.navigate(LightWarRoutes.arenaRoute(ArenaViewModel.SOLO_ROOM_ID))
                },
                onEnterRoom = { roomId ->
                    navController.navigate(LightWarRoutes.lobbyRoute(roomId))
                }
            )
        }

        composable(
            route = LightWarRoutes.LOBBY,
            arguments = listOf(navArgument("roomId") { type = NavType.StringType })
        ) { entry ->
            val roomId = entry.arguments?.getString("roomId") ?: return@composable
            val roomVm: RoomLobbyViewModel = viewModel(
                key = "room_${currentUserId}_$roomId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        RoomLobbyViewModel(GameRepository(db), roomId, currentUserId)
                    }
                }
            )
            RoomLobbyScreen(
                viewModel = roomVm,
                onMatchStarted = { startedRoomId ->
                    val current = (lobbyViewModel.profileState.value as? UiState.Success)?.data
                    if (current != null) cachedProfile = current
                    navController.navigate(LightWarRoutes.arenaRoute(startedRoomId)) {
                        popUpTo(LightWarRoutes.HOME)
                    }
                },
                onLeave = {
                    navController.popBackStack(LightWarRoutes.HOME, inclusive = false)
                }
            )
        }

        composable(
            route = LightWarRoutes.ARENA,
            arguments = listOf(navArgument("roomId") { type = NavType.StringType })
        ) { entry ->
            val roomId = entry.arguments?.getString("roomId") ?: ArenaViewModel.SOLO_ROOM_ID
            val arenaVm: ArenaViewModel = viewModel(
                key = "arena_${currentUserId}_$roomId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        ArenaViewModel(GameRepository(db), roomId, currentUserId, cachedProfile)
                    }
                }
            )
            ArArenaScreen(
                viewModel = arenaVm,
                onExitArena = {
                    navController.popBackStack(LightWarRoutes.HOME, inclusive = false)
                }
            )
        }
    }
}
