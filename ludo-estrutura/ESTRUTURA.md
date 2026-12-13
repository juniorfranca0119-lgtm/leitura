# Ludo (OPPA) — Estrutura completa do projeto para leitura por IA

> **Para a IA revisora:** este documento descreve o estado real do app
> **Ludo v0.9.0** (versionCode 26), assistente pessoal Android da empresa
> **OPPA** (o assistente se chama **Ludo**; a palavra de ativação é
> **"Ludo!"**). Leia este arquivo primeiro, depois o código-fonte nesta
> mesma pasta. Ao final há perguntas objetivas de revisão (seção 10).
> Responda em português brasileiro, de forma prática, apontando arquivo e
> trecho quando sugerir correção.

## 1. Visão geral

- **Produto:** agente pessoal Android em pt-BR, com personagem oficial
  ETzinho em 3D animado, conversa por voz e texto, cérebro de IA (Gemini),
  memória do nome preferido do usuário, abertura/operação de aplicativos e
  e-mail com autonomia supervisionada.
- **Pacote:** `br.com.oppa`, nome exibido **Ludo**, minSdk 26 (Android 8),
  targetSdk 35, versão **0.9.0** (versionCode 26), visível na tela.
- **APK atual:** 46.828.775 bytes, SHA-256
  `4de5bf3c7c293c902dc30d503d0df4b45ab06e2032928f49b96bb29e7e6d936b`
  (o APK em si **não** está neste repositório; ver LEIA-ME-PUBLICO.md).
- **Stack real:** **Views/Java puro** (sem Compose, sem AndroidX), uma única
  Activity, build manual com aapt2/javac/d8/zipalign/apksigner (sem Gradle
  no caminho principal). Backend Python/FastAPI existe no projeto, mas hoje
  é **reserva opcional**: o cérebro roda direto no aparelho.
- **Princípios de desenvolvimento adotados:** baseline estável primeiro
  (app abre sempre), uma camada por vez, toque-para-falar e texto sempre
  funcionando, versão visível na tela para amarrar cada print a um build,
  diagnóstico embutido, ação nunca simulada (executar de verdade ou dizer
  que não executou), confirmação final antes de enviar/excluir/pagar,
  nenhum segredo em código/chat/pacotes.

## 2. Árvore de arquivos publicados (texto UTF-8)

```
ludo-estrutura/
├── ESTRUTURA.md                         este arquivo
├── LEIA-ME-PUBLICO.md                   o que foi omitido e por quê
├── README.md                      68 linhas   2.888 B  (fases 1/2, parcial)
├── RELATORIO.md                  872 linhas  60.346 B  histórico completo
├── android/
│   ├── tests/{IntentRouterTest,AutonomyOrchestratorTest}.java
│   ├── build-views.sh             86 linhas   3.742 B  build manual
│   └── app/src/main/
│       ├── AndroidManifest.xml    78 linhas   3.299 B
│       ├── java/br/com/oppa/
│       │   ├── MainActivity.java          4.375 linhas
│       │   ├── IntentRouter.java            378 linhas  roteador (puro)
│       │   ├── VoiceStateMachine.java       358 linhas  estados de voz
│       │   ├── AutonomyOrchestrator.java    234 linhas  limites/progresso
│       │   └── LudoAcessibilidadeService.java  403 linhas
│       ├── assets/ludo3d/
│       │   └── index.html         146 linhas   5.631 B  palco 3D
│       └── res/
│           ├── values/{themes,colors,strings}.xml
│           ├── xml/ludo_acessibilidade.xml  config do serviço
│           └── mipmap-anydpi-v26/ic_launcher{,_round}.xml
└── backend/
    ├── requirements.txt            6 linhas      92 B
    ├── Dockerfile
    └── app/
        ├── __init__.py             0 linhas       0 B
        ├── main.py               226 linhas   8.677 B
        ├── ai_provider.py        196 linhas   7.975 B
        ├── personality.py         69 linhas   3.435 B
        ├── config.py              64 linhas   2.489 B
        ├── models.py              43 linhas   1.717 B
        └── db.py                  21 linhas     567 B
```

### Arquivos binários que existem no projeto mas NÃO estão aqui

| Arquivo | Tamanho | Papel |
|---|---|---|
| `android/app/src/main/assets/ludo3d/ludo.glb` | ~6,0 MB | Modelo 3D do ETzinho (1 mesh, skin, 3 imagens, 12 animações) |
| `android/app/src/main/assets/ludo3d/model-viewer.min.js` | ~914 KB | Renderizador 3D (Google model-viewer 3.5.0, BSD-3) |
| `assets/model-pt/` (no APK) | ~36 MB | Modelo Vosk pt `vosk-model-small-pt-0.3` |
| `lib/arm64-v8a` + `lib/armeabi-v7a` (no APK) | — | `libvosk.so`, `libjnidispatch.so` |
| `res/drawable-nodpi/ludo_personagem.webp` | ~105 KB | ETzinho 2D com transparência (fallback) |
| `res/mipmap-*/ic_launcher*.png` | — | Ícones do app |
| `ludo.apk` | 46.828.775 B | APK compilado e assinado v0.9.0 |

## 3. Arquitetura

### 3.1 App Android (o produto principal)

- **`MainActivity.java`** (4.375 linhas): interface e integração.
  Views programáticas (sem XML de layout), tema escuro neon azul/ciano,
  navegação inferior fixa com 5 abas (Início, Conversar, Ferramentas,
  Wallet, Perfil). Sem bibliotecas de UI.
- **`IntentRouter.java`** (378 linhas, puro/testável): roteador de
  intenções (seção 3.5). Testes: `android/tests/IntentRouterTest.java`
  (63 casos pt-BR, javac + main).
- **`VoiceStateMachine.java`** (358 linhas): estados de voz
  IDLE/WAKE_VOSK/CAPTURING/PROCESSING/SPEAKING/RECOVERING, microfone
  exclusivo Vosk × SpeechRecognizer, cooldown pós-erro sem descartar
  toque, timeouts de captura/processamento/fala, barge-in, conversa
  contínua opcional, animação 3D por estado, diagnóstico do estado.
- **`AutonomyOrchestrator.java`** (234 linhas, puro/testável): limite de
  8 passos, parada sem progresso (fingerprint da árvore), parada do
  usuário, rótulos sensíveis proibidos, evidência de e-mail enviado.
  Testes: `android/tests/AutonomyOrchestratorTest.java` (20 casos).
- **`LudoAcessibilidadeService.java`** (403 linhas): serviço de
  acessibilidade para autonomia (seção 3.6), com `fingerprintTela()`,
  `motivoTelaSensivel()`, `evidenciaEmailEnviado()` e último estado/erro.
- **`assets/ludo3d/index.html`**: palco 3D em WebView offline (seção 3.2).

### 3.2 Personagem 3D

- WebView local **offline** com **model-viewer 3.5.0** embutido + `ludo.glb`
  nos assets. Como o Chromium bloqueia módulo ES servido de `file://`
  (CORS/origem opaca), os arquivos são servidos por uma **origem HTTPS
  virtual interceptada no app** (`https://ludo.local/ludo3d/`, via
  `shouldInterceptRequest`), tudo offline e na mesma origem.
- A imagem 2D oficial é **fallback automático**: qualquer falha (erro do
  modelo, timeout de 30 s, console JS) mantém o 2D e registra o motivo no
  diagnóstico. O 2D só some após `load` + primeira animação com quadros
  renderizados (confirmação via `requestAnimationFrame` e ponte JS→Java
  `window.Ludo3D`).
- O GLB tem a frente voltada para +X; a câmera inicial é
  `camera-orbit="90deg 82deg auto"`, `field-of-view=32deg`, para o Ludo
  ficar **de frente**, centralizado sobre o pedestal holográfico.
  Arrastar gira; ao soltar (1,2 s) ou mudar de estado, volta à frente.
- **12 animações no GLB:** `Idle, Wave, Talk, Listen, Think, Nod,
  ShakeHead, Happy, Surprised, Bow, Walk, Jump`.
  - Por estado real (contínuas): Idle aguardando, Listen ouvindo,
    Think pensando, Walk executando, Talk falando, Happy feliz/sucesso,
    Surprised curioso, ShakeHead erro.
  - Gestos únicos com prioridade temporária sobre o estado (tocam 1 vez e
    voltam): Wave ao abrir/tocar, Bow após o Wave e em saudações,
    Jump ao concluir tarefa com sucesso, e comandos diretos de voz/texto
    ("acena", "pula", "anda", "faz reverência", "comemora", "concorda",
    "nega", "surpreso", "pensa").
  - Toque curto no personagem = interagir (acena + fala curta; se estiver
    falando, interrompe). Arrastar = girar a câmera.

### 3.3 Voz: ativação, captura e fala (três estágios separados)

1. **Ativação "Ludo!" (wake word):** **Vosk offline contínuo** em
   português (`vosk-android 0.3.75` + JNA 5.18.1, Apache-2.0; modelo
   `vosk-model-small-pt-0.3`), com gramática restrita
   `["ludo","tudo","olá","oi","alô","oppa","[unk]"]`. Sem sessões do
   reconhecedor do sistema, sem apitos em loop, sem internet. Interruptor
   "Ativar falando Ludo" no Perfil, **desligado por padrão**; só escuta com
   o app aberto e o interruptor ligado (sem escuta oculta/em segundo plano
   irrestrita). Se o Vosk falhar, volta à escuta antiga e o diagnóstico
   mostra o estado.
2. **Captura do comando:** `SpeechRecognizer` **interno** à Activity, em
   sessão única (toque no microfone ou logo após a ativação), com resultados
   parciais visíveis. Erro/silêncio encerram a sessão sem loop de reinício.
   A janela externa do Google (`RecognizerIntent`) existe **só** como
   alternativa explícita no botão "Voz do celular" (Perfil > Diagnóstico).
3. **Fala:** TTS pt-BR nativo com fallback de idioma, fila, interrupção ao
   tocar no Ludo/microfone e retorno à escuta no modo contínuo. Sem motor
   de voz, a resposta fica no balão.

### 3.4 Cérebro (IA) e memória

- **Gemini direto no aparelho**, sem depender de computador/backend ligado:
  modelo `gemini-3.5-flash-lite` via HTTPS
  (`generativelanguage.googleapis.com`, header `x-goog-api-key`).
- A chave é colada pelo usuário no campo **"Chave do Gemini"** da aba
  Perfil e fica **só no aparelho** (SharedPreferences) — nunca no código,
  no APK, nos logs, no diagnóstico ou no chat. Botão "Testar cérebro".
- Prompt de personalidade: Ludo, desenvolvido pela OPPA, pt-BR, direto,
  construtor; **nunca simular ação** nem dizer que fez o que não fez.
- **Memória:** nome preferido ("pode me chamar de Senhor Jun") salvo no
  aparelho, usado em saudações/respostas e editável no Perfil; histórico
  curto da conversa na sessão entra no contexto.

### 3.5 Roteador de intenções (ação nunca vira conversa)

Antes do Gemini, o `IntentRouter` classifica o pedido (normalização de
acentos/caixa/pontuação; decisão registrada no diagnóstico):

- **Comandos locais offline:** horas, data, ajuda, saudações, gestos,
  nome preferido — resposta instantânea sem rede.
- **Ações:** abrir aplicativo (por nome, entre os instalados), pesquisar na
  web, abrir site, buscar no Gmail, mandar e-mail, operar aplicativo.
  Pedido de ação **nunca** cai no modelo para "simular"; faltando campo
  (destinatário/assunto/mensagem), o app pergunta um por vez.
- **Conversa livre:** vai ao Gemini e a resposta é falada + balão.
- Pergunta de explicação ("como mando um e-mail?", "como você pula?")
  segue conversa normal. "Parar/cancelar" só para com intenção clara
  ("parar tarefa"); "quero cancelar o plano" não para nada. E-mail só
  com verbo de ação ou fluxo pendente; fluxo pendente (coleta de
  e-mail/confirmação) tem prioridade e cancelamento próprio. Gestos
  diretos e Wallet (demonstração) também são rotas próprias.

### 3.6 Autonomia (operar aplicativos e e-mail)

- `LudoAcessibilidadeService`: lê a árvore da tela atual (textos,
  descrições, clicáveis, editáveis), clica por texto/descrição, digita em
  campos, rola e volta. Config em `res/xml/ludo_acessibilidade.xml`
  (`canRetrieveWindowContent`, `canPerformGestures`).
- Ativação **manual e guiada** pelo usuário em Configurações >
  Acessibilidade > "Ludo — autonomia" (botão na aba Ferramentas abre o
  caminho; status ligado/desligado visível; botão "Parar tarefa"; registro
  de passos na tela).
- **E-mail autônomo:** "manda um e-mail para X assunto Y mensagem Z" →
  resumo e confirmação inicial → abre o Gmail, toca Escrever, preenche
  destinatário/assunto/mensagem → **confirmação final** → só então toca
  Enviar. Sem autonomia ligada: explica como ligar e deixa o rascunho
  preenchido no Gmail.
- **Operar aplicativo:** tarefas guiadas (ex.: "abre o YouTube e pesquisa
  música relaxante") e tarefas livres com o Gemini decidindo **um passo
  por vez** a partir de resumo mascarado da tela, máximo de 8 passos.
- **Segurança:** confirmação obrigatória antes de enviar/pagar/comprar/
  excluir/alterar conta; o `AutonomyOrchestrator` limita o agente a 8
  passos e para imediatamente se repetir a mesma ação com a tela igual
  (fingerprint da árvore) ou após 2 ações sem mudança de tela, se o
  usuário mandar parar, ou diante de tela/campo de senha, PIN, código,
  pagamento, cobrança ou autenticação — nunca lê nem digita nesses
  campos (mascarados e recusados em leitura/clique/digitação);
  notificação da tarefa com toque para parar; comando "parar tarefa".
- **Prova de envio:** e-mail só é marcado enviado com evidência real na
  tela (aviso de enviado visível, ou escrita fechou e a caixa de entrada
  voltou); sem evidência, o app avisa para conferir no Gmail/Enviados
  antes de reenviar.

### 3.7 OPPA Wallet (demonstração)

Aba própria "OPPA Wallet — em breve", saldo simulado marcado
**DEMONSTRAÇÃO — sem dinheiro real**. Pix/Transferir apenas explicam que
transferência bancária real exige instituição licenciada/API Pix e
confirmação em cada operação. Nenhum dado bancário é coletado e nenhuma
transferência é fingida.

### 3.8 Backend (reserva opcional)

FastAPI + Pydantic + SQLAlchemy (`backend/`): `POST /api/v1/chat` com
histórico/memória, conversas, memória CRUD, `GET /health`, camada
`AIProvider` independente de provedor (Gemini nativo ou OpenAI-compatível),
SQLite local por padrão / PostgreSQL via `DATABASE_URL`. Chaves só em
`.env` do servidor (não publicado). Hoje o app não depende dele.

## 4. Layout atual (v0.9.0; Home limpa desde a v0.8.4)

- **Início (Home limpa):** topo OPPA + engrenagem (abre Perfil), balão de
  fala, Ludo 3D no pedestal holográfico, estado/onda sonora, uma linha de
  status discreta (ouvindo/aguardando + versão), microfone grande, campo
  de texto discreto, navegação inferior. Só isso.
- **Conversar:** histórico da sessão.
- **Ferramentas:** atalhos (Navegar na Web, Abrir Aplicativos, E-mails,
  OPPA Wallet), aplicativos comuns detectados, abrir app pelo nome,
  pesquisar na web, e-mail (abrir Gmail, buscar, rascunho) e seção
  Autonomia (status, ativar acessibilidade, parar tarefa, exemplos).
- **Wallet:** demonstração (seção 3.7).
- **Perfil:** nome preferido, campo "Chave do Gemini" + "Testar cérebro",
  interruptores "Ativar falando Ludo" e conversa contínua, e seção
  Diagnóstico completa (microfone, ouvindo, último erro em linguagem
  simples, último ouvido, voz/volume, estado do 3D, Testar voz, Ouvir
  agora, Voz do celular, Configurações do app, Copiar diagnóstico).
  O diagnóstico mostra último estado e último erro por subsistema
  (Vosk, SpeechRecognizer, TTS, Gemini, Acessibilidade, WebView 3D),
  mais máquina de voz, última decisão do roteador e orquestrador.

## 5. Fluxos passo a passo

### 5.1 Toque-para-falar (baseline que sempre funciona)
1. Usuário toca no microfone grande → permissão pedida se necessário.
2. Sessão única de `SpeechRecognizer` interno pt-BR, parciais na tela.
3. Texto final → roteador de intenções (seção 3.5).
4. Resposta falada (TTS) + balão + animação Talk; gesto se aplicável.

### 5.2 Ativação falando "Ludo!"
1. Interruptor ligado no Perfil → Vosk escuta offline continuamente.
2. Detectou palavra de chamada → para a escuta, responde "Estou aqui,
   Senhor Jun! O que vamos fazer?" (nome preferido salvo) e abre a
   captura interna para o comando seguinte. Comando dito junto
   ("Ludo, que horas são") é processado direto.
3. Após responder, retoma a escuta de ativação.

### 5.3 Mandar e-mail (autonomia)
1. Roteador reconhece pedido de e-mail (qualquer fraseado) antes do Gemini.
2. Coleta destinatário/assunto/mensagem um por vez, se faltarem
   (aceita "nome arroba exemplo ponto com", "sem assunto", "cancelar").
3. Resumo + confirmação inicial do usuário.
4. Autonomia ligada: abre Gmail, preenche tudo, pede confirmação final,
   só então envia. Desligada: oferece ativar ou abrir rascunho preenchido.
5. Sucesso só é contado com evidência real de envio na tela (aviso de
   enviado ou escrita fechada + inbox) — nunca por afirmação do modelo;
   sem evidência, avisa para conferir na tela/caixa de Enviados.

### 5.4 Conversa livre (cérebro)
1. Pedido não é comando local nem ação → Gemini com personalidade,
   nome preferido e histórico curto.
2. Resposta falada + balão. Sem chave: pede para colar no Perfil.
   Erro de rede/chave/limite: mensagem simples, sem expor a chave.

## 6. Permissões e manifesto

- `INTERNET` (Gemini, web), `RECORD_AUDIO` (voz/Vosk), `VIBRATE`
  (feedback), `POST_NOTIFICATIONS` (tarefa autônoma).
- Serviço de acessibilidade declarado com
  `BIND_ACCESSIBILITY_SERVICE`, ativado manualmente pelo usuário.
- `<queries>` para reconhecimento de voz, navegador, e-mail, busca web e
  pacotes comuns (WhatsApp, YouTube, Gmail, Chrome, Instagram, Facebook,
  Telegram, Spotify, Maps, Fotos, Play Store) — detecção do que está
  instalado para os atalhos.
- `hardwareAccelerated=true` (WebGL do 3D), `extractNativeLibs=true`
  (Vosk/JNA), `usesCleartextTraffic=true` (backend local de
  desenvolvimento; revisar antes de produção).

## 7. Dependências e onde baixar

| Dependência | Versão | Licença | Origem |
|---|---|---|---|
| Vosk Android | 0.3.75 (AAR) | Apache-2.0 | Maven Central `com.alphacephei:vosk-android` |
| JNA | 5.18.1 (AAR) | Apache-2.0 | Maven Central `net.java.dev.jna:jna` |
| Modelo Vosk pt | `vosk-model-small-pt-0.3` | Apache-2.0 | alphacephei.com/vosk/models |
| model-viewer | 3.5.0 | BSD-3 | Google (npm `@google/model-viewer`) |
| Gemini API | `gemini-3.5-flash-lite` | serviço | generativelanguage.googleapis.com |
| Backend | FastAPI/Uvicorn/Pydantic/SQLAlchemy/httpx/psycopg | — | `backend/requirements.txt` |

Alternativas avaliadas para wake word e descartadas: openWakeWord (exige
treinar modelo "Ludo"; pré-treinados CC BY-NC-SA), Picovoice Porcupine
(exige AccessKey/conta), sherpa-onnx KWS (modelos en/zh, licença do modelo
incerta), whisper.cpp (transcrição completa, pesado para ativação).

## 8. Como compilar manualmente (sem Gradle)

Pré-requisitos: JDK 17, Android SDK 35 (build-tools 35.0.0), AARs do Vosk
e JNA, modelo Vosk pt, `ludo.glb`, `model-viewer.min.js`, imagens do
personagem/ícones e uma keystore própria. Script: `android/build-views.sh`
(a senha da keystore está como `<SENHA_DA_SUA_KEYSTORE>` nesta cópia).

Resumo do script: `aapt2 compile` dos recursos → extrai AARs/modelo →
`aapt2 link` (manifest + recursos + `R.java` coerentes, do zero) →
`javac` (R.java + MainActivity + IntentRouter + VoiceStateMachine +
AutonomyOrchestrator + serviço, contra `android.jar` + jars do
Vosk/JNA) → `d8` → empacota dex + libs nativas (arm64/armeabi) →
`zipalign` → `apksigner` (v2/v3) → verificações (`apksigner verify`,
`aapt dump badging`, SHA-256).

## 9. Histórico de problemas resolvidos e pendências

### Resolvidos (validados no aparelho, salvo indicação)
- App Compose fechava ao abrir (bibliotecas/manifest/IDs de recurso no
  build manual) → reescrito em Views/Java puro sem bibliotecas de UI.
- Design inicial feio/quadrado azul → transparência real, pedestal
  holográfico, layout da referência; Home depois limpa (v0.8.4).
- "Ludo" entendido como "tudo bom"/"Olá" e sessões com intervalos/apitos
  → wake word offline contínuo com Vosk.
- Janela separada do Google em todo comando → captura interna em sessão
  única (PR #1 deste repositório, mesclado após teste no aparelho);
  Google só como alternativa explícita.
- Cérebro simulando envio de e-mail → roteador de intenções antes do
  modelo + prompt anti-simulação.
- Roteador/máquina de voz embutidos na Activity → classes próprias
  testáveis (v0.9.0, código de outra IA melhorado e integrado, sem
  duplicação); autonomia sem verificação de progresso → orquestrador
  com limite de passos, fingerprint e evidência de envio.
- 3D não carregava (`file://` + módulo ES bloqueado por CORS) → origem
  HTTPS virtual interceptada no app; modelo de lado → câmera a 90°.

### Pendências conhecidas
1. **Teste completo da autonomia/e-mail no aparelho** (v0.7.1+): instalar,
   ligar "Ludo — autonomia", mandar e-mail e confirmar que o Gmail abre
   preenchido e só envia após a confirmação final.
2. **Play Protect** bloqueia a instalação por fora da Play Store por causa
   da permissão de acessibilidade (caminho manual: "Instalar mesmo assim"
   ou pausar a verificação, instalar e religar; "Permitir configurações
   restritas" para ativar a acessibilidade).
3. **OPPA Wallet real:** exige instituição licenciada/API Pix; hoje é só
   demonstração identificada.
4. Gestão completa de e-mail via Gmail OAuth (hoje: abrir/buscar/rascunho
   + autonomia pela interface do Gmail).
5. Ativação "Ludo!" com app fechado (foreground service) — não prometida;
   hoje só com app aberto e interruptor ligado.
6. `usesCleartextTraffic=true` e chave Gemini no aparelho são adequados
   para desenvolvimento; produção pede backend com autenticação própria
   (nunca embutir segredo permanente no APK).

## 10. Perguntas objetivas para a IA revisora

1. O roteador de intenções cobre bem os fraseados de ação em pt-BR sem
   capturar conversa comum? Que casos escapam para o Gemini?
2. A sessão única de `SpeechRecognizer` interno está correta em ciclo de
   vida (permissão, erro, silêncio, pausa/retomada, disputa com o Vosk
   pelo microfone)? Há risco de loop de apitos/reinício?
3. O uso do Vosk (gramática restrita, pausa durante comando/TTS) está
   correto e econômico em bateria? Como reduzir falso aceite?
4. A ponte WebView/model-viewer (origem virtual, fallback 2D, timeout,
   console no diagnóstico) é robusta? Vale migrar para Filament/gltfio?
5. O serviço de acessibilidade lê e age com segurança (máscara de senhas,
   confirmações, parada, limite de passos)? Que telas/fluxos quebram?
6. O fluxo de e-mail autônomo é confiável nas variações da interface do
   Gmail? Como provar o envio sem depender de afirmação do modelo?
7. A chave Gemini só no aparelho e o backend reserva estão bem desenhados
   para a próxima etapa (autenticação app↔backend sem segredo no APK)?
8. O build manual (aapt2/javac/d8) é reproduzível por terceiros com as
   dependências listadas? O que falta documentar?
9. A extração de IntentRouter/VoiceStateMachine/AutonomyOrchestrator
   (v0.9.0) ficou limpa? Que próxima refatoração mínima você faria no
   `MainActivity.java` de 4.375 linhas sem quebrar a baseline?
10. Para a Wallet sair da demonstração, qual o caminho regulatório/técnico
    mínimo no Brasil (Pix via instituição licenciada) sem coletar dados
    bancários no app?
