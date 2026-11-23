package com.nikodindon.memopousse.review

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.data.RawCapture
import java.text.DateFormat
import java.util.Date

@Composable
private fun Action(label: Int, enabled: Boolean = true, click: () -> Unit) {
    OutlinedButton(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(label))
    }
}

fun ratingLabel(rating: Int) = when (rating) {
    1 -> R.string.review_again
    2 -> R.string.review_hard
    3 -> R.string.review_good
    else -> R.string.review_easy
}

@Composable
fun ReviewArea(model: ReviewViewModel, sources: List<RawCapture>, openSource: (String) -> Unit, modifier: Modifier = Modifier, daily: com.nikodindon.memopousse.review.daily.DailyViewModel? = null) {
    val route by model.route.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val card by model.card.collectAsStateWithLifecycle()
    val provenance by model.provenance.collectAsStateWithLifecycle()
    val sourceId by model.sourceId.collectAsStateWithLifecycle()
    val question by model.question.collectAsStateWithLifecycle()
    val answer by model.answer.collectAsStateWithLifecycle()
    val cards by model.cards.collectAsStateWithLifecycle()
    val count by model.count.collectAsStateWithLifecycle()
    val search by model.search.collectAsStateWithLifecycle()
    val historyPage by model.history.collectAsStateWithLifecycle()
    val history = historyPage.events
    val stats by model.statistics.collectAsStateWithLifecycle()
    val active by model.active.collectAsStateWithLifecycle()
    val session by model.session.collectAsStateWithLifecycle()
    val current by model.current.collectAsStateWithLifecycle()
    val progress by model.progress.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var chooseSource by rememberSaveable { mutableStateOf(false) }
    var sourceSearch by rememberSaveable { mutableStateOf("") }
    val scroll = rememberLazyListState()
    LaunchedEffect(route, current?.step?.id) { scroll.scrollToItem(0) }
    BackHandler(route !in listOf("list","daily","free")) { if (!busy) model.pause() }
    if(route=="daily" && daily!=null) {
        com.nikodindon.memopousse.review.daily.DailyScreen(daily,active!=null,busy,error,
            { active?.let { model.resume(it.id) } },model::startDue,model::discover,model::list,model::statistics,modifier,free=model::free)
        return
    }
    LazyColumn(state = scroll, modifier = modifier, contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (route != "list") item { Action(R.string.review_all_cards, !busy, model::list) }
        if (error) item {
            Text(stringResource(R.string.review_error), color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        when (route) {
            "free" -> {
                item { Text(stringResource(R.string.daily_free),style=MaterialTheme.typography.headlineSmall) }
                item { Text(stringResource(R.string.daily_free_hint)) }
                if(active!=null) item { Action(R.string.review_resume,!busy) { model.resume(active!!.id) } }
                else {
                    item { Action(R.string.review_start,!busy && stats.total>0) { model.start(false) } }
                    item { Action(R.string.review_start_difficult,!busy && stats.difficult>0) { model.start(true) } }
                }
                item { Action(R.string.daily_title,!busy,model::daily) }
            }
            "statistics" -> {
                item { Text(stringResource(R.string.review_statistics_title), style = MaterialTheme.typography.headlineSmall) }
                item { Text(stringResource(R.string.review_statistics, stats.total, stats.neverReviewed, stats.events, stats.today, stats.difficult, stats.positive)) }
                item { Text(stringResource(R.string.review_metric_limit)) }
                if (active != null) item { Action(R.string.review_resume, !busy) { model.resume(active!!.id) } }
                else item { Action(R.string.review_start_difficult, !busy && stats.difficult > 0) { model.start(true) } }
            }
            "editor" -> {
                val source = sources.find { it.id == sourceId }
                item { Text(stringResource(R.string.review_editor), style = MaterialTheme.typography.headlineSmall) }
                item { Text(stringResource(R.string.review_source), style = MaterialTheme.typography.titleMedium) }
                item { SelectionContainer { Text(source?.originalText ?: stringResource(R.string.review_source_missing)) } }
                item { OutlinedTextField(value = question, onValueChange = model::question, enabled = !busy,
                    label = { Text(stringResource(R.string.review_question)) }, modifier = Modifier.fillMaxWidth(), minLines = 2,
                    isError = question.length > ReviewRules.MAX_QUESTION,
                    supportingText = { Text(stringResource(R.string.review_length, question.length, ReviewRules.MAX_QUESTION)) }) }
                item { OutlinedTextField(value = answer, onValueChange = model::answer, enabled = !busy,
                    label = { Text(stringResource(R.string.review_answer)) }, modifier = Modifier.fillMaxWidth(), minLines = 3,
                    isError = answer.length > ReviewRules.MAX_ANSWER,
                    supportingText = { Text(stringResource(R.string.review_length, answer.length, ReviewRules.MAX_ANSWER)) }) }
                item { Action(R.string.save, !busy && source != null && ReviewRules.valid(question, answer), model::save) }
                item { Action(R.string.cancel, !busy, model::list) }
            }
            "detail" -> {
                val c = card
                if (c == null || sources.none { it.id == c.captureId }) item { Text(stringResource(R.string.review_missing)) }
                else {
                    item { SelectionContainer { Text(c.question, style = MaterialTheme.typography.headlineSmall) } }
                    item { SelectionContainer { Text(c.answer, style = MaterialTheme.typography.bodyLarge) } }
                    item { Text(stringResource(R.string.review_revision, c.revision)) }
                    if(daily!=null) item { com.nikodindon.memopousse.review.daily.CardSchedule(daily,c.id,c.revision) }
                    item { Action(R.string.review_open_source) { openSource(c.captureId) } }
                    item { Action(R.string.review_edit, !busy) { model.edit(c) } }
                    item { Action(R.string.delete, !busy) { confirmDelete = true } }
                    item { Text(stringResource(R.string.review_history), style = MaterialTheme.typography.titleLarge) }
                    provenance?.let { origin -> item {
                        Text(stringResource(R.string.proposal_card_origin))
                        Text(stringResource(R.string.proposal_provenance, origin.model, origin.promptVersion, origin.resultRevision))
                        Text(origin.evidence)
                        Text(stringResource(R.string.proposal_accepted_date, DateFormat.getDateTimeInstance().format(Date(origin.acceptedAt))))
                        if (origin.humanModified) Text(stringResource(R.string.proposal_card_corrected))
                    } }
                    if (history.isEmpty()) item { Text(stringResource(R.string.review_never)) }
                    items(history, key = { it.id }) { event ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(ratingLabel(event.rating)), style = MaterialTheme.typography.titleMedium)
                            Text(DateFormat.getDateTimeInstance().format(Date(event.occurredAt)))
                            Text(stringResource(R.string.review_event_revision, event.cardRevision))
                            Text(event.question)
                            Text(event.answer)
                        }
                    }
                    if (historyPage.hasMore) item { Action(R.string.review_more, !busy, model::more) }
                }
            }
            "session" -> {
                item { Text(stringResource(R.string.review_title), style = MaterialTheme.typography.headlineSmall) }
                item { Text(stringResource(R.string.review_progress, progress.reviewed, progress.total), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                val next = current
                if (next != null && session?.state == "ACTIVE") {
                    item { Text(next.question, style = MaterialTheme.typography.headlineMedium) }
                    if (!next.step.revealed) item { Action(R.string.review_reveal, !busy) { model.reveal(next.step.id) } }
                    else {
                        item { Text(stringResource(R.string.review_answer), style = MaterialTheme.typography.titleMedium) }
                        item { Text(next.answer, style = MaterialTheme.typography.bodyLarge) }
                        item { Text(stringResource(R.string.review_self_report)) }
                        for (rating in 1..4) item { Action(ratingLabel(rating), !busy) { model.grade(next.step.id, rating) } }
                    }
                    item { Action(R.string.review_pause, !busy, model::pause) }
                    item { Action(R.string.review_end, !busy, model::finish) }
                } else if (session != null) {
                    item { Text(stringResource(R.string.review_summary), style = MaterialTheme.typography.titleLarge) }
                    for ((rating, n) in listOf(1 to progress.again, 2 to progress.hard, 3 to progress.good, 4 to progress.easy)) item {
                        Text(stringResource(R.string.review_rating_count, stringResource(ratingLabel(rating)), n))
                    }
                    item { Text(stringResource(R.string.review_skipped)) }
                    item { Action(R.string.review_done, !busy, model::finish) }
                } else item { CircularProgressIndicator() }
            }
            else -> {
                item { Text(stringResource(R.string.review_cards), style = MaterialTheme.typography.headlineSmall) }
                item { Text(stringResource(R.string.review_local)) }
                if(daily!=null) {
                    item { Action(R.string.daily_title,!busy,model::daily) }
                    item { Text(stringResource(R.string.daily_free_hint)) }
                    if(active==null) item { Action(R.string.review_start_difficult,!busy && stats.difficult>0) { model.start(true) } }
                }
                if (active != null) item { Action(R.string.review_resume, !busy) { model.resume(active!!.id) } }
                else item { Action(R.string.review_start, !busy && stats.total > 0) { model.start(false) } }
                item { Action(R.string.review_statistics_title, !busy, model::statistics) }
                item { Action(R.string.review_create, !busy) { chooseSource = !chooseSource } }
                if (chooseSource) {
                    item { Text(stringResource(R.string.review_choose_source)) }
                    item { OutlinedTextField(value = sourceSearch, onValueChange = { sourceSearch = it }, label = { Text(stringResource(R.string.search)) }, modifier = Modifier.fillMaxWidth()) }
                    items(sources.filter { it.originalText.contains(sourceSearch, true) }.take(30), key = { "source-${it.id}" }) { source ->
                        Card(onClick = { chooseSource = false; model.beginEditor(source.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(source.originalText, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(16.dp))
                        }
                    }
                    item { Text(stringResource(R.string.review_source_limit)) }
                }
                item { OutlinedTextField(value = search, onValueChange = model::query, label = { Text(stringResource(R.string.review_search)) }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                if (count == 0) item { Text(stringResource(if (search.isEmpty()) R.string.review_empty else R.string.no_results)) }
                items(cards, key = { it.card.id }) { row ->
                    Card(onClick = { model.open(row.card.id) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(row.card.question, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.review_card_reviews, row.reviews))
                            if (row.lastRating != null) {
                                Text(stringResource(R.string.review_latest, stringResource(ratingLabel(row.lastRating))))
                                if (row.lastReviewedRevision != row.card.revision) Text(stringResource(R.string.review_old_content))
                            }
                        }
                    }
                }
                if (cards.size < count) item { Action(R.string.review_more, !busy, model::more) }
            }
        }
    }
    if (confirmDelete && card != null) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.review_delete_title)) }, text = { Text(stringResource(R.string.review_delete_help)) },
        confirmButton = { TextButton(onClick = { card?.let { model.delete(it.id) }; confirmDelete = false }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } })
}
