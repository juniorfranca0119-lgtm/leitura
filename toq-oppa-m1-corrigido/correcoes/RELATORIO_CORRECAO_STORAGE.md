# Correção A — Exclusão de fotografias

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

## Classificação: CORRIGIDO E VALIDADO (unitário/mocks; sem teste no Supabase real)

## Problema confirmado na inspeção
`deleteDoorbell()` em DoorbellManager.tsx excluía a campainha e só depois tentava
remover a foto: a cascata removia a membership e a política de Storage (escrita só
para proprietários) negaria a remoção — foto órfã, sem qualquer aviso. Caminhos
irmãos com o mesmo defeito de confirmação: `removePhoto()` limpava o vínculo antes
e ignorava o erro do Storage, informando "removida" sem confirmação; a substituição
de foto e a limpeza pós-upload também ignoravam o resultado da remoção.

## Correção
Novo módulo testável `src/lib/doorbells/delete.ts` (cliente injetável):
- `deleteDoorbellWithPhoto`: foto removida do Storage ANTES da campainha, ainda
  como proprietário; sem foto, exclui direto.
- `removeFacadePhotoConfirmed`: remoção só é confirmada se o arquivo constar da
  resposta do remove ou se a listagem da pasta confirmar a ausência (cobre retry
  e negação silenciosa por política, em que o arquivo continua presente).
- `removePhotoOnly`: Storage primeiro, depois limpa `facade_photo_path`.
- Falha no Storage: aborta, nada é excluído, mensagem diz isso, retry possível.
- Falha ao excluir a campainha após a foto removida: mensagem com o estado real
  ("foto removida, campainha continua ativa"), retry conclui confirmando a ausência.
- Membro comum: nenhuma chamada é feita. Caminho de outra campainha: recusado.
- Logs só com evento/etapa, sem ids, e-mails, caminhos ou credenciais.
- Bucket `facades` continua privado; políticas intactas; sem service_role no
  navegador (sessão do usuário); nenhuma migration.
DoorbellManager.tsx passou a usar o módulo nos três caminhos (excluir campainha,
remover foto, substituir/limpar foto no upload), exibindo a mensagem de estado real.

## Testes (unitários, mocks com estado e ordem registrada)
12 testes novos em `src/lib/doorbells/delete.test.ts`: sucesso com ordem
foto→campainha; sem foto; falha no Storage; negação silenciosa; falha na
campainha + retry; sem autorização; caminho inválido; log sem dados pessoais;
removePhotoOnly (ordem, falha Storage, falha vínculo + retry, membro comum).
Todos passando (ver EVIDENCIAS_TESTES.md). Nenhum teste no Supabase real.
