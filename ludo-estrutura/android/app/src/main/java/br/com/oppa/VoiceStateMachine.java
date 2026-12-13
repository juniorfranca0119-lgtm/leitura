package br.com.oppa;

import android.os.Handler;
import android.os.Looper;

/**
 * Maquina de estados da voz do Ludo: wake (Vosk offline), captura
 * (SpeechRecognizer interno, uma sessao por toque), processamento
 * (roteador/Gemini/autonomia) e fala (TTS), com recuperacao de erro.
 *
 * Garantias:
 *  - Vosk e SpeechRecognizer NUNCA disputam o microfone: toda transicao
 *    para a outra fonte antes de ligar a proxima;
 *  - erro/silencio na captura nunca reinicia a captura em loop: entra
 *    em RECOVERING com cooldown e volta para wake/idle;
 *  - cooldown pos-erro nao descarta o toque: a captura pedida durante
 *    o cooldown e agendada, nao perdida nem travada em CAPTURING;
 *  - timeouts de captura, processamento e fala destravam sozinhos;
 *  - barge-in: tocar no microfone/personagem falando interrompe e ja
 *    abre captura; tocar capturando cancela;
 *  - conversa continua opcional: apos falar, volta a capturar;
 *  - wake so com app em primeiro plano e interruptor ligado.
 */
public final class VoiceStateMachine {

    public enum State {
        IDLE,           // parado, aguardando toque
        WAKE_VOSK,      // Vosk offline escutando "Ludo!" (ou reserva)
        CAPTURING,      // SpeechRecognizer interno capturando comando
        PROCESSING,     // roteador / Gemini / autonomia executando
        SPEAKING,       // TTS falando a resposta
        RECOVERING      // erro recente: cooldown antes de wake/idle
    }

    public interface HardwareAdapter {
        void startWake();
        void stopWake();
        void startCapture();
        void stopCapture();
        void speakTts(String text, String utteranceId);
        void stopTts();
        void onStateChanged(State newState, String visual3dState, String diagnosticNote);
        /** Timeout de processamento: a Activity avisa e invalida a resposta tardia. */
        default void onProcessingTimeout() { }
        /** Captura estourou o tempo sem resultado nem erro. */
        default void onCaptureTimeout() { }
    }

    private static final long COOLDOWN_POS_ERRO_MS = 700L;
    private static final long TIMEOUT_CAPTURA_MS = 15000L;
    private static final long TIMEOUT_PROCESSAMENTO_MS = 60000L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final HardwareAdapter adapter;

    private State currentState = State.IDLE;
    private boolean wakeEnabled = false;
    private boolean continuousConversation = false;
    private boolean activityForeground = false;
    private boolean captureAfterSpeech = false;
    private long lastCaptureErrorMs = 0L;
    private int utteranceCounter = 0;
    private int generation = 0;
    private String lastNote = "inicio";
    private String lastError = "nenhum";
    private long transitions = 0L;

    public VoiceStateMachine(HardwareAdapter adapter) {
        this.adapter = adapter;
    }

    public State getState() { return currentState; }
    public boolean isWakeEnabled() { return wakeEnabled; }
    public boolean isContinuousConversation() { return continuousConversation; }

    public String getDiagnostic() {
        return "estado=" + currentState
                + " wake=" + (wakeEnabled ? "ligado" : "desligado")
                + " continua=" + (continuousConversation ? "sim" : "nao")
                + " primeiroPlano=" + (activityForeground ? "sim" : "nao")
                + " ultimoErro=" + lastError
                + " transicoes=" + transitions
                + " nota=" + lastNote;
    }

    // ------------------------------------------------------------ ciclo

    public void setActivityForeground(boolean foreground) {
        activityForeground = foreground;
        if (!foreground) {
            stopAllAndGoIdle("app em segundo plano");
        } else if (currentState == State.IDLE && wakeEnabled) {
            enterWakeOrIdle("app voltou ao primeiro plano");
        }
    }

    public void setWakeEnabled(boolean enabled) {
        wakeEnabled = enabled;
        if (!activityForeground) return;
        if (enabled && currentState == State.IDLE) {
            enterWakeOrIdle("wake word ativado");
        } else if (!enabled && currentState == State.WAKE_VOSK) {
            stopAllAndGoIdle("wake word desativado");
        }
    }

    public void setContinuousConversation(boolean enabled) {
        continuousConversation = enabled;
    }

    /** Volta ao wake se ele estiver ligado e a maquina estiver livre. */
    public void resumeWakeIfEnabled() {
        if (activityForeground && wakeEnabled
                && (currentState == State.IDLE || currentState == State.RECOVERING
                        || currentState == State.WAKE_VOSK)) {
            enterWakeOrIdle("retomando wake");
        }
    }

    public void destroy() {
        generation++;
        mainHandler.removeCallbacksAndMessages(null);
        adapter.stopWake();
        adapter.stopCapture();
        adapter.stopTts();
        currentState = State.IDLE;
    }

    // ------------------------------------------------------------ toques

    /** Toque no microfone grande: barge-in ou captura imediata. */
    public void onUserMicTap() {
        if (!activityForeground) return;
        if (currentState == State.CAPTURING) {
            adapter.stopCapture();
            enterWakeOrIdle("captura cancelada pelo usuario");
            return;
        }
        if (currentState == State.SPEAKING) adapter.stopTts();
        captureAfterSpeech = false;
        beginCapture("toque no microfone");
    }

    /**
     * Toque no personagem. Retorna true se a maquina tratou (barge-in
     * durante fala/captura); false = Activity faz a interacao normal
     * (acenar e cumprimentar).
     */
    public boolean onAvatarTap() {
        if (!activityForeground) return false;
        if (currentState == State.SPEAKING) {
            adapter.stopTts();
            captureAfterSpeech = false;
            beginCapture("barge-in tocando no Ludo");
            return true;
        }
        if (currentState == State.CAPTURING) {
            adapter.stopCapture();
            enterWakeOrIdle("captura cancelada tocando no Ludo");
            return true;
        }
        return false;
    }

    /** Pedido programatico de captura (apos saudacao, coleta, permissao). */
    public void requestCapture(String reason) {
        if (!activityForeground) return;
        if (currentState == State.SPEAKING) {
            captureAfterSpeech = true;
            return;
        }
        beginCapture(reason);
    }

    // ------------------------------------------------------------ wake

    /** Vosk (ou reserva) confirmou a palavra de ativacao. */
    public void onWakeWordDetected(String inlineCommandIfAny) {
        if (!activityForeground) return;
        if (currentState != State.WAKE_VOSK && currentState != State.IDLE) return;
        adapter.stopWake();
        if (inlineCommandIfAny != null && !inlineCommandIfAny.trim().isEmpty()) {
            onProcessingStarted("comando junto com wake word");
        } else {
            // Activity fala "Estou aqui!" via speakResponse(captureAfter=true).
            onProcessingStarted("wake word detectado, saudando");
        }
    }

    // ------------------------------------------------------------ captura

    public void onCaptureFinalResult(String text) {
        if (currentState != State.CAPTURING) return;
        generation++; // cancela timeout de captura
        if (text == null || text.trim().isEmpty()) {
            onCaptureError(7, "sessao encerrada sem transcricao");
        } else {
            onProcessingStarted("comando capturado");
        }
    }

    /**
     * Erro ou silencio da captura: RECOVERING com cooldown, depois
     * wake/idle. Nunca reinicia a captura sozinho (sem loop de apitos).
     */
    public void onCaptureError(int errorCode, String humanMessage) {
        if (currentState != State.CAPTURING && currentState != State.RECOVERING) return;
        lastCaptureErrorMs = System.currentTimeMillis();
        lastError = "codigo " + errorCode + " — " + humanMessage;
        adapter.stopCapture();
        final int gen = ++generation;
        transitionTo(State.RECOVERING, "Idle",
                "erro na captura (" + lastError + "), recuperando");
        long espera = (errorCode == 6 || errorCode == 7) ? 450L : COOLDOWN_POS_ERRO_MS;
        mainHandler.postDelayed(() -> {
            if (gen != generation) return;
            if (currentState == State.RECOVERING) {
                enterWakeOrIdle("recuperado apos erro de captura");
            }
        }, espera);
    }

    // ------------------------------------------------------------ processamento

    public void onProcessingStarted(String reason) {
        onProcessingStarted(reason, TIMEOUT_PROCESSAMENTO_MS);
    }

    public void onProcessingStarted(String reason, long timeoutMs) {
        adapter.stopWake();
        adapter.stopCapture();
        final int gen = ++generation;
        transitionTo(State.PROCESSING, "Think", reason);
        if (timeoutMs > 0) {
            mainHandler.postDelayed(() -> {
                if (gen != generation || currentState != State.PROCESSING) return;
                lastError = "processamento demorou demais";
                adapter.onProcessingTimeout();
                enterWakeOrIdle("timeout de processamento");
            }, timeoutMs);
        }
    }

    /** Processamento sincrono terminou sem fala (ex.: abriu outro app). */
    public void onProcessingFinished(String reason) {
        if (currentState != State.PROCESSING) return;
        generation++;
        enterWakeOrIdle(reason);
    }

    // ------------------------------------------------------------ fala

    public void speakResponse(String text, boolean ttsAvailable) {
        speakResponse(text, ttsAvailable, false);
    }

    public void speakResponse(String text, boolean ttsAvailable, boolean captureAfter) {
        captureAfterSpeech = captureAfter;
        if (text == null || text.trim().isEmpty() || !ttsAvailable) {
            afterSpeech("resposta exibida sem TTS");
            return;
        }
        adapter.stopWake();
        adapter.stopCapture();
        String id = "ludo_utt_" + (++utteranceCounter);
        final int gen = ++generation;
        transitionTo(State.SPEAKING, "Talk", "falando resposta");
        adapter.speakTts(text, id);
        // Destrave: se o callback de fim nao vier, volta sozinho.
        long limite = Math.min(30000L, 2500L + text.length() * 110L);
        mainHandler.postDelayed(() -> {
            if (gen == generation && currentState == State.SPEAKING) {
                onTtsFinished();
            }
        }, limite);
    }

    public void onTtsFinished() {
        if (currentState != State.SPEAKING) return;
        generation++;
        afterSpeech("fala concluida");
    }

    public void stopSpeaking(String reason) {
        if (currentState != State.SPEAKING) return;
        adapter.stopTts();
        generation++;
        captureAfterSpeech = false;
        enterWakeOrIdle(reason);
    }

    private void afterSpeech(String reason) {
        boolean capturar = captureAfterSpeech
                || (continuousConversation && activityForeground);
        captureAfterSpeech = false;
        if (capturar && activityForeground) {
            beginCapture(reason + " -> conversa continua");
        } else {
            enterWakeOrIdle(reason);
        }
    }

    // ------------------------------------------------------------ internos

    public void stopAllAndGoIdle(String reason) {
        generation++;
        mainHandler.removeCallbacksAndMessages(null);
        adapter.stopWake();
        adapter.stopCapture();
        adapter.stopTts();
        captureAfterSpeech = false;
        transitionTo(State.IDLE, "Idle", reason);
    }

    private void beginCapture(String reason) {
        long elapsed = System.currentTimeMillis() - lastCaptureErrorMs;
        if (elapsed < COOLDOWN_POS_ERRO_MS) {
            // Nao descarta o pedido: agenda para o fim do cooldown.
            final int gen = ++generation;
            transitionTo(State.RECOVERING, "Idle",
                    "aguardando cooldown pos-erro para capturar");
            mainHandler.postDelayed(() -> {
                if (gen == generation && activityForeground) beginCapture(reason);
            }, COOLDOWN_POS_ERRO_MS - elapsed + 60L);
            return;
        }
        adapter.stopWake();   // microfone exclusivo da captura
        adapter.stopTts();
        final int gen = ++generation;
        transitionTo(State.CAPTURING, "Listen", reason);
        adapter.startCapture();
        mainHandler.postDelayed(() -> {
            if (gen != generation || currentState != State.CAPTURING) return;
            lastError = "captura sem resultado nem erro (timeout)";
            adapter.stopCapture();
            adapter.onCaptureTimeout();
            onCaptureError(6, "silencio (ninguem falou)");
        }, TIMEOUT_CAPTURA_MS);
    }

    private void enterWakeOrIdle(String reason) {
        generation++;
        if (activityForeground && wakeEnabled) {
            adapter.stopCapture(); // microfone exclusivo do wake
            transitionTo(State.WAKE_VOSK, "Idle", reason + " -> wake ativo");
            adapter.startWake();
        } else {
            transitionTo(State.IDLE, "Idle", reason);
        }
    }

    private void transitionTo(State next, String visual3dState, String note) {
        currentState = next;
        lastNote = note == null ? "" : note;
        transitions++;
        adapter.onStateChanged(next, visual3dState, lastNote);
    }
}
