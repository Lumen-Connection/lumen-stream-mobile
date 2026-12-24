package com.lumenconnection.stream.sync

import com.lumenconnection.stream.Graph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** O celular como controle do computador pareado, pela rede de casa. */
object RemoteControl {
    enum class Problem { Unpaired, Unreachable, Off, Old }

    /** O resultado, ou por que não deu. */
    class Answer<T>(val value: T?, val problem: Problem?)

    private suspend fun <T> ask(find: Boolean, block: suspend (SyncApi) -> T): Answer<T> {
        val paired = Graph.settings.pairedServer.first() ?: return Answer(null, Problem.Unpaired)
        return try {
            Answer(block(SyncApi(paired.host, paired.port, paired.token)), null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteOffException) {
            Answer(null, Problem.Off)
        } catch (e: RemoteOldException) {
            Answer(null, Problem.Old)
        } catch (e: SyncUnauthorizedException) {
            Graph.settings.clearPairedServer()
            Answer(null, Problem.Unpaired)
        } catch (e: Exception) {
            // Pode ter só mudado de endereço na rede.
            if (find && AutoSync.locate(paired)?.takeIf { it.host != paired.host || it.port != paired.port } != null) ask(false, block)
            else Answer(null, Problem.Unreachable)
        }
    }

    suspend fun state(): Answer<RemoteStateDto> = ask(find = true) { it.player() }

    suspend fun cover(trackId: Long): ByteArray? = ask(find = false) { it.trackCover(trackId) }.value

    suspend fun send(command: String, values: JsonObjectBuilder.() -> Unit = {}): Problem? =
        ask(find = true) { it.command(buildJsonObject { put("cmd", command); values() }) }.problem
}
