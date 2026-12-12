# Ludo (OPPA) — Estrutura do APK para revisão externa

Pacote de código-fonte do app Android **Ludo** (assistente pessoal da OPPA),
versão **0.4.0** (versionCode 15), para outra IA/desenvolvedor analisar erros —
principalmente do fluxo de voz. **Não contém**: APK, keystore/assinatura,
`.env`, chaves/tokens, modelo Vosk binário, AARs, caches nem build outputs
(onde baixar as dependências está na seção 5).

> Atenção: `README.md` e partes do `RELATORIO.md` descrevem fases anteriores
> (Kotlin/Jetpack Compose). O APK atual (0.3.0→0.4.0) é **Views/Java puro**,
> descrito aqui. A versão Compose foi abandonada porque fechava ao abrir
> (ver histórico, seção 7) e **não** está neste pacote.

## 1. Árvore de arquivos (com tamanhos)

```
ESTRUTURA.md                                  (este arquivo)
README.md                                2.888 B   visão geral (fases 1/2)
RELATORIO.md                            44.507 B   relatório/histórico completo
android/
├── build-views.sh                       3.640 B   build manual (sem Gradle)
└── app/src/main/
    ├── AndroidManifest.xml              1.310 B
    ├── java/br/com/oppa/
    │   └── MainActivity.java          112.584 B   ÚNICO arquivo Java (2.331 linhas)
    └── res/
        ├── values/themes.xml              334 B
        ├── values/colors.xml              121 B
        ├── drawable-nodpi/
        │   ├── ludo_personagem.webp   105.352 B   ETzinho oficial (transparência)
        │   └── ic_launcher_foreground.png 118.057 B
        ├── mipmap-anydpi-v26/ic_launcher.xml        270 B (adaptive icon)
        ├── mipmap-anydpi-v26/ic_launcher_round.xml  270 B
        └── mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/
            ic_launcher.png / ic_launcher_round.png  5.187–49.198 B cada
backend/                                     (opcional; app funciona sem ele)
├── Dockerfile                             208 B
├── requirements.txt                        92 B
└── app/
    ├── __init__.py                          0 B
    ├── main.py                          8.677 B   rotas FastAPI (chat/memória)
    ├── ai_provider.py                   7.975 B   camada de IA (Gemini/OpenAI-compat/demo)
    ├── personality.py                   3.062 B   prompt/persona do Ludo
    ├── config.py                        2.489 B   lê variáveis de ambiente
    ├── models.py                        1.717 B
    └── db.py                              567 B   SQLite local / PostgreSQL
```

## 2. Arquitetura

- **Activity única**: `br.com.oppa.MainActivity extends Activity` (sem
  AppCompat/AndroidX/Compose). Toda a UI é programática (Views + Canvas):
  fundo escuro neon, personagem ETzinho, balão de fala, onda sonora, ações
  rápidas, botão grande de microfone, interruptores, diagnóstico de voz,
  campo de texto, navegação inferior (Início/Conversar/Ferramentas/Projetos/
  Perfil) e 9 estados visuais animados (IDLE/LISTENING/THINKING/SPEAKING/
  EXECUTING/SUCCESS/ERROR/HAPPY/CURIOUS).
- **Wake word offline (Vosk)**: interruptor "Ativar falando Ludo" liga o
  `org.vosk.android.SpeechService` (AudioRecord 16 kHz) com modelo pt pequeno
  e gramática restrita `["ludo","tudo","olá","oi","alô","oppa","[unk]"]`.
  Ao detectar, para a escuta, responde e abre a captura do comando.
  Se o Vosk falhar, cai para o caminho antigo com `SpeechRecognizer`.
- **Captura do comando — PROBLEMA CONHECIDO**: usa
  `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` (pt-BR) via
  `startActivityForResult`. Isso abre a **janela/aba separada do Google**
  ("Fale com o Ludo — português (Brasil)") por cima do app. Funciona, mas a
  experiência é ruim: sai da identidade visual, depende do serviço Google e
  o usuário reclamou explicitamente. Alternativas a avaliar: reconhecer o
  comando também com Vosk (modelo pt completo, sem gramática restrita),
  `SpeechRecognizer` embutido com UI própria, ou outro motor offline.
- **TTS**: `android.speech.tts.TextToSpeech` pt-BR com fallbacks de idioma
  (pt-BR → português → idioma do aparelho → inglês), fila, interrupção ao
  tocar no personagem/microfone.
- **Comandos locais offline**: saudações, horas, data, ajuda, "quem é você",
  obrigado/tchau e "pode me chamar de X" (memória do nome preferido em
  `SharedPreferences "ludo"`). Respondem sem backend e sem internet.
- **Backend opcional** (FastAPI/Python): `POST /api/v1/chat` com histórico +
  memória, CRUD de memória, `GET /health`. IA real via API pública do
  Gemini (`gemini-3.5-flash-lite`) com chave **só no servidor** (`.env`
  local, não incluído); sem chave, modo demo identificado. O app chama via
  `HttpURLConnection`, URL configurável na aba Perfil (ex.:
  `http://IP-DO-PC:8000` na mesma rede). Erro de conexão vira mensagem
  curta no balão/voz — nunca fica mudo.
- **Diagnóstico na tela**: microfone liberado/bloqueado, ouvindo sim/não,
  último erro do reconhecedor (código + significado), último texto ouvido,
  estado do TTS/volume, estado do Vosk; botão "Copiar diagnóstico" no Perfil.

## 3. Fluxo de voz passo a passo

**A. Toque-para-falar (funciona no aparelho — não quebrar):**
1. Usuário toca no microfone grande → pede `RECORD_AUDIO` se necessário.
2. Abre `RecognizerIntent` pt-BR (janela do Google) → `onActivityResult`
   recebe até 5 alternativas de texto.
3. Texto vai para o cérebro local: comando local responde na hora; resto
   vai ao backend/IA se configurado, senão aviso curto.
4. Resposta aparece no balão e é falada pelo TTS; tocar interrompe.

**B. Ativação falando "Ludo" (em teste):**
1. Usuário liga o interruptor → primeira vez copia o modelo Vosk dos
   assets para o armazenamento interno ("Preparando escuta offline…").
2. `SpeechService` Vosk escuta continuamente com gramática restrita.
3. Detectou palavra de chamada → para o Vosk, vibra, responde
   "Estou aqui, Senhor Jun! O que vamos fazer?" (nome preferido salvo).
4. Ao terminar de falar, abre o `RecognizerIntent` para o comando
   (passo A2 em diante). Comando dito junto ("Ludo, que horas são")
   é processado direto quando reconhecido.
5. Fallback se Vosk indisponível: sessões de `SpeechRecognizer` com
   gatilho amplo (qualquer fala inteligível ativa), espera ~600 ms entre
   sessões, streams de notificação/alarme silenciados, desliga após
   8 erros reais seguidos.

**C. Texto**: campo "Conversar por texto" sempre acessível; mesmo cérebro
local/backend; resposta no balão + tentativa de TTS.

## 4. Permissões e versões

- Permissões: `INTERNET`, `RECORD_AUDIO`, `VIBRATE`.
- `<queries>` para `RecognitionService` e `RECOGNIZE_SPEECH` (Android 11+).
- `usesCleartextTraffic=true` (backend local http na rede doméstica).
- `extractNativeLibs=true` (libs nativas do Vosk/JNA).
- App 0.4.0 / versionCode 15; **minSdk 26, targetSdk 35**; pacote
  `br.com.oppa`; label "Ludo"; ícone do ETzinho; APK final ~41 MB
  (modelo Vosk embutido), libs nativas arm64-v8a + armeabi-v7a.

## 5. Dependências (não incluídas — onde baixar)

| Dependência | Versão | Origem | Licença |
|---|---|---|---|
| Vosk Android | `com.alphacephei:vosk-android:0.3.75` (AAR) | Maven Central | Apache-2.0 |
| JNA | `net.java.dev.jna:jna:5.18.1` (AAR, `@aar`) | Maven Central | Apache-2.0 |
| Modelo de voz pt | `vosk-model-small-pt-0.3` | https://alphacephei.com/vosk/models/vosk-model-small-pt-0.3.zip | Apache-2.0 |

O build extrai dos AARs: `classes.jar` (dex) e `jni/{arm64-v8a,armeabi-v7a}/
libvosk.so` + `libjnidispatch.so`; o modelo vai para `assets/model-pt/` no APK.
Pesquisa de alternativas (openWakeWord, Porcupine, sherpa-onnx, whisper.cpp)
e motivos da escolha estão no `RELATORIO.md`.

Backend: Python + FastAPI (ver `backend/requirements.txt`); variáveis de
ambiente esperadas (valores NÃO incluídos): `DATABASE_URL`, `OPPA_API_TOKEN`,
`AI_BASE_URL`, `AI_API_KEY`, `AI_MODEL`, `GEMINI_API_KEY`, `GEMINI_MODEL`.

## 6. Como compilar (manual, sem Gradle)

Pré-requisitos: JDK 17, Android SDK (platform android-35, build-tools
35.0.0), os 3 itens da seção 5 numa pasta, e uma keystore própria.
O `android/build-views.sh` faz, do zero a cada build:

1. `aapt2 compile` dos recursos;
2. extrai AARs do Vosk/JNA e o modelo pt para assets;
3. `aapt2 link` (manifest + recursos + `R.java` coerentes, versão/SDKs);
4. `javac` (Java 17) de `R.java` + `MainActivity.java` contra
   `android.jar` + `classes.jar` do Vosk/JNA;
5. `d8 --release --min-api 26` (classes do app + Vosk + JNA);
6. monta o APK com dex + libs nativas, `zipalign`, `apksigner sign/verify`.

Observações: os caminhos no script (`$HOME/workspace/tools/...`) e a
keystore/senha são do ambiente original — ajuste para os seus
(no pacote, a senha foi substituída por `<SENHA_DA_SUA_KEYSTORE>`).
Não há Gradle/AndroidX de propósito: o build manual com bibliotecas
Compose gerava APK que fechava ao abrir (seção 7).

## 7. Histórico de problemas no aparelho real

1. **Crash ao abrir (0.2.x, Compose)**: APK compilado manualmente fechava
   imediatamente (flash). Causas encontradas: manifests de bibliotecas
   AndroidX não mesclados e `R.java` reutilizado de build anterior com IDs
   de recurso trocados. Solução: reescrever em Views/Java puro sem
   bibliotecas (0.3.0) — abriu. Design inicial feio (quadrado azul atrás do
   personagem); redesenhado com transparência real (0.3.1).
2. **Não respondia ao "Ludo" (0.3.1–0.3.4)**: escuta desligada por padrão
   após reinstalar; loop do `SpeechRecognizer` morria em erros comuns;
   detecção rígida. Adicionados diagnóstico visível, botão "Testar voz",
   respostas locais offline e conversa por texto.
3. **Reconhecedor entende "Ludo" como "tudo bom" / "Olá"** (evidência em
   screenshot: microfone liberado, voz pronta 15/15, código 7
   ERROR_NO_MATCH, "Ouvi: tudo bom" e depois "Ouvi: Olá"). Palavra curta
   sozinha é fraca no reconhecedor do Google. Mitigações: gatilho tolerante
   em resultados parciais, depois gatilho amplo (qualquer fala ativa).
4. **Loop de microfone (0.3.5)**: escuta automática reiniciando o
   `SpeechRecognizer` em 350–900 ms → entrava/saía do microfone apitando,
   sem comando nem resposta. Solução (0.3.6): escuta automática desligada
   por padrão; modo principal = tocar para falar. **Funcionou** — resposta
   por voz confirmada pelo usuário.
5. **Wake word sem toque (0.3.7–0.3.8)**: sessões espaçadas de 4 s perdiam
   a fala ("Ouvindo: não" na foto); sensibilidade alta melhorou, mas o
   reconhecedor continuava entendendo "Olá". Decisão: motor offline
   contínuo tipo Jarvis.
6. **Vosk (0.4.0, atual)**: wake word offline contínuo implementado e em
   teste no aparelho. **Problema atual relatado**: ao ativar/tocar, o
   comando abre a **janela separada do Google** (`RecognizerIntent`) —
   experiência ruim, fora da identidade do app. É o principal ponto a
   revisar.

## 8. Perguntas objetivas para a revisão

1. Como capturar o **comando** sem a janela do Google, mantendo pt-BR e
   baixa latência? Vale usar o próprio Vosk com modelo pt completo
   (sem gramática restrita) para o comando? Impacto em tamanho/precisão?
2. O uso do Vosk está correto? (ciclo de vida do `SpeechService`,
   `Recognizer` com gramática, cópia do modelo dos assets, parada/retomada
   em `onPause/onResume`, vazamento de AudioRecord, consumo de bateria em
   escuta contínua, comportamento com o app em segundo plano.)
3. Há risco de o Vosk e o `RecognizerIntent`/`SpeechRecognizer` disputarem
   o microfone (um não liberando antes do outro abrir)? A sequência
   parar Vosk → TTS → abrir comando está segura?
4. A gramática restrita `["ludo","tudo","olá","oi","alô","oppa","[unk]"]`
   é boa para wake word "Ludo" em pt-BR? Falsos positivos/negativos
   esperados? Melhor limiar/confiança ou palavra alternativa?
5. Erros de ciclo de vida na `MainActivity` única (2.331 linhas):
   callbacks após `onDestroy`, timers/handlers vazando, TTS não liberado,
   threads do backend/Vosk tocando UI fora da main thread?
6. O build manual (aapt2/javac/d8/zipalign/apksigner) está correto e
   reproduzível? Riscos de IDs de recurso, dex multidex, alinhamento de
   libs nativas, assinatura v2/v3?
7. Segurança/privacidade: `usesCleartextTraffic`, token do backend,
   escuta contínua só com interruptor explícito — algo a corrigir já?
8. Estrutura: vale quebrar a `MainActivity` monolítica em classes
   (voz, UI, cérebro local, rede) sem voltar ao Compose/AndroidX?
   Qual a menor refatoração segura?
9. Bateria/UX da escuta contínua: foreground service com notificação é
   necessário para wake word com app minimizado? Restrições do Android
   12–15 para microfone em segundo plano?
10. Algum bug óbvio no backend FastAPI ou no contrato app↔backend?
