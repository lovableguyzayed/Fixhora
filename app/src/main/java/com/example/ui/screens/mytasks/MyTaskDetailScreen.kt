package com.example.ui.screens.mytasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.ChatRepository
import com.example.data.room.CancelReason
import com.example.data.room.ChatMessageEntity
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.fullAddress
import com.example.data.room.helperLeft
import com.example.data.room.isOpenToHelpers
import com.example.data.room.isOwnedBy
import com.example.ui.components.AppDialog
import com.example.ui.components.BentoAction
import com.example.ui.components.BentoActionRow
import com.example.ui.components.BentoCard
import com.example.ui.components.BentoTag
import com.example.ui.components.ChatInputBar
import com.example.ui.components.CircleIconButton
import com.example.ui.components.FixTopBar
import com.example.ui.components.InitialsAvatar
import com.example.ui.components.MessageBubble
import com.example.ui.components.PillChip
import com.example.ui.format.awaitsCustomerConfirmation
import com.example.ui.format.canBePostedAgain
import com.example.ui.format.customerStatusDetail
import com.example.ui.format.customerStatusLabel
import com.example.ui.format.hasAssignedHelper
import com.example.ui.format.isCancellableByCustomer
import com.example.ui.format.isDeletableByCustomer
import com.example.ui.format.label
import com.example.ui.format.priceText
import com.example.ui.format.ratingText
import com.example.ui.format.relativeTimeText
import com.example.ui.format.rupees
import com.example.ui.format.scheduleText
import com.example.ui.format.taskLocationText
import com.example.ui.screens.safety.ReportAction
import com.example.ui.screens.taskflow.categoryBento
import com.example.ui.screens.taskflow.dummyCategories
import com.example.ui.theme.Bento
import com.example.ui.theme.FixTheme
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import com.example.util.dialMobile

/**
 * One of the customer's tasks: what it says, where it stands, who took it, and the conversation.
 *
 * The chat lives here rather than in its own tab because a customer's message is always *about* a
 * task. The worker side needs a thread list because it deals with many customers; the customer is
 * only ever talking about the job in front of them.
 *
 * The summary scrolls with the conversation so a long chat cannot squeeze it off the screen; the
 * helper's name and call button stay pinned above, because reaching them is what this screen is
 * most often opened for.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyTaskDetailScreen(
  task: TaskEntity,
  messages: List<ChatMessageEntity>,
  onBack: () -> Unit,
  onSend: (String) -> Unit,
  onCancelTask: (CancelReason?) -> Unit,
  onDeleteTask: () -> Unit = {},
  helper: AssignedHelper? = null,
  onConfirmCompletion: (rating: Int, review: String) -> Unit = { _, _ -> },
  onReopenTask: () -> Unit = {},
  onFindAnotherHelper: () -> Unit = {},
  offers: List<InterestedHelper> = emptyList(),
  onChooseHelper: (helperId: String, price: Int?) -> Unit = { _, _ -> },
  onAnswerPrice: (price: Int, accept: Boolean) -> Unit = { _, _ -> },
  onReportHelper: (helperId: String) -> Unit = {},
  onSeeReviews: (helperId: String) -> Unit = {},
  onEditTask: () -> Unit = {},
  onPostAgain: () -> Unit = {},
) {
  val colors = FixTheme.colors
  val context = LocalContext.current
  var draft by rememberSaveable { mutableStateOf("") }
  var confirmingCancel by rememberSaveable { mutableStateOf(false) }
  var confirmingDelete by rememberSaveable { mutableStateOf(false) }
  var confirmingReplace by rememberSaveable { mutableStateOf(false) }
  var choosing by rememberSaveable { mutableStateOf<String?>(null) }
  // Offers outlive the choice, in case the chosen helper drops out, but are only asked about while
  // there is a choice to make.
  val openOffers = if (task.isOpenToHelpers()) offers else emptyList()

  openOffers.firstOrNull { it.helperId == choosing }?.let { chosen ->
    AppDialog(
      onDismissRequest = { choosing = null },
      title = {
        Text(
          stringResource(R.string.choose_title, chosen.profile.name ?: stringResource(R.string.helper_fallback_name)),
          fontWeight = FontWeight.SemiBold,
        )
      },
      text = {
        // A guest has given no number, so there is none to say will be shown.
        val guest = task.ownerId == TaskEntity.GUEST_OWNER_ID
        Column {
          Text(
            chosen.price?.let { stringResource(R.string.choose_price, rupees(it)) }
              ?: stringResource(R.string.choose_price_missing),
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold,
          )
          Spacer(Modifier.height(Spacing.sm))
          Text(stringResource(if (guest) R.string.choose_body_guest else R.string.choose_body))
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            choosing = null
            onChooseHelper(chosen.helperId, chosen.price)
          }
        ) {
          Text(stringResource(R.string.choose_confirm), color = colors.primary, fontWeight = FontWeight.SemiBold)
        }
      },
      dismissButton = {
        TextButton(onClick = { choosing = null }) {
          Text(stringResource(R.string.update_action_not_now), color = colors.textSecondary)
        }
      },
    )
  }

  if (confirmingDelete) {
    AppDialog(
      onDismissRequest = { confirmingDelete = false },
      title = { Text(stringResource(R.string.mytasks_delete_title), fontWeight = FontWeight.SemiBold) },
      text = { Text(stringResource(R.string.mytasks_delete_body)) },
      confirmButton = {
        TextButton(
          onClick = {
            confirmingDelete = false
            onDeleteTask()
          }
        ) {
          Text(stringResource(R.string.mytasks_delete_confirm), color = colors.danger, fontWeight = FontWeight.SemiBold)
        }
      },
      dismissButton = {
        TextButton(onClick = { confirmingDelete = false }) {
          Text(stringResource(R.string.mytasks_cancel_keep), color = colors.textSecondary)
        }
      },
    )
  }

  if (confirmingReplace) {
    AppDialog(
      onDismissRequest = { confirmingReplace = false },
      title = { Text(stringResource(R.string.mytasks_replace_title), fontWeight = FontWeight.SemiBold) },
      text = {
        Text(stringResource(R.string.mytasks_replace_body, helper?.name ?: stringResource(R.string.helper_fallback_name)))
      },
      confirmButton = {
        TextButton(
          onClick = {
            confirmingReplace = false
            onFindAnotherHelper()
          }
        ) {
          Text(stringResource(R.string.mytasks_replace_confirm), color = colors.danger, fontWeight = FontWeight.SemiBold)
        }
      },
      dismissButton = {
        TextButton(onClick = { confirmingReplace = false }) {
          Text(stringResource(R.string.mytasks_cancel_keep), color = colors.textSecondary)
        }
      },
    )
  }

  if (confirmingCancel) {
    CancelTaskDialog(
      helperAssigned = task.status.isActiveEngagement,
      onDismiss = { confirmingCancel = false },
      onConfirm = { reason ->
        confirmingCancel = false
        onCancelTask(reason)
      },
    )
  }

  // A helper may ask a question before taking the job. That thread used to be invisible here until
  // someone accepted, so the question went unanswered; any message now opens the conversation.
  val chatOpen = hasAssignedHelper(task.status) || messages.isNotEmpty()
  val showHelper = hasAssignedHelper(task.status) && task.acceptedByHelperId != null
  // Nobody is reading the thread of a cancelled task, so it can be read back but not added to.
  val contactClosed = showHelper && helper?.contactClosed == true
  val canWrite = chatOpen && task.status != TaskStatus.CANCELLED && !contactClosed

  Scaffold(
    containerColor = colors.background,
    topBar = {
      FixTopBar(
        title = task.descriptionTitle.ifBlank { stringResource(R.string.task_untitled) },
        onBack = onBack,
        backDescription = stringResource(R.string.cd_back_to_my_tasks),
        actions = {
          val helperId = task.acceptedByHelperId
          // Not on a job somebody took from themselves, which older builds allowed.
          if (helperId != null && !task.isOwnedBy(helperId)) {
            ReportAction(name = helper?.name, onClick = { onReportHelper(helperId) })
          }
        },
      )
    },
  ) { padding ->
    // consumeWindowInsets before imePadding: the keyboard's inset includes the navigation bar
    // that padding already covers, so without it the input row floats a bar's height too high.
    Column(modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
      if (showHelper) {
        HelperStrip(
          helper = helper,
          onCall = { mobile -> context.dialMobile(mobile) },
          modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.sm),
        )
      }

      val listState = rememberLazyListState()
      // The list opens at its end, on the latest message. With a choice waiting, that end is the
      // last helper on it, so start from the top instead.
      LaunchedEffect(openOffers.isNotEmpty()) {
        if (openOffers.isNotEmpty()) listState.scrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1)
      }
      LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        // Newest first, matching the DAO's ORDER BY timestamp DESC, so the list opens on the latest
        // message. Top-aligned so a short thread sits under the summary instead of at the bottom.
        reverseLayout = true,
        verticalArrangement = Arrangement.Top,
        contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
      ) {
        val proposed = task.proposedPrice
        if (proposed != null && showHelper) {
          item(key = "price") {
            PriceProposalCard(
              helperName = helper?.name,
              agreed = task.agreedPrice,
              proposed = proposed,
              onAnswer = { accept -> onAnswerPrice(proposed, accept) },
              modifier = Modifier.padding(top = Spacing.sm),
            )
          }
        }
        if (awaitsCustomerConfirmation(task)) {
          item(key = "confirm") {
            ConfirmCompletionCard(
              helperName = helper?.name,
              onConfirm = onConfirmCompletion,
              onReopen = onReopenTask,
              modifier = Modifier.padding(top = Spacing.sm),
            )
          }
        }

        items(messages, key = { it.id }) { message ->
          MessageBubble(
            text = message.text,
            isSender = message.senderId == ChatRepository.SENDER_CUSTOMER,
            time = relativeTimeText(message.timestamp),
          )
        }

        if (contactClosed) {
          item(key = "contact-closed") {
            Text(
              text = stringResource(R.string.mytasks_contact_closed),
              color = colors.textSecondary,
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.lg, horizontal = Spacing.sm),
            )
          }
        } else if (messages.isEmpty() && task.status != TaskStatus.CANCELLED) {
          item(key = "chat-note") {
            Text(
              // No thread before a helper is assigned: there is nobody on the other end, and an
              // empty input would imply otherwise.
              text = stringResource(if (chatOpen) R.string.mytasks_chat_empty else R.string.mytasks_chat_locked),
              color = colors.textSecondary,
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.xl, horizontal = Spacing.sm),
            )
          }
        }

        // The list is laid out from the bottom up, so the first to offer is added last.
        items(openOffers.asReversed(), key = { "offer-" + it.helperId }) { offer ->
          OfferCard(
            helper = offer.profile,
            price = offer.price,
            onChoose = { choosing = offer.helperId },
            onReport = { onReportHelper(offer.helperId) },
            onSeeReviews = { onSeeReviews(offer.helperId) },
            modifier = Modifier.padding(bottom = Spacing.sm),
          )
        }
        if (openOffers.isNotEmpty()) {
          item(key = "offers-title") {
            Column(modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.md)) {
              Text(
                stringResource(R.string.offers_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
              )
              Text(
                stringResource(R.string.offers_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
              )
            }
          }
        }

        item(key = "summary") {
          TaskSummary(
            task = task,
            offers = openOffers.size,
            onRequestReplace = { confirmingReplace = true },
            onRequestCancel = { confirmingCancel = true },
            onRequestDelete = { confirmingDelete = true },
            onEdit = onEditTask,
            onPostAgain = onPostAgain,
            modifier = Modifier.padding(bottom = Spacing.sm),
          )
        }
      }

      if (canWrite) {
        ChatInputBar(
          value = draft,
          onValueChange = { draft = it },
          placeholder = stringResource(R.string.mytasks_chat_hint),
          onSend = {
            onSend(it)
            draft = ""
          },
        )
      }
    }
  }
}

/**
 * Who took the job. The card said only "A helper has taken this on", so the customer could not tell
 * who would turn up at their door, or ring them if they were late.
 */
@Composable
private fun HelperStrip(helper: AssignedHelper?, onCall: (String) -> Unit, modifier: Modifier = Modifier) {
  val colors = FixTheme.colors
  val name = helper?.name
  val displayName = name ?: stringResource(R.string.helper_guest_name)
  BentoCard(colors = Bento.Cream, modifier = modifier.fillMaxWidth(), contentPadding = Spacing.md) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      InitialsAvatar(name = name, size = 44.dp)
      Spacer(Modifier.width(Spacing.md))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          stringResource(R.string.helper_card_title),
          style = MaterialTheme.typography.labelMedium,
          color = Bento.Cream.onFillSecondary,
        )
        Text(
          displayName,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.ExtraBold,
          color = Bento.Cream.onFill,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        HelperFacts(helper)
      }
      val mobile = helper?.mobile
      if (mobile != null) {
        Spacer(Modifier.width(Spacing.sm))
        CircleIconButton(
          icon = Icons.Default.Call,
          contentDescription = stringResource(R.string.cd_call_name, displayName),
          onClick = { onCall(mobile) },
          container = colors.ink,
          content = colors.onInk,
        )
      }
    }
    helper?.about?.let { about ->
      Spacer(Modifier.height(Spacing.sm))
      Text(
        about,
        style = MaterialTheme.typography.bodySmall,
        color = Bento.Cream.onFillSecondary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/** What other customers said, and the work they do. */
@Composable
private fun HelperFacts(helper: AssignedHelper?) {
  val skills = helper?.skills.orEmpty().mapNotNull { id -> dummyCategories.firstOrNull { it.id == id } }
  val details = listOf(ratingText(helper?.rating)) + skills.take(2).map { stringResource(it.titleRes) }
  Text(
    details.joinToString(" · "),
    style = MaterialTheme.typography.bodySmall,
    color = Bento.Cream.onFillSecondary,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
  )
}

/**
 * One helper who wants the job. Everything there is to judge them by is on the card; their number is
 * not, because until they are chosen neither side has the other's.
 */
@Composable
private fun OfferCard(
  helper: AssignedHelper,
  price: Int?,
  onChoose: () -> Unit,
  onReport: () -> Unit,
  onSeeReviews: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bento = Bento.Cream
  BentoCard(colors = bento, modifier = modifier.fillMaxWidth()) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      InitialsAvatar(name = helper.name, size = 44.dp)
      Spacer(Modifier.width(Spacing.md))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          helper.name ?: stringResource(R.string.helper_guest_name),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.ExtraBold,
          color = bento.onFill,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        HelperFacts(helper)
      }
    }
    helper.about?.let { about ->
      Spacer(Modifier.height(Spacing.sm))
      Text(about, style = MaterialTheme.typography.bodyMedium, color = bento.onFillSecondary)
    }
    Spacer(Modifier.height(Spacing.sm))
    if (price != null) {
      Text(rupees(price), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = bento.onFill)
    } else {
      Text(stringResource(R.string.offer_no_price), style = MaterialTheme.typography.bodyMedium, color = bento.onFill)
    }
    helper.reviews.firstOrNull()?.let { latest ->
      Spacer(Modifier.height(Spacing.md))
      ReviewText(latest, bento, maxLines = 2)
      Spacer(Modifier.height(Spacing.md))
      BentoActionRow {
        BentoAction(stringResource(R.string.reviews_see_all, helper.reviews.size), onSeeReviews, bento, filled = false)
      }
    }
    Spacer(Modifier.height(Spacing.sm))
    BentoActionRow { BentoAction(stringResource(R.string.action_choose_helper), onChoose, bento, filled = true) }
    ReportAction(
      name = helper.name,
      onClick = onReport,
      tint = bento.onFillSecondary,
      modifier = Modifier.align(Alignment.End),
    )
  }
}

/** The helper asks for another price. Nothing changes until the customer says so. */
@Composable
private fun PriceProposalCard(
  helperName: String?,
  agreed: Int?,
  proposed: Int,
  onAnswer: (accept: Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val bento = Bento.Sun
  val name = helperName ?: stringResource(R.string.helper_fallback_name)
  BentoCard(colors = bento, modifier = modifier.fillMaxWidth()) {
    Text(
      stringResource(R.string.price_asked_title, rupees(proposed)),
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.ExtraBold,
      color = bento.onFill,
    )
    Spacer(Modifier.height(Spacing.xs))
    Text(
      if (agreed != null) stringResource(R.string.price_asked_body, name, rupees(agreed))
      else stringResource(R.string.price_asked_body_first, name),
      style = MaterialTheme.typography.bodyMedium,
      color = bento.onFillSecondary,
    )
    Spacer(Modifier.height(Spacing.md))
    BentoActionRow {
      BentoAction(stringResource(R.string.price_asked_accept, rupees(proposed)), { onAnswer(true) }, bento, filled = true)
    }
    Spacer(Modifier.height(Spacing.sm))
    BentoActionRow {
      BentoAction(
        if (agreed != null) stringResource(R.string.price_asked_keep, rupees(agreed))
        else stringResource(R.string.price_asked_decline),
        { onAnswer(false) },
        bento,
        filled = false,
      )
    }
  }
}

/** Five tappable stars. Each is a radio choice, so a screen reader announces "3 of 5 stars". */
@Composable
private fun StarPicker(rating: Int, onRate: (Int) -> Unit, tint: androidx.compose.ui.graphics.Color) {
  Row(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    for (star in 1..5) {
      val description = stringResource(R.string.cd_rate_stars, star)
      Icon(
        imageVector = if (star <= rating) Icons.Default.Star else Icons.Default.StarBorder,
        contentDescription = null,
        tint = tint,
        modifier =
          Modifier.size(MinTouchTarget)
            .selectable(selected = star == rating, role = Role.RadioButton, onClick = { onRate(star) })
            .semantics { contentDescription = description }
            .padding(Spacing.xs),
      )
    }
  }
}

/**
 * The helper says the job is done; the customer says whether it is, and how it went. Until now a
 * job was finished whenever the helper said so, and nobody could ever say how it went.
 */
@Composable
private fun ConfirmCompletionCard(
  helperName: String?,
  onConfirm: (Int, String) -> Unit,
  onReopen: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bento = Bento.Lime
  var rating by rememberSaveable { mutableIntStateOf(0) }
  var review by rememberSaveable { mutableStateOf("") }
  var starsMissing by rememberSaveable { mutableStateOf(false) }
  BentoCard(colors = bento, modifier = modifier.fillMaxWidth()) {
    Text(
      stringResource(R.string.confirm_title),
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.ExtraBold,
      color = bento.onFill,
    )
    Spacer(Modifier.height(Spacing.xs))
    Text(
      stringResource(R.string.confirm_body, helperName ?: stringResource(R.string.helper_fallback_name)),
      style = MaterialTheme.typography.bodyMedium,
      color = bento.onFillSecondary,
    )
    Spacer(Modifier.height(Spacing.sm))
    StarPicker(
      rating = rating,
      onRate = {
        rating = it
        starsMissing = false
      },
      tint = bento.onFill,
    )
    if (starsMissing) {
      Text(
        stringResource(R.string.confirm_stars_first),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Bold,
        color = bento.onFill,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
      )
    }
    Spacer(Modifier.height(Spacing.sm))
    OutlinedTextField(
      value = review,
      onValueChange = { review = it.take(MyTasksViewModel.MAX_REVIEW_LENGTH) },
      placeholder = { Text(stringResource(R.string.review_hint), color = bento.onFillSecondary) },
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(Radius.md),
      maxLines = 3,
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedTextColor = bento.onFill,
          unfocusedTextColor = bento.onFill,
          focusedBorderColor = bento.onFill,
          unfocusedBorderColor = bento.onFill.copy(alpha = 0.4f),
          cursorColor = bento.onFill,
        ),
    )
    Spacer(Modifier.height(Spacing.md))
    // One per row: side by side, "Confirm & rate" was cut to "Confirm …".
    BentoActionRow {
      BentoAction(
        stringResource(R.string.action_confirm_rate),
        // It used to do nothing without a rating, which looked like a broken button.
        { if (rating in 1..5) onConfirm(rating, review) else starsMissing = true },
        bento,
        filled = rating in 1..5,
        icon = Icons.Default.Star,
      )
    }
    Spacer(Modifier.height(Spacing.sm))
    BentoActionRow { BentoAction(stringResource(R.string.action_not_done), onReopen, bento, filled = false) }
  }
}

/**
 * "Called off" was all a customer could say; a reason takes one tap and tells the helper why. The
 * reasons follow the situation: "nobody took it" makes no sense once somebody has.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CancelTaskDialog(
  helperAssigned: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (CancelReason?) -> Unit,
) {
  val colors = FixTheme.colors
  val notOffered = if (helperAssigned) CancelReason.NO_RESPONSE else CancelReason.HELPER_NO_SHOW
  var reason by rememberSaveable { mutableStateOf<CancelReason?>(null) }
  AppDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.mytasks_cancel_title), fontWeight = FontWeight.SemiBold) },
    text = {
      Column {
        Text(
          stringResource(if (helperAssigned) R.string.mytasks_cancel_body_assigned else R.string.mytasks_cancel_body)
        )
        Spacer(Modifier.height(Spacing.lg))
        Text(
          stringResource(R.string.cancel_reason_label),
          style = MaterialTheme.typography.titleSmall,
          color = colors.textPrimary,
        )
        Spacer(Modifier.height(Spacing.sm))
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
          verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
          CancelReason.entries.filter { it != notOffered }.forEach { option ->
            PillChip(
              text = option.label(),
              selected = reason == option,
              onClick = { reason = if (reason == option) null else option },
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = { onConfirm(reason) }) {
        Text(stringResource(R.string.mytasks_cancel_confirm), color = colors.danger, fontWeight = FontWeight.SemiBold)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.mytasks_cancel_keep), color = colors.textSecondary)
      }
    },
  )
}

@Composable
private fun TaskSummary(
  task: TaskEntity,
  /** Helpers waiting to be chosen from; zero once one has been. */
  offers: Int,
  onRequestReplace: () -> Unit,
  onRequestCancel: () -> Unit,
  onRequestDelete: () -> Unit,
  onEdit: () -> Unit,
  onPostAgain: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bento = categoryBento(task.categoryId)
  BentoCard(colors = bento, modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BentoTag(
        text =
          when {
            task.proposedPrice != null -> stringResource(R.string.status_price_asked)
            awaitsCustomerConfirmation(task) -> stringResource(R.string.status_confirm_needed)
            offers > 0 -> pluralStringResource(R.plurals.offers_ready, offers, offers)
            else -> customerStatusLabel(task.status)
          },
        colors = bento,
      )
      Text(
        text = relativeTimeText(task.createdAt),
        style = MaterialTheme.typography.bodySmall,
        color = bento.onFillSecondary,
      )
    }

    Spacer(Modifier.height(Spacing.sm))
    Text(
      text =
        when {
          task.status == TaskStatus.COMPLETED && task.confirmedAt != null ->
            stringResource(R.string.status_detail_confirmed)
          offers > 0 -> stringResource(R.string.status_detail_choose)
          task.helperLeft() -> stringResource(R.string.status_detail_helper_left)
          else -> customerStatusDetail(task.status)
        },
      style = MaterialTheme.typography.bodyMedium,
      color = bento.onFill,
    )
    CancelReason.fromStorage(task.cancelReason)
      ?.takeIf { task.status == TaskStatus.CANCELLED }
      ?.let { reason ->
        Text(
          text = stringResource(R.string.cancel_reason_shown, reason.label()),
          style = MaterialTheme.typography.bodyMedium,
          color = bento.onFillSecondary,
        )
      }

    if (task.descriptionDetails.isNotBlank()) {
      Spacer(Modifier.height(Spacing.md))
      Text(text = task.descriptionDetails, style = MaterialTheme.typography.bodyMedium, color = bento.onFillSecondary)
    }

    Spacer(Modifier.height(Spacing.md))
    Text(
      text = scheduleText(task.scheduledDate, task.timeSlot),
      style = MaterialTheme.typography.titleSmall,
      color = bento.onFill,
    )
    Text(
      text = taskLocationText(task.locationQuery, task.latitude != null),
      style = MaterialTheme.typography.bodyMedium,
      color = bento.onFillSecondary,
    )
    fullAddress(task)?.let {
      Text(text = it, style = MaterialTheme.typography.bodyMedium, color = bento.onFillSecondary)
    }
    Text(
      text = priceText(task),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.ExtraBold,
      color = bento.onFill,
    )

    val given = task.rating
    if (given != null && given in 1..5) {
      Spacer(Modifier.height(Spacing.md))
      Text(
        stringResource(R.string.your_rating),
        style = MaterialTheme.typography.labelMedium,
        color = bento.onFillSecondary,
      )
      Stars(given, bento.onFill)
      task.review?.let {
        Text("“$it”", style = MaterialTheme.typography.bodyMedium, color = bento.onFillSecondary)
      }
    }

    val canCancel = isCancellableByCustomer(task.status)
    val canDelete = isDeletableByCustomer(task.status)
    if (canCancel || canDelete) {
      // One action per row: side by side, "Cancel this task" and "Delete task" were both cut off.
      Spacer(Modifier.height(Spacing.lg))
      if (task.status.isActiveEngagement) {
        // For a helper who never came: the job opens to others without being typed in again.
        BentoActionRow {
          BentoAction(stringResource(R.string.mytasks_find_another), onRequestReplace, bento, filled = true)
        }
        Spacer(Modifier.height(Spacing.sm))
      }
      // Not once somebody has been chosen: they are coming for the job as it was.
      if (task.isOpenToHelpers()) {
        BentoActionRow {
          BentoAction(stringResource(R.string.edit_task_action), onEdit, bento, filled = offers == 0)
        }
        Spacer(Modifier.height(Spacing.sm))
      }
      val canPostAgain = canBePostedAgain(task)
      if (canPostAgain) {
        BentoActionRow {
          BentoAction(stringResource(R.string.post_again_action), onPostAgain, bento, filled = true)
        }
        Spacer(Modifier.height(Spacing.sm))
      }
      if (canCancel) {
        BentoActionRow {
          BentoAction(stringResource(R.string.mytasks_cancel_action), onRequestCancel, bento, filled = false)
        }
      }
      if (canCancel && canDelete) Spacer(Modifier.height(Spacing.sm))
      if (canDelete) {
        BentoActionRow {
          BentoAction(
            stringResource(R.string.mytasks_delete_action),
            onRequestDelete,
            bento,
            // Quiet beside anything else there is to do: the loudest button on the screen must not
            // be the one that throws the task away.
            filled = !task.isOpenToHelpers() && !canPostAgain,
            icon = Icons.Default.DeleteOutline,
          )
        }
      }
    }
  }
}
