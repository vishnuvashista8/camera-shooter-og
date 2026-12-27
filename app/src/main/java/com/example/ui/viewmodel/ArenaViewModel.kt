package com.example.ui.viewmodel

import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ar.ArPoseSample
import com.example.data.GameRepository
import com.example.data.model.ActiveBeam
import com.example.data.model.ArenaTargetProjection
import com.example.data.model.CombatEvent
import com.example.data.model.CombatEventType
import com.example.data.model.DroneKind
import com.example.data.model.FloatingDamage
import com.example.data.model.GameMode
import com.example.data.model.HoloDrone
import com.example.data.model.KillFeedItem
import com.example.data.model.MatchSummary
import com.example.data.model.Room
import com.example.data.model.RoomPlayer
import com.example.data.model.TeamSide
import com.example.data.model.TrackingMode
import com.example.data.model.UserProfile
import com.example.data.model.WeaponType
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HyperVolt
import com.example.ui.theme.IonViolet
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SolarCoral
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class ArenaHudState(
    val isSoloMode: Boolean = true,
    val roomCode: String = "SOLO",
    val modeLabel: String = "AR Range",
    val gameMode: GameMode = GameMode.BLITZ,
    val trackingMode: TrackingMode = TrackingMode.TACTICAL_SIM,
    val planesDetected: Int = 0,
    val trackingOk: Boolean = true,
    val remainingSec: Int = 90,
    val yawDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val posX: Float = 0f,
    val posY: Float = 0f,
    val posZ: Float = 0f,
    val hp: Int = 100,
    val shield: Int = 100,
    val alive: Boolean = true,
    val respawnInSec: Int = 0,
    val shieldPulseActive: Boolean = false,
    val shieldCooldownSec: Int = 0,
    val weapon: WeaponType = WeaponType.PULSE,
    val ammo: Int = WeaponType.PULSE.maxAmmo,
    val reloading: Boolean = false,
    val reloadProgress: Float = 0f,
    val score: Int = 0,
    val kills: Int = 0,
    val deaths: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val shotsFired: Int = 0,
    val shotsHit: Int = 0,
    val cyanScore: Int = 0,
    val solarScore: Int = 0,
    val myTeam: TeamSide = TeamSide.CYAN,
    val hitMarkerAlpha: Float = 0f,
    val damageFlashAlpha: Float = 0f,
    val muzzleFlashAlpha: Float = 0f,
    val isTargetLocked: Boolean = false,
    val lockedTargetName: String? = null,
    val targets: List<ArenaTargetProjection> = emptyList(),
    val beams: List<ActiveBeam> = emptyList(),
    val floatingDamages: List<FloatingDamage> = emptyList(),
    val killFeed: List<KillFeedItem> = emptyList(),
    val remotePlayers: List<RoomPlayer> = emptyList(),
    val matchSummary: MatchSummary? = null,
    val isHost: Boolean = true,
    val syncError: String? = null
)

sealed interface ArenaHapticEvent {
    data object Fire : ArenaHapticEvent
    data object HitConfirm : ArenaHapticEvent
    data object Elimination : ArenaHapticEvent
    data object Damaged : ArenaHapticEvent
    data object ShieldPulse : ArenaHapticEvent
}

class ArenaViewModel(
    private val repository: GameRepository,
    val roomId: String,
    val currentUserId: String,
    private val initialProfile: UserProfile
) : ViewModel() {

    val isSolo: Boolean = roomId == SOLO_ROOM_ID

    private val _hudState = MutableStateFlow(
        ArenaHudState(
            isSoloMode = isSolo,
            roomCode = if (isSolo) "SOLO" else roomId.removePrefix("ROOM_"),
            modeLabel = if (isSolo) "AR Range" else "Live Match",
            remainingSec = if (isSolo) 90 else 120,
            weapon = WeaponType.fromRaw(initialProfile.preferredWeapon),
            ammo = WeaponType.fromRaw(initialProfile.preferredWeapon).maxAmmo
        )
    )
    val hudState: StateFlow<ArenaHudState> = _hudState.asStateFlow()

    private val _haptics = MutableSharedFlow<ArenaHapticEvent>(extraBufferCapacity = 16)
    val haptics: SharedFlow<ArenaHapticEvent> = _haptics.asSharedFlow()

    private var drones = mutableListOf<HoloDrone>()
    private var roomSnapshot: Room? = null
    private var remotePlayersRaw: List<RoomPlayer> = emptyList()
    private val processedEventIds = mutableSetOf<String>()
    private var lastFireMs = 0L
    private var reloadStartMs = 0L
    private var shieldPulseEndMs = 0L
    private var shieldCooldownEndMs = 0L
    private var respawnAtMs = 0L
    private var lastTelemetrySyncMs = 0L
    private var lastDroneDamageTimeSec = 0f
    private var matchFinished = false
    private var matchResultSaved = false
    private var touchYawOffset = 0f
    private var touchPitchOffset = 0f
    private var sensorYaw = 0f
    private var sensorPitch = 0f

    private val fovHorizontalDeg = 64f
    private val fovVerticalDeg = 78f

    init {
        if (isSolo) {
            spawnInitialDrones(5)
        } else {
            observeMultiplayerStreams()
        }
        startSimulationLoop()
    }

    private fun observeMultiplayerStreams() {
        viewModelScope.launch {
            repository.observeRoom(roomId)
                .catch { err -> handleStreamErr(err, "Room sync lost") }
                .collect { room ->
                    if (room == null) return@collect
                    val firstLoad = roomSnapshot == null
                    roomSnapshot = room
                    val mode = GameMode.fromRaw(room.mode)
                    _hudState.update { state ->
                        state.copy(
                            roomCode = room.roomCode,
                            modeLabel = mode.label,
                            gameMode = mode,
                            cyanScore = room.teamCyanScore.toInt(),
                            solarScore = room.teamSolarScore.toInt(),
                            isHost = room.hostId == currentUserId,
                            remainingSec = if (firstLoad) room.durationSec.toInt() else state.remainingSec
                        )
                    }
                    if (firstLoad && mode == GameMode.BLITZ) {
                        spawnInitialDrones(4)
                    }
                    if (room.status == "finished" && !matchFinished) {
                        finishMatch()
                    }
                }
        }

        viewModelScope.launch {
            repository.observeRoomPlayers(roomId)
                .catch { err -> handleStreamErr(err, "Squad telemetry lost") }
                .collect { players ->
                    remotePlayersRaw = players
                    val me = players.firstOrNull { it.userId == currentUserId }
                    if (me != null) {
                        _hudState.update {
                            it.copy(
                                myTeam = TeamSide.fromRaw(me.team),
                                remotePlayers = players
                            )
                        }
                    } else {
                        _hudState.update { it.copy(remotePlayers = players) }
                    }
                }
        }

        viewModelScope.launch {
            repository.observeCombatEvents(roomId)
                .catch { err -> handleStreamErr(err, "Combat feed paused") }
                .collect { events ->
                    events.asReversed().forEach { ev ->
                        if (ev.id.isNotBlank() && processedEventIds.add(ev.id)) {
                            applyIncomingCombatEvent(ev)
                        }
                    }
                    if (processedEventIds.size > 200) {
                        val keep = events.map { it.id }.toSet()
                        processedEventIds.retainAll(keep)
                    }
                }
        }
    }

    private fun handleStreamErr(err: Throwable, label: String) {
        val fsErr = generateSequence(err) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsErr == null && err is CancellationException) throw err
        Log.w("ArenaVM", label, fsErr ?: err)
        _hudState.update { it.copy(syncError = label) }
    }

    private fun applyIncomingCombatEvent(ev: CombatEvent) {
        if (ev.senderId == currentUserId) return
        val now = System.currentTimeMillis()
        val type = CombatEventType.fromRaw(ev.type)
        val sender = remotePlayersRaw.firstOrNull { it.userId == ev.senderId }
        val senderName = sender?.callsign ?: "RIVAL"
        val senderTeamColor = if (sender != null) TeamSide.fromRaw(sender.team).color else PlasmaMagenta
        val weapon = WeaponType.fromRaw(ev.weapon)

        when (type) {
            CombatEventType.SHOT -> {
                val projected = sender?.let { projectRemotePlayer(it, _hudState.value) }
                if (projected != null && projected.onScreen) {
                    val beam = ActiveBeam(
                        id = UUID.randomUUID().toString(),
                        fromXFrac = projected.screenXFrac,
                        fromYFrac = projected.screenYFrac,
                        toXFrac = 0.5f + (Random.nextFloat() - 0.5f) * 0.25f,
                        toYFrac = 0.5f + (Random.nextFloat() - 0.5f) * 0.25f,
                        color = senderTeamColor,
                        widthDp = weapon.beamWidth * 0.8f,
                        createdAtMs = now
                    )
                    _hudState.update { it.copy(beams = (it.beams + beam).takeLast(12)) }
                }
            }

            CombatEventType.HIT -> {
                if (ev.targetId == currentUserId && _hudState.value.alive) {
                    applyIncomingDamage(ev.damage.toInt(), senderName)
                }
            }

            CombatEventType.ELIM -> {
                val targetName = remotePlayersRaw.firstOrNull { it.userId == ev.targetId }?.callsign ?: "TARGET"
                pushKillFeed("$senderName ⚡ $targetName", senderTeamColor)
                if (ev.targetId == currentUserId && _hudState.value.alive) {
                    triggerEliminated(senderName)
                }
            }

            CombatEventType.SHIELD -> {
                pushKillFeed("$senderName raised shield", IonViolet)
            }

            CombatEventType.RESPAWN -> {
                pushKillFeed("$senderName redeployed", ElectricCyan)
            }
        }
    }

    private fun applyIncomingDamage(rawDmg: Int, attackerName: String) {
        val state = _hudState.value
        if (!state.alive) return
        val dmg = if (state.shieldPulseActive) (rawDmg * 0.35f).toInt().coerceAtLeast(1) else rawDmg
        val shieldAbsorb = minOf(state.shield, dmg)
        val newShield = (state.shield - shieldAbsorb).coerceAtLeast(0)
        val hpLoss = dmg - shieldAbsorb
        val newHp = (state.hp - hpLoss).coerceAtLeast(0)
        _haptics.tryEmit(ArenaHapticEvent.Damaged)
        if (newHp <= 0) {
            triggerEliminated(attackerName)
        } else {
            _hudState.update {
                it.copy(
                    hp = newHp,
                    shield = newShield,
                    damageFlashAlpha = 0.72f
                )
            }
        }
    }

    private fun triggerEliminated(attackerName: String) {
        respawnAtMs = System.currentTimeMillis() + 3000L
        _hudState.update {
            it.copy(
                alive = false,
                hp = 0,
                shield = 0,
                deaths = it.deaths + 1,
                streak = 0,
                respawnInSec = 3,
                damageFlashAlpha = 1f
            )
        }
        pushKillFeed("Eliminated by $attackerName", PlasmaMagenta)
        if (!isSolo) {
            pushTelemetryNow()
        }
    }

    fun onArCorePose(sample: ArPoseSample) {
        sensorYaw = sample.yawDeg
        sensorPitch = sample.pitchDeg
        _hudState.update {
            it.copy(
                trackingMode = TrackingMode.ARCORE,
                yawDeg = wrapYaw(sensorYaw + touchYawOffset),
                pitchDeg = (sensorPitch + touchPitchOffset).coerceIn(-65f, 65f),
                posX = sample.posX,
                posY = sample.posY,
                posZ = sample.posZ,
                planesDetected = sample.planesDetected,
                trackingOk = sample.trackingOk
            )
        }
    }

    fun onGyroOrientation(yawDeg: Float, pitchDeg: Float, hasCamera: Boolean) {
        sensorYaw = yawDeg
        sensorPitch = pitchDeg
        _hudState.update {
            it.copy(
                trackingMode = if (hasCamera) TrackingMode.CAMERA_GYRO else TrackingMode.TACTICAL_SIM,
                yawDeg = wrapYaw(sensorYaw + touchYawOffset),
                pitchDeg = (sensorPitch + touchPitchOffset).coerceIn(-65f, 65f),
                trackingOk = true
            )
        }
    }

    fun onTouchPan(deltaXDeg: Float, deltaYDeg: Float) {
        touchYawOffset = wrapYaw(touchYawOffset + deltaXDeg)
        touchPitchOffset = (touchPitchOffset + deltaYDeg).coerceIn(-55f, 55f)
        _hudState.update {
            it.copy(
                yawDeg = wrapYaw(sensorYaw + touchYawOffset),
                pitchDeg = (sensorPitch + touchPitchOffset).coerceIn(-65f, 65f)
            )
        }
    }

    fun recenterAim() {
        touchYawOffset = -sensorYaw
        touchPitchOffset = -sensorPitch
        _hudState.update { it.copy(yawDeg = 0f, pitchDeg = 0f) }
    }

    fun selectWeapon(weapon: WeaponType) {
        if (_hudState.value.weapon == weapon) return
        reloadStartMs = 0L
        _hudState.update {
            it.copy(
                weapon = weapon,
                ammo = weapon.maxAmmo,
                reloading = false,
                reloadProgress = 0f
            )
        }
    }

    fun triggerReload() {
        val state = _hudState.value
        if (state.reloading || state.ammo >= state.weapon.maxAmmo || !state.alive) return
        reloadStartMs = System.currentTimeMillis()
        _hudState.update { it.copy(reloading = true, reloadProgress = 0f) }
    }

    fun activateShieldPulse() {
        val now = System.currentTimeMillis()
        val state = _hudState.value
        if (!state.alive || now < shieldCooldownEndMs) return
        shieldPulseEndMs = now + 4000L
        shieldCooldownEndMs = now + 10000L
        _haptics.tryEmit(ArenaHapticEvent.ShieldPulse)
        _hudState.update {
            it.copy(
                shield = (it.shield + 45).coerceAtMost(100),
                shieldPulseActive = true,
                shieldCooldownSec = 10
            )
        }
        pushKillFeed("SHIELD PULSE ACTIVE", IonViolet)
        if (!isSolo) {
            emitEventAsync(CombatEventType.SHIELD, state.weapon, null, 0)
            pushTelemetryNow()
        }
    }

    fun fireWeapon() {
        val now = System.currentTimeMillis()
        val state = _hudState.value
        if (!state.alive || state.reloading || matchFinished) return
        if (now - lastFireMs < state.weapon.fireCooldownMs) return
        if (state.ammo <= 0) {
            triggerReload()
            return
        }

        lastFireMs = now
        val newAmmo = state.ammo - 1
        _haptics.tryEmit(ArenaHapticEvent.Fire)

        val beamColor = if (state.myTeam == TeamSide.CYAN) ElectricCyan else SolarCoral
        val beam = ActiveBeam(
            id = UUID.randomUUID().toString(),
            fromXFrac = 0.5f,
            fromYFrac = 0.90f,
            toXFrac = 0.5f + (Random.nextFloat() - 0.5f) * 0.015f,
            toYFrac = 0.48f + (Random.nextFloat() - 0.5f) * 0.015f,
            color = beamColor,
            widthDp = state.weapon.beamWidth,
            createdAtMs = now
        )

        var didHit = false
        var hitId: String? = null
        var hitColor = HyperVolt
        var hitDamage = state.weapon.damage
        var hitText = ""

        // 1. Check hit against remote enemy players (closest angular match within weapon spread)
        val enemyTargets = state.targets.filter {
            it.isRemotePlayer && !it.isFriendly && it.onScreen && it.distanceM <= state.weapon.rangeM
        }
        val bestEnemy = enemyTargets.minByOrNull { target ->
            val dx = target.screenXFrac - 0.5f
            val dy = target.screenYFrac - 0.48f
            sqrt(dx * dx + dy * dy)
        }
        if (bestEnemy != null) {
            val distFromCrosshair = sqrt(
                (bestEnemy.screenXFrac - 0.5f) * (bestEnemy.screenXFrac - 0.5f) +
                    (bestEnemy.screenYFrac - 0.48f) * (bestEnemy.screenYFrac - 0.48f)
            )
            val hitRadius = (state.weapon.spreadDeg / fovHorizontalDeg).coerceAtLeast(0.08f)
            if (distFromCrosshair <= hitRadius) {
                didHit = true
                hitId = bestEnemy.id
                val isCrit = distFromCrosshair < hitRadius * 0.42f
                hitDamage = if (isCrit) (state.weapon.damage * 1.45f).toInt() else state.weapon.damage
                hitText = if (isCrit) "CRIT -$hitDamage" else "-$hitDamage"
                hitColor = if (isCrit) HyperVolt else ElectricCyan

                val estimatedRemaining = (bestEnemy.hpFrac * 100f) + (bestEnemy.shieldFrac * 100f) - hitDamage
                val isElim = estimatedRemaining <= 0f
                val points = if (isElim) 200 else 35
                onSuccessfulHit(points, isElim, bestEnemy.label)
                if (!isSolo) {
                    emitEventAsync(CombatEventType.HIT, state.weapon, bestEnemy.id, hitDamage)
                    if (isElim) {
                        emitEventAsync(CombatEventType.ELIM, state.weapon, bestEnemy.id, hitDamage)
                    }
                    syncTeamScore(points)
                }
            }
        }

        // 2. Check hit against HoloDrones if no player hit
        if (!didHit) {
            val droneIndex = drones.indexOfFirst { drone ->
                val proj = projectDrone(drone, state)
                if (!proj.onScreen) return@indexOfFirst false
                val dx = proj.screenXFrac - 0.5f
                val dy = proj.screenYFrac - 0.48f
                val d = sqrt(dx * dx + dy * dy)
                val hitRadius = ((drone.kind.radiusDeg + state.weapon.spreadDeg * 0.55f) / fovHorizontalDeg)
                    .coerceIn(0.08f, 0.22f)
                d <= hitRadius
            }
            if (droneIndex >= 0) {
                didHit = true
                val targetDrone = drones[droneIndex]
                val isCrit = Random.nextFloat() < 0.25f
                hitDamage = if (isCrit) (state.weapon.damage * 1.4f).toInt() else state.weapon.damage
                hitText = if (isCrit) "CRIT -$hitDamage" else "-$hitDamage"
                hitColor = if (isCrit) HyperVolt else targetDrone.kind.color
                val newHp = targetDrone.hp - hitDamage
                if (newHp <= 0) {
                    drones.removeAt(droneIndex)
                    onSuccessfulHit(targetDrone.kind.scoreValue, true, "${targetDrone.kind.name} DRONE")
                    spawnDrone()
                } else {
                    drones[droneIndex] = targetDrone.copy(hp = newHp, hitFlashMs = now + 150L)
                    onSuccessfulHit(25, false, "${targetDrone.kind.name} DRONE")
                }
            }
        }

        _hudState.update {
            val dmgList = if (didHit) {
                (it.floatingDamages + FloatingDamage(
                    id = UUID.randomUUID().toString(),
                    xFrac = 0.5f + (Random.nextFloat() - 0.5f) * 0.1f,
                    yFrac = 0.42f,
                    text = hitText,
                    color = hitColor,
                    createdAtMs = now
                )).takeLast(8)
            } else it.floatingDamages

            it.copy(
                ammo = newAmmo,
                shotsFired = it.shotsFired + 1,
                shotsHit = it.shotsHit + if (didHit) 1 else 0,
                muzzleFlashAlpha = 1f,
                hitMarkerAlpha = if (didHit) 1f else it.hitMarkerAlpha,
                beams = (it.beams + beam).takeLast(14),
                floatingDamages = dmgList
            )
        }

        if (!isSolo) {
            emitEventAsync(CombatEventType.SHOT, state.weapon, hitId, if (didHit) hitDamage else 0)
            pushTelemetryNow()
        }

        if (newAmmo == 0) {
            triggerReload()
        }
    }

    private fun onSuccessfulHit(points: Int, isElim: Boolean, targetName: String) {
        if (isElim) {
            _haptics.tryEmit(ArenaHapticEvent.Elimination)
            pushKillFeed("ELIMINATED $targetName (+$points)", HyperVolt)
        } else {
            _haptics.tryEmit(ArenaHapticEvent.HitConfirm)
        }
        _hudState.update {
            val newStreak = if (isElim) it.streak + 1 else it.streak
            it.copy(
                score = it.score + points,
                kills = it.kills + if (isElim) 1 else 0,
                streak = newStreak,
                bestStreak = maxOf(it.bestStreak, newStreak),
                cyanScore = if (it.myTeam == TeamSide.CYAN) it.cyanScore + points else it.cyanScore,
                solarScore = if (it.myTeam == TeamSide.SOLAR) it.solarScore + points else it.solarScore
            )
        }
    }

    private fun pushKillFeed(text: String, color: Color) {
        val now = System.currentTimeMillis()
        _hudState.update {
            val next = (listOf(KillFeedItem(UUID.randomUUID().toString(), text, color, now)) + it.killFeed)
                .take(4)
            it.copy(killFeed = next)
        }
    }

    private fun startSimulationLoop() {
        viewModelScope.launch {
            var lastTickMs = System.currentTimeMillis()
            var secondAccum = 0f
            while (true) {
                delay(33L)
                val now = System.currentTimeMillis()
                val dt = ((now - lastTickMs) / 1000f).coerceIn(0.005f, 0.12f)
                lastTickMs = now
                if (matchFinished) continue

                secondAccum += dt
                val tickSecond = secondAccum >= 1f
                if (tickSecond) secondAccum -= 1f

                // Update drones
                val updatedDrones = drones.map { d ->
                    var attackTimer = d.attackTimerSec - dt
                    if (attackTimer <= 0f && _hudState.value.alive && isSolo) {
                        attackTimer = Random.nextFloat() * 3.5f + 2.8f
                        if (now - lastDroneDamageTimeSec.toLong() > 2200L) {
                            lastDroneDamageTimeSec = now.toFloat()
                            val proj = projectDrone(d, _hudState.value)
                            val beam = ActiveBeam(
                                id = UUID.randomUUID().toString(),
                                fromXFrac = proj.screenXFrac.coerceIn(0.05f, 0.95f),
                                fromYFrac = proj.screenYFrac.coerceIn(0.08f, 0.85f),
                                toXFrac = 0.5f,
                                toYFrac = 0.86f,
                                color = PlasmaMagenta,
                                widthDp = 6f,
                                createdAtMs = now
                            )
                            _hudState.update { it.copy(beams = (it.beams + beam).takeLast(14)) }
                            applyIncomingDamage(8 + d.kind.ordinal * 4, "${d.kind.name} DRONE")
                        }
                    }
                    d.copy(
                        yawDeg = wrapYaw(d.yawDeg + d.orbitSpeed * dt),
                        bobPhase = d.bobPhase + dt * 2.1f,
                        attackTimerSec = attackTimer
                    )
                }
                drones = updatedDrones.toMutableList()

                _hudState.update { state ->
                    // Reload progression
                    var ammo = state.ammo
                    var reloading = state.reloading
                    var reloadProgress = state.reloadProgress
                    if (reloading && reloadStartMs > 0L) {
                        reloadProgress = ((now - reloadStartMs).toFloat() / state.weapon.reloadMs).coerceIn(0f, 1f)
                        if (reloadProgress >= 1f) {
                            reloading = false
                            ammo = state.weapon.maxAmmo
                            reloadStartMs = 0L
                        }
                    }

                    // Respawn progression
                    var alive = state.alive
                    var hp = state.hp
                    var shield = state.shield
                    var respawnIn = 0
                    if (!alive && respawnAtMs > 0L) {
                        val remMs = respawnAtMs - now
                        if (remMs <= 0L) {
                            alive = true
                            hp = 100
                            shield = 100
                            respawnAtMs = 0L
                            if (!isSolo) {
                                emitEventAsync(CombatEventType.RESPAWN, state.weapon, null, 0)
                            }
                        } else {
                            respawnIn = ((remMs + 999L) / 1000L).toInt()
                        }
                    }

                    // Passive shield regen
                    if (alive && tickSecond && state.damageFlashAlpha < 0.05f && shield < 100) {
                        shield = (shield + 4).coerceAtMost(100)
                    }

                    val shieldPulseActive = now < shieldPulseEndMs
                    val shieldCooldownSec = ((shieldCooldownEndMs - now).coerceAtLeast(0L) / 1000L).toInt()

                    val remSec = if (tickSecond) (state.remainingSec - 1).coerceAtLeast(0) else state.remainingSec
                    if (remSec <= 0 && !matchFinished) {
                        finishMatch()
                    }

                    // Project all targets
                    val projectedList = buildList {
                        remotePlayersRaw
                            .filter { it.userId != currentUserId && it.alive }
                            .forEach { add(projectRemotePlayer(it, state)) }
                        drones.forEach { add(projectDrone(it, state)) }
                    }

                    val lockedTarget = projectedList.firstOrNull { target ->
                        !target.isFriendly && target.onScreen &&
                            sqrt(
                                (target.screenXFrac - 0.5f) * (target.screenXFrac - 0.5f) +
                                    (target.screenYFrac - 0.48f) * (target.screenYFrac - 0.48f)
                            ) < (state.weapon.spreadDeg / fovHorizontalDeg).coerceAtLeast(0.08f)
                    }

                    state.copy(
                        remainingSec = remSec,
                        ammo = ammo,
                        reloading = reloading,
                        reloadProgress = reloadProgress,
                        alive = alive,
                        hp = hp,
                        shield = shield,
                        respawnInSec = respawnIn,
                        shieldPulseActive = shieldPulseActive,
                        shieldCooldownSec = shieldCooldownSec,
                        hitMarkerAlpha = (state.hitMarkerAlpha - dt * 4.2f).coerceAtLeast(0f),
                        damageFlashAlpha = (state.damageFlashAlpha - dt * 2.4f).coerceAtLeast(0f),
                        muzzleFlashAlpha = (state.muzzleFlashAlpha - dt * 9f).coerceAtLeast(0f),
                        isTargetLocked = lockedTarget != null,
                        lockedTargetName = lockedTarget?.label,
                        targets = projectedList,
                        beams = state.beams.filter { now - it.createdAtMs < it.durationMs },
                        floatingDamages = state.floatingDamages.filter { now - it.createdAtMs < 750L },
                        killFeed = state.killFeed.filter { now - it.createdAtMs < 5000L }
                    )
                }

                // Periodic pose telemetry sync in multiplayer
                if (!isSolo && now - lastTelemetrySyncMs >= 260L) {
                    pushTelemetryNow()
                }
            }
        }
    }

    private fun projectRemotePlayer(player: RoomPlayer, state: ArenaHudState): ArenaTargetProjection {
        val dx = player.posX.toFloat() - state.posX
        val dz = player.posZ.toFloat() - state.posZ
        val dy = player.posY.toFloat() - state.posY
        val dist = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1.2f)
        val bearingDeg = Math.toDegrees(atan2(dx.toDouble(), (-dz).toDouble())).toFloat()
        val relYaw = wrapYaw(bearingDeg - state.yawDeg)
        val elevDeg = Math.toDegrees(atan2(dy.toDouble(), dist.toDouble())).toFloat()
        val relPitch = elevDeg - state.pitchDeg
        val screenX = 0.5f + relYaw / fovHorizontalDeg
        val screenY = 0.48f - relPitch / fovVerticalDeg
        val onScreen = abs(relYaw) <= fovHorizontalDeg * 0.6f && abs(relPitch) <= fovVerticalDeg * 0.6f
        val playerTeam = TeamSide.fromRaw(player.team)
        val isFriendly = state.gameMode == GameMode.SKIRMISH && playerTeam == state.myTeam
        return ArenaTargetProjection(
            id = player.userId,
            label = player.callsign.uppercase(),
            subLabel = if (isFriendly) "ALLY" else "ENEMY",
            screenXFrac = screenX,
            screenYFrac = screenY,
            distanceM = dist,
            hpFrac = (player.hp / 100f).coerceIn(0f, 1f),
            shieldFrac = (player.shield / 100f).coerceIn(0f, 1f),
            color = if (isFriendly) ElectricCyan else PlasmaMagenta,
            scale = (7f / dist).coerceIn(0.55f, 1.45f),
            isRemotePlayer = true,
            isFriendly = isFriendly,
            hitFlash = false,
            onScreen = onScreen,
            bearingDeg = relYaw
        )
    }

    private fun projectDrone(drone: HoloDrone, state: ArenaHudState): ArenaTargetProjection {
        val bobPitch = sin(drone.bobPhase) * 3.5f
        val relYaw = wrapYaw(drone.yawDeg - state.yawDeg)
        val relPitch = (drone.pitchDeg + bobPitch) - state.pitchDeg
        val screenX = 0.5f + relYaw / fovHorizontalDeg
        val screenY = 0.48f - relPitch / fovVerticalDeg
        val onScreen = abs(relYaw) <= fovHorizontalDeg * 0.6f && abs(relPitch) <= fovVerticalDeg * 0.6f
        return ArenaTargetProjection(
            id = drone.id,
            label = drone.kind.name,
            subLabel = "DRONE",
            screenXFrac = screenX,
            screenYFrac = screenY,
            distanceM = drone.distanceM,
            hpFrac = (drone.hp.toFloat() / drone.maxHp).coerceIn(0f, 1f),
            shieldFrac = 0f,
            color = drone.kind.color,
            scale = (7.5f / drone.distanceM).coerceIn(0.62f, 1.38f),
            isRemotePlayer = false,
            isFriendly = false,
            hitFlash = System.currentTimeMillis() < drone.hitFlashMs,
            onScreen = onScreen,
            bearingDeg = relYaw
        )
    }

    private fun spawnInitialDrones(count: Int) {
        drones.clear()
        repeat(count) { spawnDrone(spreadIndex = it, total = count) }
    }

    private fun spawnDrone(spreadIndex: Int? = null, total: Int = 5) {
        val kindRoll = Random.nextFloat()
        val kind = when {
            kindRoll < 0.55f -> DroneKind.SCOUT
            kindRoll < 0.85f -> DroneKind.STRIKER
            else -> DroneKind.CORE
        }
        val baseYaw = if (spreadIndex != null) {
            wrapYaw((spreadIndex * 360f / total) - 180f)
        } else {
            wrapYaw(_hudState.value.yawDeg + (Random.nextFloat() - 0.5f) * 140f)
        }
        drones.add(
            HoloDrone(
                id = UUID.randomUUID().toString(),
                kind = kind,
                yawDeg = baseYaw,
                pitchDeg = (Random.nextFloat() - 0.5f) * 26f,
                distanceM = Random.nextFloat() * 9f + 5.5f,
                hp = kind.maxHp,
                maxHp = kind.maxHp,
                orbitSpeed = (if (Random.nextBoolean()) 1f else -1f) * (Random.nextFloat() * 14f + 8f),
                bobPhase = Random.nextFloat() * 6.28f,
                attackTimerSec = Random.nextFloat() * 3.5f + 2.5f
            )
        )
    }

    private fun pushTelemetryNow() {
        val s = _hudState.value
        lastTelemetrySyncMs = System.currentTimeMillis()
        viewModelScope.launch {
            repository.pushPlayerTelemetry(
                roomId = roomId,
                alive = s.alive,
                hp = s.hp,
                shield = s.shield,
                score = s.score,
                kills = s.kills,
                deaths = s.deaths,
                streak = s.bestStreak,
                posX = s.posX.toDouble(),
                posY = s.posY.toDouble(),
                posZ = s.posZ.toDouble(),
                yawDeg = s.yawDeg.toDouble(),
                pitchDeg = s.pitchDeg.toDouble(),
                lastShotMs = lastFireMs
            )
        }
    }

    private fun syncTeamScore(addedPoints: Int) {
        val s = _hudState.value
        val nextCyan = if (s.myTeam == TeamSide.CYAN) s.cyanScore + addedPoints else s.cyanScore
        val nextSolar = if (s.myTeam == TeamSide.SOLAR) s.solarScore + addedPoints else s.solarScore
        viewModelScope.launch {
            repository.syncTeamScores(roomId, nextCyan.toLong(), nextSolar.toLong())
        }
    }

    private fun emitEventAsync(
        type: CombatEventType,
        weapon: WeaponType,
        targetId: String?,
        damage: Int
    ) {
        val s = _hudState.value
        val yawRad = Math.toRadians(s.yawDeg.toDouble())
        val pitchRad = Math.toRadians(s.pitchDeg.toDouble())
        val dirX = sin(yawRad) * cos(pitchRad)
        val dirY = sin(pitchRad)
        val dirZ = -cos(yawRad) * cos(pitchRad)
        viewModelScope.launch {
            repository.emitCombatEvent(
                roomId = roomId,
                type = type,
                weapon = weapon,
                targetId = targetId,
                damage = damage,
                originX = s.posX.toDouble(),
                originY = s.posY.toDouble(),
                originZ = s.posZ.toDouble(),
                dirX = dirX,
                dirY = dirY,
                dirZ = dirZ
            )
        }
    }

    fun endAndExitMatch() {
        if (!matchFinished) {
            finishMatch()
        }
    }

    private fun finishMatch() {
        if (matchFinished) return
        matchFinished = true
        val s = _hudState.value
        val accuracy = if (s.shotsFired == 0) 0 else ((s.shotsHit * 100f) / s.shotsFired).toInt().coerceIn(0, 100)
        val sortedStandings = remotePlayersRaw.sortedByDescending { it.score }
        val resultLabel = when {
            isSolo -> "COMPLETE"
            s.gameMode == GameMode.SKIRMISH -> {
                val myScore = if (s.myTeam == TeamSide.CYAN) s.cyanScore else s.solarScore
                val oppScore = if (s.myTeam == TeamSide.CYAN) s.solarScore else s.cyanScore
                when {
                    myScore > oppScore -> "VICTORY"
                    myScore < oppScore -> "DEFEAT"
                    else -> "DRAW"
                }
            }
            else -> if (sortedStandings.firstOrNull()?.userId == currentUserId) "VICTORY" else "COMPLETE"
        }
        val xpEarned = (s.score / 8) + s.kills * 35 + if (resultLabel == "VICTORY") 120 else 40

        val summary = MatchSummary(
            roomCode = s.roomCode,
            modeLabel = s.modeLabel,
            score = s.score,
            kills = s.kills,
            deaths = s.deaths,
            accuracyPct = accuracy,
            bestStreak = s.bestStreak,
            resultLabel = resultLabel,
            xpEarned = xpEarned,
            standings = sortedStandings
        )
        _hudState.update { it.copy(matchSummary = summary) }

        if (!matchResultSaved) {
            matchResultSaved = true
            viewModelScope.launch {
                if (!isSolo && s.isHost) {
                    repository.finishRoomMatch(
                        roomId = roomId,
                        teamCyanScore = s.cyanScore.toLong(),
                        teamSolarScore = s.solarScore.toLong(),
                        winnerId = sortedStandings.firstOrNull()?.userId
                    )
                }
                repository.recordMatchResult(
                    profile = initialProfile,
                    roomCode = s.roomCode,
                    mode = if (isSolo) "SOLO_RANGE" else s.gameMode.name,
                    score = s.score,
                    kills = s.kills,
                    deaths = s.deaths,
                    accuracyPct = accuracy,
                    bestStreak = s.bestStreak,
                    result = resultLabel,
                    xpEarned = xpEarned
                )
            }
        }
    }

    private fun wrapYaw(deg: Float): Float {
        var r = ((deg % 360f) + 360f) % 360f
        if (r > 180f) r -= 360f
        return r
    }

    companion object {
        const val SOLO_ROOM_ID = "SOLO"
    }
}
