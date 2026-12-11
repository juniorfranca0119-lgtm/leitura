# Ressalva 2 — Sanitização de telefones em títulos de campainha

Projeto: TOQ by OPPA — M1 (NÃO aprovada; 0003 candidata não aprovada nem aplicada)
Base: commit `c4767f4051e68d87154356c1e960cb6752877a75` do leitura, pasta `toq-oppa-m1-dto-final-v2/`
Data: 2026-12-11

## Classificação: CORRIGIDA E VALIDADA (unitário + integração no DTO/JSON)

## Problema

`safeDoorbellTitle()` em `src/lib/account/delete-account.ts` só neutralizava títulos com 9 ou mais dígitos, expondo telefone fixo brasileiro de 8 dígitos (ex.: "Casa 3232-1234") no DTO de exclusão de conta.

## Regra nova (conservadora)

Qualquer título com **8 ou mais dígitos no total** é neutralizado para o rótulo neutro `Campainha`, em qualquer formato:

- fixo de 8 dígitos, com ou sem separador (`32321234`, `3232-1234`, `3232 1234`, `3232.1234`);
- celular de 9 dígitos (`98888-7777`);
- com DDD (`(91) 3232-1234`, `91 3232-1234`, `91-3232-1234`);
- prefixo internacional (`+55 91 3232-1234`, `+55 (91) 98888-7777`, `0055 ...`);
- embutido em texto maior (`Casa 3232-1234`, `Ligar (91) 3232-1234`, `Portão +55 91 98888-7777`);
- dígitos espaçados (`Casa 3 2 3 2 1 2 3 4`).

Em dúvida, prefere-se o título neutro: um título com 8+ dígitos que não seja telefone (CEP, data) também é neutralizado **somente neste DTO**; o dado original no banco não é modificado. UUID, e-mail, URL, caracteres de controle, vazio/nulo e texto com mais de 120 caracteres continuam neutralizados, como antes.

Fronteira preservada: títulos comuns com poucos dígitos passam intactos — `Casa`, `Entrada`, `Portão`, `Residência`, `Casa 2`, `Bloco 3`, `Apartamento 101`, `Casa da Maria`, `Sítio Boa Vista`.

A função passou a ser exportada (`export function safeDoorbellTitle`) apenas para teste direto; continua em módulo `server-only`.

## Testes

Novo `toq/src/lib/account/title-sanitization.test.ts` (28 testes): 17 formatos telefônicos neutralizados, 9 títulos comuns preservados, UUID/e-mail/URL/vazio/nulo/longo neutralizados e integração no DTO com serialização `JSON.stringify` do payload final provando que nenhum telefone de título é serializado. Os testes de handlers HTTP também exercitam título com fixo de 8 dígitos e com celular nas respostas reais das rotas.

## Limites

A sanitização protege este DTO; não altera dados armazenados nem outros fluxos de exibição de título fora do escopo autorizado.
