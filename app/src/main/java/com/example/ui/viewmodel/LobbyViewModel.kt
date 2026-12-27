package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.GameRepository
import com.example.data.model.AvatarAccent
import com.example.data.model.GameMode
import com.example.data.model.MatchHistoryEntry
import com.example.data.model.Room
import com.example.data.model.RoomPlayer
import com.example.data.model.TeamSide
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.WeaponType
import com.example.data.unwrapFirestoreMessage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LobbyViewModel(
    private val repository: GameRepository,
    val currentUserId: String,
    defaultDisplayName: String?
) : ViewModel() {

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(defaultDisplayName)
                .onFailure { err ->
                    _statusBanner.value = err.unwrapFirestoreMessage("Could not initialize pilot profile.")
                }
        }
    }

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            handleStreamException(error, "Error observing profile") { emit(UiState.Error(it)) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val openRoomsState: StateFlow<UiState<List<Room>>> = repository.observeOpenRooms()
        .map<List<Room>, UiState<List<Room>>> { UiState.Success(it) }
        .catch { error ->
            handleStreamException(error, "Error observing open rooms") { emit(UiState.Error(it)) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val matchHistoryState: StateFlow<UiState<List<MatchHistoryEntry>>> = repository.observeMatchHistory(currentUserId)
        .map<List<MatchHistoryEntry>, UiState<List<MatchHistoryEntry>>> { UiState.Success(it) }
        .catch { error ->
            handleStreamException(error, "Error observing match history") { emit(UiState.Error(it)) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun saveLoadout(
        callsign: String,
        accent: AvatarAccent,
        weapon: WeaponType
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateProfileLoadout(callsign, accent, weapon)
                .onSuccess {
                    _statusBanner.value = "Loadout synced to cloud."
                }
                .onFailure { err ->
                    _statusBanner.value = err.unwrapFirestoreMessage("Failed to save loadout.")
                }
            _isBusy.value = false
        }
    }

    fun createRoom(
        roomName: String,
        mode: GameMode,
        maxPlayers: Int,
        durationSec: Int,
        onRoomCreated: (String) -> Unit
    ) {
        val profile = (profileState.value as? UiState.Success)?.data
            ?: UserProfile(userId = currentUserId, callsign = "Pilot")
        viewModelScope.launch {
            _isBusy.value = true
            repository.createRoom(profile, roomName, mode, maxPlayers, durationSec)
                .onSuccess { roomId ->
                    onRoomCreated(roomId)
                }
                .onFailure { err ->
                    _statusBanner.value = err.unwrapFirestoreMessage("Could not create room.")
                }
            _isBusy.value = false
        }
    }

    fun joinRoom(
        codeOrId: String,
        onRoomJoined: (String) -> Unit
    ) {
        val profile = (profileState.value as? UiState.Success)?.data
            ?: UserProfile(userId = currentUserId, callsign = "Pilot")
        viewModelScope.launch {
            _isBusy.value = true
            repository.joinRoomByCodeOrId(codeOrId, profile)
                .onSuccess { roomId ->
                    onRoomJoined(roomId)
                }
                .onFailure { err ->
                    _statusBanner.value = err.unwrapFirestoreMessage("Could not join room.")
                }
            _isBusy.value = false
        }
    }

    private suspend fun handleStreamException(
        error: Throwable,
        label: String,
        emitError: suspend (String) -> Unit
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, label, rootError)
        emitError(rootError.unwrapFirestoreMessage("Connection issue. Please retry."))
    }

    private companion object {
        const val TAG = "LobbyVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}

class RoomLobbyViewModel(
    private val repository: GameRepository,
    val roomId: String,
    val currentUserId: String
) : ViewModel() {

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val roomState: StateFlow<UiState<Room?>> = repository.observeRoom(roomId)
        .map<Room?, UiState<Room?>> { UiState.Success(it) }
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
            Log.w("RoomLobbyVM", "Room observe error", fsErr ?: err)
            emit(UiState.Error((fsErr ?: err).unwrapFirestoreMessage("Failed to load room.")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val playersState: StateFlow<UiState<List<RoomPlayer>>> = repository.observeRoomPlayers(roomId)
        .map<List<RoomPlayer>, UiState<List<RoomPlayer>>> { UiState.Success(it) }
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
            Log.w("RoomLobbyVM", "Players observe error", fsErr ?: err)
            emit(UiState.Error((fsErr ?: err).unwrapFirestoreMessage("Failed to sync squad.")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    fun clearError() {
        _error.value = null
    }

    fun updateMyLobbyState(
        current: RoomPlayer,
        team: TeamSide = TeamSide.fromRaw(current.team),
        weapon: WeaponType = WeaponType.fromRaw(current.weapon),
        ready: Boolean = current.ready
    ) {
        viewModelScope.launch {
            repository.updateLobbyPlayer(
                roomId = roomId,
                callsign = current.callsign,
                team = team,
                weapon = weapon,
                avatarColor = AvatarAccent.fromRaw(current.avatarColor),
                ready = ready
            ).onFailure { err ->
                _error.value = err.unwrapFirestoreMessage("Failed to update ready status.")
            }
        }
    }

    fun startMatch() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.startRoomMatch(roomId)
                .onFailure { err ->
                    _error.value = err.unwrapFirestoreMessage("Unable to launch match.")
                }
            _isBusy.value = false
        }
    }

    fun leaveRoom(isHost: Boolean, onLeft: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.leaveRoom(roomId, isHost)
            _isBusy.value = false
            onLeft()
        }
    }
}
