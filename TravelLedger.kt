import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.io.File
import java.io.InputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.InvalidPathException
import java.nio.charset.CharacterCodingException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Collections

const val MAX_LEDGER_BYTES = 2_000_000

data class Participant(val name: String, val weight: Int = 1)

data class LedgerExpense(
    val id: String,
    val payer: String,
    val cents: Long,
    val beneficiaries: List<String>,
    val weights: Map<String, Int> = emptyMap(),
    val category: String = "general",
    val note: String = ""
)

data class LedgerParticipantBalance(
    val name: String,
    val paidCents: Long,
    val owedCents: Long,
    val netCents: Long
)

data class LedgerSnapshot(
    val expenseCount: Int,
    val totalCents: Long,
    val balances: List<LedgerParticipantBalance>,
    val categoryTotals: Map<String, Long>,
    val transfers: List<Transfer>
)

/** Offline weighted expense ledger: no floating-point money or actual payments. */
class TravelLedger(participants: List<Participant>) {
    val members: List<Participant> = Collections.unmodifiableList(ArrayList(participants))
    private val byName: Map<String, Participant>
    private val entries = linkedMapOf<String, LedgerExpense>()
    private var totalCents = 0L

    init {
        require(members.isNotEmpty() && members.size <= 100) {
            "A viagem precisa de 1 a 100 participantes"
        }
        require(members.all { it.name.isNotBlank() && it.name.length <= 80 && it.weight > 0 }) {
            "Participante ou peso inválido"
        }
        require(members.map { it.name }.distinct().size == members.size) {
            "Participantes duplicados"
        }
        members.forEach { requireCompleteUnicode(it.name, "Participante") }
        byName = members.associateBy { it.name }
    }

    fun listExpenses(): List<LedgerExpense> = entries.values.toList()

    fun expense(id: String): LedgerExpense? = entries[id]

    fun addExpense(expense: LedgerExpense) {
        validateExpense(expense)
        require(!entries.containsKey(expense.id)) { "Identificador de despesa duplicado" }
        require(entries.size < 10000) { "Limite de despesas atingido" }
        val nextTotal = checkedTotal(totalCents, expense.cents)
        entries[expense.id] = freezeExpense(expense)
        totalCents = nextTotal
    }

    fun replaceExpense(id: String, replacement: LedgerExpense) {
        val prior = requireNotNull(entries[id]) { "Despesa não encontrada" }
        require(id == replacement.id) { "Identificador não pode ser alterado" }
        validateExpense(replacement)
        val nextTotal = checkedTotal(totalCents - prior.cents, replacement.cents)
        entries[id] = freezeExpense(replacement)
        totalCents = nextTotal
    }

    fun removeExpense(id: String): LedgerExpense? {
        val removed = entries.remove(id) ?: return null
        totalCents -= removed.cents
        return removed
    }

    /** Own a copy and prevent read callers from modifying the stored record. */
    private fun freezeExpense(expense: LedgerExpense): LedgerExpense = expense.copy(
        beneficiaries = Collections.unmodifiableList(ArrayList(expense.beneficiaries)),
        weights = Collections.unmodifiableMap(LinkedHashMap(expense.weights))
    )

    private fun checkedTotal(base: Long, added: Long): Long {
        require(added <= Long.MAX_VALUE - base) { "Total das despesas excede o limite em centavos" }
        return base + added
    }

    fun expensesFor(name: String): List<LedgerExpense> {
        require(name in byName) { "Participante desconhecido" }
        return entries.values.filter { it.payer == name || name in it.beneficiaries }
    }

    fun expensesByCategory(category: String): List<LedgerExpense> =
        entries.values.filter { it.category == category }

    private fun requireCompleteUnicode(text: String, field: String) {
        // UTF-8 encoding would silently replace isolated surrogates and could
        // merge distinct identifiers in the exported ledger.
        require(text.codePoints().noneMatch { it in 0xD800..0xDFFF }) {
            "$field contém caracteres Unicode incompletos"
        }
    }

    private fun validateExpense(expense: LedgerExpense) {
        require(expense.id.isNotBlank() && expense.id.length <= 100) { "ID inválido" }
        require(expense.payer in byName) { "Pagador desconhecido" }
        require(expense.cents >= 0) { "Valor negativo" }
        require(expense.beneficiaries.isNotEmpty()) { "Sem beneficiários" }
        require(expense.beneficiaries.size == expense.beneficiaries.distinct().size) {
            "Beneficiários duplicados"
        }
        require(expense.beneficiaries.all { it in byName }) { "Beneficiário desconhecido" }
        require(expense.weights.keys.all { it in expense.beneficiaries }) {
            "Peso para pessoa fora da despesa"
        }
        require(expense.weights.values.all { it > 0 }) { "Peso inválido" }
        require(expense.category.isNotBlank() && expense.category.length <= 80) {
            "Categoria inválida"
        }
        require(expense.note.length <= 1000) { "Nota muito longa" }
        requireCompleteUnicode(expense.id, "ID")
        requireCompleteUnicode(expense.category, "Categoria")
        requireCompleteUnicode(expense.note, "Nota")
    }

    /** Largest-remainder allocation, stable in beneficiary order. */
    fun shares(expense: LedgerExpense): Map<String, Long> {
        validateExpense(expense)
        val weights = expense.beneficiaries.map { name ->
            expense.weights[name] ?: byName.getValue(name).weight
        }
        val totalWeight = weights.fold(BigInteger.ZERO) { acc, weight ->
            acc.add(BigInteger.valueOf(weight.toLong()))
        }
        val amount = BigInteger.valueOf(expense.cents)
        val allocated = MutableList(weights.size) { 0L }
        val remainders = mutableListOf<Pair<Int, BigInteger>>()
        var distributed = 0L

        for (index in weights.indices) {
            val numerator = amount.multiply(BigInteger.valueOf(weights[index].toLong()))
            val qr = numerator.divideAndRemainder(totalWeight)
            allocated[index] = qr[0].longValueExact()
            distributed = Math.addExact(distributed, allocated[index])
            remainders += index to qr[1]
        }

        var remaining = Math.subtractExact(expense.cents, distributed)
        for ((index, _) in remainders.sortedWith(
            compareByDescending<Pair<Int, BigInteger>> { it.second }.thenBy { it.first }
        )) {
            if (remaining == 0L) break
            allocated[index] = Math.addExact(allocated[index], 1L)
            remaining--
        }
        check(remaining == 0L)
        return expense.beneficiaries.indices.associate { index ->
            expense.beneficiaries[index] to allocated[index]
        }
    }

    fun balances(): List<LedgerParticipantBalance> {
        val paid = members.associate { it.name to 0L }.toMutableMap()
        val owed = members.associate { it.name to 0L }.toMutableMap()
        for (entry in entries.values) {
            paid[entry.payer] = Math.addExact(paid.getValue(entry.payer), entry.cents)
            for ((name, share) in shares(entry)) {
                owed[name] = Math.addExact(owed.getValue(name), share)
            }
        }
        val result = members.map { member ->
            val name = member.name
            LedgerParticipantBalance(
                name,
                paid.getValue(name),
                owed.getValue(name),
                Math.subtractExact(paid.getValue(name), owed.getValue(name))
            )
        }
        check(result.fold(0L) { total, item -> Math.addExact(total, item.netCents) } == 0L)
        return result
    }

    /** Greedy deterministic transfers, without moving any money. */
    fun settlements(): List<Transfer> = settlements(balances())

    private fun settlements(balances: List<LedgerParticipantBalance>): List<Transfer> {
        val debtors = balances.filter { it.netCents < 0 }.map {
            it.name to -it.netCents
        }.toMutableList()
        val creditors = balances.filter { it.netCents > 0 }.map {
            it.name to it.netCents
        }.toMutableList()
        val transfers = mutableListOf<Transfer>()
        var debtorIndex = 0
        var creditorIndex = 0

        while (debtorIndex < debtors.size && creditorIndex < creditors.size) {
            val debtor = debtors[debtorIndex]
            val creditor = creditors[creditorIndex]
            val amount = minOf(debtor.second, creditor.second)
            check(amount > 0L)
            transfers += Transfer(debtor.first, creditor.first, amount)
            debtors[debtorIndex] = debtor.first to (debtor.second - amount)
            creditors[creditorIndex] = creditor.first to (creditor.second - amount)
            if (debtors[debtorIndex].second == 0L) debtorIndex++
            if (creditors[creditorIndex].second == 0L) creditorIndex++
        }
        check(debtors.all { it.second == 0L } && creditors.all { it.second == 0L })
        check(reconciles(balances, transfers))
        return transfers
    }

    fun reconciles(transfers: List<Transfer>): Boolean = reconciles(balances(), transfers)

    private fun reconciles(balances: List<LedgerParticipantBalance>, transfers: List<Transfer>): Boolean {
        val remaining = balances.associate { it.name to it.netCents }.toMutableMap()
        for (transfer in transfers) {
            if (transfer.from !in remaining || transfer.to !in remaining ||
                transfer.from == transfer.to || transfer.cents <= 0L) return false
            try {
                remaining[transfer.from] =
                    Math.addExact(remaining.getValue(transfer.from), transfer.cents)
                remaining[transfer.to] =
                    Math.subtractExact(remaining.getValue(transfer.to), transfer.cents)
            } catch (_: ArithmeticException) {
                return false
            }
        }
        return remaining.values.all { it == 0L }
    }

    fun categoryTotals(): Map<String, Long> {
        val totals = sortedMapOf<String, Long>()
        for (entry in entries.values) {
            totals[entry.category] = Math.addExact(totals[entry.category] ?: 0L, entry.cents)
        }
        return totals
    }

    fun snapshot(): LedgerSnapshot {
        val balances = balances()
        return LedgerSnapshot(
            expenseCount = entries.size,
            totalCents = totalCents,
            balances = balances,
            categoryTotals = categoryTotals(),
            transfers = settlements(balances)
        )
    }

    /** Recalculate balances and transfers from only the selected expenses. */
    fun snapshotForCategory(category: String): LedgerSnapshot {
        require(category.isNotBlank() && category.length <= 80) { "Categoria inválida" }
        return snapshotForSelection { it.category == category }
    }

    /** Recalculate from only expenses paid by this participant, not just owed by them. */
    fun snapshotForPayer(payer: String): LedgerSnapshot {
        require(payer in byName) { "Participante desconhecido" }
        return snapshotForSelection { it.payer == payer }
    }

    /** Recalculate using only expenses matching both filters. */
    internal fun snapshotForPayerAndCategory(payer: String, category: String): LedgerSnapshot {
        require(payer in byName) { "Participante desconhecido" }
        require(category.isNotBlank() && category.length <= 80) { "Categoria inválida" }
        return snapshotForSelection { it.payer == payer && it.category == category }
    }

    /** Select expenses whose shares include the beneficiary, not only expenses they paid. */
    fun snapshotForBeneficiary(beneficiary: String, payer: String? = null, category: String? = null): LedgerSnapshot {
        require(beneficiary in byName && (payer == null || payer in byName)) { "Participante desconhecido" }
        require(category == null || (category.isNotBlank() && category.length <= 80)) { "Categoria inválida" }
        return snapshotForSelection {
            beneficiary in it.beneficiaries && (payer == null || it.payer == payer) &&
                (category == null || it.category == category)
        }
    }

    private fun snapshotForSelection(include: (LedgerExpense) -> Boolean): LedgerSnapshot {
        val selection = TravelLedger(members)
        for (entry in entries.values) {
            if (include(entry)) selection.addExpense(entry)
        }
        return selection.snapshot()
    }

    fun preview(expense: LedgerExpense): LedgerSnapshot {
        val copy = TravelLedger(members)
        for (existing in entries.values) copy.addExpense(existing)
        copy.addExpense(expense)
        return copy.snapshot()
    }

    fun toTsv(): String {
        val lines = mutableListOf("ledger-v1")
        for (person in members) {
            lines += listOf("participant", encode(person.name), person.weight.toString())
                .joinToString("\t")
        }
        for (entry in entries.values) {
            val beneficiaries = entry.beneficiaries.joinToString(",") { encode(it) }
            val weights = entry.weights.toSortedMap().entries.joinToString(",") {
                encode(it.key) + ":" + it.value
            }
            lines += listOf(
                "expense", encode(entry.id), encode(entry.payer), entry.cents.toString(),
                beneficiaries, weights, encode(entry.category), encode(entry.note)
            ).joinToString("\t")
        }
        val output = lines.joinToString("\n", postfix = "\n")
        require(output.toByteArray(StandardCharsets.UTF_8).size <= MAX_LEDGER_BYTES) { "Livro TSV excede 2 MB" }
        return output
    }

    companion object {
        private val encoder = Base64.getUrlEncoder().withoutPadding()
        private val decoder = Base64.getUrlDecoder()

        private fun encode(value: String): String =
            encoder.encodeToString(value.toByteArray(StandardCharsets.UTF_8))

        private fun decode(value: String): String {
            val bytes = decoder.decode(value)
            val strict = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return strict.decode(ByteBuffer.wrap(bytes)).toString()
        }

        fun fromTsv(text: String): TravelLedger {
            require(text.toByteArray(StandardCharsets.UTF_8).size <= MAX_LEDGER_BYTES) {
                "Livro TSV excede 2 MB"
            }
            val lines = text.lineSequence().filter { it.isNotBlank() }.toList()
            require(lines.firstOrNull() == "ledger-v1") { "Versão TSV desconhecida" }
            val participants = mutableListOf<Participant>()
            val expenseLines = mutableListOf<List<String>>()
            var readingExpenses = false
            for (line in lines.drop(1)) {
                val fields = line.split("\t")
                when (fields.firstOrNull()) {
                    "participant" -> {
                        require(!readingExpenses && fields.size == 3) {
                            "Registro de participante inválido"
                        }
                        participants += Participant(decode(fields[1]), requireNotNull(fields[2].toIntOrNull()) { "Peso de participante inválido" })
                    }
                    "expense" -> {
                        readingExpenses = true
                        require(fields.size == 8) { "Registro de despesa inválido" }
                        expenseLines += fields
                    }
                    else -> throw IllegalArgumentException("Registro TSV desconhecido")
                }
            }
            val ledger = TravelLedger(participants)
            for (fields in expenseLines) {
                val beneficiaries = fields[4].split(",").map { decode(it) }
                val weights = if (fields[5].isEmpty()) emptyMap() else {
                    val pairs = fields[5].split(",").map { token ->
                        val parts = token.split(":", limit = 2)
                        require(parts.size == 2) { "Peso TSV inválido" }
                        decode(parts[0]) to requireNotNull(parts[1].toIntOrNull()) { "Peso TSV inválido" }
                    }
                    require(pairs.map { it.first }.distinct().size == pairs.size) {
                        "Pesos duplicados no TSV"
                    }
                    pairs.toMap()
                }
                ledger.addExpense(LedgerExpense(
                    id = decode(fields[1]),
                    payer = decode(fields[2]),
                    cents = requireNotNull(fields[3].toLongOrNull()) { "Centavos TSV inválidos" },
                    beneficiaries = beneficiaries,
                    weights = weights,
                    category = decode(fields[6]),
                    note = decode(fields[7])
                ))
            }
            return ledger
        }
    }
}

fun parseCents(decimal: String): Long {
    val value = BigDecimal(decimal.trim())
    require(value.signum() >= 0) { "Valor negativo" }
    return value.setScale(2, RoundingMode.UNNECESSARY)
        .movePointRight(2).longValueExact()
}

fun formatCents(cents: Long): String =
    BigDecimal.valueOf(cents, 2).setScale(2).toPlainString()

private fun displayLedgerText(value: String): String = buildString {
    value.forEach { character ->
        if (Character.isISOControl(character) || Character.getType(character) == Character.FORMAT.toInt()) {
            append("\\u%04X".format(character.code))
        }
        else append(character)
    }
}
fun renderExpenseShares(expense: LedgerExpense, shares: Map<String, Long>): String = buildString {
    appendLine("Despesa: " + displayLedgerText(expense.id) + " | Total: " + formatCents(expense.cents))
    appendLine("Pago por: " + displayLedgerText(expense.payer))
    appendLine("Cotas:")
    for ((name, cents) in shares) {
        appendLine(displayLedgerText(name) + ": " + formatCents(cents))
    }
}

fun renderLedger(snapshot: LedgerSnapshot): String = renderLedger(snapshot, selectedCategory = null)

fun renderLedger(snapshot: LedgerSnapshot, selectedCategory: String?): String =
    renderLedger(snapshot, listOfNotNull(selectedCategory?.let { "Categoria selecionada" to it }))

internal fun renderLedgerForPayer(snapshot: LedgerSnapshot, payer: String, category: String? = null): String =
    renderLedger(snapshot, listOfNotNull(category?.let { "Categoria selecionada" to it }, "Pagador selecionado" to payer))

internal fun renderLedgerForBeneficiary(
    snapshot: LedgerSnapshot, beneficiary: String, payer: String?, category: String?
): String = renderLedger(snapshot, listOfNotNull(
    category?.let { "Categoria selecionada" to it },
    payer?.let { "Pagador selecionado" to it },
    "Beneficiário selecionado" to beneficiary
))

private fun renderLedger(snapshot: LedgerSnapshot, selections: List<Pair<String, String>>): String {
    val lines = mutableListOf(
        "Despesas: " + snapshot.expenseCount + " | Total: " + formatCents(snapshot.totalCents)
    )
    for ((label, value) in selections) {
        lines += label + ": " + displayLedgerText(value)
    }
    lines += "Participantes:"
    for (item in snapshot.balances) {
        lines += displayLedgerText(item.name) + ": pago=" + formatCents(item.paidCents) +
            " devido=" + formatCents(item.owedCents) +
            " saldo=" + formatCents(item.netCents)
    }
    lines += "Categorias:"
    for ((category, amount) in snapshot.categoryTotals) {
        lines += displayLedgerText(category) + ": " + formatCents(amount)
    }
    lines += "Transferências sugeridas:"
    for (transfer in snapshot.transfers) {
        lines += displayLedgerText(transfer.from) + " -> " + displayLedgerText(transfer.to) + ": " + formatCents(transfer.cents)
    }
    return lines.joinToString("\n", postfix = "\n")
}


fun readLedgerFile(file: File): String {
    val message = "Indique um arquivo regular TSV existente e legível, sem link simbólico final"
    try {
        val path = file.toPath()
        require(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) { message }
        return Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use(::readLedgerInput)
    } catch (e: CharacterCodingException) {
        throw IllegalArgumentException("TSV contém UTF-8 inválido")
    } catch (e: IOException) {
        throw IllegalArgumentException(message)
    } catch (e: InvalidPathException) {
        throw IllegalArgumentException(message)
    } catch (e: SecurityException) {
        throw IllegalArgumentException(message)
    }
}

/** Lê no máximo 2 MB + 1 byte e rejeita UTF-8 inválido; não fecha o stream do chamador. */
internal fun readLedgerInput(input: InputStream): String {
    val bytes = input.readNBytes(MAX_LEDGER_BYTES + 1)
    require(bytes.size <= MAX_LEDGER_BYTES) { "Livro TSV excede 2 MB" }
    val decoder = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return decoder.decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
}
