import java.io.File
private const val LEDGER_REPORT_USAGE = "--ledger-report arquivo.tsv|- [--categoria nome] [--pagador nome] [--beneficiario nome] [--totais] | --ledger-report arquivo.tsv|- --despesa ID | --ledger-report arquivo.tsv|- --validar"

data class Expense(val payer: String, val cents: Long)
data class Transfer(val from: String, val to: String, val cents: Long)
data class ParticipantBalance(val person: String, val paid: Long, val share: Long, val balance: Long)
fun summarize(people: List<String>, expenses: List<Expense>): List<ParticipantBalance> {
    require(people.isNotEmpty() && people.all { it.isNotBlank() } && people.distinct().size == people.size) { "Participantes inválidos" }
    val paid = people.associateWith { 0L }.toMutableMap()
    var total = 0L
    for (expense in expenses) {
        require(expense.payer in paid && expense.cents >= 0) { "Despesa inválida" }
        total = Math.addExact(total, expense.cents)
        paid[expense.payer] = Math.addExact(paid.getValue(expense.payer), expense.cents)
    }
    return people.mapIndexed { index, person ->
        val share = total / people.size + if (index.toLong() < total % people.size) 1L else 0L
        ParticipantBalance(person, paid.getValue(person), share, paid.getValue(person) - share)
    }
}
fun settle(people: List<String>, expenses: List<Expense>): List<Transfer> {
    val balances = summarize(people, expenses).map { it.balance }.toMutableList()
    val transfers = mutableListOf<Transfer>()
    var debtor = 0; var creditor = 0
    while (true) {
        while (debtor < balances.size && balances[debtor] >= 0) debtor++
        while (creditor < balances.size && balances[creditor] <= 0) creditor++
        if (debtor == balances.size || creditor == balances.size) break
        val cents = minOf(-balances[debtor], balances[creditor])
        transfers += Transfer(people[debtor], people[creditor], cents)
        balances[debtor] += cents; balances[creditor] -= cents
    }
    check(balances.all { it == 0L }); return transfers
}
fun main(args: Array<String>) {
    try {
        if (args.contentEquals(arrayOf("--self-test"))) {
            val t = settle(listOf("Ana","Bia","Caio"), listOf(Expense("Ana", 100)))
            check(t == listOf(Transfer("Bia","Ana",33), Transfer("Caio","Ana",33)))
            check(settle(listOf("Ana"), listOf(Expense("Ana", 99))).isEmpty())
            check(runCatching { settle(listOf("Ana"), listOf(Expense("Bia", 1))) }.isFailure)
            check(runCatching { settle(listOf("Ana"), listOf(Expense("Ana", Long.MAX_VALUE),Expense("Ana",1))) }.isFailure)
            val summary = summarize(listOf("Ana", "Bia", "Caio"), listOf(Expense("Ana", 100)))
            check(summary == listOf(ParticipantBalance("Ana",100,34,66), ParticipantBalance("Bia",0,33,-33), ParticipantBalance("Caio",0,33,-33)))
            check(summary.sumOf { it.balance } == 0L)
            check(summarize(listOf("Ana","Bia"), emptyList()).all { it.balance == 0L && it.share == 0L })
            val split = summarize(listOf("Ana","Bia"), listOf(Expense("Ana",30),Expense("Ana",20),Expense("Bia",10)))
            check(split.map { it.paid } == listOf(50L,10L) && split.map { it.balance } == listOf(20L,-20L))
            check(summarize(listOf("Ana"),listOf(Expense("Ana",Long.MAX_VALUE))).single().balance == 0L)
            val ledgerScenarios = runLedgerTests()
            println("9 cenários originais OK + $ledgerScenarios cenários do ledger"); return
        }
        if (args.contentEquals(arrayOf("--ledger-demo")) || args.contentEquals(arrayOf("--ledger-demo-tsv"))) {
            val ledger = TravelLedger(listOf(Participant("Ana"), Participant("Bia"), Participant("Caio")))
            ledger.addExpense(LedgerExpense("hotel", "Ana", parseCents("150.00"), listOf("Ana", "Bia", "Caio"), category = "hospedagem"))
            ledger.addExpense(LedgerExpense("cafe", "Bia", parseCents("45.50"), listOf("Ana", "Bia"), category = "alimentação"))
            if (args[0] == "--ledger-demo-tsv") print(ledger.toTsv())
            else print(renderLedger(ledger.snapshot()))
            return
        }
        if (args.firstOrNull() == "--ledger-report") {
            val filters = mutableMapOf<String, String>()
            var totalsOnly = false
            var validateOnly = false
            require(args.size >= 2) { "Uso: $LEDGER_REPORT_USAGE" }
            val valueFlags = setOf("--categoria", "--despesa", "--pagador", "--beneficiario")
            var index = 2
            while (index < args.size) {
                val flag = args[index++]
                if (flag == "--totais") {
                    require(!totalsOnly) { "Uso: $LEDGER_REPORT_USAGE" }
                    totalsOnly = true
                } else if (flag == "--validar") {
                    require(!validateOnly) { "Uso: $LEDGER_REPORT_USAGE" }
                    validateOnly = true
                } else {
                    val name = flag.substringBefore('=')
                    require(name in valueFlags && name !in filters) { "Uso: $LEDGER_REPORT_USAGE" }
                    val value = if ('=' in flag) flag.substringAfter('=') else {
                        require(index < args.size && !args[index].startsWith("--")) {
                            "Uso: $LEDGER_REPORT_USAGE. Para um valor iniciado por --, use $name=valor."
                        }
                        args[index++]
                    }
                    filters[name] = value
                }
            }
            require("--despesa" !in filters || (filters.size == 1 && !totalsOnly)) {
                "Uso: $LEDGER_REPORT_USAGE"
            }
            require(!validateOnly || (filters.isEmpty() && !totalsOnly)) { "Uso: $LEDGER_REPORT_USAGE" }
            val text = if (args[1] == "-") readLedgerInput(System.`in`)
            else readLedgerFile(File(args[1]))
            val ledger = TravelLedger.fromTsv(text)
            if (validateOnly) {
                println("Livro TSV válido.")
                return
            }
            val expenseId = filters["--despesa"]
            if (expenseId != null) {
                val expense = requireNotNull(ledger.expense(expenseId)) { "Despesa não encontrada." }
                print(renderExpenseShares(expense, ledger.shares(expense)))
                return
            }
            val category = filters["--categoria"]
            val payer = filters["--pagador"]
            val beneficiary = filters["--beneficiario"]
            val report = when {
                beneficiary != null -> ledger.snapshotForBeneficiary(beneficiary, payer, category)
                payer != null && category != null -> ledger.snapshotForPayerAndCategory(payer, category)
                payer != null -> ledger.snapshotForPayer(payer)
                category != null -> ledger.snapshotForCategory(category)
                else -> ledger.snapshot()
            }
            if (totalsOnly) {
                println("despesas\ttotal_centavos")
                println("${report.expenseCount}\t${report.totalCents}")
            } else if (beneficiary != null) {
                print(renderLedgerForBeneficiary(report, beneficiary, payer, category))
            } else if (payer != null) {
                print(renderLedgerForPayer(report, payer, category))
            } else {
                print(renderLedger(report, category))
            }
            return
        }
        val showSummary = args.firstOrNull() == "--resumo"
        val input = if (showSummary) args.drop(1) else args.toList()
        require(input.size == 2) { "Uso: java -jar app.jar [--resumo] Ana,Bia,Caio despesas.tsv | --ledger-demo | --ledger-demo-tsv | $LEDGER_REPORT_USAGE" }
        val people = input[0].split(',')
        require(people.none { name -> name.any { it == '\t' || it == '\r' || it == '\n' } }) { "Participante contém delimitador TSV" }
        require(people.none { name ->
            name.codePoints().anyMatch { code ->
                Character.isISOControl(code) || Character.getType(code) == Character.FORMAT.toInt()
            }
        }) { "Participante contém caracteres de controle ou formatação" }
        val participants = people.toSet()
        val rows = readLedgerFile(File(input[1])).lineSequence().withIndex()
            .filter { it.value.isNotBlank() }.iterator()
        require(rows.hasNext() && rows.next().value == "pagador\tcentavos") { "Cabeçalho TSV inválido" }
        val expenses = rows.asSequence().map { (index, row) ->
            val columns = row.split('\t')
            val line = index + 1
            require(columns.size == 2) { "Linha $line: esperadas duas colunas (pagador e centavos)" }
            require(columns[0] in participants) { "Linha $line: pagador não está entre os participantes" }
            val cents = columns[1].toLongOrNull()
            require(cents != null && cents >= 0) { "Linha $line: centavos devem ser um inteiro não negativo de 64 bits" }
            Expense(columns[0], cents)
        }.toList()
        if (showSummary) {
            val summary = summarize(people, expenses)
            println("participante\tpago_centavos\tcota_centavos\tsaldo_centavos")
            for (row in summary) println("${row.person}\t${row.paid}\t${row.share}\t${row.balance}")
        } else {
            for (t in settle(people, expenses)) println("${t.from}\t${t.to}\t${t.cents} centavos")
        }
    } catch (e: Exception) { System.err.println("Erro: ${e.message}"); kotlin.system.exitProcess(2) }
}

