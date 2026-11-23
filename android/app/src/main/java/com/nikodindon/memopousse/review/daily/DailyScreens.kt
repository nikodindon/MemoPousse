package com.nikodindon.memopousse.review.daily

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.review.ratingLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
private fun ClockRefresh(model: DailyViewModel) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.refresh() }
    val context = LocalContext.current
    DisposableEffect(context,model) {
        val receiver = object : BroadcastReceiver() { override fun onReceive(context: Context?, intent: Intent?) { model.refresh() } }
        val filter = IntentFilter().apply { addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_DATE_CHANGED) }
        ContextCompat.registerReceiver(context,receiver,filter,ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
}

@Composable
private fun dateLabel(at: Long, zone: String): String = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM,FormatStyle.SHORT)
    .withLocale(LocalConfiguration.current.locales[0]).withZone(ZoneId.of(zone)).format(Instant.ofEpochMilli(at))

@Composable
private fun DailyAction(label: Int, enabled: Boolean = true, click: () -> Unit) {
    OutlinedButton(onClick=click,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(stringResource(label)) }
}

@Composable
private fun DailyMetric(label: Int, spoken: Int, count: Int, primary: Boolean = false) {
    val description=stringResource(spoken,count)
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription=description },
        horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(stringResource(label),Modifier.weight(1f),style=if(primary) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge)
        Text(count.toString(),style=if(primary) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun DailyScreen(model: DailyViewModel, active: Boolean, busy: Boolean, error: Boolean,
    resume: () -> Unit, due: () -> Unit, discover: () -> Unit, cards: () -> Unit, statistics: () -> Unit,
    modifier: Modifier = Modifier, free: () -> Unit = cards,
) {
    ClockRefresh(model)
    LaunchedEffect(busy) { if(!busy) model.refresh() }
    val state by model.state.collectAsStateWithLifecycle()
    DailyContent(state,active,busy,error,resume,due,discover,cards,statistics,model::retry,modifier,free)
}

/** Stateless content also exercises loading/error/empty states with deterministic UI fixtures. */
@Composable
fun DailyContent(state: DailyState, active: Boolean, busy: Boolean, error: Boolean,
    resume: () -> Unit, due: () -> Unit, discover: () -> Unit, cards: () -> Unit, statistics: () -> Unit,
    retry: () -> Unit, modifier: Modifier = Modifier, free: () -> Unit = cards,
) {
    LazyColumn(modifier=modifier,contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { Text(stringResource(R.string.daily_title),style=MaterialTheme.typography.headlineMedium) }
        if(active) item { DailyAction(R.string.review_resume,!busy,resume) }
        if(error) item { Text(stringResource(R.string.review_error),color=MaterialTheme.colorScheme.error,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite }) }
        val snapshot=state.snapshot
        if(state.phase != CalendarPhase.READY || snapshot == null || snapshot.counts.pending != 0) {
            item {
                Column(verticalArrangement=Arrangement.spacedBy(12.dp),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite }) {
                    if(state.phase != CalendarPhase.RECOVERABLE_ERROR) CircularProgressIndicator()
                    Text(stringResource(when(state.phase) {
                        CalendarPhase.INITIALIZING -> R.string.daily_initializing
                        CalendarPhase.RECOVERABLE_ERROR -> R.string.daily_error
                        else -> R.string.daily_rebuilding
                    }))
                    if(snapshot != null && snapshot.counts.pending>0) Text(stringResource(R.string.daily_pending,snapshot.counts.pending))
                }
            }
            if(state.phase==CalendarPhase.RECOVERABLE_ERROR) item { DailyAction(R.string.daily_retry,!busy,retry) }
        } else {
            val c=snapshot.counts
            item {
                Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primary.copy(alpha=0.08f))) {
                    Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        DailyMetric(R.string.daily_due_label,R.string.daily_due_count,c.due,true)
                        DailyMetric(R.string.daily_overdue_label,R.string.daily_overdue_count,c.overdue)
                        DailyMetric(R.string.daily_new_label,R.string.daily_new_count,c.newCards)
                        DailyMetric(R.string.daily_learning_label,R.string.daily_learning_count,c.learning)
                        DailyMetric(R.string.daily_relearning_label,R.string.daily_relearning_count,c.relearning)
                    }
                }
            }
            item { Text(stringResource(R.string.daily_overdue_hint)) }
            if(c.total==0) item { Text(stringResource(R.string.review_empty)) }
            else if(c.due==0) item { Text(stringResource(R.string.daily_up_to_date)) }
            if(!active) {
                item { DailyAction(R.string.daily_review_now,!busy && c.due>0) { due() } }
                item { Text(stringResource(R.string.daily_due_limit)) }
                item { DailyAction(R.string.daily_discover,!busy && c.newCards>0,discover) }
                item { Text(stringResource(R.string.daily_new_limit)) }
            }
            item { Text(stringResource(R.string.daily_upcoming),style=MaterialTheme.typography.titleLarge) }
            if(snapshot.future.isEmpty()) item { Text(stringResource(R.string.daily_no_upcoming)) }
            for(bucket in snapshot.future) item {
                val label=stringResource(when(bucket.bucket) { 0->R.string.daily_today;1->R.string.daily_tomorrow;2->R.string.daily_next_days;else->R.string.daily_later })
                Text(stringResource(R.string.daily_bucket,label,bucket.cards,dateLabel(bucket.nextDue,snapshot.window.zone)))
            }
        }
        item { HorizontalDivider() }
        item { DailyAction(R.string.review_cards,!busy,cards) }
        item { DailyAction(R.string.daily_free,!busy,free) }
        item { DailyAction(R.string.review_statistics_title,!busy,statistics) }
        item { Text(stringResource(R.string.daily_estimate)) }
    }
}

@Composable
fun CardSchedule(model: DailyViewModel, id: String, revision: Long) {
    ClockRefresh(model)
    val flow=remember(model,id) { model.card(id) }
    val plan by flow.collectAsStateWithLifecycle(initialValue=CardPlanning(null,null))
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.daily_planning),style=MaterialTheme.typography.titleLarge)
        val row=plan.schedule?.takeIf { it.cardId==id && it.cardRevision==revision };val window=plan.window
        if(row==null || window==null) {
            Text(stringResource(if(plan.failed) R.string.daily_error else R.string.daily_card_pending))
            if(plan.failed) DailyAction(R.string.daily_retry,click=model::retry)
        } else if(row.phase=="NEW") Text(stringResource(R.string.daily_card_new))
        else {
            Text(stringResource(when(row.phase) { "LEARNING"->R.string.daily_phase_learning;"RELEARNING"->R.string.daily_phase_relearning;else->R.string.daily_phase_review }))
            plan.lastRating?.let { Text(stringResource(R.string.review_latest,stringResource(ratingLabel(it)))) }
            Text(stringResource(R.string.daily_card_due,dateLabel(requireNotNull(row.due),window.zone)))
            if(row.due<=window.at) Text(stringResource(if(row.due<window.dayStart) R.string.daily_card_overdue else R.string.daily_card_due_now))
            if(requireNotNull(row.lastReview)>window.at) Text(stringResource(R.string.daily_clock_warning))
        }
        Text(stringResource(R.string.daily_estimate))
    }
}
