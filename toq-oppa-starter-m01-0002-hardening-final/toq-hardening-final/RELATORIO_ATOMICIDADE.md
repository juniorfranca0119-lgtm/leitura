# TOQ by OPPA — Ponto 3: aplicação atômica da migration 0002 final

## Identificação

- Migration final: `supabase/migrations/0002_security_hardening.sql`
  neste pacote, 461 linhas — SHA-256
  `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`.
- A migration **não contém `BEGIN`/`COMMIT`** — deliberadamente.
  Este relatório justifica e demonstra por quê, e define o
  procedimento de aplicação que garante atomicidade integral,
  incluindo o registro no histórico.

## 1. Inventário de instruções

O arquivo contém 47 instruções (validação estática,
`testes/validacao_estatica.txt`), todas transacionais no PostgreSQL:

| Tipo | Qtd. | Transacional? |
|---|---:|---|
| `CREATE SCHEMA IF NOT EXISTS` (`private`, `extensions`) | 2 | Sim |
| `REVOKE ALL ON SCHEMA` | 1 | Sim |
| `ALTER FUNCTION ... SET SCHEMA` | 10 | Sim |
| `CREATE OR REPLACE FUNCTION` | 11 | Sim |
| `REVOKE ALL ON FUNCTION` | 11 | Sim |
| `GRANT EXECUTE ON FUNCTION` | 7 | Sim |
| `ALTER DEFAULT PRIVILEGES` | 4 | Sim |
| `BEGIN`/`COMMIT`/`ROLLBACK` no arquivo | 0 | — |

Nenhuma instrução exige execução fora de transação: não há
`CREATE INDEX CONCURRENTLY`, `REINDEX CONCURRENTLY`,
`ALTER TYPE ... ADD VALUE`, `VACUUM`, `CLUSTER` ou `DISCARD`
(verificado estaticamente no teste A0, removidos comentários e
corpos de função). DDL no PostgreSQL é transacional: schema,
funções, ACLs e default privileges criados/alterados numa transação
só se tornam permanentes no `COMMIT` e são integralmente desfeitos
num `ROLLBACK`, incluindo a movimentação de funções entre schemas.

## 2. Métodos de aplicação e atomicidade

### 2.1 Recomendado: `supabase db push` (CLI)

A CLI do Supabase aplica cada arquivo de migration **dentro de uma
transação** (BEGIN/COMMIT do runner) e registra a versão em
`supabase_migrations.schema_migrations` como parte desse processo;
subsequent pushes ignoram versões já registradas. Consequências:

- Falha em qualquer instrução ⇒ rollback da migration inteira e
  nenhum registro no histórico. Não existe estado parcialmente
  endurecido por esse caminho (demonstrado em A2/A3).
- Sucesso ⇒ migration e histórico consistentes (A1).
- **Um `COMMIT` dentro do arquivo quebraria essa garantia:** ele
  encerraria a transação do runner antes do insert no histórico;
  se o insert falhasse depois, a migration estaria aplicada sem
  registro (demonstrado no modelo A5), e o próximo `db push`
  tentaria reaplicá-la sobre um estado já transformado. Por isso o
  arquivo não deve conter `BEGIN`/`COMMIT`, e a versão final não
  contém.

Pré-condições do método CLI a confirmar na autorização futura:
arquivo presente em `supabase/migrations/` com nome/versão que a CLI
reconheça em ordem após a 0001, projeto vinculado correto
(`toq-by-oppa-dev`) e histórico remoto consistente com o estado
pós-0001 (a 0001 foi registrada no histórico quando aplicada;
conferir com `supabase migration list` antes do push).

### 2.2 Alternativa: SQL Editor do Dashboard

Colar o arquivo e executar **sem** wrapper não tem garantia
documentada equivalente: dependendo de como o editor envia o script,
instruções podem ser executadas em autocommit, e uma falha no meio
deixa estado parcial (demonstrado em A4: schema `private` criado e
helpers movidos persistiram após a falha injetada). Além disso, o
SQL Editor não registra histórico automaticamente.

Se o SQL Editor for o método escolhido, o procedimento atômico é
executar **numa única execução** o script envolvido manualmente:

```sql
BEGIN;
-- <conteúdo integral de 0002_security_hardening.sql>
INSERT INTO supabase_migrations.schema_migrations (version, statements, name)
VALUES ('0002', '{}', 'security_hardening');
COMMIT;
```

Assim, migration e histórico entram na mesma transação explícita
(A6/A1): qualquer falha desfaz tudo. Não executar em pedaços, não
separar `BEGIN` e `COMMIT` em execuções distintas e não registrar o
histórico numa execução separada posterior (janela de inconsistência
se algo falhar entre as duas).

### 2.3 Métodos não recomendados

- Executar o arquivo instrução a instrução / autocommit (A4: estado
  parcial).
- Aplicar via SQL Editor e registrar histórico depois, em outra
  execução.
- Adicionar `BEGIN`/`COMMIT` ao arquivo e aplicar via CLI (A5).
- Qualquer runner com diretiva de "sem transação"
  (ex.: `transaction=false`): desliga justamente a garantia.

## 3. Demonstração em PostgreSQL 17.12 isolado

`testes/test_atomicity.py` — **7/7 PASS**, bancos descartáveis a
partir de stubs + 0001, com tabela de histórico simulada:

| Teste | Cenário | Resultado |
|---|---|---|
| A0 | Inventário estático do arquivo | Nenhuma instrução fora de transação; nenhum BEGIN/COMMIT no arquivo |
| A1 | Transação única arquivo+histórico (modelo CLI) | Sucesso integral: `private` criado, helper movido, histórico `0002` presente |
| A2 | Falha no insert do histórico dentro da transação | Rollback integral: sem `private`, helper continua em `public` |
| A3 | Falha injetada no meio do arquivo, transação única (`psql -1`) | Nada aplicado: estado idêntico ao pós-0001 |
| A4 | Mesma falha em autocommit | Estado parcial persiste (`private` criado, helpers movidos, sem histórico) — método errado |
| A5 | `COMMIT` interno + falha posterior no histórico | Migration persiste sem atomicidade com o histórico — por isso o arquivo não tem COMMIT |
| A6 | Wrapper manual BEGIN/arquivo/histórico/COMMIT numa execução | Sucesso integral (modelo SQL Editor correto) |

## 4. Comportamento em falha, por método (resumo)

| Método | Falha no meio da migration | Falha no registro do histórico |
|---|---|---|
| CLI `db push` (recomendado) | Rollback total; sem registro; corrigir causa e repetir o push | Rollback total (mesma transação); sem estado parcial |
| SQL Editor com wrapper manual (única execução) | Rollback total | Rollback total |
| SQL Editor sem wrapper / autocommit | **Estado parcial** (A4); exige inspeção e correção manual antes de qualquer nova tentativa | Migration aplicada sem registro; histórico divergente |
| Arquivo com COMMIT interno via CLI | Parcial a partir do COMMIT interno | Migration aplicada sem registro (A5) |

Nota de recuperação: se, contrariando o procedimento, um estado
parcial for encontrado um dia, não reaplicar o arquivo cegamente
(as instruções `ALTER FUNCTION public.* SET SCHEMA` falhariam para
funções já movidas). Inspecionar o estado real e preparar migration
de transição própria, com autorização específica.

## 5. Conclusão do ponto 3

Nenhuma alteração de atomicidade foi necessária no arquivo: ele já
era integralmente transacional e sem `BEGIN`/`COMMIT`, que é o
formato correto para o runner da CLI. A atomicidade é garantida
pelo **procedimento**: `supabase db push` como método principal, ou
wrapper manual em execução única no SQL Editor como alternativa.
Os dois caminhos foram demonstrados, assim como os dois modos de
falha que devem ser evitados.
