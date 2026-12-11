# Integridade SHA-256 — ajustes finais M1

Data: 2026-12-11. M1 não aprovada; 0003 candidata não aplicada.

## Problema encontrado
O `SHA256SUMS.txt` da entrega anterior continha uma entrada do próprio manifesto com o hash de arquivo vazio (`e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`), o que invalidava a conferência integral do pacote.

## Correção
- Manifesto regenerado com os hashes SHA-256 reais de todos os arquivos entregues, em caminhos relativos à raiz do pacote.
- O próprio `SHA256SUMS.txt` **não** é listado no manifesto.
- Verificador automático incluído na raiz do pacote: `verificar_sha256.py` (Python 3, sem caminhos absolutos). Ele confere formato das linhas, ausência de auto-entrada, arquivos ausentes, hashes divergentes, caminhos inválidos/duplicados e arquivos presentes não listados. Exit 0 somente se tudo conferir.

## Como verificar
Na raiz do pacote extraído:

```bash
python3 verificar_sha256.py
```

## Resultado registrado nesta entrega
```text
OK: 83 arquivos conferidos, hashes íntegros
```
Exit code 0. Sem arquivos ausentes, hashes divergentes, caminhos incorretos ou arquivos não listados. A mesma verificação foi repetida sobre o conteúdo extraído do ZIP final.

## Migrations no manifesto (byte a byte inalteradas)
- `toq/supabase/migrations/0001_init.sql` — `ef4a92f45e0ca18f4305913f3872a76965cb292bc5dac3b392b65aa4ccbcb34e`
- `toq/supabase/migrations/0002_security_hardening.sql` — `1b7d66c01c441be0d18d06bbd3c0c34a032a0d206d70676ffbc55a2b6fe8238a`
- `toq/supabase/migrations/0003_security_last_owner.sql` e `supabase/migrations/0003_security_last_owner.sql` — `867a487eefe2119d4dc6bb433cd42307a6a42e9ac6966f140676347a1f1e21d6`

## Classificação
**Corrigido e validado.**
