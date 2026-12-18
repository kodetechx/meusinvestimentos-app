# <img src="docs/icon/icon.png" width="40" alt=""> Meus Investimentos

App Android gratuito e privado da KodeTech para acompanhar investimentos de qualquer tipo: quanto você investiu, quanto cada ativo vale hoje e quanto rendeu no mês.

![Telas do app](docs/frames/banner.png)

- **Seus dados ficam só no seu celular.** Sem conta, sem cadastro, sem anúncios e sem rastreamento. O banco de dados é criptografado.
- **Valores atualizados uma vez por dia** com dados oficiais: B3 (fechamento), Banco Central (CDI, Selic, IPCA, poupança), CVM (cotas de fundos) e Mercado Bitcoin (cripto). Os pedidos nunca levam quantidades, valores ou identificadores.
- Ações, FII, ETF, BDR, Tesouro Direto, CDB/LC, LCI/LCA, debêntures/CRI/CRA, poupança, fundos, cripto e outros.
- Rendimento do mês por ativo, proventos, histórico de lançamentos, gráficos com tabela equivalente, relatórios em PDF e planilhas CSV, backup criptografado e widget.

Este app não faz recomendação de investimento. Valores de renda fixa, poupança e fundos são estimativas brutas, antes de impostos e taxas.

## Telas

| | | |
|---|---|---|
| ![Carteira](docs/frames/01_carteira.png) | ![Evolução e alocação](docs/frames/02_evolucao_alocacao.png) | ![Ativos](docs/frames/03_ativos.png) |
| ![Detalhe do ativo](docs/frames/04_detalhe_ativo.png) | ![Rendimentos (tema escuro)](docs/frames/05_rendimentos_escuro.png) | ![Histórico](docs/frames/06_historico.png) |
| ![Cotações](docs/frames/07_cotacoes.png) | | |

As telas mostram a carteira fictícia de demonstração (só no build de debug).

## Instalar

Baixe o APK em [Releases](../../releases) e abra no celular (Android 8 ou mais novo). O Android pede para permitir a instalação de fontes desconhecidas.

## Desenvolvimento

- Módulos: `:domain` (regras e cálculos, só `BigDecimal`), `:data` (Room + SQLCipher, cotações), `:app` (Jetpack Compose).
- `./gradlew test` roda todos os testes, incluindo as capturas de tela (Roborazzi) em `app/src/test/screenshots`. Para regravar: `./gradlew :app:recordRoborazziDebug`.
- `./gradlew :app:lintDebug` roda o lint do Android. O CI (`.github/workflows/ci.yml`) roda build, testes e lint.
- Nova versão: depois de mudar `versionName`, regrave as capturas (a tela de Ajustes mostra a versão) e rode `./gradlew test` antes do commit.
- Release assinado: em `local.properties`, `release.signing=<caminho de um arquivo fora do repositório>` com `storeFile`, `storePassword`, `keyAlias` e `keyPassword`. Sem isso, `assembleRelease` gera o APK sem assinatura.
- Especificação: [MeusInvestimentos_Android_Specification_v1.0.md](MeusInvestimentos_Android_Specification_v1.0.md). Aceite de cada fase em `docs/acceptance/`.
