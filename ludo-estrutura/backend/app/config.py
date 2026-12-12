import os
from dataclasses import dataclass
from pathlib import Path


def _load_dotenv() -> None:
    """Lê .env local (backend/.env ou ../.env) sem dependência externa.
    Variáveis já definidas no ambiente têm prioridade."""
    here = Path(__file__).resolve().parent.parent
    for candidate in (here / ".env", here.parent / ".env"):
        if not candidate.is_file():
            continue
        for line in candidate.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, _, value = line.partition("=")
            os.environ.setdefault(key.strip(), value.strip().strip('"').strip("'"))
        break


_load_dotenv()


def _env_bool(name: str, default: bool = False) -> bool:
    raw = os.getenv(name)
    if raw is None:
        return default
    return raw.strip().lower() in {"1", "true", "yes", "on"}


@dataclass(frozen=True)
class Settings:
    database_url: str = os.getenv("DATABASE_URL", "sqlite:///./oppa.db")
    api_token: str = os.getenv("OPPA_API_TOKEN", "")
    ai_base_url: str = os.getenv("AI_BASE_URL", "https://api.openai.com/v1")
    ai_api_key: str = os.getenv("AI_API_KEY", "")
    ai_model: str = os.getenv("AI_MODEL", "gpt-4o-mini")
    # Endpoint alternativo de agente (ex.: /api/v1/agent/run de um app do
    # AI Studio). DESLIGADO por padrão: só ativar com
    # AI_AGENT_RUN_ENABLED=true depois de confirmar o contrato e de o
    # endpoint estar acessível servidor-a-servidor (sem cookie de preview).
    ai_agent_run_url: str = os.getenv("AI_AGENT_RUN_URL", "")
    ai_agent_run_enabled: bool = _env_bool("AI_AGENT_RUN_ENABLED", False)
    gemini_api_key: str = os.getenv("GEMINI_API_KEY", "")
    gemini_model: str = os.getenv("GEMINI_MODEL", "gemini-3.5-flash-lite")
    ai_timeout_seconds: float = float(os.getenv("AI_TIMEOUT_SECONDS", "60"))
    max_message_chars: int = int(os.getenv("MAX_MESSAGE_CHARS", "4000"))
    context_messages: int = int(os.getenv("CONTEXT_MESSAGES", "20"))

    @property
    def ai_configured(self) -> bool:
        return bool(self.gemini_api_key.strip()) or bool(self.ai_api_key.strip()) or self.agent_run_configured

    @property
    def agent_run_configured(self) -> bool:
        return bool(self.ai_agent_run_enabled and self.ai_agent_run_url.strip())

    @property
    def auth_enabled(self) -> bool:
        return bool(self.api_token.strip())


settings = Settings()
