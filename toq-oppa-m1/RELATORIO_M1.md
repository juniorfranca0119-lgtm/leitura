# Relatório técnico — M1 do TOQ by OPPA

**Autorização:** Senhor Jun, 11/12/2026 — M1 autorizada para implementação.
**Data da implementação:** 2026-12-11.
**Base:** cópia de `~/workspace/toq-env-local/toq` para `~/workspace/toq-m1/toq`
(sem `node_modules`, `.next`, `.env.local`, `tsconfig.tsbuildinfo`, `next-env.d.ts`).
A base original não foi modificada.
**Veredito de implementação:** concluída com ressalvas (seção 7).
**Este relatório NÃO declara a M1 aprovada.** A M1 somente será considerada
aprovada após análise deste relatório e autorização formal do Senhor Jun.

> Nota sobre a base: a cópia de `toq-env-local` trazia a 0001 antiga
> (SHA-256 `76c437e9…db75`, pré-revisão). Ela foi substituída, sem alteração
> de conteúdo, pela 0001 Revisão 2 congelada e aplicada no dev
> (`ef4a92f4…34e`), e a 0002 final aplicada foi copiada para o pacote.
> Nenhum arquivo `src/` existente foi modificado (diff confirma: só arquivos
> novos + `.gitignore`); as rotas `/api/bell/ring`, `/api/push/subscribe` e
> `/api/rtc/token` estão intactas.

## 1. Escopo implementado

- **Autenticação:** página `/login` com Magic Link (`signInWithOtp`, link por
  e-mail) e botão Google (`signInWithOAuth`, provider `google`); rota
  `/auth/callback` trocando `code` por sessão via `@supabase/ssr`, com
  destino pós-login validado contra open redirect (`safeNextPath`);
  `src/middleware.ts` renovando a sessão e protegendo `/dashboard/*`
  (sem sessão → `/login?next=…`); logout no painel.
- **Dashboard do proprietário** (`/dashboard`): lista das campainhas do
  usuário via memberships/RLS, com título, endereço público, status
  (Ativa/Silenciosa/Modo entrega), papel (Proprietário/Membro) e
  `short_code`. A consulta da lista **não seleciona lat/lng**.
- **Criação** (`/dashboard/doorbells/new`): formulário completo (título,
  endereço público configurável, referência, instrução rápida, status,
  coordenadas privadas, raio 30–500 m, modo soft/strict) usando o fluxo F1
  da seção 3.
- **Gerenciamento/edição** (`/dashboard/doorbells/[id]`): edição dos mesmos
  campos por proprietário (contagem exata de linhas; sem `.select()` após
  UPDATE), exclusão da campainha por proprietário com confirmação e remoção
  do objeto da foto. Membro sem papel de proprietário vê a campainha, mas
  não os formulários de edição.
- **Membros:** lista de proprietários/membros (papel + identificação mínima;
  sem e-mail/telefone de terceiros — `profiles` só é legível pelo próprio
  usuário), remoção por proprietário, saída do próprio usuário, proteção do
  último proprietário com mensagem clara, múltiplos proprietários
  preservados. Convite por e-mail/link **não** implementado (decisão
  pendente). Alteração de papel **não** implementada: não há policy de
  UPDATE em `doorbell_members` nas migrations congeladas e criar migration
  não está autorizado.
- **Foto da fachada:** upload/substituição/remoção no bucket privado
  `facades`, caminho validado `<doorbell_id>/facade-<timestamp>.<ext>`,
  somente JPEG/PNG/WebP até 5 MB, escrita apenas por proprietário (políticas
  Storage), exibição por URL assinada de 1 h gerada no servidor com a sessão
  do membro; caminho de outra campainha é recusado antes de assinar.
- **UI:** Next.js App Router, pt-BR, responsiva, labels associados, foco
  visível, mensagens de erro/status com `role="alert"/"status"`. Nenhuma
  dependência nova.

## 2. Arquivos criados/modificados

Criados (código): `src/middleware.ts`, `src/app/layout.tsx`,
`src/app/page.tsx`, `src/app/globals.css`, `src/app/login/page.tsx`,
`src/app/login/LoginForm.tsx`, `src/app/auth/callback/route.ts`,
`src/app/dashboard/page.tsx`, `src/app/dashboard/LogoutButton.tsx`,
`src/app/dashboard/doorbells/DoorbellForm.tsx`,
`src/app/dashboard/doorbells/new/page.tsx`,
`src/app/dashboard/doorbells/[id]/page.tsx`,
`src/app/dashboard/doorbells/[id]/DoorbellManager.tsx`,
`src/lib/supabase/client.ts`, `src/lib/auth/redirect.ts`,
`src/lib/doorbells/validation.ts`, `src/lib/doorbells/create.ts`,
`src/lib/doorbells/members.ts`, `src/lib/doorbells/photo.ts`.

Criados (testes): `src/lib/doorbells/create.test.ts`,
`src/lib/doorbells/members.test.ts`, `src/lib/doorbells/photo.test.ts`,
`src/lib/doorbells/validation.test.ts`, `src/lib/auth/redirect.test.ts`,
`src/lib/security.test.ts`.

Modificados: `.gitignore` (acrescentados `next-env.d.ts` e
`tsconfig.tsbuildinfo`; já cobria `.env.local`, `node_modules/`, `.next/`).
Pacote: `supabase/migrations/0001_init.sql` substituída pela Revisão 2
congelada e `supabase/migrations/0002_security_hardening.sql` acrescentada,
ambas byte a byte (hashes na seção 6). Nenhum outro arquivo existente foi
alterado.

## 3. Regra F1 (Opção 2) — como foi implementada

Módulo testável `src/lib/doorbells/create.ts`, cliente injetável:

1. UUID gerado pelo cliente uma única vez por submissão
   (`useRef` + `crypto.randomUUID()` na página de criação; retries do mesmo
   formulário reutilizam o mesmo id).
2. INSERT em `doorbells` **sem** `.select()`/RETURNING.
3. SELECT separado pelo UUID após o trigger criar a membership; o
   `short_code` vem desse SELECT.
4. Colisão de `short_code` (unique): retry com o mesmo id, até 3 tentativas.
5. Conflito de PK (dupla submissão/retry): tratado como "já criada", segue
   para o SELECT.
6. Erro ambíguo de rede no INSERT: SELECT pelo id antes de qualquer novo
   INSERT; só repete o INSERT (mesmo id) se o registro não existir.
7. INSERT ok mas SELECT vazio: estado "criada, mas não carregada", com botão
   "Tentar carregar novamente" (só SELECT) e link para a lista; nunca apaga
   automaticamente.
8. Erro definitivo (RLS/validação): sem retry cego, mensagem legível.

`doorbells_select_member` não foi alterada e nenhuma exceção por `owner_id`
foi criada. UPDATE/DELETE também usam contagem exata sem RETURNING, por
precaução equivalente.

## 4. Testes e validação (evidências)

Executado em `~/workspace/toq-m1/toq`, Node/npm locais, sem rede para o
Supabase real e sem escrever nada no projeto real:

| Comando | Resultado | Exit code |
|---|---|---:|
| `npm ci` | 412 pacotes instalados | 0 |
| `npm run lint` | sem achados | 0 |
| `npm run typecheck` | sem erros | 0 |
| `npm test` | **9 arquivos, 55/55 testes** (28 pré-existentes + 27 novos) | 0 |
| `npm run build` | Next.js 15.5.29, rotas `/`, `/login`, `/auth/callback`, `/dashboard`, `/dashboard/doorbells/new`, `/dashboard/doorbells/[id]` e as 3 rotas API existentes | 0 |

Testes novos (27): F1 (9 — insert sem RETURNING, colisão de short_code com
mesmo id e limite de 3, conflito de PK, erro ambíguo com SELECT prévio,
criada-mas-não-carregada, erro RLS sem retry, validação local); membros (6 —
último proprietário, múltiplos donos, quem pode remover quem, 0 linhas da
RLS virando bloqueio, bloqueio local sem chamar o banco); foto (4 — tipo/
tamanho, caminho, traversal/outra campainha, signed URL curta); validação
de formulário (3, incluindo lista sem lat/lng); redirect seguro (2);
segurança (3, seção 5). Todos com mocks, sem rede real.

**Smoke local** (build de produção, `next start`, sem credenciais reais):
`/` 200, `/login` 200 com aviso de configuração ausente, `/dashboard` 307
para `/login?next=%2Fdashboard`, `/dashboard/doorbells/new` 307 para o
login. **Não testado contra o Supabase real:** login real (Magic
Link/Google), criação/edição reais, upload real e leitura por signed URL —
isso exigiria escrever dados no dev, fora dos limites desta etapa; fica para
smoke test autorizado com usuário de teste.

## 5. Auditoria RLS e segurança (o que foi verificado)

- **RLS como autoridade:** todo o CRUD do painel usa cliente com Publishable
  Key (navegador) ou cliente SSR com cookies do morador; nenhuma rota nova
  usa `service_role`. Políticas conferidas na 0001 revisada: leitura só de
  membros, escrita de campainha só de proprietários, remoção de membro com
  proteção do último dono (A1), Storage com leitura de membros e escrita só
  de proprietários, caminho com cast seguro (A2).
- **`service_role` fora do frontend:** teste automatizado
  (`src/lib/security.test.ts`) falha se qualquer arquivo `'use client'`
  citar `service_role`/`SERVICE_ROLE`, importar o cliente admin ou o
  `env.ts` server-only; cliente do navegador usa só
  `NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY`. Grep manual confirmou o mesmo.
- **Dados privados:** lista do painel não seleciona lat/lng; coordenadas só
  aparecem no formulário de edição do próprio proprietário/membro; membros
  são exibidos sem e-mail/telefone (só "Você" ou prefixo do id); telefone de
  `profiles` nunca é consultado na M1.
- **Storage:** bucket privado, caminho derivado do id vindo do banco e
  validado por regex de UUID + formato; signed URL de 3600 s gerada no
  servidor; troca de foto apaga o objeto anterior; exclusão da campainha
  tenta remover o objeto (falha de limpeza não recria a campainha).
- **Auth:** callback só aceita caminho interno (`//host`, URL absoluta e
  barra invertida são recusados, com testes); middleware protege
  `/dashboard/*`; sem configuração, o painel redireciona ao login com aviso,
  sem expor erro interno.
- **Segredos no pacote:** ZIP gerado via `git archive` do commit; verificado
  sem `.env.local`, `node_modules` ou `.next`; `git grep` sem literais de
  chave (`sb_publishable_`, `sb_secret_`, JWT).

## 6. Migrations congeladas e rastreabilidade

SHA-256 conferidos no início e no fim, inalterados:

- `supabase/migrations/0001_init.sql` (Revisão 2):
  `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
- `supabase/migrations/0002_security_hardening.sql` (final, aplicada no dev
  como `20261211165409_security_hardening`):
  `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`

- **Git local:** repositório inicializado em `~/workspace/toq-m1/toq`,
  branch `main`, commit inicial da M1
  `6e2cc9246bb5bbfa6810a0d77efe30e61f8eacb6`
  ("M1: auth, dashboard, campainhas, membros e foto da fachada").
  **Nenhum push foi feito** (não autorizado nesta etapa).
- **ZIP:** `~/workspace/toq-oppa-m1.zip`, 130.901 bytes, 75 entradas sob
  `toq/`, SHA-256
  `0d4ead630be52885e8b7cf51571b95860ea6c0a073510a5cc76f68f687106fb5`,
  verificado sem `.env.local`, `node_modules`, `.next` e sem segredos.

## 7. Pendências e riscos

1. **Provedor Google:** registros indicam apenas o provedor Email habilitado
   no Supabase dev. O botão/fluxo Google está implementado no código, mas a
   habilitação do provedor Google (e das redirect URLs) no Dashboard é
   pendência de configuração — não alterada nesta etapa, por limite da
   autorização. Até lá, o login funcional é o Magic Link.
2. **Alteração de papel de membro:** impossível via RLS atual (sem policy de
   UPDATE em `doorbell_members`). Promover/rebaixar exige decisão + migration
   futura autorizada, ou fluxo de remover e readicionar (que depende do
   convite). A UI informa a limitação.
3. **Convite de membros:** não implementado, aguardando decisão específica
   do Senhor Jun (e-mail, link/token ou outro mecanismo). Hoje não há como
   adicionar um segundo proprietário/membro pela UI.
4. **Smoke test real pendente:** fluxo completo contra `toq-by-oppa-dev`
   (criador, segundo proprietário, usuário removido, upload/signed URL,
   UPDATE/DELETE com contagem) ainda não executado, por proibição de inserir
   dados reais nesta etapa. Recomendado como próximo passo autorizado.
5. **Divergências da base aplicada** registradas na auditoria pós-0002
   (definições aplicadas não byte-idênticas aos arquivos congelados, com
   comportamento equivalente/mais restrito nos itens verificados, ex.:
   `members_insert_owner` mais restrita). A aplicação não depende de nomes
   de trigger nem dessas definições internas.
6. **Pendências herdadas, fora do escopo da M1:** retenção LGPD de 90 dias
   (A3) antes do beta, Turnstile na interface pública, placa QR (M6),
   página pública do visitante (M2), push/onboarding (M3).
7. **Coordenadas digitadas manualmente** no formulário (sem mapa/GPS nesta
   etapa); erro de digitação afeta a cerca geográfica — avaliar captura por
   geolocalização do navegador em etapa futura.

## 8. O que não foi feito (limites respeitados)

Nenhuma migration nova, nenhum DDL, nenhuma alteração de configuração de
segurança do Supabase, nenhum deploy, nenhuma operação real ativada, nenhuma
alteração nas migrations congeladas, nenhum dado real de usuário inserido ou
excluído, nenhum convite de membros, nenhum push para o GitHub.

**Aguardando análise deste relatório e autorização formal do Senhor Jun.**
A M1 não está declarada aprovada.
