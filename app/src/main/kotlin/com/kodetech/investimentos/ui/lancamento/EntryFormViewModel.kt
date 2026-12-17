package com.kodetech.investimentos.ui.lancamento

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kodetech.investimentos.InvestimentosApp
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.calendar.today
import com.kodetech.investimentos.domain.entries.EntryError
import com.kodetech.investimentos.domain.entries.EntryType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

/** "Novo lançamento" / "Editar lançamento" (§10.3). [form] null = class tiles. One instance, reset by [open]. */
class EntryFormViewModel(private val app: InvestimentosApp) : ViewModel() {
    var form by mutableStateOf<EntryForm?>(null)
        private set
    var problems by mutableStateOf<Map<Field, Problem>>(emptyMap())
        private set
    var domainError by mutableStateOf<EntryError?>(null)
        private set
    var saving by mutableStateOf(false)
        private set
    var isEdit by mutableStateOf(false)
        private set
    private var openedFor: Any? = null

    val assets: StateFlow<List<Asset>> = app.portfolio.assets.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val today get() = today(app.clock)

    /** Resets the form for a new open of the screen; [token] identifies that open, so a config change keeps the state. */
    fun open(token: Any, entryId: String?, assetId: String? = null, tipo: EntryType? = null, valor: java.math.BigDecimal? = null) {
        if (openedFor === token) return
        openedFor = token
        form = null
        problems = emptyMap()
        domainError = null
        saving = false
        isEdit = entryId != null
        if (entryId != null) viewModelScope.launch {
            val e = app.portfolio.entry(entryId) ?: return@launch
            val a = app.portfolio.asset(e.assetId) ?: return@launch
            form = EntryForm.edit(a, e)
        } else if (assetId != null) viewModelScope.launch {
            // "+ Lançamento", "Ajustar saldo", "Registrar evento" from the asset detail
            val a = app.portfolio.asset(assetId) ?: return@launch
            val f = EntryForm(a.classe, today).withAsset(a)
            val typed = if (tipo != null && tipo in f.allowedTypes) f.copy(tipo = tipo) else f
            // INV-BR-38: the suggested income is only a pre-filled value the user can edit
            form = valor?.let { typed.copy(valor = com.kodetech.investimentos.domain.money.formatDecimalInput(it.setScale(2, java.math.RoundingMode.HALF_EVEN))) } ?: typed
        }
    }
    fun pickClass(c: AssetClass) { form = EntryForm(c, today) }

    fun update(f: EntryForm) {
        form = f
        domainError = null
    }

    fun save(onSaved: () -> Unit) {
        // a second tap before the button greys out must not store the entry twice
        if (saving) return
        val f = form ?: return
        when (val r = f.build { UUID.randomUUID().toString() }) {
            is BuildResult.Invalid -> problems = r.problems
            is BuildResult.Ok -> {
                problems = emptyMap()
                saving = true
                viewModelScope.launch {
                    val res = app.portfolio.save(r.asset, r.entry)
                    saving = false
                    domainError = res.error
                    if (res.error == null) {
                        // a new asset or an older date may leave a source pending; the update only fetches what is missing
                        app.scope.launch { runCatching { app.updateMarket() } }
                        onSaved()
                    }
                }
            }
        }
    }
}
