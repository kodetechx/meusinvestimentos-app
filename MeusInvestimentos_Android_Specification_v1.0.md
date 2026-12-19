# Meus Investimentos — Android Development Specification v1.0 (Base)

### A free, private Android app by KodeTech that tracks a person's investments of any kind: how much was invested, what each asset is worth now, how much each one yielded this month, whether it pays every month, and how its price moved — with prices and indicators fetched automatically from real market sources

**Status:** Draft for review (rev. 2) · **Audience:** the AI coding agent that will build the app, and the KodeTech owner reviewing it · **Working name:** Meus Investimentos (final name `[INV-OQ-9]`) · **Date:** 2026-12-16 · **Source:** "App Meus Investimentos – especificação" (16/12/2026, Tiago), revised and rewritten to the KodeTech standard at the owner's request

**Revision note (rev. 2, 16/12/2026):** the owner decided that (D8) the app requires **no login or sign-up anywhere**, including third-party data sites; (D9) market data is fetched **once a day, after the close**, only what the monthly yield needs; (D10) the app fetches data **only for the investments the user entered**; and (D11) the app is **native Kotlin**. Consequences: B3 prices now come from the **B3's own daily file (COTAHIST)**, which needs no key; brapi.dev is **not used in v1.0** because without a key it answers only four test tickers (§5.3); intraday updates, the request budget and the brapi key setting are removed; "today's change" becomes "change in the last session"; income suggestions from dividend data are removed (reminders remain); crypto uses Mercado Bitcoin's public quotes. Changed: §1.2, §3, §5.3–§5.5, §7.1–§7.4, §8, §9.1, §10.2, §10.4, §10.6, §10.7 (rewritten), §10.8, §10.12, §10.13, §10.15, §11.4, §12, §13, §15, §16, §17, §19.

---

## 1. How to Use This Document

### 1.1 Conventions

This specification follows the conventions of the KodeTech series in this project (MotelERP, RestauranteERP, HotelERP, KodeTech Console): numbered sections, business rules, functional requirements, a Required Tests table after every feature, a phased roadmap with a testing protocol for every phase, open questions with working defaults, and a closing list of rules for the coding agent.

This is a separate product, so every identifier carries an `INV-` prefix:

| Kind | Format | Example |
|---|---|---|
| Section | `§n` | `§10.5` |
| Business rule | `INV-BR-nn` | `INV-BR-24` |
| Functional requirement | `INV-RFnn.n` | `INV-RF07.2` |
| Required test | `INV-T-nn-nn` (rule number, then sequence) | `INV-T-24-01` |
| Phase test | `INV-T-Pn-nn` | `INV-T-P4-02` |
| Open question | `[INV-OQ-n]` | `[INV-OQ-4]` |
| Roadmap phase | `Pn` | `P5` |
| Milestone | `Mn` | `M1` |
| Coding-agent rule | `INV-Rn` | `INV-R12` |

References to sibling products use their own identifiers with the version, e.g. "MotelERP v1.6 `BR-157`" or "HotelERP v0.1 `HTL-BR-10`".

**Language.** The specification is written in English, like the rest of the series. **All user-facing text in the app is Brazilian Portuguese (pt-BR).** UI strings appear here in Portuguese, in quotes, where the exact wording matters.

**What this document decides and what it leaves open.** Requirements the owner stated are preserved as stated (§3). Everything else this document had to decide is either stated as a default with its reason, or listed as an open question in §16. The coding agent must not silently turn an open question into a requirement (`INV-R4`).

### 1.2 What Changed from the Source Draft

The source draft (Tiago, 16/12/2026) described a port of an existing web panel. **Correction (owner, 17/12/2026): no such web panel ever existed; that was an error in the earlier draft. Nothing is ported or imported from it** (§10.16 removed). The owner's request for this version changes its scope in several places:

| Source draft | This version | Why |
|---|---|---|
| Google login, cloud sync between devices (Firebase Auth + Firestore) | **No account, no KodeTech server.** All data stays on the phone, encrypted; an encrypted backup file moves it between phones (`INV-BR-05`, §10.14) | Owner: "somente app", free, security and LGPD first. A server would hold every user's financial data. Reversible: `[INV-OQ-1]` |
| Server job fetches quotes once a day at 18:30 | The **app** fetches prices and indicators itself, **once a day after the close**, from the official B3 daily file and public government sources, with no key or sign-up (§10.7) | Owner: automatic real values (D4), one update a day (D9), no sign-up anywhere (D8); no server exists |
| CDB, Tesouro, FII, ETF, Ação, Poupança | **Any investment**: adds BDR, LCI/LCA/LC, debêntures/CRI/CRA, investment funds, cryptocurrency, and "Outro" with manual value (§9) | Owner: "inserir qualquer tipo de investimento" |
| Poupança at a fixed 6,17% a.a. | Poupança follows the real monthly anniversary rule with the Banco Central's published rate (`INV-BR-31`) | Owner: "sempre buscar o valor atual" |
| Fixed income grows by `(1 + r)^(d/365)` with today's annual rate | Grows **per business day** with the **published daily rate** of each day (DU/252, the Brazilian market convention). The source's reference test (R$ 1.000 at 100% do CDI → R$ 1.136,50) still holds (`INV-T-27-01`) | Correctness first (KodeTech priority order): the old formula applies today's CDI to the whole past |
| No monthly view | **"Quanto rendeu no mês"** per asset and in total, and an **income profile** per asset ("Paga todo mês", "Rende todo dia útil"…) (§10.6) | Owner's main stated objective |
| Evolution chart and export were "later" | **Charts** and **PDF/CSV export** are in v1.0 (§10.10, §10.14) | Owner: "gráficos e capacidade de exportar documentos" |
| Notification when a provento is paid | Still future (§17); v1.0 shows in-app reminders instead (`INV-BR-38`) | Keeps v1.0 small; no notification permission needed |
| Calculation rules for variable income, totals and the reference cases | **Kept** (`INV-BR-22`–`INV-BR-25`), with the same reference values | Taken from the source draft |

---

## 2. Product Vision and Scope

### 2.1 Vision

Meus Investimentos is KodeTech's first consumer app. It answers four questions for a person who invests small amounts and doesn't want a spreadsheet:

1. **Quanto eu investi e quanto vale hoje?**
2. **Quanto cada investimento rendeu neste mês** — and in total?
3. **Ele rende todo mês?** — pays every month, accrues every business day, pays only sometimes, or only changes in price?
4. **Quanto a cotação subiu ou desceu** — in the last session, this month, since I bought?

The app records what the user tells it (purchases, sales, applications, withdrawals, income received), fetches real prices and indicators by itself, and does all the math on the phone. It never asks for bank or broker credentials and never connects to a bank (D3).

### 2.2 Target User

An individual in Brazil, beginner to intermediate, who invests in CDB, Tesouro Direto, FIIs, ETFs, stocks, savings, funds or crypto, and uses an Android phone. One person per installation; no sharing.

### 2.3 In Scope for v1.0

| Area | Summary |
|---|---|
| Assets | Any investment type from the catalog (§9), each with a valuation method and an income profile |
| Entries | Purchase, sale, application, withdrawal, income received, balance adjustment; edit, delete with undo |
| Valuation | Market quotes (B3), fund quotas (CVM), indexer curves (CDI, Selic, IPCA, prefixado), savings rule, manual value |
| Market data | One automatic update a day after the close, only for the user's assets: official B3 closing prices, Banco Central indicators, CVM fund quotas, crypto prices; no sign-up anywhere |
| Monthly yield | Yield per asset and total per month, in R$ and %; income received per month; income profile, observed and declared |
| Portfolio | Summary, allocation, assets list, asset detail, history with filters |
| Charts | Portfolio evolution, monthly yield, income per month, allocation, asset price |
| Export | PDF reports (monthly, annual, statement), CSV tables |
| Widget | Home-screen widget with total value and today's variation |
| Security and LGPD | Encrypted local database, app lock (biometrics/PIN), discreet mode, encrypted backup, export and delete of all data, privacy notice |

### 2.4 Out of Scope for v1.0 (future work in §17)

Any bank, broker, B3 Área do Investidor or Open Finance integration (D3); importing brokerage notes (PDF) or bank statements (the B3 Área do Investidor Excel extracts chosen by the user are in scope, D12, §10.18); income tax calculation and the annual report; real-time (tick-by-tick) quotes; investment recommendations; buying or selling through the app; push notifications; iOS, web, and tablet-specific layouts; assets quoted in foreign currency (except as "Outro" with manual value, `[INV-OQ-7]`); multiple portfolios or users; cloud sync.

---

## 3. Decisions Recorded During Scoping

The owner stated these in the request for this version. They are requirements, not defaults.

| # | Topic | Decision |
|---|---|---|
| D1 | Platform | **Android app only.** No web panel, no iOS in this roadmap. |
| D2 | Price and licensing | **Free.** No integration with the KodeTech license system (MotelERP v1.7 / KodeTech Console `KT1`/`KT2` keys do not apply). |
| D3 | Banks | **No bank integration of any kind.** |
| D4 | Values | Updates are **automatic** and always use **real values** from market sources. |
| D5 | Asset types | The user can register **any type of investment**; the app knows **whether it yields monthly** and always looks for its **current value**. |
| D6 | Experience | **Simple, intuitive, easy to understand, modern look**, with **charts** and **document export**. |
| D7 | Protection | Guarantee the user's **security** and **LGPD** compliance. |
| D8 | Simplicity | **No login or sign-up of any kind** — not in the app, not on any external site (no API keys for the user to obtain). |
| D9 | Updates | **One update a day, at the end of the day**, fetching only the values needed to compute the yield. |
| D10 | Scope of fetching | The app fetches data **only for the investments the user entered**. |
| D11 | Technology | **Native Kotlin** (Jetpack Compose). The series' default of React Native (RestauranteERP `[RST-OQ-3]`) does not apply: this app shares no code with a web front end. |

**Default this document chose, with its reason** (confirm in §16):

| Default | Reason | Question |
|---|---|---|
| No account and no KodeTech server; data only on the phone | D1 "somente app", D2 free (no server cost), D7 (no central database of people's finances), D8 | `[INV-OQ-1]` |

---

## 4. What Is Inherited from the KodeTech Series

| Standard | Source | How it applies here |
|---|---|---|
| Priority order: Correctness → Simplicity → Maintainability → Extensibility → Performance | MotelERP base §27 | Unchanged |
| Money as `BigDecimal`, rounding only at defined points; injected `Clock` | HotelERP `HTL-BR-10`/`HTL-BR-11`, RestauranteERP `RST-BR-11` | `INV-BR-01`, `INV-BR-02` |
| Entries are the source of truth; totals are derived, never stored | Source draft; HotelERP folio rules | `INV-BR-03` |
| Design tokens, Inter, Lucide icons, light default with a designed dark theme, WCAG AA, no literal colors | MotelERP v1.6 §139–§141, `BR-157`–`BR-160` | Same token names and values (§11) |
| pt-BR formats: `R$ 2.184,60`, `dd/MM/yyyy`, `HH:mm`, signed amounts `− R$ 20,00` | MotelERP v1.6 §140 | Unchanged |
| CSV export: UTF-8 with BOM, `;` separator, decimal comma | RestauranteERP `RST-RF20.8` | Unchanged (§10.14) |
| Status never by color alone; every color carries a sign, label or icon | MotelERP v1.6 `BR-174` | Gains and losses always show `+`/`−` |
| Mobile touch targets, large text, dark theme | MotelERP v1.6 `BR-169`, HotelERP `HTL-RF25.6` | 48 dp targets (Android guideline, larger than the series' 44 px) |
| Encrypted backups with a user passphrase; key material never logged | KodeTech Console `KTC-BR-53`, `KTC-BR-62`, `KTC-R5` | §10.14, `INV-R6` |
| Every new library needs a one-line reason in `docs/decisions/` | `RST-R7`, `KTC-R7` | `INV-R7` |
| Test IDs match the document; tests never weakened to pass | `HTL-BR-100`/`101` | `INV-R14` |

**What does not carry over:** the module registry (the app has no optional modules), the local server and WebSocket sync, roles and permissions (one user), the audit log (replaced by the entry history the user sees), printing, and licensing (D2).

---

## 5. Legal and Data-Source Context

These points shape the product. They are summarized from public sources as of December 2026; **the owner must have §5.1–§5.2 confirmed by a lawyer before release** (`[INV-OQ-10]`).

### 5.1 LGPD (Lei 13.709/2018)

The app processes personal financial data. Because nothing leaves the phone except the ticker symbols and fund identifiers needed to fetch prices (§5.3), KodeTech holds no user data. The app still applies the LGPD's principles: data minimization (no name, CPF, e-mail or account is ever asked), transparency (privacy notice in the app and on the store listing), security (encryption, app lock), and the data subject's rights exercised by the user directly: **export everything** (portability) and **delete everything** (§10.15).

### 5.2 Not Investment Advice

The app shows records and calculations; it never recommends buying, selling or holding anything (§2.4). Fixed-income values are **gross estimates** (before income tax and fees) and are labeled "estimado". The help screen carries the notice in `INV-BR-60`.

### 5.3 Market Data Sources

| Data | Source | Access | Notes |
|---|---|---|---|
| Stocks, FIIs, ETFs, BDRs (official closing price) | **B3 — COTAHIST daily file**, `https://bvmf.bmfbovespa.com.br/InstDados/SerHist/COTAHIST_D<DDMMAAAA>.ZIP` | Public, **no key, no sign-up**. One file per session (about 600 KB compressed) with every listed instrument's open, high, low, average and closing prices, in a fixed-width layout (245-byte records, prices with 2 implied decimals, quotation factor `FATCOT`). The file is published on the evening of the session; developers report it available around 20:30 and still missing at 19:30. Non-session days return 404 | The B3 says the data on its historical-quotes page is its exclusive property and meant strictly for informative consultation under its terms of use; legal confirmation that a personal app may download it on the user's phone is `[INV-OQ-18]` |
| Cryptocurrency (price in R$) | **Mercado Bitcoin public API v4** (`api.mercadobitcoin.net/api/v4`, public ticker of pairs such as `BTC-BRL`) | Public, no key, no sign-up | Third-party availability monitors report frequent errors; on failure the last price is kept (`INV-BR-10`). Endpoint and fields confirmed in P3 (`[INV-OQ-6]`) |
| CDI (daily rate, % a.d.) | Banco Central, **SGS series 12** | Public, no key | Only if the user holds a CDI-indexed asset (D10) |
| Selic (daily rate) | Banco Central, SGS series 11 | Public | Only if the user holds a Selic-indexed asset |
| IPCA (monthly %) | Banco Central, SGS series 433 | Public | Only if the user holds an IPCA-indexed asset. IPCA 12 months is **computed** from 433 (product of 12 monthly factors) |
| Savings yield per anniversary date (% a.m.) | Banco Central, **SGS series 195** | Public | Only if the user holds savings |
| Investment fund quotas | **CVM open data**, `inf_diario_fi_AAAAMM.zip` (Informe Diário) | Public, ODbL licence (attribution required) | Monthly file, about 8–9 MB compressed in the 2021–2022 listings (check the current size in P3); downloaded only when the user holds a fund, on an unmetered network by default (`INV-BR-44`) |
| Tesouro Direto market price | Not available without sign-up (brapi offers it only on its Pro plan; the Tesouro Transparente CSV is several hundred MB) | — | v1.0 values Tesouro titles **on the curve** (`INV-BR-30`, `[INV-OQ-4]`) |

**Not used in v1.0: brapi.dev.** Without an API key, brapi answers only four test tickers (PETR4, VALE3, MGLU3, ITUB4); every other ticker requires an account and key, which D8 rules out. Its free plan also has no dividend data. The market providers are behind one interface, so a key-based source (brapi, HG Brasil) can be added later as an **optional** intraday source without changing the rest (§17).

**Not used: dividend data.** No public, key-free source of announced proventos per share was found. Income is entered by the user, with reminders (`INV-BR-38`).

Banco Central SGS endpoints: `https://api.bcb.gov.br/dados/serie/bcdata.sgs.{code}/dados?formato=json&dataInicial=dd/MM/aaaa&dataFinal=dd/MM/aaaa`, or `/dados/ultimos/{N}`. Since March 2025 the BCB requires a date filter on daily series and limits a query to 10 years; the app always sends one (`INV-BR-42`). **Series codes, endpoint paths, file names, the COTAHIST layout and response fields must be verified against live responses in P3** before code depends on them (`INV-R4`).

**What the requests reveal.** The B3 and CVM files are the same file for every user, so downloading them reveals nothing about the user's holdings; the app reads only the user's tickers and CNPJs out of them, on the phone. Banco Central requests reveal only which indexers the user holds. Mercado Bitcoin requests reveal which cryptocurrencies the user holds. No request carries quantities, amounts or any identifier.

### 5.4 Google Play

New apps and updates must **target Android 16 (API level 36)** from 31/08/2026. The store listing needs a privacy policy URL, a Data safety form, and, depending on Google's classification of personal-finance trackers, the financial features declaration (`[INV-OQ-10]`).

---

## 6. Glossary (pt-BR terms used in the UI)

| Term | Meaning |
|---|---|
| **Ativo** | One investment the user holds or held: a ticker, a CDB, a fund, a crypto, a savings account. |
| **Classe** | Asset type: Ações, FII, ETF, BDR, Tesouro Direto, CDB, LCI/LCA, Debêntures/CRI/CRA, Poupança, Fundo, Cripto, Outro. |
| **Lançamento** | One entry: compra, venda, aplicação, resgate, provento, ajuste de saldo. |
| **Patrimônio** | What everything is worth now. |
| **Investido** | The cost of what the user still holds. |
| **Resultado** | Patrimônio − investido + proventos + lucro realizado. |
| **Preço médio** | Cost ÷ quantity of a variable-income asset. |
| **Provento** | Income paid by an asset: dividendo, JCP, rendimento de FII, juros (cupom), amortização. |
| **Rendimento do mês** | How much an asset gained or lost in a calendar month, including income received (`INV-BR-35`). |
| **Perfil de rendimento** | How an asset produces income: pays every month, accrues every business day, pays on the monthly anniversary, pays every 6 months, pays sometimes, only changes in price (§9.2). |
| **Indexador** | What a fixed-income asset follows: CDI, Selic, IPCA, prefixado. |
| **Na curva** | The value of a fixed-income asset by its contracted rate, not by today's market price. |
| **Aniversário (poupança)** | The day of the month a savings deposit earns its monthly yield. |
| **Dia útil (DU)** | A weekday that is not a national bank holiday (§7.5). |
| **Pregão** | A B3 trading session. |
| **Cotação desatualizada** | A price older than 3 trading sessions (`INV-BR-43`). |
| **Modo discreto** | Values hidden on screen as "R$ •••••" (`INV-BR-57`). |

---

## 7. Technical Architecture

### 7.1 Overview

```
 ┌───────────────────────────────── Android phone ─────────────────────────────────┐
 │  Meus Investimentos (single APK)                                                │
 │                                                                                 │
 │  :app  — Compose UI, ViewModels, navigation, widget (RemoteViews), workers      │
 │    │                                                                            │
 │    ├── :domain — pure Kotlin: money, calendar, valuation, monthly yield,        │
 │    │             income profile (no Android imports; unit-tested on the JVM)    │
 │    │                                                                            │
 │    └── :data   — Room + SQLCipher (encrypted DB), DataStore (settings),         │
 │                  market providers (OkHttp), Android Keystore wrapper            │
 │                                                                                 │
 │  WorkManager: one daily update after the close (B3 file, indicators, funds,     │
 │               crypto) — only for the user's own assets                          │
 └──────────────┬──────────────────────────────────────────────────────────────────┘
                │ HTTPS only, allow-listed hosts only (INV-BR-06)
                ▼
   bvmf.bmfbovespa.com.br (B3 COTAHIST)   api.bcb.gov.br (SGS)
   dados.cvm.gov.br (CVM)                 api.mercadobitcoin.net (crypto)
   — all public, no key, no sign-up (D8)
```

No KodeTech server. No analytics, advertising or crash-reporting SDK.

### 7.2 Technology Stack

| Concern | Decision | Reason |
|---|---|---|
| Language | **Kotlin 2.x** | Owner decision D11 |
| UI | **Jetpack Compose + Material 3**, themed only from KodeTech tokens | Modern, declarative; tokens replace Material's colors |
| Architecture | MVVM; screens → ViewModel → `:domain` use cases → `:data` repositories; manual dependency container (no DI framework) | Small app; `INV-R1` |
| Database | **Room** over **SQLCipher for Android** | Encryption at rest independent of the device's own encryption (`INV-BR-05`) |
| Settings | Jetpack DataStore (Preferences) | Standard |
| Secrets | Android Keystore (AES-256-GCM, StrongBox when available) | Wraps the database key |
| Background work | **WorkManager** | Survives restarts, respects Doze |
| Widget | **RemoteViews** (`AppWidgetProvider`) | Platform widget API; no extra dependency |
| HTTP / JSON / files | OkHttp + kotlinx.serialization; `java.util.zip` for the B3 and CVM files | No Retrofit needed for a handful of endpoints; no CSV/ZIP library |
| Charts | **Vico** (Compose) | Mature, accessible Compose charts; one dependency instead of a hand-made chart kit |
| PDF | Android `PdfDocument` (platform) | No dependency |
| Lock | AndroidX Biometric (`BiometricPrompt`) | Biometrics with device PIN fallback |
| Tests | JUnit 5 (`:domain`), Robolectric + Compose UI tests (`:app`), OkHttp MockWebServer (providers), Roborazzi screenshots | §14 |
| Build | Gradle (Kotlin DSL), version catalog; `minSdk 26`, `targetSdk 36`, `compileSdk 36` | §5.4 |

Each library beyond AndroidX/Kotlin standard gets a one-line reason in `docs/decisions/` (`INV-R7`).

### 7.3 Package Structure

```
meusinvestimentos/
├── domain/src/main/kotlin/com/kodetech/investimentos/domain/
│   ├── money/        # Money (BigDecimal), rounding, formatting helpers (pt-BR)
│   ├── calendar/     # BusinessCalendar: DU counting, national holidays, B3 sessions
│   ├── assets/       # AssetClass, IncomeProfile, ValuationMethod, catalog defaults
│   ├── entries/      # Entry types, validation (no future dates, no overselling)
│   ├── valuation/    # VariableIncome, IndexerCurve (CDI/Selic/IPCA/PRE), Savings, FundQuota, Manual
│   ├── yield/        # Monthly yield, income received, income-profile observation
│   └── portfolio/    # Totals, allocation, last-session change
├── data/src/main/kotlin/com/kodetech/investimentos/data/
│   ├── db/           # Room entities, DAOs, migrations, SQLCipher factory
│   ├── market/       # B3CotahistProvider, BcbSgsProvider, CvmFundProvider, MercadoBitcoinProvider, DailyUpdate
│   ├── security/     # KeystoreCipher, token store
│   ├── backup/       # encrypted backup/restore
│   └── export/       # PDF and CSV writers
└── app/src/main/kotlin/com/kodetech/investimentos/
    ├── ui/theme/     # tokens (generated from investimentos-tokens.json), Inter, Lucide
    ├── ui/carteira/  ui/ativos/  ui/rendimentos/  ui/historico/  ui/cotacoes/
    ├── ui/lancamento/  ui/ajustes/  ui/onboarding/  ui/lock/
    ├── widget/       # RemoteViews widget
    └── work/         # MarketUpdateWorker, CloseUpdateWorker, FundQuotaWorker
```

### 7.4 Cross-Cutting Rules

- `INV-BR-01`: **Money** is `java.math.BigDecimal`. Amounts in R$ are stored with scale 2; quantities with scale 8 (crypto and fractional shares); prices and quotas with scale 8; rates and factors are computed with `MathContext(34)` and rounded `HALF_EVEN` to 2 decimals **only** when a value is displayed or stored as an amount. `Double` or `Float` for money is a defect.
- `INV-BR-02`: **Time.** Dates that mean a calendar day (entry dates, quote dates, indicator dates) are `LocalDate` in `America/Sao_Paulo`; instants (`criadoEm`, `fetchedAt`) are UTC. All business code reads an injected `Clock`. Market rules use Brasília time even if the phone is set to another zone.
- `INV-BR-03`: **Entries are the source of truth.** Positions, costs, values, results, monthly yields and totals are always computed from entries plus cached market data, never stored as numbers the user could see out of sync. Any change to an entry recomputes every screen at once.
- `INV-BR-04`: **Offline first.** Every screen opens and calculates without internet, using the last cached market data, and says how old it is (`INV-BR-43`).
- `INV-BR-05`: **Encrypted at rest.** The Room database is encrypted with SQLCipher using a random 256-bit key generated on first start; the key is stored only wrapped by an Android Keystore key. Platform backup is disabled (`android:allowBackup="false"` and data-extraction rules that exclude everything), so the database never goes to a cloud backup unencrypted.
- `INV-BR-06`: **Network allow-list.** The app talks only to `bvmf.bmfbovespa.com.br`, `api.bcb.gov.br`, `dados.cvm.gov.br` and `api.mercadobitcoin.net`, over HTTPS (cleartext disabled in the network security config; if a source turns out to serve a file only over HTTP, that is recorded and decided in P3, never silently allowed). An OkHttp interceptor rejects any other host. Requests carry only a file name, series code, date range or crypto pair; never quantities, values, keys, accounts or any user identifier (D8).

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-01-01` | `INV-BR-01` | Given entries of R$ 0,10 and R$ 0,20, when summed and formatted, then "R$ 0,30"; a lint rule rejects `Double`/`Float` in `domain/money`, `valuation`, `yield`, `portfolio`. |
| `INV-T-02-01` | `INV-BR-02` | Given the phone's zone set to `Europe/Lisbon` and the injected clock at 2026-12-16T01:30Z (22:30 in Brasília on 15/12), then "hoje" in the app is 15/12/2026. |
| `INV-T-03-01` | `INV-BR-03` | Given a purchase edited from 10 to 12 shares, then the asset list, summary, monthly yield and widget all show the new values without restart. |
| `INV-T-05-01` | `INV-BR-05` | Given a database file copied off a test device, when opened with plain SQLite, then it fails to open; and the manifest has `allowBackup=false` and exclusion rules. |
| `INV-T-06-01` | `INV-BR-06` | Given a request built for `example.com`, then the interceptor rejects it; given any provider request in MockWebServer, then its URL and headers contain no quantity, amount or device identifier. |

### 7.5 Business-Day Calendar

- `INV-BR-07`: **Dias úteis** are weekdays that are not national bank holidays. National holidays are computed by rule for any year: 1/1, Carnaval (Monday and Tuesday, Easter − 48 and − 47), Sexta-feira Santa (Easter − 2), 21/4, 1/5, Corpus Christi (Easter + 60), 7/9, 12/10, 2/11, 15/11, 20/11 (Consciência Negra, national since 2024) and 25/12, plus an override table in code for changes decreed later. Business days between two dates count the days **after** the start and **up to and including** the end.
- `INV-BR-08`: **B3 sessions** are business days except 24/12 and 31/12 (no trading). The time of the daily update is configuration (`market.dailyRun` 21:30 Brasília time, after the B3 publishes the day's file), not hard-coded logic.

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-07-01` | `INV-BR-07` | Given 2027, then the holidays include 08/02, 09/02 (Carnaval), 26/03 (Sexta-feira Santa) and 27/05 (Corpus Christi), and there are **251** business days from 31/12/2026 (exclusive) to 31/12/2027 (inclusive). |
| `INV-T-07-02` | `INV-BR-07` | Given 16/12/2026 to 15/01/2027, then 20 business days (25/12 and 01/01 excluded). |
| `INV-T-08-01` | `INV-BR-08` | Given 24/12/2026 (a Thursday), then it is a business day but not a B3 session. |

---

## 8. Domain Model

English entity names; pt-BR labels in the UI. Every entity has `id` (UUID generated on the phone), `criadoEm`, `atualizadoEm`. No entity has a user identifier: there is one user.

| Entity | Main fields | Notes |
|---|---|---|
| `Asset` | `classe`, `nome` (as typed, ≤ 60 chars), `codigo` (normalized ticker, fund CNPJ, or free key), `valuationMethod`, `quoteSymbol?`, `indexador?` (`CDI`/`SELIC`/`IPCA`/`PRE`), `taxa?`, `vencimento?`, `emissor?`, `cupom?` (`NONE`/`SEMIANNUAL`), `incomeProfileDeclared`, `notes?`, `arquivado` | §9. `codigo` unique per class |
| `Entry` (Lançamento) | `assetId`, `data`, `tipo` (`COMPRA`/`VENDA`/`APLICACAO`/`RESGATE`/`PROVENTO`/`AJUSTE_SALDO`/`EVENTO`), `subtipoProvento?` (`DIVIDENDO`/`JCP`/`RENDIMENTO`/`JUROS`/`AMORTIZACAO`), `subtipoEvento?` (`DESDOBRAMENTO`/`GRUPAMENTO`/`BONIFICACAO`), `fator?`, `quantidade?`, `preco?`, `valor`, `custos?` (fees, added to cost), `notes?`, `origem` (`MANUAL`) | Source of truth (`INV-BR-03`). `criadoEm` orders entries of the same day |
| `PriceHistory` | `symbol`, `source`, `date`, `close`, `fetchedAt` | One row per symbol per session (official close); day change is computed from consecutive rows |
| `IndicatorHistory` | `code` (`CDI_D`/`SELIC_D`/`IPCA_M`/`POUP_195`/`USD_PTAX`/`CDI_AA`), `refDate`, `value`, `fetchedAt` | |
| `FundQuota` | `cnpj`, `date`, `quota` | Only for CNPJs the user holds |
| `DailyFetchLog` | `source` (`B3`/`BCB`/`CVM`/`MB`), `refDate`, `status` (`OK`/`NO_SESSION`/`NOT_PUBLISHED`/`ERROR`), `attempts`, `finishedAt` | Enforces one successful fetch per source per day (`INV-BR-40`) |
| `WidgetSnapshot` | `patrimonio`, `resultado`, `rendeuNoMes`, `proventosMes`, last-session change and date, up to 4 tickers, the last month's patrimônio line, `hideValues` | Built in memory from the encrypted database on each refresh and pushed to the widget; never written to disk |

Settings in DataStore: theme, app lock and relock delay, discreet mode, screenshot protection, unmetered-only fund downloads, widget content. There are no keys, tokens or accounts to store (D8).

---

## 9. Asset Catalog and Income Profiles (`INV-RF01`)

### 9.1 Classes, Valuation and Defaults

The user picks a class and the app fills everything it can. "Rende todo mês?" is answered from this table and refined by what actually happens (§10.6).

| Class (pt-BR) | Identifier the user enters | Valuation method | Default income profile | Shown as |
|---|---|---|---|---|
| Ações | Ticker (PETR4) | `MARKET_QUOTE` | `PAGA_AS_VEZES` | "Paga às vezes" |
| FII | Ticker (KNRI11) | `MARKET_QUOTE` | `PAGA_TODO_MES` | "Paga todo mês" |
| ETF | Ticker (BOVA11) | `MARKET_QUOTE` | `SO_PRECO` | "Só varia de preço" |
| BDR | Ticker (AAPL34) | `MARKET_QUOTE` | `PAGA_AS_VEZES` | "Paga às vezes" |
| Tesouro Direto | Title (Selic 2031, IPCA+ 2035, Prefixado 2029, … with or without semiannual interest), purchase rate | `INDEXER_CURVE` | `RENDE_TODO_DIA` or `PAGA_A_CADA_6_MESES` (with coupon) | "Rende todo dia útil" / "Paga juros a cada 6 meses" |
| CDB, LC | Issuer, indexer and rate, maturity | `INDEXER_CURVE` | `RENDE_TODO_DIA` | "Rende todo dia útil" |
| LCI / LCA | Same | `INDEXER_CURVE` | `RENDE_TODO_DIA` | "Rende todo dia útil" |
| Debêntures, CRI, CRA | Same (+ coupon frequency) | `INDEXER_CURVE` | `RENDE_TODO_DIA` or `PAGA_A_CADA_6_MESES` | per coupon |
| Poupança | Bank name, anniversary from the deposit date | `SAVINGS_RULE` | `RENDE_NO_ANIVERSARIO` | "Rende todo mês, no aniversário" |
| Fundo de investimento | Fund CNPJ (name filled from CVM) | `CVM_QUOTA` | `RENDE_TODO_DIA` (fixed-income funds) / `SO_PRECO` (others) | per fund |
| Cripto | Symbol (BTC), priced in R$ by Mercado Bitcoin | `MARKET_QUOTE` (`[INV-OQ-6]`) | `SO_PRECO` | "Só varia de preço" |
| Outro (previdência, ouro, imóvel, conta remunerada, ativo no exterior…) | Free name | `MANUAL` | chosen by the user | as chosen |

- `INV-BR-09`: **Identifiers are normalized**: tickers to upper case, no spaces or accents ("knri11 " → "KNRI11"); CNPJs to 14 digits with check-digit validation; free names kept as typed for display. A ticker is checked against the latest B3 file the app has, or at the next daily update ("Ticker não encontrado na B3" with the option to save anyway as `MANUAL`).
- `INV-BR-10`: **Every asset always has a current value.** If its method can't produce one (source down, file not yet published, unknown ticker), the app uses the last known price, or the last entry's price, and labels it ("sem cotação", "cotação de 10/12"); a `MANUAL` asset uses its latest balance adjustment. The asset is never shown as R$ 0,00 because data is missing.
- `INV-BR-11`: **The user can override the declared profile** (e.g. an ETF that distributes income every month). The override is shown as "definido por você".

### 9.2 Income Profiles

| Code | pt-BR label | Answer to "Rende todo mês?" |
|---|---|---|
| `PAGA_TODO_MES` | Paga todo mês | Sim — deposita rendimentos todo mês |
| `RENDE_NO_ANIVERSARIO` | Rende todo mês, no aniversário | Sim — o rendimento entra uma vez por mês, no dia do aniversário |
| `RENDE_TODO_DIA` | Rende todo dia útil | Rende sempre, mas não paga: o valor cresce e você recebe ao resgatar |
| `PAGA_A_CADA_6_MESES` | Paga juros a cada 6 meses | Não — paga juros duas vezes por ano |
| `PAGA_AS_VEZES` | Paga às vezes | Às vezes — paga quando a empresa distribui lucros |
| `SO_PRECO` | Só varia de preço | Não paga — o resultado vem da cotação |

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-09-01` | `INV-BR-09` | Given "knri11 " typed, then the asset code is "KNRI11"; given CNPJ "11.111.111/1111-11" with a wrong check digit, then "CNPJ inválido". |
| `INV-T-10-01` | `INV-BR-10` | Given a FII with no cached quote and a purchase at R$ 150,00, when the provider fails, then its value uses R$ 150,00 and shows "sem cotação". |
| `INV-T-11-01` | `INV-BR-11` | Given an ETF declared `PAGA_TODO_MES` by the user, then its detail shows "Paga todo mês · definido por você". |

---

## 10. Features

### 10.1 Feature Index

| § | Feature | RF | Phase |
|---|---|---|---|
| 10.2 | Onboarding, app lock | INV-RF02 | P2 |
| 10.3 | Entries (register, edit, delete) | INV-RF03 | P2 |
| 10.4 | Valuation — variable income | INV-RF04 | P4 |
| 10.5 | Valuation — fixed income, savings, funds, manual | INV-RF05 | P4 |
| 10.6 | Monthly yield and income profile | INV-RF06 | P5 |
| 10.7 | Daily market update | INV-RF07 | P3 |
| 10.8 | Portfolio summary and allocation | INV-RF08 | P4 |
| 10.9 | Assets list and detail | INV-RF09 | P4 |
| 10.10 | Charts | INV-RF10 | P6 |
| 10.11 | History | INV-RF11 | P2 |
| 10.12 | Quotes and help | INV-RF12 | P3 |
| 10.13 | Home-screen widget | INV-RF13 | P8 |
| 10.14 | Export, backup and restore | INV-RF14 | P7 |
| 10.15 | Privacy and security settings | INV-RF15 | P2, P9 |

### 10.2 Onboarding and App Lock (`INV-RF02`)

Three short screens on first start, each skippable except the first. **No login, sign-up, e-mail or key is ever asked** (D8):

1. "Seus dados ficam só no seu celular" — what the app does, what it doesn't (no bank access, no account, no recommendations), and "Os valores são atualizados uma vez por dia, depois do fechamento da bolsa, com dados oficiais da B3 e do Banco Central"; link to the privacy notice.
2. **Proteção** — "Usar biometria ou PIN do celular para abrir o app" (on by default).
3. **Primeiro investimento** — opens the new-entry form, or "Restaurar backup" (§10.14).

- `INV-BR-12`: **App lock.** When on, the app asks for `BiometricPrompt` (strong biometrics or the device PIN/pattern/password) on cold start and after it has been in the background longer than the relock delay (default 1 minute; options: imediatamente, 1, 5, 15 minutos). The app never stores its own PIN. If the device has no screen lock, the option explains that one must be set in Android first.
- `INV-BR-13`: **Screen protection.** `FLAG_SECURE` is on by default, so app screens don't appear in screenshots, screen recordings or the recent-apps preview. The user can turn it off in Ajustes › Privacidade (`[INV-OQ-13]`).

| ID | Requirement |
|---|---|
| INV-RF02.1 | Onboarding as above; it never asks for name, e-mail, CPF or any account. |
| INV-RF02.2 | Lock screen with the app icon and "Desbloquear"; the content behind it is never drawn before authentication. |

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-12-01` | `INV-BR-12` | Given lock on and relock 1 min, when the app returns after 30 s, then no prompt; after 90 s, then the prompt appears and no portfolio content is composed before success. |
| `INV-T-13-01` | `INV-BR-13` | Given defaults, then every activity window has `FLAG_SECURE`; given the setting off, then none has it. |

### 10.3 Entries (`INV-RF03`)

| Class | Entries | Required fields |
|---|---|---|
| Ações, FII, ETF, BDR, Cripto | Compra, Venda | Asset, date, quantity, price per unit; total optional (default quantity × price); fees optional |
| Ações, FII, ETF, BDR | Provento | Asset, payment date, kind (dividendo, JCP, rendimento, amortização), amount received |
| CDB, LC, LCI, LCA, Debêntures, CRI, CRA, Tesouro | Aplicação, Resgate, Provento (juros/cupom, amortização) | Asset, date, amount; indexer, rate and maturity on the asset |
| Poupança | Depósito (aplicação), Retirada (resgate) | Asset, date, amount |
| Fundo | Aplicação, Resgate | Asset, date, amount; quotas optional (computed from the CVM quota of that date, `INV-BR-32`) |
| Any `INDEXER_CURVE`, `SAVINGS_RULE`, `CVM_QUOTA`, `MANUAL` asset | Ajuste de saldo ("Saldo informado pelo banco") | Asset, date, balance |
| Ações, FII, ETF, BDR | Evento: desdobramento, grupamento, bonificação | Asset, date, factor (e.g. 1 → 10) or shares received (`INV-BR-19a`) |

- `INV-BR-14`: **Validation.** Dates in the future are refused ("A data não pode ser futura"). Quantity, price and amounts must be greater than zero. Date defaults to today (`INV-BR-02`).
- `INV-BR-15`: **No overselling.** A sale with more units than held **on that date**, or a withdrawal larger than the estimated value on that date, is refused with the available amount ("Você tem 8 cotas de KNRI11 em 12/12/2026"). The check runs on the whole timeline, so editing or deleting an earlier purchase that would make a later sale invalid is refused and names the sale.
- `INV-BR-16`: **Autocomplete.** The asset field suggests existing assets; choosing one fills class, indexer, rate and maturity.
- `INV-BR-17`: **Delete with undo.** Deleting asks for confirmation inside the app, then shows a snackbar "Lançamento excluído · Desfazer" for 5 seconds; undo restores it exactly. Editing reopens the same form, filled.
- `INV-BR-18`: **Zeroed assets** (all sold or withdrawn) leave the assets list but keep their entries in History and in past months' yields; "Mostrar encerrados" shows them.

| ID | Requirement |
|---|---|
| INV-RF03.1 | Floating "+" on every tab opens "Novo lançamento": class first (grid of large icon tiles), then the form for that class. |
| INV-RF03.2 | From an asset's detail, "+ Lançamento" opens the form pre-filled with that asset. |

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-14-01` | `INV-BR-14` | Given tomorrow's date, then saving is refused with the message. |
| `INV-T-15-01` | `INV-BR-15` | Given 10 KNRI11 bought on 01/12, when selling 12 on 05/12, then refused naming 10 available. |
| `INV-T-15-02` | `INV-BR-15` | Given a sale of 8 on 10/12, when the 01/12 purchase of 10 is deleted, then refused naming the 10/12 sale. |
| `INV-T-17-01` | `INV-BR-17` | Given a deleted entry, when "Desfazer" is tapped within 5 s, then the entry, its `id` and every total are restored. |
| `INV-T-18-01` | `INV-BR-18` | Given an asset fully sold in November, then it is absent from Ativos, present in History and in November's yield. |

### 10.4 Valuation — Variable Income (`INV-RF04`)

These rules come from the source draft, unchanged.

- `INV-BR-19`: For each asset, entries are processed in date order (and `criadoEm` within a day), accumulating `qtd`, `custo`, `realizado`, `proventos`:
  1. **Compra:** `qtd += quantidade`; `custo += valor + custos`.
  2. **Venda:** `q = quantidade` (overselling is already refused, `INV-BR-15`); `precoMedio = custo ÷ qtd`; `realizado += (valor − custos) − precoMedio × q`; `custo −= precoMedio × q`; `qtd −= q`.
  3. **Provento:** `proventos += valor`.
- `INV-BR-19a`: **Corporate events.** The B3 file's prices are **not adjusted** for splits, reverse splits or bonus shares, so the user records them: a split or reverse split multiplies `qtd` by the factor and leaves `custo` unchanged; a bonus adds the shares received at the cost per share the company announced (entered by the user; zero if none). When a held ticker's close moves more than 40% between two sessions, the asset shows "Variação muito grande — houve desdobramento ou grupamento?" with "Registrar evento".
- `INV-BR-20`: **Current price** = latest official close stored; else the last entry's price ("sem cotação", `INV-BR-10`). `valorAtual = qtd × precoAtual`; `precoMedio = custo ÷ qtd`.
- `INV-BR-21`: `resultado = valorAtual − custo + proventos + realizado`; `resultado% = resultado ÷ (custo + custo baixado em vendas)` when the asset has sales, else `÷ custo`.
- `INV-BR-22`: **Change in the last session.** `varPregao = (close of the last session ÷ close of the session before − 1) × 100`, from `PriceHistory`; in R$, `valorAtual × varPregao ÷ (100 + varPregao)` (the source draft's formula). Shown as "Último pregão (15/12)", never as "hoje", because the app has no intraday prices (D9). On the first update after install, the app also downloads the previous session's file once so the change exists from day one.

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-19-01` | `INV-BR-19` | Buy 10 at R$ 100 and 10 at R$ 120, sell 5 at R$ 130 → average price R$ 110,00, realized R$ 100,00, 15 shares left with cost R$ 1.650,00. |
| `INV-T-20-01` | `INV-BR-20`, `INV-BR-21` | 10 KNRI11 at R$ 150,00 and quote R$ 146,47 → value R$ 1.464,70, average price R$ 150,00, result −R$ 35,30; with R$ 11,00 of proventos → −R$ 24,30. |
| `INV-T-22-01` | `INV-BR-22` | Value R$ 1.464,70 and session change −1,20% → −R$ 17,79. |
| `INV-T-22-02` | `INV-BR-22` | Closes of R$ 148,25 and R$ 146,47 on consecutive sessions → session change −1,20%. |
| `INV-T-19a-01` | `INV-BR-19a` | 100 shares with cost R$ 4.000,00 and a 1 → 4 split → 400 shares, cost R$ 4.000,00, average price R$ 10,00. |

### 10.5 Valuation — Fixed Income, Savings, Funds, Manual (`INV-RF05`)

- `INV-BR-23`: **Lots.** Each application is a lot that grows from its date. A withdrawal first computes the asset's value `V` on that date; the fraction `f = min(1, valor ÷ V)` is removed **from every lot proportionally**; `custo baixado = custo × f`; `realizado += valor − custo baixado`. (Source draft rule, applied per lot.)
- `INV-BR-24`: **Balance adjustment** ("Saldo informado pelo banco") replaces all lots with one lot of that balance on that date; cost is unchanged; estimation restarts from it. The asset then shows "ajustado em dd/MM".
- `INV-BR-25`: **CDI and Selic (post-fixed).** A lot applied on date `D` is worth, on date `T`, `valor × Π (1 + r_d × p)` over each business day `d` with `D ≤ d < T`, where `r_d` is the published daily rate of day `d` (SGS 12 for CDI, SGS 11 for Selic, as a fraction) and `p` the percentage of the index (110% → 1,10). For Selic titles with a spread, the daily factor is `(1 + r_d) × (1 + spread)^(1/252)`. Days whose rate is not yet published use the latest published rate and make the value "estimado".
- `INV-BR-26`: **Prefixado.** `valor × (1 + taxa)^(DU/252)`, with `DU` the business days from `D` to `T` (`INV-BR-07`).
- `INV-BR-27`: **IPCA+.** `valor × F_ipca × (1 + taxa)^(DU/252)`, where `F_ipca` multiplies, for each calendar month touched by the period, `(1 + ipca_m)^(DU in the period within m ÷ DU of m)`. Months whose IPCA is not yet published use the latest published monthly IPCA, and the value is "estimado".
- `INV-BR-28`: **Coupons.** For assets with `cupom = SEMIANNUAL`, interest paid is recorded as a `PROVENTO (JUROS)` entry; the curve value drops by the same amount on that date. The app suggests the entry on each coupon date (`INV-BR-38`).
- `INV-BR-29`: **Gross values.** Every curve value is before income tax, IOF and fees, and every screen that shows it says "estimado, bruto" (`INV-BR-60`).
- `INV-BR-30`: Tesouro Direto titles are valued **on the curve** with the contracted rate the user enters (`[INV-OQ-4]`); the detail says "Valor na curva. O preço para vender antes do vencimento pode ser diferente."
- `INV-BR-31`: **Poupança.** Each deposit earns on its monthly anniversary: on each anniversary date `a`, the deposit's balance is multiplied by `(1 + s_a)` where `s_a` is SGS 195 for date `a`. Deposits made on days 29, 30 or 31 have their anniversary on day 1 of the following month. Between anniversaries the balance does not change. Withdrawals take from the most recent deposits first (common bank practice; `[INV-OQ-16]`).
- `INV-BR-32`: **Funds.** `valorAtual = cotas × quota(latest CVM date)`. On an application, `cotas = valor ÷ quota(date)` unless the user typed the quotas (funds with D+1 or later conversion may differ; the user can edit). The fund is matched by the CNPJ of the fund or class as published in the Informe Diário.
- `INV-BR-33`: **Manual.** `MANUAL` assets are worth their latest balance adjustment (or applications minus withdrawals if none). The app reminds the user to update a manual value older than 30 days ("Atualize o valor de Previdência XP — último em 10/11").

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-23-01` | `INV-BR-23` | Given lots of R$ 1.000 and R$ 3.000 now worth R$ 1.100 and R$ 3.100, when R$ 2.100 is withdrawn, then `f = 0,5`, lots become R$ 550 and R$ 1.550, cost drops by R$ 2.000 and realized rises by R$ 100. |
| `INV-T-24-01` | `INV-BR-24` | Given a CDB estimated at R$ 1.050, when "saldo informado" R$ 1.047,30 on that date, then the value is R$ 1.047,30 and later growth starts from it. |
| `INV-T-25-01` | `INV-BR-25` | Given a synthetic daily CDI equal to 13,65% a.a. (`(1,1365)^(1/252) − 1` per day) for 252 business days, R$ 1.000 at 100% do CDI → **R$ 1.136,50**; at 110% → **R$ 1.151,13**. |
| `INV-T-25-02` | `INV-BR-25` | Given the rate of yesterday not yet published, then the value uses the last rate and is labeled "estimado". |
| `INV-T-26-01` | `INV-BR-26` | R$ 1.000 prefixado at 12,5% a.a. after 126 business days → **R$ 1.060,66**. |
| `INV-T-27-01` | `INV-BR-27` | R$ 1.000 at IPCA + 6,5% over two full months with IPCA 0,40% and 0,50% and 42 business days → **R$ 1.019,67**. |
| `INV-T-31-01` | `INV-BR-31` | R$ 1.000 deposited 10/11/2026 and SGS 195 for 10/12/2026 = 0,6000% → R$ 1.000,00 on 09/12 and **R$ 1.006,00** on 10/12. |
| `INV-T-31-02` | `INV-BR-31` | A deposit on 30/01/2027 has its first anniversary on 01/03/2027. |
| `INV-T-32-01` | `INV-BR-32` | Given R$ 5.000 applied when the quota was R$ 2,50000000 and the latest quota R$ 2,53125000, then 2.000 quotas worth R$ 5.062,50. |

### 10.6 Monthly Yield and Income Profile (`INV-RF06`) — the owner's main question

- `INV-BR-34`: **Value at a past date.** The value of any asset at the end of any past day is computed from the entries up to that day and the cached price, quota or indicators of that day (or the nearest earlier day). This is why prices and indicators are stored as history (`PriceHistory`, `IndicatorHistory`). Indicator history (BCB series) is fetched for the whole range the user's oldest entry needs, in the daily update's single request per series. B3 prices exist from the first daily update on; for earlier months, the user can tap "Completar histórico" once, which downloads the B3 monthly files (`COTAHIST_M<MMAAAA>.ZIP`, last 12 months) for the months needed, on an unmetered network, and keeps only the user's tickers. This is the only download outside the daily update, and only by the user's tap (`[INV-OQ-19]`). A month without enough data is marked "parcial".
- `INV-BR-35`: **Monthly yield.** For asset `a` and calendar month `m`:
  - `V_ini` = value at the end of the previous month (0 if the asset didn't exist);
  - `V_fim` = value at the end of `m`, or now for the current month;
  - `Aportes` = purchases and applications in `m` (including fees); `Retiradas` = sales and withdrawals in `m` (net amounts);
  - `Proventos` = income received in `m`;
  - **`Rendimento (R$) = V_fim − V_ini − Aportes + Retiradas + Proventos`**;
  - **`Rendimento (%) = Rendimento ÷ (V_ini + Aportes)`**, shown as "—" when the base is zero.

  The portfolio's monthly yield is the sum of the assets' R$ yields, with % over the sum of their bases. The split is also shown: "Valorização" (price or accrual) and "Proventos".
- `INV-BR-36`: **Price movement.** For market-quoted assets the detail shows the price change **in the last session**, **in the month** (last close of the previous month → last close), and **since purchase** (average price → last close), each in R$ and %, with sign.
- `INV-BR-37`: **Observed income profile.** For assets that distribute income, the app looks at the last 6 complete months of `PROVENTO` entries: income in at least 5 of them → "Pagou em 5 dos últimos 6 meses" and observed profile `PAGA_TODO_MES`; 1 to 4 → `PAGA_AS_VEZES`; none for a FII that has been held for 3+ complete months → a notice "Sem rendimentos registrados nos últimos 3 meses — confira se faltou lançar ou se o fundo parou de pagar". When observed and declared profiles differ, the detail shows both.
- `INV-BR-38`: **Income reminders.** Income is entered by the user (§5.3: no key-free dividend source).
  - For each asset with profile `PAGA_TODO_MES` (declared or observed) that has no income entry in the current month by the 20th, the Rendimentos tab shows "KNRI11 costuma pagar todo mês. Já recebeu em dezembro?" with "Lançar provento" (form pre-filled with the asset, the payment date today and the last amount per share × current quantity as a suggestion the user can edit) and "Não pagou este mês".
  - Coupon dates of `SEMIANNUAL` fixed-income assets produce the same card (`INV-BR-28`).
  - Nothing is ever recorded without the user's confirmation.

| ID | Requirement |
|---|---|
| INV-RF06.1 | **Rendimentos** tab: month selector (default current month, swipe for previous); headline "Em dezembro sua carteira rendeu + R$ 182,40 (+ 0,92%)" with "até o pregão de 15/12"; split Valorização / Proventos; list of assets sorted by yield in R$, each with its profile badge, R$ and % with sign; reminder cards on top. |
| INV-RF06.2 | Asset detail: yields of the last 12 months (chart, §10.10) and the table month by month. |
| INV-RF06.3 | "Rende todo mês?" line on every asset card: profile label, declared and observed. |

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-35-01` | `INV-BR-35` | 10 KNRI11 worth R$ 1.500,00 at the end of November and R$ 1.464,70 at the end of December, R$ 11,00 received in December, no trades → yield −R$ 24,30 (−1,62%), valorização −R$ 35,30, proventos +R$ 11,00. |
| `INV-T-35-02` | `INV-BR-35` | Given 5 more KNRI11 bought on 10/12 for R$ 740,00 and an end value of R$ 2.197,05 → yield = 2.197,05 − 1.500,00 − 740,00 + 11,00 = −R$ 31,95; base R$ 2.240,00; −1,43%. |
| `INV-T-35-03` | `INV-BR-35` | Given the poupança of `INV-T-31-01`, then December's yield is +R$ 6,00 and November's is R$ 0,00. |
| `INV-T-34-01` | `INV-BR-34` | Given a purchase dated 5 months ago and only 3 months of price history available, then the two oldest months are marked "parcial". |
| `INV-T-37-01` | `INV-BR-37` | Given an ETF with income entries in 5 of the last 6 months, then "Pagou em 5 dos últimos 6 meses" and observed `PAGA_TODO_MES`. |
| `INV-T-38-01` | `INV-BR-38` | Given a `PAGA_TODO_MES` FII with 10 shares, a November income of R$ 1,10 per share and no December income by 20/12, then the reminder appears on 20/12 with R$ 11,00 pre-filled; it disappears once a December income entry exists or "Não pagou este mês" is tapped. |

### 10.7 Daily Market Update (`INV-RF07`)

- `INV-BR-39`: **One update a day, after the close** (D9). WorkManager schedules one run at `market.dailyRun` (21:30 Brasília) every day, with a network constraint. The run fetches, **only for the assets the user holds** (D10):
  1. **B3:** on B3 session days, the day's `COTAHIST_D` file, if the user holds any B3-listed asset; the app reads it as a stream, keeps the closing price (`PREULT`, adjusted by `FATCOT`) of the user's tickers in the regular lot market (`TPMERC 010`; fractional-market tickers ending in "F" map to the base ticker), and discards the file;
  2. **Banco Central:** one request per series the user's assets need (CDI, Selic, IPCA, poupança), each covering the dates still missing;
  3. **CVM:** the current month's fund file, if the user holds a fund (`INV-BR-44`);
  4. **Mercado Bitcoin:** one request with the user's crypto pairs, if any.
  Then it recomputes the portfolio, the monthly yield and the widget.
- `INV-BR-40`: **At most one successful fetch per source per day.** `DailyFetchLog` records each source's result for the reference date. A source that succeeded (or returned "no session" on a weekend or holiday) is not called again that day. A source that failed or whose file is not yet published (404 on a session day) is retried at most twice: at 23:30 and at 07:00 the next morning (still for the same reference date). If the phone was off or the run did not happen, the update runs when the app is opened. "Atualizar agora" (pull to refresh) only runs sources still pending for the day; when everything is done it says "Já atualizado com o fechamento de 15/12. Próxima atualização: hoje, depois das 21h30."
- `INV-BR-41`: **No intraday data.** The app never fetches prices during the session (D9). Every price on screen is an official close and says which session it is from.
- `INV-BR-42`: **Validation.** Every value must be a finite number, prices and quotas > 0, and dates not in the future; an invalid value is discarded and the previous one kept. A B3 file whose trailer record count doesn't match is discarded and retried. BCB queries always send a date range (§5.3). Source errors never block the UI.
- `INV-BR-43`: **Freshness.** Each asset shows the date of its price ("Fechamento de 15/12"). A price older than 3 B3 sessions shows "cotação desatualizada". Weekends and holidays show the last session's prices normally.
- `INV-BR-44`: **Fund quotas.** The CVM monthly file is downloaded only if the user holds a fund, by the daily update, **on unmetered networks only** by default (setting "Baixar cotas de fundos também no 4G/5G", with the note that the file has several MB). The file is streamed and only the CNPJs held are kept; the file itself is deleted.
- `INV-BR-44a`: **Data use.** A day with B3 assets costs about 600 KB (one file); a day without B3 assets downloads no B3 file. The app never downloads anything for assets the user doesn't hold, and stops all updates when the user holds nothing.

| ID | Requirement |
|---|---|
| INV-RF07.1 | Ajustes › Atualização: time of the daily update (read-only, "Todos os dias, depois das 21h30"), last update per source with its result, mobile-data option for funds, "Completar histórico" (`INV-BR-34`). |

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-39-01` | `INV-BR-39` | Given a portfolio with only a CDB at 110% do CDI, when the daily run executes, then it calls only BCB series 12 and downloads no B3, CVM or crypto data. |
| `INV-T-39-02` | `INV-BR-39` | Given the recorded COTAHIST fixture and held tickers KNRI11 and PETR4 (and one zeroed asset, VALE3), then exactly the closes of KNRI11 and PETR4 are stored, with `FATCOT` applied, and nothing else from the file is kept. |
| `INV-T-40-01` | `INV-BR-40` | Given the B3 file fetched successfully at 21:30, when the user pulls to refresh at 22:00, then no B3 request is made and the "Já atualizado" message shows. |
| `INV-T-40-02` | `INV-BR-40` | Given a 404 for the session's file at 21:30, then retries happen at 23:30 and 07:00 only; a 404 at all three marks the day `NOT_PUBLISHED` and the prices stay at the previous session, labeled. |
| `INV-T-40-03` | `INV-BR-40` | Given a Saturday, then the B3 source is logged `NO_SESSION` without any request. |
| `INV-T-42-01` | `INV-BR-42` | Given a B3 file with a wrong trailer count or a price of 0, then the previous prices are kept. |
| `INV-T-43-01` | `INV-BR-43` | Given a price dated 4 sessions ago, then the asset shows "cotação desatualizada". |
| `INV-T-44-01` | `INV-BR-44` | Given a fund held and a metered network, then no CVM download happens; on an unmetered network it happens once that day and only the held CNPJ rows are stored. |

### 10.8 Portfolio Summary and Allocation (`INV-RF08`)

| Indicator | Calculation |
|---|---|
| Patrimônio hoje | Sum of current values |
| Investido | Sum of costs |
| Resultado | Sum of results; % = resultado ÷ (investido + custo baixado em vendas), the portfolio form of `INV-BR-21` (owner decision 17/12/2026) |
| Rendeu no mês | `INV-BR-35`, current month |
| Proventos | This month and last 12 months |
| Bolsa no último pregão | Sum of session changes in R$; % = variação ÷ (valor da renda variável − variação) |
| Alocação | Value of each class ÷ patrimônio |

- `INV-BR-45`: The Carteira tab opens with the headline "Você tem R$ 12.480,35 investidos" and one line "Rendeu + R$ 182,40 este mês" (or "Está R$ 35,10 abaixo do que você aplicou" when the total result is negative). When the variable-income part is negative, the reminder "A parte em bolsa só vira perda se você vender." appears under it. The pencil in the top bar (Carteira only) unlocks an organizing mode: the sections (Resumo, Indicadores do mês, Evolução do patrimônio, Alocação por tipo, Alocação por classe) become a list to drag up or down, also by the TalkBack actions "Mover para cima" / "Mover para baixo"; the check icon locks it again. The order is saved on the device (not in the backup); the reminders stay on top. Added 2026-12-19.

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-45-01` | `INV-BR-45` | Given a portfolio whose variable-income result is −R$ 35,30, then the reminder is visible; given a positive one, then it is not. |
| `INV-T-P4-01` | totals | Given the seeded portfolio (§14.3), then every indicator equals an independent calculation in the test. |

### 10.9 Assets List and Detail (`INV-RF09`)

| ID | Requirement |
|---|---|
| INV-RF09.1 | **Ativos** tab: one card per held asset — name and class badge; value now; result R$ and % with sign; last-session change (market assets) or "Rende todo dia útil" (curve assets); income profile line; freshness. Sort: value, result, last-session change, name. Filter by class. |
| INV-RF09.2 | Fixed-income cards show amount applied, rate ("110% do CDI", "IPCA + 6,50%", "12,50% a.a."), maturity, and value "estimado". |
| INV-RF09.3 | **Detail:** header with value and result; price movement (`INV-BR-36`); price chart (market assets) or value chart (others); monthly yields; position facts (quantity, average price, cost, proventos, realized); all entries of the asset; "+ Lançamento"; "Editar ativo" (rate, indexer, maturity, declared profile); "Ajustar saldo". |

### 10.10 Charts (`INV-RF10`)

All charts follow §11.3. Each has a hover/tap tooltip with exact values and an accessible table view ("Ver como tabela").

| Chart | Where | Form |
|---|---|---|
| Evolução do patrimônio | Carteira | Line: Patrimônio and Investido over time (1M, 6M, 1A, Tudo), legend and labels at line ends |
| Rendimento por mês | Rendimentos, asset detail | Bars per month around a zero line; positive and negative bars use the up/down tokens and every bar's value carries its sign |
| Proventos por mês | Rendimentos | Bars per month, stacked by asset (up to 7 assets + "Outros") |
| Alocação | Carteira | One horizontal stacked bar with the class list below (class, %, R$), not a pie |
| Cotação | Asset detail | Line of closing prices with the average purchase price as a dashed reference line |

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-P6-01` | §10.10 | Given each chart, then TalkBack reads its title and summary, and "Ver como tabela" shows the same numbers. |
| `INV-T-P6-02` | §10.10 | Given the seeded portfolio, then screenshots of every chart in light and dark match the approved references. |

### 10.11 History (`INV-RF11`)

| ID | Requirement |
|---|---|
| INV-RF11.1 | **Histórico** tab: all entries, newest first, grouped by month, each with date, type, asset, detail ("10 × R$ 150,00") and amount with sign (out of the pocket "−", into the pocket "+"). |
| INV-RF11.2 | Filters by asset, class, entry type and month; search by asset name. |
| INV-RF11.3 | Tap edits (`INV-BR-17`); swipe deletes with confirmation and undo. |

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-P2-01` | §10.11 | Given 1.000 entries, then History scrolls without dropped frames on the reference device and filters apply in < 200 ms. |

### 10.12 Quotes and Help (`INV-RF12`)

| ID | Requirement |
|---|---|
| INV-RF12.1 | **Cotações** tab: the user's own assets with their last close and session change, and only the indicators their assets use (e.g. CDI a.a. if they hold a CDI asset; IPCA 12 months if they hold an IPCA+ asset; poupança this month if they hold savings) — nothing the user didn't enter (D10); date of the last update per source; "Atualizar agora" (`INV-BR-40`). |
| INV-RF12.2 | **Como ler** (Ajuda), reached from Cotações and Ajustes: plain-language definitions of every glossary term in §6, the difference between a paper loss and a realized loss, what "estimado, bruto" means, how monthly yield is calculated, and the notice in `INV-BR-60`. |

### 10.13 Home-Screen Widget (`INV-RF13`)

- `INV-BR-46`: Four widgets. **Small** (2×1): patrimônio without cents and this month's yield in %. **Medium** (4×2): the date of the data (the last session), patrimônio, the all-time result in R$ and %, a line of patrimônio over the last month (drawn as an image, since RemoteViews cannot draw paths; never amounts), and three chips: this month in %, the last session in %, this month's income. **Large** (4×3): the medium plus up to 4 held tickers with their last-session change, largest position first (`[INV-OQ-12]`). **Alocação e bolsa** (4×2): patrimônio with the all-time result in %, the allocation bar by kind of investment (an image stretched to the width, with the three largest kinds and their % written below it), and the same 4 tickers. Each widget has a preview image in the picker (`android:previewImage`, rendered from the real layout with fictitious data). Amended 2026-12-18 and 2026-12-19. Tapping opens the app on Carteira (behind the lock, if on). The widget reads only `WidgetSnapshot`, refreshed after the daily update and each entry change.
- `INV-BR-47`: **Discreet mode applies to the widget.** With discreet mode on, the widget shows "R$ •••••" and percentages only. A separate setting "Mostrar valores no widget" (default on) lets the user hide amounts on the home screen while keeping them in the app.

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-46-01` | `INV-BR-46` | Given an entry saved, then the widget shows the new patrimônio within 5 s. |
| `INV-T-47-01` | `INV-BR-47` | Given discreet mode on, then the widget's rendered text contains no digit after "R$". |

### 10.14 Export, Backup and Restore (`INV-RF14`)

- `INV-BR-48`: **PDF reports** (A4, Inter, KodeTech light tokens, generated on the phone):
  - **Relatório do mês:** headline numbers, allocation, monthly yield per asset, proventos received, the evolution chart, entries of the month.
  - **Relatório do ano:** month-by-month yield, proventos by asset and month, position at year end.
  - **Extrato de lançamentos:** entries for a chosen period and filter.
  Every page has the app name, the period, the generation date, "Valores de renda fixa são estimativas brutas" and page numbers. No KodeTech user data is involved; the PDF has no owner name unless the user types one in an optional "Nome no relatório" field.
- `INV-BR-49`: **CSV export** of entries, positions, and monthly yields: UTF-8 with BOM, `;` separator, decimal comma, dates `dd/MM/yyyy` (opens correctly in Excel pt-BR).
- `INV-BR-50`: **Where files go.** The user chooses: "Salvar" (Android file picker, Storage Access Framework) or "Compartilhar" (share sheet through a `FileProvider`). Shared files are written to the app's cache and deleted after 1 hour or on the next start. Before the first export the app warns once: "Este arquivo contém seus dados financeiros. Guarde e compartilhe com cuidado."
- `INV-BR-51`: **Encrypted backup.** "Fazer backup" asks for a passphrase (≥ 8 characters, typed twice) and writes one `.mibackup` file: all entities and settings, serialized as JSON, encrypted with AES-256-GCM under a key derived by PBKDF2-HMAC-SHA256 with ≥ 600.000 iterations and a random salt. The screen says plainly that without the passphrase the backup cannot be opened by anyone, KodeTech included.
- `INV-BR-52`: **Restore** asks for the file and passphrase, validates the whole file before touching anything, shows what it contains ("142 lançamentos, 18 ativos, até 15/12/2026"), and on confirmation **replaces** all current data. A failed restore leaves the current data untouched.
- `INV-BR-53`: **Backup reminder.** If no backup was made in 30 days and there are entries, Ajustes and the Carteira tab (once a month) show "Faça um backup: se você trocar ou perder o celular, seus dados só voltam com ele." Since there is no cloud copy (`INV-BR-05`), this reminder is the user's only protection against losing the phone.

| ID | Requirement |
|---|---|
| INV-RF14.1 | Ajustes › Exportar e backup: the three PDFs, the three CSVs, Fazer backup, Restaurar backup, last backup date. |

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-48-01` | `INV-BR-48` | Given the seeded portfolio and December, then the monthly PDF's extracted text contains the headline yield, every asset's yield and the fixed-income notice. |
| `INV-T-49-01` | `INV-BR-49` | Given an amount of 1234.56, then the CSV cell is `1234,56`, the file starts with the UTF-8 BOM and uses `;`. |
| `INV-T-50-01` | `INV-BR-50` | Given a shared PDF, when the injected clock passes 1 hour, then the cache file is gone. |
| `INV-T-51-01` | `INV-BR-51` | Given a backup, then its bytes contain no asset name from the seed; restoring with the right passphrase yields identical data; with a wrong one, "Senha incorreta" and nothing changes. |
| `INV-T-52-01` | `INV-BR-52` | Given a truncated backup file, then restore is refused before any data is deleted. |

### 10.15 Privacy and Security Settings (`INV-RF15`)

- `INV-BR-54`: **No collection.** The app has no account, no analytics, no advertising, no crash-reporting SDK and no remote logging. Its own error log stays on the phone, records only error types, screens and provider names (never amounts, quantities, or asset names), keeps the last 500 lines, and can be exported by the user ("Enviar relatório de erro" opens the share sheet; the user chooses whom to send it to).
- `INV-BR-55`: **Delete everything.** Ajustes › Privacidade › "Apagar todos os dados" asks for confirmation (typing "APAGAR") and the device lock, then deletes the database, its Keystore key, settings and caches, clears the widget, and returns to onboarding. It warns first if no backup exists.
- `INV-BR-56`: **Privacy notice** in the app (Ajustes › Privacidade › "Como seus dados são tratados"), in plain pt-BR: what is stored and where; what goes over the network and to whom (downloads of the B3 and CVM public files, which are the same for everyone; series codes to the Banco Central; crypto pairs to Mercado Bitcoin); what never goes (amounts, quantities, identity — and there is no account anywhere); how to export and delete; KodeTech's contact. The same text, reviewed, is the store's privacy policy (`[INV-OQ-10]`).
- `INV-BR-57`: **Discreet mode.** An eye icon in the top bar hides every amount as "R$ •••••" (percentages remain) until tapped again; the choice persists.
- `INV-BR-58`: **Logs and crashes** never contain amounts, quantities, asset names, or backup passphrases; release builds strip debug logging.

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-54-01` | `INV-BR-54` | Given the release APK, then its dependency list has no analytics, ads or crash-reporting library, and its manifest declares only `INTERNET`, `ACCESS_NETWORK_STATE` and the biometric permission. |
| `INV-T-55-01` | `INV-BR-55` | Given data, when "Apagar todos os dados" completes, then the database file, Keystore alias, DataStore files and cache are gone and onboarding shows. |
| `INV-T-57-01` | `INV-BR-57` | Given discreet mode, then no composed text on Carteira, Ativos, Rendimentos or Histórico matches `R\$ \d`. |
| `INV-T-58-01` | `INV-BR-58` | Given a full P1–P9 test run with logging captured, then no captured line contains a seeded amount or asset name. |

### 10.16 (Removed) Import from a Web Panel

Removed on 17/12/2026 by the owner: the web panel the earlier draft described never existed, so `INV-RF16` and `INV-BR-59` are withdrawn and there is nothing to import. Data reaches the app by manual entry and moves between phones by the encrypted backup (§10.14).

### 10.17 Notices

- `INV-BR-60`: The help screen and every PDF carry: "Este app não faz recomendação de investimento. Valores de renda fixa, poupança e fundos são estimativas brutas, antes de impostos e taxas. Cotações da bolsa podem ter atraso." The first line of each fixed-income value says "estimado".

### 10.18 Import from the B3 Área do Investidor Extracts (`INV-RF17`)

Added on 18/12/2026 by addendum v1.0.1 (`MeusInvestimentos_Android_Specification_v1.0.1_B3Movimentacao_Addendum.md`, rev. 2), which holds the full text.

- **D12:** the app reads the two Excel extracts the user downloads from the B3 Área do Investidor, **Negociação** (buys and sells by trade date, since v0.3.0) and **Movimentação** (trades by settlement date, Tesouro Direto, bank fixed income, income), chosen in **Ajustes › Exportar, importar e backup › Importar da B3**. Read on the phone, no login, no network; name, CPF, account and institution are never stored (D3, D8 unchanged).
- `INV-BR-67`: the layout is recognized by its header ("Código de Negociação", or "Entrada/Saída" + "Movimentação" + "Produto"); columns are found by name. Anything else is refused and nothing is imported.
- `INV-BR-68`–`INV-BR-70`: Movimentação cells ("-" is no value), product → asset (ticker, Tesouro title, CDB/LC/LCI/LCA/CRI/CRA/debênture code) and the mapped movements: "Transferência - Liquidação" → buy/sell; Tesouro "Compra"/"Venda" → application/withdrawal with titles; "APLICAÇÃO" → application; "Rendimento" → income. Custody transfers create nothing.
- `INV-BR-71`–`INV-BR-74`: settlement-date notice; no duplicates across files, layouts or hand-typed entries (trades: same quantity and price within 3 business days; others: same date and value); date order with buys first; ignored rows counted and named.
- `INV-BR-75`–`INV-BR-77`: a new fixed-income product asks for its rate and maturity or can be skipped; preview and result texts.
- `INV-BR-78`: Tesouro positions follow the number of titles when the entries carry it; a sale is checked in titles and the last title closes the asset.
- `INV-R16`: movement names not seen in a real B3 file are never mapped; they are listed as ignored (`[INV-OQ-20]`).

---

## 11. UI and Design

- `INV-BR-61`: **Tokens are the single source of truth.** Colors, radii, spacing and type come from `investimentos-tokens.json`, which uses the token names and values of MotelERP v1.6 §139 (light default, designed dark theme) plus the additions below; a Gradle task generates the Kotlin theme from it. No color literal in Compose code (lint, as MotelERP `T-157-01`).

### 11.1 Typography, Icons, Formats

- **Inter** bundled (SIL OFL, license file in the APK's notices), with **tabular figures** (`fontFeatureSettings = "tnum"`) for every amount, percentage and date in lists and tables. The app respects the system font scale up to 200% without clipping (§12).
- **Lucide** icons (ISC), the same function-to-icon map style as MotelERP v1.6 `BR-160`, converted to vector drawables, 1.8 px stroke. Icons never carry meaning alone in actions.
- Formats as MotelERP v1.6 §140: `R$ 2.184,60`, `+ R$ 182,40`, `− R$ 35,30`, `+ 0,92%`, `dd/MM/yyyy`, `HH:mm`; large values in cards may abbreviate ("R$ 12,5 mil") only where the full value is one tap away.

### 11.2 App-Specific Tokens

| Token | Light | Dark | Use |
|---|---|---|---|
| `up` | `#166534` (= `success-text`) | `#86EFAC` | Gains, always with "+" |
| `down` | `#B91C1C` (= `danger-text`) | `#FCA5A5` | Losses, always with "−" |
| `estimate-bg` / `estimate-text` | `#EFF6FF` / `#1E40AF` (= `info-*`) | `#172554` / `#93C5FD` | "estimado" chip |

Green and red are never the only signal: every gain or loss has its sign, and charts have a zero line (MotelERP v1.6 `BR-174`).

### 11.3 Chart Colors

Asset classes use a fixed categorical order (color follows the class, never its rank). The values are the validated reference palette of the data-visualization method used across KodeTech outputs, checked against this app's surfaces (`#FFFFFF` light, `#141828` dark) on 16/12/2026: worst adjacent color-blind separation ΔE 11,8 (light) / 10,1 (dark), worst normal-vision separation 20,5 / 21,1; in dark mode all eight clear 3:1 against the surface. In light mode four slots are below 3:1, so the allocation bar always shows its class list with % and R$ beside it (no color-only reading).

| Slot | Class | Light | Dark |
|---|---|---|---|
| `chart-1` | Ações | `#257DE0` | `#338CED` |
| `chart-2` | FII | `#F47230` | `#E76624` |
| `chart-3` | Renda fixa (CDB, LC, LCI, LCA, Debêntures, CRI, CRA) | `#00B894` | `#00A888` |
| `chart-4` | Tesouro Direto | `#F2A600` | `#D28E05` |
| `chart-5` | ETF e BDR | `#EE7FAC` | `#E24D8B` |
| `chart-6` | Poupança | `#008A17` | `#0AAC23` |
| `chart-7` | Fundos | `#6A4CE2` | `#9887EF` |
| `chart-8` | Cripto | `#EC4647` | `#EB6263` |
| `chart-other` | Outro | `#6B7280` | `#8B90B0` |

Marks: 2 px lines, rounded 4 px bar ends at the baseline, a 2 px surface gap between stacked segments, recessive gridlines (`chart-grid`), axis labels in `text-2`. Value labels and legends use text tokens, never the series color. Changing any value requires re-running the palette validation and recording the result here.

### 11.4 Navigation and Screens

Five tabs in the bottom bar and a floating "+" on every tab:

| Tab / screen | Content | Phase |
|---|---|---|
| **Carteira** (home) | Headline, Rendeu no mês, indicators (§10.8), evolution chart, allocation bar and list, suggestion cards, backup reminder | P4, P6 |
| **Ativos** | List and filters (§10.9) → Detalhe do ativo | P4 |
| **Rendimentos** | Monthly yield (§10.6), proventos chart | P5 |
| **Histórico** | Entries (§10.11) | P2 |
| **Cotações** | The user's assets' closes and the indicators they use, Como ler (§10.12) | P3 |
| Novo/editar lançamento | Class tiles → form (§10.3) | P2 |
| Ajustes (gear on Carteira) | Aparência, Privacidade e segurança, Cotações, Exportar e backup, Sobre | P2–P9 |
| Onboarding, Bloqueio | §10.2 | P2 |

- `INV-BR-62`: **Required states on every screen:** carregando (skeletons, not spinners over content), vazio (an illustration-free message that invites the first entry, with the "+" action), sem conexão (cached data with a discreet "Sem conexão · dados de 15/12 18:31" bar), erro (what failed, what still works, "Tentar novamente").
- `INV-BR-63`: **Theme** follows the system by default, with Claro/Escuro/Sistema in Ajustes › Aparência.

| Test | Covers | Given / When / Then |
|---|---|---|
| `INV-T-61-01` | `INV-BR-61` | Given the source tree, then the only color literals are in the generated theme file; the token JSON and the generated file match. |
| `INV-T-62-01` | `INV-BR-62` | Given each tab with an empty database, offline, and with a source error, then each shows its specified state (screenshot tests, light and dark). |

---

## 12. Non-Functional Requirements

| Area | Requirement |
|---|---|
| Platform | Android 8.0 (API 26) or later; `targetSdk 36`; phones in portrait; tablets work with the phone layout |
| Performance | Carteira shows cached data in ≤ 1 s from a cold start (after unlock) with 1.000 entries and 30 assets on a mid-range reference device; recomputation after an entry change ≤ 300 ms |
| Battery and data | One background run per day (plus at most two retries); about 600 KB per session day when the user holds B3 assets; no work while there is no held asset; fund files only on unmetered networks by default (`INV-BR-44a`) |
| Offline | Everything works offline with cached data (`INV-BR-04`) |
| Reliability | A crash or kill never loses a saved entry (Room transactions); a failed update never corrupts cached data (write after validation) |
| Security | `INV-BR-05`, `INV-BR-06`, `INV-BR-12`, `INV-BR-13`, `INV-BR-51`, `INV-BR-58`; R8 minification in release; no exported components except the launcher activity and the widget receiver |
| Privacy (LGPD) | §5.1, §10.15 |
| Accessibility | TalkBack labels on every control and amount ("ganho de cento e oitenta e dois reais e quarenta centavos"); 48 dp touch targets; font scale up to 200%; color never the only signal; WCAG AA contrast (tokens are pre-checked) |
| Localization | pt-BR only; all strings in `strings.xml` (no hard-coded UI text) |
| Size | APK/AAB download ≤ 15 MB |

---

## 13. Development Roadmap

### 13.1 Overview

| Phase | Deliverable | Depends on | Milestone |
|---|---|---|---|
| P0 | Foundation: project, modules, tokens, fonts, icons, encrypted DB, network allow-list, CI | — | |
| P1 | `:domain` engine: money, calendar, valuation, monthly yield — pure Kotlin, with every reference test | P0 | |
| P2 | Onboarding, app lock, assets and entries, History, Ajustes shell | P1 | |
| P3 | Market sources (B3 COTAHIST, BCB, CVM, Mercado Bitcoin), daily update, Cotações tab | P2 | |
| P4 | Valuation wired to data; Carteira and Ativos screens | P3 | **M1 — a carteira funciona** |
| P5 | Monthly yield, income profiles, suggestions; Rendimentos tab | P4 | |
| P6 | Charts | P5 | |
| P7 | PDF/CSV export, encrypted backup and restore | P5 | **M2 — dados completos e portáteis** |
| P8 | Home-screen widget | P4 | |
| P9 | Privacy pass (delete all, notice, discreet mode, logs) | P7 | |
| P10 | Hardening, accessibility, performance, pilot, Play release | P6–P9 | **v1.0** |

### 13.2 Phase Details

Each phase lists scope, testing protocol and exit criteria. Every phase ends with its tests green **plus the full regression of earlier phases**, and a manual acceptance file `docs/acceptance/Pn.md` signed by the owner, as in RestauranteERP v0.1 §15.5.

#### P0 — Foundation
- **Scope:** Gradle multi-module (`:app`, `:domain`, `:data`), version catalog, `minSdk 26`/`targetSdk 36`; token JSON → generated theme; Inter and Lucide; Room + SQLCipher with Keystore-wrapped key; DataStore; OkHttp with the allow-list interceptor and network security config; `allowBackup=false`; CI (build, unit tests, lint, color-literal lint); empty five-tab shell in light and dark.
- **Testing protocol:** `INV-T-05-01`, `INV-T-06-01`, `INV-T-61-01`; `INV-T-P0-01` the app installs and opens on API 26 and API 36 emulators; `INV-T-P0-02` axe-style accessibility scan (Compose semantics checks) on the shell.
- **Exit:** tests green; owner opens the shell on a real phone.

#### P1 — Domain Engine
- **Scope:** §7.4–§7.5, §10.4–§10.6 rules as pure functions over in-memory entries and market data.
- **Testing protocol:** `INV-T-01-01`, `INV-T-02-01`, `INV-T-07-01/02`, `INV-T-08-01`, `INV-T-19-01`, `INV-T-20-01`, `INV-T-22-01`, `INV-T-23-01`, `INV-T-24-01`, `INV-T-25-01/02`, `INV-T-26-01`, `INV-T-27-01`, `INV-T-31-01/02`, `INV-T-32-01`, `INV-T-35-01/02/03`, `INV-T-37-01`; property tests: (a) for random entry sequences, the sum of monthly yields over a period equals `V_fim − V_ini − aportes + retiradas + proventos` of the whole period; (b) the order of entries on different days never changes the end result of a curve asset.
- **Exit:** all reference values exact to the centavo.

#### P2 — Entries, Onboarding, Lock, History
- **Scope:** §9, §10.2, §10.3, §10.11, Ajustes shell, screen protection.
- **Testing protocol:** `INV-T-09-01`, `INV-T-10-01`, `INV-T-11-01`, `INV-T-12-01`, `INV-T-13-01`, `INV-T-14-01`, `INV-T-15-01/02`, `INV-T-17-01`, `INV-T-18-01`, `INV-T-03-01`, `INV-T-P2-01`. Manual: register one asset of every class.
- **Exit:** tests green; manual signed.

#### P3 — Market Data
- **Scope:** §5.3 sources, §10.7, §10.12, "Completar histórico". **First task: call each source live, record real responses and files as fixtures in `data/src/test/resources/fixtures/`, and confirm file names, the COTAHIST layout, series codes and fields (`INV-R4`).**
- **Testing protocol:** `INV-T-39-01/02`, `INV-T-40-01/02/03`, `INV-T-42-01`, `INV-T-43-01`, `INV-T-44-01`; source contract tests against the recorded fixtures in MockWebServer (one real COTAHIST daily file, one CVM month, BCB responses, one Mercado Bitcoin response). **Also measure and record the time the B3 publishes the daily file over 5 sessions**, and adjust `market.dailyRun` if needed. Manual: one week on a real phone; compare 5 closing prices with the B3's official close and CDI/Selic with the Banco Central's pages.
- **Exit:** tests green; values match the official sources.

#### P4 — Valuation and Portfolio → Milestone M1
- **Scope:** §10.8, §10.9, corporate events (`INV-BR-19a`), wiring of §10.4–§10.5 to stored data and market history (`INV-BR-34`).
- **Testing protocol:** `INV-T-45-01`, `INV-T-P4-01`, `INV-T-19a-01`, `INV-T-22-02`; **M1 script** (owner, real phone, no sign-up anywhere): register the owner's actual portfolio → compare every asset's value with the broker/bank app after the close (variable income exact to the official close; fixed income within 0,5% or explained) → airplane mode → app still opens and shows the same numbers.
- **Exit:** M1 script signed in `docs/acceptance/M1.md`.

#### P5 — Monthly Yield and Income Profiles
- **Scope:** §10.6, Rendimentos tab.
- **Testing protocol:** `INV-T-34-01`, `INV-T-38-01`; manual: the owner checks the current and previous month's yield of three assets by hand.
- **Exit:** tests green; the hand-checked yields match to the centavo; manual signed.

#### P6 — Charts
- **Scope:** §10.10, §11.3.
- **Testing protocol:** `INV-T-P6-01/02`; TalkBack walk-through of each chart.
- **Exit:** tests green; owner approves the chart screenshots in light and dark; manual signed.

#### P7 — Export and Backup → Milestone M2
- **Scope:** §10.14.
- **Testing protocol:** `INV-T-48-01`, `INV-T-49-01`, `INV-T-50-01`, `INV-T-51-01`, `INV-T-52-01`; **M2 script:** back up on phone A → install on phone B → restore → numbers identical; open the CSV in Excel pt-BR and in Google Sheets; print the monthly PDF.
- **Exit:** M2 script signed.

#### P8 — Widget
- **Scope:** §10.13.
- **Testing protocol:** `INV-T-46-01`, `INV-T-47-01`; manual on two launchers (Pixel Launcher, One UI).
- **Exit:** tests green; widget checked for 3 days on the owner's phone; manual signed.

#### P9 — Privacy Pass and Import
- **Scope:** §10.15, privacy notice text.
- **Testing protocol:** `INV-T-54-01`, `INV-T-55-01`, `INV-T-57-01`, `INV-T-58-01`; manual: review the privacy notice with the owner.
- **Exit:** tests green; privacy notice text approved; manual signed.

#### P10 — Hardening and Release → v1.0
- **Scope:** §12 non-functional pass (performance on a mid-range device, font scale 200%, TalkBack on every screen, dark theme on every screen), release checklist (§13.3).
- **Testing protocol:** full regression; `INV-T-62-01`; **pilot:** the owner uses the app as their only tracker for 30 consecutive days including one month turn, one income payment, one fund quota update, one backup and restore; every defect classified; blocking ones fixed.
- **Exit:** owner sign-off.

### 13.3 Release Checklist

1. Full regression green; pilot signed.
2. Privacy notice and store privacy policy reviewed (`[INV-OQ-10]`), published on the KodeTech website, linked in the listing and the app.
3. Data safety form filled to match §10.15 and §5.3 exactly; financial features declaration if required.
4. `targetSdk 36`; release signed with KodeTech's upload key (Play App Signing); R8 on.
5. Store listing in pt-BR with fictional-data screenshots only (like KodeTech website `WEB-BR-15`).
6. Data credits in Sobre: B3 (Cotações Históricas), CVM (ODbL attribution), Banco Central (SGS), Mercado Bitcoin; B3 terms confirmed (`[INV-OQ-18]`).
7. Version `1.0.0`, tagged; release notes.

---

## 14. Testing Strategy

### 14.1 Levels and Tools

| Level | Tool | What |
|---|---|---|
| Domain unit | JUnit 5 on the JVM | Every rule in §7.4–§10.6; property tests (P1) |
| Data | Robolectric, Room in-memory with SQLCipher, MockWebServer | DAOs, migrations, sources against recorded fixtures (COTAHIST parsing, daily-update log), backup crypto |
| UI | Compose UI tests, Roborazzi screenshots (light/dark, font scale 1.0 and 2.0) | Screens, states, discreet mode, accessibility semantics |
| Workers | WorkManager test helpers with injected clock | Schedules, constraints |
| Manual | Real phones (one mid-range, one low-end) | Acceptance scripts per phase |

### 14.2 Test Rules

- `INV-BR-64`: Every Required Test exists in code with its ID in the test name; CI fails if an ID of a completed phase is missing.
- `INV-BR-65`: No test calls a live provider; live calls happen only in the P3 fixture-recording task and manual scripts.
- `INV-BR-66`: The injected `Clock` and `BusinessCalendar` are used in every time-dependent test.

### 14.3 Test Data

A deterministic `dev` seed: 18 assets across all classes (PETR4, KNRI11, HGLG11, BOVA11, AAPL34, Tesouro Selic 2031, Tesouro IPCA+ 2035, CDB 110% do CDI, LCI 95% do CDI, CDB prefixado 12,5%, Poupança, a fixed-income fund and a multimarket fund by fictional CNPJs, BTC, Previdência as "Outro"…), 24 months of entries and synthetic market history; used by screenshots, PDFs and the pilot's demo mode. Seed data is fictional and never ships enabled in release builds.

---

## 15. Risks

| Risk | Mitigation |
|---|---|
| The B3 changes the COTAHIST address, layout or publication time, or restricts automatic downloads | Source behind an interface; fixture tests; publication time measured in P3; retries (`INV-BR-40`); last price kept and labeled; legal confirmation (`[INV-OQ-18]`); a key-based source can be added as an option later (§17) |
| The B3 file is published after the daily run | Retries at 23:30 and 07:00; the day's price is then attributed to the correct session date |
| Splits and reverse splits distort unadjusted prices | User records the event; the app flags jumps > 40% (`INV-BR-19a`) |
| Mercado Bitcoin's public API is unreliable | Last price kept and labeled; manual value as fallback (`[INV-OQ-6]`) |
| Fixed-income estimates differ from the bank's numbers | Real daily rates, DU/252, "estimado, bruto" labels, and balance adjustment (`INV-BR-24`) |
| Losing the phone loses the data | Encrypted backup and monthly reminder (`INV-BR-53`); cloud sync is a future option (`[INV-OQ-1]`) |
| Android delays background updates (Doze, OEM battery savers) | Pending sources run when the app opens; the widget shows the session date |
| Regulatory or store-policy misreading (LGPD, Play financial apps) | Legal review before release (`[INV-OQ-10]`) |
| CVM changes the Informe Diário layout (CVM 175 fund classes) | Parser keyed by column names, fixture tests, manual value fallback |

---

## 16. Open Questions

| ID | Question | Working default | Confirm by |
|---|---|---|---|
| `[INV-OQ-1]` | Does "somente app" exclude any server? Alternative: Google login + encrypted cloud sync (as in the source draft) | No account, local only, encrypted backup file | P0 |
| `[INV-OQ-2]` | *Resolved (rev. 2, D8–D10):* B3 prices from the B3's COTAHIST daily file, once a day, no key | — | — |
| `[INV-OQ-3]` | *Resolved (rev. 2, D11):* native Kotlin + Compose | — | — |
| `[INV-OQ-4]` | Tesouro Direto: on the curve only, or a market price if a key-free source appears | Curve | P4 |
| `[INV-OQ-5]` | Fund quotas over mobile data | Off by default | P3 |
| `[INV-OQ-6]` | Crypto quotes: confirm Mercado Bitcoin's public v4 ticker (endpoint, fields, reliability); manual value if it doesn't hold up | Mercado Bitcoin, manual fallback | P3 |
| `[INV-OQ-7]` | Assets in foreign currency (stocks abroad, USD accounts) | Manual value in R$ only | P4 |
| `[INV-OQ-8]` | Net values (income tax, IOF) and the annual tax report | Gross only; tax is future | After v1.0 |
| `[INV-OQ-9]` | Final name and package | "Meus Investimentos", `com.kodetech.investimentos` | P0 |
| `[INV-OQ-10]` | Legal review of the privacy notice; Play Data safety answers (are crypto pairs sent to Mercado Bitcoin "data shared"?); financial features declaration; KodeTech contact for privacy requests | Notice as in `INV-BR-56`; review before release | P10 |
| `[INV-OQ-11]` | Is importing the web panel's data needed at launch? | **No: there is no web panel** (owner, 17/12/2026); §10.16 removed | — |
| `[INV-OQ-12]` | Widget: also a list of tickers like Investing.com's (medium size)? | Yes, up to 4 tickers in the medium size | P8 |
| `[INV-OQ-13]` | Screenshot protection on by default | On | P2 |
| `[INV-OQ-14]` | *Resolved (rev. 2, D9):* one update a day after the close | — | — |
| `[INV-OQ-15]` | Excel (.xlsx) export besides CSV | CSV only | P7 |
| `[INV-OQ-16]` | Savings withdrawals: newest deposits first (default) or another bank rule; deposits made before 04/05/2012 | Newest first; pre-2012 rule not supported | P4 |
| `[INV-OQ-17]` | Monetization later (ads, paid tier)? D2 says free; if anything changes, the privacy rules here must be revisited first | Free, no ads | — |
| `[INV-OQ-18]` | B3 terms of use: may a free app download COTAHIST files automatically on the user's phone, for that user's own use? Is authorization from the B3 needed? | Proceed in development; confirm before release | P10 (start the inquiry in P3) |
| `[INV-OQ-19]` | "Completar histórico" for months before the first daily update: keep it (user-triggered, Wi-Fi only), or start yields only from the first update | Keep, user-triggered | P5 |

---

## 17. Future Work (do not build during this roadmap)

| Item | Notes |
|---|---|
| Push notifications (provento paid, big move, maturity coming) | Needs `POST_NOTIFICATIONS`; uses the same reminders (`INV-BR-38`) |
| Optional intraday quotes and dividend data with the user's own API key (brapi, HG Brasil) | Would relax D8/D9 only for users who opt in; same provider interface |
| Income tax: monthly DARF for stock sales, annual report (Informe para IR) | Needs net values (`[INV-OQ-8]`) |
| Brokerage notes (PDF) and bank statement import | Parsers per broker |
| B3 Área do Investidor / Open Finance | Excluded by D3 for now |
| Optional encrypted cloud sync | `[INV-OQ-1]` |
| Tesouro Direto market price; foreign assets with exchange rate | `[INV-OQ-4]`, `[INV-OQ-7]` |
| Goals (monthly passive income target) | From the source draft |
| iOS version | Would reopen `[INV-OQ-3]` (a cross-platform rewrite of `:app`; `:domain` rules port directly) |

---

## 18. Coding-Agent Rules

Restated from the series (RestauranteERP v0.1 §19, HotelERP v0.1 §20, KodeTech Console §38) where they apply, and extended for this app.

1. `INV-R1` **Keep the code simple.** Flat feature packages, MVVM, no DI framework, no extra layers or patterns that don't earn their keep today.
2. `INV-R2` **Phase by phase.** Finish a phase with its tests and the regression green before starting the next.
3. `INV-R3` **Calculations live in `:domain`, once.** Screens, PDFs, CSVs and the widget call the same functions. A second implementation of any rule is a defect.
4. `INV-R4` **Do not invent requirements or data.** If this document doesn't define something, check §16; if it isn't there, stop and ask. Never guess a series code, endpoint, response field, plan limit, or regulatory rule: verify against the live source and record a fixture.
5. `INV-R5` **Money in `BigDecimal`; dates from the injected `Clock`; business days from `BusinessCalendar`.** A `Double` for money or `LocalDate.now()` in business code is a defect.
6. `INV-R6` **No secret or financial value is ever logged or sent.** Not amounts, quantities, asset names, or passphrases — in logs, exceptions, crash output, analytics (there are none), or network requests (`INV-BR-06`, `INV-BR-58`).
7. `INV-R7` **Avoid dependencies.** Each library beyond AndroidX and Kotlin standard needs a one-line reason in `docs/decisions/`. Never add analytics, advertising or crash-reporting SDKs.
8. `INV-R8` **Entries are the truth.** Never store a computed total the user can see; recompute (`INV-BR-03`).
9. `INV-R9` **Be honest about estimates and staleness.** Every estimated value says "estimado"; every price shows its date; missing data is labeled, never shown as zero (`INV-BR-10`, `INV-BR-29`, `INV-BR-43`).
10. `INV-R10` **Nothing is recorded without the user.** Suggestions need a tap to become entries (`INV-BR-38`).
11. `INV-R11` **Network only to the allow-list, over HTTPS** (`INV-BR-06`).
12. `INV-R12` **pt-BR text from `strings.xml`; tokens only, no literal colors** (`INV-BR-61`).
13. `INV-R13` **Accessibility is part of done:** TalkBack labels, 48 dp targets, font scale 200%, sign with every gain or loss.
14. `INV-R14` **Test IDs match this document;** never delete or weaken a test to pass a build.
15. `INV-R15` **Ask before the phase that needs it:** at the start of each phase, list the open questions whose "confirm by" is that phase and ask the owner before implementing the affected parts.

---

## 19. References Consulted (December 2026)

- B3 — Cotações Históricas (COTAHIST) and file layout: https://www.b3.com.br/pt_br/market-data-e-indices/servicos-de-dados/market-data/historico/mercado-a-vista/cotacoes-historicas/ · https://www.b3.com.br/data/files/C8/F3/08/B4/297BE410F816C9E492D828A8/SeriesHistoricas_Layout.pdf
- Developer reports on COTAHIST daily files (size, publication time): https://github.com/pcxmac-dev/plugin-integrator-b3 · https://github.com/leandrojtv/Bolsiq/issues/29 · https://github.com/raphamagalhaes-alt/numero-magico
- brapi.dev (evaluated, not used in v1.0) — keyless test tickers and plans: https://brapi.dev/docs/acoes · https://brapi.dev/faq/o-plano-gratuito-tem-limitacoes-importantes
- Mercado Bitcoin API v4 docs: https://api.mercadobitcoin.net/api/v4/docs
- Banco Central do Brasil — SGS open data (series 195, 4189, query limits): https://dadosabertos.bcb.gov.br/dataset/195-depositos-de-poupanca-a-partir-de-04052012---rentabilidade-no-periodo
- CVM — Informe Diário de Fundos: https://dados.cvm.gov.br/dataset/fi-doc-inf_diario · https://dados.cvm.gov.br/dados/FI/DOC/INF_DIARIO/DADOS/
- Tesouro Transparente — Taxas dos Títulos Ofertados pelo Tesouro Direto (metadata)
- Google Play — target API level requirements: https://support.google.com/googleplay/android-developer/answer/11926878
- KodeTech project documents: MotelERP v1.3 (Mobile App), v1.6 (Design System), v1.7 (Licensing); RestauranteERP v0.1; HotelERP v0.1; KodeTech Console v1.0; KodeTech Website v1.0
