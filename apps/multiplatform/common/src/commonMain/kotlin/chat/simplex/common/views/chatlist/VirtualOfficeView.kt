package chat.simplex.common.views.chatlist

import SectionBottomSpacer
import SectionDividerSpaced
import SectionItemView
import SectionTextFooter
import SectionView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import chat.simplex.common.platform.appPreferences
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.usersettings.SettingsActionItem
import chat.simplex.res.*
import kotlinx.coroutines.launch
import dev.icerock.moko.resources.compose.painterResource
import dev.icerock.moko.resources.compose.stringResource

enum class PresenceStatus(val key: String, val label: String, val color: Color) {
  ONLINE("online", "Online", Color(0xFF4CAF50)),
  AWAY("away", "Away", Color(0xFFFFC107)),
  BUSY("busy", "Busy", Color(0xFFF44336)),
  OFFLINE("offline", "Offline", Color(0xFF9E9E9E));

  companion object {
    fun fromKey(key: String): PresenceStatus = entries.firstOrNull { it.key == key } ?: ONLINE
  }
}

private data class TeamMemberRow(
  val name: String,
  val image: String?,
  val status: PresenceStatus?,
  val detail: String,
  val isSelf: Boolean = false,
)

@Composable
fun VirtualOfficeView() {
  val users = chatModel.users.map { it.user }
  val currentUser = chatModel.currentUser.value
  val chats = chatModel.chats.value

  val myStatus = remember { mutableStateOf(PresenceStatus.fromKey(appPreferences.virtualOfficeMyStatus.get() ?: "online")) }
  val myNote = remember { mutableStateOf(appPreferences.virtualOfficeMyNote.get() ?: "") }
  val selectedGroupId = remember { mutableStateOf(appPreferences.virtualOfficeTeamGroupId.get()) }

  val groupChats = remember(chats) {
    chats.mapNotNull { c -> (c.chatInfo as? ChatInfo.Group)?.let { c to it.groupInfo } }
      .filter { (_, g) -> g.membership.memberActive && !g.chatDeleted }
      .sortedBy { it.second.displayName.lowercase() }
  }
  val selectedGroup = remember(groupChats, selectedGroupId.value) {
    groupChats.firstOrNull { it.second.groupId == selectedGroupId.value } ?: groupChats.firstOrNull()
  }

  val groupMembers = remember { mutableStateOf<List<GroupMember>>(emptyList()) }
  val membersLoading = remember { mutableStateOf(false) }
  val membersError = remember { mutableStateOf<String?>(null) }
  val scope = rememberCoroutineScope()

  fun loadMembers() {
    val g = selectedGroup?.second ?: return
    selectedGroupId.value = g.groupId
    appPreferences.virtualOfficeTeamGroupId.set(g.groupId)
    membersLoading.value = true
    membersError.value = null
    withBGApi {
      try {
        val ms = chatModel.controller.apiListMembers(chatModel.remoteHostId(), g.groupId)
        withApi {
          groupMembers.value = ms ?: emptyList()
          membersLoading.value = false
        }
      } catch (e: Exception) {
        withApi {
          membersError.value = e.message ?: "Failed to load members"
          membersLoading.value = false
        }
      }
    }
  }

  LaunchedEffect(selectedGroup?.second?.groupId) {
    val g = selectedGroup?.second ?: return@LaunchedEffect
    selectedGroupId.value = g.groupId
    appPreferences.virtualOfficeTeamGroupId.set(g.groupId)
    loadMembers()
  }
  val members = groupMembers.value
  val memberRows = remember(members, selectedGroup?.second?.groupId, currentUser?.userId, myStatus.value, myNote.value) {
    val g = selectedGroup?.second
    if (g == null) emptyList()
    else buildList {
      // Self (current profile) first
      add(
        TeamMemberRow(
          name = (currentUser?.displayName ?: "You") + " (you)",
          image = currentUser?.image,
          status = myStatus.value,
          detail = myNote.value.ifBlank { "Manual status (only you see this until presence sharing is added)" },
          isSelf = true,
        )
      )
      // Other group members
      members
        .filter { it.memberId != g.membership.memberId }
        .sortedWith(compareBy({ memberStatusRank(it) }, { it.displayName.lowercase() }))
        .forEach { m ->
          add(
            TeamMemberRow(
              name = m.chatViewName,
              image = m.image,
              status = null, // no real presence protocol yet
              detail = memberDetail(m),
              isSelf = false,
            )
          )
        }
    }
  }

  val onlineCount = memberRows.count { it.status == PresenceStatus.ONLINE }
  val awayCount = memberRows.count { it.status == PresenceStatus.AWAY || it.status == PresenceStatus.BUSY }

  Column(
    Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(bottom = DEFAULT_PADDING)
  ) {
    AppBarTitle(stringResource(MR.strings.virtual_office))

    SectionView(stringResource(MR.strings.your_status).uppercase()) {
      StatusSelector(myStatus.value) { selected ->
        myStatus.value = selected
        appPreferences.virtualOfficeMyStatus.set(selected.key)
      }
      SectionDividerSpaced()
      NoteRow(myNote.value) { note ->
        myNote.value = note
        appPreferences.virtualOfficeMyNote.set(note)
      }
    }
    SectionTextFooter(stringResource(MR.strings.virtual_office_status_footer))

    SectionDividerSpaced(maxTopPadding = true)

    SectionView(stringResource(MR.strings.team_group).uppercase()) {
      if (groupChats.isEmpty()) {
        SectionItemView {
          Text(stringResource(MR.strings.no_groups_found_for_virtual_office), color = MaterialTheme.colors.secondary)
        }
      } else {
        GroupPicker(
          groups = groupChats.map { it.second },
          selectedGroupId = selectedGroupId.value,
          onSelect = { g ->
            selectedGroupId.value = g.groupId
            appPreferences.virtualOfficeTeamGroupId.set(g.groupId)
          }
        )
      }
    }
    SectionTextFooter(stringResource(MR.strings.virtual_office_group_footer))

    SectionDividerSpaced(maxTopPadding = true)

    SectionView(stringResource(MR.strings.local_profiles).uppercase()) {
      if (users.isEmpty()) {
        SectionItemView { Text(stringResource(MR.strings.no_local_profiles), color = MaterialTheme.colors.secondary) }
      } else {
        users.forEachIndexed { i, u ->
          LocalProfilePresenceRow(u, isCurrent = u.userId == currentUser?.userId && u.remoteHostId == currentUser?.remoteHostId, myStatus = myStatus.value)
          if (i < users.lastIndex) SectionDividerSpaced()
        }
      }
    }
    SectionTextFooter(stringResource(MR.strings.virtual_office_local_profiles_footer))

    SectionDividerSpaced(maxTopPadding = true)

    SectionView((stringResource(MR.strings.team_members) + if (selectedGroup != null) " • ${memberRows.size}" else "").uppercase()) {
      if (selectedGroup == null) {
        SectionItemView { Text(stringResource(MR.strings.select_group_to_see_members), color = MaterialTheme.colors.secondary) }
      } else {
        if (membersLoading.value) {
          SectionItemView {
            Row(verticalAlignment = Alignment.CenterVertically) {
              CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
              Spacer(Modifier.width(10.dp))
              Text(stringResource(MR.strings.loading_team_members), color = MaterialTheme.colors.secondary)
            }
          }
        }
        val err = membersError.value
        if (err != null) {
          SectionItemView { Text(err, color = MaterialTheme.colors.error) }
        }
        if (!membersLoading.value && memberRows.isEmpty()) {
          SectionItemView { Text(stringResource(MR.strings.no_members_found), color = MaterialTheme.colors.secondary) }
        } else if (memberRows.isNotEmpty()) {
          SectionItemView {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
              PresenceCountDot(PresenceStatus.ONLINE, onlineCount)
              PresenceCountDot(PresenceStatus.AWAY, awayCount)
              val unknown = memberRows.count { it.status == null }
              Text("$unknown unknown", color = MaterialTheme.colors.secondary, fontSize = 13.sp)
              Spacer(Modifier.weight(1f))
              Text(stringResource(MR.strings.refresh_verb), color = MaterialTheme.colors.primary, modifier = Modifier.clickable { loadMembers() })
            }
          }
          SectionDividerSpaced()
          memberRows.forEachIndexed { i, m ->
            TeamMemberRowView(m)
            if (i < memberRows.lastIndex) SectionDividerSpaced()
          }
        }
      }
    }
    SectionTextFooter(stringResource(MR.strings.virtual_office_members_footer))

    SectionBottomSpacer()
  }
}

@Composable
private fun StatusSelector(current: PresenceStatus, onSelect: (PresenceStatus) -> Unit) {
  Row(Modifier.fillMaxWidth().padding(horizontal = DEFAULT_PADDING, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    PresenceStatus.entries.forEach { status ->
      val selected = status == current
      Box(
        Modifier
          .clip(RoundedCornerShape(16.dp))
          .background(if (selected) status.color.copy(alpha = 0.18f) else Color.Transparent)
          .border(1.dp, if (selected) status.color else MaterialTheme.colors.secondary.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
          .clickable { onSelect(status) }
          .padding(horizontal = 10.dp, vertical = 6.dp)
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          PresenceDot(status.color)
          Text(status.label, color = if (selected) status.color else MaterialTheme.colors.secondary, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
        }
      }
    }
  }
}

@Composable
private fun NoteRow(note: String, onChange: (String) -> Unit) {
  var editing by remember { mutableStateOf(false) }
  var draft by remember { mutableStateOf(note) }
  SectionItemView(click = { editing = !editing; draft = note }) {
    Column(Modifier.fillMaxWidth()) {
      Text(stringResource(MR.strings.status_note), color = MaterialTheme.colors.onBackground)
      Spacer(Modifier.height(4.dp))
      if (editing) {
        TextField(
          value = draft,
          onValueChange = { draft = it; onChange(it) },
          modifier = Modifier.fillMaxWidth(),
          placeholder = { Text(stringResource(MR.strings.status_note_placeholder)) },
          singleLine = true,
          colors = TextFieldDefaults.textFieldColors(backgroundColor = Color.Transparent)
        )
      } else {
        Text(
          note.ifBlank { stringResource(MR.strings.status_note_placeholder) },
          color = MaterialTheme.colors.secondary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
  }
}

@Composable
private fun GroupPicker(groups: List<GroupInfo>, selectedGroupId: Long?, onSelect: (GroupInfo) -> Unit) {
  var expanded by remember { mutableStateOf(false) }
  val selected = groups.firstOrNull { it.groupId == selectedGroupId } ?: groups.firstOrNull()
  SectionItemView(click = { expanded = !expanded }) {
    Column(Modifier.fillMaxWidth()) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(MR.images.ic_group), contentDescription = null, tint = MaterialTheme.colors.secondary)
        Spacer(Modifier.width(8.dp))
        Text(selected?.displayName ?: stringResource(MR.strings.select_team_group), modifier = Modifier.weight(1f))
        Icon(painterResource(if (expanded) MR.images.ic_arrow_drop_up else MR.images.ic_arrow_drop_down), contentDescription = null, tint = MaterialTheme.colors.secondary)
      }
      if (expanded) {
        Spacer(Modifier.height(8.dp))
        groups.forEach { g ->
          val isSelected = g.groupId == selected?.groupId
          Row(
            Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(if (isSelected) MaterialTheme.colors.primary.copy(alpha = 0.08f) else Color.Transparent)
              .clickable { onSelect(g); expanded = false }
              .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            ProfileImage(size = 28.dp, image = g.image, color = MaterialTheme.colors.secondaryVariant.mixWith(MaterialTheme.colors.onBackground, 0.97f))
            Spacer(Modifier.width(10.dp))
            Text(g.displayName, modifier = Modifier.weight(1f), color = if (isSelected) MaterialTheme.colors.primary else MaterialTheme.colors.onBackground)
            if (isSelected) {
              Icon(painterResource(MR.images.ic_check), contentDescription = null, tint = MaterialTheme.colors.primary)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LocalProfilePresenceRow(u: User, isCurrent: Boolean, myStatus: PresenceStatus) {
  SectionItemView {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      ProfileImage(size = 42.dp, image = u.image, color = MaterialTheme.colors.secondaryVariant.mixWith(MaterialTheme.colors.onBackground, 0.97f))
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        Text(u.displayName, fontWeight = if (isCurrent) FontWeight.Medium else FontWeight.Normal)
        val detail = when {
          isCurrent -> "This device • ${myStatus.label}"
          u.activeUser -> "Active profile on this device"
          u.hidden -> "Hidden profile on this device"
          else -> "Profile on this device"
        }
        Text(detail, color = MaterialTheme.colors.secondary, fontSize = 13.sp)
      }
      PresenceDot(if (isCurrent) myStatus.color else if (u.activeUser) PresenceStatus.ONLINE.color else PresenceStatus.OFFLINE.color)
      Spacer(Modifier.width(8.dp))
      Text(
        if (isCurrent) myStatus.label else if (u.activeUser) "Active" else "Offline",
        color = if (isCurrent) myStatus.color else MaterialTheme.colors.secondary,
        fontSize = 13.sp
      )
    }
  }
}

@Composable
private fun TeamMemberRowView(m: TeamMemberRow) {
  SectionItemView {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      ProfileImage(size = 42.dp, image = m.image, color = MaterialTheme.colors.secondaryVariant.mixWith(MaterialTheme.colors.onBackground, 0.97f))
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        Text(m.name, fontWeight = if (m.isSelf) FontWeight.Medium else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(m.detail, color = MaterialTheme.colors.secondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
      val color = m.status?.color ?: MaterialTheme.colors.secondary.copy(alpha = 0.4f)
      PresenceDot(color)
      Spacer(Modifier.width(8.dp))
      Text(m.status?.label ?: "Unknown", color = color, fontSize = 13.sp)
    }
  }
}

@Composable
private fun PresenceDot(color: Color) {
  Box(Modifier.size(10.dp).clip(CircleShape).background(color))
}

@Composable
private fun PresenceCountDot(status: PresenceStatus, count: Int) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    PresenceDot(status.color)
    Text("$count ${status.label.lowercase()}", color = MaterialTheme.colors.secondary, fontSize = 13.sp)
  }
}

private fun memberDetail(m: GroupMember): String {
  val role = when (m.memberRole) {
    GroupMemberRole.Owner -> "owner"
    GroupMemberRole.Admin -> "admin"
    GroupMemberRole.Observer -> "observer"
    else -> "member"
  }
  val conn = when (m.activeConn?.connStatus) {
    is ConnStatus.Ready -> "connected"
    is ConnStatus.SndReady -> "connected"
    null -> "no direct connection"
    else -> "not connected"
  }
  return "$role • $conn • presence unknown (not shared)"
}

private fun memberStatusRank(m: GroupMember): Int = when (m.memberStatus) {
  GroupMemberStatus.MemConnected -> 0
  GroupMemberStatus.MemCreator -> 0
  GroupMemberStatus.MemComplete -> 1
  else -> 2
}
