# TOQ by OPPA — Ajuste final da validação do Content-Type

**Classificação: CORRIGIDA E VALIDADA** (testes com mocks de dependências externas; nenhum acesso ao Supabase real).

**M1 continua NÃO APROVADA. A migration 0003 continua candidata, NÃO APROVADA e NÃO APLICADA.** A aprovação final permanece exclusivamente com o senhor Jun.

- Base: commit `2ef15219ce87a175bf8b67948ad1b326b5317d77` do repositório `juniorfranca0119-lgtm/leitura`, pasta `toq-oppa-m1-json-malformado/` (código local `569229c`).
- Commit local desta correção: `24b6e58` (publicação no GitHub pelo agente principal).
- Arquivos alterados: 2 (`+172/−4`, diff completo em `DIFF.txt`):
  - `toq/src/app/api/account/cancel-preparation/route.ts`
  - `toq/src/app/api/account/cancel-content-type.test.ts` (novo)

## 1. Correção MIME

Problema: a validação anterior,

```ts
contentType.startsWith('application/json') || contentType.includes('+json')
```

aceitava indevidamente tipos como `application/jsonp` (prefixo) e qualquer
cabeçalho contendo `+json` em qualquer posição.

Correção: nova função `isJsonContentType()` em
`cancel-preparation/route.ts`, com verificação estrita do tipo MIME antes
dos parâmetros:

- O cabeçalho é dividido em tipo MIME e parâmetros pelo `;`.
- O tipo MIME deve ser exatamente `application/json`, ou um tipo válido
  cujo subtipo termine em `+json` com base não vazia
  (ex.: `application/problem+json`).
- Tipo e subtipo devem ser tokens MIME válidos (tchar, RFC 9110), com
  exatamente uma `/`; espaços ao redor da `/` são rejeitados.
- A comparação é case-insensitive; espaços ao redor do `;` são tolerados.
- Parâmetros, quando presentes, devem ser `nome=valor` bem-formados
  (ex.: `charset=utf-8`); parâmetro sem `=`, sem nome ou sem valor é
  rejeitado.
- Rejeitados: `application/jsonp`, `text/json`, `application/xml`,
  `application/+json`, `application/json+extra`, tipos sem `/`, com `/`
  duplicada, vazios ou malformados.

Comportamento já aprovado preservado: corpo vazio continua equivalente a
`{}`; corpo com conteúdo exige Content-Type JSON válido; JSON malformado
retorna HTTP 400; nenhuma RPC é executada nos casos inválidos;
autenticação (401 antes da leitura do corpo), schema estrito e respostas
públicas permanecem inalterados, sem vazamento de mensagens internas,
SQL, UUIDs ou tokens.

Preservados sem alteração: DTOs, autenticação, proteção do último
proprietário, F1 — Opção 2, retry/backoff, Storage, sanitização de
telefones, demais rotas e as migrations 0001, 0002 e 0003 candidata.
Nenhum DDL, deploy, exclusão real, expiração de 72 horas, convites,
alteração de papéis, Google OAuth ou M2.

## 2. Evidências dos testes

Novos **9 testes** em `cancel-content-type.test.ts`, invocando o handler
HTTP real `POST /api/account/cancel-preparation` com apenas sessão, RPCs e
Auth Admin API simulados (spy na RPC de cancelamento), verificando status
HTTP, JSON efetivamente retornado, contagem de chamadas à RPC e ausência
de `doorbell_id`, `successor_user_id`, `user_id`, UUIDs e `service_role`
nas respostas:

| Caso | Resultado |
| --- | --- |
| `application/json` | 200, RPC chamada 1 vez |
| `application/json; charset=utf-8` | 200, RPC chamada 1 vez |
| `application/problem+json` | 200, RPC chamada 1 vez |
| `Application/JSON ; Charset=UTF-8` | 200, RPC chamada 1 vez |
| `application/jsonp` | 400, RPC não chamada |
| `text/json` | 400, RPC não chamada |
| `application/xml` | 400, RPC não chamada |
| Tipos malformados (10 variantes: sem `/`, `/` duplicada, `application/+json`, `application/json+extra`, parâmetro sem valor/nome, espaços ao redor da `/`, etc.) | 400, RPC não chamada |
| JSON malformado com `application/json` e com `application/problem+json` (reconfirmação) | 400, RPC não chamada |

Os 11 testes anteriores de JSON malformado (`cancel-json-malformado.test.ts`)
continuam passando, incluindo corpo vazio, idempotência, 401, 503 e 500.

Testes com mocks **não** são testes no Supabase real; nenhum acesso ao
projeto real foi feito nesta rodada. As suítes isoladas PostgreSQL 17.12
não foram reexecutadas nesta correção pontual (migrations inalteradas por
hash); as evidências anteriores permanecem preservadas em `testes/`.

## 3. Regressão

Executada em `toq/` sobre o commit local `24b6e58`:

| Comando | Exit code | Resultado |
| --- | --- | --- |
| `npm ci` | 0 | dependências instaladas |
| `npm run lint` | 0 | sem erros |
| `npm run typecheck` | 0 | sem erros |
| `npm test` | 0 | **200/200 testes** (191 anteriores + 9 novos), 20 arquivos |
| `npm run build` | 0 | build concluído |

## 4. Hashes das migrations (inalterados, início e fim)

- 0001 `0001_init.sql`: `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
- 0002 `0002_security_hardening.sql`: `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`
- 0003 candidata `0003_security_last_owner.sql`: `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6`

## 5. Pacote e integridade

- `SHA256SUMS.txt`: manifesto sem auto-entrada, com hashes reais de todos
  os arquivos do pacote.
- `verificar_sha256.py`: verificador automático (formato, auto-entrada,
  arquivos ausentes/extras/duplicados, caminhos inválidos, hashes
  divergentes), executado no pacote e sobre o ZIP extraído.
- ZIP limpo `toq-oppa-m1-content-type.zip`, sem credenciais, `.env.local`,
  caches, `__pycache__`, `.pyc`, `node_modules` ou `.next`.
- `DIFF.txt`: diff completo em relação ao commit-base.

## 6. Ressalvas e pendências

- Auditoria e aprovação final: exclusivamente do senhor Jun. M1 **não**
  aprovada; migration 0003 **não** aprovada e **não** aplicada.
- Publicação do novo commit no GitHub: agente principal, mantendo a pasta
  da versão anterior intacta.
- Pendências anteriores inalteradas: decisão e eventual aplicação da
  0003, expiração de 72 horas da preparação abandonada, interface de
  exclusão de conta, Google OAuth, convites, alteração de papéis, LGPD
  (retenção de 90 dias) e smoke test real autorizado no Supabase dev.
- Validação real (Supabase) desta rota continua pendente de autorização;
  a evidência atual é de handler real com dependências externas simuladas.
