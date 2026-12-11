# Ressalvas da M1 — rodada complementar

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

## Classificações
- Correção A (fotografias): CORRIGIDO E VALIDADO (unitário/mocks).
- Correção B (concorrência): BLOQUEADO POR NECESSIDADE DE AUTORIZAÇÃO —
  vulnerável sob concorrência; proposta de migration 0003 aguardando o Jun.
- Regressão: CORRIGIDO E VALIDADO (local).
## Ressalvas e pendências
1. Concorrência do último proprietário segue vulnerável até migration autorizada.
2. Correção A não testada no Supabase real (Storage/RLS reais); smoke autorizado
   continua pendente (criador, segundo proprietário, removido, upload/remoção).
3. Se o arquivo da foto já não existir mas o caminho constar no banco, a ausência
   é confirmada por listagem e a exclusão prossegue (comportamento intencional).
4. Pendências anteriores inalteradas: provedor Google desabilitado no Dashboard,
   alteração de papel sem policy de UPDATE, convite de membros sem decisão,
   retenção LGPD 90 dias antes do beta.
5. Repositório leitura é público; esta rodada NÃO fez push (não autorizado).
A M1 NÃO está aprovada.
