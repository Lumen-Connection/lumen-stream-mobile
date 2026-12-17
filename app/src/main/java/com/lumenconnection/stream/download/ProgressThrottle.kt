package com.lumenconnection.stream.download

/**
 * Limita escritas no banco + notificações de progresso: antes cada tick do
 * downloader virava um UPDATE no Room e um notify() — centenas por segundo
 * em conexões rápidas. Emite no máximo a cada [MIN_INTERVAL_MS] ou a cada
 * 1 ponto percentual, e sempre ao chegar em 100%.
 */
internal class ProgressThrottle(private val clock: () -> Long = System::currentTimeMillis) {
    private var lastAt = Long.MIN_VALUE / 2
    private var lastPercent = -1

    fun shouldEmit(progress: Float): Boolean {
        val now = clock()
        // Ponto percentual inteiro (arredondado): evita que 0.11f - 0.10f
        // (= 0.00999…) deixe de contar como 1%.
        val percent = Math.round(progress * 100f)
        val emit = progress >= 1f ||
            percent > lastPercent ||
            now - lastAt >= MIN_INTERVAL_MS
        if (emit) {
            lastAt = now
            lastPercent = percent
        }
        return emit
    }

    companion object {
        const val MIN_INTERVAL_MS = 500L
    }
}
