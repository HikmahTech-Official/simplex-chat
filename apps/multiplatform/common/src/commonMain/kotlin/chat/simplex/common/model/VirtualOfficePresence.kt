package chat.simplex.common.model

import kotlinx.datetime.Clock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

@Serializable
enum class PresenceState {
  @SerialName("online") ONLINE,
  @SerialName("away") AWAY,
  @SerialName("busy") BUSY,
  @SerialName("custom") CUSTOM,
  @SerialName("offline") OFFLINE;

  val key: String get() = when (this) {
    ONLINE -> "online"
    AWAY -> "away"
    BUSY -> "busy"
    CUSTOM -> "custom"
    OFFLINE -> "offline"
  }

  companion object {
    fun fromKey(key: String?): PresenceState = entries.firstOrNull { it.key == key } ?: OFFLINE
  }
}

@Serializable
data class PresenceSignal(
  val v: Int = 1,
  val kind: String = KIND,
  val status: PresenceState,
  val note: String = "",
  val seq: Long = 0,
  val sentAt: Long = 0,
) {
  companion object {
    const val KIND = "virtual-office-presence"
    const val MAX_NOTE_LENGTH = 80

    fun fromMessage(text: String): PresenceSignal? {
      if (!text.contains("\"kind\":\"$KIND\"")) return null
      val signal = runCatching { jsonShort.decodeFromString<PresenceSignal>(text) }.getOrNull() ?: return null
      if (signal.v != 1 || signal.kind != KIND || signal.note.length > MAX_NOTE_LENGTH) return null
      if (signal.status == PresenceState.CUSTOM && signal.note.isBlank()) return null
      return signal
    }
  }
}

@Serializable
data class SelfPresence(
  val status: PresenceState = PresenceState.OFFLINE,
  val note: String = "",
  val seq: Long = 0,
  val updatedAt: Long = 0,
)

@Serializable
data class ReceivedPresence(
  val status: PresenceState,
  val note: String,
  val seq: Long,
  val receivedAt: Long,
) {
  val isStale: Boolean get() = Clock.System.now().epochSeconds - receivedAt > STALE_AFTER_SECONDS

  companion object {
    const val STALE_AFTER_SECONDS = 7 * 60L
  }
}

@Serializable
data class VirtualOfficePresenceData(
  val enabled: Map<String, Boolean> = emptyMap(),
  val self: Map<String, SelfPresence> = emptyMap(),
  val received: Map<String, Map<String, ReceivedPresence>> = emptyMap(),
)
