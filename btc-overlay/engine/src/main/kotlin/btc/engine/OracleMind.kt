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

/** One thing the Oráculo said. [tone]: 1 buy, -1 sell, 2 warning, 3 exit, 0 plain. */
data class MindLine(val time: Long, val text: String, val tone: Int)

data class MindView(
    /** The fused side of all sources: +1, -1 or 0 when they do not agree enough. It describes; entry commands still come from the measured desk. */
    val dir: Int, val agree: Int, val total: Int, val voices: List<MindVoice>,
    /** One line: what the whole says. */
    val verdict: String,
    /** The Oráculo's own observations (cost, stretch, its own rules, its measured record). */
    val wisdom: List<String>,
    /** Newest first. */
    val talk: List<MindLine>,
)

/**
 * The single voice. Specialists, fast reading, main engine, the three rooms and the team are counted as parts of one
 * mind, and what it says is written by fixed rules from the live reading: there is no language model here and nothing
 * is invented, every number in a sentence comes from the reading it was built from.
 */
class OracleMind(private val cost: Double, private val money: (Double) -> String) {
    private val talk = ArrayDeque<MindLine>()
    private var lastKey = ""; private var lastAt = 0L; private var turn = 0
    private var seenOps = 0

    fun reset() { talk.clear(); lastKey = ""; lastAt = 0; seenOps = 0 }

    private fun side(d: Int) = if (d > 0) "compra" else "venda"
    private fun pick(vararg s: String) = s[turn % s.size]
    private fun say(now: Long, text: String, tone: Int) { talk.addFirst(MindLine(now, text, tone)); while (talk.size > 30) talk.removeLast(); lastAt = now; turn++ }

    fun update(v: OracleView, rooms: RoomsView?, roomOp: RoomOp?, engineDir: Int, said: List<OracleMessage>, wisdom: OracleWisdom, now: Long): MindView {
        // ---- the parts ----
        val c = v.consensus; val voices = ArrayList<MindVoice>(5)
        voices += MindVoice("Especialistas", c?.dir ?: 0, if (c == null) "sem dados" else "${c.agree} de ${c.voters} do mesmo lado")
        voices += MindVoice("Leitura rápida", if (c == null || abs(c.fast) < 0.25) 0 else if (c.fast > 0) 1 else -1, if (c == null) "sem dados" else "${c.fastN} famílias rápidas")
        voices += MindVoice("Motor de sinais", engineDir, "indicadores e gatilho")
        val team = rooms?.team()
        voices += MindVoice("Salas", rooms?.dir ?: 0, rooms?.rooms?.joinToString(" · ") { "${it.buy}×${it.sell}" } ?: "sem leitura")
        voices += MindVoice("Equipe", team?.dir ?: 0, if (team == null) "sem leitura" else "${team.buy}×${team.sell}")
        val sum = voices.sumOf { it.dir }; val dir = if (sum >= 2) 1 else if (sum <= -2) -1 else 0
        val agree = if (dir == 0) maxOf(voices.count { it.dir > 0 }, voices.count { it.dir < 0 }) else voices.count { it.dir == dir }
        val against = voices.filter { dir != 0 && it.dir == -dir }.map { it.name }
        val op = v.op; val look = op?.dir ?: if (v.forming != 0) v.forming else dir
        val verdict = when {
            c == null -> "Sem dados: não tenho opinião agora."
            dir == 0 && voices.any { it.dir > 0 } && voices.any { it.dir < 0 } -> "Dividido: " + voices.filter { it.dir != 0 }.joinToString(", ") { "${it.name} em ${side(it.dir)}" } + "."
            dir == 0 -> "Sem lado: ninguém aqui dentro tem convicção."
            against.isEmpty() -> "Uma só voz: ${side(dir).uppercase()} ($agree de ${voices.size})."
            else -> "${side(dir).uppercase()} com ressalva ($agree de ${voices.size}); contra: ${against.joinToString(", ")}."
        }
        // ---- own observations ----
        val wis = ArrayList<String>(5)
        val atr = op?.atr ?: rooms?.atr ?: Double.NaN
        if (!atr.isNaN() && atr > 0 && atr < 2 * cost) wis += "O candle médio vale ${money(atr)} e o custo é ${money(cost)}. Movimento curto demais para pagar a operação."
        if (rooms != null && !rooms.efficiency.isNaN() && rooms.efficiency >= 0.45 && look != 0 && rooms.changePct * look > 0 && op == null)
            wis += "O preço já andou ${String.format(java.util.Locale.US, "%.2f", abs(rooms.changePct))}% em linha reta. Quem entra agora entra atrasado."
        wis += wisdom.notes(look, now, rooms?.dir ?: 0)
        if (roomOp != null && op != null && roomOp.dir == -op.dir) wis += "As salas abriram operação de ${side(roomOp.dir)}, contra a minha. Atenção dobrada."
        ScalpStats.oracleLevels[v.level.name]?.let { wis += "Minha conta medida neste nível: ${money(it[3])} por operação depois do custo. Eu aviso, não garanto." }
        // ---- what to say now ----
        val exit = said.firstOrNull { it.command == OracleCommand.SAIA }; val entry = said.firstOrNull { it.command == OracleCommand.COMPRA || it.command == OracleCommand.VENDA }
        val warn = said.firstOrNull { it.command == OracleCommand.ATENCAO }
        if (exit != null) {
            say(now, when (exit.state) {
                OracleState.ALVO -> pick("Alvo batido. Sai agora e guarda o lucro.", "Chegou no alvo. Fecha, não fica querendo mais.")
                OracleState.INVALIDADA -> pick("Stop atingido. Sai. Essa eu errei; já estou lendo a próxima.", "Bateu no stop. Fecha e respira, a leitura continua rodando.")
                else -> if (exit.text.contains("virou")) pick("A leitura virou contra. Sai agora.", "Mudou o lado. Fecha a operação.") else pick("Não andou no tempo que devia. Sai; dinheiro parado em scalp é risco.", "Passou do tempo. Fecha e espera a próxima.")
            }, 3)
            val r = v.record; if (r.ops > seenOps) { seenOps = r.ops; say(now, "Placar da sessão: ${r.wins} de ${r.ops} no lucro, líquido ${money(r.net)} por 1 BTC" + (if (wisdom.lossRun >= OracleWisdom.STREAK) ". ${wisdom.lossRun} perdas seguidas: vou com mais cuidado." else "."), 0) }
            lastKey = "exit"
        } else if (entry != null && op != null) {
            say(now, pick("Agora. Entra na ${side(op.dir).uppercase()} a ${money(op.entry)}.", "É agora: ${side(op.dir).uppercase()} a ${money(op.entry)}.") + " Alvo ${money(op.target)}, stop ${money(op.stop)}. " +
                (if (against.isEmpty() && dir == op.dir) "Estou inteiro nessa: $agree de ${voices.size} do mesmo lado." else if (against.isNotEmpty()) "Vou com ressalva: ${against.joinToString(", ")} não ${if (against.size == 1) "concorda" else "concordam"}." else "Eu fico de olho e te aviso a hora de sair."), op.dir)
            lastKey = "in"
        } else if (warn != null) {
            val why = warn.text.substringAfter("ATENÇÃO. ", warn.text).trimEnd('.')
            say(now, if (op != null) pick("Não gostei: $why. Se quiser sair agora, eu entendo.", "Cuidado: $why. Fica com o dedo no botão.") else "Vi ${side(warn.dir)}, mas não te chamo: $why.", 2)
            lastKey = "warn" + warn.text.hashCode()
        } else {
            // a new sentence when the situation changes (not faster than every 4 s), and a progress report every 20 s inside a trade
            val text: String; val tone: Int; val key: String
            if (op != null) {
                val total = abs(op.target - op.entry); val done = if (total > 0) (v.opPnl / total * 100).roundToInt() else 0; val bucket = now / 20_000
                key = "op" + (if (v.opPnl >= 0) "+" else "-") + bucket; tone = op.dir
                text = when {
                    total > 0 && abs(op.target - v.price) <= 0.25 * total -> pick("Quase lá, faltam ${money(abs(op.target - v.price))}. Dedo no botão.", "Alvo logo ali: ${money(abs(op.target - v.price))}. Prepara a saída.")
                    v.opPnl > 0 -> pick("Estamos na frente: +${money(v.opPnl)}. Já andou $done% do caminho até o alvo.", "A favor: +${money(v.opPnl)}, $done% do caminho. Deixa correr até ${money(op.target)}.")
                    v.opPnl < 0 -> pick("Está contra a gente: ${money(v.opPnl)}. O stop em ${money(op.stop)} continua valendo, não mexe nele.", "Recuou ${money(-v.opPnl)}. Normal até o stop em ${money(op.stop)}; se bater, a gente sai sem discutir.")
                    else -> "No zero a zero. Seguro a ${side(op.dir)} até ${money(op.target)} ou até o stop."
                } + (if (v.momentum == "contra a operação") " A força virou contra." else if (v.momentum == "perdendo força") " A força está caindo." else "")
            } else if (c == null) { key = "nodata"; tone = 2; text = "Estou sem dados confiáveis. Sem leitura eu não falo de entrada." }
            else if (v.blocked.isNotEmpty()) { key = "blk" + v.blocked.hashCode(); tone = 2; text = "Entradas travadas: ${v.blocked}. Espera comigo." }
            else if (v.forming != 0) { key = "form" + v.forming; tone = v.forming
                text = pick("Estou vendo ${side(v.forming)} nascer. Seguro mais ${(v.needSeconds - v.heldSeconds).coerceAtLeast(0)} s para confirmar antes de te chamar.", "Tem ${side(v.forming)} se formando. Ainda não é entrada: espero confirmar.") }
            else if (dir != 0 && against.isEmpty()) { key = "all$dir"; tone = dir; text = pick("Aqui dentro está todo mundo em ${side(dir)}: especialistas, salas e motor. Falta só o gatilho. Fica pronto.", "Lado claro: ${side(dir)}. Não é entrada ainda; quando o gatilho vier eu chamo na hora.") }
            else if (dir != 0) { key = "most$dir" + against.size; tone = 0; text = "Pendendo para ${side(dir)}, mas ${against.joinToString(" e ")} ${if (against.size == 1) "discorda" else "discordam"}. Prefiro esperar o desempate." }
            else if (voices.any { it.dir > 0 } && voices.any { it.dir < 0 }) { key = "split"; tone = 0; text = pick("Estou dividido. Quando eu brigo comigo mesmo, o melhor é não entrar.", "Metade de mim compra, metade vende. Fico fora até alguém ceder.") }
            else { key = "flat"; tone = 0; text = pick("Mercado sem direção. Nada para fazer agora, e tudo bem.", "Parado. Ficar fora também é posição.") }
            if (key != lastKey && now - lastAt >= 4000) { lastKey = key; say(now, text, tone) }
        }
        return MindView(dir, agree, voices.size, voices, verdict, wis, talk.toList())
    }
}
