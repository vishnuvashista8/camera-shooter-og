package com.example.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.ar.isArCoreSupportedAndInstalled
import com.example.data.model.AvatarAccent
import com.example.data.model.GameMode
import com.example.data.model.MatchHistoryEntry
import com.example.data.model.Room
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.WeaponType
import com.example.data.signOutUser
import com.example.ui.components.CyberGridBackdrop
import com.example.ui.components.NeonStatusBadge
import com.example.ui.components.PilotAvatarBadge
import com.example.ui.components.TacticalGlassCard
import com.example.ui.components.TacticalStatBar
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DeepVoid
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.HyperVolt
import com.example.ui.theme.IonViolet
import com.example.ui.theme.MistGray
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TacticalSlate
import com.example.ui.viewmodel.LobbyViewModel

private enum class HomeTab(val label: String, val icon: ImageVector) {
    ARENA("Arena", Icons.Filled.Radar),
    ARMORY("Armory", Icons.Filled.Shield),
    PROFILE("Profile", Icons.Filled.Person)
}

@Composable
fun HomeScreen(
    viewModel: LobbyViewModel,
    onLaunchSolo: (UserProfile) -> Unit,
    onEnterRoom: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val arCoreReady = remember(context) { isArCoreSupportedAndInstalled(context) }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val openRoomsState by viewModel.openRoomsState.collectAsStateWithLifecycle()
    val matchHistoryState by viewModel.matchHistoryState.collectAsStateWithLifecycle()
    val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showJoinDialog by remember { mutableStateOf(false) }

    LaunchedEffect(banner) {
        banner?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearBanner()
        }
    }

    val currentProfile = (profileState as? UiState.Success)?.data
        ?: UserProfile(userId = viewModel.currentUserId, callsign = "Pilot")

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        val useRail = maxWidth >= 680.dp

        CyberGridBackdrop(modifier = Modifier.fillMaxSize())

        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = DeepVoid.copy(alpha = 0.94f),
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        HomeTab.entries.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = {
                                    Text(
                                        tab.label,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ObsidianBlack,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = ElectricCyan,
                                    unselectedIconColor = MistGray,
                                    unselectedTextColor = MistGray
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = DeepVoid.copy(alpha = 0.92f),
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(16.dp))
                        HomeTab.entries.forEachIndexed { idx, tab ->
                            NavigationRailItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ObsidianBlack,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = ElectricCyan,
                                    unselectedIconColor = MistGray,
                                    unselectedTextColor = MistGray
                                )
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    when (HomeTab.entries[selectedTab]) {
                        HomeTab.ARENA -> ArenaHubContent(
                            profile = currentProfile,
                            openRoomsState = openRoomsState,
                            arCoreReady = arCoreReady,
                            isBusy = isBusy,
                            onLaunchSolo = { onLaunchSolo(currentProfile) },
                            onCreateClick = { showCreateDialog = true },
                            onJoinCodeClick = { showJoinDialog = true },
                            onJoinOpenRoom = { roomId ->
                                viewModel.joinRoom(roomId, onEnterRoom)
                            }
                        )

                        HomeTab.ARMORY -> ArmoryContent(
                            profile = currentProfile,
                            isBusy = isBusy,
                            onSave = { name, accent, weapon ->
                                viewModel.saveLoadout(name, accent, weapon)
                            }
                        )

                        HomeTab.PROFILE -> ProfileContent(
                            profile = currentProfile,
                            historyState = matchHistoryState,
                            onSignOut = {
                                signOutUser(credentialManager, scope)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateRoomDialog(
            defaultName = "${currentProfile.callsign}'s Arena",
            isBusy = isBusy,
            onDismiss = { showCreateDialog = false },
            onCreate = { name, mode, maxPlayers, durationSec ->
                showCreateDialog = false
                viewModel.createRoom(name, mode, maxPlayers, durationSec, onEnterRoom)
            }
        )
    }

    if (showJoinDialog) {
        JoinCodeDialog(
            isBusy = isBusy,
            onDismiss = { showJoinDialog = false },
            onJoin = { code ->
                showJoinDialog = false
                viewModel.joinRoom(code, onEnterRoom)
            }
        )
    }
}

@Composable
private fun ArenaHubContent(
    profile: UserProfile,
    openRoomsState: UiState<List<Room>>,
    arCoreReady: Boolean,
    isBusy: Boolean,
    onLaunchSolo: () -> Unit,
    onCreateClick: () -> Unit,
    onJoinCodeClick: () -> Unit,
    onJoinOpenRoom: (String) -> Unit
) {
    val previewBanner = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_arena_banner_1798365378988)
    } else null

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PilotAvatarBadge(
                        callsign = profile.callsign,
                        accent = AvatarAccent.fromRaw(profile.avatarColor).color
                    )
                    Column {
                        Text(
                            text = profile.callsign.uppercase(),
                            style = MaterialTheme.typography.headlineMedium,
                            color = CrispWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "LVL ${profile.rankLevel} • ${WeaponType.fromRaw(profile.preferredWeapon).displayName.uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan
                        )
                    }
                }
                NeonStatusBadge(
                    label = if (arCoreReady) "ARCORE" else "GYRO AR",
                    color = if (arCoreReady) SuccessGreen else HyperVolt,
                    icon = Icons.Filled.ViewInAr
                )
            }
        }

        // Hero Banner Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .border(
                        1.dp,
                        Brush.linearGradient(listOf(ElectricCyan.copy(0.65f), PlasmaMagenta.copy(0.45f))),
                        RoundedCornerShape(20.dp)
                    ),
                color = TacticalSlate,
                shape = RoundedCornerShape(20.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                ) {
                    AsyncImage(
                        model = R.drawable.img_arena_banner_1798365378988,
                        contentDescription = "Camera Shooter futuristic arena",
                        placeholder = previewBanner,
                        error = previewBanner,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        ObsidianBlack.copy(alpha = 0.2f),
                                        ObsidianBlack.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeonStatusBadge("INSTANT DEPLOY", HyperVolt, Icons.Filled.Bolt)
                        Text(
                            text = "SOLO AR RANGE",
                            style = MaterialTheme.typography.headlineLarge,
                            color = CrispWhite
                        )
                        Button(
                            onClick = onLaunchSolo,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("solo_ar_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = ObsidianBlack
                            )
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("ENTER ARENA", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Multiplayer Action Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onCreateClick,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("create_room_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PlasmaMagenta,
                        contentColor = CrispWhite
                    )
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.create_squad), style = MaterialTheme.typography.labelLarge)
                }

                OutlinedButton(
                    onClick = onJoinCodeClick,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("join_code_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, ElectricCyan),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan)
                ) {
                    Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.join_code), style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Live Open Rooms Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "LIVE MULTIPLAYER ROOMS",
                    style = MaterialTheme.typography.headlineMedium,
                    color = CrispWhite
                )
                NeonStatusBadge("SYNCED", ElectricCyan)
            }
        }

        when (openRoomsState) {
            is UiState.Loading -> {
                item {
                    TacticalGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = ElectricCyan,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Text("Scanning live arenas...", color = MistGray)
                        }
                    }
                }
            }

            is UiState.Error -> {
                item {
                    TacticalGlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = PlasmaMagenta
                    ) {
                        Text(openRoomsState.message, color = CrispWhite)
                    }
                }
            }

            is UiState.Success -> {
                val rooms = openRoomsState.data
                if (rooms.isEmpty()) {
                    item {
                        TacticalGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Groups,
                                    contentDescription = null,
                                    tint = ElectricCyan.copy(alpha = 0.7f),
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "No open lobbies yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CrispWhite
                                )
                                Text(
                                    text = "Create a room and share the 6-digit code with friends to battle across devices.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MistGray
                                )
                            }
                        }
                    }
                } else {
                    items(rooms, key = { it.id }) { room ->
                        OpenRoomCard(
                            room = room,
                            enabled = !isBusy,
                            onJoin = { onJoinOpenRoom(room.roomCode) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenRoomCard(
    room: Room,
    enabled: Boolean,
    onJoin: () -> Unit
) {
    val mode = GameMode.fromRaw(room.mode)
    TacticalGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onJoin)
            .testTag("room_card_${room.roomCode}"),
        accentColor = ElectricCyan
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = room.roomName,
                    style = MaterialTheme.typography.titleLarge,
                    color = CrispWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeonStatusBadge(mode.label.uppercase(), IonViolet)
                    Text(
                        text = "CODE ${room.roomCode}",
                        style = MaterialTheme.typography.labelMedium,
                        color = HyperVolt
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "${room.memberUids.size}/${room.maxPlayers}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = ElectricCyan
                )
                Text(
                    text = "${room.durationSec}s",
                    style = MaterialTheme.typography.labelSmall,
                    color = MistGray
                )
            }
        }
    }
}

@Composable
private fun ArmoryContent(
    profile: UserProfile,
    isBusy: Boolean,
    onSave: (String, AvatarAccent, WeaponType) -> Unit
) {
    var callsign by remember(profile.callsign) { mutableStateOf(profile.callsign) }
    var selectedWeapon by remember(profile.preferredWeapon) {
        mutableStateOf(WeaponType.fromRaw(profile.preferredWeapon))
    }
    var selectedAccent by remember(profile.avatarColor) {
        mutableStateOf(AvatarAccent.fromRaw(profile.avatarColor))
    }

    val previewGun = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_weapon_arsenal_1798365378141)
    } else null

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "ARMORY & LOADOUT",
                style = MaterialTheme.typography.headlineLarge,
                color = CrispWhite
            )
        }

        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, selectedAccent.color.copy(0.55f), RoundedCornerShape(18.dp)),
                color = ObsidianBlack,
                shape = RoundedCornerShape(18.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                ) {
                    AsyncImage(
                        model = R.drawable.img_weapon_arsenal_1798365378141,
                        contentDescription = "Holographic weapon schematic",
                        placeholder = previewGun,
                        error = previewGun,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    NeonStatusBadge(
                        label = selectedWeapon.tag,
                        color = selectedAccent.color,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                    )
                    Text(
                        text = selectedWeapon.displayName.uppercase(),
                        style = MaterialTheme.typography.headlineMedium,
                        color = CrispWhite,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(14.dp)
                    )
                }
            }
        }

        item {
            TacticalGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("PRIMARY BLASTER", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WeaponType.entries.forEach { weapon ->
                        FilterChip(
                            selected = selectedWeapon == weapon,
                            onClick = { selectedWeapon = weapon },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("weapon_chip_${weapon.name.lowercase()}"),
                            label = {
                                Text(
                                    weapon.displayName.substringBefore(" "),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricCyan,
                                selectedLabelColor = ObsidianBlack,
                                containerColor = TacticalSlate,
                                labelColor = MistGray
                            )
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                TacticalStatBar("DAMAGE", selectedWeapon.statPower, PlasmaMagenta, valueText = "${selectedWeapon.damage}")
                Spacer(Modifier.height(8.dp))
                TacticalStatBar("FIRE RATE", selectedWeapon.statRate, HyperVolt, valueText = "${1000 / selectedWeapon.fireCooldownMs}/s")
                Spacer(Modifier.height(8.dp))
                TacticalStatBar("RANGE", selectedWeapon.statRange, ElectricCyan, valueText = "${selectedWeapon.rangeM.toInt()}m")
            }
        }

        item {
            TacticalGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("PILOT CALLSIGN", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = callsign,
                    onValueChange = { if (it.length <= 20) callsign = it },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("callsign_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = GlassBorder,
                        focusedTextColor = CrispWhite,
                        unfocusedTextColor = CrispWhite
                    )
                )
                Spacer(Modifier.height(14.dp))
                Text("VISOR ACCENT", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AvatarAccent.entries.forEach { accent ->
                        val active = selectedAccent == accent
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(accent.color.copy(alpha = if (active) 0.9f else 0.35f))
                                .border(
                                    width = if (active) 3.dp else 1.dp,
                                    color = if (active) CrispWhite else accent.color,
                                    shape = CircleShape
                                )
                                .clickable { selectedAccent = accent }
                                .testTag("accent_${accent.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (active) {
                                Icon(
                                    Icons.Filled.TrackChanges,
                                    contentDescription = accent.label,
                                    tint = ObsidianBlack,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = { onSave(callsign, selectedAccent, selectedWeapon) },
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("save_loadout_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianBlack
                )
            ) {
                Text(stringResource(R.string.save_profile), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ProfileContent(
    profile: UserProfile,
    historyState: UiState<List<MatchHistoryEntry>>,
    onSignOut: () -> Unit
) {
    val accent = AvatarAccent.fromRaw(profile.avatarColor).color
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            TacticalGlassCard(modifier = Modifier.fillMaxWidth(), accentColor = accent) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PilotAvatarBadge(profile.callsign, accent, size = 60.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.callsign.uppercase(),
                            style = MaterialTheme.typography.headlineLarge,
                            color = CrispWhite
                        )
                        Text(
                            text = "LEVEL ${profile.rankLevel} • ${profile.xp} XP",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent
                        )
                    }
                    Icon(
                        Icons.Filled.MilitaryTech,
                        contentDescription = "Rank",
                        tint = HyperVolt,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                TacticalStatBar(
                    label = "NEXT LEVEL PROGRESS",
                    value = profile.xpInLevel,
                    color = accent,
                    valueText = "${(profile.xpInLevel * 100).toInt()}%"
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile("KILLS", "${profile.totalKills}", ElectricCyan, Modifier.weight(1f))
                MetricTile("K/D", profile.kdRatio, HyperVolt, Modifier.weight(1f))
                MetricTile("WINS", "${profile.matchesWon}", SuccessGreen, Modifier.weight(1f))
                MetricTile("BEST", "${profile.bestScore}", PlasmaMagenta, Modifier.weight(1f))
            }
        }

        item {
            Text(
                text = "RECENT MATCHES",
                style = MaterialTheme.typography.headlineMedium,
                color = CrispWhite
            )
        }

        when (historyState) {
            is UiState.Loading -> {
                item {
                    CircularProgressIndicator(color = ElectricCyan)
                }
            }
            is UiState.Error -> {
                item {
                    TacticalGlassCard(modifier = Modifier.fillMaxWidth(), accentColor = PlasmaMagenta) {
                        Text(historyState.message, color = CrispWhite)
                    }
                }
            }
            is UiState.Success -> {
                if (historyState.data.isEmpty()) {
                    item {
                        TacticalGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Complete a Solo AR Range run or multiplayer match to log your combat history.",
                                color = MistGray
                            )
                        }
                    }
                } else {
                    items(historyState.data, key = { it.id.ifBlank { "${it.roomCode}_${it.score}_${it.createdAt}" } }) { entry ->
                        val resultColor = when (entry.result) {
                            "VICTORY" -> SuccessGreen
                            "DEFEAT" -> PlasmaMagenta
                            else -> ElectricCyan
                        }
                        TacticalGlassCard(modifier = Modifier.fillMaxWidth(), borderColor = resultColor.copy(0.45f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = entry.mode.replace("_", " "),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = CrispWhite
                                    )
                                    Text(
                                        text = "${entry.kills} K • ${entry.deaths} D • ${entry.accuracyPct}% ACC",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MistGray
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    NeonStatusBadge(entry.result, resultColor)
                                    Text(
                                        text = "${entry.score} PTS",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = HyperVolt
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sign_out_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, PlasmaMagenta.copy(0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = PlasmaMagenta)
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.sign_out), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    TacticalGlassCard(modifier = modifier, borderColor = color.copy(0.4f), cornerRadius = 12.dp) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = color, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MistGray, maxLines = 1)
    }
}

@Composable
private fun CreateRoomDialog(
    defaultName: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, GameMode, Int, Int) -> Unit
) {
    var name by remember { mutableStateOf(defaultName) }
    var mode by remember { mutableStateOf(GameMode.SKIRMISH) }
    var maxPlayers by remember { mutableIntStateOf(4) }
    var durationSec by remember { mutableIntStateOf(120) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepVoid,
        title = {
            Text("CREATE ARENA ROOM", style = MaterialTheme.typography.headlineMedium, color = CrispWhite)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 32) name = it },
                    label = { Text("Room Name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = GlassBorder,
                        focusedTextColor = CrispWhite,
                        unfocusedTextColor = CrispWhite
                    )
                )
                Text("MODE", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GameMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.name, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricCyan,
                                selectedLabelColor = ObsidianBlack
                            )
                        )
                    }
                }
                Text("PLAYERS: $maxPlayers  •  TIMER: ${durationSec}s", style = MaterialTheme.typography.labelSmall, color = MistGray)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 4, 6).forEach { count ->
                        FilterChip(
                            selected = maxPlayers == count,
                            onClick = { maxPlayers = count },
                            label = { Text("${count}P") }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(90, 120, 180).forEach { sec ->
                        FilterChip(
                            selected = durationSec == sec,
                            onClick = { durationSec = sec },
                            label = { Text("${sec}s") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, mode, maxPlayers, durationSec) },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBlack)
            ) {
                Text("CREATE")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = MistGray)
            }
        }
    )
}

@Composable
private fun JoinCodeDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onJoin: (String) -> Unit
) {
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepVoid,
        title = {
            Text("JOIN BY ROOM CODE", style = MaterialTheme.typography.headlineMedium, color = CrispWhite)
        },
        text = {
            OutlinedTextField(
                value = code,
                onValueChange = { if (it.length <= 8) code = it.uppercase() },
                label = { Text("6-Character Code (e.g. LWR49X)") },
                singleLine = true,
                modifier = Modifier.testTag("join_code_input"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = GlassBorder,
                    focusedTextColor = CrispWhite,
                    unfocusedTextColor = CrispWhite
                )
            )
        },
        confirmButton = {
            Button(
                onClick = { onJoin(code) },
                enabled = !isBusy && code.trim().length >= 4,
                modifier = Modifier.testTag("confirm_join_button"),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBlack)
            ) {
                Text("JOIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = MistGray)
            }
        }
    )
}
