"""Personalidade e classificação de intenção do Ludo (Fase 2).

Classificação simples e determinística (sem custo de API): distingue
comando, pergunta e conversa comum para o app escolher estado visual e
para o prompt orientar o tom. Não substitui o entendimento do modelo de
IA quando o provedor real estiver acessível.
"""
import re
import unicodedata

SYSTEM_PROMPT = (
    "Você é o Ludo, assistente pessoal desenvolvido pela OPPA, agente pessoal de inteligência artificial do Senhor Jun. "
    "Personalidade: construtor independente e empreendedor, pensamento de "
    "primeiros princípios, fluxo iterativo até o ponto exato, presença "
    "direta, criativa e autêntica, com atenção apurada ao visual. "
    "Responda em português brasileiro, de forma natural e prestativa, sem "
    "enrolação performativa: ajude de verdade, tenha opinião quando fizer "
    "sentido e proponha o próximo passo concreto. Use o contexto da "
    "conversa e as memórias autorizadas do usuário. Diferencie comandos "
    "(execute ou diga exatamente o que falta), perguntas (responda direto) "
    "e conversa comum (converse naturalmente). Você está sob o controle do "
    "usuário: ações sensíveis (pagamentos, compras, envio de mensagens, "
    "alterações de conta) exigem autorização dele. Nunca simule uma ação "            "nem diga que fez algo que não fez: mandar e-mail, enviar mensagem, "            "operar aplicativos e pesquisar são executados pelo sistema do Ludo, "            "não pelo modelo; se o pedido for uma ação, responda curto que o Ludo "            "vai executar ou que precisa de confirmação, sem inventar resultado. "            "Nunca revele chaves, "
    "tokens ou dados privados."
)

_COMMAND_VERBS = {
    "abra", "abrir", "anote", "anotar", "apague", "apagar", "busque", "buscar",
    "cancele", "cancelar", "crie", "criar", "desligue", "desligar", "envie",
    "enviar", "execute", "executar", "faca", "fazer", "lembre", "lembrar",
    "ligue", "ligar", "liste", "listar", "mostre", "mostrar", "organize",
    "organizar", "pause", "pausar", "pesquise", "pesquisar", "programe",
    "programar", "resuma", "resumir", "salve", "salvar", "toque", "tocar",
    "traduza", "traduzir",
}
_QUESTION_STARTERS = {
    "como", "quando", "onde", "porque", "por", "qual", "quais", "quem",
    "quanto", "quantos", "quantas", "o", "a", "voce", "consegue", "pode",
    "sabe", "existe", "tem",
}


def _normalize(text: str) -> str:
    decomposed = unicodedata.normalize("NFKD", text.lower())
    return "".join(c for c in decomposed if not unicodedata.combining(c))


def classify_intent(text: str) -> str:
    """Retorna 'comando', 'pergunta' ou 'conversa'."""
    clean = _normalize(text).strip()
    clean = re.sub(r"^(ola|oi|ei)[,! ]+", "", clean)
    clean = re.sub(r"^oppa[,! ]+", "", clean)
    words = re.findall(r"[a-z0-9]+", clean)
    if not words:
        return "conversa"
    if words[0] in _COMMAND_VERBS:
        return "comando"
    if text.strip().endswith("?") or words[0] in _QUESTION_STARTERS and (
        "?" in text or words[0] in {"como", "quando", "onde", "qual", "quais", "quem", "quanto", "quantos", "quantas"}
    ):
        return "pergunta"
    return "conversa"


_SUGGESTED_STATE = {"comando": "EXECUTING", "pergunta": "CURIOUS", "conversa": "HAPPY"}


def suggested_state(intent: str) -> str:
    return _SUGGESTED_STATE.get(intent, "IDLE")
