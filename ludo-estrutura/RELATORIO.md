# OPPA — Agente Pessoal de IA · Relatório da Fase 1 (MVP)

**Data:** 12/12/2026 · **Autorização:** Senhor Jun · **Situação final: APTO COM RESSALVAS**

Ressalvas centrais: **nenhum APK foi gerado** (ambiente sem JDK/Android SDK,
evidência abaixo) e **nenhuma IA real foi chamada** (sem chave; modo demo
local identificado; endpoints informados bloqueados por cookie de preview,
ver seção 8). O **personagem oficial foi incorporado** em 12/12/2026
(seção 8). Nada simulado é apresentado como real.

## 1. Arquitetura implementada

- **Android** — Kotlin + Jetpack Compose, tema escuro holográfico azul/ciano
  neon. Telas Início, Conversar e Configurações ligadas ao backend
  configurável; resposta por voz com TextToSpeech nativo pt-BR; botão de
  microfone com estado (reconhecimento e palavra-chave são Fase 2).
- **Backend** — Python + FastAPI: `GET /health`, `POST /api/v1/chat`,
  `GET /api/v1/conversations`, `GET /api/v1/conversations/{id}/messages`,
  `GET/POST /api/v1/memory`, `DELETE /api/v1/memory/{id}`. Validação
  Pydantic, limite de mensagem, logs sem segredos nem conteúdo.
- **AIProvider** independente de fornecedor: com `AI_API_KEY`, chama API
  compatível com OpenAI (`AI_BASE_URL`/`AI_MODEL` por ambiente, modelo
  econômico por padrão); sem chave, `DemoProvider` local com resposta
  prefixada “[modo demo local — sem IA real configurada]”.
- **Banco** — SQLAlchemy; SQLite local por padrão (custo zero no MVP),
  PostgreSQL via `DATABASE_URL` (docker-compose incluído). Tabelas:
  conversas, mensagens, memórias.
- **Memória básica persistente** — CRUD pela API e comando “lembre que …”
  no chat; memórias entram no contexto. Sem senhas/tokens na memória.
- **Autenticação** — token opcional `OPPA_API_TOKEN` via cabeçalho
  `X-API-Key` (comparação em tempo constante); sem token, modo dev local
  documentado.
- **Personagem** — ETzinho **oficial** (avatar do assistente, confirmado
  pelo proprietário: "a imagem é você"): WebP 1600×1600 em
  `assets/character/oppa-oficial.webp` e no app em
  `res/drawable-nodpi/oppa_oficial.webp`, exibido nas telas Início e
  Conversar com anel holográfico, pulso/escala e flutuação para os 9
  estados (IDLE, LISTENING, THINKING, SPEAKING, EXECUTING, SUCCESS, ERROR,
  HAPPY, CURIOUS). O desenho vetorial anterior fica só como fallback
  documentado.

## 2. Estrutura entregue

`android/` (projeto Gradle Compose), `backend/` (FastAPI + Dockerfile),
`browser-worker/` (só esqueleto documentado da Fase 4), `database/`,
`assets/character/`, `tests/`, `docs/` (arquitetura, instalação, API,
segurança), `docker-compose.yml`, `.env.example`, `README.md` e este
relatório único.

## 3. Funcionalidades testadas (evidências reais)

Backend, neste ambiente (Python 3.12.3, venv isolado):

- `pytest tests -q` → **10 passed, exit 0** (6 originais + 4 do provedor
  de IA com mock HTTP). Cobertura: `/health` e modo
  demo identificado; autenticação 401 sem/com token errado; chat demo +
  histórico ordenado + lista de conversas; validação 422 (vazio, ausente,
  acima do limite) e 404; memória CRUD com upsert e exclusão; “lembre que”
  gravando memória; provedor de IA com mock HTTP: sucesso
  OpenAI-compatível, redirect 302 de cookie-check virando erro seguro sem
  vazar corpo, HTML/erro HTTP idem, e modo `agent/run` desligado por
  padrão e ligado só pela flag.
- Smoke real com `uvicorn` + `curl`: `/health` respondeu
  `ai_mode: demo-local`; chat respondeu em modo demo e gravou a memória
  “meu nome é Jun”; `/api/v1/memory` e `/api/v1/conversations` devolveram
  os registros persistidos em SQLite.
- XML/SVG validados por parser: manifesto Android, tema e fallback.
- Imagem oficial verificada: WebP 1600×1600, RGB, 252.112 bytes, SHA-256
  `f6c4f5922432236c7b6eeae15e391fc83090345843bdb4bfb71744fde01ed6ba`,
  idêntica nas duas cópias (assets e Android).

Android: **não compilado neste ambiente.** Evidência dos comandos:
`java: command not found`; sem `gradle`, `adb` ou `sdkmanager`;
`/usr/lib/android-sdk` e `~/Android` inexistentes. Portanto **não há APK**
nesta entrega e nenhum foi inventado. O projeto está completo e coerente
para abrir no Android Studio (Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21,
Compose BOM 2024.12.01, compileSdk 35, minSdk 26); a primeira sincronização
baixa dependências e gera o wrapper jar. Compilação e comportamento no
aparelho ainda precisam ser validados lá.

## 4. Pendentes e limitações conhecidas

1. **Animação do personagem** — imagem oficial incorporada; falta a
   separação de camadas (Rive/Live2D, piscadas, expressões, sincronização
   labial). O arquivo recebido é RGB sem canal alfa; versão com fundo
   transparente facilita.
2. **IA real** — endpoints informados registrados, mas bloqueados por
   cookie de preview (seção 8). Sem URL pública ou chave, só modo demo.
   Chave deve vir por formulário seguro, só no backend (`.env`).
3. **APK** — gerar no Android Studio conforme `docs/installation.md`;
   validar TTS pt-BR e rede no aparelho/emulador.
4. Reconhecimento de voz e palavra-chave “OPPA!” (Fase 2), com os limites
   do Android (serviço em primeiro plano, permissão, bateria) — sem
   promessa de escuta permanente irrestrita.
5. Migrações versionadas (Alembic) quando houver dados reais; hoje
   `create_all` na inicialização.
6. HTTPS e remoção de `usesCleartextTraffic` antes de qualquer uso fora
   da rede local; token do backend definido fora de dev.
7. Telas Navegador, Tarefas, Ferramentas, Projetos, Arquivos, Histórico e
   Personagem entram nas fases correspondentes; na Fase 1 existem Início,
   Conversar e Configurações.

## 5. Custos estimados

Nada foi contratado e nada foi gasto. Backend local + SQLite: **R$ 0**.
IA por API: custo por uso do fornecedor escolhido, com modelo econômico
por padrão e limites configuráveis (`MAX_MESSAGE_CHARS`,
`CONTEXT_MESSAGES`); verificar preços atuais antes de contratar. Hospedar
o backend fora de casa (fases futuras) é o primeiro custo fixo potencial —
avaliar planos gratuitos/econômicos na época, sem assumir gratuidade
permanente.

## 6. Instalação (resumo)

Backend: `cd backend && python3 -m venv .venv && source .venv/bin/activate
&& pip install -r requirements.txt && uvicorn app.main:app --host 0.0.0.0
--port 8000`. Testes: `python -m pytest tests -q` na raiz. Android: abrir
`android/` no Android Studio, backend rodando, emulador usa
`http://10.0.2.2:8000` por padrão; APK em Build → Build APK(s).
Detalhes em `docs/installation.md`.

## 7. Próximos passos — Fase 2 (experiência de voz)

Reconhecimento de fala pt-BR, conversação contínua com interrupção,
palavra-chave “OPPA!” respeitando permissões/bateria, estados visuais
completos e sincronização labial inicial — após validar a Fase 1 no
aparelho com a imagem oficial e a chave de IA configurada.

## 8. Atualização de 12/12/2026 — personagem oficial e endpoints de IA

**Personagem.** O proprietário confirmou: "A imagem é você" — o ETzinho
oficial é o avatar atual do assistente. A imagem foi copiada para
`assets/character/oppa-oficial.webp` e para o Android
(`res/drawable-nodpi/oppa_oficial.webp`), WebP 1600×1600, RGB, 252.112
bytes, SHA-256
`f6c4f5922432236c7b6eeae15e391fc83090345843bdb4bfb71744fde01ed6ba`
(idêntico nas duas cópias e ao arquivo de origem). As telas Início e
Conversar exibem a imagem oficial recortada em círculo, com anel
holográfico, pulso/escala e flutuação por estado; o placeholder vetorial
ficou apenas como fallback documentado. Identidade preservada; próxima
etapa é a separação de camadas/Rive.

**Endpoints de IA informados pelo proprietário:**

- `https://ais-dev-dxnvwpk2pvq5i5qj63dwmn-592149106159.us-west1.run.app/v1`
- `https://ais-dev-dxnvwpk2pvq5i5qj63dwmn-592149106159.us-west1.run.app/api/v1/agent/run`
- `https://ais-dev-dxnvwpk2pvq5i5qj63dwmn-592149106159.us-west1.run.app/api/v1/openapi.json`

**Bloqueio comprovado:** GET no `openapi.json` e em `/v1/models` retorna
302 para `/__cookie_check.html` — é o preview do AI Studio protegido por
cookie/sessão do navegador. Hoje esses endereços **não são acessíveis
servidor-a-servidor sem autenticação**. Não foi tentado contornar a
proteção nem capturar cookies, e a integração real **não** está
funcionando.

**O que foi configurado:** `AI_BASE_URL` apontando para `.../v1` no
`.env.example` (documentado); `AI_AGENT_RUN_URL` com a flag
`AI_AGENT_RUN_ENABLED=false` (desligada até o contrato ser confirmado);
backend sem seguir redirects, convertendo 302/HTML/erro do provedor em
erro seguro de "provedor inacessível servidor-a-servidor", sem vazar
corpo da resposta; 4 testes novos com mock HTTP (sucesso, cookie-check,
HTML/erro, flag do agent/run). Suíte completa: **10 passed, exit 0**.

**Próximo passo do proprietário (um dos dois):** publicar/fazer deploy do
app do AI Studio com URL pública acessível servidor-a-servidor, **ou**
fornecer a chave de API do provedor por formulário seguro, para
configuração só no backend. Depois disso, confirmar o contrato do
`agent/run` antes de ligar a flag.

## 9. Chave de API conectada (12/12/2026)

A chave foi salva pelo formulário seguro no cofre (conector `custom.oppa-ai`, Bearer), sem passar pelo chat nem pelo código. Teste real com a credencial aplicada: `GET /v1/models`, `GET /api/v1/openapi.json`, `POST /api/v1/agent/run` e `POST /v1/chat/completions` — **todos redirecionam para a checagem de cookie do preview do AI Studio**. Ou seja: a chave está guardada e pronta, mas o endereço de preview continua inacessível servidor-a-servidor. Para a IA responder de verdade falta publicar/fazer deploy desse app com URL pública (sem a barreira de cookie) ou usar a API pública do provedor com essa chave. Nenhuma tentativa de contornar autenticação foi feita.

## 10. Fase 2 — experiência de voz (12/12/2026, autorização do Senhor Jun)

**Situação: APTO COM RESSALVAS, aguardando validação do Senhor Jun. Fase 3
não iniciada.** Ressalvas: sem APK compilado neste ambiente (evidência
abaixo), IA real ainda bloqueada pelo cookie-check do preview (seções 8/9)
e animações faciais completas dependentes de camadas/Rive. Nada simulado é
apresentado como real; funcionalidades da Fase 1 preservadas.

### 10.1 Implementado

**Voz no Android (código real, validação no aparelho pendente):**

- Reconhecimento de voz pt-BR com `SpeechRecognizer` nativo, resultados
  parciais exibidos na tela e amplitude real do microfone (`onRmsChanged`)
  alimentando anel/indicador. `<queries>` de `RecognitionService` no
  manifesto (Android 11+).
- Permissão `RECORD_AUDIO` solicitada em tempo de execução, com tratamento
  de negação (estado ERROR + orientação, conversa por texto continua).
- Respostas faladas com TextToSpeech pt-BR e callbacks reais
  (`UtteranceProgressListener.onStart/onDone/onError`).
- Conversação contínua (toggle, ligado por padrão): ao terminar de falar,
  volta a ouvir automaticamente.
- Interrupção da fala: botão de microfone vira pausa durante a fala e
  tocar no personagem interrompe.
- Palavra de ativação "OPPA!": escuta **somente com o app em primeiro
  plano** e toggle explícito (desligado por padrão, persistido); detecção
  nos resultados parciais/finais, com ou sem comando na mesma frase
  ("OPPA, abra…" executa; só "OPPA!" responde "Estou aqui! O que vamos
  fazer?" e ouve o comando). **Não há escuta oculta nem promessa de
  escuta permanente em segundo plano** — limites do Android (permissão,
  bateria, background). Caminho futuro documentado: foreground service
  com notificação visível e consentimento, a autorizar em fase própria.

**Personagem e estados:** imagem oficial preservada, sem
descaracterização. Os 9 estados (IDLE, LISTENING, THINKING, SPEAKING,
EXECUTING, SUCCESS, ERROR, HAPPY, CURIOUS) estão ligados ao fluxo real de
voz/chat (intenção do backend escolhe EXECUTING/CURIOUS/HAPPY), cada um
com cor/velocidade de anel, flutuação, escala, brilho reativo à amplitude,
piscada simulada (véu superior breve), indicador de expressão e indicador
de boca sincronizado ao início/fim da fala com amplitude simulada —
**preparação de lip-sync**, não lip-sync facial sobre imagem estática.
Separação de camadas/Rive segue como etapa artística pendente.

**Backend — personalidade e intenção:** novo `backend/app/personality.py`
com prompt de sistema do OPPA (construtor, primeiros princípios, direto,
pt-BR, ações sensíveis só com autorização, memórias autorizadas no
contexto) e classificação determinística comando/pergunta/conversa, sem
custo de API. `POST /api/v1/chat` passa a devolver `intent` e
`suggested_state`. Tratamento de erro/indisponibilidade do provedor da
Fase 1 preservado (redirect/HTML/erro → 502 seguro, sem vazar corpo).
Versões: backend e app `0.2.0` (versionCode 2).

**IA real:** continua bloqueada — a chave está no cofre e foi testada em
12/12/2026, mas os endpoints de preview redirecionam para a checagem de
cookie e não são acessíveis servidor-a-servidor (seções 8/9). Nenhuma
tentativa de contornar autenticação; chave nunca no aplicativo; modo demo
segue identificado como demo. Destrava com URL pública do app publicado
ou API pública do provedor configurada só no backend.

### 10.2 Testes e resultados

- Suíte completa do backend (Fase 1 preservada + 5 novos de
  personalidade/intenção): `pytest tests -q` → **15 passed, exit 0**
  (Python 3.12.3, venv isolado). Novos: classificação de comando,
  pergunta e conversa; prompt e estados sugeridos; chat devolvendo
  `intent`/`suggested_state` em modo demo identificado.
- Manifesto Android validado por parser XML.
- **APK: não gerado.** Evidência repetida nesta fase: `java: command not
  found`; sem `gradle`, `adb`, `sdkmanager` ou `kotlinc`;
  `/usr/lib/android-sdk`, `~/Android` e `/opt/android-sdk` inexistentes.
  O código Kotlin foi escrito contra as APIs nativas
  (`SpeechRecognizer`, `TextToSpeech`), mas **compilação e comportamento
  de voz no aparelho ainda precisam ser validados no Android Studio** —
  não afirmamos APK nem voz funcionando no aparelho sem essa comprovação.

### 10.3 Arquivos modificados/criados na Fase 2

- `android/app/src/main/java/br/com/oppa/MainActivity.kt` (voz, ativação,
  estados, animações, toggles)
- `android/app/src/main/AndroidManifest.xml` (`<queries>` de voz)
- `android/app/build.gradle.kts` (versionCode 2, versionName 0.2.0)
- `backend/app/personality.py` (novo), `backend/app/main.py` e
  `backend/app/ai_provider.py` (prompt/intenção)
- `tests/test_personality.py` (novo; testes da Fase 1 intactos)
- `README.md`, `assets/character/README.md`, este `RELATORIO.md`

### 10.4 Instalação e validação

1. Backend: como na seção 6 (`uvicorn app.main:app --host 0.0.0.0 --port
   8000`); testes com `python -m pytest tests -q` na raiz.
2. Android: abrir `android/` no Android Studio, aguardar a sincronização
   do Gradle, rodar em aparelho/emulador (Build → Build APK(s) para o
   APK). Backend acessível: emulador `http://10.0.2.2:8000`; celular na
   mesma rede, IP do computador, ajustável em Configurações.
3. Validar no aparelho, nesta ordem: permissão de microfone (aceitar e
   negar), toque no microfone e fale um comando, resposta falada,
   interrupção tocando no personagem, conversa contínua, toggle "Escuta
   OPPA!" dizendo "OPPA!" e "OPPA, como você está?", estados visuais.
4. IA real: só após URL pública/chave no backend (seções 8/9); até lá as
   respostas vêm prefixadas como modo demo local.

### 10.5 Pendências

1. Compilar e validar voz/APK no Android Studio e no aparelho.
2. IA real: publicar o app do AI Studio com URL pública ou configurar a
   API pública do provedor no backend; confirmar contrato do `agent/run`
   antes de ligar a flag.
3. Camadas/Rive do personagem para piscadas, expressões e lip-sync reais
   (versão com fundo transparente facilita).
4. Escuta em segundo plano somente via foreground service autorizado, se
   o Senhor Jun decidir — não implementada.
5. HTTPS/remover `usesCleartextTraffic` fora da rede local; token do
   backend fora de dev; migrações versionadas quando houver dados reais.

## Estabilização Fase 2 (12/12/2026) — curto e direto

- **Nome:** o assistente é o **Ludo**; OPPA é a empresa. Ativação: “Ludo!” (aceita “Opa” como variação de reconhecimento). Balão: “Olá! Eu sou o Ludo! Como posso ajudar você hoje?” Botão: “Diga: Ludo!”.
- **Tela inicial** conforme referência oficial (`assets/reference/interface-referencia.png`): topo OPPA + “Ludo — Seu Assistente Pessoal Inteligente” + engrenagem, ETzinho grande sobre pedestal holográfico, balão por estado (feliz 💗 “Que bom te ver!”, pensando “Hmm... deixa eu pensar...”, executando “Pronto! Vou fazer agora. ✓”), “Estou ouvindo...” com onda à esquerda, ações rápidas à direita (placeholder honesto), microfone grande, navegação Início/Conversar/Ferramentas/Projetos/Perfil.
- **APK COMPILADO E ASSINADO:** `oppa-agente-fase2.apk`, 6,4 MB, SHA-256 `e90014fa0c209b09036b85e80fd0c4c83d6f7aeaf68b618ab5f4d7f4ba524987`, pacote `br.com.oppa` v0.2.0, minSdk 26, assinatura v2/v3 verificada (`apksigner verify` OK). Compilação manual neste ambiente (JDK 17 + SDK 35 baixados; daemon do Gradle é bloqueado pela rede local do ambiente, então aapt2 + kotlinc/Compose + d8 + zipalign + apksigner). Kotlin compilou sem erros. **Não testado em aparelho** — voz/ativação/contínua precisam do teste no celular.
- **IA real:** provedor Gemini nativo no backend (`GEMINI_API_KEY` só no `.env` local do servidor, `GEMINI_MODEL=gemini-3.5-flash-lite`), testado pelo agente principal na API pública (HTTP 200). Para usar: copie `.env.example` para `.env` no backend, cole a chave em `GEMINI_API_KEY=`, suba o backend e aponte o app (aba Perfil) para a URL dele. Chave nunca no app/código.
- **Memória do nome:** “pode me chamar de Senhor Jun” / “meu nome é X” salva `nome_preferido`, entra no prompt (“Chame o usuário de ...”), volta no chat e aparece na saudação do app; campo editável “Como quer ser chamado?” na aba Perfil.
- **Testes backend:** 17/17 (pytest, exit 0).
- **Instalar no celular:** baixe o APK, abra o arquivo, permita “instalar de fonte desconhecida” se o Android pedir, instale, abra, libere o microfone, ligue “Escuta Ludo!” e diga “Ludo!”. Backend: rode no computador na mesma rede e coloque `http://IP-DO-COMPUTADOR:8000` na aba Perfil.
- **Pendências reais:** teste de voz no aparelho; backend acessível ao celular (rede local/HTTPS); camadas/Rive para expressão facial completa; escuta em segundo plano só com foreground service autorizado.

## 10. Ludo prático (12/12/2026) — APK atualizado

- **APK novo:** `ludo.apk`, 6.697.412 bytes, SHA-256 `47726166b8cdbeeaa1c1385dd6721d7e13b4c3147166ef24a21b7ac5e7c70749`, pacote `br.com.oppa` v0.2.0, minSdk 26, `apksigner verify` OK (v2/v3), `aapt` conferido. Recompilado pelo método manual (kotlinc/Compose + d8 + zipalign + apksigner), Kotlin sem erros. APK anterior preservado e íntegro (`oppa-agente-fase2.apk`, SHA-256 `e90014fa...`).
- **ETzinho mais vivo:** piscada dupla natural ocasional, inclinação de cabeça por estado, brilho nas antenas, partículas flutuantes (💗 feliz, ? pensando/curioso, ✓ executando, ✦ repouso), onda sonora animada. Imagem oficial preservada.
- **Voz/ativação corrigidos:** palavra "Ludo!"/"Opa" só como palavra inteira (não dispara em "roupa"), TTS indisponível não trava em "Falando".
- **Conexão app-backend:** erros claros na tela (sem conexão, timeout, token recusado, IA indisponível), validação da URL e botão **"Testar conexão com o backend"** no Perfil.
- **Backend:** pytest **17/17, exit 0**; smoke real `/health` e `/api/v1/chat` OK (demo identificado; memória "Senhor Jun" salva e recuperada); backend agora lê o `.env` sozinho; scripts `iniciar-backend.bat` / `iniciar-backend.sh` na raiz do projeto. Gemini nativo pronto (`GEMINI_MODEL=gemini-3.5-flash-lite`, chave real já testada HTTP 200, guardada no cofre).

**Instalar e conectar em 3 passos:**
1. Instale o `ludo.apk` no celular, abra e libere o microfone.
2. No computador: copie `.env.example` para `.env`, cole a chave em `GEMINI_API_KEY=` e rode `iniciar-backend.bat` (Windows) ou `./iniciar-backend.sh`.
3. No app, aba Perfil: coloque `http://IP-DO-COMPUTADOR:8000`, toque em "Testar conexão" e salve. Depois diga **"Ludo!"**.

**Pendente:** teste real de voz/ativação no aparelho do Senhor Jun (não testado em celular aqui).

## Correção urgente 0.2.1 — app abria e fechava (12/12/2026)

Causa provável encontrada: o build manual não fazia a fusão dos manifests das bibliotecas AndroidX (o Gradle/AGP faz isso automaticamente). Faltavam no APK o `androidx.startup.InitializationProvider` (inicializa EmojiCompat, ProcessLifecycle e ProfileInstaller), o `CoreComponentFactory` e a permissão dinâmica do AndroidX Core — sem isso o app pode fechar logo na primeira tela. Correções: manifest completo com essas entradas, nome do app **Ludo**, ícone adaptativo com o rosto do ETzinho oficial sobre fundo escuro azul neon (todos os tamanhos + redondo), abertura protegida (erro na primeira tela aparece escrito em vez de fechar) e TTS/SpeechRecognizer com inicialização protegida. Versão 0.2.1 (versionCode 3), Kotlin compilado sem erros, assinatura v2/v3 verificada.

**Instalar:** baixe o novo `ludo.apk` e instale por cima do anterior (ou desinstale o antigo antes, se preferir). Abra o **Ludo**, libere o microfone quando pedir e diga "Ludo!". Se ainda fechar, a tela mostrará o erro — tire uma foto e envie.

## Correção 0.2.2 — app fechava ao abrir (12/12/2026)

Causa encontrada com evidência: o build manual reaproveitava a classe `R`
de um link anterior de recursos. Quando o ícone novo entrou, os IDs
mudaram: o código pedia `oppa_oficial = 0x7f040013`, mas no APK esse ID
era outro drawable (o ETzinho era `0x7f040014`). A primeira tela tentava
carregar o recurso errado e o app fechava na hora.

Correções:
- Build limpo do zero (`android/build-manual.sh`): recursos, `R.java` e
  dex saem do mesmo link do aapt2 — conferido: `oppa_oficial=0x7f040014`
  no código e no APK.
- Removidos do manifest o `InitializationProvider` (EmojiCompat/
  ProcessLifecycle/ProfileInstaller), o receiver do ProfileInstaller e o
  `appComponentFactory`: não são necessários para este app e são risco de
  fechamento na abertura.
- Nome Ludo e ícone do ETzinho preservados; versão 0.2.2 (versionCode 4),
  minSdk 26, targetSdk 35, assinatura v2/v3 verificada.
- APK: `~/workspace/ludo.apk`, 7.001.624 bytes, SHA-256
  `64c0642485facfc2ea2288d4bea80cb7d0310df6edf40dbe464515360f27c46f`.
- Gradle continua sem subir neste ambiente (daemon bloqueado na rede
  local, mesmo com `--no-daemon`); build manual limpo é o caminho aqui.
- Instalação: desinstalar a versão anterior antes, para limpar dados,
  depois instalar a 0.2.2, abrir, liberar o microfone e dizer "Ludo!".
- Não testado em aparelho neste ambiente.

## 10. Correção definitiva da abertura — versão 0.3.0 (12/12/2026)

O APK 0.2.2 (Compose, build manual) continuou abrindo e fechando no celular do Senhor Jun. Estratégia em duas camadas:

1. **APK mínimo de diagnóstico** (`ludo-minimo.apk`, 566.868 bytes, SHA-256 `4f71a0ba68a0c922065fe5542c8a7c2e0ae70fd37ac36a6d9cf8c340512db812`): Activity Android pura, tela escura com ETzinho, nome Ludo e botão de microfone. Zero bibliotecas externas.
2. **APK principal reescrito em Views/Java puro** (`ludo.apk`, versão 0.3.0, 587.348 bytes, SHA-256 `b4bdba1461f390f0df7d6aa4cd491bf76b54c3fdd8109e3e1cda064e82aafa41`): sem Compose, sem AndroidX, sem Kotlin — só APIs nativas (SpeechRecognizer, TextToSpeech, HttpURLConnection, SharedPreferences). Dex conferido com dexdump: somente classes `br.com.oppa`, **zero referências a AndroidX/Compose**. Assinatura v2/v3 verificada, manifest conferido com aapt.

Mantidos: visual da referência (fundo escuro neon, ETzinho oficial sobre pedestal holográfico, balão de fala, ações rápidas, microfone grande "Diga: Ludo!", navegação inferior), voz pt-BR, ativação "Ludo!", conversa contínua, interrupção tocando no Ludo, 9 estados, memória local do nome preferido, chat com o backend e erro de conexão claro na tela. A versão Compose ficou preservada em `android/compose-version/` para retomada futura com Gradle/AGP oficial. Backend e testes inalterados (17/17 na rodada anterior).

**Instalar:** desinstalar a versão anterior, instalar o `ludo.apk` 0.3.0, abrir, liberar o microfone e dizer "Ludo!". Se algo falhar, testar o `ludo-minimo.apk` para isolar. Não testado em aparelho neste ambiente.

## Redesign visual 0.3.1 (12/12/2026)

A 0.3.0 abriu no celular do Senhor Jun, mas o design estava cru: ETzinho com fundo azul quadrado, botões desalinhados, emojis crus e navegação inferior escondida na rolagem. Redesign da interface nativa (Views/Java puro, zero bibliotecas externas), mantendo voz, ativação "Ludo!", estados, memória e backend:

- Personagem com transparência real (`ludo_personagem.webp`, recortado da versão alpha oficial, RGBA verificado) sobre fundo escuro com gradiente azul/ciano, estrelas discretas, brilho radial, anéis holográficos, pedestal com anéis elípticos luminosos e reflexo suave — sem quadrado azul.
- Topo com planeta desenhado em Canvas + OPPA + "Ludo — Seu Assistente Pessoal Inteligente" + engrenagem circular desenhada.
- Balão de fala arredondado com borda neon, brilho e rabinho.
- Estado elegante sem emoji, onda sonora fina animada em Canvas.
- Ações rápidas em pílulas alinhadas com ícones desenhados (globo, grade, pasta, engrenagem); microfone grande circular neon desenhado em Canvas (sem emoji); interruptores estilizados em painel.
- Navegação inferior fixa e sempre visível: Início, Conversar, Ferramentas, Projetos e Perfil, ícones desenhados e item ativo destacado.
- Animações por estado: flutuação, escala ao ouvir/falar, inclinação curioso, brilho nas antenas, piscada simulada, brilho da boca ao falar, corações desenhados (feliz), "?" (pensando/curioso), visto verde (executando/sucesso) e faíscas discretas.
- APK 0.3.1 (versionCode 7): `~/workspace/ludo.apk`, 448.087 bytes, SHA-256 `05533e382f26674228d6c29dd3f80f6ded0a1cc577bc09dd61e289c22a0e3413`, assinatura v2/v3 verificada, dex só com classes `br.com.oppa` (zero AndroidX/Compose), ID do personagem conferido no código e no APK (`0x7f020001`).
- Instalar por cima da 0.3.0 ou desinstalar antes; abrir, liberar o microfone e dizer "Ludo!". Não testado em aparelho neste ambiente — validação visual é no celular do Senhor Jun.

## Voz que responde — versão 0.3.2 (12/12/2026)

A 0.3.1 abriu e o design melhorou, mas o Ludo não respondia ao ouvir o nome.
Diagnóstico no código: (1) a escuta “Ludo!” vinha desligada por padrão após
reinstalar — o app dizia “diga Ludo!” sem estar ouvindo; (2) o loop de escuta
morria em erros comuns do reconhecedor (ocupado, cliente, rede) sem reiniciar;
(3) a detecção da palavra era rígida (só “ludo” exato, só 1ª alternativa);
(4) sem backend configurado, a resposta era um aviso longo, não uma conversa.

Correções (Views/Java puro, visual preservado):
- Escuta “Ludo!” ligada por padrão; permissão de microfone pedida ao ligar a
  escuta ou tocar no microfone, com estado claro na tela (“preciso do
  microfone”, “Ouvindo… diga Ludo!”, “Ouvi: …” com parciais visíveis).
- Loop robusto: reinicia sozinho após silêncio, sem fala, ocupado, erro de
  cliente/áudio (recria o reconhecedor) e erro de rede (espera crescente),
  sem travar nem exigir reabrir; retoma ao voltar para o app.
- Detecção tolerante: ludo/ludu/tudo/nudo/luno/opa/oppa, em qualquer das
  alternativas do reconhecedor, com ou sem comando na mesma frase. No modo
  só-ativação, conversa alheia é ignorada e ele volta a ouvir.
- Resposta sem backend: ao ouvir “Ludo”, responde por voz e balão “Estou
  aqui, Senhor Jun! O que vamos fazer?” (nome preferido salvo) e aguarda o
  comando. Comandos locais offline: saudações, horas, dia de hoje, ajuda,
  quem é você, como você está, obrigado, tchau e “pode me chamar de X”
  salvando a memória. Backend/IA só para o resto; se inacessível, avisa
  curto por voz — nunca fica mudo.
- TTS pt-BR com inicialização única e fila pendente, interrupção tocando no
  Ludo/microfone, volta a ouvir no contínuo/escuta e destrave de segurança
  se o callback de fim não vier; sem voz, resposta fica no balão.
- Burocrático básico: permissões declaradas (INTERNET, RECORD_AUDIO), nome
  Ludo, ícone ETzinho, versão 0.3.2 (versionCode 8) e instruções curtas de
  conexão no Perfil.
- APK: `~/workspace/ludo.apk`, 452.183 bytes, SHA-256
  `1cc1d1f732ffc5f0f51e740779f8e83904c585382301be6f950986aa892f74b6`,
  assinatura v2/v3 verificada, dex só com classes `br.com.oppa`
  (zero AndroidX/Compose). Instalar por cima da 0.3.1, abrir, liberar o
  microfone e dizer “Ludo!”. Não testado em aparelho neste ambiente.

## Voz endurecida + diagnóstico — versão 0.3.3 (12/12/2026)

A 0.3.2 parou de responder no celular do Senhor Jun. Endurecimento do
fluxo de voz (Views/Java puro, visual/ETzinho preservados):

- **Diagnóstico sempre visível** na tela inicial: microfone
  liberado/não liberado, escutando/aguardando, último texto ouvido,
  último erro do reconhecedor em linguagem simples (código +
  significado, ex.: "código 7 — não entendeu a fala") e estado da voz
  (TTS pronta em português / idioma do aparelho / erro).
- **Botão "Testar voz"**: fala "Estou aqui, Senhor Jun! O que vamos
  fazer?" sem depender de reconhecimento nem de backend — isola se o
  problema é ouvir ou falar. Botão "Ouvir agora" ao lado.
- **Microfone grande sempre escuta na hora**: tocar interrompe a fala,
  cancela qualquer loop quebrado, destrói o reconhecedor antigo e inicia
  uma escuta única imediata, mesmo com a escuta contínua desligada.
- **Loop revisado**: uma única instância de SpeechRecognizer por vez,
  callbacks de gerações antigas ignorados (contador de geração),
  reinício cancelável, onPause para tudo e cancela reinícios, onResume
  retoma, onDestroy destrói reconhecedor/TTS e cancela callbacks.
- **Falha persistente não trava**: após 3 erros seguidos que não sejam
  silêncio/não-entendeu, o loop interno para, o balão explica e o toque
  no microfone abre o **reconhecimento de voz do sistema**
  (RecognizerIntent pt-BR), com resultado tratado igual à escuta
  interna. Se o reconhecedor interno nem existir, vai direto para ele.
- **Nunca mudo**: resposta ao "Ludo" aparece no balão e vibra curto
  mesmo se o TTS falhar; TTS com fallback de idioma, estado no
  diagnóstico e destrave de segurança cancelável; qualquer erro vira
  mensagem curta e volta ao aguardando.
- Permissões: INTERNET, RECORD_AUDIO e VIBRATE declaradas; queries
  para RecognitionService e RECOGNIZE_SPEECH no manifest.

**APK:** `~/workspace/ludo.apk`, versão 0.3.3 (versionCode 9), 452.175
bytes, SHA-256
`ac1f1444e1905dda1de25d71ab7ae50f00f9a336970d01933e297e857e028b2d`,
assinatura v2/v3 verificada, dex com 45 classes só `br.com.oppa`
(zero AndroidX/Compose). Atenção: a chave debug anterior ficava em
`/tmp` e se perdeu; a nova fica em `~/workspace/tools/oppa-debug.keystore`
(persistente). Como a assinatura mudou, **desinstalar a 0.3.2 antes**
de instalar a 0.3.3 (instalar por cima pode recusar).

**Roteiro de teste de 1 minuto:** 1) desinstale a versão anterior,
instale a 0.3.3 e abra; 2) toque em **Testar voz** — deve falar
"Estou aqui, Senhor Jun!"; 3) libere o microfone se pedir e diga
**"Ludo!"** — deve responder e a linha de diagnóstico mostrar o que
ouviu; 4) se não ouvir, toque no microfone grande (escuta imediata;
se o reconhecedor interno estiver falhando, abre a voz do celular) e
leia o "Último erro" no diagnóstico. Não testado em aparelho neste
ambiente.

## Ludo 0.3.4 — útil mesmo se a voz falhar (12/12/2026)

A 0.3.3 continuou sem responder no aparelho. Mudanças práticas, sem declarar teste em aparelho:

- **Conversar por texto** logo abaixo dos botões de voz, sempre acessível: digitar "Ludo" responde "Estou aqui, Senhor Jun! O que vamos fazer?" no balão e tenta falar; "que horas são", "que dia é hoje", "pode me chamar de Senhor Jun", ajuda, saudações etc. funcionam offline; o resto vai ao backend/IA se configurado, com erro claro e resposta no balão se inacessível.
- **Diagnóstico grande em 3 linhas**: 🎤 Microfone liberado/BLOQUEADO; 👂 Ouvindo sim/não + reconhecedor disponível/indisponível + último erro + último ouvido; 🔊 Voz pronta/erro + volume de mídia (aviso se mudo).
- **Botões grandes**: Testar voz / Ouvir agora / **Voz do celular** (reconhecimento do sistema direto, sem depender de falhas) + botão para abrir as configurações do app e liberar o microfone (permissão negada permanente).
- **TTS com fallback de idioma**: tenta pt-BR, português, idioma do aparelho, inglês; resultado de cada tentativa registrado. Sem motor de voz, o diagnóstico diz isso e a resposta fica no balão.
- **Copiar diagnóstico** na aba Perfil: últimos eventos com hora (abertura, permissão, erros do reconhecedor, o que ouviu, TTS, mensagens) em texto copiável para colar no chat.

APK: `ludo.apk` versão 0.3.4 (versionCode 10), 456.271 bytes, SHA-256 `42654afda4abeed6386a7a572a6f96950b9b118a9dbbc2cb444beaf2b22b5e50`, assinatura v2/v3 verificada (mesma chave persistente da 0.3.3, instala por cima), dex só com classes `br.com.oppa` (49 classes, zero AndroidX/Compose). Não testado em aparelho neste ambiente.


## Ludo 0.3.5 — ativação imediata no parcial (12/12/2026)

Evidência do aparelho na 0.3.4: microfone liberado, ouvindo SIM, voz pronta
volume 15/15, erro código 7 e "Ouvi: tudo bom" — ele disse "Ludo", o
reconhecedor entendeu "tudo bom" só no parcial e depois deu código 7 sem
onResults; o parcial não ativava e o balão mantinha texto velho de "sem
microfone". Correções:

- **Ativação nos parciais e finais, imediata**: qualquer alternativa com
  token ludo/ludu/tudo/nudo/luno/opa/oppa (inclusive "tudo bom") dispara
  uma vez (debounce de 3s), cancela a escuta, responde balão+voz+vibração
  "Estou aqui, Senhor Jun! O que vamos fazer?" e volta a ouvir já em modo
  conversa por 90s (próxima fala é comando, sem repetir "Ludo").
- **Código 7 não descarta fala**: parcial inteligível pendente ativa (fora
  do modo conversa) ou vira comando (no modo conversa); último ouvido
  continua visível, escuta só reinicia.
- **Balão nunca contraditório**: microfone liberado + ouvindo limpa
  mensagens antigas de "sem microfone" (iniciar escuta, onReady, permissão
  concedida e diagnóstico).
- **Ouvinte novo a cada escuta**: reaproveitar o reconhecedor com geração
  velha fazia callbacks serem ignorados após onPause/toque.
- Diagnóstico, texto, botões e visual mantidos.

APK: `ludo.apk` versão 0.3.5 (versionCode 11), 456.271 bytes, SHA-256
`82fb923453b866a5a558e91f9dd4a43a5fe75fb50133a9af95629dfc2bc63da6`,
assinatura v2/v3 verificada (mesma chave persistente, instala por cima da
0.3.4), dex com 49 classes só `br.com.oppa`. Não testado em aparelho
neste ambiente.

## Ludo 0.3.6 — fim do entra-e-sai do microfone (12/12/2026)

Na 0.3.5 o aparelho ficava entrando e saindo do microfone sem parar, sem
voz/comando/resposta: a escuta automática vinha ligada e reiniciava o
SpeechRecognizer em 350–900 ms a cada silêncio/erro. Correção com
estabilidade acima de tudo:

- **Escuta automática "Ludo!" desligada por padrão** (chave nova de
  preferência: quem tinha ligado começa desligado ao atualizar), com
  aviso na tela de que pode apitar. Conversa contínua também desligada
  por padrão.
- **Modo principal: tocar no microfone grande para falar** — abre o
  reconhecimento de voz do sistema (RecognizerIntent pt-BR), uma sessão
  por vez, processa o comando e responde balão+voz. Status simples:
  "Toque no microfone e fale".
- **Sem loop de beeps**: o reconhecedor interno só roda no modo
  automático opcional; reinício com espera mínima de 4 s, nunca
  imediato; após 6 erros seguidos a escuta automática se desliga
  sozinha e explica no balão; timers cancelados ao pausar/tocar.
- **Resposta garantida**: comando reconhecido ou digitado sempre
  responde; "Ludo" sozinho responde "Estou aqui, Senhor Jun! O que
  vamos fazer?" (nome preferido salvo); comandos locais offline;
  backend/IA com erro claro. TTS não bloqueia o próximo toque (tocar
  interrompe a fala e abre a voz do sistema).
- Visual, diagnóstico resumido, texto e memória do nome mantidos.

APK: `ludo.apk` versão 0.3.6 (versionCode 12), 460.367 bytes, SHA-256
`b9dd1ceed5ddd40b1b6420a55f1f7675a9c28d6ed804bc9daf790263e4e3563f`,
assinatura v2/v3 verificada (mesma chave persistente, instala por cima
da 0.3.5), dex só com classes `br.com.oppa`. Não testado em aparelho
neste ambiente. Teste: instalar por cima, abrir (não deve apitar nem
ligar o microfone sozinho), tocar no microfone grande, dizer "Ludo" e
depois um comando; ou digitar no campo de texto.

## Ludo 0.3.7 — ativação falando "Ludo" (12/12/2026)

A 0.3.6 funcionou no aparelho do Senhor Jun (tocar no microfone, falar e
receber resposta). A 0.3.7 adiciona a ativação por voz sem tocar, sem
alterar o fluxo que funciona (toque -> voz do sistema -> resposta
balão+voz; texto; comandos locais; memória do nome; visual):

- **Interruptor claro "Ativar falando “Ludo”"** na tela inicial,
  desligado por padrão. Ao ligar pela primeira vez, explicação de uma
  linha no balão; pede permissão do microfone se ainda não liberada.
- **Sessões espaçadas**: escuta interna com espera mínima de 4 s entre
  sessões (nunca reinício imediato), sem apitos em loop; não inicia
  enquanto o Ludo fala ou a voz do sistema está aberta (reagenda).
- **Detecção tolerante** em resultados parciais e finais
  (ludo/ludu/tudo bom/nudo/luno/opa/oppa), debounce de 3 s. Ao
  detectar: para a escuta automática, responde "Estou aqui, Senhor
  Jun! O que vamos fazer?" (nome preferido) e, ao terminar de falar,
  **abre o reconhecimento de voz do sistema** para o comando seguinte
  — o mesmo fluxo confiável do toque. Comando dito junto
  ("Ludo, que horas são") é processado direto.
- **Proteção**: silêncio/não-entendeu não contam como erro (é o normal
  esperando o chamado); após 6 erros reais seguidos (ou falhas
  persistentes do reconhecedor interno) a ativação se desliga sozinha
  e avisa no balão. A escuta interna nunca abre a voz do sistema por
  conta própria em caso de erro.
- **Toque no microfone sempre tem prioridade**: cancela a sessão de
  ativação na hora e abre a voz do sistema.

APK: `ludo.apk` versão 0.3.7 (versionCode 13), 460.367 bytes, SHA-256
`268d897ecd9c12c1c89c6ed83caac23a659c81019cbfd85bc1c0fbf7f1bc7ee0`,
assinatura v2/v3 verificada, mesma chave persistente da 0.3.6
(certificado SHA-256 idêntico, instala por cima), dex com 50 classes
só `br.com.oppa`, zero AndroidX/Compose. Não testado em aparelho
neste ambiente.

Roteiro de teste: 1) instalar por cima da 0.3.6 e abrir; 2) ligar o
interruptor **"Ativar falando “Ludo”"** e liberar o microfone se
pedir; 3) dizer **"Ludo!"** — ele responde "Estou aqui, Senhor Jun! O
que vamos fazer?" e abre a voz do celular; 4) dar o comando (ex.:
"que horas são"). Se não ativar, o diagnóstico na tela mostra o que
ele ouviu; o toque no microfone continua funcionando sempre.

## Ludo 0.3.8 — ativação em sensibilidade alta (2026-12-12)

Evidência da 0.3.7 no aparelho: microfone liberado e voz pronta, mas
ele disse "Ludo", o reconhecedor entendeu "Olá" entre sessões
espaçadas de 4s e não ativou; status "Estou ouvindo..." contraditório
com "Ouvindo: não"; campo de texto atrás da navegação e botões
cortados embaixo.

Correções, sem tocar no toque-para-falar que funciona:
- Sessões de escuta quase contínuas com o interruptor ligado:
  reinício ~600ms após fim/silêncio, janela de silêncio longa nos
  extras (mínimo 2,5s, silêncio completo 3s) para não cortar palavra
  curta; streams de notificação/alarme silenciados durante a escuta
  automática (apitos) e restaurados ao responder/desligar/pausar;
  desliga sozinha após 8 erros reais seguidos.
- Gatilho amplo no modo ativação: qualquer fala inteligível em
  parcial/final (inclusive "Olá"/"alô"/"oi") acorda o Ludo, responde
  "Estou aqui, Senhor Jun! O que vamos fazer?" e abre a voz do
  sistema para o comando; fala longa sem gatilho é tratada como
  comando direto. Fora do modo ativação (toque/voz do sistema),
  gatilho clássico inalterado. Debounce de 3s mantido.
- Status coerente: "Aguardando você dizer Ludo" entre sessões,
  "Estou ouvindo..." só durante a sessão; diagnóstico idem.
- Layout: rolagem termina acima da navegação (nada escondido atrás
  dela), diagnóstico compacto, botões sem corte, conversa só aparece
  quando há conteúdo, palco/microfone um pouco menores.

APK: `ludo.apk` versão 0.3.8 (versionCode 14), 460.367 bytes, SHA-256
`ebfdb2fba4c879a1bb7fdf4e18d3cde51ea7a04ce541df7073fc7d021516d3fd`,
assinatura v2/v3 verificada, mesma chave persistente (instala por
cima da 0.3.7), dex só com classes `br.com.oppa`, zero
AndroidX/Compose. Não testado em aparelho neste ambiente.

Roteiro: instalar por cima, abrir, ligar "Ativar falando Ludo",
dizer "Ludo!" — mesmo se o diagnóstico mostrar "Ouvi: Olá", ele deve
responder e abrir a voz do celular para o comando.

## Ludo 0.4.0 — ativação "Ludo" offline com Vosk (12/12/2026)

Pesquisa GitHub/web (Jarvis/wake word) e decisão:

| Opção | Offline | "Ludo" sem treinar/chave | Licença | Veredito |
|---|---|---|---|---|
| **Vosk** (alphacep/vosk-api, vosk-android-demo) | sim, contínuo | sim: gramática restrita pt | Apache-2.0 (lib+modelo pt) | **escolhido** |
| openWakeWord (dscripka/openWakeWord) | sim | não: exige treinar modelo próprio; pré-treinados CC BY-NC-SA 4.0 | código Apache-2.0 | futuro, se treinar "Ludo" |
| Picovoice Porcupine | sim | não: AccessKey + Console p/ .ppn | código Apache-2.0, uso via chave | descartado (chave/conta) |
| sherpa-onnx KWS (k2-fsa/sherpa-onnx) | sim | palavra via tokens, modelo KWS inglês/chinês | runtime Apache-2.0; modelo sem licença clara | descartado p/ pt agora |
| whisper.cpp (ggml-org/whisper.cpp) | sim | transcreve tudo, não é wake word; tiny 75MiB/~273MB RAM, precisa compilar NDK | MIT | pesado p/ ativação |

Implementado: interruptor "Ativar falando Ludo" agora usa **Vosk contínuo
offline** (AudioRecord via SpeechService, sem sessões/apitos do
SpeechRecognizer), modelo `vosk-model-small-pt-0.3` nos assets, gramática
restrita `["ludo","tudo","olá","oi","alô","oppa","[unk]"]`; ao detectar,
responde "Estou aqui, Senhor Jun! O que vamos fazer?" e abre a voz do
sistema para o comando (fluxo toque-para-falar intacto). Se o Vosk falhar,
volta sozinho para a escuta antiga e registra no diagnóstico
("Ativação offline (Vosk pt): …").

Origens (baixadas p/ `~/workspace/tools/vosk/`, extraídas no build manual):
- `com.alphacephei:vosk-android:0.3.75` AAR Maven Central,
  SHA-256 `ab2f8b91ac8051561aa325546b35fed9a68b36b8121bac5c6fb927525c4adfad`
- `net.java.dev.jna:jna:5.18.1` AAR Maven Central (Apache-2.0),
  SHA-256 `7f053e3ec99e14dd71259c82c1c8a02738d64a13c31226b2acc170f3060951e0`
- modelo https://alphacephei.com/vosk/models/vosk-model-small-pt-0.3.zip,
  SHA-256 `6e1ce909032e1afa7a88e68a3d628ecafff302bdf195befab308826c395e93b7`

Validação local: modelo pt carregou na biblioteca Vosk (Python) e aceitou a
gramática restrita; APK 0.4.0 (versionCode 15) compilado no build manual
(aapt2/javac/d8/zipalign/apksigner), assinatura v2/v3 verificada, mesmo
certificado `5aa340b5…d597dcc` (instala por cima), dex com classes
br.com.oppa + org.vosk + com.sun.jna, zero AndroidX/Compose, libs nativas
arm64-v8a/armeabi-v7a. **Não testado em aparelho neste ambiente** — primeira
ativação copia o modelo (~53MB) para o armazenamento interno e pode levar
alguns segundos ("Preparando escuta offline…").

## 0.4.1 — voz interna (PR #1 aplicado localmente, sem merge)
Patch do PR fix/ludo-voz-interna aplicado ao MainActivity local: toque no microfone e comando pós-"Ludo" (Vosk) usam SpeechRecognizer interno em sessão única, parciais na tela, erro/silêncio encerram sem loop, permissão retoma o fluxo, Google externo só no botão "Voz do celular". Ajuste local: após erro/sessão vazia, retoma a escuta Vosk se o interruptor estiver ligado. APK 0.4.1 (versionCode 16), 40.975.297 bytes, SHA-256 9dc89a5403493ea836853a2892d1cfcb82021c57bf53f5465335d11da9173f1a, assinatura v2/v3 verificada, dex sem AndroidX. Não testado em aparelho; PR não mesclado — merge só após teste no aparelho.

## 0.5.0 — cérebro Gemini direto no aparelho
PR #1 mesclado no GitHub leitura (merge 27623245970b99dd30f2e90d10bd14a5bb3d622a, validado no aparelho na 0.4.1). Cérebro: campo "Chave do Gemini" (senha) no Perfil, chave salva só no aparelho (SharedPreferences), modelo gemini-3.5-flash-lite via HTTPS com header x-goog-api-key, personalidade do Ludo + nome preferido + histórico curto da sessão (6 turnos); comandos locais offline continuam instantâneos; sem chave, mensagem clara pedindo colar no Perfil; erros simples por código, chave nunca em código/APK/logs/diagnóstico; botão "Testar cérebro". Backend segue opcional como reserva. Pasta pública ludo-estrutura atualizada com o MainActivity novo (commit d7d4d876cd4afdd8e14f721abd1d78fe31c5f2b3). APK 0.5.0 (versionCode 17), 40.979.393 bytes, SHA-256 f7ab5bf284b7682a29e7215fed936b940b6cc60c5b5075f3f1a50680220564c7, assinatura v2/v3 verificada (mesma chave, instala por cima), dex sem AndroidX, Vosk incluído. Não testado em aparelho neste ambiente.

## 0.6.0 — autonomia: ferramentas, e-mail e OPPA Wallet (demonstração)
Aba Ferramentas funcional: aplicativos comuns detectados no aparelho
(WhatsApp, YouTube, Gmail, Chrome, Instagram etc. — só aparecem se
instalados) abertos por toque; abrir aplicativo genérico pelo nome
(consulta aos apps instalados via <queries> MAIN/LAUNCHER no manifesto,
sem QUERY_ALL_PACKAGES); pesquisar na web e abrir sites; e-mail: abrir
Gmail/caixa de entrada, buscar no Gmail (intent de busca do Gmail com
fallback web) e criar rascunho (destinatário/assunto/corpo) que abre no
app de e-mail para revisão — nunca envia sem o usuário confirmar no app
de e-mail; tela explica que a gestão completa é a próxima etapa (conectar
Gmail via OAuth) e que senha de e-mail nunca é pedida. Aba Wallet própria:
"OPPA Wallet — em breve", saldo simulado R$ 1.250,00 claramente marcado
DEMONSTRAÇÃO sem dinheiro real, botões Pix/Transferir só explicam que
transferência real exige instituição licenciada/API Pix e confirmação;
nenhum dado bancário coletado. Comandos de voz/texto integrados antes do
cérebro: "abrir WhatsApp/YouTube/Gmail/Chrome/configurações/<app>",
"pesquisar na web ...", "abrir site ...", "buscar no Gmail por ...",
"novo e-mail para ... assunto ... mensagem ..." (aceita "arroba/ponto"
falados), "abrir carteira/meu saldo/transferir" (responde demonstração).
Pedidos livres seguem para o Gemini; voz interna, Vosk, visual e memória
preservados. APK 0.6.0 (versionCode 18), 40.987.585 bytes, SHA-256
9d388cce95a906cf8d08bdb303be57a8180e65c1f2d7abe07bf95d1f17b6e736,
assinatura v2/v3 verificada (mesma chave, instala por cima), dex com
executarAcaoAutonomia/montarFerramentas/montarWallet, sem AndroidX.
Não testado em aparelho neste ambiente.

## 0.7.0 — autonomia real: agente de acessibilidade
Senhor Jun pediu autonomia de verdade (mandar e-mail e operar aplicativos
sozinho, não só abrir). Novo `LudoAcessibilidadeService`
(AccessibilityService próprio, config `res/xml/ludo_acessibilidade.xml`,
canRetrieveWindowContent + gestos, declarado no manifesto com
BIND_ACCESSIBILITY_SERVICE): lê a árvore da tela (textos, descrições,
clicáveis, editáveis — senhas sempre mascaradas/recusadas), clica por
texto/descrição (ACTION_CLICK com reserva de gesto), digita em campo
(ACTION_SET_TEXT com reserva de colar), Enter, rola e volta. Aba
Ferramentas ganhou seção Autonomia: status ligado/desligado, botão que
abre Configurações de Acessibilidade com orientação, botão Parar tarefa,
registro de passos na tela e exemplos de comandos. Tarefas guiadas:
(a) "manda um e-mail para X assunto Y mensagem Z" — resumo e confirmação
inicial, abre o Gmail, toca Escrever, preenche destinatário/assunto/
mensagem com tentativas, volta ao Ludo para confirmação final e só então
toca Enviar; (b) "abre o YouTube e pesquisa ..." operando a busca do app;
(c) agente genérico ("abre X e faz Y", "manda uma mensagem ..."): Gemini
decide um passo por vez a partir do resumo mascarado da tela (JSON
clicar/digitar/rolar/voltar/concluir/parar, máx. 8 passos). Segurança:
confirmação obrigatória antes de enviar/pagar/comprar/excluir/confirmar;
para diante de tela de senha/PIN/código/pagamento; nunca lê nem digita
senhas; notificação da tarefa com toque para parar + comando "parar
tarefa". Voz interna, Vosk, cérebro Gemini, visual e Wallet demonstração
preservados. APK 0.7.0 (versionCode 19), 41.008.142 bytes, SHA-256
51a428ed93dc489a10fd535338d821318bdc70fc151c76f83b3114957d7cfd67,
assinatura v2/v3 verificada (mesmo certificado 5aa340b5…d597dcc, instala
por cima da 0.6.0), manifesto com serviço de acessibilidade conferido no
APK, dex com LudoAcessibilidadeService e sem AndroidX, Vosk incluído.
Não testado em aparelho neste ambiente — roteiro: instalar por cima,
Ferramentas > Ativar autonomia, ligar "Ludo — autonomia" na
Acessibilidade, voltar e pedir "manda um e-mail para [seu e-mail]
assunto Teste mensagem Olá, é o Ludo!", confirmando no resumo e na
confirmação final.

## 0.7.1 — roteador de intenções: ação nunca vira simulação do Gemini
Evidência no aparelho: cérebro Gemini ativo, mas pedido de e-mail caiu no
Gemini, que "simulou" a ação e pediu desculpas — autonomia não executou
(padrão antigo era estreito: só "manda um e-mail" etc.). Correção:
roteador de intenções amplo ANTES do cérebro (`ehPedidoEmail`/
`tratarPedidoEmail`): qualquer mandar/mande/enviar/envie/escrever/criar/
preparar/redigir + e-mail/email/Gmail (em qualquer ordem), "novo e-mail",
"rascunho de e-mail" ou endereço de e-mail + verbo de envio vai para a
autonomia, nunca para o Gemini responder texto; perguntas de explicação
("como mando um e-mail?") seguem conversa. Faltando destinatário/assunto/
mensagem, pergunta um campo por vez por voz/texto (microfone reabre após
a pergunta; aceita "nome arroba exemplo ponto com", "sem assunto",
"cancelar") e monta o e-mail. Acessibilidade desligada: diálogo em 1
frase com botões Ativar autonomia / Abrir rascunho preenchido / Cancelar.
Ligada: preenchimento no Gmail + confirmação final de envio (fluxo 0.7.0).
Prompt do cérebro (app e backend) ganhou regra anti-simulação: nunca
simular ação nem dizer que fez o que não fez; ações são executadas pelo
sistema do Ludo; pedido de ação = resposta curta de execução/confirmação.
Idem operar app/mensagem/pesquisa: verbos conjugados ampliados
(mande/envie/escreva, pesquisa/pesquise, abre/abra, entra/usa X para Y,
mensagem/WhatsApp/Telegram/Instagram, pesquisar sozinho = web).
APK 0.7.1 (versionCode 20), 41.008.142 bytes, SHA-256
4d6f8d57519fe39bedabadb92e703fd72980094d25df78fb117e18ca27450694,
assinatura v2/v3 verificada (mesmo certificado 5aa340b5…d597dcc, instala
por cima), dex com ehPedidoEmail/tratarPedidoEmail/continuarColetaEmail,
sem AndroidX, Vosk incluído. Não testado em aparelho neste ambiente —
roteiro: instalar por cima, dizer "manda um e-mail" (ele pergunta
destinatário, assunto e mensagem um por vez) e "mande um e-mail para
[seu e-mail] assunto Teste mensagem Olá".

## 0.8.0 — Ludo 3D interativo (GLB com 12 animações)
Senhor Jun enviou o modelo 3D do Ludo (GLB 6.219.152 bytes, 1 mesh, skin,
12 animações: Idle, Wave, Talk, Listen, Think, Nod, ShakeHead, Happy,
Surprised, Bow, Walk, Jump) — "pronto para ele interagir com as pessoas".
Rota escolhida: WebView local OFFLINE com model-viewer 3.5.0 embutido
(Google, BSD-3-Clause, 935.194 bytes, SHA-256 8923739c…fbe1) + GLB em
assets/ludo3d/, copiado ao armazenamento interno na 1ª abertura. Filament
gltfio foi descartado nesta camada: várias AARs + libs nativas no build
manual arriscariam a abertura (baseline estável primeiro). O 3D fica sobre
o palco/pedestal neon; a imagem 2D é o fallback automático — qualquer
falha (cópia, erro do modelo, 15s sem carregar) mantém o 2D e registra no
diagnóstico ("👽 Ludo 3D: ..."), nunca trava a abertura. Animações por
estado real: Idle aguardando, Listen ouvindo, Think pensando/executando,
Talk falando, Happy feliz/sucesso, Surprised curioso, ShakeHead erro;
Wave ao carregar e ao tocar no Ludo (toque também fala curto; tocando
enquanto fala, interrompe). Arrastar gira a câmera do modelo. Versão
visível na tela (subtítulo "· v0.8.0" e linha de diagnóstico). Voz
interna, Vosk, cérebro Gemini, autonomia e Wallet preservados; baseline
0.7.1 guardada em ~/workspace/ludo-0.7.1-baseline.apk.
APK 0.8.0 (versionCode 21), 46.808.295 bytes, SHA-256
934b3e7b1a86d8c944fe5f48f57e4680a2b14e5efbc48dc70e43bd14daa2101d,
assinatura v2/v3 verificada (mesma chave, instala por cima), pacote
br.com.oppa, minSdk 26, targetSdk 35, dex sem AndroidX, assets
ludo3d/index.html + model-viewer.min.js + ludo.glb conferidos no APK,
JS validado com node --check. NÃO testado em aparelho neste ambiente —
roteiro: instalar por cima, abrir e esperar o 3D aparecer acenando
(diagnóstico "Ludo 3D: pronto"), tocar nele, arrastar para girar, falar
"que horas são" (Talk) e dizer "Ludo!" com ativação ligada (Listen).

## 0.8.1 — Correção do carregamento 3D (módulo ES x file://)
Evidência no aparelho (v0.8.0): diagnóstico "Ludo 3D: imagem 2D (tempo
esgotado ao carregar)", personagem continuou 2D. Causa: o
model-viewer.min.js é um módulo ES (export{...}) e o Chromium bloqueia
módulo ES servido de file:// por CORS (origem opaca) — o script nunca
executava, sem erro visível, até o timeout de 15s. Correção (uma
variável, fallback 2D mantido): index.html/JS/GLB servidos dos assets
por origem HTTPS virtual interceptada no app
(https://ludo.local/ludo3d/, shouldInterceptRequest, offline, mesma
origem, sem cópia ao armazenamento interno); WebView visível com alpha
0 e aceleração de hardware (INVISIBLE pode não renderizar WebGL), 2D
só some após load + primeira animação com quadros renderizados;
timeout 30s com estado "carregando 3D... (etapa/%)"; console JS,
erros de WebView e progresso capturados no diagnóstico/eventos
copiáveis para o próximo print ser conclusivo. Versão v0.8.1 visível
na tela. APK 0.8.1 (versionCode 22), 46.812.391 bytes, SHA-256
8f9dea4de9cf3aeb96e2b3403ea6d55e834d8db799f799c39ecb37e05f7f702f,
assinatura v2/v3 verificada (mesmo certificado 5aa340b5…d597dcc,
instala por cima), dex sem AndroidX, assets ludo3d conferidos no APK,
JS inline e módulo validados com node --check, hardwareAccelerated
conferido no manifesto do APK. Baseline 0.8.0 guardada em
~/workspace/ludo-0.8.0-baseline.apk. NÃO testado em aparelho neste
ambiente — roteiro: instalar por cima, abrir e aguardar até 30s
(diagnóstico "carregando 3D... (modelo %)" → "pronto" e Wave); se
continuar 2D, o diagnóstico/eventos mostram o console JS exato.

## 0.8.2 — Ludo 3D de frente
Evidência no aparelho (v0.8.1): 3D pronto e renderizando, mas de perfil
(modelo GLB com a frente voltada para +X; camera-orbit theta=0 mostrava
a lateral). Correção (uma variável): camera-orbit inicial
"90deg 82deg auto" no index.html do model-viewer, enquadramento
mantido (field-of-view 32deg, sem cortar antenas/pés no print).
Arrastar continua girando; ao soltar, após 1,2s a câmera retorna
suavemente para a frente (mv.cameraOrbit), e mudança de animação de
estado também retorna à frente. Fallback 2D, voz, Vosk, cérebro e
autonomia intactos. Versão v0.8.2 visível na tela. APK 0.8.2
(versionCode 23), 46.812.391 bytes, SHA-256
9b1d4eace5647a441f50e2ed0db34bd58239d57df56c19c3db2af45e02a6630c,
assinatura v2/v3 verificada (mesma chave, instala por cima), dex sem
AndroidX, assets ludo3d conferidos no APK (camera-orbit 90deg
presente), JS validado com node --check. Baseline 0.8.1 guardada em
~/workspace/ludo-0.8.1-baseline.apk. NÃO testado em aparelho neste
ambiente — roteiro: instalar por cima, abrir (Ludo 3D de frente,
acenando), arrastar para girar e soltar (volta de frente), falar
"que horas são" (Talk de frente).

## 0.8.3 — Gestos restantes do Ludo 3D
Aprovado pelo Senhor Jun aproveitar Jump/Bow/Walk. Jump ao encerrar
tarefa autônoma com sucesso; Bow após o Wave de abertura e em
saudações (oi/olá/bom dia/boa tarde); Walk como animação do estado
EXECUTING (tarefa/transição em andamento), voltando ao estado real
depois. Comandos diretos de voz/texto antes de autonomia/Gemini:
acena (Wave), pula (Jump), anda (Walk), reverência (Bow),
feliz/comemora (Happy), surpreso (Surprised), concorda (Nod),
nega (ShakeHead), pensa (Think) — animação + fala curta, sem cair
no Gemini; pergunta de explicação segue conversa. No index.html,
gesto único (ludoPlayOnce) toca uma vez (repetitions=1) com
prioridade temporária sobre a animação de estado (não é atropelado
pelo Talk da fala curta) e volta à base ao terminar (finished ou
timeout pela duração); orientação de frente (90deg) e fallback 2D
preservados. Versão v0.8.3 visível na tela. APK 0.8.3
(versionCode 24), 46.816.487 bytes, SHA-256
97ad3d6d055d87f68c6d491ac4459f2d639cbefee74a30730275688ad9b05b89,
assinatura v2/v3 verificada (mesmo certificado 5aa340b5…d597dcc,
instala por cima), dex com gestoDireto/Jump/Walk e sem AndroidX,
assets ludo3d conferidos, JS validado com node --check. Baseline
0.8.2 guardada em ~/workspace/ludo-0.8.2-baseline.apk. NÃO testado
em aparelho neste ambiente — roteiro: instalar por cima, abrir
(Wave + Bow de frente), dizer "pula", "anda", "faz reverência",
"acena", "comemora", "concorda", "nega"; mandar uma tarefa simples
e ver Jump no sucesso e Walk durante a execução.

## 0.8.4 — Layout limpo: Home enxuta, diagnóstico no Perfil
Pedido do Senhor Jun (print v0.8.3): botões sem necessidade na tela
inicial. Reorganização sem remover função: Home só com topo OPPA,
balão, Ludo 3D no pedestal, estado/onda, linha de status discreta
(ouvindo/aguardando + versão), microfone grande, campo de texto
discreto e navegação inferior. Diagnóstico completo, Testar voz,
Ouvir agora, Voz do celular, Configurações do app, Copiar
diagnóstico e os interruptores de ativação/conversa contínua foram
para o Perfil (seções Voz e ativação / Diagnóstico); atalhos
Navegar/Abrir aplicativos/E-mails/Wallet saíram da Home (seguem em
Ferramentas/Wallet); histórico da conversa foi para a aba Conversar
(Home mostra só a última troca no balão). Abrir uma aba esconde a
Home (topo+balão ficam) e rola ao topo; engrenagem abre o Perfil.
Voz/Vosk/cérebro/autonomia/gestos/orientação 3D e fallback 2D
preservados. Versão v0.8.4 visível na tela. APK 0.8.4
(versionCode 25), 46.816.487 bytes, SHA-256
a48f853438f143da4644c6da42b34a2af968eb15ef8f35f0ca94fd1777a61316,
assinatura v2/v3 verificada (mesmo certificado 5aa340b5…d597dcc,
instala por cima), dex sem AndroidX (montarConversar/painelHome/
statusLinha presentes), assets ludo3d conferidos no APK. Baseline
0.8.3 guardada em ~/workspace/ludo-0.8.3-baseline.apk. NÃO testado
em aparelho neste ambiente — roteiro: instalar por cima, conferir
Home limpa (3D de frente, microfone, texto), dizer "que horas são",
abrir Conversar (histórico), Ferramentas (atalhos/autonomia) e
Perfil (diagnóstico + Testar voz + interruptores).

## 0.9.0 — IntentRouter + VoiceStateMachine + AutonomyOrchestrator
Codigo colado pelo Senhor Jun (outra IA) melhorado e integrado como
classes proprias, sem duplicacao: IntentRouter.java (puro, testavel:
normalizacao acentos/caixa/pontuacao; parar/cancelar so com intencao
clara; gestos diretos; Wallet demonstracao; abrir app com variacoes e
"abre X e faz Y" como autonomia; pesquisa web x busca em app; e-mail so
com verbo de acao ou fluxo pendente, pergunta sobre e-mail segue
conversa; comandos locais ampliados; fluxo pendente generico
coleta/confirmacao com prioridade e cancelamento; explicacao ao
Gemini), VoiceStateMachine.java (IDLE/WAKE_VOSK/CAPTURING/PROCESSING/
SPEAKING/RECOVERING; microfone exclusivo Vosk x SpeechRecognizer;
cooldown pos-erro agendando a captura pedida em vez de descartar;
timeouts de captura/processamento/fala; barge-in microfone/personagem;
conversa continua opcional; foreground/background; animacao 3D por
estado; diagnostico do estado) e AutonomyOrchestrator.java (limite de
8 passos no agente generico; parar se repetir a mesma acao com a tela
igual ou apos 2 acoes sem mudanca de tela, via fingerprint da arvore;
parar se usuario mandar; rotulos sensiveis proibidos; evidencia de
e-mail). MainActivity refatorada para usar as tres no fluxo voz/texto
(toque, wake, captura, TTS, roteamento, tarefas), sem quebrar comandos
atuais; tap-to-talk e texto sempre disponiveis; wake desligado por
padrao (opt-in no Perfil). LudoAcessibilidadeService: fingerprintTela,
motivoTelaSensivel ampliado (senha/PIN/codigo/pagamento/cobranca/
autenticacao), campo sensivel mascarado e recusado em leitura/clique/
digitacao, evidenciaEmailEnviado, ultimo estado/erro. E-mail: duas
confirmacoes explicitas (resumo e final antes de Enviar) e so marca
enviado com evidencia real na tela (aviso de enviado ou escrita fechou
e inbox voltou); sem evidencia, avisa conferir no Gmail/Enviados.
Diagnostico (Perfil + copiavel): ultimo estado e ultimo erro por
subsistema — Vosk, SpeechRecognizer, TTS, Gemini, Acessibilidade,
WebView 3D — mais maquina de voz, ultima decisao do roteador e
orquestrador. Testes locais: IntentRouterTest 63/63 e
AutonomyOrchestratorTest 20/20 (javac + main, pt-BR). Versao v0.9.0
visivel na tela (versionCode 26). APK 46.828.775 bytes, SHA-256
4de5bf3c7c293c902dc30d503d0df4b45ab06e2032928f49b96bb29e7e6d936b,
assinatura v2/v3 verificada (mesmo certificado 5aa340b5…d597dcc,
instala por cima), pacote br.com.oppa, minSdk 26, targetSdk 35, dex
com IntentRouter/VoiceStateMachine/AutonomyOrchestrator e zero
AndroidX, assets ludo3d + modelo Vosk conferidos. Baseline 0.8.4
guardada em ~/workspace/ludo-0.8.4-baseline.apk. NAO testado em
aparelho neste ambiente — roteiro: instalar por cima; Home limpa
v0.9.0; toque no microfone "que horas sao"; texto "pula", "qual meu
saldo", "como mando um e-mail?"; ligar wake, dizer "Ludo!" e dar
comando; interromper tocando no Ludo enquanto ele fala; "manda um
e-mail" coletando campos e confirmando; tarefa em app conferindo
parada sem progresso/sensivel; Perfil > diagnostico por subsistema.
