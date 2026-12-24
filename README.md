<h1>
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/brand/logo-fundo-escuro.svg">
  <img src="assets/brand/logo-fundo-claro.svg" alt="Volumen" width="420">
</picture>
</h1>

**PT-BR** · [English below](#english)

Cole um link, escolha o formato e o arquivo entra na sua biblioteca. Música toca em segundo plano, com playlists e fila. **Livre, aberto e sem rastreamento**, sem contas e sem telemetria.

| Início | Tocando agora | Baixar | Aparência |
| --- | --- | --- | --- |
| ![Tela inicial](assets/screenshots/inicio.png) | ![Player em tela cheia](assets/screenshots/tocando.png) | ![Downloads](assets/screenshots/baixar.png) | ![Temas e cores](assets/screenshots/aparencia.png) |

Volumen é o novo nome do **Lumen Stream**. A versão 2.0 também traz para dentro o [Lumen Music Mobile](https://github.com/Lumen-Connection/lumen-music-mobile). É o par do [Volumen](https://github.com/Lumen-Connection/lumen-stream) para computador.

## Recursos

**Baixar**
- Vídeo e áudio de sites compatíveis com **NewPipe Extractor** e **yt-dlp**, com troca automática entre os dois
- "Compartilhar" de qualquer app, ou colar o link
- Playlists do YouTube e do Spotify: você confere a lista antes, e ela vira uma playlist na biblioteca
- MP3, Opus, qualidade máxima e legendas, com **ffmpeg embutido**
- Links diretos de imagem e GIF, e GIF a partir de um trecho de vídeo
- Fila que continua depois de fechar o app, com limite de velocidade

**Ouvir**
- Toca com a tela apagada, com controles na notificação, na tela de bloqueio e no fone
- Playlists com capa e ordem livre, curtidas, fila, aleatório e repetição
- Também toca as músicas que já estão no aparelho, sem copiar os arquivos
- Edita nome, artista, álbum, gênero, ano e capa, uma música ou várias de uma vez, com desfazer
- Perfil de cada artista, com as participações, e correção de nomes separados por engano
- Listas automáticas, playlists por regras e playlists que acompanham um link
- Rádio da música, montada só com a sua biblioteca, e timer para dormir
- Letras que acompanham a música, com tradução colada por você, busca por trecho e imagem para compartilhar
- Rádio por humor, caminho entre duas músicas e playlists por ritmo e tom, com o som medido no computador
- "Sua semana" toda segunda, retrospectiva, máquina do tempo e pastas de playlists
- Letras do LRCLIB e dados do MusicBrainz, só se você ligar, com aviso do que é enviado
- Limpeza de títulos, reparo de arquivos que sumiram, músicas repetidas e playlists `.m3u8`
- Backup de tudo num arquivo só, menos os arquivos das músicas

**Converter**
- Áudio, vídeo e imagem entre os formatos comuns, GIF de um vídeo, vídeo sem som e fotos num PDF, tudo no aparelho

**Sincronizar com o computador**
- Traz playlists, curtidas e as músicas que você escolher, pela sua rede Wi-Fi e com um PIN
- O que você curte e ouve no celular volta para o computador
- O celular controla o que toca no computador

**Deixar do seu jeito**
- 54 temas (37 escuros e 17 claros), 19 cores de destaque, qualquer cor em hexadecimal, ou a cor da capa que está tocando
- Alto contraste, modo compacto e menos movimento
- Português e inglês

## Instalação

Baixe o APK da sua arquitetura (ou o `universal`) na página de [Releases](../../releases). O Android pode mostrar um aviso do Play Protect, como faz com todo app de fora da Play Store.

**Vem do Lumen Stream 0.3?** Instale por cima: histórico, tags e favoritos continuam, e os áudios já baixados aparecem na biblioteca de músicas.

**Vem do Lumen Music Mobile?** O Android não deixa um app ler os dados de outro. Sincronize com o computador para trazer tudo de volta, ou adicione as músicas do aparelho pela Biblioteca. Desinstale o app antigo só depois de conferir.

## Build

Requisitos: JDK 17 e Android SDK (API 37).

```
./gradlew testDebugUnitTest assembleDebug
```

Os testes rodam sem emulador e deixam uma imagem de cada tela em `app/build/outputs/telas`.

## Licença

AGPL-3.0, a mesma do [Volumen](https://github.com/Lumen-Connection/lumen-stream) para computador. O app embute NewPipe Extractor (GPLv3) e ffmpeg (GPL), compatíveis com a AGPL. O redesenho foi inspirado no [Kopuz](https://github.com/Kopuz-org/kopuz); nenhum código dele foi usado.

---

## English

Paste a link, pick a format, and the file lands in your library. Music plays in the background, with playlists and a queue. **Free, open and tracking-free**: no accounts, no telemetry.

Volumen is the new name of **Lumen Stream**. Version 2.0 also brings in [Lumen Music Mobile](https://github.com/Lumen-Connection/lumen-music-mobile). It pairs with [Volumen](https://github.com/Lumen-Connection/lumen-stream) for desktop.

### Features

**Download**
- Video and audio from sites supported by **NewPipe Extractor** and **yt-dlp**, switching between them automatically
- "Share" from any app, or paste the link
- YouTube and Spotify playlists: review the list first, and it becomes a playlist in your library
- MP3, Opus, best quality and subtitles, with **embedded ffmpeg**
- Direct image and GIF links, and GIFs from a video clip
- A queue that resumes after the app closes, with rate limiting

**Listen**
- Plays with the screen off, with notification, lock screen and headset controls
- Playlists with covers and free ordering, likes, queue, shuffle and repeat
- Also plays music already on the device, without copying the files
- Edit name, artist, album, genre, year and cover, for one song or several at once, with undo
- A profile for each artist, with features, and fixes for names split by mistake
- Automatic lists, rule-based playlists and playlists that follow a link
- Song radio built only from your library, and a sleep timer
- Lyrics that follow the song, with a translation you paste, search by line and a picture to share
- Mood radio, a path between two songs and playlists by tempo and key, with the sound measured on your computer
- "Your week" every Monday, a recap, a time machine and playlist folders
- Lyrics from LRCLIB and details from MusicBrainz, only if you turn them on, after showing what is sent
- Title clean-up, repair for missing files, duplicate songs and `.m3u8` playlists
- Back up everything in a single file, except the song files

**Convert**
- Audio, video and images between the common formats, GIF from a video, video without sound and photos into one PDF, all on the device

**Sync with your computer**
- Brings playlists, likes and the songs you choose over your own Wi-Fi, paired with a PIN
- What you like and play on the phone goes back to the computer
- The phone controls what plays on the computer

**Make it yours**
- 54 themes (37 dark, 17 light), 19 accent colours, any hex colour, or the colour of the current cover
- High contrast, compact mode and reduced motion
- Portuguese and English

### Install

Grab the APK for your architecture (or the `universal` one) from [Releases](../../releases). Android may show a Play Protect warning, as it does for any app from outside the Play Store.

**Coming from Lumen Stream 0.3?** Install over it: history, tags and favourites stay, and audio you already downloaded shows up in the music library.

**Coming from Lumen Music Mobile?** Android does not let one app read another's data. Sync with your computer to bring everything back, or add the device's music from the Library. Uninstall the old app only after checking.

### License

AGPL-3.0, the same as the [Volumen](https://github.com/Lumen-Connection/lumen-stream) desktop app. It embeds NewPipe Extractor (GPLv3) and ffmpeg (GPL), both AGPL-compatible. The redesign was inspired by [Kopuz](https://github.com/Kopuz-org/kopuz); none of its code was used.
