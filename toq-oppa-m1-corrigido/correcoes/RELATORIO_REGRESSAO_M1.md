# Regressão da M1 — rodada complementar

Projeto: TOQ by OPPA — M1 (NÃO aprovada; aprovação exclusiva do Senhor Jun)
Data: 2026-12-11
Base conferida: código local em ~/workspace/toq-m1/toq, commit 6e2cc9246bb5bbfa6810a0d77efe30e61f8eacb6,
idêntico (diff -rq, exit 0, excluídos node_modules/.next/.git/.env.local) à fonte do push
~/workspace/toq-m1-push/toq-oppa-m1/toq, publicado em juniorfranca0119-lgtm/leitura main
c876dc5432b8a32f11a3fd2a6a1da78a7e983eaf sob toq-oppa-m1/.
Migrations inalteradas no início e no fim: 0001 ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e;
0002 1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a.
Sem push ao GitHub, sem acesso/escrita no Supabase real, sem DDL real, sem migrations novas/alteradas,
sem deploy, sem convites, sem Google OAuth, sem M2.

## Classificação: CORRIGIDO E VALIDADO (regressão local)
- npm ci: exit 0
- npm run lint: exit 0
- npm run typecheck: exit 0 (após corrigir tipagem do fake nos testes novos)
- npm test: exit 0 — 67/67 (55 anteriores + 12 novos de exclusão), 10 arquivos
- npm run build: exit 0 (todas as rotas da M1)
F1 Opção 2, múltiplos proprietários, owner_id imutável e rotas existentes
preservados; suíte anterior integralmente verde. Sem credenciais no código/logs.
