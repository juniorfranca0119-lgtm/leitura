# Ludo — Agente Pessoal da OPPA de Inteligência Artificial

Agente pessoal Android com interface futurista holográfica (escura, azul/ciano
neon) e o ETzinho oficial como personagem. Conversa por texto, responde por
voz em português brasileiro, mantém memória persistente e histórico, e usa IA
por API através de uma camada independente de fornecedor.

> **Fase 2 (experiência de voz) sobre a Fase 1 (MVP).** Reconhecimento de
> voz pt-BR, conversa contínua, interrupção da fala e palavra de ativação
> "OPPA!" com o app aberto (toggle explícito; sem escuta oculta). O personagem exibido é o **ETzinho oficial** (avatar do
> assistente, confirmado pelo proprietário; ver `assets/character/README.md`).
> Sem `AI_API_KEY`, o backend responde em **modo demo local claramente
> identificado** — não é IA real. Os endpoints de IA informados em
> 12/12/2026 estão registrados no `.env.example`, mas hoje respondem 302
> para verificação de cookie (preview do AI Studio) e **não** são
> acessíveis servidor-a-servidor; ver o RELATORIO.md.

## Estrutura

```
oppa-agente/
├── android/          # App Kotlin + Jetpack Compose
├── backend/          # FastAPI (chat, memória, histórico, AIProvider)
├── browser-worker/   # Fase 4: apenas esqueleto documentado
├── database/         # Notas do banco (SQLite local / PostgreSQL)
├── assets/           # Personagem oficial, animações, áudio, interface
├── tests/            # Testes automatizados do backend (pytest)
├── docs/             # Arquitetura, instalação, API, segurança
├── docker-compose.yml
├── .env.example
└── RELATORIO.md      # Relatório único (Fases 1 e 2)
```

## Rodar o backend (custo zero, SQLite)

```bash
cd backend
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
cp ../.env.example .env   # opcional; preencha AI_API_KEY para IA real
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

Teste rápido: `curl http://localhost:8000/health`

Com Docker + PostgreSQL: `docker compose up --build` na raiz.

## Rodar os testes

```bash
pip install -r backend/requirements.txt -r tests/requirements-test.txt
python -m pytest tests -q
```

## Rodar o app Android

1. Abra a pasta `android/` no **Android Studio** (ele baixa o Gradle 8.9 e o
   SDK conforme os arquivos do projeto; o wrapper jar é gerado por ele).
2. Suba o backend no computador.
3. Rode no emulador (URL padrão `http://10.0.2.2:8000`) ou no celular na
   mesma rede, ajustando a URL em **Configurações** dentro do app.
4. APK de teste: **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.

## Segurança

Chave de IA somente no servidor (`.env`, nunca no app nem no repositório).
Token opcional do backend via `OPPA_API_TOKEN` (cabeçalho `X-API-Key`).
Memória sem senhas/tokens, consultável e apagável pelo usuário.
