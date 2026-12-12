"""Camada AIProvider: independente de fornecedor.

Modos, nesta ordem:
1. AgentRunProvider — somente se AI_AGENT_RUN_ENABLED=true e
   AI_AGENT_RUN_URL definida (contrato ainda a confirmar; desligado
   por padrão).
2. OpenAICompatibleProvider — com AI_API_KEY, chama API compatível com
   OpenAI (POST {AI_BASE_URL}/chat/completions), modelo por AI_MODEL.
3. DemoProvider local, claramente identificado. Nunca finge IA real.

A chave vive só no servidor (variável de ambiente), nunca no app Android.

Erros do provedor viram ProviderUnavailableError com mensagem segura:
nunca vaza corpo da resposta, HTML de preview, cookies ou segredos.
Redirects NÃO são seguidos: um 302 para uma página de verificação de
cookie (preview protegido do AI Studio) é reportado como provedor
inacessível servidor-a-servidor, não como resposta da IA.
"""
from dataclasses import dataclass

import httpx

from .config import Settings

from .personality import SYSTEM_PROMPT  # noqa: F401  (reexportado)

UNAVAILABLE_MESSAGE = (
    "Provedor de IA inacessível servidor-a-servidor no momento. "
    "Verifique se o endpoint está publicado (sem proteção de cookie de "
    "preview) e se a chave de API está configurada no backend."
)


class ProviderUnavailableError(RuntimeError):
    """Erro seguro do provedor: mensagem pronta para o usuário, sem vazamento."""


@dataclass
class AIResult:
    text: str
    provider: str  # "openai-compatible" | "agent-run" | "demo-local"
    model: str


class DemoProvider:
    """Respostas locais determinísticas, apenas para validar o fluxo sem custo."""

    def chat(self, messages: list[dict]) -> AIResult:
        last_user = next((m["content"] for m in reversed(messages) if m["role"] == "user"), "")
        text = (
            "[modo demo local — sem IA real configurada] "
            f"Recebi sua mensagem: “{last_user[:200]}”. "
            "Configure GEMINI_API_KEY no .env do backend para respostas reais do OPPA."
        )
        return AIResult(text=text, provider="demo-local", model="demo")


def _post_json(settings: Settings, url: str, payload: dict,
               transport: httpx.BaseTransport | None = None,
               extra_headers: dict | None = None) -> dict:
    """POST JSON sem seguir redirect; qualquer desvio vira erro seguro."""
    headers = {"Content-Type": "application/json"}
    if extra_headers:
        headers.update(extra_headers)
    elif settings.ai_api_key.strip():
        headers["Authorization"] = f"Bearer {settings.ai_api_key}"
    try:
        with httpx.Client(transport=transport, follow_redirects=False,
                          timeout=settings.ai_timeout_seconds) as client:
            response = client.post(url, headers=headers, json=payload)
    except httpx.HTTPError:
        raise ProviderUnavailableError(UNAVAILABLE_MESSAGE) from None

    if response.is_redirect or response.status_code >= 400:
        # Inclui o 302 -> /__cookie_check.html do preview do AI Studio.
        raise ProviderUnavailableError(UNAVAILABLE_MESSAGE)
    content_type = response.headers.get("content-type", "").lower()
    if "json" not in content_type:
        # HTML (página de login/preview) nunca é resposta da IA.
        raise ProviderUnavailableError(UNAVAILABLE_MESSAGE)
    try:
        data = response.json()
    except ValueError:
        raise ProviderUnavailableError(UNAVAILABLE_MESSAGE) from None
    if not isinstance(data, dict):
        raise ProviderUnavailableError(UNAVAILABLE_MESSAGE)
    return data


class GeminiProvider:
    """API pública oficial do Gemini (generativelanguage.googleapis.com).

    Chave só no servidor (GEMINI_API_KEY), enviada em x-goog-api-key.
    Modelo padrão gemini-3.5-flash-lite (testado: HTTP 200 em 12/12/2026;
    gemini-2.5-flash retorna 404 para novos usuários).
    """

    def __init__(self, settings: Settings,
                 transport: httpx.BaseTransport | None = None):
        self.settings = settings
        self.transport = transport

    def chat(self, messages: list[dict]) -> AIResult:
        system = "\n".join(m["content"] for m in messages if m["role"] == "system")
        contents = [
            {"role": "model" if m["role"] == "assistant" else "user",
             "parts": [{"text": m["content"]}]}
            for m in messages if m["role"] in ("user", "assistant")
        ]
        payload: dict = {"contents": contents}
        if system:
            payload["systemInstruction"] = {"parts": [{"text": system}]}
        url = ("https://generativelanguage.googleapis.com/v1beta/models/"
               f"{self.settings.gemini_model}:generateContent")
        data = _post_json(
            self.settings, url, payload, transport=self.transport,
            extra_headers={"x-goog-api-key": self.settings.gemini_api_key},
        )
        try:
            parts = data["candidates"][0]["content"]["parts"]
            text = "".join(p.get("text", "") for p in parts).strip()
        except (KeyError, IndexError, TypeError, AttributeError):
            raise ProviderUnavailableError(UNAVAILABLE_MESSAGE) from None
        if not text:
            raise ProviderUnavailableError(UNAVAILABLE_MESSAGE)
        return AIResult(text=text, provider="gemini", model=self.settings.gemini_model)


class OpenAICompatibleProvider:
    def __init__(self, settings: Settings,
                 transport: httpx.BaseTransport | None = None):
        self.settings = settings
        self.transport = transport

    def chat(self, messages: list[dict]) -> AIResult:
        url = self.settings.ai_base_url.rstrip("/") + "/chat/completions"
        data = _post_json(
            self.settings, url,
            {"model": self.settings.ai_model, "messages": messages},
            transport=self.transport,
        )
        try:
            text = data["choices"][0]["message"]["content"]
        except (KeyError, IndexError, TypeError):
            raise ProviderUnavailableError(UNAVAILABLE_MESSAGE) from None
        if not isinstance(text, str) or not text.strip():
            raise ProviderUnavailableError(UNAVAILABLE_MESSAGE)
        return AIResult(text=text, provider="openai-compatible",
                        model=self.settings.ai_model)


class AgentRunProvider:
    """Endpoint /api/v1/agent/run atrás de flag (contrato a confirmar).

    Payload genérico {model, messages}; aceita resposta com reply/output/
    text ou no formato OpenAI (choices). Só é usado com
    AI_AGENT_RUN_ENABLED=true — desligado por padrão.
    """

    def __init__(self, settings: Settings,
                 transport: httpx.BaseTransport | None = None):
        self.settings = settings
        self.transport = transport

    def chat(self, messages: list[dict]) -> AIResult:
        data = _post_json(
            self.settings, self.settings.ai_agent_run_url.strip(),
            {"model": self.settings.ai_model, "messages": messages},
            transport=self.transport,
        )
        text = None
        for key in ("reply", "output", "text"):
            if isinstance(data.get(key), str) and data[key].strip():
                text = data[key]
                break
        if text is None:
            try:
                candidate = data["choices"][0]["message"]["content"]
                if isinstance(candidate, str) and candidate.strip():
                    text = candidate
            except (KeyError, IndexError, TypeError):
                text = None
        if text is None:
            raise ProviderUnavailableError(UNAVAILABLE_MESSAGE)
        return AIResult(text=text, provider="agent-run",
                        model=self.settings.ai_model)


def get_provider(settings: Settings):
    if settings.gemini_api_key.strip():
        return GeminiProvider(settings)
    if settings.agent_run_configured:
        return AgentRunProvider(settings)
    if settings.ai_api_key.strip():
        return OpenAICompatibleProvider(settings)
    return DemoProvider()
