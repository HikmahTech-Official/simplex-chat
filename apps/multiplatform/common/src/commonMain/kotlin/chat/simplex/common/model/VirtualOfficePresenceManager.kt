package chat.simplex.common.model

import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.chatModel
import kotlinx.coroutines.*
import kotlinx.datetime.Clock
import kotlinx.serialization.encodeToString
import kotlin.time.Duration.Companion.minutes

object VirtualOfficePresenceManager {
  private const val MIN_SEND_GAP_SECONDS = 10L

  private var heartbeatJob: Job? = null
  private val lastSent = mutableMapOf<Long, Long>()
  private val offlineSent = mutableSetOf<Long>()

  fun start() {
    if (heartbeatJob?.isActive == true) return
    heartbeatJob = CoroutineScope(Dispatchers.IO).launch {
      while (isActive) {
        runCatching { sendAll(force = false) }
        delay(3.minutes)
      }
    }
  }

  fun sendNow() {
    CoroutineScope(Dispatchers.IO).launch {
      runCatching { sendAll(force = true) }
    }
  }

  private suspend fun sendAll(force: Boolean) {
    val now = Clock.System.now().epochSeconds
    val state = VirtualOfficePresenceStore.data.value
    val users = chatModel.users.map { it.user }.filter { it.remoteHostId == null }
    for (user in users) {
      val userKey = user.userId.toString()
      val enabled = state.enabled[userKey] == true
      val self = state.self[userKey] ?: SelfPresence()
      // Disabled profiles only send one final Offline signal, nothing else.
      if (!enabled && self.status != PresenceState.OFFLINE) continue
      if (self.status == PresenceState.OFFLINE) {
        if (!force || !offlineSent.add(user.userId)) continue
      } else {
        offlineSent.remove(user.userId)
        if (!enabled) continue
      }
      if (!force && now - (lastSent[user.userId] ?: 0) < MIN_SEND_GAP_SECONDS) continue
      sendToContacts(user.userId, self, now)
      lastSent[user.userId] = now
    }
  }

  private suspend fun sendToContacts(userId: Long, self: SelfPresence, now: Long) {
    if (self.status == PresenceState.CUSTOM && self.note.isBlank()) return
    val signal = PresenceSignal(
      status = self.status,
      note = self.note,
      seq = self.seq,
      sentAt = now,
    )
    val text = jsonShort.encodeToString(signal)
    val messages = listOf(ComposedMessage(null, null, MsgContent.MCText(text), emptyMap()))
    val chats = try {
      ChatController.apiGetChatsForUser(null, userId)
    } catch (e: Exception) {
      Log.e(TAG, "presence: failed to get chats for user $userId: ${e.message}")
      return
    }
    for (chat in chats) {
      val contact = (chat.chatInfo as? ChatInfo.Direct)?.contact ?: continue
      if (contact.chatDeleted || !contact.active || !(contact.ready || contact.sndReady)) continue
      try {
        ChatController.apiSendMessagesForUser(
          rh = null,
          userId = userId,
          type = ChatType.Direct,
          id = contact.contactId,
          scope = null,
          sendAsGroup = false,
          live = false,
          ttl = null,
          sign = false,
          composedMessages = messages,
        )
      } catch (e: Exception) {
        Log.e(TAG, "presence: failed to send to contact ${contact.contactId}: ${e.message}")
      }
    }
  }
}
