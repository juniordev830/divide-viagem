# Arquitetura proposta — Divide Viagem

## Objetivo

Divisão de despesas de viagem com cálculo do saldo por participante.

## Escolha técnica

Domínio de divisão de despesas com valores inteiros e conservação do total.

Stack proposta: Kotlin/JVM, Gradle Kotlin DSL e aritmética em centavos.

## Conceitos de domínio a detalhar

- Participante
- Despesa
- Acerto

## Responsabilidades

| Camada | Responsabilidade |
| --- | --- |
| Entrada e interface | Receber dados, mostrar validações e apresentar o resultado |
| Casos de uso | Coordenar cada operação do escopo inicial |
| Domínio | Definir regras, invariantes e transformações sem depender da interface |
| Adaptadores | Isolar arquivos, persistência e serviços externos quando forem adicionados |

A estrutura de código será ajustada às convenções de Kotlin; estas camadas descrevem responsabilidades e não impõem uma quantidade fixa de pastas.

## Entregas por etapas

1. Escrever um cenário de uso com entrada e resultado esperado.
2. Implementar a menor operação útil e tratar entrada inválida.
3. Concluir os demais itens do escopo inicial.
4. Adicionar persistência ou integração somente onde o fluxo precisar.
5. Registrar instalação, execução, validação e limitações.

## Escopo funcional

- [x] Cadastrar participantes e despesas
- [x] Dividir valores com arredondamento correto
- [x] Calcular saldos e exportar resumo

## Dados e integrações

Não há serviços externos conectados nem dados reais neste pacote. Exemplos devem ser fictícios. Projetos que consultarem fontes públicas devem registrar a fonte, a data e as condições de uso junto dos dados importados.

## Estado de validação

O escopo inicial está implementado em Kotlin/JVM como domínio e CLI de rateio simples e ponderado. A compilação direta por kotlinc e os testes de domínio e de CLI estão documentados no README e no workflow de CI. Gradle, interface gráfica, persistência automática e integrações externas permanecem propostas, não requisitos da versão local. As transferências calculadas não movimentam dinheiro.
