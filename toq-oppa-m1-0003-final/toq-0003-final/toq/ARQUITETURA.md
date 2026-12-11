# TOQ by OPPA — Arquitetura, Plano de Produto e Crescimento

> Documento de referência para o agente de desenvolvimento. Tudo aqui é decisão tomada, a menos que esteja em "Decisões em aberto" (seção 17).

---

## 1. Proposta de valor

**TOQ é uma campainha digital sem app e sem login para quem toca.** Uma placa com QR Code na fachada. O entregador escaneia, o morador recebe o aviso no celular (mesmo de fora de casa) e atende por resposta rápida, chat ou voz, sem que ninguém exponha número de telefone.

- **Para o morador:** nunca mais perde entrega, não precisa passar WhatsApp para estranhos, instalação grátis (cola a placa).
- **Para o entregador/visitante:** em menos de 5 segundos do scan ao toque, sem baixar nada, e recebe resposta clara ("deixe com o vizinho", "já estou descendo").
- **Pitch de uma linha:** *"Nunca mais perca uma entrega. Nunca mais passe seu telefone."*

**Público de entrada (beachhead):** casas, sobrados, vilas e prédios pequenos sem porteiro, que recebem muitas entregas (iFood, Mercado Livre, Shopee, Correios). Depois: condomínios, anfitriões de temporada, consultórios e pequenos comércios.

## 2. Princípios de engenharia

1. **Zero atrito para o visitante.** Sem app, sem cadastro, sem captcha visível no caminho feliz.
2. **O toque tem que chegar.** Confiabilidade vale mais que qualquer feature: push, reenvio, escalonamento e fallback.
3. **Privacidade por design (LGPD).** Nada de dado pessoal do morador na rota pública. Coleta mínima, retenção curta.
4. **Antiabuso desde o dia 1.** Campainha pública atrai trote e spam; rate limit, geofence e sessões efêmeras vêm no MVP.
5. **Barato de operar.** Free tier grande, voz com limite de duração, custo por morador ativo previsível.

## 3. Stack

| Camada | Escolha | Por quê |
|---|---|---|
| Front + API | **Next.js (App Router) + TypeScript** | SSR rápido na página pública, rotas de API no mesmo repo |
| Hospedagem | **Vercel** | Edge, previews, `after()` para notificar sem travar a resposta |
| Banco / Auth / Storage / Realtime | **Supabase (Postgres + RLS)** | RLS nativo, Realtime, Storage com URL assinada |
| Voz (WebRTC) | **LiveKit (Cloud)** | Já inclui TURN/SFU; evita operar coturn |
| Push | **Web Push (VAPID) via `web-push`** | PWA, sem custo por mensagem |
| Rate limit | **Upstash Redis + `@upstash/ratelimit`** | Sliding window serverless |
| Anti-bot | **Cloudflare Turnstile** | Invisível, só aparece em caso suspeito |
| Fallback de aviso | **WhatsApp Cloud API ou Twilio** (V1) | iOS push é frágil; precisa de plano B |
| Observabilidade | **Sentry + PostHog** | Erros e funil de ativação |
| Testes | **Vitest** (unidade) + **Playwright** (e2e) | |

## 4. Estrutura do repositório

```
toq/
├─ ARQUITETURA.md
├─ package.json
├─ tsconfig.json
├─ .env.example
├─ public/
│  ├─ sw.js                      # service worker (push + click)
│  └─ manifest.webmanifest       # PWA do morador
├─ supabase/
│  └─ migrations/
│     └─ 0001_init.sql           # schema + RLS + funções
└─ src/
   ├─ app/
   │  ├─ c/[code]/page.tsx       # página pública do visitante (SSR)
   │  ├─ dashboard/              # painel do morador (autenticado)
   │  │  ├─ page.tsx             # lista de campainhas / status
   │  │  ├─ rings/[id]/page.tsx  # atendimento (chat/voz)
   │  │  ├─ members/page.tsx
   │  │  └─ plate/page.tsx       # gerar/baixar placa QR
   │  └─ api/
   │     ├─ bell/ring/route.ts           # POST: visitante toca
   │     ├─ session/[id]/messages/route.ts  # GET/POST: chat (token ou membro)
   │     ├─ session/[id]/answer/route.ts    # POST: morador atende/encerra
   │     ├─ push/subscribe/route.ts      # POST: registra push do morador
   │     └─ rtc/token/route.ts           # POST: credencial de voz
   └─ lib/
      ├─ env.ts
      ├─ geo.ts                  # haversine + decisão de geofence
      ├─ geo.test.ts
      ├─ tokens.ts               # session_token (gera, hash, compara)
      ├─ ip.ts                   # IP -> hash com salt
      ├─ ratelimit.ts
      ├─ turnstile.ts
      ├─ push.ts                 # envia push para membros da campainha
      └─ supabase/
         ├─ admin.ts             # service role (só servidor)
         └─ server.ts            # cliente SSR com cookies do morador
```

> O pacote entregue contém tudo que aparece com `.ts`/`.sql`/`.js` acima, **exceto as páginas de UI e as rotas `session/*`**, que o agente implementa seguindo os contratos da seção 7.

## 5. Modelo de dados

Detalhe completo em `supabase/migrations/0001_init.sql`.

| Tabela | Função | Quem lê |
|---|---|---|
| `profiles` | Nome e telefone **privados** do morador | Só o próprio usuário |
| `doorbells` | Campainha: `short_code`, endereço, coordenadas, status, geofence | Membros |
| `doorbell_members` | Quem pode atender (`owner` / `member`) | Membros |
| `ring_events` | Cada toque (guarda **hash** do `session_token`) | Membros |
| `messages` | Chat e respostas rápidas de um toque | Membros |
| `push_subscriptions` | Endpoints push por dispositivo | Dono da assinatura |

Decisões importantes:

- **A rota pública nunca lê `doorbells` direto.** Usa a função `get_public_doorbell(code)` (lista fixa de colunas, **sem** lat/lng e **sem** dono), chamada só pelo servidor com service role.
- **Escritas de toque/chat passam sempre pela API** (service role), nunca direto do cliente. RLS dá só `select` aos membros (necessário para o Realtime do painel).
- **`status`:** `active` (notifica), `silent` (registra, não notifica) e `delivery_mode` (notifica + mostra opções de entrega ao entregador).
- **`geofence_mode`:** `soft` (padrão: sem GPS passa, marcado como "localização não verificada") ou `strict` (exige GPS dentro do raio). Padrão `soft` porque muitos entregadores negam GPS e o produto não pode travar nisso.

## 6. Fluxos

### 6.1 Toque (caminho feliz)

```
QR na fachada ─► /c/[code] (SSR busca get_public_doorbell)
   ─► visitante escolhe papel (entregador, delivery, visita, serviço) e permite GPS
   ─► POST /api/bell/ring
        ├─ rate limit (IP + campainha + cooldown 15 s)
        ├─ geofence (raio + tolerância pela precisão do GPS)
        ├─ cria ring_event (token só em hash) e devolve session_token
        └─ after(): push para todos os membros
   ─► painel do morador recebe INSERT via Realtime + push acorda o celular
   ─► morador responde: resposta rápida / chat / voz
   ─► visitante vê a resposta e conclui
```

### 6.2 Escalonamento (o toque precisa chegar)

| Tempo | Ação |
|---|---|
| T+0 s | Push para todos os dispositivos de todos os membros |
| T+20 s sem atendimento | Reenvia push (`urgency: high`, mesma `tag`) e, se configurado, fallback WhatsApp/SMS (V1) |
| T+60 s sem atendimento | `ring_events.status = 'missed'`; visitante vê "Ninguém atendeu. Deixe uma mensagem." |
| T+15 min | Sessão expira (`expires_at`); token deixa de valer |

Implementação sugerida: job agendado (Vercel Cron / Supabase `pg_cron` ou fila Upstash QStash) que varre `ring_events` em `ringing` com mais de 20 s/60 s.

### 6.3 Modo entrega

Com `status = 'delivery_mode'` e `visitor_role` em `courier`/`food_delivery`, a tela do visitante mostra botões extras: **"Deixei na porta"**, **"Preciso de assinatura"**, **"Endereço não confere"**. O morador responde com instruções pré-cadastradas (`quick_instruction`) em um toque. Isso reduz o tempo de espera do entregador, que é o que gera boca a boca entre eles.

### 6.4 Voz

1. Morador toca em "Atender por voz" → `POST /api/rtc/token` (cookie de sessão + membership) → entra na sala `ring-<ring_id>`.
2. Visitante recebe aviso de chamada → `POST /api/rtc/token` com `session_token` → entra na mesma sala.
3. Limite de **2 minutos** por chamada e áudio apenas (controla custo e abuso). O token só controla a *entrada* na sala (10 min); o corte aos 120 s é feito pelo servidor com `RoomServiceClient.deleteRoom` disparado por mensagem atrasada (ex.: Upstash QStash). O código em `/api/rtc/token` deixa isso como `TODO (M5)`.
4. Ninguém vê número de telefone de ninguém.

## 7. Contratos de API

Todas as respostas de erro: `{ "error": { "code": "STRING", "message": "pt-BR legível" } }`.

### `GET /c/[code]` (SSR)
Chama `get_public_doorbell(code)`. Retorna apenas: `title, address_line, reference_note, facade_photo_url (assinada, 1 h), status, quick_instruction, geofence_radius_m, geofence_mode`. Código inexistente → página 404 genérica (não diferenciar de "desativada").

### `POST /api/bell/ring`
Entrada:
```json
{ "short_code": "k7m2x9qa", "visitor_role": "food_delivery",
  "latitude": -1.4558, "longitude": -48.4902, "accuracy_m": 18,
  "turnstile_token": "opcional" }
```
Respostas:
- `200` `{ ring_id, session_token, expires_at, notified, location_verified }`
- `403 OUT_OF_RANGE` (**sem** devolver distância, ver seção 8), `403 LOCATION_REQUIRED` (modo strict), `403 LOW_ACCURACY`, `403 CAPTCHA_REQUIRED` (sem localização em modo soft: o front mostra o Turnstile e repete o toque com `turnstile_token`)
- `404 NOT_FOUND`, `429 RATE_LIMITED` e `429 ALREADY_RINGING` (ambos com `Retry-After`), `400 INVALID_INPUT`

### `GET|POST /api/session/[id]/messages`
Auth: header `x-session-token` (visitante) **ou** cookie de morador membro. `GET ?since=<iso>` lista; `POST { body | quick_reply_key }` envia. Limite 500 caracteres, 30 mensagens por sessão.

### `POST /api/session/[id]/answer`
Só membro. `{ action: "answered" | "dismissed" }`, registra `answered_by` e `answered_at`.

### `POST /api/push/subscribe`
Só autenticado. `{ endpoint, keys: { p256dh, auth }, user_agent? }` → upsert por `endpoint`.

### `POST /api/rtc/token`
`{ ring_id, session_token? }`. Sem `session_token` exige cookie de membro. Resposta `{ url, token, room, expires_in }`.

### Tempo real
- **Painel do morador:** Supabase Realtime `postgres_changes` em `ring_events` e `messages` (RLS garante que só membros recebem).
- **Visitante (MVP):** *polling* a cada 2 s em `GET /api/session/[id]/messages` (funciona em qualquer rede e é simples de proteger). **V1:** Realtime Broadcast em canal `ring:<ring_id>` (UUID v4 não adivinhável) com o servidor publicando.

## 8. Segurança e antiabuso

| Ameaça | Mitigação |
|---|---|
| Toque remoto / trote de longe | Geofence com raio configurável (padrão 150 m) + tolerância pela precisão do GPS (máx. 100 m); `LOW_ACCURACY` acima de 500 m |
| Triangulação das coordenadas privadas | A API **nunca** devolve a distância ao visitante (só "fora do raio"); rate limit por IP limita tentativas repetidas com pontos falsos |
| GPS falsificado | Inevitável no navegador. Defesa em profundidade: rate limit, Turnstile quando sem localização, flag "localização não verificada" visível ao morador, bloqueio por IP/campainha |
| Flood de toques | Limites: 10/min por IP, 8/min por campainha, cooldown de 15 s por IP+campainha. **Em produção, sem Redis configurado o endpoint falha fechado** |
| Enumeração de `short_code` | 8 caracteres em alfabeto de 31 símbolos (~8,5·10¹¹); respostas idênticas para inexistente/desativado; rate limit por IP |
| Vazamento de dados do morador | Rota pública só usa `get_public_doorbell` (lista fixa); lat/lng, telefone, e-mail e push nunca saem do servidor |
| Roubo de sessão de chat/voz | `session_token` de 256 bits, **só o hash** no banco, comparação em tempo constante, expira em 15 min |
| Acesso indevido ao histórico | RLS: só membros leem `ring_events`/`messages`; escrita só via API |
| Abuso de voz (custo) | Token LiveKit de 10 min, sala por toque, limite de 2 min por chamada, só áudio |
| XSS no chat | Renderizar texto puro, nunca HTML; limite de tamanho |
| IP pessoal em log | Guardar `sha256(ip + IP_HASH_SALT)`, não o IP |

Cabeçalhos: CSP restritiva, `Referrer-Policy: no-referrer` na rota `/c/*`, `Permissions-Policy: geolocation=(self), microphone=(self)`.

## 9. Notificações confiáveis

- **Android/desktop:** Web Push funciona instalado ou não, desde que o usuário permita.
- **iPhone (iOS 16.4+):** só funciona **depois de "Adicionar à Tela de Início"**. O onboarding do morador deve: detectar iOS, ensinar a instalar o PWA, só então pedir permissão e testar com um toque de teste.
- **Botão "Enviar toque de teste"** no painel, obrigatório no onboarding. A ativação só conta quando o teste chega.
- **Limpeza:** subscriptions que respondem 404/410 são apagadas automaticamente (`lib/push.ts`).
- **Fallback (V1):** WhatsApp/SMS quando o morador tem telefone cadastrado e o push não foi confirmado em 20 s. Telefone só no servidor, nunca exposto.
- **Anti-fadiga:** notificação com `tag` por toque (reenvio substitui, não empilha).

## 10. LGPD

- **Base legal:** execução do serviço contratado (morador) e legítimo interesse (visitante, dado mínimo e efêmero).
- **Visitante:** não há cadastro; guardamos hash de IP, papel, distância e (opcional) mensagens. Aviso curto na página pública.
- **Retenção:** `ring_events` e `messages` apagados após **90 dias** (job `pg_cron`, ver comentário no SQL). Configurável por plano.
- **Direitos do titular:** exportar e excluir conta pelo painel; exclusão apaga campainhas, membros, histórico e assinaturas push.
- **Foto da fachada:** bucket privado, URL assinada de 1 h, o morador decide se publica.
- **Operador/Controlador:** definir em contrato (OPPA como controladora dos dados do morador). Revisar com advogado antes do lançamento.

## 11. Observabilidade

- **Sentry** em API e front. **PostHog** com eventos: `qr_scanned`, `ring_attempted`, `ring_blocked_geofence`, `ring_created`, `push_sent`, `push_failed`, `ring_answered`, `ring_missed`, `voice_started`.
- **Métrica-chave de saúde:** latência `ring_created → push entregue` (p95 < 3 s) e `ring_created → answered` (mediana < 20 s).
- Alerta quando taxa de `push_failed` > 5 % em 15 min.

## 12. Ordem de implementação (marcos)

| Marco | Entrega | Pronto quando |
|---|---|---|
| **M0** | Repo, Supabase, envs, CI (lint+typecheck+vitest) | `npm run build` verde no CI |
| **M1** | Auth (magic link/Google), CRUD de campainha, foto, membros | Morador cria campainha e obtém `short_code` |
| **M2** | Página pública `/c/[code]` + `POST /api/bell/ring` + geofence + painel em tempo real | Toque aparece no painel em < 2 s |
| **M3** | PWA, service worker, push, onboarding iOS, toque de teste | Push chega com tela bloqueada (Android e iPhone) |
| **M4** | Chat, respostas rápidas, escalonamento e `missed` | Fluxo completo sem voz |
| **M5** | Voz com LiveKit (limite 2 min, só áudio) | Chamada conecta em 4G e Wi-Fi restrito e é encerrada pelo servidor aos 120 s |
| **M6** | Gerador de placa (PNG/PDF com QR + marca) e modo entrega | Placa imprimível A6 e adesivo |
| **M7** | Hardening: Turnstile, e2e, CSP, LGPD (exportar/excluir), carga | Checklist da seção 14 aprovado |
| **M8** | Beta fechado (50 casas) | Metas da seção 13.5 |

## 13. Go-to-market: como "estourar"

### 13.1 Wedge
**Entrega.** É frequente, dolorosa para os dois lados e mensurável. O morador entende o valor em 10 segundos ("perdi um pacote"). Casa sem interfone, campainha quebrada ou prédio sem porteiro 24 h é o alvo.

### 13.2 Loops de crescimento (o produto se vende sozinho)
1. **A placa é o outdoor.** Cada placa na fachada exibe "TOQ by OPPA" + QR. Entregadores veem a marca dezenas de vezes por dia.
2. **O visitante vira morador.** Rodapé discreto da página pública: *"Quer um TOQ na sua casa? Grátis."* (sem atrapalhar o toque).
3. **Indicação entre vizinhos.** "Indique 3 vizinhos e ganhe uma placa premium". Valor claro, custo baixo.
4. **Condomínio como multiplicador.** Um síndico ativa 50 a 300 unidades de uma vez.

### 13.3 Canais de aquisição (ordem de teste)
1. **Pilotos hiperlocais:** 1 bairro / 1 vila / 1 condomínio de casas. Instalação presencial das placas.
2. **Síndicos e administradoras de condomínio:** pacote por unidade.
3. **Imobiliárias e anfitriões de temporada:** placa entregue na assinatura do contrato / check-in sem chave.
4. **Grupos de WhatsApp de bairro e de entregadores:** conteúdo curto ("como não perder encomenda").
5. **Kit na loja online** (Mercado Livre/Shopee/site OPPA): placa + adesivo, margem de hardware.
6. **Conteúdo:** vídeos de antes/depois, "pacote roubado", casa organizada.

### 13.4 Monetização (hipóteses a validar no beta, não preços finais)
| Plano | Para quem | Inclui |
|---|---|---|
| **Grátis** | Morador | 1 campainha, 2 membros, push, respostas rápidas, histórico 7 dias |
| **Plus** | Família / pequeno negócio | Membros ilimitados, voz, histórico 90 dias, fallback WhatsApp, placa personalizada |
| **Condomínio** | Síndico/administradora | Preço por unidade/mês, painel do síndico, visitantes pré-autorizados, relatórios |
| **Hardware** | Todos | Placas e adesivos (margem) |

### 13.5 Métricas e metas do beta (50 casas, 30 dias)
- **Ativação:** ≥ 70 % com placa instalada e toque de teste recebido em 48 h.
- **Uso real:** ≥ 60 % das casas com ≥ 1 toque real em 30 dias.
- **Qualidade:** mediana toque→resposta < 20 s; ≥ 85 % dos toques atendidos.
- **Retenção:** ≥ 80 % de casas ativas na semana 4.
- **Viralidade:** fator k ≥ 0,3 (indicações aceitas por casa ativa).
- **Sinal de produto:** ≥ 40 % dos moradores dizem que ficariam "muito decepcionados" sem o TOQ.

## 14. Checklist de aceite do MVP

- [ ] Rota pública não devolve lat/lng, e-mail, telefone ou assinaturas push (teste automatizado).
- [ ] RLS testada: usuário A não lê nada da campainha de B (teste com dois usuários).
- [ ] Toque fora do raio é rejeitado; sem GPS em modo `strict` é rejeitado; em `soft` passa marcado.
- [ ] Rate limit efetivo (teste de carga simples) e falha fechada sem Redis em produção.
- [ ] `session_token` nunca aparece em log nem no banco (só hash).
- [ ] Push chega com tela bloqueada em Android e iPhone (PWA instalado).
- [ ] Toque expira em 15 min; token expirado é recusado em chat e voz.
- [ ] Exportar/excluir conta funcional.
- [ ] Lighthouse PWA ≥ 90 e página pública < 1,5 s em 4G.

## 15. Riscos principais

| Risco | Plano |
|---|---|
| Push no iPhone exige PWA instalado | Onboarding guiado + toque de teste + fallback WhatsApp |
| GPS é falsificável/impreciso | Defesa em camadas; não vender como "segurança forte" |
| Trote e spam | Rate limit, Turnstile, bloqueio, modo silencioso |
| Custo de voz | Limite de 2 min, só áudio, voz em plano pago |
| Dependência de internet do morador | Mensagem clara ao visitante ("ninguém atendeu") + fallback |
| Privacidade da fachada/endereço | Bucket privado, morador controla o que exibe |

## 16. Variáveis de ambiente
Ver `.env.example`.

## 17. Decisões em aberto

1. **Provedor de voz:** LiveKit (recomendado) vs Daily vs Twilio. Muda só `lib` e `/api/rtc/token`.
2. **Login do morador:** magic link + Google (recomendado) vs telefone/OTP (custo de SMS).
3. **Fallback de aviso:** WhatsApp Cloud API (barato, exige templates) vs Twilio SMS.
4. **Endereço exibido ao visitante:** completo vs apenas número/referência (privacidade). O campo `address_line` é livre; o morador decide.
5. **App nativo:** só se o PWA no iPhone se mostrar insuficiente no beta (Capacitor reaproveita o código).
