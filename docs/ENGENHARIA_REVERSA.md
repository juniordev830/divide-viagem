# Engenharia reversa e estudo — Divide Viagem

## Objetivo e fluxo

Rateio de despesas de viagem e saldo por participante. Main.kt executa o cálculo e TravelLedger.kt trata o registro, a validação e a codificação de despesas. Comece pelo caso de entrada mais simples e compare com os testes do livro-caixa.

**Tecnologias identificadas** · Kotlin.

**Revisão de referência** · `7e5bb3e85cf6`.

## Mapa do código

| Caminho | Papel de leitura | Símbolos selecionados |
| --- | --- | --- |
| [Main.kt](../Main.kt) | Implementação | — |
| [TravelLedger.kt](../TravelLedger.kt) | Implementação | `TravelLedger`, `validateExpense`, `encode`, `decode`, `displayLedgerText` |
| [TravelLedgerTests.kt](../TravelLedgerTests.kt) | Implementação | — |

## Configuração e referências

Referências existentes: [ARQUITETURA.md](../ARQUITETURA.md), [docs/GUIA_DE_VALIDACAO.md](GUIA_DE_VALIDACAO.md).

## Roteiro de estudo e desenvolvimento

1. Comece pelo fluxo descrito acima e localize seus pontos de entrada no mapa. Acompanhe uma entrada válida até a transformação ou a resposta.
2. Abra um teste relacionado ao fluxo e descreva qual regra ele protege. Compare o tratamento esperado para entradas válidas, inválidas e nos limites.
3. Ao adicionar uma regra, determine qual módulo controla o dado e cubra o caso nesse nível. Em seguida, confira o efeito no comando, na API ou na interface de entrada.

**Pergunta de entrevista**

Como testar se os valores pagos e recebidos fecham após o arredondamento?

## Testes versionados

Arquivos para começar a leitura dos cenários de teste: [TravelLedgerTests.kt](../TravelLedgerTests.kt).

Os comandos e versões de runtime usados no CI ficam em [.github/workflows/ci.yml](../.github/workflows/ci.yml).

[Voltar ao README](../README.md).
