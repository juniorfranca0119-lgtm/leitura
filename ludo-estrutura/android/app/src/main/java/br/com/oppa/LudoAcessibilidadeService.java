package br.com.oppa;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Olhos e mãos do Ludo em outros aplicativos (autonomia real).
 *
 * O usuário ativa manualmente em Configurações > Acessibilidade > Ludo.
 * O serviço lê a árvore da tela atual e executa ações pontuais pedidas
 * pela MainActivity: clicar por texto/descrição, digitar em campo,
 * rolar e voltar. Nunca lê nem digita senhas: campos de senha são
 * mascarados no resumo e recusados na digitação.
 */
public class LudoAcessibilidadeService extends AccessibilityService {

    private static LudoAcessibilidadeService instancia;
    private String pacoteAtual = "";
    private String ultimoEstado = "desligado";
    private String ultimoErro = "nenhum";

    public String ultimoEstado() { return ultimoEstado; }
    public String ultimoErro() { return ultimoErro; }

    public static LudoAcessibilidadeService instancia() { return instancia; }
    public static boolean ativo() { return instancia != null; }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instancia = this;
        ultimoEstado = "ligado, aguardando tarefa";
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent evento) {
        if (evento != null && evento.getPackageName() != null)
            pacoteAtual = evento.getPackageName().toString();
    }

    @Override
    public void onInterrupt() { }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        if (instancia == this) instancia = null;
        ultimoEstado = "desligado";
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        if (instancia == this) instancia = null;
        super.onDestroy();
    }

    public String pacoteAtual() {
        AccessibilityNodeInfo raiz = getRootInActiveWindow();
        if (raiz != null && raiz.getPackageName() != null)
            return raiz.getPackageName().toString();
        return pacoteAtual;
    }

    // ------------------------------------------------------------ leitura
    private void coletar(AccessibilityNodeInfo no, List<AccessibilityNodeInfo> saida, int limite) {
        if (no == null || saida.size() >= limite) return;
        saida.add(no);
        for (int i = 0; i < no.getChildCount() && saida.size() < limite; i++)
            coletar(no.getChild(i), saida, limite);
    }

    private List<AccessibilityNodeInfo> todosOsNos() {
        List<AccessibilityNodeInfo> nos = new ArrayList<>();
        AccessibilityNodeInfo raiz = getRootInActiveWindow();
        if (raiz != null) coletar(raiz, nos, 400);
        return nos;
    }

    static String normalizar(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}", "").replaceAll("\\s+", " ").trim();
    }

    private static String rotulo(AccessibilityNodeInfo no) {
        CharSequence t = no.getText();
        CharSequence d = no.getContentDescription();
        CharSequence h = Build.VERSION.SDK_INT >= 26 ? no.getHintText() : null;
        StringBuilder sb = new StringBuilder();
        if (t != null && t.length() > 0) sb.append(t);
        if (d != null && d.length() > 0) {
            if (sb.length() > 0) sb.append(" | ");
            sb.append(d);
        }
        if (h != null && h.length() > 0) {
            if (sb.length() > 0) sb.append(" | dica: ");
            sb.append(h);
        }
        return sb.toString().trim();
    }

    /**
     * Resumo compacto da tela para o cérebro decidir o próximo passo.
     * Senhas nunca aparecem; textos longos são cortados.
     */
    public String resumoTela() {
        List<AccessibilityNodeInfo> nos = todosOsNos();
        StringBuilder sb = new StringBuilder();
        sb.append("Aplicativo atual: ").append(pacoteAtual()).append("\n");
        int mostrados = 0;
        for (AccessibilityNodeInfo no : nos) {
            if (mostrados >= 70) break;
            String r = rotulo(no);
            boolean editavel = no.isEditable();
            if (r.isEmpty() && !editavel && !no.isClickable()) continue;
            if (no.isPassword() || campoSensivel(no))
                r = "(campo sensivel — conteudo oculto)";
            if (r.length() > 90) r = r.substring(0, 90) + "…";
            String classe = no.getClassName() == null ? ""
                    : no.getClassName().toString().replaceFirst(".*\\.", "");
            sb.append("- [").append(classe).append("] \"").append(r).append("\"");
            if (editavel) sb.append(" (editável");
            if (no.isClickable()) sb.append(editavel ? ", clicável" : " (clicável");
            if (no.isFocused()) sb.append(editavel || no.isClickable() ? ", focado" : " (focado");
            if (editavel || no.isClickable() || no.isFocused()) sb.append(")");
            if (no.isScrollable()) sb.append(" (rolável)");
            sb.append("\n");
            mostrados++;
        }
        if (mostrados == 0) sb.append("(tela sem textos legíveis)\n");
        return sb.toString();
    }

    /** Campo que nunca pode ser lido nem digitado. */
    public boolean campoSensivel(AccessibilityNodeInfo no) {
        if (no == null) return false;
        if (no.isPassword()) return true;
        return no.isEditable()
                && AutonomyOrchestrator.isSensitiveFieldLabel(rotulo(no));
    }

    /**
     * Motivo da tela sensivel ("" se nao for): senha, PIN, codigo,
     * pagamento, cobranca ou autenticacao. O agente para na hora.
     */
    public String motivoTelaSensivel() {
        for (AccessibilityNodeInfo no : todosOsNos()) {
            if (no.isPassword()) return "campo de senha";
            if (campoSensivel(no)) return "campo sensivel (senha/PIN/codigo/cartao)";
            String r = normalizar(rotulo(no));
            if (r.contains("digite sua senha") || r.contains("informe sua senha")
                    || r.contains("sua senha") || r.contains("codigo de verificacao")
                    || r.contains("digite o pin") || r.contains("informe o pin")
                    || r.contains("senha do cartao") || r.contains("confirmar pagamento")
                    || r.contains("autorizar pagamento") || r.contains("pagar agora")
                    || r.contains("confirmar compra") || r.contains("finalizar compra")
                    || r.contains("autorizar cobranca") || r.contains("confirmar cobranca")
                    || r.contains("confirmar transferencia")
                    || r.contains("autenticacao") || r.contains("dois fatores")
                    || r.contains("biometria"))
                return "tela de senha/codigo/pagamento/autenticacao";
        }
        return "";
    }

    /** Tela pedindo senha/PIN/código ou pagamento: o agente deve parar. */
    public boolean telaSensivel() {
        boolean sensivel = !motivoTelaSensivel().isEmpty();
        if (sensivel) {
            ultimoEstado = "bloqueado: tela sensivel";
            ultimoErro = motivoTelaSensivel();
        }
        return sensivel;
    }

    /**
     * Impressao digital da arvore da tela (pacote + rotulos/classes/
     * posicoes, sem conteudo de campo sensivel), para detectar se a
     * tela mudou apos uma acao. Nao expoe texto de senha/campo sensivel.
     */
    public String fingerprintTela() {
        StringBuilder sb = new StringBuilder(pacoteAtual());
        for (AccessibilityNodeInfo no : todosOsNos()) {
            String r = campoSensivel(no) ? "(sensivel)" : normalizar(rotulo(no));
            if (r.length() > 60) r = r.substring(0, 60);
            Rect b = new Rect();
            no.getBoundsInScreen(b);
            sb.append('|').append(r).append(':')
              .append(no.isClickable() ? 'c' : '-')
              .append(no.isEditable() ? 'e' : '-')
              .append(no.isFocused() ? 'f' : '-')
              .append(b.left / 40).append(',').append(b.top / 40);
        }
        return Integer.toHexString(sb.toString().hashCode()) + ":" + sb.length();
    }

    /**
     * Evidencia de e-mail enviado no Gmail. Retorna a evidencia ou ""
     * se nao houver prova na tela (escrita ainda aberta, sem aviso).
     */
    public String evidenciaEmailEnviado() {
        boolean escritaAberta = false;
        boolean inbox = false;
        StringBuilder textos = new StringBuilder();
        for (AccessibilityNodeInfo no : todosOsNos()) {
            if (campoSensivel(no)) continue;
            String r = normalizar(rotulo(no));
            textos.append(' ').append(r);
            if (no.isEditable() && (r.contains("para") || r.contains("assunto")
                    || r.contains("escrever e mail") || r.contains("compose"))) {
                escritaAberta = true;
            }
            if (r.contains("caixa de entrada") || r.contains("inbox")
                    || r.contains("pesquisar no gmail") || r.contains("search in mail")) {
                inbox = true;
            }
        }
        AutonomyOrchestrator.EmailEvidence ev = AutonomyOrchestrator.evaluateEmailSent(
                textos.toString(), escritaAberta, inbox);
        if (ev == AutonomyOrchestrator.EmailEvidence.CONFIRMED_SENT) {
            ultimoEstado = "e-mail enviado com evidencia na tela";
            return textos.toString().contains("enviada")
                    || textos.toString().contains("enviado")
                    ? "aviso de enviado visivel no Gmail"
                    : "escrita fechou e a caixa de entrada voltou";
        }
        ultimoErro = "sem evidencia de envio na tela";
        return "";
    }

    public boolean telaContem(String trecho) {
        String alvo = normalizar(trecho);
        if (alvo.isEmpty()) return false;
        for (AccessibilityNodeInfo no : todosOsNos())
            if (!campoSensivel(no) && normalizar(rotulo(no)).contains(alvo)) return true;
        return false;
    }

    // ------------------------------------------------------------- ações
    private AccessibilityNodeInfo clicavelDe(AccessibilityNodeInfo no) {
        AccessibilityNodeInfo atual = no;
        for (int i = 0; i < 6 && atual != null; i++) {
            if (atual.isClickable() && atual.isEnabled()) return atual;
            atual = atual.getParent();
        }
        return null;
    }

    /** Clica no primeiro elemento cujo texto/descrição contém um dos alvos. */
    public boolean clicarPorTexto(String... alvos) {
        for (String alvoBruto : alvos) {
            if (AutonomyOrchestrator.isSensitiveActionLabel(alvoBruto)) {
                ultimoErro = "clique bloqueado em alvo sensivel";
                ultimoEstado = "bloqueado: acao sensivel";
                return false;
            }
        }
        if (telaSensivel()) return false;
        List<AccessibilityNodeInfo> nos = todosOsNos();
        for (String alvoBruto : alvos) {
            String alvo = normalizar(alvoBruto);
            if (alvo.isEmpty()) continue;
            // 1ª passada: igualdade; 2ª: contém.
            for (int passada = 0; passada < 2; passada++) {
                for (AccessibilityNodeInfo no : nos) {
                    if (campoSensivel(no)) continue;
                    String r = normalizar(rotulo(no));
                    boolean casa = passada == 0 ? r.equals(alvo) : r.contains(alvo);
                    if (!casa) continue;
                    AccessibilityNodeInfo clicavel = clicavelDe(no);
                    if (clicavel != null
                            && clicavel.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        ultimoEstado = "clicou em elemento da tela";
                        return true;
                    }
                    if (tocarNo(no)) {
                        ultimoEstado = "tocou em elemento da tela";
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Toque por gesto no centro do elemento (quando ACTION_CLICK falha). */
    public boolean tocarNo(AccessibilityNodeInfo no) {
        if (no == null) return false;
        Rect limites = new Rect();
        no.getBoundsInScreen(limites);
        if (limites.width() <= 0 || limites.height() <= 0) return false;
        Path caminho = new Path();
        caminho.moveTo(limites.centerX(), limites.centerY());
        GestureDescription gesto = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(caminho, 0, 60))
                .build();
        return dispatchGesture(gesto, null, null);
    }

    /**
     * Digita num campo editável. Se dicas forem dadas, procura o campo
     * cuja dica/texto/descrição casa; senão usa o focado ou o primeiro
     * editável vazio. Recusa campo de senha.
     */
    public boolean digitarEmCampo(String texto, String... dicas) {
        if (telaSensivel()) return false;
        for (String dica : dicas) {
            if (AutonomyOrchestrator.isSensitiveFieldLabel(dica)) {
                ultimoErro = "digitacao bloqueada em campo sensivel";
                return false;
            }
        }
        List<AccessibilityNodeInfo> editaveis = new ArrayList<>();
        for (AccessibilityNodeInfo no : todosOsNos())
            if (no.isEditable() && !campoSensivel(no) && no.isEnabled()) editaveis.add(no);
        if (editaveis.isEmpty()) return false;

        AccessibilityNodeInfo escolhido = null;
        for (String dicaBruta : dicas) {
            String dica = normalizar(dicaBruta);
            if (dica.isEmpty()) continue;
            for (AccessibilityNodeInfo no : editaveis) {
                String r = normalizar(rotulo(no));
                if (r.equals(dica) || r.contains(dica)) { escolhido = no; break; }
            }
            if (escolhido != null) break;
        }
        if (escolhido == null)
            for (AccessibilityNodeInfo no : editaveis)
                if (no.isFocused()) { escolhido = no; break; }
        if (escolhido == null)
            for (AccessibilityNodeInfo no : editaveis) {
                CharSequence t = no.getText();
                if (t == null || t.length() == 0) { escolhido = no; break; }
            }
        if (escolhido == null) escolhido = editaveis.get(0);

        escolhido.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        escolhido.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto);
        boolean ok = escolhido.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (!ok) {
            // Reserva: colar via área de transferência.
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("ludo", texto));
                ok = escolhido.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            }
        }
        ultimoEstado = ok ? "digitou em campo da tela" : "nao conseguiu digitar";
        if (!ok) ultimoErro = "digitacao nao aceita pelo campo";
        return ok;
    }

    /** Enter no campo focado (confirmar destinatário/busca). */
    public boolean pressionarEnter() {
        for (AccessibilityNodeInfo no : todosOsNos()) {
            if (!no.isFocused()) continue;
            if (Build.VERSION.SDK_INT >= 30
                    && no.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId()))
                return true;
            return false;
        }
        return false;
    }

    public boolean rolar(boolean paraFrente) {
        for (AccessibilityNodeInfo no : todosOsNos()) {
            if (!no.isScrollable()) continue;
            int acao = paraFrente ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
            if (no.performAction(acao)) return true;
        }
        // Reserva: gesto de deslizar no meio da tela.
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        float x = dm.widthPixels / 2f;
        float y1 = dm.heightPixels * (paraFrente ? 0.75f : 0.3f);
        float y2 = dm.heightPixels * (paraFrente ? 0.3f : 0.75f);
        Path caminho = new Path();
        caminho.moveTo(x, y1);
        caminho.lineTo(x, y2);
        GestureDescription gesto = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(caminho, 0, 300))
                .build();
        return dispatchGesture(gesto, null, null);
    }

    public boolean voltar() { return performGlobalAction(GLOBAL_ACTION_BACK); }
    public boolean inicio() { return performGlobalAction(GLOBAL_ACTION_HOME); }
}
