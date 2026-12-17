package com.kodetech.investimentos

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kodetech.investimentos.domain.money.formatBrlSigned
import com.kodetech.investimentos.ui.rendimentos.MonthlyYieldChart
import com.kodetech.investimentos.ui.theme.InvestimentosTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class P6ChartsTest {
    @get:Rule val compose = createComposeRule()

    private val months = listOf(
        YearMonth.of(2026, 10) to BigDecimal("-12.34"),
        YearMonth.of(2026, 11) to BigDecimal("51.00"),
        YearMonth.of(2026, 12) to BigDecimal("-66.10"),
    )

    @Test fun `INV-T-P6-01 TalkBack reads title and summary, and the table shows the same numbers`() {
        compose.setContent { InvestimentosTheme(dark = false) { MonthlyYieldChart(months) } }
        // title + summary as one accessible description, with the largest and smallest months
        compose.onNodeWithContentDescription("Rendimento por mês. 3 meses", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Maior: + R$ 51,00", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Menor: − R$ 66,10", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Ver como tabela").performClick()
        months.forEach { (_, v) -> compose.onNodeWithText(formatBrlSigned(v)).assertIsDisplayed() }
        compose.onNodeWithText("Novembro de 2026").assertIsDisplayed()
        compose.onNodeWithText("Ver gráfico").performClick()
        compose.onNodeWithContentDescription("Rendimento por mês.", substring = true).assertIsDisplayed()
    }

    @Test fun `INV-T-P6-01 dark theme renders the same chart`() {
        compose.setContent { InvestimentosTheme(dark = true) { MonthlyYieldChart(months) } }
        compose.onNodeWithContentDescription("Rendimento por mês.", substring = true).assertIsDisplayed()
    }
}
