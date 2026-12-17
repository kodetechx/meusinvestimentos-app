package com.kodetech.investimentos

import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.EventKind
import com.kodetech.investimentos.ui.lancamento.BuildResult
import com.kodetech.investimentos.ui.lancamento.EntryForm
import com.kodetech.investimentos.ui.lancamento.Field
import com.kodetech.investimentos.ui.lancamento.Problem
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class EntryFormTest {
    private val day = LocalDate.of(2026, 12, 12)
    private var n = 0
    private val id = { "id${++n}" }

    @Test fun `INV-T-09-01 ticker normalized and invalid CNPJ refused in the form`() {
        val ok = EntryForm(AssetClass.FII, day, codigo = "knri11 ", quantidade = "10", preco = "150,00").build(id)
        assertIs<BuildResult.Ok>(ok)
        assertEquals("KNRI11", ok.asset.codigo)
        assertEquals(0, BigDecimal("1500").compareTo(ok.entry.valor))

        val bad = EntryForm(AssetClass.FUNDO, day, codigo = "11.111.111/1111-11", nome = "Fundo X", valor = "100").build(id)
        assertEquals(Problem.CNPJ, (bad as BuildResult.Invalid).problems[Field.CODIGO])
    }

    @Test fun `required fields are reported`() {
        val r = EntryForm(AssetClass.CDB_LC, day).build(id) as BuildResult.Invalid
        assertEquals(setOf(Field.NOME, Field.TAXA, Field.VENCIMENTO, Field.VALOR), r.problems.keys)
    }

    @Test fun `curve asset and edit round trip`() {
        val f = EntryForm(AssetClass.CDB_LC, day, nome = "CDB Banco X", indexador = Indexador.CDI, taxa = "110",
            vencimento = LocalDate.of(2028, 1, 3), valor = "1.000,00")
        val ok = f.build(id) as BuildResult.Ok
        assertEquals(0, BigDecimal("110").compareTo(ok.asset.taxa))
        val again = EntryForm.edit(ok.asset, ok.entry).build(id) as BuildResult.Ok
        assertEquals(ok.entry.copy(id = again.entry.id), again.entry)
        assertEquals(ok.entry.id, again.entry.id)
    }

    @Test fun `reverse split from 10 to 1 has factor 0,1 and edits back`() {
        val f = EntryForm(AssetClass.ACOES, day, tipo = EntryType.EVENTO, codigo = "PETR4", evento = EventKind.GRUPAMENTO, de = "10", para = "1")
        val ok = f.build(id) as BuildResult.Ok
        assertEquals(0, BigDecimal("0.1").compareTo(ok.entry.fator))
        val e = EntryForm.edit(ok.asset, ok.entry)
        assertEquals("10" to "1", e.de to e.para)
    }
}
