# Guia técnico — Divide Viagem

## Estado atual

Núcleo Kotlin de divisão igual e ponderada de despesas, saldos e sugestões de acerto; não transfere dinheiro. A CLI lê TSV simples e livros ponderados, permite consultas e exporta relatórios; a persistência é uma exportação explícita, não automática.

## Referências de código

`Main.kt`, `examples/despesas.tsv` e `ARQUITETURA.md`.

## Validar mudanças

Consultar exemplos no README, compilar com `kotlinc Main.kt TravelLedger.kt TravelLedgerTests.kt -include-runtime -d app.jar` e executar java -jar app.jar --self-test, python3 tests/test_legacy_tsv.py app.jar -v e python3 tests/test_ledger_stdin.py app.jar -v.

Usar somente dados fictícios e registrar comandos executados com resultados no PR. A mera presença de um teste no repositório não comprova que ele passou.

## Cenários de regressão

Validar centavos residuais, participantes duplicados, entrada negativa, conjunto vazio e soma das transferências consistente com despesas. Validar também campos numéricos malformados sem reproduzir conteúdo privado e rejeição de controles de terminal na CLI legada.

## Próximo incremento

Não oferecer transferência bancária. O rateio ponderado por maiores resíduos já tem testes de conservação de centavos. Interface, Gradle e persistência automática permanecem evoluções possíveis; nenhum serviço externo é necessário.

## Critérios de revisão

- [ ] Código e documentação refletem o mesmo comportamento.
- [ ] Casos de fronteira estão protegidos por teste ou roteiro de validação.
- [ ] Arquivos e saídas geradas ficam fora do versionamento, quando contêm dados privados.
- [ ] Mudanças passam por branch e PR, sem integração automática.
