package btc.engine

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The Oráculo's own judgement about its own behaviour. Three rules, none of which looks at the future. Each one is
 * always REPORTED as an observation; it only VETOES an entry when the lab found it improved the validation period
 * ([ScalpStats.mindRooms], [ScalpStats.mindChop], [ScalpStats.mindStreak]).
 */
class OracleWisdom(private val vetoRooms: Boolean = ScalpStats.mindRooms, private val vetoChop: Boolean = ScalpStats.mindChop, private val vetoStreak: Boolean = ScalpStats.mindStreak) {
    private val entries = ArrayDeque<Long>()
    var lossDir = 0; private set
    var lossRun = 0; private set

    fun reset() { entries.clear(); lossDir = 0; lossRun = 0 }
    fun onEntry(time: Long) { entries.addLast(time); while (entries.size > 16) entries.removeFirst() }
    fun onTrade(t: OracleTrade) { if (t.net > 0) { lossRun = 0; lossDir = 0 } else if (t.dir == lossDir) lossRun++ else { lossDir = t.dir; lossRun = 1 } }
    /** Entries called in the last ten minutes. */
    fun recent(now: Long) = entries.count { now - it <= 600_000 }

    private fun againstRooms(dir: Int, rooms: Int) = rooms != 0 && rooms == -dir
    private fun chop(now: Long) = recent(now) >= CHOP
    private fun streak(dir: Int) = lossRun >= STREAK && dir == lossDir

    /** Non-empty = the Oráculo refuses this entry, and why. */
    fun veto(dir: Int, now: Long, rooms: Int): String = when {
        vetoRooms && againstRooms(dir, rooms) -> "as três salas estão do outro lado"
        vetoChop && chop(now) -> "${recent(now)} entradas em 10 minutos: mercado em serrote"
        vetoStreak && streak(dir) -> "$lossRun perdas seguidas na ${if (dir > 0) "compra" else "venda"}"
        else -> ""
    }

    /** What the rules see right now for side [dir] (0 = no side), as sentences in the Oráculo's voice. */
    fun notes(dir: Int, now: Long, rooms: Int): List<String> {
        val out = ArrayList<String>(3)
        if (dir != 0 && againstRooms(dir, rooms)) out += "As salas estão do lado contrário ao meu" + (if (vetoRooms) ": eu não entro assim." else ". Medido: entrar contra elas não foi pior nem melhor; fica o aviso.")
        if (chop(now)) out += "Já chamei ${recent(now)} entradas em 10 minutos. Mercado em serrote" + (if (vetoChop) ": parei de chamar até acalmar." else ". Medido: parar de entrar aqui não mudou o resultado; é um aviso, não uma regra.")
        if (lossRun >= STREAK) out += "$lossRun perdas seguidas na ${if (lossDir > 0) "compra" else "venda"}" + (if (vetoStreak) ": não repito esse lado agora." else ". É um fato da sessão, não uma previsão.")
        return out
    }

    companion object { const val CHOP = 4; const val STREAK = 2 }
}

/** One of the sources the Oráculo is made of. [dir] 0 = neutral. */
data class MindVoice(val name: String, val dir: Int, val detail: String)

/** One thing the Oráculo said. [tone]: 1 buy, -1 sell, 2 warning, 3 exit, 0 plain. [spoken] is the short form for the speech engine ("" = not spoken). */
data class MindLine(val time: Long, val text: String, val tone: Int, val spoken: String = "")

data class MindView(
    /** The fused side of all sources: +1, -1 or 0 when they do not agree enough. It describes; entry commands still come from the measured desk. */
    val dir: Int, val agree: Int, val total: Int, val voices: List<MindVoice>,
    /** One line: what the whole says. Inside an operation it is counted relative to the operation's side. */
    val verdict: String,
    /** The Oráculo's own observations (cost, stretch, its own rules, its measured record). */
    val wisdom: List<String>,
    /** Newest first. */
    val talk: List<MindLine>,
)

/**
 * The single voice. Specialists, fast reading, main engine and the three rooms are counted as parts of one mind, and
 * what it says is written by fixed rules from the live reading: there is no language model here and nothing is
 * invented. Sentences carry only numbers that do not move (entry, target, stop); the moving ones stay on the grid.
 */
class OracleMind(/** Round-trip cost per unit used in the sentences only; the app sets the user's own. */ @Volatile var cost: Double, private val unit: String, /** The lab table of this instrument exists (BTC only). */ private val measured: Boolean, private val money: (Double) -> String) {
    private val talk = ArrayDeque<MindLine>()
    private val saidAt = HashMap<String, Long>(); private var lastKey = ""; private var lastAt = 0L; private var turn = 0
    private var seenOps = 0

    fun reset() { talk.clear(); saidAt.clear(); lastKey = ""; lastAt = 0; seenOps = 0 }

    private fun side(d: Int) = if (d > 0) "compra" else "venda"
    private fun pick(vararg s: String) = s[turn % s.size]
    private fun say(now: Long, text: String, tone: Int, spoken: String = "") { talk.addFirst(MindLine(now, text, tone, spoken)); while (talk.size > 30) talk.removeLast(); lastAt = now; turn++ }
    /** The reason of a raw Oráculo message, cut to one short clause. */
    private fun reason(text: String) = text.substringAfter("ATENÇÃO. ", text).replace(Regex("^Entrada de \\w+ bloqueada: "), "").substringBefore(". ").trimEnd('.').take(80)

    /**
     * [superView], when the Super Salas are on, only adds to the detail of the "Salas" voice which rooms sustain that voice's side in the
     * weighted consensus. It changes no side, no count and no sentence: the voice's side still comes from [roomOp] or [rooms].
     */
    fun update(v: OracleView, rooms: RoomsView?, roomOp: RoomOp?, engineDir: Int, said: List<OracleMessage>, wisdom: OracleWisdom, now: Long, superView: SuperView? = null): MindView {
        // ---- the parts ----
        val c = v.consensus; val voices = ArrayList<MindVoice>(4)
        voices += MindVoice("Especialistas", c?.dir ?: 0, if (c == null) "sem dados" else "${c.agree}% do peso, ${c.voters} votantes")
        voices += MindVoice("Leitura rápida", if (c == null || abs(c.fast) < 0.25) 0 else if (c.fast > 0) 1 else -1, if (c == null) "sem dados" else "${c.fastN} famílias rápidas")
        voices += MindVoice("Motor", engineDir, "indicadores e gatilho")
        // while the rooms are inside an operation, their voice is that operation: the strip and the Oráculo never name different sides
        val roomDir = roomOp?.dir ?: rooms?.dir ?: 0
        val holders = if (superView == null || roomDir == 0) "" else superView.rooms.filter { it.dir == roomDir }.map { it.name }.let { h ->
            if (h.isEmpty()) " · no consenso ponderado nenhuma sala sustenta a ${side(roomDir)}" else " · ${if (h.size == 1) "sustenta" else "sustentam"} a ${side(roomDir)} no consenso ponderado: ${h.joinToString(", ")}" }
        voices += MindVoice("Salas", roomDir, (if (roomOp != null) "em operação" else rooms?.rooms?.joinToString(" · ") { "${it.buy}×${it.sell}" } ?: "sem leitura") + holders)
        val sum = voices.sumOf { it.dir }; val dir = if (sum >= 2) 1 else if (sum <= -2) -1 else 0
        val op = v.op; val ref = op?.dir ?: dir
        val favor = voices.filter { ref != 0 && it.dir == ref }.map { it.name }; val against = voices.filter { ref != 0 && it.dir == -ref }.map { it.name }
        val agree = if (ref == 0) maxOf(voices.count { it.dir > 0 }, voices.count { it.dir < 0 }) else favor.size
        // the rooms' voice is their open operation; when their reading has already left that side, nobody is told "one voice"
        val roomStale = roomOp != null && rooms != null && rooms.dir != roomOp.dir; val staleNote = if (roomStale) " Salas: operação aberta, mas a leitura delas já mudou." else ""
        val whole = ref != 0 && favor.size == voices.size && !roomStale
        val contra = if (against.isEmpty()) "" else "; contra: ${against.joinToString(", ")}"
        val look = op?.dir ?: if (v.forming != 0) v.forming else dir
        val verdict = when {
            c == null -> "Sem dados: não tenho opinião agora."
            op != null -> "Na ${side(op.dir).uppercase()}: ${favor.size} de ${voices.size} a favor$contra.$staleNote"
            dir == 0 && voices.any { it.dir > 0 } && voices.any { it.dir < 0 } -> "Dividido: " + voices.filter { it.dir != 0 }.joinToString(", ") { "${it.name} em ${side(it.dir)}" } + "."
            dir == 0 && voices.any { it.dir != 0 } -> "Só " + voices.filter { it.dir != 0 }.joinToString(", ") { it.name } + " em ${side(voices.first { it.dir != 0 }.dir).uppercase()}; o resto neutro. Sem maioria."
            dir == 0 -> "Sem lado: ninguém aqui dentro tem convicção."
            whole -> "Uma só voz: ${side(dir).uppercase()} (${voices.size} de ${voices.size})."
            else -> "${side(dir).uppercase()}: ${favor.joinToString(", ")} (${favor.size} de ${voices.size})" + (if (against.isEmpty()) (if (favor.size == voices.size) "." else "; o resto neutro.") else "$contra.") + staleNote
        }
        // ---- own observations ----
        val wis = ArrayList<String>(5); val br = java.util.Locale("pt", "BR")
        val atr = op?.atr ?: rooms?.atr ?: Double.NaN
        if (!atr.isNaN() && atr > 0 && atr < 2 * cost) wis += "O candle médio vale ${money(atr)} e o custo é ${String.format(br, "%.1f", cost)}. Movimento curto demais para pagar a operação."
        if (rooms != null && !rooms.efficiency.isNaN() && rooms.efficiency >= 0.45 && look != 0 && rooms.changePct * look > 0 && op == null)
            wis += "O preço já andou ${String.format(br, "%.2f", abs(rooms.changePct))}% nos últimos 20 candles, quase todo para o mesmo lado. Entrar depois do esticão não foi medido."
        wis += wisdom.notes(look, now, rooms?.dir ?: 0)
        if (roomOp != null && look != 0 && roomOp.dir == -look) wis += "As salas estão em operação de ${side(roomOp.dir)}, contra ${if (op != null) "a minha" else "o que eu leio"}. Atenção dobrada."
        if (measured) ScalpStats.oracleLevels[v.level.name]?.let { wis += "Minha conta medida neste nível (teste, candles fechados): ${String.format(br, "%+.2f", it[3])} por $unit, por operação, depois do custo de 6,40. Dentro do candle, como eu rodo, o teste curto foi pior. Eu aviso, não garanto." }
        // ---- what to say now ----
        val exit = said.firstOrNull { it.command == OracleCommand.SAIA }; val entry = said.firstOrNull { it.command == OracleCommand.COMPRA || it.command == OracleCommand.VENDA }?.takeIf { op != null }
        val warn = said.firstOrNull { it.command == OracleCommand.ATENCAO }
        fun entryTail(o: OracleOp) = " Alvo ${money(o.target)}, stop ${money(o.stop)}. " + (if (whole) "${voices.size} de ${voices.size} do mesmo lado." else if (against.isNotEmpty()) "Vou com ressalva: ${against.joinToString(", ")} contra." else "A favor: ${favor.joinToString(", ").ifEmpty { "só o gatilho" }}.")
        if (exit != null || entry != null) {
            val how = when { exit == null -> ""; exit.state == OracleState.ALVO -> "Alvo"; exit.state == OracleState.INVALIDADA -> "Stop"; exit.text.contains("virou") -> "Virou"; exit.text.contains("Sem dados") -> "Sem dados"; else -> "Tempo" }
            if (exit != null && entry != null && op != null)
                say(now, "Fecha a ${side(-op.dir)} e vira: ${side(op.dir).uppercase()} a ${money(op.entry)}." + entryTail(op), op.dir, "Oráculo: fecha e vira. ${side(op.dir)}. Agora.")
            else if (exit != null) say(now, when (how) {
                "Alvo" -> pick("Alvo batido. Sai agora.", "Chegou no alvo. Fecha, não fica querendo mais.")
                "Stop" -> pick("Stop atingido. Sai. Essa eu errei; já estou lendo a próxima.", "Bateu no stop. Fecha; a leitura continua rodando.")
                "Virou" -> pick("A leitura virou contra. Sai agora.", "Mudou o lado. Fecha a operação.")
                "Sem dados" -> "Fiquei sem dados tempo demais. Parei de acompanhar: decide na corretora."
                else -> pick("Não andou no tempo que devia. Sai; dinheiro parado em scalp é risco.", "Passou do tempo. Fecha e espera a próxima.")
            }, 3, "Oráculo: sai. $how.")
            else if (op != null) say(now, pick("Agora. Entra na ${side(op.dir).uppercase()} a ${money(op.entry)}.", "É agora: ${side(op.dir).uppercase()} a ${money(op.entry)}.") + entryTail(op), op.dir, "Oráculo: ${side(op.dir)}. Agora.")
            val r = v.record; if (exit != null && r.ops > seenOps) { seenOps = r.ops; say(now, "Placar do Oráculo (virtual): ${r.wins} de ${r.ops} no lucro, líquido ${money(r.net)} por $unit" + (if (wisdom.lossRun >= OracleWisdom.STREAK) ". ${wisdom.lossRun} perdas seguidas do mesmo lado." else "."), 0) }
            lastKey = if (op != null) "in" else "exit"
        } else if (warn != null) {
            val why = reason(warn.text)
            if (op != null) say(now, pick("Cuidado: $why. Dedo no botão.", "Não gostei: $why."), 2, "Atenção.") else say(now, "${side(warn.dir).replaceFirstChar { it.uppercase() }} bloqueada: $why.", 2)
            lastKey = "warn" + warn.text.hashCode()
        } else {
            // a new sentence only when the situation changes; the same situation is not repeated within 30 s
            val text: String; val tone: Int; val key: String
            if (op != null && c == null) { key = "opnodata"; tone = 2; text = "Sem dados. Não estou acompanhando. Decide na corretora." }
            else if (op != null) {
                val total = abs(op.target - op.entry); val near = total > 0 && abs(op.target - v.price) <= 0.25 * total
                val st = if (near) "near" else if (v.opPnl > cost) "ahead" else if (v.opPnl < -cost) "behind" else "even"
                key = "op$st" + v.momentum; tone = op.dir
                text = when (st) {
                    "near" -> pick("Quase no alvo. Dedo no botão.", "Alvo logo ali. Prepara a saída.")
                    "ahead" -> pick("Estamos na frente e já paga o custo. Deixa correr até o alvo em ${money(op.target)}.", "A favor, acima do custo. Alvo em ${money(op.target)}.")
                    "behind" -> pick("Está contra a gente. O stop em ${money(op.stop)} continua valendo, não mexe nele.", "Recuou. Normal até o stop em ${money(op.stop)}; se bater, a gente sai sem discutir.")
                    else -> "Ainda não paga o custo. Seguro até o alvo em ${money(op.target)} ou o stop em ${money(op.stop)}."
                } + (if (v.momentum == "contra a operação") " A força virou contra." else if (v.momentum == "perdendo força") " A força está caindo." else "")
            } else if (c == null) { key = "nodata"; tone = 2; text = "Estou sem dados confiáveis. Sem leitura eu não falo de entrada." }
            else if (v.blocked.isNotEmpty()) { key = "blk" + v.blocked.hashCode(); tone = 2; text = "Entradas bloqueadas: ${v.blocked.take(80)}." }
            else if (v.forming != 0 && v.heldSeconds >= v.needSeconds) { key = "stale" + v.forming; tone = 0; text = "${side(v.forming).replaceFirstChar { it.uppercase() }} de pé, mas essa leitura já passou: não chamo. Espero uma nova." }
            else if (v.forming != 0) { key = "form" + v.forming; tone = v.forming; text = pick("Estou vendo ${side(v.forming)} nascer. Ainda não é entrada: espero confirmar.", "Tem ${side(v.forming)} se formando. Seguro para confirmar antes de te chamar.") }
            else if (whole) { key = "all$dir"; tone = dir; text = "Todos em ${side(dir)}. Não é entrada ainda; falta o gatilho." }
            else if (dir != 0) { key = "most$dir" + against.size; tone = 0; text = "Pendendo para ${side(dir)} (${favor.joinToString(", ")})" + (if (against.isEmpty()) ". Não é entrada ainda." else ", mas ${against.joinToString(" e ")} ${if (against.size == 1) "discorda" else "discordam"}. Espero o desempate.") }
            else if (voices.any { it.dir > 0 } && voices.any { it.dir < 0 }) { key = "split"; tone = 0; text = pick("Estou dividido. Quando eu brigo comigo mesmo, o melhor é não entrar.", "Metade de mim compra, metade vende. Fico fora até alguém ceder.") }
            else { key = "flat"; tone = 0; text = pick("Mercado sem direção. Nada para fazer agora, e tudo bem.", "Parado. Ficar fora também é posição.") }
            if (key != lastKey && now - lastAt >= 4000 && now - (saidAt[key] ?: Long.MIN_VALUE / 2) >= 30_000) { lastKey = key; saidAt[key] = now; say(now, text, tone) }
        }
        return MindView(dir, agree, voices.size, voices, verdict, wis, talk.toList())
    }
}
