package com.kodetech.investimentos.ui.ajustes

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kodetech.investimentos.InvestimentosApp
import com.kodetech.investimentos.R
import com.kodetech.investimentos.data.Settings
import com.kodetech.investimentos.data.backup.BackupCodec
import com.kodetech.investimentos.data.backup.BackupContent
import com.kodetech.investimentos.data.backup.BackupException
import com.kodetech.investimentos.data.backup.BackupRepository
import com.kodetech.investimentos.data.backup.RestoreError
import com.kodetech.investimentos.domain.calendar.today
import com.kodetech.investimentos.export.ExportInput
import com.kodetech.investimentos.export.PdfWriter
import com.kodetech.investimentos.export.Reports
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.money.parseDecimalBr
import java.math.BigDecimal
import java.util.UUID
import com.kodetech.investimentos.importacao.B3Importer
import com.kodetech.investimentos.importacao.B3Negociacao
import com.kodetech.investimentos.importacao.B3Preview
import com.kodetech.investimentos.importacao.B3Result
import com.kodetech.investimentos.importacao.readAtMost
import java.time.LocalDate
import java.time.YearMonth

/** One file the user can save or share. */
enum class ExportKind(val mime: String, val ext: String) {
    PDF_MES("application/pdf", "pdf"), PDF_ANO("application/pdf", "pdf"), PDF_EXTRATO("application/pdf", "pdf"),
    CSV_LANCAMENTOS("text/csv", "csv"), CSV_POSICOES("text/csv", "csv"), CSV_RENDIMENTOS("text/csv", "csv"),
}

/** §10.14 Exportar e backup. */
class ExportViewModel(private val app: InvestimentosApp) : ViewModel() {
    var owner by mutableStateOf("")
    var month by mutableStateOf(YearMonth.from(today(app.clock)))
    var year by mutableStateOf(today(app.clock).year)
    var from by mutableStateOf(today(app.clock).withDayOfMonth(1))
    var to by mutableStateOf(today(app.clock))
    var busy by mutableStateOf(false)
        private set
    /** One-shot message (string resource id). */
    var message by mutableStateOf<Int?>(null)

    val today: LocalDate get() = today(app.clock)

    private suspend fun input() = ExportInput(
        app.portfolio.assets.first(), app.portfolio.entries.first(), app.market.marketData.first(), today(app.clock), app.calendar,
    )

    fun fileName(k: ExportKind): String = when (k) {
        ExportKind.PDF_MES -> "relatorio-$month"
        ExportKind.PDF_ANO -> "relatorio-$year"
        ExportKind.PDF_EXTRATO -> "extrato-$from-a-$to"
        ExportKind.CSV_LANCAMENTOS -> "lancamentos-${today(app.clock)}"
        ExportKind.CSV_POSICOES -> "posicoes-${today(app.clock)}"
        ExportKind.CSV_RENDIMENTOS -> "rendimentos-${today(app.clock)}"
    } + "." + k.ext

    private suspend fun bytes(k: ExportKind): ByteArray = withContext(Dispatchers.Default) {
        val r = Reports(app, input())
        val pdf = PdfWriter(app)
        val name = owner.trim().takeIf { it.isNotEmpty() }
        when (k) {
            ExportKind.PDF_MES -> pdf.render(r.month(month, name), today(app.clock))
            ExportKind.PDF_ANO -> pdf.render(r.year(year, name), today(app.clock))
            ExportKind.PDF_EXTRATO -> pdf.render(r.statement(minOf(from, to), maxOf(from, to), name), today(app.clock))
            ExportKind.CSV_LANCAMENTOS -> r.entriesCsv()
            ExportKind.CSV_POSICOES -> r.positionsCsv()
            ExportKind.CSV_RENDIMENTOS -> r.yieldsCsv()
        }
    }

    /** "Salvar": the file picker already gave us [uri]. */
    fun save(k: ExportKind, uri: Uri) = run {
        val b = bytes(k)
        withContext(Dispatchers.IO) { app.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(b) } }
        message = R.string.exp_salvo
    }

    /** "Compartilhar": written to cache/exports and handed to the share sheet with a temporary grant. */
    fun share(k: ExportKind, launch: (Intent) -> Unit) = run {
        val f = withContext(Dispatchers.IO) { app.exportFiles.write(fileName(k), bytes(k)) }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.exports", f)
        launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(k.mime).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }

    private fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            // INV-R6: failures are reduced to a message; nothing about the content is logged
            try { block() } catch (e: Exception) { app.errorLog.record("exportar", e); message = R.string.exp_erro } finally { busy = false }
        }
    }

    // ---------- backup (INV-BR-51/52) ----------

    fun backupName() = "meus-investimentos-${today(app.clock)}.mibackup"

    fun backup(uri: Uri, passphrase: CharArray) = run {
        try {
            val snap = BackupRepository(app.database).snapshot(app.settings.settings.first(), app.clock.instant())
            val bytes = withContext(Dispatchers.Default) { BackupCodec.encrypt(BackupCodec.toJson(snap), passphrase) }
            withContext(Dispatchers.IO) { app.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) } }
            app.settings.setLastBackup(app.clock.millis())
            message = R.string.bk_feito
        } finally {
            passphrase.fill(' ')
        }
    }

    /** A validated backup waiting for the user's confirmation. */
    var pending by mutableStateOf<BackupContent?>(null)
        private set
    var restoreError by mutableStateOf<RestoreError?>(null)

    fun open(uri: Uri, passphrase: CharArray) = run {
        restoreError = null
        try {
            // a wrong pick (a video) is refused once past the limit instead of filling the memory
            val bytes = withContext(Dispatchers.IO) { app.contentResolver.openInputStream(uri)!!.use { it.readAtMost(MAX_BACKUP_BYTES) } }
                ?: throw BackupException(RestoreError.Invalid)
            pending = withContext(Dispatchers.Default) { BackupCodec.fromJson(BackupCodec.decrypt(bytes, passphrase)) }
        } catch (e: BackupException) {
            restoreError = e.error
        } finally {
            passphrase.fill(' ')
        }
    }

    fun confirmRestore(onDone: () -> Unit) = run {
        val c = pending ?: return@run
        BackupRepository(app.database).replaceAll(c)
        app.settings.restore(c.settings)
        // these data are covered by that backup (INV-BR-53)
        app.settings.setLastBackup(c.createdAt.toEpochMilli())
        pending = null
        message = R.string.bk_restaurado
        onDone()
    }

    fun cancelRestore() { pending = null }

    // ---------- importar da B3 ----------

    /** The answer for one new fixed-income product (INV-BR-75): rate and maturity as typed, or skipped. */
    data class B3Fixa(val indexador: Indexador, val taxa: String, val vencimento: LocalDate?, val pular: Boolean = false) {
        // same rule as the manual form (INV-BR-16): a rate is required except Selic's spread; a maturity always
        val taxaValue: BigDecimal? get() = parseDecimalBr(taxa)?.takeIf { it.signum() >= 0 }
        val ok: Boolean get() = pular || (vencimento != null && (taxaValue != null || indexador == Indexador.SELIC && taxa.isBlank()))
    }

    /** The read extract waiting for the user's confirmation, the class chosen for each ticker and each fixed-income answer. */
    var b3 by mutableStateOf<B3Preview?>(null)
        private set
    var b3Classes by mutableStateOf<Map<String, AssetClass>>(emptyMap())
    var b3Fixas by mutableStateOf<Map<String, B3Fixa>>(emptyMap())
    var b3Result by mutableStateOf<B3Result?>(null)

    fun readB3(uri: Uri) = run {
        val extract = try {
            withContext(Dispatchers.IO) { app.contentResolver.openInputStream(uri)!!.use(B3Negociacao::read) }
        } catch (e: Exception) {
            // not a B3 spreadsheet (or a damaged one): nothing is imported, and nothing about the file is logged
            message = R.string.b3_invalido
            return@run
        }
        val p = B3Importer(app.portfolio).preview(extract)
        b3Classes = p.known + p.ask.associateWith { AssetClass.FII }
        b3Fixas = p.novas.mapValues { (_, f) ->
            val idx = f.indexador ?: Indexador.CDI
            B3Fixa(idx, if (f.classe == AssetClass.TESOURO && idx == Indexador.SELIC) "0,0000" else "", null)
        }
        b3 = p
    }

    fun confirmB3() = run {
        val p = b3 ?: return@run
        val fixas = p.novas.mapValues { (codigo, f) ->
            val a = b3Fixas.getValue(codigo)
            if (a.pular) null else Asset(
                id = UUID.randomUUID().toString(), classe = f.classe, nome = f.nome, codigo = codigo,
                indexador = a.indexador, taxa = a.taxaValue, vencimento = a.vencimento, cupom = f.cupom,
            )
        }
        b3Result = B3Importer(app.portfolio).import(p.extract, b3Classes, app.getString(R.string.b3_nota), fixas)
        b3 = null
    }

    fun cancelB3() { b3 = null }

    fun markWarned() { viewModelScope.launch { app.settings.setExportWarned() } }
}

/** INV-BR-53: no backup in 30 days and there are entries. */
fun backupDue(s: Settings, hasEntries: Boolean, nowMillis: Long): Boolean =
    hasEntries && nowMillis - s.lastBackupAt > java.time.Duration.ofDays(30).toMillis()

/** Far above a real backup (years of entries and price history are a few MB). */
const val MAX_BACKUP_BYTES = 100L * 1024 * 1024
