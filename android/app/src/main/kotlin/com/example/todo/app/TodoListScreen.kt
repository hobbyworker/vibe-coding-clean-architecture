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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.todo.presentation.Problem
import com.example.todo.presentation.RenameDialog
import com.example.todo.presentation.TodoItem
import com.example.todo.presentation.TodoListViewModel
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
            state.items?.let { items ->
                if (items.isEmpty()) {
                    Text(stringResource(R.string.empty_list), Modifier.padding(vertical = 16.dp))
                } else {
                    TodoList(items, viewModel::setDone, viewModel::openRename, viewModel::delete)
                }
            }
        }
    }
    state.rename?.let {
        Rename(it, viewModel::editRename, viewModel::confirmRename, viewModel::closeRename)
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
                Text(
                    item.title,
                    Modifier
                        .weight(1f)
                        .clickable(onClickLabel = stringResource(R.string.rename)) { onRename(item) }
                        .padding(vertical = 12.dp),
                )
                TextButton({ onDelete(item.id) }) { Text(stringResource(R.string.delete)) }
            }
        }
    }
}

@Composable
private fun Rename(dialog: RenameDialog, onEdit: (String) -> Unit, onConfirm: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.rename)) },
        text = { TitleField(dialog.title, dialog.problem, onEdit, onDone = onConfirm, Modifier.fillMaxWidth()) },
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
    OutlinedTextField(
        value = title,
        onValueChange = onEdit,
        modifier = modifier,
        label = label?.let { { Text(it) } },
        isError = problem != null,
        supportingText = problem?.let { { Text(text(it)) } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        singleLine = true,
    )
}

@Composable
private fun text(problem: Problem): String = stringResource(
    when (problem) {
        Problem.InvalidTitle -> R.string.invalid_title
        Problem.SyncFailed -> R.string.sync_failed
    },
)
