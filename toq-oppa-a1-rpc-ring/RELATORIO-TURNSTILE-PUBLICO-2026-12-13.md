# TOQ by OPPA — Turnstile na página pública

Data: 13/12/2026. Pacote novo a partir de `toq-oppa-pagina-publica/`, sem commit em `main` e sem deploy.

## Implementado

- `TurnstileWidget.tsx`: carrega o script oficial da Cloudflare em modo explícito somente quando `NEXT_PUBLIC_TURNSTILE_SITE_KEY` está configurada; captura token, expiração e erro.
- `RingButton.tsx`: envia `turnstile_token` para `/api/bell/ring` quando presente. A validação no servidor já existia em `src/lib/turnstile.ts`.
- Sem site key (dev local), o widget não aparece e o fluxo anterior é preservado.

## Validação local

- `npm ci --ignore-scripts`, lint, typecheck e build: exit 0.
- Testes: **206/206 em 22 arquivos**, exit 0. Rota `/c/[code]` no build.

## Ressalvas

- Não testado com site key/secret reais da Cloudflare nesta etapa; configurar `NEXT_PUBLIC_TURNSTILE_SITE_KEY` e `TURNSTILE_SECRET_KEY` no ambiente antes da exposição pública.
- A1 permanece. Sem commit em `main`/deploy.

Situação: **APTO COM RESSALVAS**.
