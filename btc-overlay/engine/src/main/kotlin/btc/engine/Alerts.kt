package btc.engine

/** The warnings of the alert system. */
enum class AlertType(val label: String) {
    COMPRA("Novo sinal de compra"), VENDA("Novo sinal de venda"), PERDEU_FORCA("Sinal perdeu força"), INVALIDADO("Sinal invalidado"),
    REVERSAO("Possível reversão"), SAIDA("SAIA DA OPERAÇÃO (aviso do painel principal)"), POSICAO_ABERTA("Posição aberta"), POSICAO_ENCERRADA("Posição encerrada"),
    CONEXAO_PERDIDA("Conexão perdida"), DADOS_ATRASADOS("Dados atrasados"), SPREAD_ELEVADO("Spread elevado"), RISCO_EXCESSIVO("Risco excessivo"),
    OPINIAO_MUDOU("Especialistas mudaram de opinião"), DURACAO_MUDOU("Duração estimada mudou"), MENSAGEM("Mensagem dos scalpers"), ORACULO("Oráculo: som e vibração de entrada e saída (desligado, a voz também cala)"),
}

data class AlertPrefs(
    val enabled: Set<AlertType> = AlertType.entries.toSet() - AlertType.DURACAO_MUDOU - AlertType.OPINIAO_MUDOU,
    /** Entry alerts only for A+ and A setups. */
    val topOnly: Boolean = false,
    val symbols: Set<String> = setOf("BTCUSDT", "XAUUSD"),
    /** The same warning for the same instrument is not repeated inside this interval. */
    val repeatMs: Long = 60_000,
)

data class Alert(val type: AlertType, val symbol: String, val time: Long, val text: String)

/** The facts the alert engine compares from one update to the next. */
data class AlertSnapshot(
    val symbol: String, val time: Long, val state: ScalpState = ScalpState.AGUARDAR, val quality: Quality = Quality.C, val early: Int = 0,
    val exit: Boolean = false, val attention: Boolean = false, val reversal: Boolean = false,
    val connected: Boolean = true, val stale: Boolean = false, val spreadHigh: Boolean = false, val riskHigh: Boolean = false,
    /** Overall opinion of the specialists panel. */
    val overall: Int = 0,
    val duration: String = "",
    /** A real position seen at the broker (null = unknown: the platform is not being read). */
    val brokerPosition: Boolean? = null,
    val detail: String = "",
    /** Headline message of the scalping specialists (empty = none) and whether it is one worth an alert. */
    val advice: String = "", val adviceKey: String = "",
    /** Warning tier of the panel's fast exit: the followed operation is giving back (empty = none). */
    val warn: String = "",
)

/** Turns state changes into alerts. Nothing fires while the facts stay the same, whatever the price does. */
class AlertEngine(var prefs: AlertPrefs = AlertPrefs()) {
    private val prev = HashMap<String, AlertSnapshot>(); private val lastFired = HashMap<String, Long>()

    fun update(s: AlertSnapshot): List<Alert> {
        val p = prev.put(s.symbol, s) ?: return emptyList()      // the first reading only sets the baseline
        val out = ArrayList<Alert>()
        fun fire(t: AlertType, text: String, sub: String = "") {
            if (t !in prefs.enabled || s.symbol !in prefs.symbols) return
            val key = s.symbol + t.name + sub; val last = lastFired[key]
            if (t != AlertType.SAIDA && last != null && s.time - last < prefs.repeatMs) return          // a second exit inside a minute is a new exit: the edge that fires it already de-duplicates
            lastFired[key] = s.time; out += Alert(t, s.symbol, s.time, text)
        }
        val top = s.quality == Quality.A_PLUS || s.quality == Quality.A
        if (s.state != p.state && s.state != ScalpState.AGUARDAR && (!prefs.topOnly || top))
            fire(if (s.state == ScalpState.COMPRA) AlertType.COMPRA else AlertType.VENDA, "${s.state.label} ${s.symbol} · qualidade ${s.quality.label}" + (if (s.detail.isNotEmpty()) " · ${s.detail}" else ""))
        if (s.attention && !p.attention) fire(AlertType.PERDEU_FORCA, "${s.symbol}: o sinal perdeu força")
        if (s.warn.isNotEmpty() && p.warn.isEmpty()) fire(AlertType.PERDEU_FORCA, "${s.symbol}: ${s.warn}", "devolve")
        if (p.early != 0 && s.early == 0 && s.state == p.state && s.state == ScalpState.AGUARDAR) fire(AlertType.INVALIDADO, "${s.symbol}: o sinal em formação não se confirmou")
        if (s.reversal && !p.reversal) fire(AlertType.REVERSAO, "${s.symbol}: possível reversão contra a operação")
        if (s.exit && !p.exit) fire(AlertType.SAIDA, "${s.symbol}: SAIA DA OPERAÇÃO" + (if (s.detail.isNotEmpty()) " · ${s.detail}" else ""))
        if (s.brokerPosition == true && p.brokerPosition == false) fire(AlertType.POSICAO_ABERTA, "${s.symbol}: posição aberta na corretora")
        if (s.brokerPosition == false && p.brokerPosition == true) fire(AlertType.POSICAO_ENCERRADA, "${s.symbol}: posição encerrada na corretora")
        if (!s.connected && p.connected) fire(AlertType.CONEXAO_PERDIDA, "${s.symbol}: conexão perdida, reconectando")
        if (s.stale && !p.stale && s.connected) fire(AlertType.DADOS_ATRASADOS, "${s.symbol}: dados atrasados, sinais bloqueados")
        if (s.spreadHigh && !p.spreadHigh) fire(AlertType.SPREAD_ELEVADO, "${s.symbol}: spread elevado")
        if (s.riskHigh && !p.riskHigh) fire(AlertType.RISCO_EXCESSIVO, "${s.symbol}: risco excessivo" + (if (s.detail.isNotEmpty()) " · ${s.detail}" else ""))
        if (s.overall != p.overall) fire(AlertType.OPINIAO_MUDOU, "${s.symbol}: especialistas passaram de ${name(p.overall)} para ${name(s.overall)}")
        if (s.state != ScalpState.AGUARDAR && s.state == p.state && s.duration.isNotEmpty() && p.duration.isNotEmpty() && s.duration != p.duration)
            fire(AlertType.DURACAO_MUDOU, "${s.symbol}: duração estimada agora ${s.duration}")
        if (s.adviceKey.isNotEmpty() && s.adviceKey != p.adviceKey) fire(AlertType.MENSAGEM, "${s.symbol}: ${s.advice}", s.adviceKey)   // a SAIA right after an ENTRE is never swallowed by the repeat limit
        return out
    }

    private fun name(d: Int) = if (d > 0) "COMPRA" else if (d < 0) "VENDA" else "NEUTRO"
}
