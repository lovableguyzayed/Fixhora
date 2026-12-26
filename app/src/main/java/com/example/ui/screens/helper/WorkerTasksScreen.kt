package com.example.ui.screens.helper

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.room.CancelReason
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.fullAddress
import com.example.ui.components.AppDialog
import com.example.ui.components.BentoAction
import com.example.ui.components.BentoActionRow
import com.example.ui.components.EmptyState
import com.example.ui.components.FixTopBar
import com.example.ui.components.PillChip
import com.example.ui.components.SearchField
import com.example.ui.components.StatusTone
import com.example.ui.format.awaitsCustomerConfirmation
import com.example.ui.format.label
import com.example.ui.format.posterText
import com.example.ui.format.rupees
import com.example.ui.theme.*
import com.example.util.dialMobile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkerTasksScreen(
    viewModel: HelperViewModel,
    onOpenChat: (Int) -> Unit,
    onOffer: (TaskEntity) -> Unit,
    onChangePrice: (TaskEntity) -> Unit,
    onOpenJob: (Int) -> Unit,
    onBack: () -> Unit = {},
) {
    val tasks by viewModel.filteredTasks.collectAsState()
    val query by viewModel.taskQuery.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val allTasks by viewModel.allTasks.collectAsState()
    val ownerNames by viewModel.ownerNames.collectAsState()
    val ownerMobiles by viewModel.ownerMobiles.collectAsState()
    val helperId by viewModel.helperId.collectAsState()
    val offered by viewModel.offeredTaskIds.collectAsState()
    val offerPrices by viewModel.offerPrices.collectAsState()
    val paid by viewModel.paidTaskIds.collectAsState()
    val context = LocalContext.current
    var releasing by remember { mutableStateOf<TaskEntity?>(null) }

    releasing?.let { task ->
        ReleaseJobDialog(
            onDismiss = { releasing = null },
            onConfirm = {
                releasing = null
                viewModel.releaseTask(task)
            }
        )
    }

    Scaffold(
        topBar = {
            // The Search / Filter / Sort icons are gone. Search is the field below, and neither
            // filter nor sort was ever implemented.
            FixTopBar(title = stringResource(R.string.worker_tasks_title), onBack = onBack)
        },
        containerColor = FixTheme.colors.background
    ) { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            SearchField(
                query = query,
                onQueryChange = viewModel::onTaskQueryChange,
                placeholder = stringResource(R.string.worker_tasks_search_hint),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(TaskTab.entries.toList()) { tab ->
                    val isSelected = selectedTab == tab
                    val count = allTasks.filterFor(tab, "", helperId = helperId, offered = offered).size
                    PillChip(
                        text = stringResource(R.string.worker_tab_with_count, stringResource(tab.labelRes), count),
                        selected = isSelected,
                        onClick = { viewModel.onTabSelected(tab) }
                    )
                }
            }

            if (tasks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.AutoMirrored.Filled.Assignment,
                        title = when {
                            query.isNotBlank() -> stringResource(R.string.worker_tasks_empty_query_title, query)
                            selectedTab == TaskTab.ALL -> stringResource(R.string.worker_tasks_empty_all_title)
                            else ->
                                stringResource(
                                    R.string.worker_tasks_empty_tab_title,
                                    stringResource(selectedTab.labelRes)
                                )
                        },
                        description = when {
                            query.isNotBlank() -> stringResource(R.string.worker_tasks_empty_query_body)
                            selectedTab == TaskTab.ALL ->
                                stringResource(R.string.worker_tasks_empty_all_body)
                            else -> stringResource(R.string.worker_tasks_empty_tab_body)
                        },
                        actionText = if (query.isNotBlank()) stringResource(R.string.action_clear_search) else null,
                        onAction = if (query.isNotBlank()) {
                            { viewModel.onTaskQueryChange("") }
                        } else null
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(tasks, key = { it.id }) { task ->
                        WorkerTaskCard(
                            task = task,
                            posterName = posterText(task.ownerId, ownerNames),
                            customerMobile = ownerMobiles[task.ownerId],
                            standing = task.standingFor(helperId, task.id in offered),
                            onOffer = { onOffer(task) },
                            onWithdraw = { viewModel.withdrawOffer(task) },
                            onDecline = { viewModel.rejectTask(task) },
                            onStart = { viewModel.startTask(task) },
                            onComplete = { viewModel.completeTask(task) },
                            onChat = { onOpenChat(task.id) },
                            onNavigate = { context.openDirectionsTo(task) },
                            onCall = { mobile -> context.dialMobile(mobile) },
                            onRelease = { releasing = task },
                            onOpen = { onOpenJob(task.id) },
                            offerPrice = offerPrices[task.id],
                            paid = task.id in paid,
                            onChangePrice = { onChangePrice(task) },
                            onWithdrawPrice = { viewModel.withdrawProposal(task) },
                            onPaidChange = { viewModel.setPaid(task, it) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Hands the address to whatever maps app the device has.
 *
 * A `geo:` intent needs no API key and works with any installed maps app. It used to be guarded
 * by `resolveActivity`, which returns null for every app on Android 11 and later unless the
 * manifest declares the query, so the button silently did nothing on most phones. Starting it and
 * catching the failure has no such blind spot. The house number and landmark go into the search,
 * since this helper holds the job by the time the button is shown.
 */
internal fun android.content.Context.openDirectionsTo(task: TaskEntity) {
    val place = listOfNotNull(fullAddress(task), task.locationQuery.ifBlank { null }).joinToString(", ")
    val destination =
        when {
            task.latitude != null && task.longitude != null ->
                "geo:${task.latitude},${task.longitude}?q=${Uri.encode(place.ifBlank { getString(R.string.map_query_fallback) })}"
            place.isNotBlank() -> "geo:0,0?q=${Uri.encode(place)}"
            else -> return
        }
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(destination)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // No maps app installed.
    }
}

/** Giving up a job cannot be taken back by accident, so it asks, and says what will happen. */
@Composable
internal fun ReleaseJobDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val colors = FixTheme.colors
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.worker_release_title), fontWeight = FontWeight.SemiBold) },
        text = { Text(stringResource(R.string.worker_release_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.worker_release_confirm), color = colors.danger, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.mytasks_cancel_keep), color = colors.textSecondary)
            }
        }
    )
}

@Composable
fun WorkerTaskCard(
    task: TaskEntity,
    posterName: String,
    standing: JobStanding,
    onOffer: () -> Unit,
    onWithdraw: () -> Unit,
    onDecline: () -> Unit,
    onStart: () -> Unit,
    onComplete: () -> Unit,
    onChat: () -> Unit,
    onNavigate: () -> Unit,
    customerMobile: String? = null,
    onCall: (String) -> Unit = {},
    onRelease: () -> Unit = {},
    onOpen: (() -> Unit)? = null,
    /** What this helper asked for in their offer. */
    offerPrice: Int?,
    /** Whether they have marked the job as paid. */
    paid: Boolean,
    onChangePrice: () -> Unit,
    onWithdrawPrice: () -> Unit,
    onPaidChange: (Boolean) -> Unit,
    /** The whole job, with every photo: see [JobDetailScreen]. */
    expanded: Boolean = false
) {
    // Everything private hangs on this one thing: the customer chose this helper. The status alone
    // is not enough, because a job somebody else was chosen for has the same status.
    val mine = standing == JobStanding.TAKEN
    // On the job's own page a helper can also ask before offering, as they can from Home and Map.
    val canAsk = expanded && (standing == JobStanding.OPEN || standing == JobStanding.OFFERED)
    JobBentoCard(
        task = task,
        posterName = posterName,
        statusLabel = when (standing) {
            JobStanding.OFFERED -> stringResource(R.string.worker_status_offered)
            JobStanding.NOT_CHOSEN -> stringResource(R.string.worker_status_not_chosen)
            JobStanding.DECLINED, JobStanding.REPLACED -> stringResource(R.string.worker_status_declined)
            else -> task.status.displayLabel()
        },
        onChat = if (mine || canAsk) onChat else null,
        chatLabel = stringResource(if (canAsk) R.string.action_ask_question else R.string.action_chat),
        showFullAddress = mine,
        showAgreedPrice = mine,
        addressMayOpen = standing == JobStanding.OPEN || standing == JobStanding.OFFERED || standing == JobStanding.DECLINED,
        onCall = customerMobile?.takeIf { mine && task.status.isActiveEngagement }?.let { mobile -> { onCall(mobile) } },
        callLabel = stringResource(R.string.cd_call_name, posterName),
        onOpen = onOpen,
        expanded = expanded
    ) { bento ->
        // Each state offers only actions that actually do something in this build.
        when (standing) {
            JobStanding.OPEN, JobStanding.OFFERED, JobStanding.DECLINED ->
                OpenJobActions(
                    task,
                    offered = standing == JobStanding.OFFERED,
                    offerPrice = offerPrice,
                    bento = bento,
                    onOffer = onOffer,
                    onWithdraw = onWithdraw,
                    onDecline = onDecline.takeIf { standing != JobStanding.DECLINED }
                )
            JobStanding.TAKEN -> {
                TakenJobActions(task, bento, onNavigate, onStart, onComplete, onRelease)
                // A job from before v4 does not say whose it was, so there is nobody to agree with.
                if (task.acceptedByHelperId != null) {
                    PriceActions(task, bento, paid, onChangePrice, onWithdrawPrice, onPaidChange)
                }
            }
            JobStanding.NOT_CHOSEN -> CardNote(stringResource(R.string.worker_not_chosen), bento)
            JobStanding.REPLACED -> CardNote(stringResource(R.string.worker_replaced), bento)
            JobStanding.CANCELLED -> {
                CardNote(stringResource(R.string.worker_cancelled_by_customer), bento)
                CancelReason.fromStorage(task.cancelReason)?.let { reason ->
                    CardNote(stringResource(R.string.cancel_reason_shown, reason.label()), bento)
                }
            }
            JobStanding.NONE -> CardNote(stringResource(R.string.worker_no_actions), bento)
        }
    }
}

/** The next step on a job the customer gave this helper, and the way out of it. */
@Composable
private fun ColumnScope.TakenJobActions(
    task: TaskEntity,
    bento: BentoColors,
    onNavigate: () -> Unit,
    onStart: () -> Unit,
    onComplete: () -> Unit,
    onRelease: () -> Unit
) {
    if (task.status == TaskStatus.COMPLETED) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = bento.onFill,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            val rating = task.rating
            Text(
                when {
                    rating != null && rating in 1..5 -> stringResource(R.string.worker_rated, rating)
                    awaitsCustomerConfirmation(task) -> stringResource(R.string.worker_awaiting_confirmation)
                    else -> stringResource(R.string.worker_finished)
                },
                color = bento.onFill,
                style = MaterialTheme.typography.labelLarge
            )
        }
        // Only what its author knew would be read.
        task.review?.takeIf { task.reviewShared == true }?.let { review ->
            Spacer(modifier = Modifier.height(Spacing.xs))
            CardNote("“$review”", bento)
        }
        return
    }
    BentoActionRow {
        BentoAction(stringResource(R.string.action_directions), onNavigate, bento, filled = false, icon = Icons.Default.Navigation)
        if (task.status == TaskStatus.ACCEPTED) {
            BentoAction(stringResource(R.string.action_start), onStart, bento, filled = true)
        } else {
            BentoAction(stringResource(R.string.action_mark_done), onComplete, bento, filled = true, icon = Icons.Default.Check)
        }
    }
    // A way out for the helper. Without one, a job taken by mistake, or one they could not reach,
    // stayed theirs for good and the customer kept waiting.
    Spacer(modifier = Modifier.height(Spacing.sm))
    BentoActionRow {
        BentoAction(stringResource(R.string.worker_release_action), onRelease, bento, filled = false)
    }
}

/** The money side of a job this helper holds: asking for another price, and noting that they were paid. */
@Composable
private fun ColumnScope.PriceActions(
    task: TaskEntity,
    bento: BentoColors,
    paid: Boolean,
    onChangePrice: () -> Unit,
    onWithdrawPrice: () -> Unit,
    onPaidChange: (Boolean) -> Unit
) {
    val agreed = task.agreedPrice
    val proposed = task.proposedPrice
    Spacer(modifier = Modifier.height(Spacing.sm))
    if (proposed != null) {
        CardNote(stringResource(R.string.price_waiting, rupees(proposed)), bento)
        Spacer(modifier = Modifier.height(Spacing.sm))
        BentoActionRow { BentoAction(stringResource(R.string.price_withdraw), onWithdrawPrice, bento, filled = false) }
        Spacer(modifier = Modifier.height(Spacing.sm))
    }
    when {
        paid -> {
            CardNote(stringResource(R.string.paid_note), bento)
            Spacer(modifier = Modifier.height(Spacing.sm))
            BentoActionRow { BentoAction(stringResource(R.string.paid_undo), { onPaidChange(false) }, bento, filled = false) }
        }
        task.status == TaskStatus.COMPLETED ->
            if (agreed != null) {
                BentoActionRow {
                    BentoAction(
                        stringResource(R.string.paid_action, rupees(agreed)),
                        { onPaidChange(true) },
                        bento,
                        filled = true,
                        icon = Icons.Default.Payments
                    )
                }
            } else {
                CardNote(stringResource(R.string.price_never_agreed), bento)
            }
        proposed == null ->
            BentoActionRow {
                BentoAction(
                    stringResource(if (agreed != null) R.string.price_change_action else R.string.price_set_action),
                    onChangePrice,
                    bento,
                    filled = false
                )
            }
    }
}

@Composable
private fun CardNote(text: String, bento: BentoColors) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = bento.onFill)
}

/**
 * What a status is called **to the worker**, which is not what it is called to the customer:
 * `REJECTED` reads as "Declined" here because the worker is the one who declined it, while
 * [com.example.ui.format.customerStatusLabel] renders the same row as "No helper yet".
 */
@Composable
fun TaskStatus.displayLabel(): String =
    stringResource(
        when (this) {
            TaskStatus.DRAFT -> R.string.worker_status_draft
            TaskStatus.SUBMITTED -> R.string.worker_status_new
            TaskStatus.ACCEPTED -> R.string.worker_status_accepted
            TaskStatus.IN_PROGRESS -> R.string.worker_status_in_progress
            TaskStatus.COMPLETED -> R.string.worker_status_completed
            TaskStatus.CANCELLED -> R.string.worker_status_cancelled
            TaskStatus.REJECTED -> R.string.worker_status_declined
        }
    )

fun TaskStatus.tone(): StatusTone =
    when (this) {
        TaskStatus.SUBMITTED -> StatusTone.INFO
        TaskStatus.ACCEPTED -> StatusTone.WARNING
        TaskStatus.IN_PROGRESS -> StatusTone.WARNING
        TaskStatus.COMPLETED -> StatusTone.SUCCESS
        TaskStatus.CANCELLED, TaskStatus.REJECTED -> StatusTone.DANGER
        TaskStatus.DRAFT -> StatusTone.NEUTRAL
    }
