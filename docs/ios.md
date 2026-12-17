# Volumen no iPhone: plano

Ponto de partida: o app de celular é Android puro, com 11,7 mil linhas de Kotlin e a interface toda em Jetpack Compose. Cerca de um terço desse código não toca no Android (sincronização, fila do player, nomes de faixa, regras do conversor, importador de playlists), e a interface já está escrita no mesmo modelo que o Compose Multiplatform usa no iOS.

## Recomendação

**Kotlin Multiplatform com Compose Multiplatform**, sem reescrever em Swift. A lógica e a maior parte das telas passam a ser um código só para Android e iPhone, e o app Android continua saindo do mesmo repositório. Escrever do zero em SwiftUI deixaria dois apps para manter, com cada correção feita duas vezes.

## O que vai para o iPhone e o que não vai

| Recurso | iPhone | Motivo |
|---|---|---|
| Biblioteca, playlists, curtidas, fila | Sim | Código compartilhado |
| Player com tela de bloqueio e fone | Sim | AVPlayer no lugar do Media3 |
| Sincronizar com o computador | Sim, com o app aberto | O iOS suspende apps em segundo plano e pede permissão de rede local |
| Temas, editar música e capa | Sim | Código compartilhado |
| Baixar de link direto (MP3, imagem, GIF) | Sim | Download HTTP comum |
| Baixar do YouTube e outros sites | **Não** | yt-dlp é Python e o NewPipe é Java: nenhum dos dois roda no iOS. E a App Store recusa app que baixa vídeo de terceiros (diretriz 5.2.3) |
| Conversor | Parcial | O ffmpeg-kit, que era o jeito comum de levar o ffmpeg ao iOS, foi descontinuado em 2025. Dá para converter o básico com o AVFoundation (áudio para M4A, vídeo para MP4, imagem para JPG, PNG e HEIC) ou compilar o ffmpeg por conta própria, respeitando a LGPL |
| Autoatualizador | Não precisa | No iPhone quem atualiza é a App Store ou o TestFlight |

Na prática, o Volumen para iPhone é um **player e biblioteca que conversa com o computador**. Quem baixa é o PC.

## Troca de peças

| Hoje (Android) | No código compartilhado | Só no iOS |
|---|---|---|
| Room | Room KMP (tem iOS desde a 2.7) | |
| DataStore | DataStore KMP | |
| OkHttp | Ktor | |
| Coil 3 | Coil 3 (já é multiplataforma) | |
| Navigation Compose | Navigation do Compose Multiplatform | |
| `java.io`, `java.util` | kotlinx-io, kotlinx-datetime | |
| Media3 / ExoPlayer | interface `Player` comum | AVPlayer + MPNowPlayingInfoCenter |
| Serviço de download | | URLSession em segundo plano |
| "Compartilhar" (ShareActivity) | | Share Extension |
| Seletor de arquivos (SAF) | | UIDocumentPicker |
| PackageInstaller | | (sai) |

## Fases

1. **Separar a lógica num módulo `shared`** (dá para fazer daqui, no Windows). Mover para `commonMain` o que não depende do Android: `SyncDto`, `SyncApi` (trocando OkHttp por Ktor), `PlayerQueue`, `TrackNaming`, `TextUtils`, `MatchScore`, as regras do `Conversion` e o banco com Room KMP. O app Android continua igual e os 129 testes têm de seguir passando. Os alvos iOS ficam declarados, mas só compilam num Mac.
2. **Compilar o iOS no GitHub Actions.** As máquinas macOS do GitHub compilam o framework e rodam os testes no simulador. Assim ninguém precisa de um Mac só para compilar.
3. **Passar as telas para `commonMain`**, trocando o que for do Android (ícones, permissões, `Context`) por interfaces comuns.
4. **Montar o app iOS**: projeto Xcode mínimo que abre as telas em Compose, player com AVPlayer, tela de bloqueio, permissão de rede local para a sincronização, Share Extension.
5. **Assinar e distribuir pelo TestFlight**, depois pela App Store.

## O que depende de você

- **Conta Apple Developer** (US$ 99 por ano). Sem ela não se instala em iPhone de outra pessoa, nem pelo TestFlight.
- **Um iPhone para testar.** O simulador cobre a interface, mas não toca no fone, na tela de bloqueio nem na rede Wi-Fi de verdade.
- **Um Mac**, só para depurar no simulador. Compilar e publicar dá pelo GitHub Actions.
- **Aceitar o escopo:** no iPhone o app não baixa do YouTube nem de outros sites.
- **Página de privacidade** com endereço público, que a App Store exige. Dá para escrever a partir do que o app já faz (sem conta e sem rastreamento).
