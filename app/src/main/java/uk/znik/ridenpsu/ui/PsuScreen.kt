package uk.znik.ridenpsu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import uk.znik.ridenpsu.R
import uk.znik.ridenpsu.net.DongleException

/** Runs [block] while the screen is visible, so nothing talks to the PSU in the background. */
@Composable
fun WhileVisible(vararg keys: Any?, block: suspend () -> Unit) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(*keys) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { block() } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PsuScreen(name: String, onClose: () -> Unit, model: PsuViewModel = viewModel(key = name)) {
    val context = LocalContext.current
    val known = remember(name) { model.open(name) }
    if (!known) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val state by model.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf(false) }
    var forget by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    WhileVisible(name) { model.poll() }
    val lost = state.problem != null
    WhileVisible(name, lost) { if (lost) model.search() }
    state.refused?.let { refused ->
        val text = problemText(refused)
        LaunchedEffect(refused) {
            snackbar.showSnackbar(text)
            model.clearRefused()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = { IconButton(onClose) { Icon(Icons.Back, stringResource(R.string.back)) } },
                    title = {
                        Column {
                            Text(
                                state.info?.psu?.model?.let { "Riden $it" } ?: state.label,
                                style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            if (state.info?.psu?.model != null) Text(
                                state.label, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    actions = {
                        IconButton({ menu = true }) { Icon(Icons.Menu, stringResource(R.string.menu)) }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text(stringResource(R.string.open_web_page)) }, { menu = false; openWebPage(context, state.url) })
                            DropdownMenuItem({ Text(stringResource(R.string.change_password)) }, { menu = false; password = true })
                            DropdownMenuItem({ Text(stringResource(R.string.forget)) }, { menu = false; forget = true })
                        }
                    },
                )
                PrimaryTabRow(tab) {
                    listOf(R.string.tab_control, R.string.tab_presets, R.string.tab_charts, R.string.tab_settings).forEachIndexed { i, title ->
                        Tab(tab == i, { tab = i }, text = { Text(stringResource(title), maxLines = 1) })
                    }
                }
                // Always the same height, so the page doesn't jump.
                if (state.busy || state.stale && state.problem == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator({ 0f }, Modifier.fillMaxWidth(), trackColor = MaterialTheme.colorScheme.surface, drawStopIndicator = {})
            }
        },
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets), horizontalAlignment = Alignment.CenterHorizontally) {
            state.problem?.let { problem ->
                Surface(color = LocalSignals.current.bad, contentColor = androidx.compose.ui.graphics.Color.White) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(problemText(problem), Modifier.weight(1f))
                        val action: Pair<Int, () -> Unit>? = when (problem) {
                            is DongleException.Unauthorized -> R.string.log_in to { password = true }
                            is DongleException.Untrusted -> R.string.remove to { forget = true }
                            is DongleException.SetupMode -> R.string.open_web_page to { openWebPage(context, state.url) }
                            else -> null
                        }
                        if (action != null) TextButton(action.second) {
                            Text(stringResource(action.first), color = androidx.compose.ui.graphics.Color.White)
                        }
                    }
                }
            }
            // Each tab starts at its top, so the output button is never scrolled away.
            val scroll = key(tab) { rememberScrollState() }
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(scroll).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (tab) {
                    0 -> ControlTab(state, model)
                    1 -> PresetsTab(state, model)
                    2 -> ChartsTab(state, model)
                    else -> SettingsTab(state, model)
                }
            }
        }
    }

    if (password) PasswordDialog(state.label, state.url.startsWith("https:"), wrong = false, busy = false, { password = false }) {
        password = false
        model.changePassword(it)
    }
    if (forget) ConfirmDialog(
        stringResource(R.string.forget), stringResource(R.string.forget_text, state.label), stringResource(R.string.remove),
        onDismiss = { forget = false },
    ) {
        onClose()
        model.forget()
    }
}
