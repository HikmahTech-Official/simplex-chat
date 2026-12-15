package chat.simplex.common.views.chatlist

import SectionBottomSpacer
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.platform.chatModel
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.painterResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock

@Composable
fun VirtualOfficeView() {
  val users = chatModel.users.map { it.user }.filter { it.remoteHostId == null }
  val presence by VirtualOfficePresenceStore.data
  val contacts = remember { mutableStateOf<Map<Long, List<Contact>>>(emptyMap()) }
  val customDrafts = remember { mutableStateMapOf<Long, String>() }
  var now by remember { mutableStateOf(Clock.System.now().epochSeconds) }

  LaunchedEffect(Unit) {
    while (true) {
      now = Clock.System.now().epochSeconds
      delay(30_000L)
    }
  }

  val userIds = users.map { it.userId }
  LaunchedEffect(userIds.joinToString(",")) {
    val loaded = LinkedHashMap<Long, List<Contact>>()
    withBGApi {
      users.forEach { user ->
        val direct = ChatController.apiGetChatsForUser(null, user.userId).mapNotNull { chat ->
          (chat.chatInfo as? ChatInfo.Direct)?.contact
        }.filter { contact ->
          !contact.chatDeleted && contact.active && (contact.ready || contact.sndReady)
        }.sortedBy { it.displayName.lowercase() }
        loaded[user.userId] = direct
      }
      withApi { contacts.value = loaded }
    }
  }

  Column(
    Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = DEFAULT_PADDING, vertical = DEFAULT_PADDING)
  ) {
    if (users.isEmpty()) {
      Text(stringResource(MR.strings.no_local_profiles), color = MaterialTheme.colors.secondary)
    } else {
      users.forEach { user ->
        ProfilePresenceCard(
          user = user,
          presence = presence,
          contacts = contacts.value[user.userId].orEmpty(),
          now = now,
          draft = customDrafts[user.userId] ?: (presence.self[user.userId.toString()]?.note ?: ""),
          onDraftChange = { customDrafts[user.userId] = it },
        )
        Spacer(Modifier.height(12.dp))
      }
    }
    SectionBottomSpacer()
  }
}

@Composable
private fun ProfilePresenceCard(
  user: User,
  presence: VirtualOfficePresenceData,
  contacts: List<Contact>,
  now: Long,
  draft: String,
  onDraftChange: (String) -> Unit,
) {
  val userKey = user.userId.toString()
  val enabled = presence.enabled[userKey] == true
  val self = presence.self[userKey] ?: SelfPresence()
  val received = VirtualOfficePresenceStore.receivedFor(user.userId)

  Card(
    Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    elevation = 2.dp,
    backgroundColor = MaterialTheme.colors.surface,
  ) {
    Column(Modifier.padding(16.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        ProfileImage(
          size = 42.dp,
          image = user.image,
          color = MaterialTheme.colors.secondaryVariant.mixWith(MaterialTheme.colors.onBackground, 0.97f),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
          Text(user.displayName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(
            stringResource(if (enabled) MR.strings.presence_sharing_on else MR.strings.presence_sharing_off),
            color = MaterialTheme.colors.secondary,
            fontSize = 13.sp,
          )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
          checked = enabled,
          onCheckedChange = { checked ->
            val current = VirtualOfficePresenceStore.self(user.userId)
            VirtualOfficePresenceStore.setSelf(
              user.userId,
              if (checked) PresenceState.ONLINE else PresenceState.OFFLINE,
              if (checked) current.note else "",
            )
            VirtualOfficePresenceStore.setEnabled(user.userId, checked)
            VirtualOfficePresenceManager.sendNow()
          },
        )
      }

      Spacer(Modifier.height(14.dp))
      Text(stringResource(MR.strings.your_status), fontSize = 13.sp, color = MaterialTheme.colors.secondary)
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PresenceState.entries.forEach { status ->
          val selected = self.status == status
          val color = presenceColor(status)
          Box(
            Modifier
              .clip(RoundedCornerShape(14.dp))
              .background(if (selected) color.copy(alpha = 0.18f) else Color.Transparent)
              .border(1.dp, if (selected) color else MaterialTheme.colors.secondary.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
              .clickable {
                VirtualOfficePresenceStore.setSelf(user.userId, status, draft)
                VirtualOfficePresenceManager.sendNow()
              }
              .padding(horizontal = 9.dp, vertical = 5.dp),
          ) {
            Text(
              stringResource(status.label),
              color = if (selected) color else MaterialTheme.colors.secondary,
              fontSize = 12.sp,
              fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            )
          }
        }
      }

      if (self.status == PresenceState.CUSTOM) {
        Spacer(Modifier.height(10.dp))
        TextField(
          value = draft,
          onValueChange = { value ->
            val capped = value.take(PresenceSignal.MAX_NOTE_LENGTH)
            onDraftChange(capped)
            if (capped.isNotBlank()) {
              VirtualOfficePresenceStore.setSelf(user.userId, PresenceState.CUSTOM, capped)
              VirtualOfficePresenceManager.sendNow()
            }
          },
          modifier = Modifier.fillMaxWidth(),
          placeholder = { Text(stringResource(MR.strings.status_note_placeholder)) },
          singleLine = true,
          colors = TextFieldDefaults.textFieldColors(backgroundColor = Color.Transparent),
        )
        val error = if (draft.isBlank()) stringResource(MR.strings.presence_custom_note_required) else ""
        Text(
          if (error.isNotEmpty()) error else "${draft.length}/${PresenceSignal.MAX_NOTE_LENGTH}",
          color = if (error.isNotEmpty()) MaterialTheme.colors.error else MaterialTheme.colors.secondary,
          fontSize = 12.sp,
        )
      }

      Spacer(Modifier.height(14.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(MR.strings.presence_contacts).uppercase(), fontSize = 12.sp, color = MaterialTheme.colors.secondary)
        Spacer(Modifier.width(6.dp))
        Text("${contacts.size}", fontSize = 12.sp, color = MaterialTheme.colors.secondary)
      }
      Spacer(Modifier.height(6.dp))

      if (contacts.isEmpty()) {
        Text(stringResource(MR.strings.presence_no_contacts), color = MaterialTheme.colors.secondary, fontSize = 13.sp)
      } else {
        val sorted = contacts.sortedWith(compareBy({ contactPresenceRank(received[it.contactId], now) }, { it.displayName.lowercase() }))
        sorted.forEachIndexed { index, contact ->
          ContactPresenceRow(contact, received[contact.contactId], now)
          if (index < sorted.lastIndex) Divider(color = MaterialTheme.colors.secondary.copy(alpha = 0.12f))
        }
      }
    }
  }
}

@Composable
private fun ContactPresenceRow(contact: Contact, presence: ReceivedPresence?, now: Long) {
  val state = when {
    presence == null -> null
    now - presence.receivedAt > ReceivedPresence.STALE_AFTER_SECONDS -> PresenceState.OFFLINE
    else -> presence.status
  }
  Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
    ProfileImage(
      size = 32.dp,
      image = contact.image,
      color = MaterialTheme.colors.secondaryVariant.mixWith(MaterialTheme.colors.onBackground, 0.97f),
    )
    Spacer(Modifier.width(10.dp))
    Column(Modifier.weight(1f)) {
      Text(contact.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (presence != null && presence.status == PresenceState.CUSTOM && state == PresenceState.CUSTOM) {
        Text(presence.note, color = MaterialTheme.colors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    Spacer(Modifier.width(8.dp))
    PresenceDot(if (state == null) MaterialTheme.colors.secondary.copy(alpha = 0.4f) else presenceColor(state))
    Spacer(Modifier.width(6.dp))
    Text(
      stringResource(state?.label ?: MR.strings.presence_unknown),
      color = if (state == null) MaterialTheme.colors.secondary else presenceColor(state),
      fontSize = 12.sp,
    )
  }
}

@Composable
private fun PresenceDot(color: Color) {
  Box(Modifier.size(9.dp).clip(CircleShape).background(color))
}

private fun contactPresenceRank(presence: ReceivedPresence?, now: Long): Int {
  if (presence == null) return 3
  if (now - presence.receivedAt > ReceivedPresence.STALE_AFTER_SECONDS) return 2
  return when (presence.status) {
    PresenceState.ONLINE -> 0
    PresenceState.AWAY, PresenceState.BUSY, PresenceState.CUSTOM -> 1
    PresenceState.OFFLINE -> 2
  }
}

@Composable
private fun presenceColor(state: PresenceState): Color = when (state) {
  PresenceState.ONLINE -> Color(0xFF4CAF50)
  PresenceState.AWAY -> Color(0xFFFFC107)
  PresenceState.BUSY -> Color(0xFFF44336)
  PresenceState.CUSTOM -> Color(0xFF2196F3)
  PresenceState.OFFLINE -> Color(0xFF9E9E9E)
}

private val PresenceState.label: StringResource get() = when (this) {
  PresenceState.ONLINE -> MR.strings.presence_online
  PresenceState.AWAY -> MR.strings.presence_away
  PresenceState.BUSY -> MR.strings.presence_busy
  PresenceState.CUSTOM -> MR.strings.presence_custom
  PresenceState.OFFLINE -> MR.strings.presence_offline
}
