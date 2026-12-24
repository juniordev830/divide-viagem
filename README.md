# Divide Viagem

**Navegação** · [Implementado na primeira versão](#implementado-na-primeira-versão) · [Como executar](#como-executar) · [Testes](#testes) · [Código e estudo](docs/ENGENHARIA_REVERSA.md)

Divisão de despesas de viagem com cálculo do saldo por participante.

## Implementado na primeira versão

**Kotlin — núcleo executável de domínio.** Divide despesas em centavos inteiros e propõe transferências que zeram todos os saldos. O resto da divisão é atribuído aos primeiros participantes, na ordem informada.

## Arquitetura e fluxo do cálculo

<!-- mapa-arquitetura: referencia-2026-12-17 -->
```mermaid
flowchart TD
    subgraph MAPA["Fluxo do projeto"]
        subgraph entradas["Entradas locais"]
            tsv("Despesas simples<br/>examples/despesas.tsv")
            livro("Livro ponderado por arquivo ou stdin<br/>--ledger-report")
        end
        subgraph calculo["CLI e regras de rateio"]
            cli("Argumentos e roteamento<br/>Main.kt · main")
            igual("Rateio igual em centavos<br/>Main.kt · summarize / settle")
            pesos("Validação, cotas e saldos<br/>TravelLedger.kt")
        end
        subgraph saida["Saídas no terminal"]
            saldos("Saldos ou sugestões<br/>Main.kt · --resumo")
            relatorio("Totais, detalhes ou validação<br/>Main.kt · --ledger-report")
        end
        tsv -->|"fornece pagador e centavos"| cli
        livro -->|"fornece despesas e beneficiários"| cli
        cli -->|"divide igualmente"| igual
        cli -->|"interpreta livro ponderado"| pesos
        igual -->|"gera saldos ou transferências"| saldos
        pesos -->|"entrega dados para relatório"| relatorio
    end
    classDef entrada fill:#DCECFB,stroke:#587B9A,color:#172C42
    classDef regra fill:#DDF2E6,stroke:#498467,color:#193B2C
    classDef saidas fill:#FBE8D7,stroke:#A07146,color:#462D1A
    class tsv,livro entrada
    class cli,igual,pesos regra
    class saldos,relatorio saidas
    style MAPA fill:#e4e8fb,stroke:#9b8cba,color:#232642,rx:14,ry:14
```

A [CLI](Main.kt) escolhe o fluxo pelo comando. O legado divide cada despesa
entre todos os participantes e mostra as sugestões ou os saldos; o
[livro ponderado](TravelLedger.kt) considera somente os beneficiários de
cada despesa, com pesos quando informados. O relatório pode filtrar a
entrada sem alterá-la. Nenhum dos fluxos executa pagamentos.

## Como executar

Instale JDK 17+ e o compilador Kotlin 2.1.0 (ou compatível). Os comandos abaixo partem da raiz do repositório.

```sh
kotlinc Main.kt TravelLedger.kt TravelLedgerTests.kt -include-runtime -d app.jar
java -jar app.jar Ana,Bia,Caio examples/despesas.tsv
```

O exemplo fictício lista duas sugestões: Bia paga **1334 centavos** e
Caio paga **4333 centavos**, ambos a Ana. Cada linha TSV traz devedor,
credor e valor. Nada é gravado nem transferido.

Para experimentar com outro arquivo, mantenha o cabeçalho `pagador` e
`centavos` separados por tabulação, como em `examples/despesas.tsv`.
Informe os participantes separados por vírgula; cada pagador deve estar
nessa lista. Essa entrada divide cada despesa igualmente entre todos.
Para uma divisão com pesos ou beneficiários específicos, use o
[livro de despesas ponderadas](#livro-de-despesas-ponderadas-nova-implementação).

## Testes

```sh
kotlinc Main.kt TravelLedger.kt TravelLedgerTests.kt -include-runtime -d app.jar
java -jar app.jar --self-test
python3 tests/test_legacy_tsv.py app.jar -v
python3 tests/test_ledger_stdin.py app.jar -v
```

Os dois scripts requerem Python 3 e testam a CLI real, com entradas fictícias
em arquivos temporários e pela entrada padrão. Os testes cobrem invariantes e entradas inválidas. O [workflow de CI](.github/workflows/ci.yml) usa o mesmo compilador e testa também o livro ponderado e os comandos originais. O resultado de cada execução está na aba Actions, associado ao commit.

## Organização e limites

O comando original fica em `Main.kt`. O livro ponderado, o cálculo de saldos e as sugestões ficam em `TravelLedger.kt`, com testes em `TravelLedgerTests.kt`. O arquivo `examples/despesas.tsv` contém apenas dados fictícios.

O fluxo legado divide igualmente entre todos; o livro de despesas ponderadas, descrito abaixo, também aceita pesos. Não há suporte a moedas múltiplas. As transferências são sugestões de cálculo e não movimentam dinheiro. Gradle e interface estão no roteiro.

A proposta completa de evolução está em `ARQUITETURA.md`. As tecnologias propostas nessa arquitetura não devem ser interpretadas como dependências já implementadas.

## Próximas entregas

- [x] Cadastrar participantes e despesas — ampliar o núcleo atual até o fluxo completo.
- [x] Dividir valores com arredondamento correto — ampliar o núcleo atual até o fluxo completo.
- [x] Calcular saldos e exportar resumo — ampliar o núcleo atual até o fluxo completo.

Licença: ainda não definida.

## Roteiro de qualidade

Consulte o [guia de validação e manutenção](docs/GUIA_DE_VALIDACAO.md) para reproduzir testes, entender as limitações e revisar mudanças com segurança.


## Resumo por participante

```sh
java -jar app.jar --resumo Ana,Bia,Caio examples/despesas.tsv
```

A saída TSV informa valor pago, cota e saldo em centavos, preservando a ordem dos participantes. Saldo positivo significa valor a receber; negativo, valor a pagar. O total dos saldos é zero. Para uma despesa de 100 centavos paga por Ana, as cotas de Ana, Bia e Caio são 34, 33 e 33 centavos. O comando anterior continua exibindo as transferências sugeridas.

A função `summarize(people, expenses)` pode ser usada diretamente por outra interface. Não grava dados nem realiza transferências. Os dois modos legados (`--resumo` e sugestões de transferências) rejeitam nomes com tabulações ou quebras de linha para preservar os registros TSV. Também recusam controles ISO e caracteres Unicode de formatação, evitando controles de terminal na saída.

Se o TSV contiver um pagador desconhecido, um valor inválido ou um número
incorreto de colunas, a CLI aponta a linha do arquivo contando também as
linhas em branco, sem exibir um resumo ou uma transferência parcial.

### Extrato em reais

Encaminhe o resumo ao Tcl 8.6 para ver quanto cada pessoa pagou, sua cota e
quanto recebe ou paga no acerto. Os cálculos usam centavos inteiros.

```sh
java -jar app.jar --resumo Ana,Bia,Caio examples/despesas.tsv | tclsh extrato.tcl
```

Com o exemplo acima, o total da viagem é R$ 130,01. O extrato também aceita um
resumo salvo em UTF-8 pela entrada padrão.

## Livro de despesas ponderadas (nova implementação)

O fluxo original de divisão igual foi preservado. A nova classe `TravelLedger`
adiciona participantes com pesos, despesas com beneficiários selecionados,
pesos específicos por despesa, categorias, edição, remoção e simulações.

```sh
kotlinc Main.kt TravelLedger.kt TravelLedgerTests.kt -include-runtime -d app.jar
java -jar app.jar --self-test
java -jar app.jar --ledger-demo
java -jar app.jar --ledger-demo-tsv > viagem.tsv
java -jar app.jar --ledger-report viagem.tsv
java -jar app.jar --ledger-report viagem.tsv --categoria alimentação
java -jar app.jar --ledger-report viagem.tsv --despesa hotel
java -jar app.jar --ledger-report viagem.tsv --pagador Ana
java -jar app.jar --ledger-report viagem.tsv --pagador Ana --categoria hospedagem
java -jar app.jar --ledger-demo-tsv | java -jar app.jar --ledger-report -
```

Com `--categoria`, o relatório recalcula totais, saldos e transferências usando
somente as despesas daquela categoria, sem regravar o arquivo. Use o nome exato
da categoria. O relatório identifica a categoria selecionada mesmo quando não
há despesas correspondentes e o total é zero.

Com `--despesa ID`, veja quanto cada beneficiário deve por uma despesa
específica, quem pagou e o valor total. Use o ID exato, como `hotel` no
exemplo. Essa consulta não regrava o arquivo nem altera as cotas; use
`--categoria` separadamente se quiser o resumo de uma categoria.

Com `--pagador NOME`, confira apenas as despesas adiantadas pela pessoa,
usando o nome exato cadastrado. O relatório identifica o pagador e recalcula
as cotas e sugestões de transferência só para esse recorte, mantendo todos
os participantes. Se a pessoa não pagou nenhuma despesa, o total é zero.
Se um valor começar com `--`, use o sinal de igual, por exemplo
`--categoria=--totais`. A mesma sintaxe vale para pagador, beneficiário e
despesa. Sem o sinal de igual, a CLI rejeita um argumento iniciado por
`--` no lugar do valor, inclusive se for uma opção digitada incorretamente.

Combine `--pagador` e `--categoria` em qualquer ordem para selecionar somente
as despesas que atendem aos dois filtros. `--despesa` continua sendo uma
consulta separada. Nenhum filtro altera o arquivo original.

Para compartilhar apenas os totais, use `--totais`, por exemplo:
`java -jar app.jar --ledger-report viagem.tsv --categoria hospedagem --totais`.
A saída TSV tem o cabeçalho `despesas` e `total_centavos`, seguido por uma linha
com os dois inteiros. Uma seleção vazia produz `0` em ambas as colunas. Os
filtros de categoria e pagador continuam combináveis; nomes, categorias,
cotas, saldos e transferências não são exibidos. A opção não pode ser usada
junto com `--despesa` e não altera o arquivo.

Para verificar um livro antes de abrir relatórios, execute
`java -jar app.jar --ledger-report viagem.tsv --validar`. A entrada inteira
é conferida usando as mesmas regras do relatório; se válida, aparece apenas
`Livro TSV válido.`. O comando aceita arquivo ou entrada padrão, não grava
nada e não mostra nomes, valores nem sugestões de transferência na saída de
sucesso. Não combine com filtros, `--despesa` ou `--totais`.

Use `-` para ler o livro TSV de stdin, sem criar arquivo intermediário.
O mesmo limite de 2 MB e a mesma validação UTF-8 se aplicam.

Os valores são centavos inteiros (`Long`). A função `parseCents` usa `BigDecimal`
para interpretar valores como `12.34` sem perda de precisão. A divisão
ponderada utiliza `BigInteger` para evitar overflow intermediário e distribui
restos pelo método dos maiores resíduos, com desempate pela ordem dos
beneficiários. O saldo total é sempre zero e as transferências são apenas
**sugestões**; nenhum pagamento é realizado.

O livro recusa inclusões, edições e restaurações que somariam mais do que
o total representável em centavos. Uma edição rejeitada preserva o estado
anterior. Veja a [regra do total](docs/SPEC-TOTAL-VALIDO.md).

O formato TSV `ledger-v1` codifica campos de texto em Base64 URL-safe para
preservar nomes com acentos, tabulações e quebras de linha. É um formato
local de intercâmbio, não criptografia nem banco de dados. Arquivos externos
devem ser tratados como não confiáveis; registros e pesos inválidos falham
com erro em vez de alterar o livro de despesas. Campos numéricos malformados são diagnosticados pelo tipo do campo, sem repetir seu conteúdo.

A suíte de cenários executada por `--self-test` cobre arredondamento, pesos,
beneficiários, erros de entrada, reconciliação, operações reversíveis,
preview, exportação/importação TSV, Unicode, dinheiro e overflow. O livro recusa caracteres Unicode incompletos para que a exportação não troque nomes ou identificadores por outros caracteres; acentos e emojis válidos continuam preservados. Inclui regressões para arquivos inválidos ou acima de 2 MB, pesos duplicados e caracteres de controle. Os relatórios textuais escapam controles ISO e caracteres Unicode de formatação (incluindo controles direcionais), sem modificar os dados armazenados.

**Limites:** até 100 participantes e 10 mil despesas por instância; não
há persistência automática, interface gráfica, autenticação ou integração
bancária. A edição é em memória e a exportação é feita explicitamente.

## Código e roteiro de estudo

Como testar se os valores pagos e recebidos fecham após o arredondamento? O [guia de engenharia reversa](docs/ENGENHARIA_REVERSA.md) reúne o mapa dos módulos e uma pergunta técnica baseada no projeto.

Mantido por [João Junior](https://github.com/juniordev830).

Use `--ledger-report arquivo.tsv --beneficiario NOME` para listar o balanço
das despesas em que a pessoa participa do rateio, mesmo que outra tenha pago.
Combine com `--pagador`, `--categoria` ou `--totais`. O total é a soma das
despesas selecionadas, não apenas das cotas da pessoa. O livro não é alterado.

## Candidato interno versionado

O [guia do candidato 0.1.1](docs/CANDIDATO.md) explica como gerar e validar
um ZIP reproduzível de fontes, compilar a CLI extraída e medir a execução
com dados fictícios. As leituras recusam links simbólicos finais e arquivos
não regulares; erros de acesso não exibem caminhos privados. A ferramenta
não grava arquivos de entrada. Use diretórios sob seu controle e proteja
os relatórios detalhados. A licença autoral continua pendente; não é uma
distribuição comercial autorizada.
