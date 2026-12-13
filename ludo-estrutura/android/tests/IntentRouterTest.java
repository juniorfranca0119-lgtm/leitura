package br.com.oppa;

/**
 * Testes simples do IntentRouter (javac + main com asserts).
 * Rodar:
 *   javac -encoding UTF-8 -d /tmp/ludo-test \
 *     android/app/src/main/java/br/com/oppa/IntentRouter.java \
 *     android/tests/IntentRouterTest.java
 *   java -cp /tmp/ludo-test br.com.oppa.IntentRouterTest
 */
public final class IntentRouterTest {

    private static final IntentRouter ROUTER = new IntentRouter();
    private static int total = 0;
    private static int falhas = 0;

    private static void espera(String entrada, IntentRouter.Type tipo) {
        espera(entrada, tipo, null, IntentRouter.Context.none());
    }

    private static void espera(String entrada, IntentRouter.Type tipo, String detalhe) {
        espera(entrada, tipo, detalhe, IntentRouter.Context.none());
    }

    private static void espera(String entrada, IntentRouter.Type tipo, String detalhe,
                               IntentRouter.Context ctx) {
        total++;
        IntentRouter.Decision d = ROUTER.route(entrada, ctx);
        boolean ok = d.type == tipo && (detalhe == null || detalhe.equals(d.detail));
        if (!ok) {
            falhas++;
            System.out.println("FALHA: \"" + entrada + "\" -> " + d
                    + " (esperado " + tipo + (detalhe == null ? "" : "/" + detalhe) + ")");
        }
    }

    public static void main(String[] args) {
        IntentRouter.Context coleta = new IntentRouter.Context(
                IntentRouter.PendingFlow.EMAIL_COLLECTION, false);
        IntentRouter.Context confirmacao = new IntentRouter.Context(
                IntentRouter.PendingFlow.CONFIRMATION, false);
        IntentRouter.Context tarefa = new IntentRouter.Context(
                IntentRouter.PendingFlow.NONE, true);

        // Normalizacao: acentos, caixa e pontuacao nao mudam a rota.
        espera("QUE HORAS SÃO?!", IntentRouter.Type.LOCAL_COMMAND, "horas");
        espera("  Pula!!  ", IntentRouter.Type.GESTURE, "Jump");
        espera("faz reverência", IntentRouter.Type.GESTURE, "Bow");

        // Parada so com intencao clara.
        espera("parar tarefa", IntentRouter.Type.STOP_TASK);
        espera("para", IntentRouter.Type.STOP_TASK);
        espera("para a tarefa agora", IntentRouter.Type.STOP_TASK, null, tarefa);
        espera("como cancelo minha assinatura?", IntentRouter.Type.FREE_CHAT);
        espera("quero cancelar o plano de internet", IntentRouter.Type.FREE_CHAT);
        espera("para onde você vai amanhã?", IntentRouter.Type.FREE_CHAT);
        espera("me conta uma história sobre parar o tempo", IntentRouter.Type.FREE_CHAT);

        // Fluxo pendente tem prioridade; cancelamento claro sai dele.
        espera("nome arroba exemplo ponto com", IntentRouter.Type.PENDING_FLOW,
                "EMAIL_COLLECTION", coleta);
        espera("sem assunto", IntentRouter.Type.PENDING_FLOW, "EMAIL_COLLECTION", coleta);
        espera("cancela", IntentRouter.Type.STOP_TASK, "cancelar_fluxo", coleta);
        espera("sim, pode enviar", IntentRouter.Type.PENDING_FLOW, "CONFIRMATION", confirmacao);
        espera("não, cancela isso", IntentRouter.Type.STOP_TASK, "cancelar_fluxo", confirmacao);

        // Gestos diretos x frases comuns.
        espera("acena", IntentRouter.Type.GESTURE, "Wave");
        espera("anda", IntentRouter.Type.GESTURE, "Walk");
        espera("comemora", IntentRouter.Type.GESTURE, "Happy");
        espera("concorda", IntentRouter.Type.GESTURE, "Nod");
        espera("nega", IntentRouter.Type.GESTURE, "ShakeHead");
        espera("como você pula?", IntentRouter.Type.FREE_CHAT);
        espera("pula o anúncio do YouTube", IntentRouter.Type.FREE_CHAT);

        // Wallet sempre demonstracao.
        espera("abrir carteira", IntentRouter.Type.WALLET);
        espera("qual meu saldo?", IntentRouter.Type.WALLET);
        espera("fazer um pix de cem reais", IntentRouter.Type.WALLET);
        espera("transferir dinheiro para o João", IntentRouter.Type.WALLET);

        // E-mail: verbo de acao sim; pergunta sobre e-mail, conversa.
        espera("manda um e-mail para nome@exemplo.com assunto Teste mensagem Olá",
                IntentRouter.Type.EMAIL_FLOW);
        espera("mande um email pro João", IntentRouter.Type.EMAIL_FLOW);
        espera("novo e-mail", IntentRouter.Type.EMAIL_FLOW);
        espera("quero enviar um e-mail", IntentRouter.Type.EMAIL_FLOW);
        espera("manda para nome arroba exemplo ponto com o relatório",
                IntentRouter.Type.EMAIL_FLOW);
        espera("como mando um e-mail pelo celular?", IntentRouter.Type.FREE_CHAT);
        espera("o que é um e-mail?", IntentRouter.Type.FREE_CHAT);
        espera("abrir gmail", IntentRouter.Type.AUTONOMY_TASK, "gmail");
        espera("buscar no gmail por boleto", IntentRouter.Type.AUTONOMY_TASK, "gmail");
        espera("caixa de entrada", IntentRouter.Type.AUTONOMY_TASK, "gmail");

        // Autonomia em aplicativo.
        espera("abre o YouTube e pesquisa música relaxante",
                IntentRouter.Type.AUTONOMY_TASK, "youtube_busca");
        espera("pesquisa música relaxante no YouTube",
                IntentRouter.Type.AUTONOMY_TASK, "youtube_busca");
        espera("manda uma mensagem no WhatsApp para a Maria",
                IntentRouter.Type.AUTONOMY_TASK, "mensagem_app");
        espera("abre a calculadora e soma dois mais dois",
                IntentRouter.Type.AUTONOMY_TASK, "abre_e_faz");
        espera("usa o bloco de notas para anotar a lista",
                IntentRouter.Type.AUTONOMY_TASK, "usa_para");
        espera("ativar autonomia", IntentRouter.Type.AUTONOMY_TASK, "ativar_autonomia");

        // Abrir app / site / pesquisa web.
        espera("abrir WhatsApp", IntentRouter.Type.OPEN_APP);
        espera("abre o Chrome", IntentRouter.Type.OPEN_APP);
        espera("entra no Instagram", IntentRouter.Type.OPEN_APP);
        espera("inicia a calculadora", IntentRouter.Type.OPEN_APP);
        espera("abrir site youtube.com", IntentRouter.Type.OPEN_URL);
        espera("pesquisar na web previsão do tempo", IntentRouter.Type.WEB_SEARCH);
        espera("busca por receitas de bolo", IntentRouter.Type.WEB_SEARCH);
        espera("pesquisa previsão do tempo", IntentRouter.Type.WEB_SEARCH);

        // Comandos locais ampliados.
        espera("que dia é hoje?", IntentRouter.Type.LOCAL_COMMAND, "data");
        espera("ajuda", IntentRouter.Type.LOCAL_COMMAND, "ajuda");
        espera("o que você faz?", IntentRouter.Type.LOCAL_COMMAND, "ajuda");
        espera("quem é você?", IntentRouter.Type.LOCAL_COMMAND, "quem_e_voce");
        espera("como você está?", IntentRouter.Type.LOCAL_COMMAND, "como_esta");
        espera("obrigado", IntentRouter.Type.LOCAL_COMMAND, "obrigado");
        espera("tchau", IntentRouter.Type.LOCAL_COMMAND, "tchau");
        espera("pode me chamar de Senhor Jun", IntentRouter.Type.LOCAL_COMMAND,
                "nome_preferido");
        espera("oi", IntentRouter.Type.LOCAL_COMMAND, "saudacao");

        // Conversa livre / explicacao vai ao cerebro.
        espera("me dá uma ideia de negócio pequeno", IntentRouter.Type.FREE_CHAT);
        espera("como funciona a fotossíntese?", IntentRouter.Type.FREE_CHAT);
        espera("por que o céu é azul?", IntentRouter.Type.FREE_CHAT);
        espera("", IntentRouter.Type.FREE_CHAT);

        System.out.println((total - falhas) + "/" + total + " testes do IntentRouter passaram");
        if (falhas > 0) System.exit(1);
    }
}
