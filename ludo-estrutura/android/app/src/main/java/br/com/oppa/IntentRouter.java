package br.com.oppa;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Roteador deterministico de intencoes do Ludo (pt-BR).
 *
 * Classe pura (sem Android) para ser testavel com javac + asserts.
 * Pedido de ACAO (e-mail, mensagem, operar app, pesquisar, gesto,
 * wallet) e decidido AQUI, antes do cerebro: o Gemini nunca "simula"
 * uma acao em texto. So conversa/pergunta livre segue para o modelo.
 *
 * Melhorias sobre o rascunho original:
 *  - normalizacao de acentos/caixa/pontuacao antes de qualquer regra;
 *  - "parar/cancelar" so vira STOP_TASK com intencao clara (frase
 *    curta de parada, ou fluxo/tarefa pendente): "como cancelo minha
 *    assinatura?" e "quero cancelar o plano" NAO param nada;
 *  - gestos diretos do Ludo 3D, Wallet (demonstracao), abrir app com
 *    variacoes e "abre X e faz Y" como autonomia;
 *  - pesquisa web x busca dentro de app (YouTube/Gmail) separadas;
 *  - e-mail so com verbo de acao ou fluxo pendente: pergunta SOBRE
 *    e-mail segue conversa;
 *  - comandos locais ampliados e fluxo pendente generico (coleta de
 *    e-mail/confirmacao) com prioridade e cancelamento.
 */
public final class IntentRouter {

    public enum Type {
        STOP_TASK,
        PENDING_FLOW,
        GESTURE,
        WALLET,
        EMAIL_FLOW,
        LOCAL_COMMAND,
        OPEN_APP,
        WEB_SEARCH,
        OPEN_URL,
        AUTONOMY_TASK,
        FREE_CHAT
    }

    public enum PendingFlow { NONE, EMAIL_COLLECTION, CONFIRMATION }

    /** Contexto minimo para decidir com seguranca. */
    public static final class Context {
        public final PendingFlow pendingFlow;
        public final boolean taskActive;

        public Context(PendingFlow pendingFlow, boolean taskActive) {
            this.pendingFlow = pendingFlow == null ? PendingFlow.NONE : pendingFlow;
            this.taskActive = taskActive;
        }

        public static Context none() { return new Context(PendingFlow.NONE, false); }
    }

    public static final class Decision {
        public final Type type;
        /** Texto original (trim), para o executor extrair campos. */
        public final String payload;
        /** Texto normalizado (sem acento/caixa/pontuacao). */
        public final String normalized;
        /** Detalhe: animacao do gesto, tipo do comando local, alvo etc. */
        public final String detail;
        /** Motivo curto da regra que casou (diagnostico). */
        public final String reason;

        public Decision(Type type, String payload, String normalized,
                        String detail, String reason) {
            this.type = type;
            this.payload = payload == null ? "" : payload;
            this.normalized = normalized == null ? "" : normalized;
            this.detail = detail == null ? "" : detail;
            this.reason = reason == null ? "" : reason;
        }

        @Override public String toString() {
            return type + (detail.isEmpty() ? "" : "/" + detail)
                    + " (" + reason + ")";
        }
    }

    private static final Pattern EMAIL_DIRETO =
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final String VERBO_EMAIL =
            "(manda|mande|mandar|envia|envie|enviar|escreve|escreva|escrever|"
            + "cria|crie|criar|prepara|prepare|preparar|redige|redija|redigir|"
            + "compoe|compor|dispara|dispare|disparar|responde|responda|responder)";

    /** Normaliza: minusculas, sem acentos, pontuacao vira espaco. */
    public static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        n = n.replaceAll("[^a-z0-9@. ]", " ").replaceAll(" +", " ").trim();
        return n;
    }

    /** Compatibilidade com o rascunho original. */
    public Decision route(String rawInput, boolean hasPendingEmailFlow) {
        return route(rawInput, new Context(
                hasPendingEmailFlow ? PendingFlow.EMAIL_COLLECTION : PendingFlow.NONE,
                false));
    }

    public Decision route(String rawInput, Context ctx) {
        if (ctx == null) ctx = Context.none();
        String text = rawInput == null ? "" : rawInput.trim();
        String n = normalize(text);
        if (n.isEmpty()) return new Decision(Type.FREE_CHAT, text, n, "", "vazio");
        String pad = " " + n + " ";
        int palavras = n.split(" ").length;

        // 1) Fluxo pendente (coleta/confirmacao) tem prioridade total:
        //    a resposta do usuario pertence ao fluxo, nao a conversa.
        //    Unica saida: cancelamento claro.
        if (ctx.pendingFlow != PendingFlow.NONE) {
            if (ehCancelamentoClaro(n, palavras)) {
                return new Decision(Type.STOP_TASK, text, n, "cancelar_fluxo",
                        "cancelamento durante fluxo pendente");
            }
            return new Decision(Type.PENDING_FLOW, text, n,
                    ctx.pendingFlow.name(), "fluxo pendente");
        }

        // 2) Parada so com intencao clara: frase curta de parada, ou
        //    tarefa ativa + imperativo curto. Nunca bloquear frase comum
        //    ("quero cancelar o plano", "para onde voce vai?").
        if (ehParadaClara(n, palavras, ctx.taskActive)) {
            return new Decision(Type.STOP_TASK, text, n, "parar", "parada clara");
        }

        // 3) Comandos locais que parecem pergunta mas sao locais
        //    ("quem e voce?", "o que voce faz?") antes da explicacao.
        String local = comandoLocal(n, pad);
        if (local != null && (local.equals("quem_e_voce") || local.equals("ajuda")
                || local.equals("nome_preferido") || local.equals("como_esta")
                || local.equals("horas") || local.equals("data"))) {
            return new Decision(Type.LOCAL_COMMAND, text, n, local, "local direto");
        }

        // 3b) Wallet/saldo antes da explicacao ("qual meu saldo?" e
        //     wallet; "como funciona a carteira?" segue conversa).
        if (ehWallet(n, pad) && !(ehPerguntaExplicacao(n)
                && !n.contains("saldo") && !temPedidoDeAcao(n))) {
            return new Decision(Type.WALLET, text, n, "wallet_demo", "wallet");
        }

        // 4) Pergunta de explicacao vai ao cerebro, salvo se vier com
        //    pedido de acao ("pode abrir o whatsapp?", "quero mandar...").
        if (ehPerguntaExplicacao(n) && !temPedidoDeAcao(n)) {
            return new Decision(Type.FREE_CHAT, text, n, "", "pergunta de explicacao");
        }

        // 5) Gestos diretos do Ludo 3D: imperativo curto, sem objeto de
        //    app/e-mail/pesquisa ("pula" sim; "pula o anuncio" nao).
        String gesto = gestoDireto(n, palavras);
        if (gesto != null) {
            return new Decision(Type.GESTURE, text, n, gesto, "gesto direto");
        }

        // 6) OPPA Wallet: sempre demonstracao nesta versao.
        if (ehWallet(n, pad)) {
            return new Decision(Type.WALLET, text, n, "wallet_demo", "wallet");
        }

        // 7) E-mail: so com verbo de acao (ou endereco + verbo). Abrir/
        //    buscar no Gmail e autonomia, nao fluxo de envio.
        if (ehBuscaGmail(n) || ehAbrirGmail(n)) {
            return new Decision(Type.AUTONOMY_TASK, text, n, "gmail", "abrir/buscar gmail");
        }
        if (ehPedidoEmail(n, text)) {
            return new Decision(Type.EMAIL_FLOW, text, n, "email", "pedido de e-mail");
        }

        // 8) Autonomia em aplicativo: mensagem, "abre X e faz Y",
        //    "usa X para Y", busca dentro do YouTube, ativar autonomia.
        String autonomia = autonomia(n, pad);
        if (autonomia != null) {
            return new Decision(Type.AUTONOMY_TASK, text, n, autonomia, "autonomia");
        }

        // 9) Abrir site / URL.
        if (n.matches(".*\\b(abre|abra|abrir|acessa|acesse|acessar)( o)? site\\b.*")
                || n.matches("^(abre|abra|abrir) [a-z0-9-]+\\.(com|com\\.br|net|org|io|app)\\b.*")) {
            return new Decision(Type.OPEN_URL, text, n, "site", "abrir site");
        }

        // 10) Pesquisar na web (explicito ou verbo de busca sozinho).
        if (ehPesquisaWeb(n)) {
            return new Decision(Type.WEB_SEARCH, text, n, "web", "pesquisa web");
        }

        // 11) Abrir aplicativo (variacoes de verbo).
        if (n.matches("^(pode |consegue |quero )?(abre|abra|abrir|entra|entre|entrar|"
                + "inicia|inicie|iniciar|executa|execute|executar|liga|ligue|ligar)"
                + "( no| na| o| a)?( aplicativo| app)? .+")) {
            return new Decision(Type.OPEN_APP, text, n, "app", "abrir aplicativo");
        }

        // 12) Comandos locais restantes (horas/data/saudacao etc.).
        if (local != null) {
            return new Decision(Type.LOCAL_COMMAND, text, n, local, "comando local");
        }

        // 13) Conversa livre (Gemini/backend).
        return new Decision(Type.FREE_CHAT, text, n, "", "conversa livre");
    }

    // ------------------------------------------------------------ regras

    private boolean ehCancelamentoClaro(String n, int palavras) {
        if (palavras > 5) return false;
        return n.matches("^(cancela|cancelar|esquece|deixa pra la|para|pare|parar|"
                + "cancela isso|cancelar isso|para com isso|nao quero mais|desiste|desistir)$")
                || n.startsWith("cancela ") && palavras <= 3
                || n.startsWith("esquece ") && palavras <= 3
                || palavras <= 4 && n.matches(".*\\b(cancela|cancelar)\\b.*");
    }

    private boolean ehParadaClara(String n, int palavras, boolean tarefaAtiva) {
        if (n.equals("parar") || n.equals("pare") || n.equals("para")
                || n.equals("parar tarefa") || n.equals("para a tarefa")
                || n.equals("pare a tarefa") || n.equals("cancelar tarefa")
                || n.equals("cancela a tarefa") || n.equals("cancelar tudo")
                || n.equals("para com isso") || n.equals("chega")) {
            return true;
        }
        // Com tarefa rodando, imperativo curto de parada tambem vale.
        return tarefaAtiva && palavras <= 4
                && n.matches("^(para|pare|parar|cancela|cancelar|interrompe|interromper)\\b.*");
    }

    public boolean ehPerguntaExplicacao(String n) {
        return n.matches(".*\\b(como funciona|como faco|como eu faco|como mando|"
                + "como enviar|como envio|o que e|o que significa|explica|explique|"
                + "me explica|por que|porque|qual e a diferenca|para que serve)\\b.*")
                || n.startsWith("como ") || n.startsWith("por que ")
                || n.startsWith("o que ") || n.startsWith("qual ");
    }

    private boolean temPedidoDeAcao(String n) {
        return n.matches(".*\\b(quero|preciso|gostaria|pode|consegue|da pra|dá pra)\\b.*"
                + "\\b(manda|mande|envia|envie|escreve|escreva|abre|abra|abrir|"
                + "pesquisa|pesquise|busca|busque|pula|acena)\\b.*");
    }

    /** Retorna o nome da animacao 3D ou null. */
    private String gestoDireto(String n, int palavras) {
        // Gesto e comando curto; frase longa com o verbo no meio e
        // conversa/autonomia ("pula o anuncio do youtube").
        boolean curto = palavras <= 5;
        boolean imperativo = n.matches("^(ludo )?(faz|faca|da|dá|mostra|mostre)? ?"
                + "(pula|pule|acena|acene|anda|ande|reverencia|comemora|comemore|"
                + "concorda|concorde|nega|negue|pensa|pense)\\b.*");
        if (!curto && !imperativo) return null;
        if (n.contains("anuncio") || n.contains("video") || n.contains("musica")) return null;
        if (n.matches(".*\\b(reverencia)\\b.*")) return "Bow";
        if (n.matches(".*\\b(pula|pule|pular|salta|salte|saltar)\\b.*")) return "Jump";
        if (n.matches(".*\\b(anda|ande|andar|caminha|caminhe|caminhar)\\b.*")) return "Walk";
        if (n.matches(".*\\b(comemora|comemore|comemorar|feliz|alegria)\\b.*")) return "Happy";
        if (n.matches(".*\\b(surpreso|surpresa|espantado|espanto)\\b.*")) return "Surprised";
        if (n.matches(".*\\b(concorda|concorde|concordar)\\b.*")
                || n.contains("acena que sim")) return "Nod";
        if (n.matches(".*\\b(nega|negue|negar)\\b.*")
                || n.contains("acena que nao")) return "ShakeHead";
        if (n.matches(".*\\b(acena|acene|acenar)\\b.*") || n.contains("da tchau")
                || n.contains("diga oi")) return "Wave";
        if (n.matches(".*\\b(pensa|pense|pensar)\\b.*")) return "Think";
        return null;
    }

    private boolean ehWallet(String n, String pad) {
        return n.contains("oppa wallet") || n.contains("carteira")
                || n.contains("meu saldo") || pad.contains(" saldo ")
                || n.contains("transfer") || n.contains("fazer um pix")
                || pad.contains(" pix ") || n.startsWith("pix ")
                || n.matches("^(pagar|paga|pague)\\b.*");
    }

    private boolean ehBuscaGmail(String n) {
        return n.matches(".*\\b(busca|busque|buscar|pesquisa|pesquise|pesquisar|"
                + "procura|procure|procurar|le|ler|ve|ver|mostra|mostre|mostrar)"
                + "( no| os| as)? (gmail|e mails?|emails?)( por| sobre)? .+");
    }

    private boolean ehAbrirGmail(String n) {
        return n.equals("abrir gmail") || n.equals("abre o gmail") || n.equals("abra o gmail")
                || n.equals("abrir e mail") || n.equals("abrir email")
                || n.contains("caixa de entrada") || n.equals("meus e mails")
                || n.equals("meus emails");
    }

    public boolean ehPedidoEmail(String n, String original) {
        if (ehPerguntaExplicacao(n) && !temPedidoDeAcao(n)) return false;
        String alvo = "(e mail|email|gmail)";
        if (n.matches(".*" + VERBO_EMAIL + "\\b.*" + alvo + "\\b.*")) return true;
        if (n.matches(".*" + alvo + "\\b.*" + VERBO_EMAIL + "\\b.*")) return true;
        if (n.matches(".*\\b(novo|nova) (e mail|email)\\b.*")) return true;
        if (n.matches(".*\\b(rascunho|mensagem) de (e mail|email)\\b.*")) return true;
        if (n.matches(".*\\b(quero|preciso|gostaria de|pode|consegue)\\b.*" + alvo + "\\b.*")
                && n.matches(".*" + VERBO_EMAIL + "\\b.*")) return true;
        // Endereco dito/escrito + verbo de envio, sem a palavra e-mail.
        boolean temEndereco = EMAIL_DIRETO.matcher(original == null ? "" : original).find()
                || n.contains(" arroba ");
        return temEndereco && n.matches(".*" + VERBO_EMAIL + "\\b.*");
    }

    private String autonomia(String n, String pad) {
        if (n.contains("ativar autonomia") || n.contains("ligar autonomia")
                || n.equals("acessibilidade") || n.contains("configurar acessibilidade")) {
            return "ativar_autonomia";
        }
        // Busca dentro do YouTube operando o app.
        if (n.matches(".*\\b(abre|abra|abrir|entra|entrar)( no| o)? youtube e "
                + "(pesquisa|pesquise|pesquisar|busca|busque|buscar|procura|procure|procurar)\\b.*")
                || n.matches(".*\\b(pesquisa|pesquise|pesquisar|busca|busque|buscar|"
                        + "procura|procure|procurar)( por)? .+ no youtube$")) {
            return "youtube_busca";
        }
        // Mensagem em aplicativo (agente confirma antes de enviar).
        if (n.matches(".*\\b(manda|mande|mandar|envia|envie|enviar|escreve|escreva|"
                + "escrever|responde|responder|fala|fale|falar)\\b.*"
                + "\\b(mensagem|whatsapp|telegram|instagram)\\b.*")) {
            return "mensagem_app";
        }
        // "Abre X e faz Y" / "entra no X e ..." / "usa X para Y".
        if (n.matches("^(abre|abra|abrir|entra|entre|entrar)( no| na| o| a)? .+ e .+")
                && !n.contains(" site ")) {
            return "abre_e_faz";
        }
        if (n.matches("^(usa|use|usar)( o| a)? .+ para .+")) return "usa_para";
        if (n.equals("ferramentas") || n.contains("quais aplicativos")
                || n.contains("listar aplicativos") || n.equals("abrir ferramentas")) {
            return "ferramentas";
        }
        return null;
    }

    private boolean ehPesquisaWeb(String n) {
        if (n.matches(".*\\b(pesquisa|pesquise|pesquisar|busca|busque|buscar|"
                + "procura|procure|procurar)( na| no)? (web|internet|google)( por)? .+")) {
            return true;
        }
        if (n.matches(".*\\b(pesquisa|pesquise|pesquisar|busca|busque|buscar) .+ na (web|internet)$")) {
            return true;
        }
        // Verbo de busca sozinho, sem app alvo: web (nunca conversa).
        return n.matches("^(pesquisa|pesquise|pesquisar|busca|busque|buscar|"
                + "procura|procure|procurar)( por)? .+")
                && !n.contains("youtube") && !n.contains("gmail");
    }

    /** Retorna o tipo do comando local ou null. */
    private String comandoLocal(String n, String pad) {
        if (n.matches(".*\\b(pode me chamar de|me chama de|me chame de|meu nome e)\\b.*")) {
            return "nome_preferido";
        }
        if (pad.contains(" que horas ") || pad.contains(" horas sao ")
                || pad.contains(" hora e ") || n.equals("horas")) return "horas";
        if (pad.contains(" que dia ") || pad.contains(" dia e hoje ")
                || pad.contains(" data de hoje ") || n.equals("que dia e hoje")) return "data";
        if (pad.contains(" o que voce faz ") || pad.contains(" ajuda ")
                || pad.contains(" me ajuda ") || pad.contains(" seus comandos ")
                || n.equals("ajuda")) return "ajuda";
        if (pad.contains(" quem e voce ") || pad.contains(" seu nome ")) return "quem_e_voce";
        if (pad.contains(" como voce esta ") || pad.contains(" tudo bem ")) return "como_esta";
        if (pad.contains(" obrigado ") || pad.contains(" obrigada ")
                || pad.contains(" valeu ")) return "obrigado";
        if (pad.contains(" tchau ") || pad.contains(" ate logo ")
                || pad.contains(" boa noite ")) return "tchau";
        if (n.equals("oi") || n.equals("ola") || pad.contains(" bom dia ")
                || pad.contains(" boa tarde ")) return "saudacao";
        return null;
    }
}
