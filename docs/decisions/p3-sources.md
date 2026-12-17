# P3 — Market sources verified live (16/12/2026, ~23:00 Brasília)

Fixtures recorded in `data/src/test/resources/fixtures/` (INV-R4, INV-BR-65).

## B3 — COTAHIST daily file
- `https://bvmf.bmfbovespa.com.br/InstDados/SerHist/COTAHIST_D<DDMMAAAA>.ZIP` over HTTPS: 200, `application/x-zip-compressed`, ~440–570 KB.
  Plain HTTP returns 520, so HTTPS-only (INV-BR-06) works.
- Non-session day (Sunday 13/12/2026): 404.
- The file for 16/12/2026 was already published at 23:01 (publication time still to be measured over 5 sessions in P3).
- One entry `COTAHIST_D16122026.TXT`, 245-byte records + CRLF, Latin-1.
  Header `00COTAHIST.2026BOVESPA 20261216`; trailer `99…` with TOTREG at columns 32–42 = number of **detail** (`01`) records (15343 of 15345 lines).
- Detail fields used (1-based columns): DATA 3–10, CODNEG 13–24, TPMERC 25–27, PREULT 109–121 (2 implied decimals), FATCOT 211–217.
- FATCOT values seen: 1 (15102 rows), 100 (239), 1000 (2) → close per unit = PREULT / 100 / FATCOT.
- **Monthly file** `COTAHIST_M<MMAAAA>.ZIP` (verified 16/12/2026 for 10 and 11/2026): same layout, all sessions of the month, ~8.5 MB zipped / 71 MB text;
  the current month returns 404. **Its trailer counts header + trailer too** (TOTREG = details + 2), unlike the daily file (= details). The parser accepts both.
- TPMERC 010 (lote padrão) has no duplicate tickers. Fractional tickers (e.g. PETR4F) are TPMERC 020 → mapped to the base ticker.

## Banco Central — SGS
- `https://api.bcb.gov.br/dados/serie/bcdata.sgs.{code}/dados?formato=json&dataInicial=dd/MM/aaaa&dataFinal=dd/MM/aaaa`.
- Daily series without dates fail: "O sistema aceita uma janela de consulta de, no máximo, 10 anos em séries de periodicidade diária".
- 12 (CDI) and 11 (Selic): `[{"data":"01/12/2026","valor":"0.050788"}]`, % a.d., business days only.
- 433 (IPCA): monthly, `data` = first day of the month, % a.m. (latest: 01/11/2026 = 0.36).
- 195 (poupança): `{"data":"01/12/2026","dataFim":"01/01/2027","valor":"0.6714"}`. `data` is the start of the period and `dataFim` the day the yield is credited.
  **Stored keyed by `dataFim`** (the anniversary that receives it), which is what INV-BR-31 / INV-T-31-01 mean by "SGS 195 for date a".

## CVM — Informe Diário
- `https://dados.cvm.gov.br/dados/FI/DOC/INF_DIARIO/DADOS/inf_diario_fi_AAAAMM.zip`: current month 5.5 MB (25 MB CSV) mid-month; full months 10–11 MB.
  Past months are republished (November updated on 16/12).
- CVM 175 layout, `;`-separated, Latin-1:
  `TP_FUNDO_CLASSE;CNPJ_FUNDO_CLASSE;ID_SUBCLASSE;DT_COMPTC;VL_TOTAL;VL_QUOTA;VL_PATRIM_LIQ;CAPTC_DIA;RESG_DIA;NR_COTST`.
  CNPJ formatted (`00.017.024/0001-53`), dates ISO, decimal point.
- **Subclasses:** 3224 CNPJ+date pairs have more than one row (one per `ID_SUBCLASSE`, with slightly different quotas).
  Provisional rule: use the row without subclass; if a fund has only subclass rows, use the first and mark the value "estimado". Open question INV-OQ-20.
- Fixture is the real file trimmed to 3 real funds (one with subclasses).

## Mercado Bitcoin — API v4
- `https://api.mercadobitcoin.net/api/v4/tickers?symbols=BTC-BRL,ETH-BRL`: JSON array, order not guaranteed;
  fields `pair`, `last` (string decimal), `date` (epoch seconds), plus high/low/vol/buy/sell/open.
- Unknown pair: omitted from the array (`[]` when alone), HTTP 200.
- Cloudflare returns 403 to curl's default User-Agent, but 200 to `okhttp/4.12.0` (what the app sends). Risk noted: the block could extend to the app; on failure the last price is kept (INV-BR-10).
