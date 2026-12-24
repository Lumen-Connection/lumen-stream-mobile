package com.lumenconnection.stream.player

import com.lumenconnection.stream.library.RepeatMode
import kotlin.random.Random

/**
 * Port da lógica de fila do `PlaybackEngine` do desktop (`src/player/playbackengine.cpp`).
 *
 * Fica deliberadamente **fora do ExoPlayer** e sem nenhuma dependência de
 * Android: opera só sobre ids de faixa, o que permite testar a semântica exata
 * do desktop e evita brigar com a playlist interna do Media3 — o controlador
 * alimenta o player um item por vez.
 *
 * Duas filas, como no desktop: a fila de contexto (playlist, curtidas ou
 * biblioteca) e a fila manual "a seguir", que tem precedência.
 */
class PlayerQueue(private val rng: Random = Random.Default) {

    var context: List<Long> = emptyList()
        private set
    var contextName: String = ""
        private set

    private val _userQueue = mutableListOf<Long>()
    val userQueue: List<Long> get() = _userQueue

    var currentId: Long? = null
        private set

    /**
     * Última posição conhecida no contexto. Preservada enquanto toca uma faixa
     * da fila manual que não pertence ao contexto — sem isso, `next()` acharia
     * que o contexto acabou em vez de apenas ter sido desviado.
     */
    var contextIndex: Int = -1
        private set

    var shuffle: Boolean = false
        private set
    var repeat: RepeatMode = RepeatMode.OFF

    /** O que o sorteio precisa saber de cada música. */
    data class Hint(val artist: String, val hoursAgo: Long)

    /** Nulo: sorteio puro. */
    var hints: Map<Long, Hint>? = null

    private var shuffleBag: MutableList<Int> = mutableListOf()
    private var shufflePos: Int = 0

    // --- Transporte ---

    /** Começa um novo contexto de reprodução. */
    fun playTrack(trackId: Long, newContext: List<Long>, name: String) {
        context = newContext
        contextName = name
        contextIndex = -1
        // Antes de embaralhar: o baralho é montado em volta da faixa atual.
        setCurrent(trackId)
        if (shuffle) rebuildShuffleBag()
    }

    /** Toca uma faixa adiante no contexto, escolhida na lista "a seguir". */
    fun jumpTo(trackId: Long) {
        setCurrent(trackId)
        if (!shuffle) return
        val at = shuffleBag.indexOf(contextIndex)
        if (at < shufflePos) return
        shufflePos = at + 1
        if (shufflePos >= shuffleBag.size) rebuildShuffleBag()
    }

    /** Toca um item da fila manual; os que estavam antes dele saem junto. */
    fun jumpToQueued(index: Int): Long? {
        val id = _userQueue.getOrNull(index) ?: return null
        _userQueue.subList(0, index + 1).clear()
        setCurrent(id)
        return id
    }

    private fun setCurrent(trackId: Long) {
        currentId = trackId
        val idx = context.indexOf(trackId)
        if (idx >= 0) contextIndex = idx
    }

    /**
     * Próxima faixa. Devolve `null` quando não há para onde ir — fim do
     * contexto com repetição desligada, como o desktop, que simplesmente para
     * de avançar.
     */
    fun next(): Long? {
        val id = peekNext() ?: return null
        val queued = _userQueue.isNotEmpty()
        val fromBag = !queued && shuffle && contextPosition() >= 0
        if (queued) _userQueue.removeAt(0)
        // Antes de andar no baralho: ao reembaralhar, é a faixa nova que não pode
        // sair de novo logo em seguida.
        setCurrent(id)
        if (fromBag) advanceShuffle()
        return id
    }

    /**
     * A faixa que [next] devolveria, sem andar. O player a deixa carregada de
     * antemão: é o que permite emendar uma música na outra com a tela apagada.
     */
    fun peekNext(): Long? {
        if (currentId == null) return null
        // A fila manual tem precedência sobre o contexto.
        _userQueue.firstOrNull()?.let { return it }
        if (context.isEmpty()) return null

        val idx = contextPosition()
        if (idx < 0) return context.first()
        if (shuffle) return context.getOrNull(shuffleIndex())
        val candidate = idx + 1
        return when {
            candidate < context.size -> context[candidate]
            repeat == RepeatMode.ALL -> context.first()
            else -> null // fim do contexto
        }
    }

    /** Tocando uma faixa da fila manual fora do contexto, vale de onde ele parou. */
    private fun contextPosition(): Int {
        val idx = context.indexOf(currentId)
        return if (idx >= 0) idx else contextIndex
    }

    /**
     * Faixa anterior. O desktop dá a volta no contexto independentemente do modo
     * de repetição. A regra dos 3 s (voltar ao início em vez de trocar de faixa)
     * vive no controlador, que é quem conhece a posição do player.
     */
    fun prev(): Long? {
        if (currentId == null || context.isEmpty()) return null

        var idx = context.indexOf(currentId)
        if (idx < 0) idx = contextIndex
        if (idx < 0) return null

        val prevIdx = (idx - 1 + context.size) % context.size
        val id = context[prevIdx]
        setCurrent(id)
        return id
    }

    // --- Modos ---

    fun setShuffleMode(on: Boolean) {
        if (shuffle == on) return
        shuffle = on
        if (on) {
            rebuildShuffleBag()
        } else {
            shuffleBag = mutableListOf()
            shufflePos = 0
        }
    }

    /** Desligado → Todas → Uma → Desligado. */
    fun cycleRepeatMode() {
        repeat = when (repeat) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
    }

    /**
     * Baralho de aleatórios: uma permutação dos índices do contexto que avança
     * sem repetir até esgotar, e só então é reembaralhada — como um baralho de
     * cartas, não um sorteio a cada faixa.
     */
    private fun rebuildShuffleBag() {
        shuffleBag = MutableList(context.size) { it }

        // Fisher–Yates, igual ao desktop.
        for (i in shuffleBag.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val tmp = shuffleBag[i]
            shuffleBag[i] = shuffleBag[j]
            shuffleBag[j] = tmp
        }
        shufflePos = 0

        // Se a faixa atual está no baralho, começa depois dela para o next()
        // não sortear ela mesma de imediato.
        val cur = context.indexOf(currentId)
        if (cur >= 0) {
            val at = shuffleBag.indexOf(cur)
            if (at >= 0) {
                val tmp = shuffleBag[0]
                shuffleBag[0] = shuffleBag[at]
                shuffleBag[at] = tmp
                shufflePos = 1 % maxOf(1, shuffleBag.size)
                freshen(fixed = true)
                return
            }
        }
        freshen(fixed = false)
    }

    /**
     * Arruma o sorteio, como no computador: as tocadas há pouco vão para o fim e o
     * mesmo artista não vem em seguida enquanto houver outro.
     */
    private fun freshen(fixed: Boolean) {
        val known = hints ?: return
        fun hint(i: Int) = known[context[i]]
        val head = if (fixed) shuffleBag.take(1) else emptyList()
        val (recent, rested) = shuffleBag.drop(head.size).partition { (hint(it)?.hoursAgo ?: Long.MAX_VALUE) < RECENT_HOURS }
        val left = ArrayDeque(rested + recent)
        val out = head.toMutableList()
        while (left.isNotEmpty()) {
            val near = out.takeLast(APART).reversed().mapNotNull { hint(it)?.artist?.ifEmpty { null } }
            // Não dando para afastar de todas, ao menos não repete a última. Olha só um
            // pouco à frente: basta para separar, e uma lista enorme não pesa.
            val pick = (near.size downTo 0).firstNotNullOf { n ->
                val avoid = near.take(n)
                (0 until minOf(LOOK, left.size)).firstOrNull { hint(left[it])?.artist !in avoid }
            }
            out += left.removeAt(pick)
        }
        shuffleBag = out
    }

    private fun shuffleIndex(): Int {
        if (shuffleBag.size != context.size || shufflePos >= shuffleBag.size) rebuildShuffleBag()
        return shuffleBag.getOrElse(shufflePos) { -1 }
    }

    private fun advanceShuffle() {
        shufflePos = (shufflePos + 1) % shuffleBag.size
        // Ao dar a volta, reembaralha para o próximo ciclo.
        if (shufflePos == 0) rebuildShuffleBag()
    }

    // --- Fila manual ---

    /** Enfileira; se nada toca ainda, começa a tocar — comportamento do desktop. */
    fun enqueue(trackId: Long): Boolean {
        if (currentId == null) {
            setCurrent(trackId)
            return true // o chamador deve carregar e tocar
        }
        _userQueue.add(trackId)
        return false
    }

    fun removeFromQueue(index: Int) {
        if (index in _userQueue.indices) _userQueue.removeAt(index)
    }

    fun clearUserQueue() = _userQueue.clear()

    fun reorderUserQueue(from: Int, to: Int) {
        if (from !in _userQueue.indices || to !in _userQueue.indices || from == to) return
        val item = _userQueue.removeAt(from)
        _userQueue.add(to, item)
    }

    /** O que ainda vem do contexto depois da faixa atual (sem a fila manual). */
    fun upcomingContext(): List<Long> {
        if (context.isEmpty()) return emptyList()
        // No aleatório o que vem é o resto do baralho, não a ordem da playlist.
        if (shuffle && shuffleBag.size == context.size) {
            return shuffleBag.drop(shufflePos).map { context[it] }
        }
        var idx = context.indexOf(currentId)
        if (idx < 0) idx = contextIndex
        if (idx < 0) return context
        return context.drop(idx + 1)
    }

    private companion object {
        const val RECENT_HOURS = 24L
        const val APART = 3
        const val LOOK = 40
    }

    // --- Persistência ---

    /** Restaura o estado salvo em `playback_state`. */
    fun restore(
        currentTrackId: Long?,
        contextIds: List<Long>,
        userQueueIds: List<Long>,
        savedContextIndex: Int,
        name: String,
        shuffleOn: Boolean,
        repeatMode: RepeatMode,
    ) {
        context = contextIds
        contextName = name
        _userQueue.clear()
        _userQueue.addAll(userQueueIds)
        currentId = currentTrackId
        contextIndex = savedContextIndex
        repeat = repeatMode
        shuffle = shuffleOn
        if (shuffleOn) rebuildShuffleBag()
    }
}
