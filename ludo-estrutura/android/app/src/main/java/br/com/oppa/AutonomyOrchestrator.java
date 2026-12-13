package br.com.oppa;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Orquestrador de autonomia: limites e verificacoes de progresso
 * compartilhados pelas tarefas guiadas (e-mail/YouTube) e pelo agente
 * generico passo a passo.
 *
 * Regras duras:
 *  - no maximo {@link #MAX_STEPS} passos por tarefa;
 *  - parar imediatamente se a mesma acao for repetida com a tela
 *    (impressao digital da arvore) igual a de antes dela, ou apos
 *    duas acoes seguidas sem nenhuma mudanca de tela;
 *  - parar na hora em tela/campo de senha, PIN, codigo, pagamento,
 *    cobranca ou autenticacao sensivel (quem detecta e o servico de
 *    acessibilidade; aqui ficam os rotulos proibidos);
 *  - parar quando o usuario mandar parar;
 *  - e-mail so e "enviado" com evidencia real na tela; sem evidencia,
 *    o resultado e NAO CONFIRMADO (conferir na tela/Enviados).
 *
 * Classe pura (sem Android) para ser testavel com javac + asserts.
 */
public final class AutonomyOrchestrator {

    public static final int MAX_STEPS = 8;

    public enum StopReason {
        NONE, STEP_LIMIT, NO_PROGRESS, SENSITIVE_SCREEN, USER_STOP
    }

    public enum EmailEvidence { CONFIRMED_SENT, UNCONFIRMED }

    private String taskDescription = "";
    private boolean active = false;
    private boolean stopRequested = false;
    private int steps = 0;
    private String lastActionKey = "";
    private String lastFingerprintBefore = "";
    private String pendingActionKey = "";
    private String pendingFingerprintBefore = "";
    private int consecutiveNoProgress = 0;
    private StopReason lastStopReason = StopReason.NONE;
    private String lastState = "sem tarefa";
    private String lastError = "nenhum";

    // ------------------------------------------------------------ ciclo

    public void begin(String description) {
        taskDescription = description == null ? "" : description;
        active = true;
        stopRequested = false;
        steps = 0;
        lastActionKey = "";
        lastFingerprintBefore = "";
        pendingActionKey = "";
        pendingFingerprintBefore = "";
        consecutiveNoProgress = 0;
        lastStopReason = StopReason.NONE;
        lastState = "tarefa iniciada: " + taskDescription;
    }

    public void finish(boolean success, String message) {
        active = false;
        lastState = (success ? "tarefa concluida: " : "tarefa encerrada: ")
                + (message == null ? "" : message);
        if (!success && message != null && !message.isEmpty()) lastError = message;
    }

    public void requestStop() {
        stopRequested = true;
        lastStopReason = StopReason.USER_STOP;
        lastState = "parada pedida pelo usuario";
    }

    public boolean isActive() { return active; }
    public boolean isStopRequested() { return stopRequested; }
    public int getSteps() { return steps; }
    public StopReason getLastStopReason() { return lastStopReason; }
    public String getLastState() { return lastState; }
    public String getLastError() { return lastError; }

    public String getDiagnostic() {
        return "estado=" + lastState + " passos=" + steps + "/" + MAX_STEPS
                + " semProgressoSeguidos=" + consecutiveNoProgress
                + " ultimoErro=" + lastError;
    }

    // ------------------------------------------------------------ passos

    /**
     * Registra um passo. Retorna o motivo de parada, ou NONE para seguir.
     * Chamar uma vez por passo decidido, antes de executar.
     */
    public StopReason registerStep() {
        if (stopRequested) return stop(StopReason.USER_STOP, "usuario mandou parar");
        steps++;
        if (steps > MAX_STEPS) {
            return stop(StopReason.STEP_LIMIT,
                    "limite de " + MAX_STEPS + " passos atingido");
        }
        lastState = "passo " + steps + " de " + MAX_STEPS + ": " + taskDescription;
        return StopReason.NONE;
    }

    /**
     * Antes de executar uma acao: se ela e a MESMA acao anterior e a
     * tela continua igual a de antes dela, repetir nao faz progresso:
     * parar imediatamente, sem executar de novo.
     */
    public StopReason checkBeforeAction(String actionKey, String fingerprintNow) {
        if (stopRequested) return stop(StopReason.USER_STOP, "usuario mandou parar");
        String key = actionKey == null ? "" : actionKey.trim();
        String fp = fingerprintNow == null ? "" : fingerprintNow;
        if (!key.isEmpty() && key.equals(lastActionKey)
                && !fp.isEmpty() && fp.equals(lastFingerprintBefore)) {
            return stop(StopReason.NO_PROGRESS,
                    "mesma acao repetida sem mudanca de tela: " + key);
        }
        pendingActionKey = key;
        pendingFingerprintBefore = fp;
        return StopReason.NONE;
    }

    /**
     * Depois de executar: compara a tela com a de antes da acao.
     * Duas acoes seguidas sem mudanca = preso, parar.
     */
    public StopReason observeAfterAction(String fingerprintAfter) {
        if (stopRequested) return stop(StopReason.USER_STOP, "usuario mandou parar");
        String fp = fingerprintAfter == null ? "" : fingerprintAfter;
        if (!pendingActionKey.isEmpty() && !fp.isEmpty()
                && fp.equals(pendingFingerprintBefore)) {
            consecutiveNoProgress++;
            lastError = "tela nao mudou apos: " + pendingActionKey;
            if (consecutiveNoProgress >= 2) {
                return stop(StopReason.NO_PROGRESS,
                        "duas acoes seguidas sem mudanca de tela");
            }
        } else if (!fp.isEmpty()) {
            consecutiveNoProgress = 0;
        }
        lastActionKey = pendingActionKey;
        lastFingerprintBefore = pendingFingerprintBefore;
        pendingActionKey = "";
        pendingFingerprintBefore = "";
        return StopReason.NONE;
    }

    public StopReason checkSensitive(boolean sensitiveScreen, String reason) {
        if (!sensitiveScreen) return StopReason.NONE;
        return stop(StopReason.SENSITIVE_SCREEN,
                "tela sensivel bloqueada" + (reason == null || reason.isEmpty()
                        ? "" : ": " + reason));
    }

    private StopReason stop(StopReason reason, String message) {
        lastStopReason = reason;
        lastError = message;
        lastState = "parou (" + reason + "): " + message;
        return reason;
    }

    // ------------------------------------------------------------ sensivel

    public static String normalize(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("\\s+", " ").trim();
    }

    /**
     * Rotulo de campo/tela que nunca pode ser lido nem digitado:
     * senha, PIN, codigo, cartao/CVV, autenticacao.
     */
    public static boolean isSensitiveFieldLabel(String label) {
        String n = normalize(label);
        if (n.isEmpty()) return false;
        return n.contains("senha") || n.contains("password")
                || n.matches(".*\\bpin\\b.*") || n.contains("codigo de verificacao")
                || n.contains("codigo de seguranca") || n.matches(".*\\botp\\b.*")
                || n.matches(".*\\bcvv\\b.*") || n.contains("numero do cartao")
                || n.contains("dados do cartao") || n.contains("autenticacao")
                || n.contains("dois fatores") || n.contains("biometria")
                || n.contains("impressao digital") || n.contains("reconhecimento facial");
    }

    /**
     * Acao que nunca pode ser tocada pela autonomia: confirmar/autorizar
     * pagamento, compra, cobranca ou autenticacao. ("Enviar" e-mail NAO
     * entra aqui: ele tem confirmacao explicita propria no fluxo.)
     */
    public static boolean isSensitiveActionLabel(String label) {
        String n = normalize(label);
        if (n.isEmpty()) return false;
        return n.contains("confirmar pagamento") || n.contains("autorizar pagamento")
                || n.contains("pagar agora") || n.contains("confirmar compra")
                || n.contains("finalizar compra") || n.contains("autorizar cobranca")
                || n.contains("confirmar cobranca") || n.contains("confirmar transferencia")
                || n.contains("autorizar transferencia") || n.contains("assinar")
                || isSensitiveFieldLabel(n);
    }

    /** Alvo generico sensivel (confirmacao do usuario obrigatoria). */
    public static boolean needsConfirmation(String label) {
        String n = normalize(label);
        return n.contains("enviar") || n.contains("pagar") || n.contains("comprar")
                || n.contains("excluir") || n.contains("apagar")
                || n.contains("transferir") || n.contains("confirmar")
                || isSensitiveActionLabel(n);
    }

    // ------------------------------------------------------------ e-mail

    /**
     * Evidencia real de e-mail enviado a partir do que a tela mostra.
     * Confirmado somente se: aviso de "mensagem/e-mail enviado" visivel,
     * OU a tela de escrita fechou e a caixa de entrada/lista voltou.
     * Se a escrita continua aberta, NAO confirmado — mesmo apos tocar
     * em Enviar.
     */
    public static EmailEvidence evaluateEmailSent(String screenTextNormalized,
                                                  boolean composeStillOpen,
                                                  boolean inboxVisible) {
        String n = normalize(screenTextNormalized);
        if (n.contains("mensagem enviada") || n.contains("e mail enviado")
                || n.contains("email enviado") || n.contains("mensagem foi enviada")) {
            return EmailEvidence.CONFIRMED_SENT;
        }
        if (!composeStillOpen && inboxVisible) return EmailEvidence.CONFIRMED_SENT;
        return EmailEvidence.UNCONFIRMED;
    }
}
