# TOQ by OPPA — Página pública /c/[code]

Data: 13/12/2026. Pacote novo a partir de `toq-oppa-m1-aprovada-ressalvas/`, sem commit em `main` e sem deploy.

## Implementado

- `src/app/c/[code]/page.tsx`: busca somente via RPC `get_public_doorbell(p_code)` no servidor; código inválido/inexistente mostra resposta genérica.
- `src/app/c/[code]/RingButton.tsx`: toca via `/api/bell/ring`, papel `visitor` ou `courier`, localização opcional do navegador quando permitida.
- `src/lib/public-doorbell.ts`: DTO público sem UUID, caminho interno da foto ou raio de geofence.
- `src/lib/public-doorbell.test.ts`: 2 testes novos.

## Validação local (mocks/unitários + build, não Supabase real)

- `npm ci --ignore-scripts`: exit 0
- lint: exit 0; typecheck: exit 0
- testes: **206/206 em 22 arquivos**, exit 0
- build: exit 0, rota dinâmica `/c/[code]` presente

## Ressalvas

- A1 permanece: `/api/bell/ring` ainda consulta `doorbells` direto via service_role para lat/lng.
- Turnstile na interface ainda não integrado; sem localização em modo soft, o servidor pode exigir CAPTCHA.
- Chat/áudio do visitante e foto pública da fachada não fazem parte desta etapa.
- Sem teste real no dev nesta etapa; requer autorização própria.
