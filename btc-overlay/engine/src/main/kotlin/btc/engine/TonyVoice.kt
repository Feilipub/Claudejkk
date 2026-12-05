package btc.engine

/** Communication states of Trader Tony. The first nine are the ones of the specification; the others mark material events. */
enum class TonyComm(val label: String) {
    ANALISANDO("ANALISANDO"), OPORTUNIDADE("OPORTUNIDADE IDENTIFICADA"), ENTRADA("ENTRADA"), ANDAMENTO("OPERAÇÃO EM ANDAMENTO"), ALVO_PROXIMO("ALVO PRÓXIMO"),
    RISCO("RISCO DE REVERSÃO"), SAIDA("SAÍDA"), PROXIMA("PRÓXIMA OPERAÇÃO"), SEM_OPORTUNIDADE("SEM OPORTUNIDADE"),
    ALVO_ATUALIZADO("PROJEÇÃO ATUALIZADA"), ALVO_ALCANCADO("ALVO ALCANÇADO"), PASSOU("ENTRADA PERDIDA"), DADOS("DADOS ATRASADOS"), DISCORDA("TONY DISCORDA"),
    /** SUPREME 3.0: said by the layer above the core (priority opportunities and Exit Master). */
    FORMACAO("OPORTUNIDADE EM FORMAÇÃO"), PROTEGER("PROTEJA O LUCRO"), MOMENTUM("MOMENTUM ENFRAQUECENDO"), ALVO_ATINGIDO("ALVO ATINGIDO"),
}

/** How much personality goes with a command. It never changes the command, the reason or any rule. */
enum class TonyIntensity(val label: String) { DISCRETO("Discreto"), NORMAL("Normal"), INTENSO("Intenso") }

/**
 * One message of Tony. [command] is the instruction ("ENTRE NA COMPRA — BTCUSDT", "SAIA DA OPERAÇÃO"...), [reason] the facts the
 * engine computed, [line] the personality sentence chosen for the state. [text] is the three together, ready to show.
 * A command is a recommendation about prices: Tony never sends an order.
 */
data class TonyMessage(val time: Long, val symbol: String, val comm: TonyComm, val command: String, val line: String, val reason: String, val dir: Int, /** Entry time of the operation it refers to (0 = none). */ val opId: Long, val text: String)

/**
 * The voice of Trader Tony: an experienced, confident, direct operator. It is NOT a language model: every sentence is a fixed line
 * from a pool, picked by a rotating index (so the same state does not repeat the same words and tests are stable), and the pool is
 * chosen by the engine from what it computed. A line never states a fact; the facts are in the reason beside it. The lines are
 * original; no film, character or real person is quoted.
 */
class TonyVoice(var intensity: TonyIntensity = TonyIntensity.NORMAL) {
    private val turn = IntArray(TonyComm.entries.size)
    private var extraTurn = 0

    /** Builds the message. [ctx] selects the pool of the state (see [POOLS]); out of range falls back to pool 0. [seed] is normally the operation id, so each operation starts its rotation elsewhere. */
    fun say(time: Long, symbol: String, comm: TonyComm, command: String, reason: String, dir: Int = 0, opId: Long = 0, ctx: Int = 0, seed: Long = opId): TonyMessage {
        val pools = POOLS.getValue(comm); val pool = pools[if (ctx in pools.indices) ctx else 0]
        val k = (((seed / 60_000) % pool.size).toInt() + turn[comm.ordinal]++) % pool.size
        val line = pool[k].replace("{S}", TonyFmt.side(dir)).replace("{s}", TonyFmt.side(dir).lowercase())
        val r = reason.trim().let { if (it.isEmpty() || it.endsWith(".")) it else "$it." }
        val text = when (intensity) {
            TonyIntensity.DISCRETO -> listOf("$command.", r)
            TonyIntensity.NORMAL -> listOf("$command.", line, r)
            TonyIntensity.INTENSO -> listOf("$command.", line, EXTRA[extraTurn++ % EXTRA.size], r)
        }.filter { it.isNotEmpty() }.joinToString(" ")
        return TonyMessage(time, symbol, comm, command, if (intensity == TonyIntensity.DISCRETO) "" else line, r, dir, opId, text)
    }

    companion object {
        /** Sentences about attitude only, added at [TonyIntensity.INTENSO]. */
        val EXTRA = listOf("Disciplina primeiro.", "A estratégia manda, a emoção obedece.", "Aqui quem dá as cartas é o plano.", "Sem pressa e sem medo.", "Método acima de palpite.")

        /** State -> pools by context -> lines. The context of each pool is written beside it. */
        val POOLS: Map<TonyComm, List<List<String>>> = mapOf(
            TonyComm.ANALISANDO to listOf(
                // 0: scanning, nothing special
                listOf("Estou de olho no mercado. Ainda não encontrei o ponto certo.", "Calma. Estou lendo o movimento.", "Mercado na tela, mão longe do botão. Primeiro a leitura.", "Paciência também é decisão. Sigo medindo.", "Olho no preço, cabeça no plano."),
                // 1: unstable regime
                listOf("Mercado nervoso. Eu não danço música sem ritmo.", "Candle para cima, candle para baixo. Isso é barulho, não é oportunidade.", "Com o mercado assim eu subo a régua.")),
            TonyComm.SEM_OPORTUNIDADE to listOf(
                listOf("Hoje não vou inventar negócio. Sem vantagem, sem entrada.", "Não estamos aqui para perseguir o mercado. Estamos aqui para dominar a nossa estratégia.", "Nada passou no meu crivo. Fico de fora e fico inteiro.", "Quem entra por tédio paga a conta. Eu espero.")),
            TonyComm.OPORTUNIDADE to listOf(
                listOf("Agora temos algo interessante. Estou avaliando a entrada.", "Tem coisa se armando aqui. Quero ver confirmar.", "Não vou entrar por impulso. Quero o preço trabalhando a nosso favor.", "Isso merece atenção. Ainda falta uma peça.")),
            TonyComm.ENTRADA to listOf(
                // 0: entry at a confirmed or precision point
                listOf("Agora temos uma oportunidade. {S}.", "Vamos nessa. {S} identificada.", "É agora. {S} com fundamento, não com pressa.", "O ponto que eu esperava apareceu. {S}.", "Entrada limpa. {S} com alvo e stop definidos."),
                // 1: the Oráculo points the other way
                listOf("O Oráculo aponta o outro lado. Eu li diferente e assumo a minha leitura: {S}.", "Discordo do Oráculo aqui. A minha conta fecha em {s}."),
                // 2: early entry
                listOf("Cedo, mas com fundamento. {S} antecipada.", "Peguei o começo do movimento. {S} antecipada, stop curto.")),
            TonyComm.ANDAMENTO to listOf(
                // 0: in profit with momentum in favour
                listOf("Segura. O movimento ainda está trabalhando a nosso favor.", "Operação andando do nosso lado. Deixa trabalhar.", "Não se mexe no que está funcionando."),
                // 1: against the entry, thesis still valid
                listOf("Recuo normal. A tese continua de pé e eu continuo dentro.", "Respirou contra, a estrutura não mudou. Fico.", "Um recuo não derruba uma tese. Sigo."),
                // 2: undefined
                listOf("Operação em desenvolvimento. Nem alvo, nem stop: paciência.", "Ainda sem definição. Os níveis continuam os mesmos.")),
            TonyComm.ALVO_PROXIMO to listOf(
                listOf("Estamos chegando perto. Vou acompanhar cada movimento.", "Falta pouco para o alvo. Olho no detalhe agora.", "O alvo está na vizinhança. Sem relaxar.")),
            TonyComm.RISCO to listOf(
                listOf("Não gostei dessa mudança. A força está desaparecendo.", "O movimento perdeu fôlego. Fico em alerta para sair.", "Momentum virando contra nós. Mais uma leitura assim e eu saio.")),
            TonyComm.ALVO_ATUALIZADO to listOf(
                // 0: extended to target 3
                listOf("O movimento pediu mais. Subo a régua.", "Força confirmada. Estico o alvo e protejo o que já andou."),
                // 1: reduced to target 1
                listOf("Menos força, menos ambição. Trago o alvo para perto.", "Reduzo a projeção. Prefiro o certo ao bonito."),
                // 2: target 1 done, stop protected
                listOf("Primeiro alvo riscado da lista. Stop protegido.", "Alvo 1 feito. Daqui para frente o risco diminuiu."),
                // 3: main target restored
                listOf("A força voltou. Volto ao alvo principal.", "Retomou o passo. O alvo principal está de novo na mesa.")),
            TonyComm.ALVO_ALCANCADO to listOf(
                listOf("Leitura feita, operação encerrada.", "Chegou onde a projeção dizia que podia chegar. Fora.", "Plano cumprido do começo ao fim.")),
            TonyComm.SAIDA to listOf(
                // 0: stop
                listOf("Fora da operação. Protegemos nossa estratégia.", "Stop é parte do plano, não é derrota. Fora.", "O mercado disse não. Eu respeito e saio."),
                // 1: thesis invalidated
                listOf("Essa entrada perdeu qualidade. Fora da operação.", "A tese caiu. Sem tese, sem posição.", "O motivo da entrada acabou. Eu não fico por teimosia."),
                // 2: momentum exit
                listOf("A força acabou antes do alvo. Saio com o que o movimento deu.", "Não espero o mercado devolver. Fora."),
                // 3: time or cost
                listOf("O tempo dessa ideia acabou. Fora, sem apego.", "Operação parada não paga o custo de esperar. Encerro."),
                // 4: no data, offline, user
                listOf("Sem dados eu não invento preço. Acompanhamento encerrado.", "Fiquei sem ver o mercado. Não vou fingir que sei o resultado.")),
            TonyComm.PROXIMA to listOf(
                // 0: nothing in sight yet
                listOf("Operação encerrada. Vamos procurar a próxima.", "Encerramos uma. Agora vamos procurar a próxima oportunidade.", "Página virada. O scanner não parou um segundo.", "Próxima. O mercado sempre oferece outra; eu só aceito a boa."),
                // 1: something already being watched
                listOf("Encerramos uma e já tem outra na mira.", "Mal fechei e já tem candidato. Vou conferir sem pressa."),
                // 2: after three wins in a row
                listOf("Três seguidas dentro do plano. Nada de se achar: a próxima começa do zero."),
                // 3: after three losses in a row
                listOf("Sequência ruim não muda o método. Muda o cuidado.")),
            TonyComm.PASSOU to listOf(
                listOf("Essa entrada já passou. Não vou perseguir o mercado. Procurando o próximo ponto.", "O ponto ficou para trás. Entrada perdida não vira entrada atrasada.", "Passou. Correr atrás de preço é pagar mais caro pelo mesmo risco.")),
            TonyComm.DADOS to listOf(
                listOf("Dados atrasados. Mantenho os níveis e não invento preço.", "Fiquei sem sinal do mercado. Nada de decisão no escuro.")),
            TonyComm.FORMACAO to listOf(
                // 0: confirmed setup in formation
                listOf("Fica atento. O mercado está mostrando alguma coisa.", "Não entra por ansiedade. Espera o preço confirmar.", "Tem jogo se armando. Mão fora do botão até eu mandar.", "Vi o movimento nascer. Agora quero a prova."),
                // 1: strong setup in formation
                listOf("Isso aqui é forte. Olho na tela: se confirmar, eu aviso na hora.", "Movimento com cara de coisa séria. Ainda não é entrada. Fica pronto.", "Quase lá. Falta a confirmação e eu não abro mão dela.")),
            TonyComm.PROTEGER to listOf(
                listOf("Protege o lucro. Não entrega o que conquistou.", "Já ganhamos terreno. Não devolve de graça.", "Lucro aberto não é lucro. Protege.")),
            TonyComm.MOMENTUM to listOf(
                listOf("O fôlego diminuiu. Atenção redobrada.", "A força está saindo do movimento. Eu estou vendo.", "Perdeu ritmo. Ainda dentro, mas de olho na porta.")),
            TonyComm.ALVO_ATINGIDO to listOf(
                listOf("Alvo riscado. Seguimos o plano.", "Bateu onde eu marquei. Próximo nível na mira.", "Mais um alvo no bolso. Sem euforia.")),
            TonyComm.DISCORDA to listOf(
                listOf("O Oráculo virou contra a minha operação. Eu sigo a minha tese enquanto ela valer.", "Oráculo de um lado, eu do outro. Quem decide aqui são os meus níveis.")),
        )
    }
}
