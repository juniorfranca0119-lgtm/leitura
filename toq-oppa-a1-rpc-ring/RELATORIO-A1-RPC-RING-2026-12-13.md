# TOQ by OPPA — Correção do achado A1

Data: 13/12/2026. Pacote novo a partir de `toq-oppa-turnstile-publico/`, sem commit em `main`, sem deploy e **sem aplicar migration**.

## Correção preparada

- Nova candidata `supabase/migrations/0005_ring_doorbell_rpc.sql` (35 linhas, SHA-256 `f1574cbeef03f9eb00c22fb372ef69f93cf19e0b12cfb15e2c53030efa8b36bc`): RPC `get_doorbell_for_ring(p_code)`, `security definer`, `search_path=''`, EXECUTE somente `service_role`.
- `/api/bell/ring` não consulta mais `doorbells` direto; usa somente a RPC. Coordenadas continuam só no servidor para geofence e nunca são retornadas.

## Validação local

- `npm ci --ignore-scripts`, lint, typecheck e build: exit 0.
- Testes: **206/206 em 22 arquivos**, exit 0.

## Pendência para concluir o A1 no dev

A 0005 ainda **não foi aplicada**. Sem ela, o código novo não deve ir para ambiente real. Aplicação somente no dev exige autorização expressa separada do Senhor Jun, com pré/pós-checagens e teste temporário com limpeza.

Situação: **APTO COM RESSALVAS** (correção preparada; aplicação pendente de autorização).
