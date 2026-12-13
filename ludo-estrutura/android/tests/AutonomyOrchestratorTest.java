package br.com.oppa;

/** Testes simples do AutonomyOrchestrator (javac + main com asserts). */
public final class AutonomyOrchestratorTest {

    private static int total = 0;
    private static int falhas = 0;

    private static void espera(String nome, boolean condicao) {
        total++;
        if (!condicao) {
            falhas++;
            System.out.println("FALHA: " + nome);
        }
    }

    public static void main(String[] args) {
        // Limite de 8 passos.
        AutonomyOrchestrator o = new AutonomyOrchestrator();
        o.begin("teste");
        boolean okLimite = true;
        for (int i = 0; i < AutonomyOrchestrator.MAX_STEPS; i++) {
            if (o.registerStep() != AutonomyOrchestrator.StopReason.NONE) okLimite = false;
        }
        espera("8 passos permitidos", okLimite);
        espera("9o passo para por limite",
                o.registerStep() == AutonomyOrchestrator.StopReason.STEP_LIMIT);

        // Repetir a mesma acao com a tela igual: parar sem executar.
        AutonomyOrchestrator o2 = new AutonomyOrchestrator();
        o2.begin("teste");
        espera("primeira acao ok",
                o2.checkBeforeAction("clicar:Enviar", "tela-A")
                        == AutonomyOrchestrator.StopReason.NONE);
        espera("tela mudou, segue",
                o2.observeAfterAction("tela-B") == AutonomyOrchestrator.StopReason.NONE);
        espera("mesma acao em tela nova ok",
                o2.checkBeforeAction("clicar:Enviar", "tela-B")
                        == AutonomyOrchestrator.StopReason.NONE);
        espera("sem mudanca uma vez, ainda segue",
                o2.observeAfterAction("tela-B") == AutonomyOrchestrator.StopReason.NONE);
        espera("repetir igual sem progresso para na hora",
                o2.checkBeforeAction("clicar:Enviar", "tela-B")
                        == AutonomyOrchestrator.StopReason.NO_PROGRESS);

        // Duas acoes diferentes sem mudanca seguidas: preso.
        AutonomyOrchestrator o3 = new AutonomyOrchestrator();
        o3.begin("teste");
        o3.checkBeforeAction("clicar:X", "tela-A");
        o3.observeAfterAction("tela-A");
        o3.checkBeforeAction("rolar", "tela-A");
        espera("duas sem progresso param",
                o3.observeAfterAction("tela-A")
                        == AutonomyOrchestrator.StopReason.NO_PROGRESS);

        // Parada do usuario e tela sensivel.
        AutonomyOrchestrator o4 = new AutonomyOrchestrator();
        o4.begin("teste");
        o4.requestStop();
        espera("usuario mandou parar",
                o4.registerStep() == AutonomyOrchestrator.StopReason.USER_STOP);
        AutonomyOrchestrator o5 = new AutonomyOrchestrator();
        o5.begin("teste");
        espera("tela sensivel bloqueia",
                o5.checkSensitive(true, "campo de senha")
                        == AutonomyOrchestrator.StopReason.SENSITIVE_SCREEN);
        espera("tela normal nao bloqueia",
                o5.checkSensitive(false, "") == AutonomyOrchestrator.StopReason.NONE);

        // Rotulos sensiveis.
        espera("senha e campo sensivel",
                AutonomyOrchestrator.isSensitiveFieldLabel("Digite sua senha"));
        espera("pin e campo sensivel",
                AutonomyOrchestrator.isSensitiveFieldLabel("PIN do cartão"));
        espera("assunto nao e sensivel",
                !AutonomyOrchestrator.isSensitiveFieldLabel("Assunto"));
        espera("confirmar pagamento proibido",
                AutonomyOrchestrator.isSensitiveActionLabel("Confirmar pagamento"));
        espera("enviar e-mail nao e proibido, so confirma",
                !AutonomyOrchestrator.isSensitiveActionLabel("Enviar")
                        && AutonomyOrchestrator.needsConfirmation("Enviar"));

        // Evidencia de e-mail enviado.
        espera("aviso de enviado confirma",
                AutonomyOrchestrator.evaluateEmailSent("mensagem enviada", false, false)
                        == AutonomyOrchestrator.EmailEvidence.CONFIRMED_SENT);
        espera("escrita fechou e inbox voltou confirma",
                AutonomyOrchestrator.evaluateEmailSent("caixa de entrada", false, true)
                        == AutonomyOrchestrator.EmailEvidence.CONFIRMED_SENT);
        espera("escrita aberta nao confirma",
                AutonomyOrchestrator.evaluateEmailSent("para assunto enviar", true, false)
                        == AutonomyOrchestrator.EmailEvidence.UNCONFIRMED);
        espera("sem evidencia nao confirma",
                AutonomyOrchestrator.evaluateEmailSent("gmail", false, false)
                        == AutonomyOrchestrator.EmailEvidence.UNCONFIRMED);

        System.out.println((total - falhas) + "/" + total
                + " testes do AutonomyOrchestrator passaram");
        if (falhas > 0) System.exit(1);
    }
}
