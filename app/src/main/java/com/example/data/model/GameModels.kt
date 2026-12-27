package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HyperVolt
import com.example.ui.theme.IonViolet
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SolarCoral
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

// --- Enums (Safe Deserialization via firstOrNull) ---

enum class WeaponType(
    val displayName: String,
    val tag: String,
    val damage: Int,
    val fireCooldownMs: Long,
    val maxAmmo: Int,
    val reloadMs: Long,
    val spreadDeg: Float,
    val rangeM: Float,
    val beamWidth: Float,
    val statPower: Float,
    val statRate: Float,
    val statRange: Float,
) {
    PULSE(
        displayName = "Pulse Rifle",
        tag = "AUTO",
        damage = 22,
        fireCooldownMs = 170L,
        maxAmmo = 24,
        reloadMs = 1200L,
        spreadDeg = 6.5f,
        rangeM = 28f,
        beamWidth = 10f,
        statPower = 0.62f,
        statRate = 0.88f,
        statRange = 0.72f
    ),
    PRISM(
        displayName = "Prism Scatter",
        tag = "BURST",
        damage = 38,
        fireCooldownMs = 460L,
        maxAmmo = 8,
        reloadMs = 1450L,
        spreadDeg = 13.5f,
        rangeM = 16f,
        beamWidth = 16f,
        statPower = 0.88f,
        statRate = 0.48f,
        statRange = 0.45f
    ),
    RAIL(
        displayName = "Rail Lance",
        tag = "PRECISION",
        damage = 58,
        fireCooldownMs = 760L,
        maxAmmo = 5,
        reloadMs = 1700L,
        spreadDeg = 4.2f,
        rangeM = 45f,
        beamWidth = 7f,
        statPower = 0.98f,
        statRate = 0.30f,
        statRange = 0.98f
    );

    companion object {
        fun fromRaw(raw: String?): WeaponType =
            entries.firstOrNull { it.name == raw } ?: PULSE
    }
}

enum class AvatarAccent(val label: String, val color: Color) {
    CYAN("Cyan", ElectricCyan),
    MAGENTA("Magenta", PlasmaMagenta),
    VOLT("Volt", HyperVolt),
    VIOLET("Violet", IonViolet);

    companion object {
        fun fromRaw(raw: String?): AvatarAccent =
            entries.firstOrNull { it.name == raw } ?: CYAN
    }
}

enum class GameMode(val label: String, val shortDesc: String) {
    SKIRMISH("Team Skirmish", "Cyan vs Solar squads"),
    FFA("Free-For-All", "Every pilot for themselves"),
    BLITZ("Target Blitz", "Rivals + bonus AR drones");

    companion object {
        fun fromRaw(raw: String?): GameMode =
            entries.firstOrNull { it.name == raw } ?: SKIRMISH
    }
}

enum class TeamSide(val label: String, val color: Color) {
    CYAN("CYAN", ElectricCyan),
    SOLAR("SOLAR", SolarCoral);

    companion object {
        fun fromRaw(raw: String?): TeamSide =
            entries.firstOrNull { it.name == raw } ?: CYAN
    }
}

enum class CombatEventType {
    SHOT, HIT, ELIM, RESPAWN, SHIELD;

    companion object {
        fun fromRaw(raw: String?): CombatEventType =
            entries.firstOrNull { it.name == raw } ?: SHOT
    }
}

// --- Firestore Models (All defaults, @Keep, @IgnoreExtraProperties, @DocumentId, nullable Timestamp?) ---

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val callsign: String = "Pilot",
    val avatarColor: String = AvatarAccent.CYAN.name,
    val preferredWeapon: String = WeaponType.PULSE.name,
    val totalKills: Long = 0L,
    val totalDeaths: Long = 0L,
    val matchesPlayed: Long = 0L,
    val matchesWon: Long = 0L,
    val xp: Long = 0L,
    val bestScore: Long = 0L,
    val bestStreak: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val rankLevel: Int get() = (xp / 500L).toInt() + 1
    val xpInLevel: Float get() = ((xp % 500L).toFloat() / 500f).coerceIn(0f, 1f)
    val kdRatio: String
        get() = if (totalDeaths == 0L) "$totalKills.0" else String.format("%.2f", totalKills.toDouble() / totalDeaths)
}

@Keep
@IgnoreExtraProperties
data class MatchHistoryEntry(
    @DocumentId val id: String = "",
    val roomCode: String = "SOLO",
    val mode: String = "SOLO_RANGE",
    val score: Long = 0L,
    val kills: Long = 0L,
    val deaths: Long = 0L,
    val accuracyPct: Long = 0L,
    val bestStreak: Long = 0L,
    val result: String = "COMPLETE",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Room(
    @DocumentId val id: String = "",
    val hostId: String = "",
    val roomCode: String = "",
    val roomName: String = "",
    val mode: String = GameMode.SKIRMISH.name,
    val status: String = "waiting",
    val maxPlayers: Long = 4L,
    val durationSec: Long = 120L,
    val memberUids: List<String> = emptyList(),
    val teamCyanScore: Long = 0L,
    val teamSolarScore: Long = 0L,
    val winnerId: String? = null,
    @ServerTimestamp val startedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class RoomPlayer(
    @DocumentId val id: String = "",
    val userId: String = "",
    val roomId: String = "",
    val callsign: String = "Pilot",
    val team: String = TeamSide.CYAN.name,
    val weapon: String = WeaponType.PULSE.name,
    val avatarColor: String = AvatarAccent.CYAN.name,
    val ready: Boolean = false,
    val alive: Boolean = true,
    val hp: Long = 100L,
    val shield: Long = 100L,
    val score: Long = 0L,
    val kills: Long = 0L,
    val deaths: Long = 0L,
    val streak: Long = 0L,
    val posX: Double = 0.0,
    val posY: Double = 0.0,
    val posZ: Double = 0.0,
    val yawDeg: Double = 0.0,
    val pitchDeg: Double = 0.0,
    val lastShotMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CombatEvent(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val targetId: String? = null,
    val roomId: String = "",
    val type: String = CombatEventType.SHOT.name,
    val weapon: String = WeaponType.PULSE.name,
    val damage: Long = 0L,
    val originX: Double = 0.0,
    val originY: Double = 0.0,
    val originZ: Double = 0.0,
    val dirX: Double = 0.0,
    val dirY: Double = 0.0,
    val dirZ: Double = -1.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

// --- In-Memory Arena Combat Models ---

enum class DroneKind(val maxHp: Int, val scoreValue: Int, val radiusDeg: Float, val color: Color) {
    SCOUT(40, 100, 7.5f, PlasmaMagenta),
    STRIKER(70, 180, 6.2f, SolarCoral),
    CORE(100, 300, 5.5f, HyperVolt)
}

data class HoloDrone(
    val id: String,
    val kind: DroneKind,
    val yawDeg: Float,
    val pitchDeg: Float,
    val distanceM: Float,
    val hp: Int,
    val maxHp: Int,
    val orbitSpeed: Float,
    val bobPhase: Float,
    val attackTimerSec: Float,
    val hitFlashMs: Long = 0L
)

data class ActiveBeam(
    val id: String,
    val fromXFrac: Float,
    val fromYFrac: Float,
    val toXFrac: Float,
    val toYFrac: Float,
    val color: Color,
    val widthDp: Float,
    val createdAtMs: Long,
    val durationMs: Long = 220L
)

data class FloatingDamage(
    val id: String,
    val xFrac: Float,
    val yFrac: Float,
    val text: String,
    val color: Color,
    val createdAtMs: Long
)

data class KillFeedItem(
    val id: String,
    val text: String,
    val color: Color,
    val createdAtMs: Long
)

data class ArenaTargetProjection(
    val id: String,
    val label: String,
    val subLabel: String,
    val screenXFrac: Float,
    val screenYFrac: Float,
    val distanceM: Float,
    val hpFrac: Float,
    val shieldFrac: Float,
    val color: Color,
    val scale: Float,
    val isRemotePlayer: Boolean,
    val isFriendly: Boolean,
    val hitFlash: Boolean,
    val onScreen: Boolean,
    val bearingDeg: Float
)

data class MatchSummary(
    val roomCode: String,
    val modeLabel: String,
    val score: Int,
    val kills: Int,
    val deaths: Int,
    val accuracyPct: Int,
    val bestStreak: Int,
    val resultLabel: String,
    val xpEarned: Int,
    val standings: List<RoomPlayer>
)

enum class TrackingMode(val label: String) {
    ARCORE("ARCORE 6DoF"),
    CAMERA_GYRO("CAM + GYRO"),
    TACTICAL_SIM("GYRO ARENA")
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
