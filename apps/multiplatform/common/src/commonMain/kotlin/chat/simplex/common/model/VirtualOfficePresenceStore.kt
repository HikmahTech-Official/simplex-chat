package chat.simplex.common.model

import androidx.compose.runtime.*
import chat.simplex.common.platform.appPreferences
import kotlinx.datetime.Clock
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

object VirtualOfficePresenceStore {
  private val pref = appPreferences.virtualOfficePresenceState
  private val _data = mutableStateOf(load())
  val data: State<VirtualOfficePresenceData> get() = _data

  private fun load(): VirtualOfficePresenceData {
    val raw = pref.get()
    if (raw.isNullOrBlank()) return VirtualOfficePresenceData()
    return runCatching { jsonShort.decodeFromString<VirtualOfficePresenceData>(raw) }.getOrDefault(VirtualOfficePresenceData())
  }

  private fun persist(data: VirtualOfficePresenceData) {
    pref.set(jsonShort.encodeToString(data))
    _data.value = data
  }

  fun isEnabled(userId: Long): Boolean = data.value.enabled[userId.toString()] == true

  fun setEnabled(userId: Long, enabled: Boolean) {
    val key = userId.toString()
    val state = data.value
    if (state.enabled[key] == enabled) return
    persist(state.copy(enabled = state.enabled + (key to enabled)))
  }

  fun self(userId: Long): SelfPresence = data.value.self[userId.toString()] ?: SelfPresence()

  fun setSelf(userId: Long, status: PresenceState, note: String): SelfPresence {
    val key = userId.toString()
    val state = data.value
    val current = state.self[key] ?: SelfPresence()
    val cleanNote = note.take(PresenceSignal.MAX_NOTE_LENGTH)
    if (current.status == status && current.note == cleanNote) return current
    val next = SelfPresence(
      status = status,
      note = cleanNote,
      seq = current.seq + 1,
      updatedAt = Clock.System.now().epochSeconds,
    )
    persist(state.copy(self = state.self + (key to next)))
    return next
  }

  fun recordReceived(recipientUserId: Long, contactId: Long, signal: PresenceSignal) {
    val userKey = recipientUserId.toString()
    val contactKey = contactId.toString()
    val state = data.value
    val existing = state.received[userKey]?.get(contactKey)
    val next = when {
      existing != null && signal.seq < existing.seq -> return
      existing != null && signal.seq == existing.seq -> existing.copy(receivedAt = Clock.System.now().epochSeconds)
      else -> ReceivedPresence(
        status = signal.status,
        note = signal.note,
        seq = signal.seq,
        receivedAt = Clock.System.now().epochSeconds,
      )
    }
    val contacts = state.received[userKey] ?: emptyMap()
    persist(state.copy(received = state.received + (userKey to (contacts + (contactKey to next)))))
  }

  fun receivedFor(recipientUserId: Long): Map<Long, ReceivedPresence> =
    data.value.received[recipientUserId.toString()].orEmpty().mapKeys { it.key.toLongOrNull() ?: -1 }
}
