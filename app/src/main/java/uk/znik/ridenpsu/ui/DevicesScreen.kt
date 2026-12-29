package uk.znik.ridenpsu.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import uk.znik.ridenpsu.R
import uk.znik.ridenpsu.net.Address
import uk.znik.ridenpsu.net.DongleException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(onOpen: (String) -> Unit, model: DevicesViewModel = viewModel()) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val saved by model.saved.collectAsStateWithLifecycle()
    val found by model.found.collectAsStateWithLifecycle()
    val adding by model.adding.collectAsStateWithLifecycle()
    var typing by rememberSaveable { mutableStateOf(false) }

    // Android 17 and later: nothing on the local network without this permission.
    fun allowed() = Build.VERSION.SDK_INT < 37 || ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_LOCAL_NETWORK,
    ) == PackageManager.PERMISSION_GRANTED
    var permitted by rememberSaveable { mutableStateOf(allowed()) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permitted = it
        denied = !it
    }
    LaunchedEffect(permitted) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            permitted = allowed() // it may have changed in the system settings
            if (permitted) model.discover()
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
        floatingActionButton = {
            if (permitted) ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.add_by_address)) },
                icon = { Icon(Icons.Add, stringResource(R.string.add_by_address)) },
                onClick = { typing = true },
                modifier = Modifier.testTag("add"),
            )
        },
    ) { insets ->
        val direction = LocalLayoutDirection.current
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp + insets.calculateStartPadding(direction), end = 16.dp + insets.calculateEndPadding(direction),
                top = insets.calculateTopPadding() + 8.dp, bottom = insets.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!permitted) item {
                Section(stringResource(R.string.permission_title)) {
                    Text(stringResource(if (denied) R.string.permission_denied else R.string.permission_text))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (Build.VERSION.SDK_INT >= 37) {
                            Button({ ask.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) }) { Text(stringResource(R.string.allow)) }
                        }
                        if (denied) TextButton({
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
                            )
                        }) { Text(stringResource(R.string.open_settings)) }
                    }
                }
            }
            if (saved.isNotEmpty()) {
                item { Heading(stringResource(R.string.my_psus)) }
                items(saved, key = { "saved " + it.name }) { device ->
                    val here = found.any { it.name == device.name }
                    DeviceRow(device.label, if (here) stringResource(R.string.seen) else device.address.toString(), here) {
                        onOpen(device.name)
                    }
                }
            }
            if (permitted) {
                val others = found.filter { f -> saved.none { it.name == f.name } }
                item { Heading(stringResource(R.string.on_network), searching = true) }
                items(others, key = { "found " + it.name }) { dongle ->
                    DeviceRow(dongle.label, listOfNotNull(dongle.address.toString(), dongle.version?.let { "v$it" }).joinToString(" · "), true) {
                        model.add(dongle.address, dongle.label, onOpen)
                    }
                }
                if (others.isEmpty()) item {
                    Text(
                        stringResource(R.string.searching) + if (saved.isEmpty()) "\n\n" + stringResource(R.string.search_help) else "",
                        Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (typing) AddressDialog(onDismiss = { typing = false }) {
        typing = false
        model.add(it, null, onOpen)
    }
    adding?.let { a ->
        val name = a.label ?: a.address.toString()
        val problem = a.problem
        when {
            problem != null -> AlertDialog(
                onDismissRequest = model::cancel,
                title = { Text(name) },
                text = { Text(problemText(problem)) },
                confirmButton = { TextButton(model::cancel) { Text(stringResource(R.string.close)) } },
                dismissButton = {
                    if (problem is DongleException.SetupMode) TextButton({
                        model.cancel()
                        openWebPage(context, a.address.url)
                    }) { Text(stringResource(R.string.open_web_page)) }
                },
            )
            a.askPassword -> PasswordDialog(name, a.address.secure, a.wrongPassword, a.busy, model::cancel) { model.login(it, onOpen) }
            else -> AlertDialog(
                onDismissRequest = model::cancel,
                text = {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Text(stringResource(R.string.connecting, name))
                    }
                },
                confirmButton = { TextButton(model::cancel) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}

@Composable
private fun Heading(text: String, searching: Boolean = false) {
    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (searching) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun DeviceRow(title: String, detail: String, here: Boolean, onClick: () -> Unit) {
    Section(null, Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, color = if (here) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Chevron, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AddressDialog(onDismiss: () -> Unit, onDone: (Address) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val done = { Address.parse(text).let { if (it == null) tried = true else onDone(it) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_by_address)) },
        text = {
            OutlinedTextField(
                text, { text = it; tried = false }, Modifier.fillMaxWidth().focusRequester(focus).testTag("address"),
                label = { Text(stringResource(R.string.address)) },
                supportingText = { Text(stringResource(if (tried) R.string.address_invalid else R.string.address_hint)) },
                isError = tried, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { done() }),
            )
        },
        confirmButton = { TextButton(done, Modifier.testTag("connect")) { Text(stringResource(R.string.connect)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
