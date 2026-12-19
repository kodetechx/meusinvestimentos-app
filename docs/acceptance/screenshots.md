# Testes de screenshot (INV-T-P6-02, INV-T-62-01)

`ScreenshotTest` compara pixel a pixel com as referências em `app/src/test/screenshots/` (18 imagens, claro e escuro).
O portfólio é o seed `dev` da §14.3 (`app/src/debug/.../dev/DemoSeed.kt`: 18 ativos fictícios de todas as classes, 24 meses), com hoje = 16/12/2026.

| Imagem | O que cobre |
|---|---|
| `P6_carteira_*` | Evolução do patrimônio (linha + investido tracejado) e barra de alocação |
| `P6_detalhe_PETR4_*` | Gráfico de cotação com preço médio e rendimento por mês do ativo |
| `P6_rendimento_mes_*` | Barras de rendimento mensal (12 meses, com meses negativos) |
| `P10_vazio_*`, `P10_vazio_fonte200_*` | Estado vazio, fonte 100% e 200% |
| `P10_carregando_offline_*` (+ `_fonte200`) | Esqueleto de carregamento + barra "Sem conexão · dados de…" |
| `P10_erro_*` (+ `_fonte200`) | Barra de erro de fontes com "Tentar novamente" sobre os dados em cache |

## Defeitos encontrados pelas imagens e corrigidos
1. Barras de rendimento com 12 meses: os rótulos de valor se sobrepunham. Agora, quando não cabem, só a maior e a menor barra têm rótulo; toque e "Ver como tabela" mostram todos.
2. Barra de erro em fonte 200%: o botão espremia o texto e quebrava palavras ("fechament o"). Agora o botão vai para baixo do texto.
3. Fonte 200%: "Ver como tabela" ficava ~12 px deslocado em relação ao título do gráfico; agora alinhado.

## Aprovação
- **17/12/2026: as 18 imagens foram aprovadas pelo dono** como referências de INV-T-P6-02 e INV-T-62-01. Melhorias de design virão depois; cada mudança visual aprovada exige regravar (`gradlew :app:recordRoborazziDebug`) e nova revisão.

## Também neste passo
- **INV-T-P0-01**: o app abre no shell com as 5 abas em API 26 e 36 (Robolectric; a instalação em emulador segue no roteiro manual).
- **INV-T-P0-02**: varredura de acessibilidade na árvore de semântica do Compose: todo elemento tocável precisa de rótulo para o TalkBack. Roda no shell (todas as abas) e em todas as telas dos screenshots. O verificador do Google (ATF) foi testado e não roda no Robolectric (uma tela com erro passou), por isso a regra é própria; um teste de controle garante que ela pega o erro. Tamanho de toque e estado de interruptores não entram: o próprio Compose garante 48 dp e o estado.
- **INV-BR-64**: teste que falha se algum ID `INV-T-…` da especificação não existir em um teste. Exceções declaradas: `INV-T-P4-02` (só exemplo de nomenclatura) e `INV-T-59-01` (importação bloqueada).
- **Seed `dev` / modo demonstração (§14.3)**: só na build debug, em Ajustes › "Carregar dados de demonstração" (com confirmação; substitui tudo pelo caminho da restauração de backup). A build release tem um stub: o APK release não contém o código nem os dados do seed (verificado no dex), apenas os 4 textos do botão, sem uso.

## Modo demonstração no emulador (17/12/2026)
- Defeito achado e corrigido: o carregamento rodava no escopo de corrotina do diálogo e era cancelado quando o diálogo fechava; nada era carregado. O escopo agora fica fora do diálogo, e a geração dos 24 meses roda fora da thread principal.
- Depois da correção: Carteira R$ 136.257,82 (+15,10%), Ativos com as 18 posições, Rendimentos, Histórico e Cotações sem erro nem travamento.
- O teste `DemoSeedTest` cobre o fluxo do botão, mas não reproduz a corrida do defeito (no Robolectric a gravação termina antes do diálogo fechar); a verificação do defeito é a do emulador.
- No modo demonstração a tela Cotações mostra os preços sintéticos do seed.
- Defeito achado e corrigido: ao abrir o app, a atualização baixava preços reais (B3 e BTC) por cima do histórico fictício, gerando variações de dia de +41% e −46% no widget e na Carteira. Agora carregar a demonstração marca `demo` nos ajustes e nenhuma atualização nem "Completar histórico" faz pedido enquanto ele estiver ligado. "Apagar todos os dados" e restaurar um backup desligam o modo (restaurar um backup feito durante a demonstração também o desliga).
- Defeito achado e corrigido: o PDF e o CSV de rendimentos mostravam o código interno de renda fixa e "Outro" ("CDB110%DOCDI", "PREVIDENCIA") quando ele tinha até 12 caracteres. Agora usam a mesma regra da lista de Ativos: código para o que é negociado em bolsa e cripto, o nome digitado para o resto. O teste do P7 esperava o código e foi corrigido.
- Conferido depois das correções: PDF do mês com as 18 posições pelo nome; widget e Carteira com o mesmo patrimônio (R$ 136.257,82) e variações normais; valores iguais depois de fechar e reabrir o app e de "Atualizar agora".

## Decidido pelo dono
- Cores da alocação: a §10.10 dá a mesma cor a CDB/LC, LCI/LCA e Debêntures (`chart-3`) e a ETF e BDR (`chart-5`). Com a carteira completa do seed isso aparece como cores repetidas na barra e na legenda (cada linha tem o nome da classe). Mantido como especificado; **aprovado pelo dono em 17/12/2026**.

## Melhorias de design 1 (17/12/2026) — 20 referências aprovadas pelo dono em 17/12/2026
- **Gráficos de linha** (Evolução, Cotação): valores do eixo em forma curta ("R$ 136 mil", "R$ 54,93") numa margem à esquerda, nas linhas de grade do menor, do meio e do maior valor; datas inicial e final sob o gráfico; a Evolução não começa mais do zero (sem a faixa vazia). Os valores do eixo somem no modo discreto. Formatador `formatBrlCompact` no domínio, com teste.
- **Topo da Carteira**: cartão de destaque com a frase do INV-BR-45, a linha "Rendeu…" e Investido/Resultado; abaixo, quatro blocos (Rendeu no mês, Bolsa no último pregão, Proventos no mês, Proventos em 12 meses), um por linha em fonte grande.
- **Lista de ativos**: cartões com borda, ícone da classe num círculo na cor da classe, uma ideia por linha (nome e valor; resultado e variação do pregão como selo; classe/taxa/vencimento; perfil e situação, com avisos na cor de alerta).
- **Estado vazio**: botões "Registrar meu primeiro investimento" e "Restaurar backup" (mesmas ações do passo 3 do onboarding), em todas as abas; texto ajustado.
- Nova captura `ativos_*` (lista de ativos). Total: 20 imagens.

## Melhorias de design 2 (17/12/2026) — aprovadas pelo dono em 17/12/2026
- Mesmo visual levado às outras telas, com peças comuns em `ui/common/Cards.kt` (cartão de destaque, blocos de valores, ícone da classe):
  - **Rendimentos**: frase do mês, "até o pregão de…" e Valorização/Proventos num cartão de destaque; ícone da classe em cada ativo.
  - **Histórico**: ícone da classe em cada lançamento.
  - **Detalhe do ativo**: classe com ícone, valor e resultado num cartão de destaque.
- Valores e percentuais em frases não quebram mais no meio ("+ R$ 1.055,96", "(+ 0,78%)") — espaço não separável. O teste do modo discreto (INV-T-57-01) passou a procurar também esse espaço, para não deixar vazar valor.
- Novas capturas: `rendimentos_*`, `historico_*`, `cotacoes_*` (Cotações sem mudança visual, agora coberta). As telas que leem o relógio usam um app de teste com data fixa (16/12/2026). Total: 26 imagens.

## Cobertura completa (17/12/2026) — aprovadas pelo dono em 17/12/2026
- Novas capturas: `lancamento_*` (novo lançamento de PETR4), `ajustes_*`, `exportar_*`, `onboarding_*`, `bloqueio_*`. Agora toda tela do app tem captura. Total: 36 imagens.
- Corrigido em Exportar: as setas do mês e do ano eram os símbolos "‹ ›", pequenos, sem o valor entre elas, e lidos pelo TalkBack como símbolos. Agora são os mesmos ícones de Rendimentos, com "Mês anterior/seguinte" e "Ano anterior/seguinte", e o mês ou ano no meio.
- A verificação de acessibilidade passou a apontar também botão cujo rótulo é só símbolo (com teste de controle).

## Lint e CI (17/12/2026)
- `.github/workflows/ci.yml`: compila debug e release, roda todos os testes (inclui as verificações de cor literal, BigDecimal, IDs de teste e capturas) e o lint do Android. O mesmo comando passa localmente.
- Corrigido o que o lint apontou:
  - `Locale.of` (só existe no Android 16) em `Money.kt`, `Parse.kt` e no Histórico: em Android 8–15 o app quebraria ao mostrar o primeiro valor. Trocado por `Locale.forLanguageTag("pt-BR")`. Os testes não pegavam porque rodam no Java 21 do computador.
  - Chave do banco: a exceção de StrongBox só existe a partir do Android 9; agora só é usada a partir dele.
  - Plurais: "1 mês baixado", "1 lançamento, 1 ativo".
  - Textos sem uso apagados; licenças da fonte e dos ícones mantidas no app.
- O lint não verifica o módulo `:domain` (JVM puro, sem minSdk). Um teste (`AndroidApiTest`) barra as chamadas conhecidas que faltam no Android 8.
- Pendente do dono: rodar o app num Android 8 (API 26) real ou emulador; ao fazer o primeiro commit, marcar `gradlew` como executável (`git update-index --chmod=+x gradlew`); as capturas foram gravadas no Windows e podem diferir por pouco no Linux do CI.

## Correções da auditoria (17/12/2026)
1. Backup que esta versão não sabe ler (classe ou tipo desconhecido, compra sem quantidade) é recusado antes de apagar qualquer dado, em vez de restaurado e travar o app.
2. INV-BR-15: resgate maior que o valor estimado na data é recusado com o valor disponível (CDB, Tesouro, poupança, fundos, "Outro").
3. Valorização com anos de aportes: soma de dias úteis e fator do CDI/Selic com totais acumulados; resultado idêntico até 10 casas decimais, resumo ~40× e gráfico "Tudo" ~260× mais rápidos (medido: 5 anos de aportes mensais em 3 CDBs).
4. Atualização diária: um erro inesperado conta como tentativa e não interrompe mais o agendamento.
5. "Resultado %" da Carteira dividido por investido + custo baixado em vendas (INV-BR-21), decisão do dono; especificação §10.8 atualizada. Capturas `P6_carteira_*` e `P10_erro_*` regravadas: +14,85% → +14,81%.
6. INV-T-05-01 no aparelho: `data/src/androidTest/.../EncryptionDeviceTest.kt` (`./gradlew :data:connectedDebugAndroidTest`, precisa de emulador; não roda no CI). Verificado que falha se a criptografia for retirada.
7. Toque duplo em "Salvar" não grava o lançamento duas vezes.
8. Comentários de pendências já resolvidas atualizados.

## Importação do painel web removida (17/12/2026)
O painel web nunca existiu (confirmado pelo dono). Saíram o botão "Importar do painel web · Disponível em breve" do passo 3 do início e o item de Ajustes; a exceção do INV-T-59-01 no teste INV-BR-64 também saiu. Capturas `ajustes_*` regravadas.

## Segunda auditoria (17/12/2026)
- **Redirecionamento fora da lista de servidores:** a verificação da lista (INV-BR-06) passou a ser `addNetworkInterceptor`, que roda em cada salto. Antes, um 302 de um servidor permitido levava a outro host sem nova verificação (provado com um teste descartável). Teste novo: `a redirect to another host is refused`; ele falha com a versão antiga. Os quatro servidores reais responderam sem redirecionamento.
- **Bloqueio contornado mudando o relógio:** o tempo em segundo plano agora usa `SystemClock.elapsedRealtime()` (contador desde o boot, que o usuário não altera), e um intervalo negativo também bloqueia. Teste INV-T-12-01 ampliado.

## Versão 0.1.2 (17/12/2026)
- Frames de `docs/frames` e banner recapturados no emulador (build debug com o modo demonstração; proteção de tela desligada só para a captura e religada depois). Única mudança visível: Resultado + 15,05% (regra nova do Resultado %), antes + 15,10%.
- APK release instalado por cima da 0.1.1: versão 0.1.2 (código 3), dados mantidos, sem falhas no log.

## Aprovação (17/12/2026)
O dono aprovou as capturas das rodadas de design 2 e 3, as regravações das correções das auditorias e as próprias correções das duas auditorias (incluindo a regra nova do Resultado %, + 15,05% no seed `dev`).

## Versão 0.3.1 (18/12/2026)
- Frames de `docs/frames` e banner recapturados no emulador (API 37, build debug com o modo demonstração, barra de status fixa em 9:11; proteção de tela desligada só para a captura e religada depois). A tela entra na mesma moldura de antes. Mudanças visíveis: botões com altura padrão e valores do dia da captura (hoje = 18/12/2026 no seed).

## Versão 0.5.0 (18/12/2026)
- Frames de `docs/frames` e banner recapturados no emulador, do mesmo jeito da 0.3.1: API 37, build debug no modo demonstração, barra de status fixa em 9:11, proteção de tela desligada só para a captura e religada depois.
- Mudanças visíveis:
  - o 02 mostra a alocação por tipo de investimento (gráfico circular);
  - o 05 tem um mês tocado no gráfico, com a faixa atrás da barra e o balão do valor;
  - o banner troca Ativos pela alocação.
