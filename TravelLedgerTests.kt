import java.io.File

/** Executable domain scenarios; no third-party test runner required. */
fun runLedgerTests(): Int {
    var passed = 0
    fun scenario(name: String, block: () -> Unit) {
        try {
            block()
            passed++
        } catch (error: Throwable) {
            throw AssertionError("Falha no cenário: " + name, error)
        }
    }
    fun fails(block: () -> Unit) {
        check(runCatching(block).isFailure) { "Operação inválida deveria falhar" }
    }
    fun trio(): TravelLedger = TravelLedger(
        listOf(Participant("Ana"), Participant("Bia"), Participant("Caio"))
    )
    fun expense(
        cents: Long = 100,
        payer: String = "Ana",
        beneficiaries: List<String> = listOf("Ana", "Bia", "Caio")
    ) = LedgerExpense("e1", payer, cents, beneficiaries)

    scenario("filtra pelo beneficiário e não pelo pagador") {
        val ledger = trio()
        ledger.addExpense(LedgerExpense("e1", "Ana", 100, listOf("Bia"), category = "alimentação"))
        ledger.addExpense(LedgerExpense("e2", "Bia", 50, listOf("Caio"), category = "alimentação"))
        ledger.addExpense(LedgerExpense("e3", "Ana", 75, listOf("Bia"), category = "viagem"))
        val before = ledger.toTsv()
        check(ledger.snapshotForBeneficiary("Bia").totalCents == 175L)
        check(ledger.snapshotForBeneficiary("Bia", "Ana", "alimentação").totalCents == 100L)
        check(ledger.snapshotForBeneficiary("Bia", "Bia").totalCents == 0L)
        fails { ledger.snapshotForBeneficiary("Desconhecido") }
        check(ledger.toTsv() == before)
    }
    scenario("Unicode incompleto não corrompe identificadores nem o saldo no TSV") {
        fails { TravelLedger(listOf(Participant("Pessoa \uD800"), Participant("Pessoa ?"))) }
        val ledger = TravelLedger(listOf(Participant("Ana 🚲"), Participant("Bia")))
        val original = LedgerExpense("e1", "Ana 🚲", 101, listOf("Ana 🚲", "Bia"), note = "Ônibus 🚌")
        ledger.addExpense(original)
        val antes = ledger.toTsv()
        for (malformed in listOf(
            original.copy(id = "e2\uD800"),
            original.copy(id = "e2", category = "Mercado \uDC00"),
            original.copy(id = "e2", note = "\uD800")
        )) {
            fails { ledger.addExpense(malformed) }
            check(ledger.toTsv() == antes)
        }
        fails { ledger.replaceExpense("e1", original.copy(cents = 999, note = "\uDC00")) }
        val recovered = TravelLedger.fromTsv(ledger.toTsv())
        check(ledger.toTsv() == antes && recovered.expense("e1") == original)
        check(recovered.snapshot() == ledger.snapshot() && recovered.snapshot().totalCents == 101L)
    }
    scenario("participantes não podem ser vazios") {
        fails { TravelLedger(emptyList()) }
    }
    scenario("nomes duplicados são rejeitados") {
        fails { TravelLedger(listOf(Participant("Ana"), Participant("Ana"))) }
    }
    scenario("pesos inválidos são rejeitados") {
        fails { TravelLedger(listOf(Participant("Ana", 0))) }
        fails { TravelLedger(listOf(Participant("Ana", -1))) }
    }
    scenario("nomes vazios são rejeitados") {
        fails { TravelLedger(listOf(Participant(" "))) }
    }
    scenario("limite de participantes") {
        fails { TravelLedger((1..101).map { Participant("P" + it) }) }
    }
    scenario("divisão igual preserva centavos") {
        val ledger = trio()
        check(ledger.shares(expense()) == mapOf("Ana" to 34L, "Bia" to 33L, "Caio" to 33L))
    }
    scenario("um centavo não se perde") {
        val ledger = trio()
        check(ledger.shares(expense(1)) == mapOf("Ana" to 1L, "Bia" to 0L, "Caio" to 0L))
    }
    scenario("zero centavos distribui zero") {
        check(trio().shares(expense(0)).values.all { it == 0L })
    }
    scenario("pesos padrão dos participantes") {
        val ledger = TravelLedger(
            listOf(Participant("Ana", 1), Participant("Bia", 2), Participant("Caio", 3))
        )
        check(ledger.shares(expense()) == mapOf("Ana" to 17L, "Bia" to 33L, "Caio" to 50L))
    }
    scenario("pesos específicos substituem o padrão") {
        val ledger = trio()
        val item = expense().copy(weights = mapOf("Ana" to 2, "Bia" to 1, "Caio" to 1))
        check(ledger.shares(item) == mapOf("Ana" to 50L, "Bia" to 25L, "Caio" to 25L))
    }
    scenario("pagador pode não ser beneficiário") {
        val ledger = trio()
        val item = expense(100, "Ana", listOf("Bia", "Caio"))
        ledger.addExpense(item)
        check(ledger.balances().first().netCents == 100L)
        check(ledger.settlements().size == 2)
    }
    scenario("beneficiário desconhecido é rejeitado") {
        fails { trio().addExpense(expense().copy(beneficiaries = listOf("Dora"))) }
    }
    scenario("pagador desconhecido é rejeitado") {
        fails { trio().addExpense(expense().copy(payer = "Dora")) }
    }
    scenario("beneficiários duplicados são rejeitados") {
        fails { trio().addExpense(expense().copy(beneficiaries = listOf("Ana", "Ana"))) }
    }
    scenario("despesa precisa de beneficiários") {
        fails { trio().addExpense(expense().copy(beneficiaries = emptyList())) }
    }
    scenario("peso de pessoa ausente é rejeitado") {
        fails { trio().addExpense(expense().copy(weights = mapOf("Dora" to 2))) }
    }
    scenario("peso zero é rejeitado") {
        fails { trio().addExpense(expense().copy(weights = mapOf("Ana" to 0))) }
    }
    scenario("relatório por categoria recalcula saldos e transferências sem alterar o livro") {
        val ledger = trio()
        ledger.addExpense(expense(90).copy(category = "alimentação"))
        ledger.addExpense(expense(600, "Bia").copy(id = "e2", category = "hospedagem"))
        val before = ledger.toTsv()
        val report = ledger.snapshotForCategory("alimentação")
        check(report.expenseCount == 1 && report.totalCents == 90L)
        check(report.categoryTotals == mapOf("alimentação" to 90L))
        check(report.balances.map { it.netCents } == listOf(60L, -30L, -30L))
        check(report.transfers == listOf(Transfer("Bia", "Ana", 30L), Transfer("Caio", "Ana", 30L)))
        val missing = ledger.snapshotForCategory("passeio")
        check(missing.totalCents == 0L && missing.balances.all { it.netCents == 0L })
        check(missing.transfers.isEmpty() && missing.categoryTotals.isEmpty())
        fails { ledger.snapshotForCategory(" ") }
        check(ledger.toTsv() == before)
    }
    scenario("despesa negativa é rejeitada") {
        fails { trio().addExpense(expense(-1)) }
    }
    scenario("ID vazio é rejeitado") {
        fails { trio().addExpense(expense().copy(id = "")) }
    }
    scenario("categoria vazia é rejeitada") {
        fails { trio().addExpense(expense().copy(category = " ")) }
    }
    scenario("IDs duplicados não sobrescrevem dados") {
        val ledger = trio()
        ledger.addExpense(expense())
        fails { ledger.addExpense(expense(200)) }
        check(ledger.expense("e1")?.cents == 100L)
    }
    scenario("coleções consultadas não podem mudar os participantes do livro") {
        val input = mutableListOf(Participant("Ana"), Participant("Bia"), Participant("Caio"))
        val ledger = TravelLedger(input)
        input.clear()
        val before = ledger.toTsv()
        fails { (ledger.members as MutableList).removeAt(1) }
        check(ledger.members.map { it.name } == listOf("Ana", "Bia", "Caio"))
        check(ledger.toTsv() == before)
    }
    scenario("consultar despesas não permite alterar os saldos por referência") {
        val ledger = trio()
        val names = mutableListOf("Ana", "Bia", "Caio")
        val weights = linkedMapOf("Ana" to 2, "Bia" to 1, "Caio" to 1)
        ledger.addExpense(expense(100, beneficiaries = names).copy(weights = weights))
        val before = ledger.snapshot()
        val tsv = ledger.toTsv()
        names.clear()
        weights.clear()
        val detail = checkNotNull(ledger.expense("e1"))
        fails { (detail.beneficiaries as MutableList).removeAt(2) }
        fails { (ledger.listExpenses().single().weights as MutableMap)["Ana"] = 50 }
        check(ledger.snapshot() == before && ledger.toTsv() == tsv)

        ledger.replaceExpense("e1", expense(200).copy(weights = mapOf("Ana" to 2, "Bia" to 1)))
        val after = ledger.snapshot()
        fails { (ledger.expensesFor("Ana").single().beneficiaries as MutableList).clear() }
        fails { (ledger.expensesByCategory("general").single().weights as MutableMap).clear() }
        check(ledger.snapshot() == after && after.totalCents == 200L)
    }
    scenario("saldo de três pessoas é reconciliado") {
        val ledger = trio()
        ledger.addExpense(expense())
        check(ledger.balances().map { it.netCents } == listOf(66L, -33L, -33L))
        check(ledger.settlements() == listOf(
            Transfer("Bia", "Ana", 33),
            Transfer("Caio", "Ana", 33)
        ))
    }
    scenario("pagamentos cruzados geram transferências válidas") {
        val ledger = trio()
        ledger.addExpense(expense(300))
        ledger.addExpense(expense(90, "Bia").copy(id = "e2"))
        check(ledger.reconciles(ledger.settlements()))
    }
    scenario("relatório consistente com o acerto antes e depois de editar") {
        val ledger = trio()
        ledger.addExpense(expense(101).copy(weights = mapOf("Ana" to 2)))
        ledger.addExpense(expense(39, "Bia", listOf("Caio")).copy(id = "e2"))
        val before = ledger.snapshot()
        check(before.totalCents == 140L)
        check(before.balances.map { it.netCents } == listOf(50L, 14L, -64L))
        check(before.transfers == listOf(Transfer("Caio", "Ana", 50), Transfer("Caio", "Bia", 14)))
        check(ledger.reconciles(before.transfers))
        ledger.replaceExpense("e2", expense(29, "Bia", listOf("Caio")).copy(id = "e2"))
        val after = ledger.snapshot()
        check(after.totalCents == 130L)
        check(after.balances == ledger.balances())
        check(after.transfers == ledger.settlements())
        check(ledger.reconciles(after.transfers) && !ledger.reconciles(before.transfers))
    }
    scenario("reconciliação rejeita transferência falsa") {
        val ledger = trio()
        ledger.addExpense(expense())
        check(!ledger.reconciles(listOf(Transfer("Bia", "Ana", 32))))
    }
    scenario("reconciliação rejeita participantes desconhecidos") {
        val ledger = trio()
        ledger.addExpense(expense())
        check(!ledger.reconciles(listOf(Transfer("Dora", "Ana", 10))))
    }
    scenario("reconciliação rejeita auto-transferência") {
        check(!trio().reconciles(listOf(Transfer("Ana", "Ana", 1))))
    }
    scenario("substituição atualiza despesa existente") {
        val ledger = trio()
        ledger.addExpense(expense())
        ledger.replaceExpense("e1", expense(300))
        check(ledger.snapshot().totalCents == 300L)
    }
    scenario("substituição inválida não altera despesa") {
        val ledger = trio()
        ledger.addExpense(expense())
        fails { ledger.replaceExpense("e1", expense(-1)) }
        check(ledger.expense("e1")?.cents == 100L)
    }
    scenario("substituição não muda identificador") {
        val ledger = trio()
        ledger.addExpense(expense())
        fails { ledger.replaceExpense("e1", expense().copy(id = "e2")) }
    }
    scenario("remoção é reversível por novo cadastro") {
        val ledger = trio()
        ledger.addExpense(expense())
        check(ledger.removeExpense("e1") != null)
        check(ledger.removeExpense("e1") == null)
        ledger.addExpense(expense())
        check(ledger.listExpenses().size == 1)
    }
    scenario("consulta por pessoa considera pagador e beneficiário") {
        val ledger = trio()
        ledger.addExpense(expense(100, "Ana", listOf("Bia")))
        check(ledger.expensesFor("Ana").size == 1)
        check(ledger.expensesFor("Bia").size == 1)
        check(ledger.expensesFor("Caio").isEmpty())
    }
    scenario("consulta de pessoa desconhecida falha") {
        fails { trio().expensesFor("Dora") }
    }
    scenario("categorias somam sem arredondamento") {
        val ledger = trio()
        ledger.addExpense(expense().copy(category = "alimentação"))
        ledger.addExpense(expense(50).copy(id = "e2", category = "alimentação"))
        check(ledger.categoryTotals()["alimentação"] == 150L)
        check(ledger.expensesByCategory("alimentação").size == 2)
    }
    scenario("preview não altera a viagem original") {
        val ledger = trio()
        ledger.addExpense(expense())
        val future = ledger.preview(expense(50).copy(id = "e2"))
        check(future.totalCents == 150L)
        check(ledger.snapshot().totalCents == 100L)
    }
    scenario("TSV preserva Unicode e caracteres especiais") {
        val ledger = TravelLedger(listOf(Participant("João"), Participant("Ana\tBia")))
        ledger.addExpense(LedgerExpense(
            "café", "João", 333, listOf("João", "Ana\tBia"),
            category = "refeições", note = "linha 1\nlinha 2"
        ))
        val restored = TravelLedger.fromTsv(ledger.toTsv())
        check(restored.members == ledger.members)
        check(restored.listExpenses() == ledger.listExpenses())
        check(restored.snapshot() == ledger.snapshot())
    }
    scenario("TSV vazio preserva participantes") {
        val ledger = trio()
        val restored = TravelLedger.fromTsv(ledger.toTsv())
        check(restored.members == ledger.members)
        check(restored.listExpenses().isEmpty())
    }
    scenario("TSV rejeita versão desconhecida") {
        fails { TravelLedger.fromTsv("ledger-v2\n") }
    }
    scenario("TSV rejeita registros desconhecidos") {
        fails { TravelLedger.fromTsv("ledger-v1\nunknown\tbad\n") }
    }
    scenario("TSV rejeita participantes após despesas") {
        val ledger = trio()
        ledger.addExpense(expense())
        val serialized = ledger.toTsv()
        fails { TravelLedger.fromTsv(serialized + "participant\tQW5h\t1\n") }
    }
    scenario("valores monetários usam BigDecimal") {
        check(parseCents("12.34") == 1234L)
        check(parseCents("0.01") == 1L)
        check(parseCents("0") == 0L)
    }
    scenario("não aceita arredondamento silencioso") {
        fails { parseCents("0.001") }
        fails { parseCents("-1") }
    }
    scenario("formatação monetária é exata") {
        check(formatCents(1234) == "12.34")
        check(formatCents(1) == "0.01")
    }
    scenario("total fora do limite não altera o livro") {
        val ledger = trio()
        ledger.addExpense(expense(Long.MAX_VALUE))
        val original = ledger.toTsv()
        val extra = expense(1).copy(id = "e2")
        val error = runCatching { ledger.addExpense(extra) }.exceptionOrNull()
        check(error is IllegalArgumentException && error.message!!.contains("Total"))
        fails { ledger.preview(extra) }
        check(ledger.toTsv() == original && ledger.snapshot().totalCents == Long.MAX_VALUE)
        check(TravelLedger.fromTsv(original).snapshot().totalCents == Long.MAX_VALUE)
        val entry = original.lineSequence().first { it.startsWith("expense\t") }
        val overflowLine = entry.split('\t').toMutableList().apply {
            this[1] = "ZTI" // Base64 URL-safe for e2
            this[3] = "1"
        }.joinToString("\t")
        fails { TravelLedger.fromTsv(original + overflowLine + "\n") }
    }
    scenario("substituição preserva estado no erro e remoção libera total") {
        val ledger = trio()
        ledger.addExpense(expense(Long.MAX_VALUE - 1))
        ledger.addExpense(expense(1).copy(id = "e2"))
        val original = ledger.toTsv()
        fails { ledger.replaceExpense("e2", expense(2).copy(id = "e2")) }
        check(ledger.toTsv() == original)
        ledger.replaceExpense("e1", expense(Long.MAX_VALUE - 2))
        ledger.replaceExpense("e2", expense(2).copy(id = "e2"))
        check(ledger.snapshot().totalCents == Long.MAX_VALUE)
        check(ledger.removeExpense("e2")?.cents == 2L)
        check(ledger.removeExpense("ausente") == null)
        ledger.addExpense(expense(2).copy(id = "e3"))
        check(ledger.snapshot().totalCents == Long.MAX_VALUE)
    }
    scenario("relatório mostra totais e sugestões") {
        val ledger = trio()
        ledger.addExpense(expense())
        val output = renderLedger(ledger.snapshot())
        check(output.contains("Despesas: 1"))
        check(output.contains("Ana"))
        check(output.contains("Bia -> Ana"))
    }
    scenario("grande valor é dividido sem multiplicação overflow") {
        val ledger = trio()
        val portions = ledger.shares(expense(Long.MAX_VALUE))
        check(portions.values.fold(0L) { total, value -> Math.addExact(total, value) }
            == Long.MAX_VALUE)
    }
    scenario("relatório escapa controles sem alterar os dados") {
        val ledger = TravelLedger(listOf(Participant("Ana\tBia")))
        ledger.addExpense(LedgerExpense("e1", "Ana\tBia", 100, listOf("Ana\tBia"), category = "refeições\nfora"))
        val report = renderLedger(ledger.snapshot())
        check("Ana\\u0009Bia" in report)
        check("refeições\\u000Afora" in report)
        check("Ana\tBia" !in report)
    }
    scenario("TSV limita entrada e saída") {
        fails { TravelLedger.fromTsv("x".repeat(MAX_LEDGER_BYTES + 1)) }
        val large = trio()
        repeat(2_000) { index ->
            large.addExpense(LedgerExpense("bulk-$index", "Ana", 1, listOf("Ana"), note = "x".repeat(1_000)))
        }
        fails { large.toTsv() }
    }
    scenario("pesos repetidos no TSV são rejeitados") {
        val ledger = trio()
        ledger.addExpense(expense().copy(weights = mapOf("Ana" to 2)))
        val tsv = ledger.toTsv().replace("QW5h:2", "QW5h:2,QW5h:3")
        fails { TravelLedger.fromTsv(tsv) }
    }
    scenario("arquivo inválido ou acima do limite é rejeitado") {
        val invalid = File.createTempFile("ledger-invalid-", ".tsv")
        try {
            invalid.writeBytes(byteArrayOf(0xC3.toByte(), 0x28))
            fails { readLedgerFile(invalid) }
        } finally { invalid.delete() }
        val oversized = File.createTempFile("ledger-large-", ".tsv")
        try {
            oversized.writeBytes(ByteArray(MAX_LEDGER_BYTES + 1))
            fails { readLedgerFile(oversized) }
        } finally { oversized.delete() }
    }
    scenario("relatório escapa controles direcionais Unicode") {
        val name = "Ana\u202EBia"
        val ledger = TravelLedger(listOf(Participant(name)))
        ledger.addExpense(LedgerExpense("e1", name, 100, listOf(name), category = "viagem\u2066"))
        val report = renderLedger(ledger.snapshot())
        check("Ana\\u202EBia" in report)
        check("viagem\\u2066" in report)
        check('\u202E' !in report && '\u2066' !in report)
    }
    return passed
}
