"""OPPA — backend Fase 1 (MVP).

Endpoints: GET /health, POST /api/v1/chat, GET /api/v1/conversations,
GET /api/v1/conversations/{id}/messages, GET/POST /api/v1/memory,
DELETE /api/v1/memory/{id}.

Autenticação: se OPPA_API_TOKEN estiver definida, exige o cabeçalho
X-API-Key com esse valor. Sem token, roda em modo dev local (documentado,
não usar assim exposto na internet). Logs nunca registram segredos nem
o conteúdo das mensagens.
"""
import logging
import re
import secrets

from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, Field
from sqlalchemy import select
from sqlalchemy.orm import Session

from .ai_provider import SYSTEM_PROMPT, ProviderUnavailableError, get_provider
from .config import settings
from .db import get_db, init_db
from .models import Conversation, Memory, Message
from .personality import classify_intent, suggested_state

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
logger = logging.getLogger("oppa")

from contextlib import asynccontextmanager


@asynccontextmanager
async def lifespan(_app: FastAPI):
    init_db()
    logger.info("OPPA backend iniciado (auth=%s, ia_real=%s)", settings.auth_enabled, settings.ai_configured)
    yield


app = FastAPI(title="OPPA — Agente Pessoal de IA", version="0.2.0", lifespan=lifespan)


def require_auth(x_api_key: str | None = Header(default=None)) -> None:
    if settings.auth_enabled:
        if not x_api_key or not secrets.compare_digest(x_api_key, settings.api_token):
            raise HTTPException(status_code=401, detail="Não autorizado")


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=settings.max_message_chars)
    conversation_id: int | None = None


class MemoryRequest(BaseModel):
    key: str = Field(min_length=1, max_length=200)
    value: str = Field(min_length=1, max_length=4000)
    category: str = Field(default="preferencia", max_length=50)


_PREFERRED_NAME = re.compile(
    r"(?:pode\s+)?me\s+cham(?:a|e|ar)\s+de\s+(.+)$|meu\s+nome\s+(?:é|eh)\s+(.+)$",
    re.IGNORECASE,
)


def _detect_preferred_name(text: str) -> str | None:
    match = _PREFERRED_NAME.search(text.strip())
    if not match:
        return None
    name = (match.group(1) or match.group(2) or "").strip().strip(".!,")
    name = re.split(r"\s+(?:por favor|tá|ta|ok)\b", name, flags=re.IGNORECASE)[0].strip()
    if not name or len(name) > 60 or len(name.split()) > 4:
        return None
    return name[:1].upper() + name[1:]


_REMEMBER = re.compile(
    r"^(?:ol[áa][,! ]*)?(?:(?:ludo|opa|oppa)[,! ]*)?(?:lembre|lembra)(?:-se)?\s+que\s+(.+)$",
    re.IGNORECASE | re.DOTALL,
)


@app.get("/health")
def health() -> dict:
    return {
        "status": "ok",
        "service": "oppa-backend",
        "version": "0.2.0",
        "auth_enabled": settings.auth_enabled,
        "ai_configured": settings.ai_configured,
        "ai_mode": "real" if settings.ai_configured else "demo-local",
    }


@app.post("/api/v1/chat", dependencies=[Depends(require_auth)])
def chat(payload: ChatRequest, db: Session = Depends(get_db)) -> dict:
    text = payload.message.strip()
    if not text:
        raise HTTPException(status_code=422, detail="Mensagem vazia")

    conversation = None
    if payload.conversation_id is not None:
        conversation = db.get(Conversation, payload.conversation_id)
        if conversation is None:
            raise HTTPException(status_code=404, detail="Conversa não encontrada")
    if conversation is None:
        conversation = Conversation(title=text[:60])
        db.add(conversation)
        db.flush()

    # Memória básica: "lembre que ..." grava uma memória persistente.
    remembered = None
    match = _REMEMBER.match(text)
    if match:
        fact = match.group(1).strip().rstrip(".")
        key = "fato:" + re.sub(r"\W+", "-", fact.lower())[:120]
        existing = db.scalar(select(Memory).where(Memory.key == key))
        if existing is None:
            db.add(Memory(key=key, value=fact, category="fato"))
        else:
            existing.value = fact
        remembered = fact

    preferred_name = _detect_preferred_name(text)
    if preferred_name:
        existing = db.scalar(select(Memory).where(Memory.key == "nome_preferido"))
        if existing is None:
            db.add(Memory(key="nome_preferido", value=preferred_name, category="preferencia"))
        else:
            existing.value = preferred_name
        remembered = f"nome preferido: {preferred_name}"

    db.add(Message(conversation_id=conversation.id, role="user", content=text))
    db.flush()

    memories = db.scalars(select(Memory).order_by(Memory.id)).all()
    history = db.scalars(
        select(Message)
        .where(Message.conversation_id == conversation.id)
        .order_by(Message.id.desc())
        .limit(settings.context_messages)
    ).all()[::-1]

    intent = classify_intent(text)
    system = SYSTEM_PROMPT + f"\nIntenção classificada desta mensagem: {intent}."
    saved_name = next((m.value for m in memories if m.key == "nome_preferido"), None)
    if saved_name:
        system += f"\nChame o usuário de {saved_name}, sempre que fizer sentido."
    if memories:
        system += "\nMemórias autorizadas do usuário:\n" + "\n".join(f"- {m.value}" for m in memories)
    messages = [{"role": "system", "content": system}] + [
        {"role": m.role, "content": m.content} for m in history
    ]

    try:
        result = get_provider(settings).chat(messages)
    except ProviderUnavailableError as exc:
        # Mensagem segura do provedor (sem corpo/HTML/segredos).
        logger.warning("Provedor de IA inacessível (conversation=%s)", conversation.id)
        raise HTTPException(status_code=502, detail=str(exc))
    except Exception:
        logger.exception("Falha ao chamar o provedor de IA")
        raise HTTPException(status_code=502, detail="Provedor de IA indisponível no momento")

    db.add(Message(conversation_id=conversation.id, role="assistant", content=result.text))
    db.commit()
    logger.info("chat ok conversation=%s provider=%s", conversation.id, result.provider)
    return {
        "conversation_id": conversation.id,
        "reply": result.text,
        "provider": result.provider,
        "model": result.model,
        "remembered": remembered,
        "preferred_name": saved_name,
        "intent": intent,
        "suggested_state": suggested_state(intent),
    }


@app.get("/api/v1/conversations", dependencies=[Depends(require_auth)])
def list_conversations(db: Session = Depends(get_db)) -> list[dict]:
    rows = db.scalars(select(Conversation).order_by(Conversation.id.desc()).limit(100)).all()
    return [
        {"id": c.id, "title": c.title, "created_at": c.created_at.isoformat() if c.created_at else None}
        for c in rows
    ]


@app.get("/api/v1/conversations/{conversation_id}/messages", dependencies=[Depends(require_auth)])
def list_messages(conversation_id: int, db: Session = Depends(get_db)) -> list[dict]:
    if db.get(Conversation, conversation_id) is None:
        raise HTTPException(status_code=404, detail="Conversa não encontrada")
    rows = db.scalars(
        select(Message).where(Message.conversation_id == conversation_id).order_by(Message.id)
    ).all()
    return [{"id": m.id, "role": m.role, "content": m.content} for m in rows]


@app.get("/api/v1/memory", dependencies=[Depends(require_auth)])
def list_memory(db: Session = Depends(get_db)) -> list[dict]:
    rows = db.scalars(select(Memory).order_by(Memory.id)).all()
    return [{"id": m.id, "key": m.key, "value": m.value, "category": m.category} for m in rows]


@app.post("/api/v1/memory", dependencies=[Depends(require_auth)], status_code=201)
def upsert_memory(payload: MemoryRequest, db: Session = Depends(get_db)) -> dict:
    existing = db.scalar(select(Memory).where(Memory.key == payload.key))
    if existing is None:
        existing = Memory(key=payload.key, value=payload.value, category=payload.category)
        db.add(existing)
    else:
        existing.value = payload.value
        existing.category = payload.category
    db.commit()
    db.refresh(existing)
    return {"id": existing.id, "key": existing.key, "value": existing.value, "category": existing.category}


@app.delete("/api/v1/memory/{memory_id}", dependencies=[Depends(require_auth)])
def delete_memory(memory_id: int, db: Session = Depends(get_db)) -> dict:
    row = db.get(Memory, memory_id)
    if row is None:
        raise HTTPException(status_code=404, detail="Memória não encontrada")
    db.delete(row)
    db.commit()
    return {"deleted": memory_id}
