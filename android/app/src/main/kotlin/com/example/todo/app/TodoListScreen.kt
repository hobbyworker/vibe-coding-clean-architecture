package com.example.todo.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.todo.presentation.DeleteDoneDialog
import com.example.todo.presentation.DueDatePicker
import com.example.todo.presentation.Problem
import com.example.todo.presentation.RenameDialog
import com.example.todo.presentation.TodoItem
import com.example.todo.presentation.TodoListViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers

@Composable
fun TodoListScreen(viewModel: TodoListViewModel) {
    // Immediate, so that a text field gets back what was typed before it draws again. A frame later, it would lose
    // letters and break up the Korean syllable being typed.
    val state by viewModel.state.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)

    val canSync = localNetworkPermissionSettled()
    LifecycleStartEffect(viewModel, canSync) {
        if (canSync) viewModel.onForeground()
        onStopOrDispose { viewModel.onBackground() }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            NewTodo(state.newTitle, state.newTitleProblem, viewModel::editNewTitle, viewModel::add)
            state.syncProblem?.let {
                Text(
                    text(it),
                    Modifier.padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (state.doneCount > 0) {
                TextButton(viewModel::openDeleteDone, Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.delete_done))
                }
            }
            state.items?.let { items ->
                if (items.isEmpty()) {
                    Text(stringResource(R.string.empty_list), Modifier.padding(vertical = 16.dp))
                } else {
                    TodoList(items, viewModel::setDone, viewModel::openRename, viewModel::openDueDate, viewModel::delete)
                }
            }
        }
    }
    state.rename?.let {
        Rename(it, viewModel::editRename, viewModel::confirmRename, viewModel::closeRename)
    }
    state.dueDatePicker?.let {
        DueDate(it, viewModel::confirmDueDate, viewModel::closeDueDate)
    }
    state.deleteDone?.let {
        DeleteDone(it, viewModel::confirmDeleteDone, viewModel::closeDeleteDone)
    }
}

@Composable
private fun NewTodo(title: String, problem: Problem?, onEdit: (String) -> Unit, onAdd: () -> Unit) {
    Row(
        Modifier.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TitleField(title, problem, onEdit, onDone = onAdd, Modifier.weight(1f), label = stringResource(R.string.new_title))
        Button(onAdd) { Text(stringResource(R.string.add)) }
    }
}

@Composable
private fun TodoList(
    items: List<TodoItem>,
    onSetDone: (String, Boolean) -> Unit,
    onRename: (TodoItem) -> Unit,
    onDueDate: (TodoItem) -> Unit,
    onDelete: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    // With keys, the list keeps its first row in place, and a to-do that comes in above it would be out of sight.
    DisposableEffect(items) {
        if (!listState.canScrollBackward) listState.requestScrollToItem(0)
        onDispose {}
    }
    LazyColumn(Modifier.fillMaxSize(), listState) {
        items(items, key = { it.id }) { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    item.isDone,
                    onCheckedChange = { onSetDone(item.id, it) },
                    Modifier.semantics { contentDescription = item.title },
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title,
                        Modifier
                            .fillMaxWidth()
                            .clickable(onClickLabel = stringResource(R.string.rename)) { onRename(item) }
                            .padding(top = 12.dp, bottom = 4.dp),
                    )
                    DueDateLine(item, onPress = { onDueDate(item) })
                }
                TextButton({ onDelete(item.id) }) { Text(stringResource(R.string.delete)) }
            }
        }
    }
}

@Composable
private fun DueDateLine(item: TodoItem, onPress: () -> Unit) {
    val date = item.dueDate?.let {
        val locale = LocalConfiguration.current.locales[0]
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(it)
    }
    Text(
        when {
            date == null -> stringResource(R.string.add_due_date)
            item.isOverdue -> stringResource(R.string.overdue, date)
            else -> stringResource(R.string.due, date)
        },
        Modifier.fillMaxWidth().clickable(onClick = onPress).padding(top = 4.dp, bottom = 12.dp),
        color = with(MaterialTheme.colorScheme) { if (item.isOverdue) error else onSurfaceVariant },
        style = MaterialTheme.typography.bodySmall,
    )
}

@OptIn(ExperimentalMaterial3Api::class) // DatePicker
@Composable
private fun DueDate(picker: DueDatePicker, onConfirm: (LocalDate?) -> Unit, onClose: () -> Unit) {
    // The picker counts days as milliseconds in UTC. It fails on a date outside its years, which another app may send.
    val years = DatePickerDefaults.YearRange
    val year = picker.dueDate?.year ?: years.first
    val state = rememberDatePickerState(
        initialSelectedDateMillis = picker.dueDate?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        yearRange = minOf(years.first, year)..maxOf(years.last, year),
    )
    val selected = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton({ onConfirm(selected) }, enabled = selected != null) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (picker.dueDate != null) {
                    TextButton({ onConfirm(null) }) { Text(stringResource(R.string.remove_due_date)) }
                }
                TextButton(onClose) { Text(stringResource(R.string.cancel)) }
            }
        },
    ) {
        DatePicker(state)
    }
}

@Composable
private fun DeleteDone(dialog: DeleteDoneDialog, onConfirm: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(pluralStringResource(R.plurals.delete_done_question, dialog.count, dialog.count)) },
        text = { Text(stringResource(R.string.delete_done_warning)) },
        confirmButton = { TextButton(onConfirm) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Rename(dialog: RenameDialog, onEdit: (String) -> Unit, onConfirm: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.rename)) },
        text = {
            val focus = remember { FocusRequester() }
            TitleField(
                dialog.title, dialog.problem, onEdit, onDone = onConfirm, Modifier.fillMaxWidth().focusRequester(focus),
            )
            // Opens the keyboard as well.
            LaunchedEffect(focus) { focus.requestFocus() }
        },
        confirmButton = { TextButton(onConfirm) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun TitleField(
    title: String,
    problem: Problem?,
    onEdit: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    // Kept here for the cursor, which starts after the title. The text is always the one of the state.
    var field by remember { mutableStateOf(TextFieldValue(title, TextRange(title.length))) }
    if (field.text != title) field = field.copy(text = title)
    OutlinedTextField(
        value = field,
        onValueChange = {
            if (isEnter(before = field.text, after = it.text)) {
                // The keyboard has finished the syllable, so nothing is being composed any more.
                field = field.copy(composition = null)
                onDone()
            } else {
                val edited = it.text != field.text
                field = it
                if (edited) onEdit(it.text)
            }
        },
        modifier = modifier,
        label = label?.let { { Text(it) } },
        isError = problem != null,
        supportingText = problem?.let { { Text(text(it)) } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        singleLine = true,
    )
}

/**
 * Whether the only change is one line break. A Korean keyboard types one when Enter on a hardware keyboard ends the
 * syllable being composed, instead of the action of the field. A pasted text with line breaks is not an Enter.
 */
private fun isEnter(before: String, after: String): Boolean =
    after.length == before.length + 1 &&
        after.indices.any { after[it] == '\n' && after.removeRange(it, it + 1) == before }

@Composable
private fun text(problem: Problem): String = stringResource(
    when (problem) {
        Problem.InvalidTitle -> R.string.invalid_title
        Problem.SyncFailed -> R.string.sync_failed
    },
)
