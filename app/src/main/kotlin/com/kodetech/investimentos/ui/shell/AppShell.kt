package com.kodetech.investimentos.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import com.kodetech.investimentos.ui.common.Motion
import com.kodetech.investimentos.ui.common.contentWidth
import com.kodetech.investimentos.ui.common.ButtonHeight
import androidx.compose.foundation.layout.heightIn
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kodetech.investimentos.InvestimentosApp
import com.kodetech.investimentos.R
import com.kodetech.investimentos.data.Settings
import com.kodetech.investimentos.ui.ajustes.SettingsScreen
import com.kodetech.investimentos.ui.ajustes.ExportScreen
import com.kodetech.investimentos.ui.ajustes.ExportViewModel
import com.kodetech.investimentos.ui.ajustes.backupDue
import com.kodetech.investimentos.ui.onboarding.StartAt
import androidx.compose.foundation.layout.Box
import com.kodetech.investimentos.ui.ajustes.PrivacyNotice
import com.kodetech.investimentos.ui.ajustes.WipeDialog
import com.kodetech.investimentos.ui.ajustes.shareErrorLog
import com.kodetech.investimentos.ui.historico.HistoryScreen
import com.kodetech.investimentos.ui.cotacoes.QuotesScreen
import com.kodetech.investimentos.ui.ativos.AssetDetailScreen
import com.kodetech.investimentos.ui.rendimentos.YieldsScreen
import com.kodetech.investimentos.ui.rendimentos.YieldsViewModel
import com.kodetech.investimentos.ui.ativos.AssetsScreen
import com.kodetech.investimentos.ui.carteira.CarteiraScreen
import com.kodetech.investimentos.ui.carteira.carteiraOrder
import com.kodetech.investimentos.ui.carteira.PortfolioViewModel
import com.kodetech.investimentos.domain.entries.EntryType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import com.kodetech.investimentos.ui.cotacoes.QuotesViewModel
import com.kodetech.investimentos.ui.historico.HistoryViewModel
import com.kodetech.investimentos.ui.lancamento.EntryFormScreen
import com.kodetech.investimentos.ui.lancamento.EntryFormViewModel
import com.kodetech.investimentos.ui.lock.canLock

enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    CARTEIRA(R.string.tab_carteira, R.drawable.ic_wallet),
    ATIVOS(R.string.tab_ativos, R.drawable.ic_layers),
    RENDIMENTOS(R.string.tab_rendimentos, R.drawable.ic_trending_up),
    HISTORICO(R.string.tab_historico, R.drawable.ic_history),
    COTACOES(R.string.tab_cotacoes, R.drawable.ic_chart_line),
}

/** Screens above the tabs. Plain state, no navigation library (INV-R1). */
private sealed interface Overlay {
    data class EntryForm(val entryId: String?, val assetId: String? = null, val tipo: EntryType? = null, val valor: java.math.BigDecimal? = null) : Overlay
    data class AssetDetail(val assetId: String) : Overlay
    data object Ajustes : Overlay
    data object Exportar : Overlay
    data object Privacidade : Overlay
}

/** §11.4: five tabs, a floating "+" on every tab, gear on Carteira. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppShell(app: InvestimentosApp, settings: Settings, startAt: StartAt, onStartHandled: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.CARTEIRA) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    com.kodetech.investimentos.ui.common.Discreet.on = settings.discreet
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(startAt) {
        when (startAt) {
            StartAt.NEW_ENTRY -> { overlay = Overlay.EntryForm(null); onStartHandled() }
            StartAt.RESTORE -> { overlay = Overlay.Exportar; onStartHandled() }
            StartAt.CARTEIRA -> {}
        }
    }

    val portfolioVm: PortfolioViewModel = viewModel { PortfolioViewModel(app) }
    val portfolio by portfolioVm.state.collectAsStateWithLifecycle()
    // the detail stays underneath a form opened from it
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }

    // screens above the tabs slide in from the right and back out to the right; the tabs stay underneath
    AnimatedContent(
        targetState = overlay,
        transitionSpec = { screenTransition(depth(initialState), depth(targetState)) },
        label = "screen",
    ) { o ->
    when (o) {
        is Overlay.EntryForm -> {
            BackHandler { overlay = detailId?.let { Overlay.AssetDetail(it) } }
            val vm: EntryFormViewModel = viewModel { EntryFormViewModel(app) }
            vm.open(o, o.entryId, o.assetId, o.tipo, o.valor)
            EntryFormScreen(vm, onClose = { overlay = detailId?.let { Overlay.AssetDetail(it) } })
            return@AnimatedContent
        }
        is Overlay.AssetDetail -> {
            val close = { detailId = null; overlay = null }
            BackHandler(onBack = close)
            detailId = o.assetId
            AssetDetailScreen(
                portfolio, o.assetId, onBack = close,
                onNewEntry = { id, tipo -> overlay = Overlay.EntryForm(null, id, tipo) },
                onEditEntry = { overlay = Overlay.EntryForm(it) },
                onSaveAsset = portfolioVm::saveAsset,
            )
            return@AnimatedContent
        }
        Overlay.Ajustes -> {
            BackHandler { overlay = null }
            val activity = androidx.activity.compose.LocalActivity.current as FragmentActivity
            Scaffold(topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.ajustes)) },
                    navigationIcon = {
                        IconButton(onClick = { overlay = null }) {
                            Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = stringResource(R.string.voltar))
                        }
                    },
                )
            }) { p ->
                var wipe by remember { mutableStateOf(false) }
                var demo by remember { mutableStateOf(false) }
                SettingsScreen(
                    settings, app.settings, canLock(activity), backupDue(settings, portfolio?.entriesByAsset?.isNotEmpty() == true, app.clock.millis()),
                    onExport = { overlay = Overlay.Exportar },
                    onPrivacyNotice = { overlay = Overlay.Privacidade },
                    onSendErrors = { shareErrorLog(app) { activity.startActivity(it) } },
                    onWipe = { wipe = true },
                    onDemo = if (com.kodetech.investimentos.dev.DemoSeed.available) ({ demo = true }) else null,
                    modifier = Modifier.padding(p),
                )
                if (wipe) WipeDialog(app, hasBackup = settings.lastBackupAt != 0L, onDismiss = { wipe = false })
                // outside the dialog: closing it must not cancel the load
                val demoScope = rememberCoroutineScope()
                if (demo) {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { demo = false },
                        title = { Text(stringResource(R.string.demo_titulo)) },
                        text = { Text(stringResource(R.string.demo_confirmar)) },
                        confirmButton = {
                            androidx.compose.material3.TextButton(onClick = {
                                demo = false
                                demoScope.launch {
                                    // two years of synthetic history: built off the main thread
                                    val c = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                        com.kodetech.investimentos.dev.DemoSeed.content(com.kodetech.investimentos.domain.calendar.today(app.clock), app.clock.instant())
                                    }
                                    app.settings.setDemo(true) // before the data, so no update slips in between
                                    com.kodetech.investimentos.data.backup.BackupRepository(app.database).replaceAll(c)
                                    overlay = null
                                }
                            }) { Text(stringResource(R.string.demo_carregar)) }
                        },
                        dismissButton = { androidx.compose.material3.TextButton(onClick = { demo = false }) { Text(stringResource(R.string.cancelar)) } },
                    )
                }
            }
            return@AnimatedContent
        }
        Overlay.Privacidade -> {
            BackHandler { overlay = Overlay.Ajustes }
            Scaffold(topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.priv_titulo)) },
                    navigationIcon = {
                        IconButton(onClick = { overlay = Overlay.Ajustes }) {
                            Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = stringResource(R.string.voltar))
                        }
                    },
                )
            }) { p -> PrivacyNotice(Modifier.padding(p)) }
            return@AnimatedContent
        }
        Overlay.Exportar -> {
            BackHandler { overlay = Overlay.Ajustes }
            val vm: ExportViewModel = viewModel { ExportViewModel(app) }
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(R.string.exp_titulo)) },
                        navigationIcon = {
                            IconButton(onClick = { overlay = Overlay.Ajustes }) {
                                Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = stringResource(R.string.voltar))
                            }
                        },
                    )
                },
                snackbarHost = { SnackbarHost(snackbar) },
            ) { p -> ExportScreen(vm, settings, snackbar, Modifier.padding(p)) }
            return@AnimatedContent
        }
        null -> {}
    }

    // the lápis on Carteira: its sections become a list to drag; leaving the tab locks it again
    var organizing by rememberSaveable { mutableStateOf(false) }
    if (tab != Tab.CARTEIRA || portfolio?.open?.isEmpty() == true) organizing = false

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(tab.label), modifier = Modifier.semantics { heading() }) },
                actions = {
                    // INV-BR-57: hides every amount until tapped again; persisted
                    val scope = rememberCoroutineScope()
                    if (tab == Tab.CARTEIRA && portfolio?.open?.isNotEmpty() == true) IconButton(onClick = { organizing = !organizing }) {
                        Icon(
                            painterResource(if (organizing) R.drawable.ic_check else R.drawable.ic_pencil),
                            contentDescription = stringResource(if (organizing) R.string.org_concluir else R.string.org_editar),
                        )
                    }
                    IconButton(onClick = { scope.launch { app.settings.setDiscreet(!settings.discreet) } }) {
                        Icon(
                            painterResource(if (settings.discreet) R.drawable.ic_eye_off else R.drawable.ic_eye),
                            contentDescription = stringResource(if (settings.discreet) R.string.discreto_mostrar else R.string.discreto_esconder),
                        )
                    }
                    if (tab == Tab.CARTEIRA) IconButton(onClick = { overlay = Overlay.Ajustes }) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.ajustes))
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = { tab = t },
                        icon = { Icon(painterResource(t.icon), contentDescription = null) },
                        label = { Text(stringResource(t.label), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (!organizing) FloatingActionButton(onClick = { overlay = Overlay.EntryForm(null) }) {
                Icon(painterResource(R.drawable.ic_plus), contentDescription = stringResource(R.string.novo_lancamento))
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
      Column(Modifier.padding(padding)) {
        // INV-BR-62: offline / source error bar above every tab
        val online by remember { app.onlineFlow() }.collectAsStateWithLifecycle(true)
        val logs by remember { app.database.market().observeLogs() }.collectAsStateWithLifecycle(emptyList())
        val barScope = rememberCoroutineScope()
        StatusBar(statusBar(online, logs), onRetry = { barScope.launch { runCatching { app.updateMarket() } } })
        Box(Modifier.weight(1f)) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalEmptyActions provides ({ overlay = Overlay.EntryForm(null) } to { overlay = Overlay.Exportar }),
        ) {
        AnimatedContent(tab, transitionSpec = { tabTransition() }, label = "tab") { tab ->
        when (tab) {
            Tab.HISTORICO -> {
                val vm: HistoryViewModel = viewModel { HistoryViewModel(app) }
                HistoryScreen(vm, snackbar, onEdit = { overlay = Overlay.EntryForm(it.id) }, modifier = Modifier)
            }
            Tab.COTACOES -> {
                val vm: QuotesViewModel = viewModel { QuotesViewModel(app) }
                QuotesScreen(vm, Modifier)
            }
            Tab.CARTEIRA -> {
                // INV-BR-53: on Carteira at most once a month ("Agora não" hides it until next month)
                val ym = java.time.YearMonth.now(app.clock).toString()
                val due = backupDue(settings, portfolio?.entriesByAsset?.isNotEmpty() == true, app.clock.millis()) && settings.backupReminderMonth != ym
                val scope = rememberCoroutineScope()
                CarteiraScreen(portfolio, Modifier, due,
                    onBackup = { overlay = Overlay.Exportar },
                    onLater = { scope.launch { app.settings.setBackupReminderMonth(ym) } },
                    order = carteiraOrder(settings.carteiraOrder),
                    organizing = organizing,
                    onOrder = { o -> scope.launch { app.settings.setCarteiraOrder(o.map { it.name }) } })
            }
            Tab.ATIVOS -> AssetsScreen(portfolio, app.calendar, onOpen = { overlay = Overlay.AssetDetail(it) }, Modifier)
            Tab.RENDIMENTOS -> {
                val vm: YieldsViewModel = viewModel { YieldsViewModel(app) }
                YieldsScreen(
                    vm, onOpenAsset = { overlay = Overlay.AssetDetail(it) },
                    onLaunchIncome = { r -> overlay = Overlay.EntryForm(null, r.asset.id, EntryType.PROVENTO, r.suggested) },
                    modifier = Modifier,
                )
            }
        }
        }
        }
        }
      }
    }
    }
}

/** INV-BR-62 "vazio": a message that invites the first entry, no illustration. */
@Composable
fun EmptyState(modifier: Modifier = Modifier) {
    val actions = LocalEmptyActions.current
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.vazio_titulo), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.vazio_texto),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        // INV-BR-62: the empty state invites the first entry, with the same actions as onboarding step 3
        actions?.let { (newEntry, restore) ->
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 8.dp))
            androidx.compose.material3.Button(onClick = newEntry, Modifier.contentWidth().heightIn(min = ButtonHeight)) {
                Text(stringResource(R.string.onb3_registrar))
            }
            androidx.compose.material3.TextButton(onClick = restore, Modifier.contentWidth().heightIn(min = ButtonHeight)) {
                Text(stringResource(R.string.onb3_restaurar))
            }
        }
    }
}

/** (new entry, restore backup) for [EmptyState]; provided by the shell, absent in isolated screen tests. */
val LocalEmptyActions = androidx.compose.runtime.staticCompositionLocalOf<Pair<() -> Unit, () -> Unit>?> { null }

/** How deep a screen sits: tabs 0, a screen opened from them 1, a screen opened from that 2. */
private fun depth(o: Overlay?): Int = when (o) {
    null -> 0
    is Overlay.AssetDetail, Overlay.Ajustes -> 1
    is Overlay.EntryForm, Overlay.Exportar, Overlay.Privacidade -> 2
}

/** Forward slides in from the right, back from the left; same depth (form ↔ form) only fades. */
private fun AnimatedContentTransitionScope<Overlay?>.screenTransition(from: Int, to: Int): ContentTransform {
    val spec = tween<androidx.compose.ui.unit.IntOffset>(Motion.SCREEN_MS, easing = FastOutSlowInEasing)
    val fade = tween<Float>(Motion.SCREEN_MS)
    return when {
        to > from -> (slideInHorizontally(spec) { it / 4 } + fadeIn(fade)) togetherWith (slideOutHorizontally(spec) { -it / 8 } + fadeOut(fade))
        to < from -> (slideInHorizontally(spec) { -it / 8 } + fadeIn(fade)) togetherWith (slideOutHorizontally(spec) { it / 4 } + fadeOut(fade))
        else -> fadeIn(fade) togetherWith fadeOut(fade)
    }.apply { targetContentZIndex = to.toFloat() }
}

/** Material "fade through" between tabs: the old one fades out, the new one fades in and grows slightly. */
private fun AnimatedContentTransitionScope<Tab>.tabTransition(): ContentTransform =
    (fadeIn(tween(Motion.TAB_MS, delayMillis = Motion.TAB_MS / 3)) + scaleIn(tween(Motion.TAB_MS, delayMillis = Motion.TAB_MS / 3), initialScale = 0.96f)) togetherWith
        fadeOut(tween(Motion.TAB_MS / 3))
