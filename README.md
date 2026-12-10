# Player Widget

Widget de tela inicial para Android 8.0+ que controla qualquer player de música.

```
┌──────────────────────────────────────────┐
│ [capa]  Nome da faixa                 ⚙  │
│         Artista                          │
├──────────────────────────────────────────┤
│  Vol-   Voltar   Play/Pausa  Avançar Vol+ │
└──────────────────────────────────────────┘
```

## Compilar o APK

1. Instale o **Android Studio** (versão Ladybug ou mais nova).
2. *File → Open* e escolha a pasta `PlayerWidget`.
3. Espere o Gradle sincronizar (na primeira vez ele baixa as dependências).
4. *Build → Build App Bundle(s) / APK(s) → Build APK(s)*.
5. O APK fica em `app/build/outputs/apk/debug/app-debug.apk`.

## Instalar na central multimídia

- Copie o `app-debug.apk` para um pendrive, conecte na central e abra pelo gerenciador de arquivos; **ou**
- pelo ADB: `adb install app-debug.apk`

## Primeiro uso

1. Abra o app **Player Widget** e toque em **Abrir acesso às notificações**.
   Ative "Player Widget (informações da música)".
   - Sem isso os botões funcionam, mas o nome da música e a capa não aparecem.
   - Se a central não tiver essa tela, use o ADB:
     `adb shell cmd notification allow_listener com.playerwidget/com.playerwidget.MediaListenerService`
2. Na tela inicial, segure num espaço vazio → **Widgets** → **Player de Mídia**.
3. Segure o widget para redimensionar; ele se redesenha mantendo a proporção.

> O launcher precisa aceitar widgets do Android. Se o Car Web Guru não aceitar,
> teste no launcher original da central.

## Como funciona

| Arquivo | Função |
|---|---|
| `MediaListenerService.kt` | Lê a sessão de mídia ativa (título, artista, álbum, capa, tocando/pausado). |
| `MediaActions.kt` | Botões: usa a sessão ativa ou, sem acesso, envia teclas de mídia ao sistema. Volume via `AudioManager`. |
| `WidgetRenderer.kt` | Desenha o widget inteiro numa imagem do tamanho exato (proporção perfeita em qualquer tamanho). |
| `widget_player.xml` | Imagem + áreas de toque invisíveis por cima. |
| `WidgetUpdater.kt` | Calcula o tamanho real do widget e atualiza a imagem e os cliques. |
| `SettingsActivity.kt` | Tela da engrenagem: tamanho dos botões, cores, transparências, capa/álbum, com prévia ao vivo. |

### Mudando a proporção painel/controles

Se quiser outra divisão (ex.: painel 60% / controles 40%), altere **os dois** juntos:
- os pesos `55`/`45` em `res/layout/widget_player.xml`
- `PANEL_FRACTION` em `WidgetRenderer.kt`

O mesmo vale para a largura da engrenagem (`6`/`1` ↔ `GEAR_FRACTION`).

## Limitações conhecidas

- Players que não publicam sessão de mídia (alguns players de fábrica de centrais chinesas)
  não mostram informações no widget.
- Não há barra de progresso arrastável (limite dos widgets do Android).
