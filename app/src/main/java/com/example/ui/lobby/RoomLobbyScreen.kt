package com.example.ui.lobby

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.AvatarAccent
import com.example.data.model.GameMode
import com.example.data.model.RoomPlayer
import com.example.data.model.TeamSide
import com.example.data.model.UiState
import com.example.data.model.WeaponType
import com.example.ui.components.CyberGridBackdrop
import com.example.ui.components.NeonStatusBadge
import com.example.ui.components.PilotAvatarBadge
import com.example.ui.components.TacticalGlassCard
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HyperVolt
import com.example.ui.theme.IonViolet
import com.example.ui.theme.MistGray
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SolarCoral
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TacticalSlate
import com.example.ui.viewmodel.RoomLobbyViewModel
import kotlinx.coroutines.launch

@Composable
fun RoomLobbyScreen(
    viewModel: RoomLobbyViewModel,
    onMatchStarted: (String) -> Unit,
    onLeave: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val roomState by viewModel.roomState.collectAsStateWithLifecycle()
    val playersState by viewModel.playersState.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val room = (roomState as? UiState.Success)?.data
    val isHost = room?.hostId == viewModel.currentUserId

    BackHandler {
        viewModel.leaveRoom(isHost, onLeave)
    }

    LaunchedEffect(room?.status) {
        if (room?.status == "active") {
            onMatchStarted(viewModel.roomId)
        }
    }

    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        CyberGridBackdrop(modifier = Modifier.fillMaxSize())

        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            val players = (playersState as? UiState.Success)?.data.orEmpty()
            val me = players.firstOrNull { it.userId == viewModel.currentUserId }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .widthIn(max = 640.dp)
                    .align(Alignment.TopCenter)
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.leaveRoom(isHost, onLeave) }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Leave room",
                            tint = CrispWhite
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = room?.roomName ?: "SYNCING ROOM...",
                            style = MaterialTheme.typography.headlineMedium,
                            color = CrispWhite
                        )
                        room?.let {
                            Text(
                                text = "${GameMode.fromRaw(it.mode).label.uppercase()} • ${it.durationSec}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan
                            )
                        }
                    }
                    if (room != null) {
                        NeonStatusBadge("${players.size}/${room.maxPlayers}", HyperVolt)
                    }
                }

                if (roomState is UiState.Loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ElectricCyan)
                    }
                } else if (room == null) {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        TacticalGlassCard(accentColor = PlasmaMagenta) {
                            Text("Room closed or unavailable.", color = CrispWhite)
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = onLeave) { Text("BACK TO ARENA") }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Invite Code Card
                        item {
                            TacticalGlassCard(modifier = Modifier.fillMaxWidth(), accentColor = HyperVolt) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            text = "INVITE CODE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MistGray
                                        )
                                        Text(
                                            text = room.roomCode,
                                            style = MaterialTheme.typography.displayLarge,
                                            color = HyperVolt
                                        )
                                    }
                                    Row {
                                        IconButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(room.roomCode))
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Code ${room.roomCode} copied!")
                                                }
                                            }
                                        ) {
                                            Icon(
                                                Icons.Filled.ContentCopy,
                                                contentDescription = "Copy room code",
                                                tint = ElectricCyan
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(
                                                        Intent.EXTRA_TEXT,
                                                        "Join my Camera Shooter match! Room code: ${room.roomCode}"
                                                    )
                                                }
                                                context.startActivity(Intent.createChooser(shareIntent, "Invite Squad"))
                                            }
                                        ) {
                                            Icon(
                                                Icons.Filled.Share,
                                                contentDescription = "Share room code",
                                                tint = ElectricCyan
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // My Team & Weapon Quick Selector
                        if (me != null) {
                            item {
                                TacticalGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text("YOUR SQUAD & BLASTER", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TeamSide.entries.forEach { team ->
                                            FilterChip(
                                                selected = me.team == team.name,
                                                onClick = { viewModel.updateMyLobbyState(me, team = team) },
                                                label = { Text(team.label) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = team.color,
                                                    selectedLabelColor = ObsidianBlack,
                                                    containerColor = TacticalSlate,
                                                    labelColor = MistGray
                                                )
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        WeaponType.entries.forEach { w ->
                                            FilterChip(
                                                selected = me.weapon == w.name,
                                                onClick = { viewModel.updateMyLobbyState(me, weapon = w) },
                                                label = { Text(w.name, style = MaterialTheme.typography.labelSmall) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = IonViolet,
                                                    selectedLabelColor = CrispWhite,
                                                    containerColor = TacticalSlate,
                                                    labelColor = MistGray
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Text(
                                text = "SQUAD ROSTER",
                                style = MaterialTheme.typography.headlineMedium,
                                color = CrispWhite
                            )
                        }

                        items(players, key = { it.userId }) { player ->
                            LobbyPlayerCard(
                                player = player,
                                isHost = player.userId == room.hostId,
                                isMe = player.userId == viewModel.currentUserId
                            )
                        }
                    }

                    // Bottom Action Bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isHost) {
                            Button(
                                onClick = { viewModel.startMatch() },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .testTag("deploy_match_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricCyan,
                                    contentColor = ObsidianBlack
                                )
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.deploy_match), style = MaterialTheme.typography.labelLarge)
                            }
                        } else if (me != null) {
                            Button(
                                onClick = { viewModel.updateMyLobbyState(me, ready = !me.ready) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .testTag("ready_toggle_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (me.ready) SuccessGreen else ElectricCyan,
                                    contentColor = ObsidianBlack
                                )
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (me.ready) stringResource(R.string.standing_by) else stringResource(R.string.ready_up),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { viewModel.leaveRoom(isHost, onLeave) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, PlasmaMagenta.copy(0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PlasmaMagenta)
                        ) {
                            Text(stringResource(R.string.leave_room), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LobbyPlayerCard(
    player: RoomPlayer,
    isHost: Boolean,
    isMe: Boolean
) {
    val teamColor = TeamSide.fromRaw(player.team).color
    val accent = AvatarAccent.fromRaw(player.avatarColor).color
    TacticalGlassCard(modifier = Modifier.fillMaxWidth(), accentColor = teamColor) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PilotAvatarBadge(player.callsign, accent, size = 46.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = player.callsign.uppercase() + if (isMe) " (YOU)" else "",
                        style = MaterialTheme.typography.titleLarge,
                        color = CrispWhite
                    )
                    if (isHost) {
                        Icon(
                            Icons.Filled.Star,
                            contentDescription = "Host",
                            tint = HyperVolt,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NeonStatusBadge(player.team, teamColor)
                    NeonStatusBadge(player.weapon, IonViolet)
                }
            }
            NeonStatusBadge(
                label = if (player.ready) "READY" else "WAIT",
                color = if (player.ready) SuccessGreen else MistGray
            )
        }
    }
}
