package com.lumenconnection.stream.player

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * O player como o sistema o enxerga.
 *
 * O ExoPlayer só conhece a faixa atual e a próxima, então sozinho ele desligaria
 * "anterior" na notificação e no fone, e "próxima" pularia por fora da
 * [PlayerQueue]. Aqui os dois botões passam pelas mesmas regras da tela.
 */
@OptIn(UnstableApi::class)
class SessionPlayer(player: Player) : ForwardingSimpleBasePlayer(player) {

    override fun getState(): State {
        val state = super.getState()
        if (state.playlist.isEmpty()) return state
        val commands = state.availableCommands.buildUpon()
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .addIf(Player.COMMAND_SEEK_TO_NEXT, PlayerController.hasNext())
            .addIf(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, PlayerController.hasNext())
            .build()
        return state.buildUpon().setAvailableCommands(commands).build()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> =
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> {
                PlayerController.next()
                Futures.immediateVoidFuture()
            }
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                PlayerController.prev()
                Futures.immediateVoidFuture()
            }
            else -> super.handleSeek(mediaItemIndex, positionMs, seekCommand)
        }

    private fun Player.Commands.Builder.addIf(command: Int, condition: Boolean) =
        if (condition) add(command) else remove(command)
}
