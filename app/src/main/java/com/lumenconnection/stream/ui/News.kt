package com.lumenconnection.stream.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import com.lumenconnection.stream.library.Smart
import androidx.compose.material.icons.rounded.SwipeUp
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumenconnection.stream.BuildConfig
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.Artists
import com.lumenconnection.stream.media.Backup
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Novidades de cada versão: aparecem uma vez depois de atualizar e reabrem pela
 * Ajuda. O mesmo texto vai para o release do GitHub (`docs/novidades`).
 */
object News {
    const val SITE = "https://lumenconnection.com.br/"

    data class Text(val pt: String, val en: String) {
        fun of(portuguese: Boolean) = if (portuguese) pt else en
    }

    class Item(val icon: ImageVector, val title: Text, val text: Text, /** Leva à tela da novidade. */ val route: String? = null)

    class Release(val version: String, /** Os destaques. */ val main: List<Item>, /** O resto, em "Ver tudo". */ val more: List<Text>)

    /** Da mais nova para a mais antiga. */
    val releases = listOf(
        Release(
            "2.7.3",
            main = listOf(
                Item(
                    Icons.Rounded.Image,
                    Text("A capa manda na tela", "The cover sets the scene"),
                    Text(
                        "Playlists, artistas e listas abrem com a capa grande, que se dissolve no fundo, e as cores da página saem dela. Dá para desligar em Aparência.",
                        "Playlists, artists and lists open with a large cover that melts into the background, and the page takes its colours from it. You can turn this off in Appearance.",
                    ),
                    Routes.APPEARANCE,
                ),
                Item(
                    Icons.Rounded.SwipeUp,
                    Text("O player acompanha o dedo", "The player follows your finger"),
                    Text(
                        "Puxe a barra para cima e ela cresce até a tela cheia. A capa ocupa o lugar do disco, que agora é uma opção em Aparência.",
                        "Pull the bar up and it grows to full screen. The cover takes the place of the record, which is now an option in Appearance.",
                    ),
                ),
                Item(
                    Icons.Rounded.Lyrics,
                    Text("Tempo e letra mais claros", "Clearer time and lyrics"),
                    Text(
                        "O tempo aparece acima do dedo enquanto você arrasta a barra, e a letra acende só o verso atual.",
                        "The time shows above your finger while you drag the bar, and only the current lyric line lights up.",
                    ),
                ),
                Item(
                    Icons.Rounded.Check,
                    Text("Avisos e erros que ajudam", "Notices and errors that help"),
                    Text(
                        "A confirmação aparece no próprio botão, e os erros dizem o que aconteceu e o que fazer.",
                        "Buttons confirm the action themselves, and errors say what happened and what to do.",
                    ),
                ),
            ),
            more = listOf(
                Text("Gênero e ano aparecem nas páginas quando a biblioteca tem essa informação.", "Genre and year show on pages when the library has them."),
                Text("O nome e o botão Tocar ficam no alto enquanto você rola a lista.", "The name and the Play button stay at the top as you scroll."),
                Text("O Início ficou sem a saudação.", "Home no longer has a greeting."),
            ),
        ),
        Release(
            "2.7.2",
            main = listOf(
                Item(
                    Icons.Rounded.Palette,
                    Text("Um destaque por tela", "One highlight per screen"),
                    Text(
                        "A cor do tema fica na ação principal e no que está tocando. Abas, filtros e opções escolhidas usam um tom neutro.",
                        "The theme colour is kept for the main action and what is playing. Selected tabs, filters and options use a neutral tone.",
                    ),
                ),
                Item(
                    Icons.Rounded.Layers,
                    Text("Menos linhas e cores", "Fewer lines and colours"),
                    Text(
                        "Cartões sem contorno e capas de reserva em cor chapada, sem degradê.",
                        "Cards without outlines, and flat placeholder covers with no gradient.",
                    ),
                ),
                Item(
                    Icons.Rounded.Straighten,
                    Text("Tudo no lugar", "Everything stays put"),
                    Text(
                        "As opções do player cabem numa linha só, e escolher uma aba não empurra mais as outras.",
                        "Player options fit on one line, and choosing a tab no longer pushes the others.",
                    ),
                ),
            ),
            more = listOf(
                Text("Textos e avisos mais simples.", "Simpler text and notices."),
                Text("Na importação, músicas duvidosas têm um ícone de aviso.", "When importing, doubtful songs show a warning icon."),
            ),
        ),
        Release(
            "2.7.1",
            main = listOf(
                Item(
                    Icons.Rounded.Checklist,
                    Text("Pendências num toque", "To fix in one tap"),
                    Text(
                        "Toque em qualquer ponto do cartão para abrir a lista. Os cartões também não mudam mais de lugar enquanto a tela carrega.",
                        "Tap anywhere on a card to open its list. Cards also stay put while the screen loads.",
                    ),
                    Routes.CARE,
                ),
            ),
            more = listOf(
                Text("Avisos e ajuda com palavras mais simples.", "Notices and help in plainer words."),
                Text("No controle do computador, um aviso de rede não tira os botões do lugar.", "When controlling the computer, a network notice no longer moves the buttons."),
            ),
        ),
        Release(
            "2.7.0",
            main = listOf(
                Item(
                    Icons.Rounded.Lyrics,
                    Text("Letras que acompanham a música", "Lyrics that follow the song"),
                    Text(
                        "No player, toque em Letra. Toque num verso para ir até ele, cole a tradução e compartilhe um trecho como imagem.",
                        "In the player, tap Lyrics. Tap a verse to jump to it, paste a translation and share a line as a picture.",
                    ),
                ),
                Item(
                    Icons.Rounded.Computer,
                    Text("O celular controla o computador", "Your phone controls the computer"),
                    Text(
                        "Toque, pause, mude o volume e escolha a próxima música do computador, pela rede de casa.",
                        "Play, pause, change the volume and pick the computer's next song, over your home network.",
                    ),
                    Routes.REMOTE,
                ),
                Item(
                    Icons.Rounded.Tune,
                    Text("Rádio por humor", "Mood radio"),
                    Text(
                        "Calma, foco, alegre ou treino: o app monta a fila pelo som das músicas, medido no computador.",
                        "Calm, focus, happy or workout: the app builds the queue from how songs sound, measured on your computer.",
                    ),
                    Routes.HOME,
                ),
                Item(
                    Icons.Rounded.Event,
                    Text("Sua semana", "Your week"),
                    Text(
                        "Toda segunda, uma lista nova com o que você ama, o que esqueceu e o que ainda não ouviu.",
                        "Every Monday, a new list with what you love, what you forgot and what you have yet to hear.",
                    ),
                    Routes.auto(Smart.Week),
                ),
                Item(
                    Icons.Rounded.History,
                    Text("Retrospectiva e máquina do tempo", "Recap and time machine"),
                    Text(
                        "Veja o que mais ouviu em cada mês, compartilhe como cartaz de festival e volte a tocar uma época.",
                        "See what you played most each month, share it as a festival poster and play a time in your life again.",
                    ),
                    Routes.RECAP,
                ),
            ),
            more = listOf(
                Text("Busca por um trecho da letra.", "Search by a line from the lyrics."),
                Text("Caminho entre duas músicas, mudando aos poucos.", "A path between two songs that changes little by little."),
                Text("Playlists ordenadas por ritmo e tom.", "Playlists sorted by tempo and key."),
                Text("Pastas para organizar as playlists.", "Folders to organise your playlists."),
                Text("Pendências: capas, letras e dados que faltam, com busca opcional na internet e desfazer.", "To fix: missing covers, lyrics and details, with optional online search and undo."),
                Text("Ficha da música: créditos, ritmo, tom e qualidade real do arquivo.", "Song details: credits, tempo, key and the file's real quality."),
                Text("Pular silêncios entre as músicas.", "Skip silences between songs."),
                Text("O aleatório evita o que tocou há pouco e separa músicas do mesmo artista.", "Shuffle avoids what just played and keeps songs by the same artist apart."),
            ),
        ),
        Release(
            "2.6.1",
            main = listOf(
                Item(
                    Icons.Rounded.CloudDownload,
                    Text("Toque e ouça o que está no computador", "Tap to play what's on your computer"),
                    Text(
                        "Tocar numa música que só está no computador agora a baixa e toca. Ela fica no celular para ouvir depois.",
                        "Tapping a song that is only on your computer now downloads and plays it. It stays on the phone for later.",
                    ),
                    Routes.LIBRARY,
                ),
            ),
            more = emptyList(),
        ),
        Release(
            "2.6.0",
            main = listOf(
                Item(
                    Icons.Rounded.Person,
                    Text("Perfil de artista", "Artist profiles"),
                    Text(
                        "Procure um artista e toque nele para ver tudo: mais tocadas, músicas e participações.",
                        "Search for an artist and tap to see everything they have: most played, songs and features.",
                    ),
                    Routes.SEARCH,
                ),
                Item(
                    Icons.Rounded.Edit,
                    Text("Edite de qualquer lugar", "Edit from anywhere"),
                    Text(
                        "Toque e segure a capa ou o título no player e na fila. Na Biblioteca, selecione várias para editar juntas, com desfazer.",
                        "Touch and hold the cover or title in the player and the queue. In the Library, select several to edit them together, with undo.",
                    ),
                    Routes.LIBRARY,
                ),
                Item(
                    Icons.Rounded.FilterAlt,
                    Text("Playlists que se atualizam", "Playlists that update themselves"),
                    Text(
                        "Crie playlists por regras, como gênero e ano, ou acompanhe um link do Spotify ou do YouTube e baixe só o que é novo.",
                        "Build playlists from rules such as genre and year, or follow a Spotify or YouTube link and download only what's new.",
                    ),
                    Routes.editRules(0),
                ),
                Item(
                    Icons.Rounded.Bedtime,
                    Text("Timer para dormir", "Sleep timer"),
                    Text(
                        "No player, escolha parar depois de um tempo ou no fim da música.",
                        "In the player, choose to stop after a while or at the end of the song.",
                    ),
                ),
                Item(
                    Icons.Rounded.Archive,
                    Text("Backup e restauração", "Backup and restore"),
                    Text(
                        "Biblioteca, playlists, histórico e ajustes num arquivo só, para trocar de celular sem perder nada.",
                        "Library, playlists, history and settings in a single file, so you can switch phones without losing them.",
                    ),
                    Routes.SETTINGS,
                ),
            ),
            more = listOf(
                Text("Rádio da música: toca as parecidas da sua biblioteca.", "Song radio: plays similar songs from your library."),
                Text("Listas automáticas no Início: mais tocadas, curtidas esquecidas e nunca ouvidas.", "Automatic lists on Home: most played, forgotten likes and never played."),
                Text("Limpeza de títulos, com prévia do antes e depois.", "Title clean-up, with a before and after preview."),
                Text("Artistas separados quando a música tem mais de um, com correção de um toque.", "Artists are split when a song has more than one, with one-tap fixes."),
                Text("Encontra músicas cujo arquivo sumiu e junta as repetidas.", "Finds songs whose file is gone and merges duplicates."),
                Text("Abre e exporta playlists .m3u8.", "Opens and exports .m3u8 playlists."),
                Text("Álbum, gênero e ano na edição da música.", "Album, genre and year when editing a song."),
                Text("Vídeos com miniatura na busca.", "Videos show a thumbnail in search."),
                Text("Corrigido: músicas que apareciam sem duração.", "Fixed: songs that showed no length."),
            ),
        ),
    )

    private val _shown = MutableStateFlow<List<Release>>(emptyList())
    val shown: StateFlow<List<Release>> = _shown.asStateFlow()

    private fun parts(version: String): List<Int> =
        // Antes da 2.6.0 a versão vista não era guardada.
        version.ifBlank { "2.4.0" }.split('.', '-').take(3).map { it.toIntOrNull() ?: 0 }

    private fun compare(a: String, b: String): Int =
        parts(a).zip(parts(b)).firstOrNull { (x, y) -> x != y }?.let { (x, y) -> x.compareTo(y) } ?: 0

    /** O que saiu depois da versão vista, da mais nova para a mais antiga. */
    fun since(seen: String, now: String): List<Release> =
        releases.filter { compare(it.version, seen) > 0 && compare(it.version, now) <= 0 }

    /** Quem acabou de instalar não vê: para essa pessoa tudo é novo. */
    fun toShow(seen: String, now: String, freshInstall: Boolean): List<Release> =
        if (seen == now || (seen.isBlank() && freshInstall)) emptyList() else since(seen, now)

    suspend fun atStart(context: Context) {
        val now = BuildConfig.VERSION_NAME
        val seen = Graph.settings.seenVersion()
        if (seen == now) return
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        _shown.value = toShow(seen, now, info.firstInstallTime == info.lastUpdateTime)
        Graph.settings.setSeenVersion(now)
    }

    fun open() {
        // Uma correção sozinha diria pouco: vem junto a versão que ela corrige.
        val line = parts(releases.first().version).take(2)
        _shown.value = releases.filter { parts(it.version).take(2) == line }
    }

    fun close() {
        _shown.value = emptyList()
    }

    /** O texto do release, nos dois idiomas. */
    fun markdown(release: Release): String = buildString {
        for (pt in listOf(true, false)) {
            append(if (pt) "## Novidades\n\n" else "## What's new\n\n")
            release.main.forEach { append("- **${it.title.of(pt)}**: ${it.text.of(pt)}\n") }
            release.more.forEach { append("- ${it.of(pt)}\n") }
            append("\n")
        }
        append("[Lumen Connection]($SITE)\n")
    }
}

@Composable
fun NewsDialog(open: (String) -> Unit) {
    val shown by News.shown.collectAsStateWithLifecycle()
    if (shown.isEmpty()) return
    Dialog(onDismissRequest = News::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        NewsCard(shown, open, Modifier.padding(16.dp))
    }
}

@Composable
internal fun NewsCard(shown: List<News.Release>, open: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = Lumen.colors
    val context = LocalContext.current
    val pt = LocalConfiguration.current.locales[0].language == "pt"
    var all by remember { mutableStateOf(false) }
    Column(
        modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(Lumen.dimens.radiusLg))
            .background(c.card)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.news_title, shown.first().version.removeSuffix(".0")),
            style = LumenText.title,
            modifier = Modifier.semantics { heading() },
        )
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            shown.forEachIndexed { i, release ->
                if (i > 0) Text(stringResource(R.string.help_version, release.version), style = LumenText.section)
                release.main.forEach { item -> NewsRow(item, pt) { News.close(); open(it) } }
                if (all) release.more.forEach { Text(it.of(pt), style = LumenText.small) }
            }
            if (!all && shown.any { it.more.isNotEmpty() }) LumenButton(stringResource(R.string.news_all), { all = true }, kind = ButtonKind.Soft)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LumenButton(
                stringResource(R.string.news_site),
                // A janela fica: quem foi ao site ainda não leu o resto.
                { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(News.SITE))) } },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
            )
            LumenButton(stringResource(R.string.news_start), News::close, modifier = Modifier.fillMaxWidth(), kind = ButtonKind.Soft)
        }
    }
}

@Composable
private fun NewsRow(item: News.Item, pt: Boolean, onTry: (String) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val c = Lumen.colors
        Icon(item.icon, null, tint = c.muted, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.title.of(pt), style = LumenText.body.copy(fontWeight = FontWeight.SemiBold))
            Text(item.text.of(pt), style = LumenText.small)
            item.route?.let { route ->
                Text(
                    stringResource(R.string.news_try),
                    style = LumenText.small.copy(color = c.accentText, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.clickable(role = Role.Button) { onTry(route) }.padding(vertical = 8.dp),
                )
            }
        }
    }
