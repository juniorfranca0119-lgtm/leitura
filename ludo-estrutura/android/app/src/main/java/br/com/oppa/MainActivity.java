package br.com.oppa;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.SearchManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.media.AudioManager;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Switch;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.MotionEvent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ludo (desenvolvido pela OPPA) — interface em Views programáticas.
 *
 * Sem Compose e sem nenhuma biblioteca externa: só APIs nativas do Android.
 * Motivo: o build manual com Compose fechava na abertura no aparelho;
 * esta versão abre em qualquer Android 8+ e mantém voz, ativação "Ludo!",
 * estados, memória local do nome preferido e chat com o backend.
 */
public class MainActivity extends Activity {

    enum Estado { IDLE, LISTENING, THINKING, SPEAKING, EXECUTING, SUCCESS, ERROR, HAPPY, CURIOUS }

    private static final int COR_FUNDO = Color.rgb(5, 8, 24);
    private static final int COR_PAINEL = Color.rgb(10, 20, 48);
    private static final int COR_NEON = Color.rgb(0, 200, 255);
    private static final int COR_NEON2 = Color.rgb(0, 140, 255);
    private static final int COR_TEXTO = Color.WHITE;
    private static final int COR_SUAVE = Color.rgb(170, 205, 255);
    private static final int REQ_MIC = 42;
    private static final int REQ_VOZ_SISTEMA = 43;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;

    private TextView bolha;
    private TextView estadoTxt;
    private TextView ouvidoTxt;
    private TextView diagMic;
    private TextView diagOuvindo;
    private TextView diagVoz;
    private TextView diagCopiavel;
    private final ArrayList<String> eventos = new ArrayList<>();
    private OndaView onda;
    private TextView conversa;
    private PalcoView palco;
    // Ludo 3D (GLB com animacoes) em WebView local offline sobre o palco 2D;
    // se falhar no aparelho, a imagem 2D continua (fallback automatico).
    private WebView web3d;
    private boolean ludo3dPronto = false;
    private String estado3d = "carregando 3D...";
    private String ultimoConsole3d = "";
    private TextView diag3d;
    private MicView botaoMic;
    private Switch escutaLudo;
    private Switch conversaContinua;
    private ArrayList<IconeView> navIcones;
    private ArrayList<TextView> navRotulos;
    private ArrayList<LinearLayout> navItens;
    private LinearLayout painelHome;
    private LinearLayout painelConversar;
    private LinearLayout painelConfig;
    private TextView statusLinha;
    private ScrollView scrollPrincipal;
    private LinearLayout painelFerramentas;
    private LinearLayout painelWallet;
    private EditText campoApp;
    private EditText campoBuscaWeb;
    private EditText campoBuscaGmail;
    private EditText campoEmailPara;
    private EditText campoEmailAssunto;
    private EditText campoEmailCorpo;
    private EditText campoBackend;
    private EditText campoGemini;
    private EditText campoNome;
    private EditText campoTexto;
    private TextView statusAutonomia;
    private TextView logTarefa;

    // Autonomia real (agente de acessibilidade): tarefa em andamento,
    // passos registrados e cancelamento pelo usuário a qualquer momento.
    private boolean tarefaAtiva = false;
    private volatile boolean tarefaCancelada = false;
    private int tarefaGeracao = 0;
    private final ArrayList<String> passosTarefa = new ArrayList<>();

    // Coleta de e-mail por voz/texto, um campo por vez (0=nenhuma,
    // 1=destinatario, 2=assunto, 3=mensagem). Pedido de e-mail NUNCA
    // cai no Gemini: o roteador de intencoes trata antes do cerebro.
    private int etapaColetaEmail = 0;
    private String emailPendentePara = "";
    private String emailPendenteAssunto = null;
    private String emailPendenteCorpo = null;
    private String emailPendenteNome = "";

    private Estado estado = Estado.IDLE;
    private SpeechRecognizer reconhecedor;
    private boolean ouvindo = false;
    private TextToSpeech tts;
    private boolean ttsPronto = false;
    private boolean falando = false;
    private boolean ttsCriando = false;
    private Runnable falaPendente;
    private boolean sessaoMic = false;
    private boolean aguardandoComando = false;
    private boolean abrirSistemaAposFala = false;
    private boolean comandoPendentePermissao = false;
    private boolean reinicioAgendado = false;
    private int errosSeguidos = 0;
    private int falhasPersistentes = 0;
    private int geracaoEscuta = 0;
    private boolean emPrimeiroPlano = false;
    private boolean escutaUnica = false;
    private boolean usarVozSistema = false;
    private String ultimoErroVoz = "nenhum";
    private String ultimoOuvido = "—";
    private String estadoTts = "não iniciado";
    private Runnable reinicioPendente;
    private Runnable destraveFala;
    private int conversaId = -1;
    private String estadoCerebro = "não testado";
    private final ArrayList<String[]> historicoCerebro = new ArrayList<>();
    private long ultimaAtivacaoMs = 0;
    private long modoConversaAteMs = 0;
    private String parcialPendente = "";
    // Motor de ativacao offline (Vosk, Apache-2.0): escuta continua local
    // com gramatica restrita, sem sessoes/apitos do SpeechRecognizer.
    private org.vosk.Model voskModelo;
    private org.vosk.android.SpeechService voskServico;
    private boolean voskRodando = false;
    private boolean voskPreparando = false;
    private boolean voskFalhou = false;
    private String estadoWake = "desligado";

    // v0.9.0: roteador de intencoes + maquina de estados de voz +
    // orquestrador de autonomia como classes proprias (testaveis).
    private final IntentRouter roteador = new IntentRouter();
    private VoiceStateMachine maquinaVoz;
    private final AutonomyOrchestrator orquestrador = new AutonomyOrchestrator();
    private boolean confirmacaoPendente = false;
    private String ultimaDecisaoRoteador = "nenhuma";
    private int processamentoGeracao = 0;
    private TextView diagSubsistemas;
    private final Map<String, String[]> subsistemas = new LinkedHashMap<>();
    {
        subsistemas.put("Vosk", new String[]{"desligado", "nenhum"});
        subsistemas.put("SpeechRecognizer", new String[]{"parado", "nenhum"});
        subsistemas.put("TTS", new String[]{"nao iniciado", "nenhum"});
        subsistemas.put("Gemini", new String[]{"nao testado", "nenhum"});
        subsistemas.put("Acessibilidade", new String[]{"desligada", "nenhum"});
        subsistemas.put("WebView 3D", new String[]{"carregando", "nenhum"});
    }

    private void registrarSubsistema(String nome, String estadoSub, String erro) {
        String[] atual = subsistemas.get(nome);
        if (atual == null) return;
        if (estadoSub != null) atual[0] = estadoSub;
        if (erro != null) atual[1] = erro;
    }
    private final boolean[] apitosSilenciados = new boolean[2];
    private long inicioAnim = System.currentTimeMillis();

    // ------------------------------------------------------------------ ciclo
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("ludo", MODE_PRIVATE);
        logEvento("app abriu (0.9.0); reconhecedor disponivel="
                + SpeechRecognizer.isRecognitionAvailable(this)
                + "; microfone=" + (temPermissaoMic() ? "liberado" : "bloqueado"));
        conversaId = prefs.getInt("conversation_id", -1);
        maquinaVoz = criarMaquinaVoz();
        try {
            setContentView(montarTela());
        } catch (Throwable t) {
            TextView erro = new TextView(this);
            erro.setText("Ludo encontrou um erro ao abrir:\n" + t);
            erro.setTextColor(Color.WHITE);
            erro.setBackgroundColor(COR_FUNDO);
            erro.setPadding(dp(24), dp(24), dp(24), dp(24));
            setContentView(erro);
            return;
        }
        String nome = nomePreferido();
        bolha.setText(nome.isEmpty()
                ? "Olá! Eu sou o Ludo! Como posso ajudar você hoje?"
                : "Olá, " + nome + "! Eu sou o Ludo! Como posso ajudar você hoje?");
        definirEstado(Estado.HAPPY);
        ui.postDelayed(() -> definirEstado(Estado.IDLE), 2500);
        animar();
        atualizarDiagnostico();
        garantirTts(() -> atualizarDiagnostico());
        maquinaVoz.setContinuousConversation(
                prefs.getBoolean("continua_optin", false));
        maquinaVoz.setWakeEnabled(prefs.getBoolean("escuta_ludo_optin", false));
        mostrarOuvido(escutaLudo.isChecked()
                ? "Aguardando você dizer “Ludo”…"
                : "Toque no microfone e fale.");
        iniciarLudo3d();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web3d != null) web3d.onResume();
        emPrimeiroPlano = true;
        if (maquinaVoz != null) {
            maquinaVoz.setActivityForeground(true);
            if (escutaLudo != null) maquinaVoz.setWakeEnabled(escutaLudo.isChecked());
            if (conversaContinua != null)
                maquinaVoz.setContinuousConversation(conversaContinua.isChecked());
        }
        atualizarDiagnostico();
        atualizarStatusAutonomia();
        if (getIntent() != null && getIntent().getBooleanExtra("parar_tarefa", false)) {
            getIntent().removeExtra("parar_tarefa");
            pararTarefa("você tocou em parar");
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("parar_tarefa", false)) {
            intent.removeExtra("parar_tarefa");
            pararTarefa("você tocou em parar");
        }
    }

    @Override
    protected void onPause() {
        if (web3d != null) web3d.onPause();
        emPrimeiroPlano = false;
        falando = false;
        if (maquinaVoz != null) maquinaVoz.setActivityForeground(false);
        restaurarApitos();
        cancelarReinicio();
        geracaoEscuta++;
        pararEscuta();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        emPrimeiroPlano = false;
        restaurarApitos();
        cancelarReinicio();
        if (destraveFala != null) ui.removeCallbacks(destraveFala);
        geracaoEscuta++;
        if (maquinaVoz != null) maquinaVoz.destroy();
        pararEscuta();
        if (reconhecedor != null) { reconhecedor.destroy(); reconhecedor = null; }
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
        if (web3d != null) { web3d.destroy(); web3d = null; }
        super.onDestroy();
    }

    // ------------------------------------------------------------------- tela
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private float dpf(float v) { return v * getResources().getDisplayMetrics().density; }

    private GradientDrawable fundo(int cor, int raio, int borda) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(cor);
        g.setCornerRadius(dp(raio));
        if (borda != 0) g.setStroke(dp(1), borda);
        return g;
    }

    private TextView texto(String s, float tamanho, int cor, boolean negrito) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(tamanho);
        t.setTextColor(cor);
        if (negrito) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button botao(String s, float tamanho) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(tamanho);
        b.setTextColor(COR_TEXTO);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setBackground(fundo(COR_PAINEL, 18, COR_NEON2));
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        return b;
    }

    private LinearLayout linha() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private View montarTela() {
        FrameLayout tela = new FrameLayout(this);
        tela.setBackground(new FundoDrawable());

        ScrollView scroll = new ScrollView(this);
        scrollPrincipal = scroll;
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        FrameLayout.LayoutParams scrollLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        scrollLp.bottomMargin = dp(72); // nada fica escondido atras da navegacao
        tela.addView(scroll, scrollLp);

        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setPadding(dp(18), dp(12), dp(18), dp(20));
        scroll.addView(raiz, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Topo: planeta desenhado + marca OPPA + engrenagem circular
        LinearLayout topo = linha();
        topo.addView(new IconeView(this, "planeta", COR_NEON),
                new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout titulos = new LinearLayout(this);
        titulos.setOrientation(LinearLayout.VERTICAL);
        titulos.setPadding(dp(8), 0, 0, 0);
        TextView marca = texto("OPPA", 30, COR_NEON, true);
        marca.setLetterSpacing(0.06f);
        marca.setIncludeFontPadding(false);
        titulos.addView(marca);
        TextView subtitulo = texto("Ludo — Seu Assistente Pessoal Inteligente · v0.9.0", 12.5f, COR_SUAVE, false);
        subtitulo.setIncludeFontPadding(false);
        titulos.addView(subtitulo);
        topo.addView(titulos, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        IconeView engrenagem = new IconeView(this, "engrenagem", COR_NEON);
        engrenagem.setBackground(fundo(Color.argb(70, 0, 70, 140), 24, COR_NEON2));
        engrenagem.setContentDescription("Configurações");
        engrenagem.setOnClickListener(v -> abaSelecionada("Perfil"));
        topo.addView(engrenagem, new LinearLayout.LayoutParams(dp(48), dp(48)));
        raiz.addView(topo);

        // Balão de fala com rabinho, como na referência
        bolha = texto("", 16.5f, COR_TEXTO, false);
        bolha.setLineSpacing(0, 1.12f);
        bolha.setBackground(new BalaoDrawable());
        bolha.setPadding(dp(18), dp(13), dp(18), dp(20));
        LinearLayout.LayoutParams bolhaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bolhaLp.topMargin = dp(12);
        bolhaLp.leftMargin = dp(58);
        bolhaLp.rightMargin = dp(4);
        raiz.addView(bolha, bolhaLp);

        // Home limpa (v0.9.0): palco 3D, estado/onda, microfone grande e
        // campo de texto discreto. Diagnostico, atalhos e historico vivem
        // nas abas Perfil/Ferramentas/Conversar.
        painelHome = new LinearLayout(this);
        painelHome.setOrientation(LinearLayout.VERTICAL);
        raiz.addView(painelHome);

        // Palco holográfico: personagem transparente, brilho, anéis e pedestal
        palco = new PalcoView(this);
        palco.setContentDescription("Ludo, o ETzinho oficial da OPPA");
        palco.setOnClickListener(v -> toqueNoLudo());
        int alturaPalco = Math.max(dp(240), Math.min(dp(315),
                Math.round(getResources().getDisplayMetrics().heightPixels * 0.34f)));
        FrameLayout palcoBox = new FrameLayout(this);
        palcoBox.addView(palco, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        web3d = new WebView(this);
        web3d.setBackgroundColor(Color.TRANSPARENT);
        web3d.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        web3d.setAlpha(0f); // renderiza, mas so aparece apos load+animacao
        web3d.setVisibility(View.VISIBLE);
        web3d.setContentDescription("Ludo 3D — toque para acenar, arraste para girar");
        palcoBox.addView(web3d, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams palcoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, alturaPalco);
        palcoLp.topMargin = dp(-4);
        painelHome.addView(palcoBox, palcoLp);

        estadoTxt = texto("Toque no microfone e fale", 15, COR_NEON, true);
        estadoTxt.setGravity(Gravity.CENTER);
        estadoTxt.setIncludeFontPadding(false);
        painelHome.addView(estadoTxt);

        onda = new OndaView(this);
        LinearLayout.LayoutParams ondaLp = new LinearLayout.LayoutParams(dp(190), dp(26));
        ondaLp.gravity = Gravity.CENTER_HORIZONTAL;
        ondaLp.topMargin = dp(2);
        painelHome.addView(onda, ondaLp);

        ouvidoTxt = texto("", 13, COR_SUAVE, false);
        ouvidoTxt.setGravity(Gravity.CENTER);
        ouvidoTxt.setIncludeFontPadding(false);
        LinearLayout.LayoutParams ouvidoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ouvidoLp.topMargin = dp(2);
        painelHome.addView(ouvidoTxt, ouvidoLp);

        // Linha de status discreta (diagnostico completo fica no Perfil)
        statusLinha = texto("", 12, COR_SUAVE, false);
        statusLinha.setGravity(Gravity.CENTER);
        statusLinha.setIncludeFontPadding(false);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = dp(6);
        painelHome.addView(statusLinha, statusLp);

        // Microfone grande desenhado em Canvas
        botaoMic = new MicView(this);
        botaoMic.setContentDescription("Microfone — diga Ludo");
        LinearLayout.LayoutParams micLp = new LinearLayout.LayoutParams(dp(84), dp(84));
        micLp.gravity = Gravity.CENTER_HORIZONTAL;
        micLp.topMargin = dp(12);
        botaoMic.setOnClickListener(v -> toqueMicrofone());
        painelHome.addView(botaoMic, micLp);
        TextView diga = texto("Toque no microfone e fale", 18, COR_NEON, true);
        diga.setGravity(Gravity.CENTER);
        diga.setIncludeFontPadding(false);
        painelHome.addView(diga);


        LinearLayout envio = linha();
        LinearLayout.LayoutParams envioLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        envioLp.topMargin = dp(14);
        envio.setLayoutParams(envioLp);
        campoTexto = new EditText(this);
        campoTexto.setHint("Escrever para o Ludo…");
        campoTexto.setHintTextColor(COR_SUAVE);
        campoTexto.setTextColor(COR_TEXTO);
        campoTexto.setTextSize(15);
        campoTexto.setBackground(fundo(Color.argb(105, 8, 24, 60), 18, Color.argb(110, 0, 150, 255)));
        campoTexto.setPadding(dp(14), dp(11), dp(14), dp(11));
        LinearLayout.LayoutParams campoLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        campoLp.rightMargin = dp(8);
        campoTexto.setSingleLine(true);
        campoTexto.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        campoTexto.setOnEditorActionListener((v, acao, ev) -> {
            String msg = campoTexto.getText().toString().trim();
            if (!msg.isEmpty()) { campoTexto.setText(""); processarMensagem(msg); }
            return true;
        });
        envio.addView(campoTexto, campoLp);
        Button enviar = botao("Enviar", 15);
        enviar.setBackground(fundo(Color.rgb(0, 95, 180), 18, COR_NEON));
        enviar.setOnClickListener(v -> {
            String msg = campoTexto.getText().toString().trim();
            if (!msg.isEmpty()) { campoTexto.setText(""); processarMensagem(msg); }
        });
        envio.addView(enviar, new LinearLayout.LayoutParams(dp(92), dp(48)));
        painelHome.addView(envio);


        painelConversar = montarConversar();
        painelConversar.setVisibility(View.GONE);
        raiz.addView(painelConversar);
        painelConfig = montarConfig();
        painelConfig.setVisibility(View.GONE);
        raiz.addView(painelConfig);
        painelFerramentas = montarFerramentas();
        painelFerramentas.setVisibility(View.GONE);
        raiz.addView(painelFerramentas);
        painelWallet = montarWallet();
        painelWallet.setVisibility(View.GONE);
        raiz.addView(painelWallet);

        // Navegação inferior fixa, sempre visível
        LinearLayout nav = linha();
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(8), dp(7), dp(8), dp(7));
        nav.setBackground(fundo(Color.argb(238, 4, 12, 34), 0, 0));
        String[][] abas = {{"Início", "casa"}, {"Conversar", "chat"},
                {"Ferramentas", "ferramentas"}, {"Wallet", "foguete"}, {"Perfil", "usuario"}};
        navIcones = new ArrayList<>();
        navRotulos = new ArrayList<>();
        navItens = new ArrayList<>();
        for (String[] aba : abas) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            IconeView icone = new IconeView(this, aba[1], COR_SUAVE);
            TextView rotulo = texto(aba[0], 10.5f, COR_SUAVE, false);
            rotulo.setSingleLine(true);
            rotulo.setGravity(Gravity.CENTER);
            rotulo.setIncludeFontPadding(false);
            item.addView(icone, new LinearLayout.LayoutParams(dp(25), dp(25)));
            item.addView(rotulo);
            final String nomeAba = aba[0];
            item.setOnClickListener(v -> abaSelecionada(nomeAba));
            navIcones.add(icone);
            navRotulos.add(rotulo);
            navItens.add(item);
            nav.addView(item, new LinearLayout.LayoutParams(0, dp(56), 1f));
        }
        FrameLayout.LayoutParams navLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(72), Gravity.BOTTOM);
        tela.addView(nav, navLp);
        destacarAba("Início");
        return tela;
    }

    private void destacarAba(String ativa) {
        String[] nomes = {"Início", "Conversar", "Ferramentas", "Wallet", "Perfil"};
        if (navItens == null) return;
        for (int i = 0; i < navItens.size(); i++) {
            boolean sel = nomes[i].equals(ativa);
            navItens.get(i).setBackground(sel
                    ? fundo(Color.argb(90, 0, 110, 200), 18, Color.argb(140, 0, 200, 255)) : null);
            navIcones.get(i).setCor(sel ? COR_NEON : COR_SUAVE);
            navRotulos.get(i).setTextColor(sel ? Color.WHITE : COR_SUAVE);
            navRotulos.get(i).setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private Switch interruptor(String rotulo, boolean ligado) {
        Switch s = new Switch(this);
        s.setText(rotulo);
        s.setTextColor(COR_TEXTO);
        s.setTextSize(14.5f);
        s.setChecked(ligado);
        s.setShowText(false);
        s.setPadding(0, dp(5), 0, dp(5));
        try {
            s.setThumbTintList(new android.content.res.ColorStateList(
                    new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{Color.WHITE, Color.rgb(150, 180, 220)}));
            s.setTrackTintList(new android.content.res.ColorStateList(
                    new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{Color.rgb(0, 150, 230), Color.rgb(35, 55, 95)}));
        } catch (Throwable ignored) { }
        return s;
    }

    private LinearLayout montarConversar() {
        LinearLayout p = painelBase("Conversa");
        p.addView(textoPainel("Histórico desta sessão. Para falar, toque no microfone na tela inicial; "
                + "para escrever, use o campo discreto logo abaixo dele."));
        conversa = texto("Nenhuma conversa ainda. Diga “Ludo!” ou toque no microfone.", 14, COR_SUAVE, false);
        conversa.setBackground(fundo(Color.argb(105, 8, 24, 60), 18, Color.argb(110, 0, 150, 255)));
        conversa.setPadding(dp(14), dp(11), dp(14), dp(11));
        conversa.setTextIsSelectable(true);
        p.addView(conversa);
        return p;
    }

    private LinearLayout montarConfig() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackground(fundo(COR_PAINEL, 16, COR_NEON2));
        p.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        p.setLayoutParams(lp);

        p.addView(texto("Perfil e conexão", 17, COR_NEON, true));
        TextView instrucoes = texto("Meu cérebro Gemini funciona direto neste aparelho, sem computador ligado: cole sua chave do Gemini abaixo, toque em Salvar e depois em Testar cérebro. A chave fica só neste celular. Sem chave, respondo comandos básicos offline mesmo assim.", 13, COR_SUAVE, false);
        instrucoes.setLineSpacing(0, 1.15f);
        p.addView(instrucoes);
        p.addView(texto("Como quer ser chamado?", 14, COR_SUAVE, false));
        campoNome = campo(prefs.getString("nome_preferido", ""), "Ex.: Senhor Jun");
        p.addView(campoNome);
        p.addView(texto("Chave do Gemini (fica só neste aparelho)", 14, COR_SUAVE, false));
        campoGemini = campo(chaveGemini(), "Cole aqui a chave do Gemini");
        campoGemini.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        campoGemini.setSingleLine(true);
        p.addView(campoGemini);
        p.addView(texto("Endereço do backend (opcional, computador na mesma rede)", 14, COR_SUAVE, false));
        campoBackend = campo(prefs.getString("backend_url", ""), "http://192.168.0.10:8000");
        campoBackend.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        p.addView(campoBackend);

        LinearLayout botoes = linha();
        Button salvar = botao("Salvar", 15);
        salvar.setOnClickListener(v -> {
            prefs.edit()
                    .putString("nome_preferido", campoNome.getText().toString().trim())
                    .putString("gemini_api_key", campoGemini.getText().toString().trim())
                    .putString("backend_url", campoBackend.getText().toString().trim())
                    .apply();
            estadoCerebro = chaveGemini().isEmpty() ? "sem chave" : "chave salva, não testado";
            String nome = nomePreferido();
            bolha.setText(nome.isEmpty() ? "Pronto! Configurações salvas."
                    : "Pronto, " + nome + "! Configurações salvas.");
            definirEstado(Estado.SUCCESS);
        });
        Button testarCerebro = botao("Testar cérebro", 14);
        testarCerebro.setOnClickListener(v -> testarCerebro());
        botoes.addView(salvar, new LinearLayout.LayoutParams(0, dp(52), 1f));
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, dp(52), 1f);
        tcLp.leftMargin = dp(8);
        botoes.addView(testarCerebro, tcLp);
        p.addView(botoes);
        Button testar = botao("Testar conexão com o backend (opcional)", 13);
        testar.setOnClickListener(v -> testarBackend());
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        tbLp.topMargin = dp(8);
        p.addView(testar, tbLp);
        // Voz e ativacao (saíram da Home na v0.9.0)
        TextView tituloVoz = texto("Voz e ativação", 15, COR_NEON, true);
        tituloVoz.setPadding(0, dp(10), 0, 0);
        p.addView(tituloVoz);
        escutaLudo = interruptor("Ativar falando “Ludo”",
                prefs.getBoolean("escuta_ludo_optin", false));
        escutaLudo.setOnCheckedChangeListener((v, ligado) -> {
            prefs.edit().putBoolean("escuta_ludo_optin", ligado).apply();
            if (ligado) {
                voskFalhou = false;
                errosSeguidos = 0;
                falhasPersistentes = 0;
                if (!prefs.getBoolean("ativacao_explicada", false)) {
                    prefs.edit().putBoolean("ativacao_explicada", true).apply();
                    bolha.setText("Ativação ligada: é só dizer “Ludo!” que eu respondo "
                            + "e já escuto seu comando — o toque no microfone continua valendo.");
                } else {
                    bolha.setText("Ativação ligada. Diga “Ludo!” para me chamar.");
                }
                mostrarOuvido("Aguardando você dizer “Ludo”…");
                if (maquinaVoz != null) maquinaVoz.setWakeEnabled(true);
            } else {
                sessaoMic = false; aguardandoComando = false; abrirSistemaAposFala = false;
                if (maquinaVoz != null) maquinaVoz.setWakeEnabled(false);
                cancelarReinicio(); pararEscuta(); destruirReconhecedor(); restaurarApitos();
                definirEstado(Estado.IDLE);
                mostrarOuvido("Toque no microfone e fale.");
            }
            atualizarDiagnostico();
        });
        conversaContinua = interruptor("Conversa contínua (sem repetir Ludo)",
                prefs.getBoolean("continua_optin", false));
        conversaContinua.setOnCheckedChangeListener((v, ligado) -> {
            prefs.edit().putBoolean("continua_optin", ligado).apply();
            if (maquinaVoz != null) maquinaVoz.setContinuousConversation(ligado);
        });
        p.addView(escutaLudo);
        p.addView(conversaContinua);
        p.addView(textoPainel("Toque no microfone grande na tela inicial e fale — esse modo sempre funciona. "
                + "“Ativar falando Ludo” escuta offline no aparelho (Vosk pt), sem internet nem apitos."));

        // Diagnostico completo (saiu da Home na v0.9.0)
        TextView tituloDiag = texto("Diagnóstico", 15, COR_NEON, true);
        tituloDiag.setPadding(0, dp(6), 0, 0);
        p.addView(tituloDiag);
        LinearLayout diagPainel = new LinearLayout(this);
        diagPainel.setOrientation(LinearLayout.VERTICAL);
        diagPainel.setBackground(fundo(Color.argb(90, 8, 24, 60), 16, Color.argb(120, 0, 170, 255)));
        diagPainel.setPadding(dp(12), dp(7), dp(12), dp(7));
        diagMic = texto("", 14, COR_TEXTO, true);
        diagOuvindo = texto("", 14, COR_TEXTO, true);
        diagVoz = texto("", 14, COR_TEXTO, true);
        diag3d = texto("", 14, COR_TEXTO, true);
        diagSubsistemas = texto("", 12.5f, COR_SUAVE, false);
        for (TextView linhaDiag : new TextView[]{diagMic, diagOuvindo, diagVoz, diag3d,
                diagSubsistemas}) {
            linhaDiag.setLineSpacing(0, 1.15f);
            linhaDiag.setPadding(0, dp(2), 0, dp(2));
            diagPainel.addView(linhaDiag);
        }
        diagPainel.addView(texto("Sem som ao falar? Confira o volume de mídia (botões de volume).", 11.5f, COR_SUAVE, false));
        p.addView(diagPainel);
        LinearLayout botoesVoz = linha();
        Button testarVoz = botao("Testar voz", 13);
        testarVoz.setOnClickListener(v -> testarVoz());
        Button ouvirAgora = botao("Ouvir agora", 13);
        ouvirAgora.setOnClickListener(v -> { abaSelecionada("Início"); toqueMicrofone(); });
        Button vozCelular = botao("Voz do celular", 13);
        vozCelular.setOnClickListener(v -> { logEvento("botao Voz do celular"); abrirVozDoSistema(); });
        for (Button b : new Button[]{testarVoz, ouvirAgora, vozCelular}) {
            LinearLayout.LayoutParams bvLp = new LinearLayout.LayoutParams(0, dp(54), 1f);
            bvLp.setMargins(dp(3), dp(8), dp(3), 0);
            botoesVoz.addView(b, bvLp);
        }
        p.addView(botoesVoz);
        Button permissoes = botao("Configurações do app (liberar microfone)", 13);
        permissoes.setOnClickListener(v -> abrirConfiguracoesApp());
        LinearLayout.LayoutParams permLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        permLp.topMargin = dp(6);
        p.addView(permissoes, permLp);
        p.addView(texto("Diagnóstico para enviar no chat", 15, COR_NEON, true));
        diagCopiavel = texto("", 12, COR_SUAVE, false);
        diagCopiavel.setTextIsSelectable(true);
        diagCopiavel.setBackground(fundo(Color.rgb(6, 14, 36), 12, COR_NEON2));
        diagCopiavel.setPadding(dp(10), dp(8), dp(10), dp(8));
        p.addView(diagCopiavel);
        Button copiar = botao("Copiar diagnóstico", 15);
        copiar.setOnClickListener(v -> {
            atualizarDiagnostico();
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("diagnostico-ludo", textoDiagnostico()));
                Toast.makeText(this, "Diagnóstico copiado! Cole no chat.", Toast.LENGTH_LONG).show();
                bolha.setText("Diagnóstico copiado! É só colar no chat.");
            }
        });
        LinearLayout.LayoutParams copiarLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        copiarLp.topMargin = dp(8);
        p.addView(copiar, copiarLp);
        return p;
    }

    private EditText campo(String valor, String dica) {
        EditText e = new EditText(this);
        e.setText(valor);
        e.setHint(dica);
        e.setHintTextColor(COR_SUAVE);
        e.setTextColor(COR_TEXTO);
        e.setBackground(fundo(Color.rgb(6, 14, 36), 12, COR_NEON2));
        e.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        e.setLayoutParams(lp);
        return e;
    }

    private void alternarConfig() {
        abaSelecionada("Perfil");
    }

    private void mostrarPainel(LinearLayout painel) {
        // v0.9.0: Home limpa some quando uma aba abre; topo+balao ficam.
        if (painelHome != null) painelHome.setVisibility(painel == null ? View.VISIBLE : View.GONE);
        if (painelConversar != null) painelConversar.setVisibility(painel == painelConversar ? View.VISIBLE : View.GONE);
        if (painelConfig != null) painelConfig.setVisibility(painel == painelConfig ? View.VISIBLE : View.GONE);
        if (painelFerramentas != null) painelFerramentas.setVisibility(painel == painelFerramentas ? View.VISIBLE : View.GONE);
        if (painelWallet != null) painelWallet.setVisibility(painel == painelWallet ? View.VISIBLE : View.GONE);
    }

    private void abaSelecionada(String aba) {
        destacarAba(aba);
        if (scrollPrincipal != null) scrollPrincipal.post(() -> scrollPrincipal.scrollTo(0, 0));
        if (aba.contains("Perfil")) {
            mostrarPainel(painelConfig);
            bolha.setText("Aqui você ajusta como quer ser chamado e a conexão comigo.");
        } else if (aba.contains("Ferramentas")) {
            mostrarPainel(painelFerramentas);
            bolha.setText("Ferramentas prontas: abro aplicativos, pesquiso na web e preparo e-mails para você revisar antes de enviar.");
            definirEstado(Estado.EXECUTING);
        } else if (aba.contains("Wallet")) {
            mostrarPainel(painelWallet);
            bolha.setText("OPPA Wallet em breve. Por enquanto é só demonstração, sem dinheiro real e sem dados bancários.");
            definirEstado(Estado.CURIOUS);
        } else if (aba.contains("Conversar")) {
            mostrarPainel(painelConversar);
            bolha.setText("Aqui fica nossa conversa. Para falar, volte ao Início e toque no microfone.");
        } else {
            mostrarPainel(null);
            bolha.setText("Olá! Eu sou o Ludo! Como posso ajudar você hoje?");
            definirEstado(Estado.HAPPY);
        }
    }

    private void acaoRapida(String acao) {
        switch (acao) {
            case "web":
                abaSelecionada("Ferramentas");
                if (campoBuscaWeb != null) campoBuscaWeb.requestFocus();
                break;
            case "apps":
                abaSelecionada("Ferramentas");
                break;
            case "email":
                abaSelecionada("Ferramentas");
                bolha.setText("E-mails: abro o Gmail, busco mensagens e preparo rascunhos. Você sempre revisa e confirma o envio.");
                break;
            case "wallet":
                abaSelecionada("Wallet");
                break;
            case "config":
                alternarConfig();
                break;
            default:
                bolha.setText("Isso chega nas próximas capacidades. Por enquanto, conversa comigo!");
                definirEstado(Estado.CURIOUS);
        }
    }

    // ---------------------------------------------------------------- estados
    private void definirEstado(Estado novo) {
        estado = novo;
        String rotulo;
        switch (novo) {
            case LISTENING: rotulo = "Estou ouvindo..."; break;
            case THINKING: rotulo = "Hmm... deixa eu pensar..."; break;
            case SPEAKING: rotulo = "Falando — toque em mim para interromper"; break;
            case EXECUTING: rotulo = "Pronto! Vou fazer agora."; break;
            case SUCCESS: rotulo = "Feito!"; break;
            case ERROR: rotulo = "Algo deu errado"; break;
            case HAPPY: rotulo = "Que bom te ver!"; break;
            case CURIOUS: rotulo = "Curioso..."; break;
            default: rotulo = (escutaLudo != null && escutaLudo.isChecked() && !ouvindo)
                    ? "Aguardando você dizer “Ludo”" : "Toque no microfone e fale";
        }
        if (estadoTxt != null) estadoTxt.setText(rotulo);
        animar3dPorEstado(novo);
    }

    private void animar3dPorEstado(Estado e) {
        if (!ludo3dPronto || web3d == null) return;
        String anim;
        switch (e) {
            case LISTENING: anim = "Listen"; break;
            case THINKING: anim = "Think"; break;
            case SPEAKING: anim = "Talk"; break;
            case EXECUTING: anim = "Walk"; break; // v0.9.0: tarefa em andamento
            case SUCCESS: anim = "Happy"; break;
            case HAPPY: anim = "Happy"; break;
            case CURIOUS: anim = "Surprised"; break;
            case ERROR: anim = "ShakeHead"; break;
            default: anim = "Idle";
        }
        web3d.evaluateJavascript("window.ludoSetAnim && ludoSetAnim('" + anim + "')", null);
    }

    private void tocarAnimacao3d(String anim) {
        if (!ludo3dPronto || web3d == null) return;
        web3d.evaluateJavascript("window.ludoPlayOnce && ludoPlayOnce('" + anim + "')", null);
    }

    // Toque no personagem: acena e fala curto; se estava falando, interrompe.
    private void toqueNoLudo() {
        if (maquinaVoz != null && maquinaVoz.onAvatarTap()) return;
        tocarAnimacao3d("Wave");
        String nome = nomePreferido();
        responderFalando(nome.isEmpty() ? "Oi! Eu sou o Ludo. O que vamos fazer?"
                : "Oi, " + nome + "! O que vamos fazer?");
    }

    // v0.9.0: comandos diretos de gesto (voz/texto). Retorna
    // {animacao, fala curta} ou null. Frases curtas de comando; pergunta
    // de explicacao ("como voce pula?") segue conversa normal.
    private String[] gestoDireto(String mensagem) {
        String n = " " + normalizar(mensagem).replaceAll("[^a-z0-9 ]", " ")
                .replaceAll(" +", " ").trim() + " ";
        if (n.contains(" como ") || n.contains(" porque ") || n.contains(" por que ")
                || n.contains(" o que ")) return null;
        String nome = nomePreferido();
        String voc = nome.isEmpty() ? "" : ", " + nome;
        if (n.contains(" reverencia ") || n.contains(" reverencia")) 
            return new String[]{"Bow", "Com todo o respeito" + voc + "!"};
        if (n.matches(".*\\b(pula|pule|pular|salta|salte|saltar)\\b.*"))
            return new String[]{"Jump", "Uhuu! Pulei" + voc + "!"};
        if (n.matches(".*\\b(anda|ande|andar|caminha|caminhe|caminhar)\\b.*"))
            return new String[]{"Walk", "Vamos nessa" + voc + "! Um passo de cada vez."};
        if (n.matches(".*\\b(comemora|comemore|comemorar|feliz|alegria)\\b.*"))
            return new String[]{"Happy", "Que alegria" + voc + "!"};
        if (n.matches(".*\\b(surpreso|surpresa|espantado|espanto)\\b.*"))
            return new String[]{"Surprised", "Uau" + voc + "! Que surpresa!"};
        if (n.matches(".*\\b(concorda|concorde|concordar)\\b.*")
                || n.contains(" acena que sim "))
            return new String[]{"Nod", "Isso mesmo" + voc + ", concordo!"};
        if (n.matches(".*\\b(nega|negue|negar)\\b.*")
                || n.contains(" acena que nao "))
            return new String[]{"ShakeHead", "Nao, nao" + voc + "!"};
        if (n.matches(".*\\b(acena|acene|acenar|da tchau|diga oi)\\b.*"))
            return new String[]{"Wave", "Oi" + voc + "! Que bom te ver!"};
        if (n.matches(".*\\b(pensa|pense|pensar)\\b.*"))
            return new String[]{"Think", "Hmm... deixa eu pensar" + voc + "."};
        return null;
    }

    private boolean ehSaudacao(String mensagem) {
        String n = " " + normalizar(mensagem).replaceAll("[^a-z0-9 ]", " ")
                .replaceAll(" +", " ").trim() + " ";
        return n.trim().equals("oi") || n.trim().equals("ola")
                || n.contains(" bom dia ") || n.contains(" boa tarde ")
                || n.contains(" boa noite ");
    }

    // ------------------------------------------------------------- Ludo 3D
    // Rota: WebView local offline + model-viewer (BSD-3) embutido + GLB em
    // assets, copiado para o armazenamento interno na primeira abertura.
    // Qualquer falha mantem a imagem 2D; a abertura nunca trava por causa 3D.
    // v0.8.2: o model-viewer e um modulo ES (export{...}); o Chromium
    // bloqueia modulo ES servido de file:// por CORS (origem opaca), o
    // script nunca executava e so restava o timeout, sem erro visivel.
    // Correcao: servir index.html/JS/GLB dos assets por uma origem HTTPS
    // virtual interceptada aqui (shouldInterceptRequest), tudo offline e
    // mesma origem, sem copiar para o armazenamento interno.
    private static final String ORIGEM_3D = "https://ludo.local/ludo3d/";

    private void iniciarLudo3d() {
        estado3d = "carregando 3D...";
        atualizarDiagnostico();
        try {
            WebSettings ws = web3d.getSettings();
            ws.setJavaScriptEnabled(true);
            ws.setDomStorageEnabled(true);
            ws.setAllowFileAccess(false);
            ws.setAllowContentAccess(false);
            ws.setMediaPlaybackRequiresUserGesture(false);
            ws.setLoadWithOverviewMode(true);
            ws.setUseWideViewPort(true);
            web3d.setWebChromeClient(new WebChromeClient() {
                @Override public boolean onConsoleMessage(ConsoleMessage cm) {
                    String msg = cm.messageLevel() + ": " + cm.message()
                            + " (" + cm.sourceId() + ":" + cm.lineNumber() + ")";
                    ui.post(() -> registrarConsole3d(msg));
                    return true;
                }
            });
            web3d.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(
                        WebView view, WebResourceRequest req) {
                    String url = req.getUrl() == null ? "" : req.getUrl().toString();
                    if (!url.startsWith(ORIGEM_3D)) return null;
                    String nome = url.substring(ORIGEM_3D.length());
                    int q = nome.indexOf('?');
                    if (q >= 0) nome = nome.substring(0, q);
                    if (!nome.equals("index.html") && !nome.equals("model-viewer.min.js")
                            && !nome.equals("ludo.glb")) {
                        return new WebResourceResponse("text/plain", "utf-8", 404,
                                "Not Found", null, null);
                    }
                    try {
                        String mime = nome.endsWith(".html") ? "text/html"
                                : nome.endsWith(".js") ? "text/javascript"
                                : "model/gltf-binary";
                        HashMap<String, String> cab = new HashMap<>();
                        cab.put("Access-Control-Allow-Origin", "*");
                        cab.put("Cache-Control", "no-store");
                        return new WebResourceResponse(mime, "utf-8", 200, "OK", cab,
                                getAssets().open("ludo3d/" + nome));
                    } catch (Throwable t) {
                        final String nomeF = nome;
                        final Throwable erroF = t;
                        ui.post(() -> registrarConsole3d("asset 3D falhou: " + nomeF + " " + erroF));
                        return new WebResourceResponse("text/plain", "utf-8", 500,
                                "Erro", null, null);
                    }
                }
                @Override public void onReceivedError(WebView view, WebResourceRequest req,
                        WebResourceError erro) {
                    String msg = "erro WebView " + erro.getErrorCode() + " "
                            + erro.getDescription() + " em " + req.getUrl();
                    ui.post(() -> registrarConsole3d(msg));
                }
                @Override public void onPageFinished(WebView view, String url) {
                    ui.post(() -> {
                        if (!ludo3dPronto) {
                            estado3d = "carregando 3D... (pagina ok, aguardando modelo)";
                            atualizarDiagnostico();
                        }
                    });
                }
            });
            web3d.addJavascriptInterface(new Object() {
                @JavascriptInterface public void onReady(String animacoes) {
                    ui.post(() -> {
                        ludo3dPronto = true;
                        estado3d = "pronto";
                        registrarSubsistema("WebView 3D", "pronto", "nenhum");
                        web3d.setAlpha(1f);
                        web3d.setVisibility(View.VISIBLE);
                        palco.setMostrarPersonagem(false);
                        logEvento("Ludo 3D pronto; animacoes=" + animacoes);
                        animar3dPorEstado(estado);
                        tocarAnimacao3d("Wave");
                        // v0.9.0: reverencia logo apos o aceno de abertura
                        ui.postDelayed(() -> tocarAnimacao3d("Bow"), 2200);
                        atualizarDiagnostico();
                    });
                }
                @JavascriptInterface public void onProgresso(String etapa) {
                    ui.post(() -> {
                        if (!ludo3dPronto) {
                            estado3d = "carregando 3D... (" + etapa + ")";
                            atualizarDiagnostico();
                        }
                    });
                }
                @JavascriptInterface public void onConsole(String msg) {
                    ui.post(() -> registrarConsole3d(msg));
                }
                @JavascriptInterface public void onError(String erro) {
                    ui.post(() -> falharLudo3d(erro));
                }
                @JavascriptInterface public void onTap() {
                    ui.post(() -> toqueNoLudo());
                }
            }, "Ludo3D");
            // Arrastar gira o modelo sem a rolagem da tela roubar o toque
            web3d.setOnTouchListener((v, ev) -> {
                if (ev.getAction() == MotionEvent.ACTION_DOWN
                        || ev.getAction() == MotionEvent.ACTION_MOVE) {
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                }
                return false;
            });
            logEvento("Ludo 3D carregando de " + ORIGEM_3D + "index.html (assets offline)");
            web3d.loadUrl(ORIGEM_3D + "index.html");
            // 30s: GLB de 6 MB + texturas em aparelho modesto; o 2D fica
            // visivel o tempo todo ate o modelo confirmar load+animacao.
            ui.postDelayed(() -> {
                if (!ludo3dPronto) {
                    String extra = ultimoConsole3d.isEmpty() ? ""
                            : "; ultimo console: " + ultimoConsole3d;
                    falharLudo3d("tempo esgotado ao carregar (30s)" + extra);
                }
            }, 30000);
        } catch (Throwable t) {
            falharLudo3d(String.valueOf(t.getMessage()));
        }
    }

    // Console/JS do 3D vai para o diagnostico (print conclusivo) sem
    // derrubar o 2D por aviso isolado.
    private void registrarConsole3d(String msg) {
        if (msg == null) return;
        String curto = msg.length() > 220 ? msg.substring(0, 220) + "..." : msg;
        ultimoConsole3d = curto;
        logEvento("console 3D: " + curto);
        if (!ludo3dPronto) atualizarDiagnostico();
    }

    private void falharLudo3d(String motivo) {
        if (ludo3dPronto) return;
        estado3d = "imagem 2D (" + motivo + ")";
        registrarSubsistema("WebView 3D", "fallback 2D", motivo);
        if (web3d != null) { web3d.setAlpha(0f); web3d.setVisibility(View.INVISIBLE); }
        if (palco != null) palco.setMostrarPersonagem(true);
        logEvento("Ludo 3D nao carregou, usando imagem 2D: " + motivo);
        atualizarDiagnostico();
    }

    private void animar() {
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if (isFinishing() || isDestroyed()) return;
                double t = (System.currentTimeMillis() - inicioAnim) / 1000.0;
                if (palco != null) palco.setTempo(t);
                if (botaoMic != null) botaoMic.setTempo(t);
                if (onda != null) onda.atualizar(t,
                        estado == Estado.LISTENING || estado == Estado.SPEAKING);
                ui.postDelayed(this, 50);
            }
        }, 50);
    }

    // -------------------------------------------------------------------- voz
    private void toqueMicrofone() {
        // Toque para falar via VoiceStateMachine: uma sessao interna por
        // toque, barge-in se estiver falando, sem janela externa e sem
        // reinicio automatico apos silencio/erro.
        logEvento("toque no microfone");
        restaurarApitos();
        abrirSistemaAposFala = false;
        if (maquinaVoz != null) maquinaVoz.onUserMicTap();
        else ouvirComandoInterno();
        atualizarDiagnostico();
    }

    /** Adaptador de hardware da VoiceStateMachine (microfone exclusivo). */
    private VoiceStateMachine criarMaquinaVoz() {
        return new VoiceStateMachine(new VoiceStateMachine.HardwareAdapter() {
            @Override public void startWake() { iniciarEscuta(); }
            @Override public void stopWake() { cancelarReinicio(); pararEscuta(); }
            @Override public void startCapture() { iniciarCapturaInterna(); }
            @Override public void stopCapture() {
                destruirReconhecedor();
                ouvindo = false;
                sessaoMic = false;
            }
            @Override public void speakTts(String texto, String id) { falarTts(texto); }
            @Override public void stopTts() {
                if (tts != null) { try { tts.stop(); } catch (Throwable ignored) { } }
                falando = false;
            }
            @Override public void onStateChanged(VoiceStateMachine.State novo,
                                                 String anim3d, String nota) {
                logEvento("voz: " + novo + " — " + nota);
                switch (novo) {
                    case CAPTURING: definirEstado(Estado.LISTENING); break;
                    case PROCESSING: definirEstado(Estado.THINKING); break;
                    case SPEAKING: definirEstado(Estado.SPEAKING); break;
                    default: definirEstado(Estado.IDLE); break;
                }
                atualizarDiagnostico();
            }
            @Override public void onProcessingTimeout() {
                processamentoGeracao++;
                registrarSubsistema("Gemini", "timeout", "processamento demorou demais");
                bolha.setText("Demorei demais para pensar e parei. Pode repetir?");
                mostrarOuvido("Tempo esgotado no processamento.");
                definirEstado(Estado.ERROR);
                atualizarDiagnostico();
            }
            @Override public void onCaptureTimeout() {
                ultimoErroVoz = "captura sem resultado (timeout)";
                registrarSubsistema("SpeechRecognizer", "timeout", ultimoErroVoz);
                mostrarOuvido("Não consegui entender. Toque no microfone e tente novamente.");
            }
        });
    }

    private void testarVoz() {
        logEvento("botao Testar voz");
        String nome = nomePreferido();
        responderFalando(nome.isEmpty() ? "Estou aqui! O que vamos fazer?"
                : "Estou aqui, " + nome + "! O que vamos fazer?");
    }

    private void registrarConversa(String linha) {
        if (conversa == null) return;
        String atual = conversa.getText() == null ? "" : conversa.getText().toString();
        conversa.setText(atual.isEmpty() || atual.startsWith("Nenhuma conversa") ? linha.trim() : atual + linha);
        conversa.setVisibility(View.VISIBLE);
    }

    private void mostrarOuvido(String texto) {
        if (ouvidoTxt != null) ouvidoTxt.setText(texto);
        atualizarDiagnostico();
    }

    private void logEvento(String evento) {
        String hora = new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date());
        eventos.add(hora + " " + evento);
        while (eventos.size() > 60) eventos.remove(0);
        if (diag3d != null) {
            diag3d.setText("👽 Ludo 3D: " + estado3d + " · v0.9.0");
            diag3d.setTextColor(ludo3dPronto ? Color.rgb(140, 255, 190) : Color.rgb(255, 210, 140));
        }
        if (diagCopiavel != null) diagCopiavel.setText(textoDiagnostico());
    }

    private String textoDiagnostico() {
        StringBuilder sb = new StringBuilder();
        sb.append("Diagnóstico Ludo 0.9.0\n");
        sb.append("Ludo 3D: ").append(estado3d).append("\n");
        sb.append("Ativação offline (Vosk pt): ").append(estadoWake).append("\n");
        sb.append("Microfone: ").append(temPermissaoMic() ? "liberado" : "BLOQUEADO").append("\n");
        sb.append("Reconhecedor de voz no aparelho: ")
          .append(SpeechRecognizer.isRecognitionAvailable(this) ? "disponível" : "INDISPONÍVEL").append("\n");
        sb.append("Ouvindo agora: ").append(ouvindo ? "sim" : "não").append("\n");
        sb.append("Último ouvido: ").append(ultimoOuvido).append("\n");
        sb.append("Último erro: ").append(ultimoErroVoz).append("\n");
        sb.append("Voz (TTS): ").append(estadoTts).append("\n");
        sb.append("Volume de mídia: ").append(volumeMidia()).append("\n");
        sb.append("Cérebro Gemini: ").append(chaveGemini().isEmpty() ? "sem chave" : "chave salva neste aparelho")
          .append(" · modelo gemini-3.5-flash-lite · ").append(estadoCerebro).append("\n");
        sb.append("Backend: ").append(backendUrl().isEmpty() ? "(não configurado)" : backendUrl()).append("\n");
        sb.append("Maquina de voz: ")
          .append(maquinaVoz == null ? "nao criada" : maquinaVoz.getDiagnostic()).append("\n");
        sb.append("Ultima decisao do roteador: ").append(ultimaDecisaoRoteador).append("\n");
        sb.append("Orquestrador de autonomia: ").append(orquestrador.getDiagnostic()).append("\n");
        sb.append("Subsistemas (ultimo estado / ultimo erro):\n");
        for (Map.Entry<String, String[]> e : subsistemas.entrySet()) {
            sb.append("- ").append(e.getKey()).append(": ").append(e.getValue()[0])
              .append(" / erro: ").append(e.getValue()[1]).append("\n");
        }
        sb.append("Eventos:\n");
        for (String e : eventos) sb.append(e).append("\n");
        return sb.toString();
    }

    private String volumeMidia() {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return "?";
            int atual = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            return atual + "/" + max + (atual == 0 ? " (MUDO!)" : "");
        } catch (Throwable t) { return "?"; }
    }

    private void abrirConfiguracoesApp() {
        logEvento("abriu configuracoes do app");
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, "Abra Configurações > Apps > Ludo > Permissões", Toast.LENGTH_LONG).show();
        }
    }

    private void atualizarDiagnostico() {
        boolean mic = temPermissaoMic();
        if (statusLinha != null) {
            boolean ativ = escutaLudo != null && escutaLudo.isChecked();
            statusLinha.setText(!mic ? "● Microfone bloqueado · v0.9.0"
                    : voskRodando ? "● Ouvindo offline — diga “Ludo!” · v0.9.0"
                    : ouvindo ? "● Ouvindo… · v0.9.0"
                    : ativ ? "● Aguardando “Ludo!” · v0.9.0"
                    : "● Pronto · v0.9.0");
        }
        if (diagMic == null) return;
        if (mic && ouvindo) limparBalaoSemMicrofone();
        diagMic.setText((mic ? "🎤 Microfone: liberado" : "🎤 Microfone: BLOQUEADO — toque em configurações abaixo"));
        diagMic.setTextColor(mic ? Color.rgb(140, 255, 190) : Color.rgb(255, 160, 140));
        boolean recDisp = SpeechRecognizer.isRecognitionAvailable(this);
        boolean ativacaoLigada = escutaLudo != null && escutaLudo.isChecked();
        diagOuvindo.setText("👂 Ouvindo: " + (voskRodando ? "SIM (offline Vosk)" : ouvindo ? "SIM"
                : ativacaoLigada ? "aguardando você dizer “Ludo”" : "não")
                + (recDisp ? "" : " · reconhecedor INDISPONÍVEL neste aparelho")
                + "\n     Último erro: " + ultimoErroVoz
                + "\n     Ouvi: “" + ultimoOuvido + "”");
        boolean vozOk = estadoTts.startsWith("pronta");
        diagVoz.setText((vozOk ? "🔊 Voz: pronta" : "🔊 Voz: " + estadoTts)
                + " · volume " + volumeMidia());
        diagVoz.setTextColor(vozOk ? Color.rgb(140, 255, 190) : Color.rgb(255, 210, 140));
        if (diagSubsistemas != null) {
            StringBuilder sub = new StringBuilder("Subsistemas:");
            for (Map.Entry<String, String[]> e : subsistemas.entrySet()) {
                sub.append("\n• ").append(e.getKey()).append(": ").append(e.getValue()[0]);
                if (!"nenhum".equals(e.getValue()[1]))
                    sub.append(" (erro: ").append(e.getValue()[1]).append(")");
            }
            diagSubsistemas.setText(sub.toString());
        }
        if (diagCopiavel != null) diagCopiavel.setText(textoDiagnostico());
    }

    private String significadoErro(int erro) {
        switch (erro) {
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return "rede demorou";
            case SpeechRecognizer.ERROR_NETWORK: return "sem internet p/ reconhecer";
            case SpeechRecognizer.ERROR_AUDIO: return "erro no áudio/microfone";
            case SpeechRecognizer.ERROR_SERVER: return "servidor de voz falhou";
            case SpeechRecognizer.ERROR_CLIENT: return "reconhecedor interrompido";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return "silêncio (ninguém falou)";
            case SpeechRecognizer.ERROR_NO_MATCH: return "não entendeu a fala";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: return "reconhecedor ocupado";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "sem permissão do microfone";
            case SpeechRecognizer.ERROR_TOO_MANY_REQUESTS: return "muitas tentativas seguidas";
            case SpeechRecognizer.ERROR_SERVER_DISCONNECTED: return "servidor de voz desconectou";
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED: return "idioma não suportado";
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE: return "idioma indisponível";
            default: return "erro desconhecido";
        }
    }

    /**
     * Captura um único comando com SpeechRecognizer dentro do app.
     * Não abre a Activity externa do Google e não reinicia automaticamente:
     * um toque = uma sessão, um resultado (ou uma mensagem clara de erro).
     */
    private void ouvirComandoInterno() {
        if (maquinaVoz != null) maquinaVoz.requestCapture("sessao interna pedida");
        else iniciarCapturaInterna();
    }

    private void iniciarCapturaInterna() {
        cancelarReinicio();
        pararVosk();
        restaurarApitos();
        usarVozSistema = false;

        if (!temPermissaoMic()) {
            comandoPendentePermissao = true;
            bolha.setText("Preciso do microfone para te ouvir. Libera pra mim?");
            mostrarOuvido("Aguardando permissão do microfone…");
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            ultimoErroVoz = "reconhecimento interno indisponível neste aparelho";
            aguardandoComando = false;
            sessaoMic = false;
            ouvindo = false;
            bolha.setText("Não encontrei um serviço de reconhecimento de voz neste aparelho. Você pode escrever ou usar “Voz do celular”.");
            mostrarOuvido("Reconhecimento interno indisponível.");
            definirEstado(Estado.ERROR);
            registrarSubsistema("SpeechRecognizer", "indisponivel", ultimoErroVoz);
            atualizarDiagnostico();
            if (maquinaVoz != null) maquinaVoz.onCaptureError(5, ultimoErroVoz);
            return;
        }

        try {
            destruirReconhecedor();
            reconhecedor = SpeechRecognizer.createSpeechRecognizer(this);
            final int geracao = ++geracaoEscuta;
            final boolean[] encerrada = {false};
            reconhecedor.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    if (geracao != geracaoEscuta || encerrada[0]) return;
                    ouvindo = true;
                    registrarSubsistema("SpeechRecognizer", "capturando comando", null);
                    definirEstado(Estado.LISTENING);
                    mostrarOuvido("Pode falar, estou ouvindo…");
                }
                @Override public void onBeginningOfSpeech() {
                    if (geracao == geracaoEscuta && !encerrada[0]) mostrarOuvido("Ouvindo você…");
                }
                @Override public void onRmsChanged(float rms) { }
                @Override public void onBufferReceived(byte[] buffer) { }
                @Override public void onEndOfSpeech() {
                    if (geracao == geracaoEscuta && !encerrada[0]) mostrarOuvido("Entendi sua fala. Estou processando…");
                }
                @Override public void onError(int erro) {
                    if (geracao != geracaoEscuta || encerrada[0]) return;
                    encerrada[0] = true;
                    ouvindo = false;
                    sessaoMic = false;
                    aguardandoComando = false;
                    ultimoErroVoz = "código " + erro + " — " + significadoErro(erro);
                    logEvento("erro na sessão de comando: " + ultimoErroVoz);
                    registrarSubsistema("SpeechRecognizer", "erro na captura", ultimoErroVoz);
                    destruirReconhecedor();
                    if (erro == SpeechRecognizer.ERROR_NO_MATCH
                            || erro == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        mostrarOuvido("Não consegui entender. Toque no microfone e tente novamente.");
                    } else {
                        mostrarOuvido("A captura de voz falhou. Toque no microfone para tentar novamente.");
                        definirEstado(Estado.ERROR);
                    }
                    atualizarDiagnostico();
                    // Maquina recupera com cooldown e volta ao wake/idle,
                    // sem reiniciar a captura em loop.
                    if (maquinaVoz != null)
                        maquinaVoz.onCaptureError(erro, significadoErro(erro));
                }
                @Override public void onResults(Bundle resultados) {
                    if (geracao != geracaoEscuta || encerrada[0]) return;
                    encerrada[0] = true;
                    ouvindo = false;
                    sessaoMic = false;
                    ArrayList<String> textos = resultados == null ? null
                            : resultados.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (textos == null || textos.isEmpty() || textos.get(0) == null
                            || textos.get(0).trim().isEmpty()) {
                        aguardandoComando = false;
                        ultimoErroVoz = "sessão encerrada sem transcrição";
                        mostrarOuvido("Não consegui entender. Toque no microfone e tente novamente.");
                        destruirReconhecedor();
                        atualizarDiagnostico();
                        if (maquinaVoz != null)
                            maquinaVoz.onCaptureError(7, "sessao encerrada sem transcricao");
                        return;
                    }
                    String escolhido = textos.get(0).trim();
                    ultimoOuvido = escolhido;
                    registrarSubsistema("SpeechRecognizer", "comando capturado", "nenhum");
                    if (maquinaVoz != null) maquinaVoz.onCaptureFinalResult(escolhido);
                    logEvento("comando reconhecido internamente: " + escolhido);
                    mostrarOuvido("Ouvi: “" + escolhido + "”");
                    destruirReconhecedor();
                    // aguardandoComando permanece true até tratarFala consumir
                    // este resultado, garantindo que comandos diretos funcionem.
                    tratarFala(escolhido, false);
                    atualizarDiagnostico();
                }
                @Override public void onPartialResults(Bundle parcial) {
                    if (geracao != geracaoEscuta || encerrada[0]) return;
                    ArrayList<String> textos = parcial == null ? null
                            : parcial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (textos == null || textos.isEmpty()) return;
                    String trecho = textos.get(0);
                    if (trecho != null && !trecho.trim().isEmpty()) {
                        ultimoOuvido = trecho.trim();
                        mostrarOuvido("Ouvindo: “" + ultimoOuvido + "”");
                    }
                }
                @Override public void onEvent(int eventType, Bundle params) { }
            });

            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR");
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR");
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());

            aguardandoComando = true;
            sessaoMic = true;
            ouvindo = true;
            definirEstado(Estado.LISTENING);
            limparBalaoSemMicrofone();
            mostrarOuvido("Pode falar, estou ouvindo…");
            reconhecedor.startListening(intent);
            logEvento("sessão interna de comando iniciada");
        } catch (Throwable t) {
            ouvindo = false;
            sessaoMic = false;
            aguardandoComando = false;
            destruirReconhecedor();
            ultimoErroVoz = "não foi possível iniciar o reconhecimento interno";
            registrarSubsistema("SpeechRecognizer", "falha ao iniciar", ultimoErroVoz);
            mostrarOuvido("Não consegui iniciar o microfone. Toque novamente para tentar.");
            definirEstado(Estado.ERROR);
            logEvento("falha ao iniciar sessão interna: " + t.getClass().getSimpleName());
            atualizarDiagnostico();
            if (maquinaVoz != null) maquinaVoz.onCaptureError(5, ultimoErroVoz);
        }
    }

    private void abrirVozDoSistema() {
        if (maquinaVoz != null) maquinaVoz.stopAllAndGoIdle("voz do sistema (reserva explicita)");
        pararVosk();
        restaurarApitos();
        if (!temPermissaoMic()) {
            bolha.setText("Preciso do microfone para te ouvir. Libera pra mim?");
            mostrarOuvido("Aguardando permissão do microfone…");
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR");
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR");
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale com o Ludo");
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            usarVozSistema = true;
            definirEstado(Estado.LISTENING);
            mostrarOuvido("Abrindo o reconhecimento de voz do celular…");
            startActivityForResult(intent, REQ_VOZ_SISTEMA);
        } catch (Throwable t) {
            usarVozSistema = false;
            ultimoErroVoz = "voz do sistema indisponível";
            bolha.setText("Não consegui abrir a voz do celular. Pode escrever para mim!");
            definirEstado(Estado.ERROR);
            atualizarDiagnostico();
        }
    }

    @Override
    protected void onActivityResult(int codigo, int resultado, Intent dados) {
        super.onActivityResult(codigo, resultado, dados);
        if (codigo != REQ_VOZ_SISTEMA) return;
        ouvindo = false;
        if (resultado == RESULT_OK && dados != null) {
            ArrayList<String> textos = dados.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (textos != null && !textos.isEmpty()) {
                falhasPersistentes = 0;
                usarVozSistema = false;
                if (!emModoConversa() && tentarAtivar(textos, false)) return;
                ultimoOuvido = textos.get(0).trim();
                mostrarOuvido("Ouvi: “" + ultimoOuvido + "”");
                tratarFala(textos.get(0));
                return;
            }
        }
        ultimoErroVoz = "voz do sistema cancelada/sem resultado";
        bolha.setText("Não ouvi nada. Toque no microfone e fale de novo.");
        mostrarOuvido(escutaLudo != null && escutaLudo.isChecked()
                ? "Aguardando você dizer “Ludo”…"
                : "Toque no microfone e fale.");
        definirEstado(Estado.IDLE);
        atualizarDiagnostico();
        if (maquinaVoz != null) maquinaVoz.resumeWakeIfEnabled();
    }

    /** Silencia apitos do reconhecedor (notificação/alarme) durante a escuta automática. */
    private void silenciarApitos() {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            int[] streams = {AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_ALARM};
            for (int i = 0; i < streams.length; i++) {
                if (!apitosSilenciados[i] && !am.isStreamMute(streams[i])) {
                    am.adjustStreamVolume(streams[i], AudioManager.ADJUST_MUTE, 0);
                    apitosSilenciados[i] = true;
                }
            }
        } catch (Throwable ignored) { }
    }

    private void restaurarApitos() {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            int[] streams = {AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_ALARM};
            for (int i = 0; i < streams.length; i++) {
                if (apitosSilenciados[i]) {
                    am.adjustStreamVolume(streams[i], AudioManager.ADJUST_UNMUTE, 0);
                    apitosSilenciados[i] = false;
                }
            }
        } catch (Throwable ignored) { }
    }

    private boolean escutaDesejada() {
        // Somente a escuta automatica opcional (desligada por padrao)
        // pode reiniciar o reconhecedor de ativacao. O toque para falar
        // usa uma sessao interna unica e nunca entra neste loop.
        return emPrimeiroPlano && escutaLudo != null && escutaLudo.isChecked();
    }

    private void cancelarReinicio() {
        if (reinicioPendente != null) ui.removeCallbacks(reinicioPendente);
        reinicioPendente = null;
        reinicioAgendado = false;
    }

    private void agendarReinicio(long atrasoMs) {
        if (reinicioAgendado || !escutaDesejada()) return;
        if (maquinaVoz != null
                && maquinaVoz.getState() != VoiceStateMachine.State.WAKE_VOSK
                && maquinaVoz.getState() != VoiceStateMachine.State.IDLE) return;
        if (errosSeguidos >= 8) {
            // Erros repetidos: desliga a escuta automatica em vez de
            // ficar entrando e saindo do microfone sem parar.
            logEvento("escuta automatica desligada apos erros repetidos");
            if (escutaLudo != null) escutaLudo.setChecked(false);
            bolha.setText("Desliguei a ativação falando “Ludo” porque ela estava falhando. "
                    + "Toque no microfone e fale comigo.");
            mostrarOuvido("Toque no microfone e fale.");
            definirEstado(Estado.IDLE);
            atualizarDiagnostico();
            return;
        }
        atrasoMs = Math.max(atrasoMs, 600); // quase continuo, sem martelar o reconhecedor
        reinicioAgendado = true;
        if (!ouvindo && !falando) {
            definirEstado(Estado.IDLE);
            if (ouvidoTxt != null) ouvidoTxt.setText("Aguardando você dizer “Ludo”…");
        }
        reinicioPendente = () -> {
            reinicioAgendado = false;
            reinicioPendente = null;
            if (!emPrimeiroPlano || !escutaDesejada()) return;
            if (falando || usarVozSistema) { agendarReinicio(600); return; }
            iniciarEscuta();
        };
        ui.postDelayed(reinicioPendente, atrasoMs);
    }

    private boolean temPermissaoMic() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void iniciarEscuta() {
        if (voskRodando || voskPreparando) { ouvindo = voskRodando; return; }
        if (ouvindo) return;
        if (falando || usarVozSistema) { agendarReinicio(600); return; }
        if (escutaLudo == null || !escutaLudo.isChecked()) {
            mostrarOuvido("Toque no microfone e fale.");
            return;
        }
        if (!temPermissaoMic()) {
            definirEstado(Estado.CURIOUS);
            bolha.setText("Preciso do microfone para te ouvir. Libera pra mim?");
            mostrarOuvido("Aguardando permissão do microfone…");
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (iniciarVosk()) return;
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            ultimoErroVoz = "reconhecedor interno indisponível neste aparelho";
            if (escutaLudo != null) escutaLudo.setChecked(false);
            bolha.setText("Neste aparelho não consigo escutar “Ludo” sozinho. "
                    + "Toque no microfone e fale comigo.");
            mostrarOuvido("Toque no microfone e fale.");
            definirEstado(Estado.ERROR);
            atualizarDiagnostico();
            return;
        }
        try {
            if (reconhecedor == null) {
                reconhecedor = SpeechRecognizer.createSpeechRecognizer(this);
            }
            // Ouvinte novo a cada escuta: reaproveitar o antigo com geração
            // velha fazia todos os callbacks serem ignorados após onPause/toque.
            final int geracao = ++geracaoEscuta;
            reconhecedor.setRecognitionListener(criarOuvinte(geracao));
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR");
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR");
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2500);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500);
            silenciarApitos();
            ouvindo = true;
            definirEstado(Estado.LISTENING);
            limparBalaoSemMicrofone();
            mostrarOuvido(aguardandoComando || System.currentTimeMillis() < modoConversaAteMs
                    ? "Pode falar, estou ouvindo…"
                    : "Ouvindo… diga “Ludo!”");
            reconhecedor.startListening(intent);
        } catch (Throwable t) {
            ouvindo = false;
            falhasPersistentes++;
            ultimoErroVoz = "falha ao iniciar o microfone";
            destruirReconhecedor();
            errosSeguidos++;
            mostrarOuvido("Microfone ocupado, tentando de novo em alguns segundos…");
            agendarReinicio(600);
            atualizarDiagnostico();
        }
    }

    /** Balão nunca contraditório: mic liberado + ouvindo limpa texto velho. */
    private void limparBalaoSemMicrofone() {
        if (bolha == null || !temPermissaoMic()) return;
        String atual = bolha.getText() == null ? "" : bolha.getText().toString();
        if (atual.startsWith("Sem o microfone") || atual.startsWith("Preciso do microfone")) {
            String nome = nomePreferido();
            bolha.setText(nome.isEmpty()
                    ? "Olá! Eu sou o Ludo! Diga “Ludo!” para me chamar."
                    : "Olá, " + nome + "! Diga “Ludo!” para me chamar.");
        }
    }

    private boolean contemNomeExplicito(String fala) {
        String n = " " + normalizar(fala).replaceAll("[^a-z0-9 ]", " ").replaceAll(" +", " ") + " ";
        return n.contains(" ludo ") || n.contains(" ludu ") || n.contains(" ludooh ")
                || n.contains(" opa ") || n.contains(" oppa ");
    }

    private boolean emModoConversa() {
        return aguardandoComando || sessaoMic
                || System.currentTimeMillis() < modoConversaAteMs
                || (conversaContinua != null && conversaContinua.isChecked());
    }

    /**
     * Ativação imediata a partir de resultado parcial ou final.
     * Qualquer alternativa com token de ativação (inclusive o reconhecedor
     * entender "tudo bom" quando ele disse "Ludo") dispara UMA vez
     * (debounce de 3s): cancela a escuta, responde balão+voz+vibração e
     * volta a ouvir já em modo conversa, sem exigir repetir "Ludo".
     * Retorna true se disparou.
     */
    /** Fala inteligível qualquer: pelo menos 2 letras (ex.: "Olá" quando ele disse "Ludo"). */
    private boolean falaInteligivel(String fala) {
        if (fala == null) return false;
        return normalizar(fala).replaceAll("[^a-z]", "").length() >= 2;
    }

    private boolean tentarAtivar(ArrayList<String> textos, boolean parcial) {
        return tentarAtivar(textos, parcial, false);
    }

    /**
     * amplo=true só na escuta interna do modo ativação: QUALQUER fala
     * inteligível acorda o Ludo (o reconhecedor já entendeu "Olá",
     * "tudo bom" etc. quando ele disse "Ludo"). No toque-para-falar
     * (voz do sistema) amplo=false: só o gatilho clássico, comando
     * dito direto continua sendo comando.
     */
    private boolean tentarAtivar(ArrayList<String> textos, boolean parcial, boolean amplo) {
        if (textos == null || falando) return false;
        String escolhido = null;
        for (String t : textos) {
            if (t != null && contemAtivacao(t)) { escolhido = t.trim(); break; }
        }
        if (escolhido == null && amplo) {
            for (String t : textos) {
                if (falaInteligivel(t)) { escolhido = t.trim(); break; }
            }
        }
        if (escolhido == null || escolhido.isEmpty()) return false;
        long agora = System.currentTimeMillis();
        if (agora - ultimaAtivacaoMs < 3000) return true; // já respondeu agora há pouco
        ultimaAtivacaoMs = agora;
        ultimoOuvido = escolhido;
        parcialPendente = "";
        errosSeguidos = 0;
        falhasPersistentes = 0;
        logEvento("ativacao " + (parcial ? "parcial" : "final") + ": " + escolhido);
        cancelarReinicio();
        geracaoEscuta++; // invalida callbacks da escuta que está sendo cancelada
        pararEscuta();
        restaurarApitos(); // vai responder/abrir voz do sistema: som normal
        mostrarOuvido("Ouvi: “" + escolhido + "”");
        limparBalaoSemMicrofone();
        String resto = comandoAposAtivacao(escolhido);
        if (maquinaVoz != null)
            maquinaVoz.onWakeWordDetected(resto.length() < 3 ? null : resto);
        // Modo conversa por 90s: a próxima fala já é comando.
        modoConversaAteMs = agora + 90000;
        if (resto.length() < 3) {
            aguardandoComando = true;
            abrirSistemaAposFala = true; // fimDaFala abre a voz do sistema p/ o comando
            String nome = nomePreferido();
            String resp = nome.isEmpty() ? "Estou aqui! O que vamos fazer?"
                    : "Estou aqui, " + nome + "! O que vamos fazer?";
            registrarConversa("\nVocê: " + escolhido);
            registrarConversa("\nLudo: " + resp);
            definirEstado(Estado.HAPPY);
            responderFalando(resp); // balão + voz + vibração; fimDaFala reabre a escuta
        } else {
            aguardandoComando = false;
            processarMensagem(resto);
        }
        atualizarDiagnostico();
        return true;
    }

    private void destruirReconhecedor() {
        if (reconhecedor != null) {
            try { reconhecedor.cancel(); } catch (Throwable ignored) { }
            try { reconhecedor.destroy(); } catch (Throwable ignored) { }
            reconhecedor = null;
        }
    }

    private void pararEscuta() {
        ouvindo = false;
        pararVosk();
        if (reconhecedor != null) {
            try { reconhecedor.cancel(); } catch (Throwable ignored) { }
        }
    }

    // ------------------------------------------------- ativacao offline Vosk
    private static final String[] ARQUIVOS_MODELO = {
        "final.mdl", "mfcc.conf", "HCLr.fst", "Gr.fst", "phones.txt",
        "word_boundary.int", "disambig_tid.int",
        "ivector/final.ie", "ivector/final.dubm", "ivector/final.mat",
        "ivector/global_cmvn.stats", "ivector/online_cmvn.conf", "ivector/splice.conf"
    };

    private File prepararModeloVosk() throws Exception {
        File destino = new File(getFilesDir(), "model-pt-v1");
        File marca = new File(destino, ".pronto-0.4.0");
        if (marca.exists()) return destino;
        for (String nome : ARQUIVOS_MODELO) {
            File saida = new File(destino, nome);
            File pai = saida.getParentFile();
            if (pai != null) pai.mkdirs();
            try (InputStream in = getAssets().open("model-pt/" + nome);
                 OutputStream out = new FileOutputStream(saida)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        }
        try (OutputStream out = new FileOutputStream(marca)) { out.write(1); }
        return destino;
    }

    /** Retorna true se assumiu a escuta (preparando ou rodando). */
    private boolean iniciarVosk() {
        if (voskFalhou) return false; // nao insistir: usa a escuta antiga
        if (voskRodando || voskPreparando) return true;
        voskPreparando = true;
        estadoWake = "preparando modelo offline…";
        registrarSubsistema("Vosk", "preparando modelo offline", null);
        mostrarOuvido("Preparando escuta offline “Ludo”…");
        new Thread(() -> {
            try {
                File modeloDir = prepararModeloVosk();
                if (voskModelo == null) {
                    org.vosk.LibVosk.setLogLevel(org.vosk.LogLevel.WARNINGS);
                    voskModelo = new org.vosk.Model(modeloDir.getAbsolutePath());
                }
                String gramatica = "[\"ludo\", \"tudo\", \"olá\", \"oi\", \"alô\", \"oppa\", \"[unk]\"]";
                org.vosk.Recognizer rec = new org.vosk.Recognizer(voskModelo, 16000.0f, gramatica);
                org.vosk.android.SpeechService servico =
                        new org.vosk.android.SpeechService(rec, 16000.0f);
                ui.post(() -> {
                    voskPreparando = false;
                    if (!escutaDesejada() || falando || usarVozSistema || sessaoMic
                            || (maquinaVoz != null && maquinaVoz.getState()
                                    != VoiceStateMachine.State.WAKE_VOSK)) {
                        try { servico.shutdown(); } catch (Throwable ignored) { }
                        estadoWake = "desligado";
                        agendarReinicio(600);
                        return;
                    }
                    voskServico = servico;
                    boolean ok = servico.startListening(new org.vosk.android.RecognitionListener() {
                        @Override public void onPartialResult(String json) { tratarResultadoVosk(json, true); }
                        @Override public void onResult(String json) { tratarResultadoVosk(json, false); }
                        @Override public void onFinalResult(String json) { tratarResultadoVosk(json, false); }
                        @Override public void onError(Exception e) {
                            ui.post(() -> {
                                logEvento("erro Vosk: " + e);
                                ultimoErroVoz = "escuta offline falhou";
                                registrarSubsistema("Vosk", "erro", String.valueOf(e));
                                pararVosk();
                                estadoWake = "erro (usando reconhecedor do celular)";
                                atualizarDiagnostico();
                                agendarReinicio(600);
                            });
                        }
                        @Override public void onTimeout() { }
                    });
                    voskRodando = ok;
                    ouvindo = ok;
                    registrarSubsistema("Vosk",
                            ok ? "ouvindo offline (gramatica restrita)" : "erro ao iniciar",
                            ok ? "nenhum" : "startListening retornou falso");
                    estadoWake = ok ? "ouvindo offline (Vosk pt)" : "erro ao iniciar";
                    if (ok) {
                        definirEstado(Estado.LISTENING);
                        limparBalaoSemMicrofone();
                        mostrarOuvido("Ouvindo offline… diga “Ludo!”");
                        logEvento("Vosk ouvindo (gramatica restrita)");
                    } else {
                        agendarReinicio(600);
                    }
                    atualizarDiagnostico();
                });
            } catch (Throwable t) {
                ui.post(() -> {
                    voskPreparando = false;
                    voskRodando = false;
                    voskFalhou = true;
                    estadoWake = "erro: " + t.getClass().getSimpleName()
                            + " (usando reconhecedor do celular)";
                    registrarSubsistema("Vosk", "erro (reserva do celular)",
                            t.getClass().getSimpleName());
                    ultimoErroVoz = "escuta offline indisponível";
                    logEvento("falha Vosk: " + t);
                    atualizarDiagnostico();
                    // Fallback: escuta antiga do SpeechRecognizer.
                    iniciarEscutaAntiga();
                });
            }
        }, "ludo-vosk-preparo").start();
        return true;
    }

    private void tratarResultadoVosk(String json, boolean parcial) {
        String texto = "";
        try {
            JSONObject o = new JSONObject(json);
            texto = o.optString(parcial ? "partial" : "text", "").trim();
        } catch (Throwable ignored) { }
        if (texto.isEmpty() || texto.equals("[unk]")) return;
        final String ouvido = texto;
        ui.post(() -> {
            if (!voskRodando || falando) return;
            ultimoOuvido = ouvido;
            mostrarOuvido("Ouvi: “" + ouvido + "”");
            logEvento("Vosk ouviu" + (parcial ? " (parcial): " : ": ") + ouvido);
            ArrayList<String> um = new ArrayList<>();
            um.add(ouvido);
            // Gramatica restrita: so palavras de chamada chegam aqui.
            if (!emModoConversa()) tentarAtivar(um, parcial, true);
        });
    }

    private void pararVosk() {
        if (voskServico != null) {
            try { voskServico.stop(); } catch (Throwable ignored) { }
            try { voskServico.shutdown(); } catch (Throwable ignored) { }
            voskServico = null;
        }
        if (voskRodando) logEvento("Vosk parado");
        if (voskRodando) registrarSubsistema("Vosk", "parado", null);
        voskRodando = false;
        if (!voskPreparando) estadoWake = "desligado";
    }

    private void iniciarEscutaAntiga() {
        // Caminho anterior (SpeechRecognizer) como reserva.
        if (ouvindo || falando || usarVozSistema) return;
        if (escutaLudo == null || !escutaLudo.isChecked()) return;
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            mostrarOuvido("Toque no microfone e fale.");
            return;
        }
        try {
            if (reconhecedor == null) reconhecedor = SpeechRecognizer.createSpeechRecognizer(this);
            final int geracao = ++geracaoEscuta;
            reconhecedor.setRecognitionListener(criarOuvinte(geracao));
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR");
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            silenciarApitos();
            ouvindo = true;
            definirEstado(Estado.LISTENING);
            mostrarOuvido("Ouvindo… diga “Ludo!”");
            reconhecedor.startListening(intent);
        } catch (Throwable t) {
            ouvindo = false;
            mostrarOuvido("Toque no microfone e fale.");
        }
    }

    private RecognitionListener criarOuvinte(final int geracao) {
        return new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle p) {
            if (geracao != geracaoEscuta) return;
            ouvindo = true;
            definirEstado(Estado.LISTENING);
            limparBalaoSemMicrofone();
            mostrarOuvido(aguardandoComando || System.currentTimeMillis() < modoConversaAteMs
                    ? "Pode falar, estou ouvindo…"
                    : "Ouvindo… diga “Ludo!”");
        }
        @Override public void onBeginningOfSpeech() {
            if (geracao == geracaoEscuta) mostrarOuvido("Ouvindo você…");
        }
        @Override public void onRmsChanged(float rms) { }
        @Override public void onBufferReceived(byte[] b) { }
        @Override public void onEndOfSpeech() { }
        @Override public void onError(int erro) {
            if (geracao != geracaoEscuta) return;
            ouvindo = false;
            if (falando || !emPrimeiroPlano) return;
            // Silencio/nao-entendeu e o normal esperando o "Ludo": nao conta
            // para o desligamento. So erros reais seguidos desligam (6).
            if (erro != SpeechRecognizer.ERROR_NO_MATCH
                    && erro != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) errosSeguidos++;
            ultimoErroVoz = "código " + erro + " — " + significadoErro(erro);
            registrarSubsistema("SpeechRecognizer", "erro na escuta de ativacao", ultimoErroVoz);
            logEvento("erro reconhecedor " + ultimoErroVoz);
            // Código 7/timeout depois de parcial inteligível: NÃO descartar.
            // "tudo bom" (ele disse Ludo) ativa; em modo conversa, vira comando.
            if ((erro == SpeechRecognizer.ERROR_NO_MATCH
                    || erro == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    && parcialPendente != null && !parcialPendente.trim().isEmpty()) {
                String pendente = parcialPendente.trim();
                parcialPendente = "";
                ArrayList<String> um = new ArrayList<>();
                um.add(pendente);
                if (!emModoConversa() && tentarAtivar(um, false, true)) return;
                if (emModoConversa()) {
                    ultimoOuvido = pendente;
                    mostrarOuvido("Ouvi: “" + pendente + "”");
                    aguardandoComando = false;
                    processarMensagem(pendente);
                    return;
                }
            }
            if (erro != SpeechRecognizer.ERROR_NO_MATCH
                    && erro != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) falhasPersistentes++;
            atualizarDiagnostico();
            if (falhasPersistentes >= 8
                    && erro != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                if (escutaLudo != null) escutaLudo.setChecked(false);
                destruirReconhecedor();
                bolha.setText("Minha escuta interna falhou algumas vezes, então desliguei a ativação. Toque no microfone e fale comigo.");
                mostrarOuvido("Toque no microfone e fale.");
                definirEstado(Estado.ERROR);
                atualizarDiagnostico();
                return;
            }
            switch (erro) {
                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                    bolha.setText("Preciso do microfone para te ouvir. Libera pra mim?");
                    mostrarOuvido("Sem permissão do microfone.");
                    definirEstado(Estado.ERROR);
                    if (!temPermissaoMic()) {
                        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                    }
                    break;
                case SpeechRecognizer.ERROR_NO_MATCH:
                case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                    // Silêncio ou fala não entendida: volta a ouvir sozinho.
                    if (escutaDesejada()) {
                        // Entre sessoes: aguardando (o ultimo ouvido segue no diagnostico).
                        definirEstado(Estado.IDLE);
                        mostrarOuvido("Aguardando você dizer “Ludo”…");
                        agendarReinicio(600);
                    } else definirEstado(Estado.IDLE);
                    break;
                case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                case SpeechRecognizer.ERROR_CLIENT:
                case SpeechRecognizer.ERROR_AUDIO:
                    destruirReconhecedor();
                    mostrarOuvido("Microfone ocupado, tentando de novo…");
                    agendarReinicio(700);
                    break;
                case SpeechRecognizer.ERROR_NETWORK:
                case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                case SpeechRecognizer.ERROR_SERVER:
                    mostrarOuvido("Reconhecimento de voz sem internet agora, tentando de novo…");
                    agendarReinicio(Math.min(4000, 800L * errosSeguidos));
                    break;
                default:
                    destruirReconhecedor();
                    mostrarOuvido("Escuta reiniciando…");
                    agendarReinicio(900);
            }
        }
        @Override public void onResults(Bundle resultados) {
            if (geracao != geracaoEscuta) return;
            ouvindo = false;
            errosSeguidos = 0;
            falhasPersistentes = 0;
            ArrayList<String> textos = resultados.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (textos == null || textos.isEmpty()) {
                mostrarOuvido("Não entendi. Diga “Ludo!” de novo?");
                agendarReinicio(600);
                return;
            }
            parcialPendente = "";
            // Fora do modo conversa, qualquer alternativa com gatilho ativa já.
            if (!emModoConversa() && tentarAtivar(textos, false, true)) return;
            String escolhido = textos.get(0);
            for (String t : textos) {
                if (contemNomeExplicito(t)) { escolhido = t; break; }
            }
            ultimoOuvido = escolhido.trim();
            mostrarOuvido("Ouvi: “" + ultimoOuvido + "”");
            logEvento("ouviu: " + ultimoOuvido);
            tratarFala(escolhido, true);
        }
        @Override public void onPartialResults(Bundle parcial) {
            if (geracao != geracaoEscuta) return;
            ArrayList<String> textos = parcial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (textos == null || textos.isEmpty()) return;
            String primeiro = "";
            for (String t : textos) {
                if (t != null && !t.trim().isEmpty()) { primeiro = t.trim(); break; }
            }
            if (primeiro.isEmpty()) return;
            ultimoOuvido = primeiro;
            parcialPendente = primeiro;
            mostrarOuvido("Ouvi: “" + ultimoOuvido + "”");
            // NÃO esperar onResults: parcial com gatilho ativa na hora
            // (fora do modo conversa, onde a fala inteira é o comando).
            if (!emModoConversa()) tentarAtivar(textos, true, true);
        }
        @Override public void onEvent(int tipo, Bundle p) { }
        };
    }

    private String normalizar(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}", "");
    }

    private boolean contemAtivacao(String fala) {
        String n = " " + normalizar(fala).replaceAll("[^a-z0-9 ]", " ").replaceAll(" +", " ") + " ";
        // Variações comuns do reconhecedor para "Ludo".
        return n.contains(" ludo ") || n.contains(" ludu ") || n.contains(" ludooh ")
                || n.contains(" tudo ") || n.contains(" nudo ") || n.contains(" luno ")
                || n.contains(" opa ") || n.contains(" oppa ");
    }

    private String comandoAposAtivacao(String fala) {
        String resto = fala.replaceFirst(
                "(?i)^.*?(ludo|ludu|tudo|nudo|luno|oppa|opa)[,!?. ]*", "").trim();
        // "tudo bom" / "ludo, tudo bem" etc.: o resto é só cumprimento.
        String n = normalizar(resto).replaceAll("[^a-z ]", " ").replaceAll(" +", " ").trim();
        if (n.equals("bom") || n.equals("boa") || n.equals("bem") || n.equals("ai")
                || n.equals("ei") || n.equals("ola") || n.equals("oi") || n.equals("alo")
                || n.equals("tudo bem") || n.equals("tudo bom") || n.equals("por favor")) {
            return "";
        }
        // Sem gatilho clássico e fala curta (1-2 palavras): foi só o chamado
        // mal reconhecido ("Olá", "banana"...). Ativa e pede o comando.
        // Fala longa sem gatilho é comando dito direto: processa.
        boolean tinhaGatilho = contemAtivacao(fala);
        if (!tinhaGatilho && n.split(" ").length <= 2) return "";
        return resto;
    }

    private void tratarFala(String fala) { tratarFala(fala, false); }

    private void tratarFala(String fala, boolean amplo) {
        String texto = fala.trim();
        if (texto.isEmpty()) { agendarReinicio(600); return; }
        // Em modo conversa, fala inteligível é comando e sempre recebe
        // resposta — inclusive "tudo bem", sem virar nova ativação.
        if (emModoConversa() && !contemNomeExplicito(texto)) {
            aguardandoComando = false;
            modoConversaAteMs = System.currentTimeMillis() + 90000;
            processarMensagem(texto);
            return;
        }
        boolean chamou = contemAtivacao(texto) || (amplo && falaInteligivel(texto));
        if (chamou) {
            ArrayList<String> um = new ArrayList<>();
            um.add(texto);
            if (tentarAtivar(um, false, amplo)) return;
        }
        if (emModoConversa()) {
            aguardandoComando = false;
            modoConversaAteMs = System.currentTimeMillis() + 90000;
            processarMensagem(texto);
            return;
        }
        // Só escuta de ativação ligada: ignora conversa alheia e volta a ouvir.
        mostrarOuvido("Ouvi: “" + texto + "” — diga “Ludo!” para me chamar.");
        agendarReinicio(600);
    }

    private void garantirTts(Runnable aoPronto) {
        if (tts != null && ttsPronto) { aoPronto.run(); return; }
        falaPendente = aoPronto;
        if (ttsCriando) return;
        ttsCriando = true;
        try {
            tts = new TextToSpeech(this, status -> {
                ttsCriando = false;
                ttsPronto = status == TextToSpeech.SUCCESS;
                estadoTts = ttsPronto ? "iniciando idioma" : "erro: sem motor de voz (código " + status + ")";
                if (!ttsPronto) registrarSubsistema("TTS", "sem motor de voz", estadoTts);
                logEvento("TTS init status=" + status);
                atualizarDiagnostico();
                if (ttsPronto && tts != null) {
                    Locale[] tentativas = {new Locale("pt", "BR"), new Locale("pt"),
                            Locale.getDefault(), Locale.US, Locale.ENGLISH};
                    String resultadoIdioma = "nenhum idioma aceito";
                    for (Locale loc : tentativas) {
                        int r = tts.setLanguage(loc);
                        logEvento("TTS idioma " + loc + " -> " + r);
                        if (r != TextToSpeech.LANG_MISSING_DATA
                                && r != TextToSpeech.LANG_NOT_SUPPORTED) {
                            resultadoIdioma = "pronta (" + loc.getDisplayLanguage() + ")";
                            break;
                        }
                    }
                    estadoTts = resultadoIdioma;
                    registrarSubsistema("TTS", resultadoIdioma,
                            resultadoIdioma.startsWith("pronta") ? "nenhum" : resultadoIdioma);
                    atualizarDiagnostico();
                    tts.setSpeechRate(1.0f);
                    tts.setPitch(1.05f);
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override public void onStart(String id) {
                            ui.post(() -> { falando = true; definirEstado(Estado.SPEAKING); });
                        }
                        @Override public void onDone(String id) { ui.post(MainActivity.this::fimDaFala); }
                        @Override public void onError(String id) { ui.post(MainActivity.this::fimDaFala); }
                    });
                    Runnable pendente = falaPendente;
                    falaPendente = null;
                    if (pendente != null) ui.post(pendente);
                } else {
                    // Sem voz: o texto já está no balão; nunca ficar mudo nem travado.
                    Runnable pendenteErro = falaPendente;
                    falaPendente = null;
                    if (pendenteErro != null) {
                        // Ainda assim executa o pendente: ele mostra no balão e destrava.
                        ui.post(pendenteErro);
                        return;
                    }
                    ui.post(() -> {
                        falando = false;
                        mostrarOuvido("Voz indisponível neste aparelho; resposta no balão.");
                        fimDaFala();
                    });
                }
            });
        } catch (Throwable t) {
            ttsCriando = false;
            falaPendente = null;
            falando = false;
            fimDaFala();
        }
    }

    private void responderFalando(String textoResposta) {
        bolha.setText(textoResposta);
        try {
            Vibrator vib = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vib != null) vib.vibrate(VibrationEffect.createOneShot(60,
                    VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (Throwable ignored) { }
        boolean capturarDepois = abrirSistemaAposFala;
        abrirSistemaAposFala = false;
        atualizarDiagnostico();
        if (maquinaVoz != null) {
            // Maquina para wake/captura, fala (Talk) e depois volta a
            // capturar (coleta/conversa continua) ou ao wake/idle.
            maquinaVoz.speakResponse(textoResposta, true, capturarDepois);
        } else {
            pararEscuta();
            falarTts(textoResposta);
        }
    }

    /** Adaptador TTS da maquina de voz. */
    private void falarTts(String textoResposta) {
        garantirTts(() -> {
            try {
                if (tts == null || !ttsPronto) {
                    falando = false;
                    registrarSubsistema("TTS", "indisponivel", estadoTts);
                    mostrarOuvido("Voz indisponível; resposta no balão acima.");
                    fimDaFala();
                    return;
                }
                int r = tts.speak(textoResposta, TextToSpeech.QUEUE_FLUSH, null, "ludo-fala");
                if (r == TextToSpeech.ERROR) {
                    estadoTts = "erro ao falar";
                    registrarSubsistema("TTS", "erro ao falar", estadoTts);
                    falando = false;
                    mostrarOuvido("Não consegui falar; resposta no balão.");
                    fimDaFala();
                } else {
                    falando = true;
                    registrarSubsistema("TTS", "falando", "nenhum");
                    definirEstado(Estado.SPEAKING);
                    atualizarDiagnostico();
                }
            } catch (Throwable t) {
                falando = false;
                registrarSubsistema("TTS", "erro", t.getClass().getSimpleName());
                fimDaFala();
            }
        });
    }

    private void pararFala() {
        falando = false;
        if (maquinaVoz != null) maquinaVoz.stopSpeaking("fala interrompida");
        else if (tts != null) { try { tts.stop(); } catch (Throwable ignored) { } }
        definirEstado(Estado.IDLE);
    }

    private void fimDaFala() {
        falando = false;
        registrarSubsistema("TTS", "pronta (fala concluida)", null);
        if (maquinaVoz != null) {
            // Maquina decide: capturar de novo, wake ou idle.
            maquinaVoz.onTtsFinished();
        } else {
            definirEstado(Estado.IDLE);
            mostrarOuvido("Toque no microfone e fale.");
        }
        atualizarDiagnostico();
    }

    @Override
    public void onRequestPermissionsResult(int codigo, String[] permissoes, int[] resultados) {
        super.onRequestPermissionsResult(codigo, permissoes, resultados);
        if (codigo == REQ_MIC) {
            if (resultados.length > 0 && resultados[0] == PackageManager.PERMISSION_GRANTED) {
                limparBalaoSemMicrofone();
                atualizarDiagnostico();
                if (comandoPendentePermissao) {
                    comandoPendentePermissao = false;
                    ouvirComandoInterno();
                } else if (escutaLudo != null && escutaLudo.isChecked()) {
                    if (maquinaVoz != null) {
                        maquinaVoz.setWakeEnabled(true);
                        maquinaVoz.resumeWakeIfEnabled();
                    } else agendarReinicio(600);
                } else {
                    abrirVozDoSistema();
                }
            } else {
                comandoPendentePermissao = false;
                if (escutaLudo != null && escutaLudo.isChecked()) escutaLudo.setChecked(false);
                ultimoErroVoz = "permissão do microfone negada";
                registrarSubsistema("SpeechRecognizer", "sem permissao", ultimoErroVoz);
                if (maquinaVoz != null) maquinaVoz.onCaptureError(9, ultimoErroVoz);
                atualizarDiagnostico();
                bolha.setText("Sem o microfone eu não te ouço, mas pode escrever para mim!");
                mostrarOuvido("Microfone não liberado. Toque no microfone para tentar de novo.");
                definirEstado(Estado.ERROR);
            }
        }
    }

    // ------------------------------------------------- autonomia/ferramentas
    private LinearLayout painelBase(String titulo) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackground(fundo(COR_PAINEL, 16, COR_NEON2));
        p.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        p.setLayoutParams(lp);
        p.addView(texto(titulo, 17, COR_NEON, true));
        return p;
    }

    private TextView textoPainel(String s) {
        TextView t = texto(s, 13, COR_SUAVE, false);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(0, dp(3), 0, dp(6));
        return t;
    }

    private void adicionarBotaoLinha(LinearLayout pai, String rotulo, View.OnClickListener acao) {
        Button b = botao(rotulo, 14);
        b.setOnClickListener(acao);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        lp.topMargin = dp(6);
        pai.addView(b, lp);
    }

    private boolean appDetectado(String pacote) {
        try { return getPackageManager().getLaunchIntentForPackage(pacote) != null; }
        catch (Throwable t) { return false; }
    }

    private LinearLayout montarFerramentas() {
        LinearLayout p = painelBase("Ferramentas e autonomia");
        p.addView(textoPainel("Eu abro aplicativos, pesquiso na web e, com a autonomia ligada, "
                + "operando o aplicativo por você: mando e-mail pelo Gmail e faço tarefas passo a passo. "
                + "Nada sensível acontece sem a sua confirmação."));

        // ---- Autonomia real: agente de acessibilidade ----
        p.addView(texto("Autonomia (operar aplicativos sozinho)", 15, COR_NEON, true));
        statusAutonomia = textoPainel("");
        p.addView(statusAutonomia);
        p.addView(textoPainel("Para eu enxergar a tela e tocar por você, ligue o serviço "
                + "“Ludo — autonomia” em Configurações > Acessibilidade. Exemplos depois de ligar: "
                + "“manda um e-mail para nome@exemplo.com assunto Olá mensagem Tudo bem?” ou "
                + "“abre o YouTube e pesquisa música relaxante”. Antes de enviar e-mail eu mostro "
                + "o resumo e peço confirmação; diante de senha ou pagamento eu paro."));
        adicionarBotaoLinha(p, "Ativar autonomia (Acessibilidade)", v -> abrirConfigAcessibilidade());
        adicionarBotaoLinha(p, "Parar tarefa agora", v -> pararTarefa("você pediu para parar"));
        logTarefa = textoPainel("Nenhuma tarefa autônoma ainda.");
        p.addView(logTarefa);
        atualizarStatusAutonomia();

        p.addView(texto("Aplicativos detectados neste aparelho", 15, COR_NEON, true));
        String[][] conhecidos = {
                {"WhatsApp", "com.whatsapp"}, {"YouTube", "com.google.android.youtube"},
                {"Gmail", "com.google.android.gm"}, {"Chrome", "com.android.chrome"},
                {"Instagram", "com.instagram.android"}, {"Facebook", "com.facebook.katana"},
                {"Telegram", "org.telegram.messenger"}, {"Spotify", "com.spotify.music"},
                {"Google Maps", "com.google.android.apps.maps"},
                {"Google Fotos", "com.google.android.apps.photos"},
                {"Play Store", "com.android.vending"}};
        LinearLayout grade = null;
        int coluna = 0;
        for (String[] app : conhecidos) {
            if (!appDetectado(app[1])) continue;
            if (coluna == 0) { grade = linha(); p.addView(grade); }
            final String nome = app[0], pacote = app[1];
            Button b = botao(nome, 14);
            b.setOnClickListener(v -> bolha.setText(abrirPacote(pacote, nome, 0)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(50), 1f);
            lp.setMargins(dp(3), dp(6), dp(3), 0);
            grade.addView(b, lp);
            coluna = (coluna + 1) % 2;
        }
        if (coluna == 1 && grade != null) {
            View espaco = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(50), 1f);
            lp.setMargins(dp(3), dp(6), dp(3), 0);
            grade.addView(espaco, lp);
        }
        adicionarBotaoLinha(p, "Abrir Configurações do celular", v -> bolha.setText(abrirConfiguracoesCelular(0)));
        p.addView(texto("Abrir outro aplicativo pelo nome", 14, COR_SUAVE, false));
        campoApp = campo("", "Ex.: Calculadora, Relógio, Arquivos…");
        p.addView(campoApp);
        adicionarBotaoLinha(p, "Abrir aplicativo", v -> {
            String nome = campoApp.getText().toString().trim();
            bolha.setText(nome.isEmpty() ? "Escreva o nome do aplicativo." : abrirAppPorNome(nome, 0));
        });

        p.addView(texto("Pesquisar na web / abrir site", 15, COR_NEON, true));
        campoBuscaWeb = campo("", "Ex.: previsão do tempo ou youtube.com");
        p.addView(campoBuscaWeb);
        adicionarBotaoLinha(p, "Pesquisar na web", v -> {
            String q = campoBuscaWeb.getText().toString().trim();
            bolha.setText(q.isEmpty() ? "Escreva o que quer pesquisar." : pesquisarWeb(q, 0));
        });

        p.addView(texto("E-mails", 15, COR_NEON, true));
        p.addView(textoPainel("Com a autonomia ligada, eu mando o e-mail sozinho pelo Gmail "
                + "(sempre com a sua confirmação antes de enviar). Sem ela, crio rascunho para "
                + "você revisar. Nunca digite a senha do seu e-mail neste app."));
        adicionarBotaoLinha(p, "Abrir Gmail / caixa de entrada", v -> bolha.setText(abrirGmail(0)));
        campoBuscaGmail = campo("", "Buscar no Gmail: ex. boleto, OPPA…");
        p.addView(campoBuscaGmail);
        adicionarBotaoLinha(p, "Buscar no Gmail", v -> {
            String q = campoBuscaGmail.getText().toString().trim();
            bolha.setText(q.isEmpty() ? "Escreva o que quer buscar no Gmail." : buscarGmail(q, 0));
        });
        p.addView(texto("Novo e-mail (rascunho para revisão)", 14, COR_SUAVE, false));
        campoEmailPara = campo("", "Para: nome@exemplo.com");
        campoEmailPara.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        p.addView(campoEmailPara);
        campoEmailAssunto = campo("", "Assunto");
        p.addView(campoEmailAssunto);
        campoEmailCorpo = campo("", "Mensagem");
        campoEmailCorpo.setSingleLine(false);
        campoEmailCorpo.setMinLines(3);
        p.addView(campoEmailCorpo);
        adicionarBotaoLinha(p, "Criar rascunho (revisar antes de enviar)", v -> confirmarRascunhoEmail(
                campoEmailPara.getText().toString().trim(),
                campoEmailAssunto.getText().toString().trim(),
                campoEmailCorpo.getText().toString().trim()));
        adicionarBotaoLinha(p, "Abrir OPPA Wallet (demonstração)", v -> abaSelecionada("Wallet"));
        return p;
    }

    private LinearLayout montarWallet() {
        LinearLayout p = painelBase("OPPA Wallet — em breve");
        TextView selo = texto("DEMONSTRAÇÃO — sem dinheiro real", 14, Color.rgb(255, 210, 120), true);
        selo.setGravity(Gravity.CENTER);
        selo.setBackground(fundo(Color.argb(90, 90, 60, 0), 14, Color.rgb(255, 190, 80)));
        selo.setPadding(dp(10), dp(8), dp(10), dp(8));
        p.addView(selo);
        TextView saldo = texto("Saldo simulado\nR$ 1.250,00", 26, COR_TEXTO, true);
        saldo.setGravity(Gravity.CENTER);
        saldo.setPadding(0, dp(14), 0, dp(6));
        p.addView(saldo);
        p.addView(textoPainel("Este saldo é fictício, só para mostrar como a carteira vai parecer. "
                + "Transferência bancária e Pix de verdade exigem instituição financeira licenciada "
                + "ou API Pix oficial, identidade verificada e a sua autorização em cada operação. "
                + "Nesta versão nenhum dado bancário é coletado e nenhuma transferência é feita."));
        adicionarBotaoLinha(p, "Pix (em breve)", v -> explicarWallet());
        adicionarBotaoLinha(p, "Transferir (em breve)", v -> explicarWallet());
        adicionarBotaoLinha(p, "Voltar às Ferramentas", v -> abaSelecionada("Ferramentas"));
        return p;
    }

    private void explicarWallet() {
        new AlertDialog.Builder(this)
                .setTitle("OPPA Wallet — demonstração")
                .setMessage("Ainda não é dinheiro real. Quando a carteira for lançada com uma "
                        + "instituição licenciada/API Pix, cada transferência vai pedir sua "
                        + "confirmação antes de acontecer.")
                .setPositiveButton("Entendi", null)
                .show();
    }

    private void abrirIntent(Intent intent, long atrasoMs) {
        Runnable abrir = () -> {
            try { startActivity(intent); }
            catch (Throwable t) {
                bolha.setText("Não consegui abrir isso neste aparelho.");
                Toast.makeText(this, "Não consegui abrir", Toast.LENGTH_SHORT).show();
            }
        };
        if (atrasoMs > 0) ui.postDelayed(abrir, atrasoMs); else abrir.run();
    }

    private String abrirPacote(String pacote, String nome, long atrasoMs) {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pacote);
            if (i == null) return "Não encontrei o " + nome + " instalado neste aparelho.";
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            logEvento("abriu aplicativo: " + nome);
            abrirIntent(i, atrasoMs);
            return "Abrindo o " + nome + "!";
        } catch (Throwable t) {
            return "Não consegui abrir o " + nome + " agora.";
        }
    }

    private String abrirConfiguracoesCelular(long atrasoMs) {
        logEvento("abriu configuracoes do celular");
        abrirIntent(new Intent(Settings.ACTION_SETTINGS), atrasoMs);
        return "Abrindo as Configurações do celular!";
    }

    private String abrirAppPorNome(String nomeBruto, long atrasoMs) {
        String nome = normalizar(nomeBruto).replaceAll("[^a-z0-9 ]", " ").replaceAll(" +", " ").trim();
        nome = nome.replaceFirst("^(o|a|os|as) ", "").replaceFirst("^(aplicativo|app) ", "").trim();
        if (nome.equals("configuracoes") || nome.equals("configuracao") || nome.equals("ajustes"))
            return abrirConfiguracoesCelular(atrasoMs);
        String[][] mapa = {
                {"whatsapp", "com.whatsapp", "WhatsApp"}, {"youtube", "com.google.android.youtube", "YouTube"},
                {"gmail", "com.google.android.gm", "Gmail"}, {"e mail", "com.google.android.gm", "Gmail"},
                {"email", "com.google.android.gm", "Gmail"}, {"chrome", "com.android.chrome", "Chrome"},
                {"navegador", "com.android.chrome", "Chrome"}, {"instagram", "com.instagram.android", "Instagram"},
                {"facebook", "com.facebook.katana", "Facebook"}, {"telegram", "org.telegram.messenger", "Telegram"},
                {"spotify", "com.spotify.music", "Spotify"}, {"maps", "com.google.android.apps.maps", "Google Maps"},
                {"mapa", "com.google.android.apps.maps", "Google Maps"}, {"mapas", "com.google.android.apps.maps", "Google Maps"},
                {"fotos", "com.google.android.apps.photos", "Google Fotos"},
                {"play store", "com.android.vending", "Play Store"}, {"loja", "com.android.vending", "Play Store"}};
        for (String[] m : mapa) if (nome.equals(m[0])) return abrirPacote(m[1], m[2], atrasoMs);
        // Genérico: procura entre os aplicativos instalados pelo nome exibido.
        try {
            Intent busca = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            java.util.List<ResolveInfo> apps = getPackageManager().queryIntentActivities(busca, 0);
            ResolveInfo melhor = null;
            for (ResolveInfo ri : apps) {
                String rotulo = normalizar(String.valueOf(ri.loadLabel(getPackageManager()))).trim();
                if (rotulo.equals(nome)) { melhor = ri; break; }
                if (melhor == null && (rotulo.contains(nome) || nome.contains(rotulo)) && rotulo.length() >= 3)
                    melhor = ri;
            }
            if (melhor != null) {
                String rotulo = String.valueOf(melhor.loadLabel(getPackageManager()));
                Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                i.setClassName(melhor.activityInfo.packageName, melhor.activityInfo.name);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                logEvento("abriu aplicativo por nome: " + rotulo);
                abrirIntent(i, atrasoMs);
                return "Abrindo o " + rotulo + "!";
            }
        } catch (Throwable ignored) { }
        return "Não encontrei um aplicativo chamado “" + nomeBruto.trim() + "” neste aparelho.";
    }

    private String pesquisarWeb(String consulta, long atrasoMs) {
        String q = consulta.trim();
        if (q.matches("(?i)^(https?://)?[a-z0-9-]+(\\.[a-z0-9-]+)+(/.*)?$") && !q.contains(" "))
            return abrirSite(q, atrasoMs);
        logEvento("pesquisa web");
        Intent i = new Intent(Intent.ACTION_WEB_SEARCH);
        i.putExtra(SearchManager.QUERY, q);
        try {
            if (i.resolveActivity(getPackageManager()) != null) {
                abrirIntent(i, atrasoMs);
                return "Pesquisando na web: " + q;
            }
        } catch (Throwable ignored) { }
        return abrirSite("https://www.google.com/search?q=" + Uri.encode(q), atrasoMs);
    }

    private String abrirSite(String url, long atrasoMs) {
        String u = url.trim();
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
        logEvento("abriu site");
        abrirIntent(new Intent(Intent.ACTION_VIEW, Uri.parse(u)), atrasoMs);
        return "Abrindo " + u.replaceFirst("^https?://", "") + "!";
    }

    private String abrirGmail(long atrasoMs) {
        String r = abrirPacote("com.google.android.gm", "Gmail", atrasoMs);
        if (r.startsWith("Abrindo")) return r;
        abrirIntent(new Intent(Intent.ACTION_VIEW, Uri.parse("https://mail.google.com")), atrasoMs);
        return "Abrindo seu e-mail no navegador!";
    }

    private String buscarGmail(String consulta, long atrasoMs) {
        String q = consulta.trim();
        logEvento("busca no gmail");
        try {
            Intent i = new Intent(Intent.ACTION_SEARCH);
            i.setPackage("com.google.android.gm");
            i.putExtra(SearchManager.QUERY, q);
            if (i.resolveActivity(getPackageManager()) != null) {
                abrirIntent(i, atrasoMs);
                return "Buscando no Gmail: " + q;
            }
        } catch (Throwable ignored) { }
        abrirIntent(new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://mail.google.com/mail/u/0/#search/" + Uri.encode(q))), atrasoMs);
        return "Buscando no Gmail: " + q;
    }

    private void confirmarRascunhoEmail(String para, String assunto, String corpo) {
        confirmacaoPendente = true;
        new AlertDialog.Builder(this)
                .setOnDismissListener(d -> confirmacaoPendente = false)
                .setTitle("Revisar antes de enviar")
                .setMessage("Vou abrir o rascunho no seu aplicativo de e-mail. "
                        + "Nada será enviado até você conferir e tocar em Enviar lá.")
                .setPositiveButton("Abrir rascunho", (d, w) ->
                        bolha.setText(criarRascunhoEmail(para, assunto, corpo, 0)))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private String criarRascunhoEmail(String para, String assunto, String corpo, long atrasoMs) {
        try {
            Intent i = new Intent(Intent.ACTION_SENDTO,
                    Uri.parse("mailto:" + Uri.encode(para == null ? "" : para.trim())));
            if (assunto != null && !assunto.trim().isEmpty()) i.putExtra(Intent.EXTRA_SUBJECT, assunto.trim());
            if (corpo != null && !corpo.trim().isEmpty()) i.putExtra(Intent.EXTRA_TEXT, corpo.trim());
            logEvento("rascunho de email criado (revisao do usuario)");
            abrirIntent(Intent.createChooser(i, "Revisar e-mail antes de enviar"), atrasoMs);
            return "Rascunho pronto! Confira no aplicativo de e-mail e só envie se estiver tudo certo.";
        } catch (Throwable t) {
            return "Não encontrei aplicativo de e-mail neste aparelho para criar o rascunho.";
        }
    }

    private String extrairApos(String texto, String... marcadores) {
        String baixo = texto.toLowerCase(new Locale("pt", "BR"));
        for (String m : marcadores) {
            int idx = baixo.indexOf(m);
            if (idx >= 0) return texto.substring(idx + m.length()).trim();
        }
        return null;
    }

    // ------------------------------------------- roteador de intencoes
    // Pedido de ACAO (e-mail, mensagem, operar app, pesquisar) e tratado
    // AQUI, antes do cerebro: o Gemini nunca "simula" uma acao em texto.
    // So conversa/pergunta livre segue para o modelo.

    private boolean ehPerguntaExplicacao(String n) {
        return n.matches(".*\\b(como funciona|como faco|como eu faco|como mando|como enviar|"
                + "o que e|o que significa|explica|explique|me explica|por que|porque)\\b.*")
                && !n.matches(".*\\b(quero|preciso|gostaria|pode|consegue)\\b.*"
                        + "\\b(manda|mande|envia|envie|escreve|escreva)\\b.*");
    }

    private boolean ehPedidoEmail(String n, String original) {
        if (ehPerguntaExplicacao(n)) return false;
        String verbo = "(manda|mande|mandar|envia|envie|enviar|escreve|escreva|escrever|"
                + "cria|crie|criar|prepara|prepare|preparar|redige|redigir|compoe|compor|"
                + "dispara|dispare|disparar|responde|responder)";
        String alvo = "(e mail|email|gmail)";
        if (n.matches(".*" + verbo + "\\b.*" + alvo + "\\b.*")) return true;
        if (n.matches(".*" + alvo + "\\b.*" + verbo + "\\b.*")) return true;
        if (n.matches(".*\\b(novo|nova) (e mail|email)\\b.*")) return true;
        if (n.matches(".*\\b(rascunho|mensagem) de (e mail|email)\\b.*")) return true;
        if (n.matches(".*\\b(quero|preciso|gostaria de|pode|consegue)\\b.*" + alvo + "\\b.*")
                && n.matches(".*" + verbo + "\\b.*")) return true;
        // Endereco de e-mail dito/escrito + verbo de envio, mesmo sem a
        // palavra "e-mail": "manda para nome@exemplo.com ..."
        if (!extrairEmailFalado(original).isEmpty()
                && n.matches(".*" + verbo + "\\b.*")) return true;
        return false;
    }

    private String extrairEmailFalado(String texto) {
        Matcher direto = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
                .matcher(texto);
        if (direto.find()) return direto.group().toLowerCase(new Locale("pt", "BR"));
        String t = " " + normalizar(texto).replaceAll("[^a-z0-9@. ]", " ")
                .replaceAll(" +", " ").trim() + " ";
        t = t.replace(" arroba ", "@").replace(" ponto ", ".").replace(" ", "");
        Matcher falado = Pattern.compile("[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}").matcher(t);
        return falado.find() ? falado.group() : "";
    }

    /** Monta o e-mail pedindo um campo por vez; nunca vai ao Gemini. */
    private String tratarPedidoEmail(String original) {
        String para = extrairEmailFalado(original);
        String nome = "";
        if (para.isEmpty()) {
            String falado = extrairApos(original, "para o ", "para a ", "para ", "pro ", "pra ");
            if (falado != null) {
                nome = falado.split("(?i)\\b(assunto|mensagem|corpo|dizendo|falando)\\b")[0]
                        .trim().replaceAll("[.!?,]+$", "").trim();
                if (nome.length() > 40) nome = "";
            }
        }
        String assunto = extrairApos(original, "assunto ", "assunto: ");
        if (assunto != null) assunto = assunto.split("(?i)\\b(mensagem|corpo|dizendo|falando)\\b")[0].trim();
        String corpo = extrairApos(original, "mensagem ", "mensagem: ", "corpo ", "dizendo ", "falando ");
        if (corpo != null) corpo = corpo.trim();
        emailPendentePara = para;
        emailPendenteAssunto = assunto;
        emailPendenteCorpo = corpo;
        emailPendenteNome = nome;
        logEvento("roteador: pedido de email (autonomia, nao Gemini)");
        return avancarColetaEmail();
    }

    private String perguntarCampoEmail(String pergunta) {
        aguardandoComando = true;
        modoConversaAteMs = System.currentTimeMillis() + 180000;
        abrirSistemaAposFala = true; // fimDaFala abre o microfone p/ a resposta
        return pergunta;
    }

    private String avancarColetaEmail() {
        abaSelecionada("Ferramentas");
        if (campoEmailPara != null) campoEmailPara.setText(emailPendentePara);
        if (campoEmailAssunto != null)
            campoEmailAssunto.setText(emailPendenteAssunto == null ? "" : emailPendenteAssunto);
        if (campoEmailCorpo != null)
            campoEmailCorpo.setText(emailPendenteCorpo == null ? "" : emailPendenteCorpo);
        if (emailPendentePara == null || emailPendentePara.isEmpty()) {
            etapaColetaEmail = 1;
            return perguntarCampoEmail(emailPendenteNome.isEmpty()
                    ? "Claro! Para qual e-mail eu mando? Diga o endereco, por exemplo nome arroba exemplo ponto com."
                    : "Claro! Qual e o e-mail de " + emailPendenteNome
                            + "? Diga o endereco, por exemplo nome arroba exemplo ponto com.");
        }
        if (emailPendenteAssunto == null) {
            etapaColetaEmail = 2;
            return perguntarCampoEmail("Qual e o assunto do e-mail? Se nao quiser assunto, diga sem assunto.");
        }
        if (emailPendenteCorpo == null) {
            etapaColetaEmail = 3;
            return perguntarCampoEmail("E qual e a mensagem? Diga o texto que eu escrevo no e-mail.");
        }
        etapaColetaEmail = 0;
        String para = emailPendentePara, assunto = emailPendenteAssunto, corpo = emailPendenteCorpo;
        emailPendentePara = ""; emailPendenteAssunto = null; emailPendenteCorpo = null;
        emailPendenteNome = "";
        return confirmarEnvioEmailAutonomo(para, assunto, corpo);
    }

    private String continuarColetaEmail(String resposta) {
        String n = normalizar(resposta).trim();
        if (n.matches(".*\\b(cancela|cancelar|esquece|deixa pra la|para)\\b.*")
                && etapaColetaEmail != 3) {
            etapaColetaEmail = 0;
            emailPendentePara = ""; emailPendenteAssunto = null; emailPendenteCorpo = null;
            return "Tudo bem, cancelei o e-mail. Nada foi enviado.";
        }
        if (etapaColetaEmail == 1) {
            String email = extrairEmailFalado(resposta);
            if (email.isEmpty())
                return perguntarCampoEmail("Nao entendi o endereco. Diga de novo, por exemplo nome arroba gmail ponto com.");
            emailPendentePara = email;
        } else if (etapaColetaEmail == 2) {
            emailPendenteAssunto = n.contains("sem assunto") ? "" : resposta.trim();
        } else if (etapaColetaEmail == 3) {
            if (n.equals("cancela") || n.equals("cancelar")) {
                etapaColetaEmail = 0;
                return "Tudo bem, cancelei o e-mail. Nada foi enviado.";
            }
            emailPendenteCorpo = n.contains("sem mensagem") ? "" : resposta.trim();
        }
        return avancarColetaEmail();
    }

    /** Ações locais de autonomia. Retorna a resposta falada ou null (segue p/ cérebro). */
    private String executarAcaoAutonomia(String mensagem) {
        String original = mensagem.trim();
        String n = normalizar(original).replaceAll("[^a-z0-9@. ]", " ").replaceAll(" +", " ").trim();
        long atraso = 1100; // tempo de ouvir a confirmação antes de trocar de app

        // Parar tarefa autônoma / ativar autonomia.
        if (n.contains("parar tarefa") || n.contains("para a tarefa") || n.equals("para")
                || n.contains("cancelar tarefa")) {
            pararTarefa("você pediu para parar");
            return "Parei a tarefa. Nada mais será tocado.";
        }
        if (n.contains("ativar autonomia") || n.contains("ligar autonomia")
                || n.contains("acessibilidade")) {
            abaSelecionada("Ferramentas");
            return abrirConfigAcessibilidade();
        }
        // E-MAIL primeiro, amplo: nunca cai no Gemini simulando a acao.
        if (ehPedidoEmail(n, original)) return tratarPedidoEmail(original);
        // Pesquisar dentro do YouTube operando o aplicativo.
        Matcher my = Pattern.compile(
                "(?i)(?:abre|abra|abrir|entra|entrar)(?: no| o)? youtube e (?:pesquisa|pesquise|pesquisar|busca|busque|buscar|procura|procure|procurar)(?: por)? (.+)$")
                .matcher(original);
        if (my.find()) return pesquisarYouTubeAutonomo(my.group(1).trim());
        Matcher my2 = Pattern.compile(
                "(?i)(?:pesquisa|pesquise|pesquisar|busca|busque|buscar|procura|procure|procurar)(?: por)? (.+?) no youtube$")
                .matcher(original);
        if (my2.find()) return pesquisarYouTubeAutonomo(my2.group(1).trim());
        // Mensagem em aplicativo: agente generico (confirma antes de enviar).
        if (!ehPerguntaExplicacao(n) && n.matches(
                ".*\\b(manda|mande|mandar|envia|envie|enviar|escreve|escreva|escrever|responde|responder|fala|fale|falar)\\b.*"
                        + "\\b(mensagem|whatsapp|telegram|instagram)\\b.*"))
            return iniciarAgenteGenerico(original, null);
        // "Abre X e faz Y" / "usa X para Y": agente generico no app X.
        Matcher mg = Pattern.compile("(?i)^(abre|abra|abrir|entra|entrar)(?: no| na| o| a)? (.+?) e (.+)$")
                .matcher(original);
        if (mg.find() && !normalizar(mg.group(2)).contains("site"))
            return iniciarAgenteGenerico(original, mg.group(2).trim());
        Matcher mu = Pattern.compile("(?i)^(usa|use|usar)(?: o| a)? (.+?) para (.+)$").matcher(original);
        if (mu.find()) return iniciarAgenteGenerico(original, mu.group(2).trim());

        // OPPA Wallet / dinheiro: sempre demonstração nesta versão.
        if (n.contains("oppa wallet") || n.contains("carteira") || n.contains("meu saldo")
                || n.contains("transfer") || n.contains("fazer um pix") || n.contains("pagar")) {
            abaSelecionada("Wallet");
            if (n.contains("transfer") || n.contains("pix") || n.contains("pagar"))
                return "A OPPA Wallet ainda é demonstração, sem dinheiro real. Transferência de verdade "
                        + "vem com instituição licenciada e a sua confirmação em cada operação.";
            return "Aqui está a OPPA Wallet, ainda em demonstração: saldo simulado de mil duzentos e cinquenta reais, sem dinheiro real.";
        }
        // Buscar no Gmail / e-mails.
        String buscaEmail = null;
        Matcher mb = Pattern.compile("(?i)(?:busca|busque|buscar|pesquisa|pesquise|pesquisar|procura|procure|procurar|le|ler|ve|ver|mostra|mostre|mostrar)(?: no| os| as)? (?:gmail|e-?mails?)(?: por| sobre)? (.+)$")
                .matcher(original);
        if (mb.find()) buscaEmail = mb.group(1);
        if (buscaEmail != null && !buscaEmail.trim().isEmpty()) return buscarGmail(buscaEmail, atraso);
        if (n.equals("abrir gmail") || n.equals("abrir e mail") || n.equals("abrir email")
                || n.contains("caixa de entrada") || n.equals("meus e mails") || n.equals("meus emails"))
            return abrirGmail(atraso);
        // Pesquisar na web / abrir site.
        Matcher mw = Pattern.compile("(?i)(?:pesquisa|pesquise|pesquisar|busca|busque|buscar|procura|procure|procurar)(?: na| no)? (?:web|internet|google)(?: por)? (.+)$")
                .matcher(original);
        if (mw.find()) return pesquisarWeb(mw.group(1), atraso);
        Matcher mw2 = Pattern.compile("(?i)(?:pesquisa|pesquise|pesquisar|busca|busque|buscar) (.+?) na (?:web|internet)$").matcher(original);
        if (mw2.find()) return pesquisarWeb(mw2.group(1), atraso);
        Matcher ms = Pattern.compile("(?i)(?:abre|abra|abrir|acessa|acesse|acessar)(?: o)? site (.+)$").matcher(original);
        if (ms.find()) return abrirSite(ms.group(1).trim(), atraso);
        // Pesquisar sozinho (sem dizer onde): web, nunca conversa simulada.
        Matcher mp = Pattern.compile(
                "(?i)^(pesquisa|pesquise|pesquisar|busca|busque|buscar|procura|procure|procurar)(?: por)? (.+)$")
                .matcher(original);
        if (mp.find() && !ehPerguntaExplicacao(n)) return pesquisarWeb(mp.group(2).trim(), atraso);
        // Ferramentas / aplicativos.
        if (n.equals("ferramentas") || n.contains("quais aplicativos") || n.contains("listar aplicativos")
                || n.equals("abrir ferramentas")) {
            abaSelecionada("Ferramentas");
            return "Aqui estão minhas ferramentas: aplicativos, web e e-mails. É só tocar ou pedir por voz.";
        }
        Matcher ma = Pattern.compile("(?i)^(abre|abra|abrir|inicia|inicie|iniciar|executa|execute|executar|liga|ligue|ligar)(?: o| a)? (?:aplicativo |app )?(.+)$")
                .matcher(original);
        if (ma.find()) {
            String alvo = ma.group(2).trim();
            String alvoN = normalizar(alvo).trim();
            if (alvoN.equals("gmail") || alvoN.equals("e mail") || alvoN.equals("email")) return abrirGmail(atraso);
            if (alvoN.startsWith("site ")) return abrirSite(alvo.substring(5).trim(), atraso);
            return abrirAppPorNome(alvo, atraso);
        }
        return null;
    }

    // ------------------------------------------- autonomia real (agente)
    // O Ludo opera outros aplicativos pelo servico de acessibilidade:
    // le a tela, clica, digita e rola passo a passo, com registro,
    // botao/notificacao para parar e confirmacao antes do sensivel.

    private void atualizarStatusAutonomia() {
        boolean ligado = LudoAcessibilidadeService.ativo();
        LudoAcessibilidadeService serv = servicoAutonomia();
        registrarSubsistema("Acessibilidade",
                ligado ? (serv == null ? "ligada" : serv.ultimoEstado()) : "desligada",
                serv == null ? null : serv.ultimoErro());
        if (statusAutonomia == null) return;
        statusAutonomia.setText(ligado
                ? "Autonomia: LIGADA. Posso operar aplicativos quando você pedir."
                : "Autonomia: DESLIGADA. Ligue em Configurações > Acessibilidade > "
                        + "“Ludo — autonomia” para eu mandar e-mail e operar aplicativos sozinho.");
        statusAutonomia.setTextColor(ligado ? Color.rgb(120, 255, 170) : Color.rgb(255, 210, 120));
    }

    private String abrirConfigAcessibilidade() {
        logEvento("abriu configuracoes de acessibilidade");
        bolha.setText("Vou abrir as Configurações de Acessibilidade. Toque em "
                + "“Ludo — autonomia”, ligue o interruptor e volte para cá.");
        ui.postDelayed(() -> {
            try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
            catch (Throwable t) { bolha.setText("Não consegui abrir as Configurações neste aparelho."); }
        }, 1200);
        return "Abrindo a Acessibilidade: ligue “Ludo — autonomia” e volte. "
                + "Aí eu passo a operar os aplicativos por você.";
    }

    private void registrarPasso(String passo) {
        passosTarefa.add(passo);
        logEvento("tarefa: " + passo);
        if (logTarefa != null) {
            StringBuilder sb = new StringBuilder("Tarefa autônoma:\n");
            for (String p : passosTarefa) sb.append("• ").append(p).append("\n");
            logTarefa.setText(sb.toString().trim());
        }
        mostrarOuvido(passo);
    }

    private int iniciarTarefa(String descricao) {
        tarefaCancelada = false;
        tarefaAtiva = true;
        orquestrador.begin(descricao);
        registrarSubsistema("Acessibilidade", "tarefa: " + descricao, null);
        int geracao = ++tarefaGeracao;
        passosTarefa.clear();
        definirEstado(Estado.EXECUTING);
        registrarPasso("Começando: " + descricao);
        notificacaoTarefa(descricao);
        return geracao;
    }

    private void encerrarTarefa(int geracao, String mensagem, boolean sucesso) {
        if (geracao != tarefaGeracao) return;
        tarefaAtiva = false;
        orquestrador.finish(sucesso, mensagem);
        registrarSubsistema("Acessibilidade",
                sucesso ? "tarefa concluida" : "tarefa encerrada",
                sucesso ? "nenhum" : mensagem);
        registrarPasso(mensagem);
        cancelarNotificacaoTarefa();
        definirEstado(sucesso ? Estado.SUCCESS : Estado.ERROR);
        if (sucesso) tocarAnimacao3d("Jump"); // v0.9.0: comemora tarefa feita
        registrarConversa("\nLudo: " + mensagem);
        responderFalando(mensagem);
        atualizarStatusAutonomia();
    }

    private void pararTarefa(String motivo) {
        if (!tarefaAtiva) {
            if (logTarefa != null) logTarefa.setText("Nenhuma tarefa autônoma em andamento.");
            return;
        }
        tarefaCancelada = true;
        orquestrador.requestStop();
        tarefaGeracao++;
        tarefaAtiva = false;
        registrarPasso("Tarefa interrompida: " + motivo + ".");
        cancelarNotificacaoTarefa();
        definirEstado(Estado.IDLE);
        bolha.setText("Parei a tarefa, como você pediu. Nada mais será tocado.");
    }

    private boolean tarefaValida(int geracao) {
        return tarefaAtiva && !tarefaCancelada && geracao == tarefaGeracao;
    }

    /** Espera e continua só se a tarefa não foi cancelada. */
    private void aguardarPasso(int geracao, long ms, Runnable proximo) {
        ui.postDelayed(() -> { if (tarefaValida(geracao)) proximo.run(); }, ms);
    }

    /** Repete uma tentativa até dar certo, acabar ou cancelarem. */
    private void tentarAte(int geracao, int tentativas, long intervaloMs,
                           java.util.function.BooleanSupplier tentativa,
                           Runnable aoConseguir, Runnable aoFalhar) {
        if (!tarefaValida(geracao)) return;
        boolean ok = false;
        try { ok = tentativa.getAsBoolean(); } catch (Throwable ignored) { }
        if (ok) { aoConseguir.run(); return; }
        if (tentativas <= 1) { aoFalhar.run(); return; }
        aguardarPasso(geracao, intervaloMs,
                () -> tentarAte(geracao, tentativas - 1, intervaloMs, tentativa, aoConseguir, aoFalhar));
    }

    private void notificacaoTarefa(String descricao) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 44);
            }
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            nm.createNotificationChannel(new NotificationChannel(
                    "ludo_tarefas", "Tarefas do Ludo", NotificationManager.IMPORTANCE_LOW));
            Intent parar = new Intent(this, MainActivity.class)
                    .putExtra("parar_tarefa", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(this, 7, parar,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification n = new Notification.Builder(this, "ludo_tarefas")
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("Ludo trabalhando: " + descricao)
                    .setContentText("Toque aqui para parar a tarefa.")
                    .setContentIntent(pi)
                    .setOngoing(true)
                    .build();
            nm.notify(7, n);
        } catch (Throwable ignored) { }
    }

    private void cancelarNotificacaoTarefa() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(7);
        } catch (Throwable ignored) { }
    }

    private void trazerLudoFrente() {
        try {
            Intent i = new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(i);
        } catch (Throwable ignored) { }
    }

    private LudoAcessibilidadeService servicoAutonomia() {
        return LudoAcessibilidadeService.instancia();
    }

    private boolean pararSeTelaSensivel(int geracao) {
        LudoAcessibilidadeService s = servicoAutonomia();
        if (s != null) {
            String motivo = s.motivoTelaSensivel();
            if (orquestrador.checkSensitive(!motivo.isEmpty(), motivo)
                    != AutonomyOrchestrator.StopReason.NONE) {
                registrarSubsistema("Acessibilidade", "bloqueado: tela sensivel", motivo);
                trazerLudoFrente();
                encerrarTarefa(geracao, "Parei na hora: a tela está pedindo senha, PIN, "
                        + "código, pagamento ou autenticação (" + motivo + "). "
                        + "Isso quem faz é você, por segurança. Não li nem digitei nada.", false);
                return true;
            }
        }
        return false;
    }

    // ---- tarefa guiada: enviar e-mail pelo Gmail, com 2 confirmações ----
    private String confirmarEnvioEmailAutonomo(String para, String assunto, String corpo) {
        if (!LudoAcessibilidadeService.ativo()) {
            abaSelecionada("Ferramentas");
            atualizarStatusAutonomia();
            confirmacaoPendente = true;
            new AlertDialog.Builder(this)
                    .setOnDismissListener(d -> confirmacaoPendente = false)
                    .setTitle("Autonomia desligada")
                    .setMessage("Para eu mandar o e-mail sozinho pelo Gmail, ligue minha "
                            + "autonomia (Acessibilidade). Ou abra o rascunho preenchido "
                            + "e envie você mesmo:\n\nPara: " + para
                            + "\nAssunto: " + (assunto.isEmpty() ? "(sem assunto)" : assunto)
                            + "\nMensagem: " + (corpo.isEmpty() ? "(vazia)" : corpo))
                    .setPositiveButton("Ativar autonomia", (d, w) -> abrirConfigAcessibilidade())
                    .setNeutralButton("Abrir rascunho", (d, w) ->
                            bolha.setText(criarRascunhoEmail(para, assunto, corpo, 0)))
                    .setNegativeButton("Cancelar", null)
                    .show();
            return "Minha autonomia esta desligada, entao nao mando sozinho ainda. "
                    + "Toque em Ativar autonomia, ou em Abrir rascunho para enviar voce mesmo.";
        }
        String resumo = "Vou operar o Gmail por você:\n\nPara: " + para
                + "\nAssunto: " + (assunto.isEmpty() ? "(sem assunto)" : assunto)
                + "\nMensagem: " + (corpo.isEmpty() ? "(vazia)" : corpo)
                + "\n\nPreencho tudo e, antes de tocar em Enviar, peço sua confirmação final.";
        confirmacaoPendente = true;
        new AlertDialog.Builder(this)
                .setOnDismissListener(d -> confirmacaoPendente = false)
                .setTitle("Mandar este e-mail?")
                .setMessage(resumo)
                .setPositiveButton("Sim, pode mandar", (d, w) -> enviarEmailAutonomo(para, assunto, corpo))
                .setNegativeButton("Cancelar", null)
                .show();
        return "Confira o resumo do e-mail e confirme para eu mandar pelo Gmail.";
    }

    private void enviarEmailAutonomo(String para, String assunto, String corpo) {
        final int g = iniciarTarefa("enviar e-mail para " + para);
        registrarPasso("Abrindo o Gmail…");
        String r = abrirPacote("com.google.android.gm", "Gmail", 0);
        if (!r.startsWith("Abrindo")) {
            encerrarTarefa(g, "Não encontrei o Gmail neste aparelho, então não mandei o e-mail.", false);
            return;
        }
        aguardarPasso(g, 2800, () -> {
            if (pararSeTelaSensivel(g)) return;
            registrarPasso("Procurando o botão Escrever…");
            tentarAte(g, 6, 1200,
                    () -> servicoAutonomia() != null
                            && servicoAutonomia().clicarPorTexto("Escrever", "Compose", "Novo e-mail"),
                    () -> aguardarPasso(g, 1600, () -> preencherEmail(g, para, assunto, corpo)),
                    () -> {
                        // Talvez a tela de escrita já esteja aberta.
                        LudoAcessibilidadeService s = servicoAutonomia();
                        if (s != null && (s.telaContem("Para") || s.telaContem("Assunto")))
                            preencherEmail(g, para, assunto, corpo);
                        else {
                            trazerLudoFrente();
                            encerrarTarefa(g, "Abri o Gmail, mas não achei o botão Escrever. "
                                    + "Não mandei nada; tente de novo com o Gmail na caixa de entrada.", false);
                        }
                    });
        });
    }

    private void preencherEmail(int g, String para, String assunto, String corpo) {
        if (!tarefaValida(g) || pararSeTelaSensivel(g)) return;
        registrarPasso("Preenchendo o destinatário…");
        tentarAte(g, 5, 1000,
                () -> servicoAutonomia() != null && servicoAutonomia()
                        .digitarEmCampo(para, "Para", "To", "Destinatários", "Destinatarios"),
                () -> {
                    LudoAcessibilidadeService s = servicoAutonomia();
                    if (s != null) s.pressionarEnter();
                    aguardarPasso(g, 900, () -> {
                        registrarPasso("Preenchendo o assunto…");
                        boolean okAssunto = assunto.isEmpty() || (servicoAutonomia() != null
                                && servicoAutonomia().digitarEmCampo(assunto, "Assunto", "Subject"));
                        if (!okAssunto) registrarPasso("Não achei o campo Assunto; sigo para a mensagem.");
                        aguardarPasso(g, 700, () -> {
                            registrarPasso("Escrevendo a mensagem…");
                            boolean okCorpo = corpo.isEmpty() || (servicoAutonomia() != null
                                    && servicoAutonomia().digitarEmCampo(corpo,
                                            "Escrever e-mail", "Compose email", "Mensagem"));
                            if (!okCorpo) {
                                trazerLudoFrente();
                                encerrarTarefa(g, "Preenchi parte do e-mail, mas não achei onde "
                                        + "escrever a mensagem. Não enviei; o rascunho ficou no Gmail.", false);
                                return;
                            }
                            aguardarPasso(g, 900, () -> confirmacaoFinalEmail(g, para, assunto, corpo));
                        });
                    });
                },
                () -> {
                    trazerLudoFrente();
                    encerrarTarefa(g, "Abri o Gmail, mas não achei o campo do destinatário. "
                            + "Não enviei nada.", false);
                });
    }

    private void confirmacaoFinalEmail(int g, String para, String assunto, String corpo) {
        if (!tarefaValida(g)) return;
        registrarPasso("E-mail preenchido. Pedindo sua confirmação final…");
        trazerLudoFrente();
        confirmacaoPendente = true;
        aguardarPasso(g, 900, () -> new AlertDialog.Builder(this)
                .setOnDismissListener(d -> confirmacaoPendente = false)
                .setTitle("Enviar agora?")
                .setMessage("O e-mail está preenchido no Gmail:\n\nPara: " + para
                        + "\nAssunto: " + (assunto.isEmpty() ? "(sem assunto)" : assunto)
                        + "\nMensagem: " + (corpo.isEmpty() ? "(vazia)" : corpo)
                        + "\n\nPosso tocar em Enviar?")
                .setPositiveButton("Enviar", (d, w) -> tocarEnviarEmail(g, para))
                .setNegativeButton("Não enviar", (d, w) -> encerrarTarefa(g,
                        "Não enviei. O e-mail ficou preenchido como rascunho no Gmail.", false))
                .setOnCancelListener(d -> encerrarTarefa(g,
                        "Não enviei. O e-mail ficou preenchido como rascunho no Gmail.", false))
                .show());
    }

    private void tocarEnviarEmail(int g, String para) {
        if (!tarefaValida(g)) return;
        registrarPasso("Confirmacao explicita recebida. Voltando ao Gmail para enviar…");
        abrirPacote("com.google.android.gm", "Gmail", 0);
        aguardarPasso(g, 2000, () -> {
            if (pararSeTelaSensivel(g)) return;
            tentarAte(g, 5, 1100,
                    () -> servicoAutonomia() != null
                            && servicoAutonomia().clicarPorTexto("Enviar", "Send"),
                    () -> aguardarPasso(g, 2200, () -> {
                        // So marca enviado com evidencia real na tela.
                        LudoAcessibilidadeService s2 = servicoAutonomia();
                        String evidencia = s2 == null ? "" : s2.evidenciaEmailEnviado();
                        trazerLudoFrente();
                        if (!evidencia.isEmpty()) {
                            encerrarTarefa(g, "Pronto! E-mail para " + para
                                    + " enviado — confirmei na tela (" + evidencia + ").", true);
                        } else {
                            encerrarTarefa(g, "Toquei em Enviar no Gmail, mas não vi "
                                    + "confirmação na tela. Confira no Gmail e na caixa de "
                                    + "Enviados antes de mandar de novo.", false);
                        }
                    }),
                    () -> {
                        trazerLudoFrente();
                        encerrarTarefa(g, "Voltei ao Gmail, mas não achei o botão Enviar. "
                                + "Confira a tela: o e-mail pode estar pronto para você enviar.", false);
                    });
        });
    }

    // ---- tarefa guiada: pesquisar no YouTube operando o aplicativo ----
    private String pesquisarYouTubeAutonomo(String consulta) {
        if (!LudoAcessibilidadeService.ativo()) {
            abaSelecionada("Ferramentas");
            return "Para eu pesquisar dentro do YouTube sozinho, ligue minha autonomia em "
                    + "Ferramentas > “Ativar autonomia (Acessibilidade)”.";
        }
        final int g = iniciarTarefa("pesquisar no YouTube: " + consulta);
        registrarPasso("Abrindo o YouTube…");
        String r = abrirPacote("com.google.android.youtube", "YouTube", 0);
        if (!r.startsWith("Abrindo")) {
            encerrarTarefa(g, "Não encontrei o YouTube neste aparelho.", false);
            return r;
        }
        aguardarPasso(g, 3000, () -> {
            if (pararSeTelaSensivel(g)) return;
            registrarPasso("Tocando na lupa de pesquisa…");
            tentarAte(g, 5, 1200,
                    () -> servicoAutonomia() != null
                            && servicoAutonomia().clicarPorTexto("Pesquisar", "Search"),
                    () -> aguardarPasso(g, 1300, () -> {
                        registrarPasso("Digitando “" + consulta + "”…");
                        boolean ok = servicoAutonomia() != null && servicoAutonomia()
                                .digitarEmCampo(consulta, "Pesquisar no YouTube", "Pesquisar", "Search");
                        if (ok && servicoAutonomia() != null) servicoAutonomia().pressionarEnter();
                        aguardarPasso(g, 1800, () -> encerrarTarefa(g, ok
                                ? "Pesquisei “" + consulta + "” no YouTube para você."
                                : "Abri o YouTube, mas não consegui digitar a pesquisa.", ok));
                    }),
                    () -> encerrarTarefa(g, "Abri o YouTube, mas não achei a lupa de pesquisa.", false));
        });
        return "Deixa comigo: vou abrir o YouTube e pesquisar “" + consulta + "”.";
    }

    // ---- agente genérico: Gemini decide um passo por vez ----
    private boolean alvoSensivel(String alvo) {
        return AutonomyOrchestrator.needsConfirmation(alvo);
    }

    private String iniciarAgenteGenerico(String objetivo, String appAlvo) {
        if (!LudoAcessibilidadeService.ativo()) {
            abaSelecionada("Ferramentas");
            return "Para operar aplicativos sozinho, ligue minha autonomia em Ferramentas > "
                    + "“Ativar autonomia (Acessibilidade)” e peça de novo.";
        }
        if (chaveGemini().isEmpty())
            return "Para tarefas livres em aplicativos eu preciso do meu cérebro: cole a chave "
                    + "do Gemini no Perfil. Tarefas prontas, como mandar e-mail e pesquisar no "
                    + "YouTube, funcionam sem ele.";
        final int g = iniciarTarefa(objetivo);
        if (appAlvo != null && !appAlvo.trim().isEmpty()) {
            registrarPasso("Abrindo " + appAlvo + "…");
            String r = abrirAppPorNome(appAlvo, 0);
            if (!r.startsWith("Abrindo")) {
                encerrarTarefa(g, r, false);
                return r;
            }
            aguardarPasso(g, 3000, () -> passoAgente(g, objetivo, 1, AutonomyOrchestrator.MAX_STEPS));
        } else {
            aguardarPasso(g, 600, () -> passoAgente(g, objetivo, 1, AutonomyOrchestrator.MAX_STEPS));
        }
        return "Deixa comigo: vou fazer isso passo a passo e te conto o resultado. "
                + "Para parar, toque na notificação da tarefa ou em Parar tarefa nas Ferramentas.";
    }

    private void passoAgente(int g, String objetivo, int passo, int maxPassos) {
        if (!tarefaValida(g)) return;
        if (orquestrador.isStopRequested()) {
            trazerLudoFrente();
            encerrarTarefa(g, "Parei a tarefa, como você pediu.", false);
            return;
        }
        // Progresso: a tela mudou depois da acao anterior?
        LudoAcessibilidadeService servAntes = servicoAutonomia();
        if (passo > 1 && servAntes != null
                && orquestrador.observeAfterAction(servAntes.fingerprintTela())
                        != AutonomyOrchestrator.StopReason.NONE) {
            trazerLudoFrente();
            encerrarTarefa(g, "Parei: a tela não mudou depois das minhas ações, "
                    + "então não vou ficar repetindo o mesmo toque. Confira a tela "
                    + "e me diga como continuar.", false);
            return;
        }
        if (orquestrador.registerStep() != AutonomyOrchestrator.StopReason.NONE
                || passo > maxPassos) {
            trazerLudoFrente();
            encerrarTarefa(g, "Fiz " + AutonomyOrchestrator.MAX_STEPS
                    + " passos e parei para não ficar preso. "
                    + "Confira a tela e me diga como continuar.", false);
            return;
        }
        if (pararSeTelaSensivel(g)) return;
        LudoAcessibilidadeService s = servicoAutonomia();
        if (s == null) {
            encerrarTarefa(g, "Minha autonomia foi desligada no meio da tarefa. Parei por aqui.", false);
            return;
        }
        String tela = s.resumoTela();
        if (tela.length() > 3500) tela = tela.substring(0, 3500);
        registrarPasso("Passo " + passo + ": lendo a tela e decidindo…");
        final String prompt = "Objetivo do usuário: " + objetivo + "\n"
                + "Passo atual: " + passo + " de no máximo " + maxPassos + ".\n"
                + "Tela atual do celular:\n" + tela + "\n"
                + "Decida UMA próxima ação. Responda SOMENTE com JSON válido, sem markdown, "
                + "neste formato: {\"acao\":\"clicar|digitar|rolar|voltar|concluir|parar\","
                + "\"alvo\":\"texto ou descrição exata do elemento (para clicar/digitar)\","
                + "\"texto\":\"texto para digitar, se for o caso\","
                + "\"motivo\":\"frase curta em português explicando\"}. "
                + "Regras: nunca peça nem digite senhas, códigos ou dados de pagamento; "
                + "se a tela pedir isso, use acao parar. Não clique em enviar, pagar, comprar, "
                + "excluir ou confirmar sem necessidade absoluta — se for indispensável, ainda assim "
                + "indique a ação e o usuário confirmará. Se o objetivo já foi alcançado, use concluir. "
                + "Se estiver preso ou a tela não ajudar, use parar.";
        new Thread(() -> {
            String resposta = null;
            String erro = null;
            try { resposta = perguntarGeminiAgente(prompt); }
            catch (Exception e) { erro = mensagemErroRede(e); }
            final String respFinal = resposta;
            final String erroFinal = erro;
            ui.post(() -> {
                if (!tarefaValida(g)) return;
                if (respFinal == null) {
                    trazerLudoFrente();
                    encerrarTarefa(g, "Meu cérebro falhou no meio da tarefa (" + erroFinal
                            + "). Parei sem tocar em mais nada.", false);
                    return;
                }
                executarPassoAgente(g, objetivo, passo, maxPassos, respFinal);
            });
        }).start();
    }

    private void executarPassoAgente(int g, String objetivo, int passo, int maxPassos, String jsonBruto) {
        JSONObject decisao;
        try {
            int ini = jsonBruto.indexOf('{');
            int fim = jsonBruto.lastIndexOf('}');
            if (ini < 0 || fim <= ini) throw new Exception("sem json");
            decisao = new JSONObject(jsonBruto.substring(ini, fim + 1));
        } catch (Exception e) {
            trazerLudoFrente();
            encerrarTarefa(g, "Não entendi a decisão do meu cérebro e parei por segurança.", false);
            return;
        }
        String acao = decisao.optString("acao", "parar").trim().toLowerCase(Locale.ROOT);
        String alvo = decisao.optString("alvo", "").trim();
        String texto = decisao.optString("texto", "");
        String motivo = decisao.optString("motivo", "").trim();
        LudoAcessibilidadeService s = servicoAutonomia();
        if (s == null) {
            encerrarTarefa(g, "Minha autonomia foi desligada no meio da tarefa. Parei por aqui.", false);
            return;
        }
        if (pararSeTelaSensivel(g)) return;
        if (AutonomyOrchestrator.isSensitiveActionLabel(alvo)
                || AutonomyOrchestrator.isSensitiveFieldLabel(alvo)) {
            trazerLudoFrente();
            encerrarTarefa(g, "Parei na hora: não toco em senha, PIN, código, "
                    + "pagamento, cobrança ou autenticação. Isso quem faz é você.", false);
            return;
        }
        if (!acao.equals("concluir") && !acao.equals("parar")
                && orquestrador.checkBeforeAction(acao + ":" + alvo, s.fingerprintTela())
                        != AutonomyOrchestrator.StopReason.NONE) {
            trazerLudoFrente();
            encerrarTarefa(g, "Parei: eu ia repetir a mesma ação e a tela não mudou. "
                    + "Confira a tela e me diga como continuar.", false);
            return;
        }
        switch (acao) {
            case "concluir":
                trazerLudoFrente();
                encerrarTarefa(g, motivo.isEmpty() ? "Pronto! Tarefa concluída." : motivo, true);
                break;
            case "parar":
                trazerLudoFrente();
                encerrarTarefa(g, motivo.isEmpty()
                        ? "Parei a tarefa e não toquei em mais nada." : motivo, false);
                break;
            case "rolar":
                registrarPasso("Rolando a tela…");
                s.rolar(true);
                aguardarPasso(g, 1400, () -> passoAgente(g, objetivo, passo + 1, maxPassos));
                break;
            case "voltar":
                registrarPasso("Voltando…");
                s.voltar();
                aguardarPasso(g, 1400, () -> passoAgente(g, objetivo, passo + 1, maxPassos));
                break;
            case "digitar":
                if (texto.isEmpty() || alvoSensivel(alvo) || normalizar(texto).contains("senha")) {
                    trazerLudoFrente();
                    encerrarTarefa(g, "Parei: não digito senhas nem dados sensíveis.", false);
                    break;
                }
                registrarPasso("Digitando em “" + alvo + "”…");
                boolean digitou = s.digitarEmCampo(texto, alvo);
                if (digitou) s.pressionarEnter();
                aguardarPasso(g, 1600, () -> passoAgente(g, objetivo, passo + 1, maxPassos));
                break;
            case "clicar":
            default:
                if (alvo.isEmpty()) {
                    trazerLudoFrente();
                    encerrarTarefa(g, "Meu cérebro não indicou onde tocar; parei por segurança.", false);
                    break;
                }
                if (alvoSensivel(alvo)) {
                    registrarPasso("Ação sensível (“" + alvo + "”): pedindo sua confirmação…");
                    trazerLudoFrente();
                    confirmacaoPendente = true;
                    aguardarPasso(g, 900, () -> new AlertDialog.Builder(this)
                            .setOnDismissListener(d -> confirmacaoPendente = false)
                            .setTitle("Confirmar ação?")
                            .setMessage("Para continuar a tarefa, preciso tocar em “" + alvo + "”"
                                    + (motivo.isEmpty() ? "." : ".\n\nMotivo: " + motivo)
                                    + "\n\nPosso tocar?")
                            .setPositiveButton("Pode tocar", (d, w) -> {
                                registrarPasso("Você confirmou. Tocando em “" + alvo + "”…");
                                LudoAcessibilidadeService s2 = servicoAutonomia();
                                if (s2 != null) s2.clicarPorTexto(alvo);
                                aguardarPasso(g, 1800,
                                        () -> passoAgente(g, objetivo, passo + 1, maxPassos));
                            })
                            .setNegativeButton("Não", (d, w) -> encerrarTarefa(g,
                                    "Você não confirmou, então parei sem tocar em “" + alvo + "”.", false))
                            .setOnCancelListener(d -> encerrarTarefa(g,
                                    "Parei sem tocar em “" + alvo + "”.", false))
                            .show());
                    break;
                }
                registrarPasso("Tocando em “" + alvo + "”…");
                boolean clicou = s.clicarPorTexto(alvo);
                if (!clicou) registrarPasso("Não achei “" + alvo + "” na tela; vou reler e tentar outro caminho.");
                aguardarPasso(g, 1800, () -> passoAgente(g, objetivo, passo + 1, maxPassos));
                break;
        }
    }

    /** Gemini em modo agente: JSON puro, sem histórico nem personalidade falada. */
    private String perguntarGeminiAgente(String prompt) throws Exception {
        String chave = chaveGemini();
        if (chave.isEmpty()) throw new Exception("sem chave do Gemini no Perfil");
        JSONObject corpo = new JSONObject();
        JSONObject sistema = new JSONObject();
        sistema.put("parts", new JSONArray().put(new JSONObject().put("text",
                "Você é o cérebro agente do Ludo, assistente pessoal da OPPA. "
                        + "Você opera aplicativos Android passo a passo a partir do resumo da tela. "
                        + "Responda somente JSON válido no formato pedido, sem markdown. "
                        + "Segurança primeiro: nada de senhas, códigos, pagamentos ou exclusões.")));
        corpo.put("systemInstruction", sistema);
        corpo.put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", prompt)))));
        corpo.put("generationConfig", new JSONObject()
                .put("temperature", 0.1).put("maxOutputTokens", 300));
        HttpURLConnection conn = (HttpURLConnection) new URL(
                "https://generativelanguage.googleapis.com/v1beta/models/"
                        + "gemini-3.5-flash-lite:generateContent").openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(60000);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setRequestProperty("x-goog-api-key", chave);
        conn.setDoOutput(true);
        try (OutputStream out = conn.getOutputStream()) {
            out.write(corpo.toString().getBytes(StandardCharsets.UTF_8));
        }
        int codigo = conn.getResponseCode();
        if (codigo < 200 || codigo >= 300) {
            try { lerTudo(conn.getErrorStream()); } catch (Exception ignored) { }
            throw new Exception("Gemini respondeu HTTP " + codigo);
        }
        JSONObject json = new JSONObject(lerTudo(conn.getInputStream()));
        JSONArray candidatos = json.optJSONArray("candidates");
        StringBuilder texto = new StringBuilder();
        if (candidatos != null && candidatos.length() > 0
                && candidatos.optJSONObject(0) != null) {
            JSONObject conteudo = candidatos.optJSONObject(0).optJSONObject("content");
            JSONArray partes = conteudo == null ? null : conteudo.optJSONArray("parts");
            if (partes != null)
                for (int i = 0; i < partes.length(); i++) {
                    JSONObject parte = partes.optJSONObject(i);
                    if (parte != null) texto.append(parte.optString("text", ""));
                }
        }
        return texto.toString().trim();
    }

    // ---------------------------------------------------------------- memória
    private String nomePreferido() {
        String n = prefs.getString("nome_preferido", "");
        return n == null ? "" : n.trim();
    }

    private String detectarNome(String mensagem) {
        Matcher m = Pattern.compile(
                "(?i)(?:pode\\s+)?me\\s+cham(?:a|e|ar)\\s+de\\s+(.+)$|meu\\s+nome\\s+(?:é|eh)\\s+(.+)$")
                .matcher(mensagem.trim());
        if (!m.find()) return null;
        String nome = (m.group(1) != null ? m.group(1) : m.group(2));
        if (nome == null) return null;
        nome = nome.trim().replaceAll("[.!?,]+$", "").trim();
        if (nome.isEmpty() || nome.length() > 60 || nome.split("\\s+").length > 4) return null;
        return Character.toUpperCase(nome.charAt(0)) + nome.substring(1);
    }

    // ---------------------------------------------------------------- backend
    private String backendUrl() {
        String u = prefs.getString("backend_url", "");
        return u == null ? "" : u.trim().replaceAll("/+$", "");
    }

    /** Respostas locais/offline: o Ludo nunca fica mudo sem backend. */
    private String comandoLocal(String mensagem, String nomeDetectado) {
        String n = " " + normalizar(mensagem).replaceAll("[^a-z0-9 ]", " ").replaceAll(" +", " ") + " ";
        String nome = nomePreferido();
        String vocativo = nome.isEmpty() ? "" : ", " + nome;
        if (nomeDetectado != null) {
            return "Combinado" + vocativo + "! Vou te chamar de " + nomeDetectado + ".";
        }
        if (n.contains(" que horas ") || n.contains(" horas sao ") || n.contains(" hora e ")) {
            String hora = new SimpleDateFormat("HH:mm", new Locale("pt", "BR")).format(new Date());
            return "Agora são " + hora.replace(":", " e ") + vocativo + ".";
        }
        if (n.contains(" que dia ") || n.contains(" dia e hoje ") || n.contains(" data de hoje ")) {
            String dia = new SimpleDateFormat("EEEE, d 'de' MMMM 'de' yyyy", new Locale("pt", "BR"))
                    .format(Calendar.getInstance().getTime());
            return "Hoje é " + dia + vocativo + ".";
        }
        if (n.contains(" o que voce faz ") || n.contains(" ajuda ") || n.contains(" me ajuda ")
                || n.contains(" seus comandos ")) {
            return "Eu converso por voz, abro aplicativos, pesquiso na web e, com a autonomia "
                    + "ligada nas Ferramentas, opero os aplicativos por você: mando e-mail pelo Gmail, "
                    + "pesquiso dentro do YouTube e faço tarefas passo a passo, sempre confirmando "
                    + "antes do sensível. É só dizer Ludo e falar comigo!";
        }
        if (n.contains(" quem e voce ") || n.contains(" seu nome ")) {
            return "Eu sou o Ludo, seu assistente pessoal, desenvolvido pela OPPA.";
        }
        if (n.contains(" como voce esta ") || n.contains(" tudo bem ")) {
            return "Estou ótimo" + vocativo + "! Pronto para ajudar. E você?";
        }
        if (n.contains(" obrigado ") || n.contains(" obrigada ") || n.contains(" valeu ")) {
            return "Por nada" + vocativo + "! Estou aqui para isso.";
        }
        if (n.contains(" tchau ") || n.contains(" ate logo ") || n.contains(" boa noite ")) {
            return "Até logo" + vocativo + "! Quando precisar, é só dizer Ludo.";
        }
        if (n.trim().equals("oi") || n.trim().equals("ola") || n.contains(" bom dia ")
                || n.contains(" boa tarde ")) {
            return "Olá" + vocativo + "! Que bom te ver! O que vamos fazer?";
        }
        return null;
    }

    private void processarMensagem(String mensagem) {
        if (contemAtivacao(mensagem)) {
            String resto = comandoAposAtivacao(mensagem);
            if (resto.length() < 3) {
                registrarConversa("\nVocê: " + mensagem);
                String nome = nomePreferido();
                String resp = nome.isEmpty() ? "Estou aqui! O que vamos fazer?"
                        : "Estou aqui, " + nome + "! O que vamos fazer?";
                registrarConversa("\nLudo: " + resp);
                aguardandoComando = true;
                modoConversaAteMs = System.currentTimeMillis() + 90000;
                ultimaAtivacaoMs = System.currentTimeMillis();
                abrirSistemaAposFala = true;
                definirEstado(Estado.HAPPY);
                responderFalando(resp);
                return;
            }
            mensagem = resto;
        }
        registrarConversa("\nVocê: " + mensagem);
        logEvento("mensagem: " + mensagem);
        if (maquinaVoz != null
                && maquinaVoz.getState() != VoiceStateMachine.State.PROCESSING) {
            maquinaVoz.onProcessingStarted("roteando mensagem");
        }
        // IntentRouter decide ANTES do cerebro: acao nunca vira conversa
        // simulada; fluxo pendente tem prioridade; explicacao vai ao Gemini.
        IntentRouter.PendingFlow pendente = etapaColetaEmail > 0
                ? IntentRouter.PendingFlow.EMAIL_COLLECTION
                : confirmacaoPendente ? IntentRouter.PendingFlow.CONFIRMATION
                : IntentRouter.PendingFlow.NONE;
        IntentRouter.Decision decisao = roteador.route(mensagem,
                new IntentRouter.Context(pendente, tarefaAtiva));
        ultimaDecisaoRoteador = decisao.toString();
        logEvento("roteador: " + decisao);
        switch (decisao.type) {
            case STOP_TASK: {
                boolean tinhaFluxo = etapaColetaEmail > 0;
                etapaColetaEmail = 0;
                emailPendentePara = ""; emailPendenteAssunto = null;
                emailPendenteCorpo = null; emailPendenteNome = "";
                orquestrador.requestStop();
                pararTarefa("você pediu para parar");
                String resp = tinhaFluxo
                        ? "Tudo bem, cancelei. Nada foi enviado."
                        : "Parei. Nada mais será tocado.";
                registrarConversa("\nLudo: " + resp);
                definirEstado(Estado.IDLE);
                responderFalando(resp);
                return;
            }
            case PENDING_FLOW: {
                String respostaColeta = etapaColetaEmail > 0
                        ? continuarColetaEmail(mensagem)
                        : "Estou aguardando sua confirmação na tela.";
                registrarConversa("\nLudo: " + respostaColeta);
                definirEstado(Estado.EXECUTING);
                responderFalando(respostaColeta);
                return;
            }
            case GESTURE: {
                String[] gesto = gestoDireto(mensagem);
                String anim = gesto != null ? gesto[0] : decisao.detail;
                String fala = gesto != null ? gesto[1] : "Olha eu aqui!";
                tocarAnimacao3d(anim);
                registrarConversa("\nLudo: " + fala);
                definirEstado(Estado.HAPPY);
                responderFalando(fala);
                return;
            }
            case LOCAL_COMMAND: {
                String nomeDetectado = detectarNome(mensagem);
                if (nomeDetectado != null) {
                    prefs.edit().putString("nome_preferido", nomeDetectado).apply();
                    if (campoNome != null) campoNome.setText(nomeDetectado);
                }
                String local = comandoLocal(mensagem, nomeDetectado);
                if (local != null) {
                    if (ehSaudacao(mensagem)) tocarAnimacao3d("Bow");
                    registrarConversa("\nLudo: " + local);
                    definirEstado(Estado.HAPPY);
                    responderFalando(local);
                    return;
                }
                break; // cai para o cerebro abaixo
            }
            case WALLET:
            case EMAIL_FLOW:
            case OPEN_APP:
            case WEB_SEARCH:
            case OPEN_URL:
            case AUTONOMY_TASK: {
                String acao = executarAcaoAutonomia(mensagem);
                if (acao != null) {
                    registrarConversa("\nLudo: " + acao);
                    definirEstado(Estado.EXECUTING);
                    responderFalando(acao);
                    return;
                }
                break; // executor nao reconheceu: cerebro abaixo
            }
            default:
                break; // FREE_CHAT
        }
        String nomeDetectado = detectarNome(mensagem);
        if (nomeDetectado != null) {
            prefs.edit().putString("nome_preferido", nomeDetectado).apply();
            if (campoNome != null) campoNome.setText(nomeDetectado);
        }
        definirEstado(Estado.THINKING);
        bolha.setText("Hmm... deixa eu pensar...");

        // Cérebro principal: Gemini direto no aparelho (sem computador ligado).
        if (!chaveGemini().isEmpty()) {
            final String pergunta = mensagem;
            final int geracaoProc = ++processamentoGeracao;
            registrarSubsistema("Gemini", "pensando", null);
            new Thread(() -> {
                String resposta = null;
                String erro = null;
                try {
                    resposta = perguntarGemini(pergunta, true);
                    if (resposta == null || resposta.trim().isEmpty()) erro = "resposta vazia";
                } catch (Exception e) {
                    erro = e.getMessage();
                }
                final String respFinal = resposta;
                final String erroFinal = erro;
                ui.post(() -> {
                    if (geracaoProc != processamentoGeracao) return; // timeout ja avisou
                    if (respFinal != null && !respFinal.trim().isEmpty()) {
                        estadoCerebro = "online";
                        registrarSubsistema("Gemini", "online", "nenhum");
                        registrarConversa("\nLudo: " + respFinal.trim());
                        definirEstado(Estado.EXECUTING);
                        responderFalando(respFinal.trim());
                    } else {
                        estadoCerebro = "erro: " + erroFinal;
                        registrarSubsistema("Gemini", "erro", erroFinal);
                        logEvento("cerebro gemini erro: " + erroFinal);
                        mostrarOuvido("Cérebro: " + erroFinal);
                        responderLocal(pergunta, null,
                                "Não consegui usar meu cérebro agora: " + erroFinal
                                        + ". Confira a chave e a internet no Perfil.");
                    }
                    atualizarDiagnostico();
                });
            }).start();
            return;
        }
        String base = backendUrl();
        if (base.isEmpty()) {
            responderLocal(mensagem, nomeDetectado,
                    "Ainda estou sem meu cérebro: cole sua chave do Gemini no Perfil, em Chave do Gemini, toque em Salvar e eu passo a responder qualquer pergunta. Horas, dia e ajuda eu já faço offline.");
            return;
        }
        final String mensagemFinal = mensagem;
        final int geracaoProc = ++processamentoGeracao;
        new Thread(() -> {
            String resposta = null;
            String erro = null;
            try {
                JSONObject corpo = new JSONObject();
                corpo.put("message", mensagemFinal);
                if (conversaId > 0) corpo.put("conversation_id", conversaId);
                JSONObject json = postJson(base + "/api/v1/chat", corpo);
                resposta = json.optString("reply", "");
                int cid = json.optInt("conversation_id", -1);
                if (cid > 0) {
                    conversaId = cid;
                    prefs.edit().putInt("conversation_id", cid).apply();
                }
                String nomeServidor = json.optString("preferred_name", "");
                if (!nomeServidor.isEmpty()) {
                    prefs.edit().putString("nome_preferido", nomeServidor).apply();
                }
                if (resposta.isEmpty()) erro = "O backend respondeu sem texto.";
            } catch (Exception e) {
                erro = mensagemErroRede(e);
            }
            final String respFinal = resposta;
            final String erroFinal = erro;
            ui.post(() -> {
                if (geracaoProc != processamentoGeracao) return;
                if (respFinal != null && !respFinal.isEmpty()) {
                    registrarConversa("\nLudo: " + respFinal);
                    definirEstado(Estado.EXECUTING);
                    responderFalando(respFinal);
                } else {
                    mostrarOuvido("Backend: " + erroFinal);
                    responderLocal(mensagemFinal, nomeDetectado,
                            "Não consegui falar com meu cérebro agora. Confira a conexão no Perfil.");
                }
            });
        }).start();
    }

    private void responderLocal(String mensagem, String nomeDetectado, String aviso) {
        String resposta = comandoLocal(mensagem, nomeDetectado);
        if (resposta == null) resposta = aviso;
        registrarConversa("\nLudo: " + resposta);
        definirEstado(Estado.ERROR);
        responderFalando(resposta);
    }

    private String mensagemErroRede(Exception e) {
        String m = e.getMessage();
        if (m == null || m.isEmpty()) m = e.getClass().getSimpleName();
        if (m.contains("timed out") || m.contains("timeout")) return "tempo esgotado";
        if (m.contains("Failed to connect") || m.contains("ECONNREFUSED")) return "conexão recusada";
        if (m.contains("Unable to resolve host")) return "endereço não encontrado";
        return m.length() > 80 ? m.substring(0, 80) : m;
    }

    private JSONObject postJson(String url, JSONObject corpo) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(60000);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setDoOutput(true);
        try (OutputStream out = conn.getOutputStream()) {
            out.write(corpo.toString().getBytes(StandardCharsets.UTF_8));
        }
        int codigo = conn.getResponseCode();
        InputStream in = codigo >= 200 && codigo < 300 ? conn.getInputStream() : conn.getErrorStream();
        String texto = lerTudo(in);
        if (codigo < 200 || codigo >= 300) {
            throw new Exception("HTTP " + codigo + (codigo == 502 ? " — IA indisponível no backend" : ""));
        }
        return new JSONObject(texto);
    }

    private String lerTudo(InputStream in) throws Exception {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String linha;
            while ((linha = r.readLine()) != null) sb.append(linha);
        }
        return sb.toString();
    }


    // ------------------------------------------------- cérebro Gemini direto
    private String chaveGemini() {
        String k = prefs.getString("gemini_api_key", "");
        return k == null ? "" : k.trim();
    }

    private String personalidadeLudo() {
        String nome = nomePreferido();
        return "Você é o Ludo, assistente pessoal desenvolvido pela OPPA, falando em português brasileiro. "
                + "Seja direto, prático e construtor: tire ideias do papel, pense por primeiros princípios, "
                + "resolva sem burocracia e sem enrolação. Respostas curtas e claras, boas para ouvir em voz alta "
                + "(sem markdown, sem listas longas, sem emojis em excesso). "
                + (nome.isEmpty() ? "Trate a pessoa com respeito. "
                        : "Chame a pessoa de " + nome + ". ")
                + "Nunca peça senhas, chaves ou dados sensíveis. Ações sensíveis só com autorização da pessoa. "
                + "REGRA DE AÇÃO: nunca simule uma ação e nunca diga que fez algo que não fez. "
                + "Mandar e-mail, enviar mensagem, operar aplicativos e pesquisar são executados pelo "
                + "sistema do Ludo (autonomia), não por você; esses pedidos são interceptados antes de "
                + "chegar aqui. Se mesmo assim o pedido for uma ação, responda curto que o Ludo vai "
                + "executar ou que precisa de confirmação, sem inventar resultado, sem pedir desculpas "
                + "por não ter acesso a servidor e sem oferecer ditar texto para copiar e colar. "
                + "Se não souber, diga que não sabe e sugira o próximo passo.";
    }

    /** Chama o Gemini direto do aparelho. A chave vai só no header, nunca em log. */
    private String perguntarGemini(String pergunta, boolean usarHistorico) throws Exception {
        String chave = chaveGemini();
        if (chave.isEmpty()) throw new Exception("sem chave do Gemini no Perfil");
        JSONObject corpo = new JSONObject();
        JSONObject sistema = new JSONObject();
        sistema.put("parts", new JSONArray().put(new JSONObject().put("text", personalidadeLudo())));
        corpo.put("systemInstruction", sistema);
        JSONArray contents = new JSONArray();
        if (usarHistorico) {
            synchronized (historicoCerebro) {
                for (String[] turno : historicoCerebro) {
                    contents.put(new JSONObject().put("role", turno[0])
                            .put("parts", new JSONArray().put(new JSONObject().put("text", turno[1]))));
                }
            }
        }
        contents.put(new JSONObject().put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", pergunta))));
        corpo.put("contents", contents);
        corpo.put("generationConfig", new JSONObject()
                .put("temperature", 0.7).put("maxOutputTokens", 512));

        HttpURLConnection conn = (HttpURLConnection) new URL(
                "https://generativelanguage.googleapis.com/v1beta/models/"
                        + "gemini-3.5-flash-lite:generateContent").openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(60000);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setRequestProperty("x-goog-api-key", chave);
        conn.setDoOutput(true);
        try (OutputStream out = conn.getOutputStream()) {
            out.write(corpo.toString().getBytes(StandardCharsets.UTF_8));
        }
        int codigo = conn.getResponseCode();
        if (codigo < 200 || codigo >= 300) {
            // Não ler nem registrar o corpo do erro: mensagem simples por código.
            try { lerTudo(conn.getErrorStream()); } catch (Exception ignored) { }
            if (codigo == 400) throw new Exception("pedido recusado (confira a chave no Perfil)");
            if (codigo == 401 || codigo == 403) throw new Exception("chave sem permissão para o Gemini");
            if (codigo == 404) throw new Exception("modelo indisponível para esta chave");
            if (codigo == 429) throw new Exception("limite de uso atingido, tente daqui a pouco");
            throw new Exception("Gemini respondeu HTTP " + codigo);
        }
        JSONObject json = new JSONObject(lerTudo(conn.getInputStream()));
        JSONArray candidatos = json.optJSONArray("candidates");
        StringBuilder texto = new StringBuilder();
        if (candidatos != null && candidatos.length() > 0) {
            JSONObject conteudo = candidatos.optJSONObject(0) == null ? null
                    : candidatos.optJSONObject(0).optJSONObject("content");
            JSONArray partes = conteudo == null ? null : conteudo.optJSONArray("parts");
            if (partes != null) {
                for (int i = 0; i < partes.length(); i++) {
                    JSONObject parte = partes.optJSONObject(i);
                    if (parte != null) texto.append(parte.optString("text", ""));
                }
            }
        }
        String resposta = texto.toString().replace("**", "").replace("`", "").trim();
        if (usarHistorico && !resposta.isEmpty()) {
            synchronized (historicoCerebro) {
                historicoCerebro.add(new String[]{"user", pergunta});
                historicoCerebro.add(new String[]{"model", resposta});
                while (historicoCerebro.size() > 12) historicoCerebro.remove(0);
            }
        }
        return resposta;
    }

    private void testarCerebro() {
        // Salva o que estiver no campo antes de testar, sem registrar a chave.
        if (campoGemini != null) {
            prefs.edit().putString("gemini_api_key",
                    campoGemini.getText().toString().trim()).apply();
        }
        if (chaveGemini().isEmpty()) {
            estadoCerebro = "sem chave";
            bolha.setText("Cole sua chave do Gemini aqui no Perfil, toque em Salvar e depois em Testar cérebro.");
            definirEstado(Estado.CURIOUS);
            atualizarDiagnostico();
            return;
        }
        bolha.setText("Testando meu cérebro...");
        definirEstado(Estado.THINKING);
        new Thread(() -> {
            String resultado;
            boolean ok = false;
            try {
                String r = perguntarGemini("Responda só com: Cérebro online.", false);
                ok = r != null && !r.trim().isEmpty();
                resultado = ok ? "Cérebro online! Já pode me perguntar qualquer coisa por voz ou texto."
                        : "O cérebro respondeu vazio. Tente de novo.";
            } catch (Exception e) {
                resultado = "Não conectei no cérebro: " + mensagemErroRede(e)
                        + ". Confira a chave e a internet.";
            }
            final String rFinal = resultado;
            final boolean sucesso = ok;
            ui.post(() -> {
                estadoCerebro = sucesso ? "online (testado)" : "erro no teste";
                logEvento("teste cerebro: " + (sucesso ? "online" : "erro"));
                bolha.setText(rFinal);
                definirEstado(sucesso ? Estado.SUCCESS : Estado.ERROR);
                atualizarDiagnostico();
            });
        }).start();
    }

    private void testarBackend() {
        String base = campoBackend.getText().toString().trim().replaceAll("/+$", "");
        if (base.isEmpty()) {
            bolha.setText("Coloque o endereço do backend primeiro, ex.: http://192.168.0.10:8000");
            definirEstado(Estado.CURIOUS);
            return;
        }
        prefs.edit().putString("backend_url", base).apply();
        bolha.setText("Testando conexão...");
        definirEstado(Estado.THINKING);
        new Thread(() -> {
            String resultado;
            boolean ok = false;
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(base + "/health").openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(15000);
                int codigo = conn.getResponseCode();
                String texto = lerTudo(codigo == 200 ? conn.getInputStream() : conn.getErrorStream());
                if (codigo == 200) {
                    JSONObject json = new JSONObject(texto);
                    ok = true;
                    resultado = "Conectado! Cérebro online (" + json.optString("ai_mode", "ok") + ").";
                } else {
                    resultado = "O backend respondeu HTTP " + codigo + ".";
                }
            } catch (Exception e) {
                resultado = "Não conectei: " + mensagemErroRede(e)
                        + ". O backend está rodando no computador, na mesma rede Wi-Fi?";
            }
            final String r = resultado;
            final boolean sucesso = ok;
            ui.post(() -> {
                bolha.setText(r);
                definirEstado(sucesso ? Estado.SUCCESS : Estado.ERROR);
            });
        }).start();
    }

    // ------------------------------------------------------- desenho (Canvas)
    private Paint pincel(int cor, float largura) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(cor);
        p.setStyle(largura > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
        if (largura > 0) {
            p.setStrokeWidth(dp(1) * largura);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        return p;
    }

    private class FundoDrawable extends android.graphics.drawable.Drawable {
        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0, 0, 0, b.height(),
                    new int[]{Color.rgb(2, 5, 18), Color.rgb(5, 18, 54),
                            Color.rgb(3, 10, 34), Color.rgb(1, 3, 12)},
                    new float[]{0f, 0.42f, 0.75f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(b, p);
            p.setShader(new RadialGradient(b.width() * 0.5f, b.height() * 0.40f,
                    b.width() * 0.72f, Color.argb(95, 0, 130, 255),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP));
            c.drawRect(b, p);
            p.setShader(null);
            // Estrelas discretas, posições fixas
            Paint estrela = pincel(Color.argb(150, 170, 225, 255), 0);
            for (int i = 0; i < 46; i++) {
                float x = ((i * 173) % 100) / 100f * b.width();
                float y = ((i * 271) % 100) / 100f * b.height();
                estrela.setAlpha(45 + (i * 37) % 110);
                c.drawCircle(x, y, dp(1) * (0.7f + (i % 3) * 0.35f), estrela);
            }
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
    }

    private class BalaoDrawable extends android.graphics.drawable.Drawable {
        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            float r = dp(20);
            Path caminho = new Path();
            caminho.moveTo(b.left + r, b.top);
            caminho.lineTo(b.right - r, b.top);
            caminho.quadTo(b.right, b.top, b.right, b.top + r);
            caminho.lineTo(b.right, b.bottom - dp(12) - r);
            caminho.quadTo(b.right, b.bottom - dp(12), b.right - r, b.bottom - dp(12));
            caminho.lineTo(b.left + dp(58), b.bottom - dp(12));
            caminho.lineTo(b.left + dp(34), b.bottom);
            caminho.lineTo(b.left + dp(30), b.bottom - dp(12));
            caminho.lineTo(b.left + r, b.bottom - dp(12));
            caminho.quadTo(b.left, b.bottom - dp(12), b.left, b.bottom - dp(12) - r);
            caminho.lineTo(b.left, b.top + r);
            caminho.quadTo(b.left, b.top, b.left + r, b.top);
            caminho.close();
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                    Color.argb(225, 8, 34, 84), Color.argb(225, 5, 18, 52),
                    Shader.TileMode.CLAMP));
            c.drawPath(caminho, p);
            Paint borda = pincel(COR_NEON, 1.4f);
            borda.setShadowLayer(dp(6), 0, 0, Color.argb(160, 0, 180, 255));
            c.drawPath(caminho, borda);
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private class IconeView extends View {
        private final String tipo;
        private int cor;
        IconeView(android.content.Context ctx, String tipo, int cor) {
            super(ctx); this.tipo = tipo; this.cor = cor;
        }
        void setCor(int nova) { cor = nova; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f, u = Math.min(w, h) / 24f;
            Paint linha = pincel(cor, 1.7f);
            Paint cheio = pincel(cor, 0);
            switch (tipo) {
                case "planeta": {
                    Paint esfera = new Paint(Paint.ANTI_ALIAS_FLAG);
                    esfera.setShader(new RadialGradient(cx - 3 * u, cy - 4 * u, 11 * u,
                            Color.rgb(120, 230, 255), Color.rgb(0, 90, 200), Shader.TileMode.CLAMP));
                    c.drawCircle(cx, cy, 7.5f * u, esfera);
                    c.save(); c.rotate(-18, cx, cy);
                    Paint anel = pincel(Color.rgb(90, 210, 255), 1.5f);
                    c.drawOval(new RectF(cx - 12 * u, cy - 3.6f * u, cx + 12 * u, cy + 3.6f * u), anel);
                    c.restore();
                    break;
                }
                case "engrenagem": {
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4;
                        c.drawLine(cx + (float) Math.cos(a) * 6.4f * u, cy + (float) Math.sin(a) * 6.4f * u,
                                cx + (float) Math.cos(a) * 9.6f * u, cy + (float) Math.sin(a) * 9.6f * u,
                                pincel(cor, 2.6f));
                    }
                    c.drawCircle(cx, cy, 6.2f * u, linha);
                    c.drawCircle(cx, cy, 2.6f * u, linha);
                    break;
                }
                case "globo":
                    c.drawCircle(cx, cy, 9 * u, linha);
                    c.drawOval(new RectF(cx - 4.2f * u, cy - 9 * u, cx + 4.2f * u, cy + 9 * u), linha);
                    c.drawLine(cx - 9 * u, cy, cx + 9 * u, cy, linha);
                    c.drawLine(cx - 7.8f * u, cy - 5 * u, cx + 7.8f * u, cy - 5 * u, linha);
                    c.drawLine(cx - 7.8f * u, cy + 5 * u, cx + 7.8f * u, cy + 5 * u, linha);
                    break;
                case "grade":
                    for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++)
                        c.drawRoundRect(new RectF(cx - 9 * u + i * 10 * u, cy - 9 * u + j * 10 * u,
                                cx - 1 * u + i * 10 * u, cy - 1 * u + j * 10 * u), 2 * u, 2 * u, linha);
                    break;
                case "pasta": {
                    Path p = new Path();
                    p.moveTo(cx - 10 * u, cy - 6 * u); p.lineTo(cx - 3 * u, cy - 6 * u);
                    p.lineTo(cx - 1 * u, cy - 3.4f * u); p.lineTo(cx + 10 * u, cy - 3.4f * u);
                    p.lineTo(cx + 10 * u, cy + 7 * u); p.lineTo(cx - 10 * u, cy + 7 * u); p.close();
                    c.drawPath(p, linha);
                    break;
                }
                case "casa": {
                    Path p = new Path();
                    p.moveTo(cx - 9 * u, cy - 1 * u); p.lineTo(cx, cy - 10 * u);
                    p.lineTo(cx + 9 * u, cy - 1 * u);
                    c.drawPath(p, linha);
                    c.drawRect(cx - 6.5f * u, cy - 2 * u, cx + 6.5f * u, cy + 9 * u, linha);
                    c.drawRect(cx - 2.2f * u, cy + 2.5f * u, cx + 2.2f * u, cy + 9 * u, linha);
                    break;
                }
                case "chat":
                    c.drawRoundRect(new RectF(cx - 10 * u, cy - 8 * u, cx + 10 * u, cy + 5 * u),
                            4 * u, 4 * u, linha);
                    Path cauda = new Path();
                    cauda.moveTo(cx - 4 * u, cy + 5 * u); cauda.lineTo(cx - 6 * u, cy + 10 * u);
                    cauda.lineTo(cx + 1 * u, cy + 5 * u);
                    c.drawPath(cauda, linha);
                    for (int i = -1; i <= 1; i++) c.drawCircle(cx + i * 4.4f * u, cy - 1.5f * u, 1.15f * u, cheio);
                    break;
                case "ferramentas":
                    for (int i = 0; i < 3; i++) {
                        float y = cy + (i - 1) * 6 * u;
                        c.drawLine(cx - 9 * u, y, cx + 9 * u, y, linha);
                        float x = cx + (i == 1 ? 4 : -4) * u;
                        c.drawCircle(x, y, 2.5f * u, pincel(Color.rgb(4, 14, 38), 0));
                        c.drawCircle(x, y, 2.5f * u, linha);
                    }
                    break;
                case "foguete": {
                    Path p = new Path();
                    p.moveTo(cx, cy - 11 * u);
                    p.quadTo(cx + 6 * u, cy - 4 * u, cx + 5 * u, cy + 4 * u);
                    p.lineTo(cx - 5 * u, cy + 4 * u);
                    p.quadTo(cx - 6 * u, cy - 4 * u, cx, cy - 11 * u);
                    c.drawPath(p, linha);
                    c.drawCircle(cx, cy - 3 * u, 2.4f * u, linha);
                    Path chama = new Path();
                    chama.moveTo(cx - 3 * u, cy + 6 * u); chama.lineTo(cx, cy + 11 * u);
                    chama.lineTo(cx + 3 * u, cy + 6 * u);
                    c.drawPath(chama, linha);
                    break;
                }
                case "usuario":
                    c.drawCircle(cx, cy - 4.5f * u, 4.6f * u, linha);
                    Path ombros = new Path();
                    ombros.moveTo(cx - 9 * u, cy + 10 * u);
                    ombros.quadTo(cx, cy + 1 * u, cx + 9 * u, cy + 10 * u);
                    c.drawPath(ombros, linha);
                    break;
                default:
                    c.drawCircle(cx, cy, 8 * u, linha);
            }
        }
    }

    private class MicView extends View {
        private double tempo;
        MicView(android.content.Context ctx) { super(ctx); }
        void setTempo(double t) { tempo = t; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float raio = Math.min(cx, cy) - dp(4);
            boolean ativo = estado == Estado.LISTENING || estado == Estado.SPEAKING;
            float pulso = ativo ? 1f + (float) Math.sin(tempo * 7) * 0.05f
                    : 1f + (float) Math.sin(tempo * 2.2) * 0.02f;
            Paint brilho = new Paint(Paint.ANTI_ALIAS_FLAG);
            brilho.setShader(new RadialGradient(cx, cy, raio * 1.25f,
                    Color.argb(130, 0, 170, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, raio * 1.25f, brilho);
            Paint disco = new Paint(Paint.ANTI_ALIAS_FLAG);
            disco.setShader(new RadialGradient(cx - raio * 0.3f, cy - raio * 0.35f, raio * 1.5f,
                    Color.rgb(0, 140, 235), Color.rgb(0, 45, 120), Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, raio * pulso, disco);
            c.drawCircle(cx, cy, raio * pulso, pincel(COR_NEON, 1.8f));
            c.drawCircle(cx, cy, raio * 0.82f * pulso, pincel(Color.argb(120, 140, 230, 255), 1f));
            // Microfone desenhado
            float u = raio / 24f;
            Paint mic = pincel(Color.WHITE, 0);
            c.drawRoundRect(new RectF(cx - 4.6f * u, cy - 13 * u, cx + 4.6f * u, cy + 3 * u),
                    4.6f * u, 4.6f * u, mic);
            Paint arco = pincel(Color.WHITE, 2.2f);
            c.drawArc(new RectF(cx - 9 * u, cy - 8 * u, cx + 9 * u, cy + 9 * u), 15, 150, false, arco);
            c.drawLine(cx, cy + 9 * u, cx, cy + 14.5f * u, arco);
            c.drawLine(cx - 6 * u, cy + 14.5f * u, cx + 6 * u, cy + 14.5f * u, arco);
        }
    }

    private class OndaView extends View {
        private double tempo;
        private boolean ativa;
        OndaView(android.content.Context ctx) { super(ctx); }
        void atualizar(double t, boolean ativa) { tempo = t; this.ativa = ativa; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            int barras = 23;
            float passo = getWidth() / (float) barras;
            float cy = getHeight() / 2f;
            for (int i = 0; i < barras; i++) {
                double fase = Math.abs(Math.sin(tempo * (ativa ? 9 : 2.4) + i * 0.65));
                float altura = dp(3) + (float) fase * (ativa ? dp(10) : dpf(4.5f));
                float x = passo * i + passo / 2f;
                Paint p = pincel(Color.argb(ativa ? 255 : 150, 0, 205, 255), 2.1f);
                c.drawLine(x, cy - altura, x, cy + altura, p);
            }
        }
    }

    private class PalcoView extends View {
        private Bitmap personagem;
        private double tempo;
        private boolean mostrarPersonagem = true;
        void setMostrarPersonagem(boolean mostrar) { mostrarPersonagem = mostrar; invalidate(); }
        PalcoView(android.content.Context ctx) {
            super(ctx);
            try {
                personagem = BitmapFactory.decodeResource(getResources(), R.drawable.ludo_personagem);
            } catch (Throwable ignored) { personagem = null; }
        }
        void setTempo(double t) { tempo = t; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth(), h = getHeight();
            float cx = w / 2f;
            float baseY = h - dp(34);

            // Brilho radial atrás do personagem
            Paint brilho = new Paint(Paint.ANTI_ALIAS_FLAG);
            brilho.setShader(new RadialGradient(cx, h * 0.46f, w * 0.52f,
                    Color.argb(120, 0, 140, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            c.drawCircle(cx, h * 0.46f, w * 0.52f, brilho);

            // Anéis holográficos ao fundo
            for (int i = 0; i < 3; i++) {
                float r = w * (0.30f + i * 0.085f) + (float) Math.sin(tempo * 1.6 + i) * dp(2);
                Paint anel = pincel(Color.argb(70 - i * 16, 0, 200, 255), 1.1f);
                c.drawCircle(cx, h * 0.47f, r, anel);
            }

            if (personagem != null && mostrarPersonagem) {
                float altPers = h - dp(58);
                float largPers = altPers * personagem.getWidth() / (float) personagem.getHeight();
                float flutua = (float) Math.sin(tempo * 2.0) * dp(5);
                float escala = 1f + (float) Math.sin(tempo * 2.0) * 0.012f;
                if (estado == Estado.LISTENING) escala = 1.025f + (float) Math.sin(tempo * 8) * 0.012f;
                if (estado == Estado.SPEAKING) escala = 1.015f + (float) Math.abs(Math.sin(tempo * 10)) * 0.02f;
                float pw = largPers * escala, ph = altPers * escala;
                RectF destino = new RectF(cx - pw / 2f, baseY - ph + flutua,
                        cx + pw / 2f, baseY + flutua);

                // Reflexo suave no pedestal
                c.save();
                c.clipRect(0, baseY, w, h);
                Paint reflexo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                reflexo.setAlpha(42);
                RectF refl = new RectF(destino.left, baseY + dp(4),
                        destino.right, baseY + dp(4) + ph * 0.22f);
                c.save();
                c.scale(1f, -1f, cx, baseY + dp(4) + ph * 0.11f);
                c.drawBitmap(personagem, null, refl, reflexo);
                c.restore();
                c.restore();

                c.save();
                if (estado == Estado.CURIOUS)
                    c.rotate((float) Math.sin(tempo * 3) * 2.4f, cx, destino.centerY());
                Paint tinta = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                c.drawBitmap(personagem, null, destino, tinta);

                // Brilho nas pontas das antenas
                float pulsoAnt = 0.55f + 0.45f * (float) Math.sin(tempo * 4);
                desenharBrilho(c, destino.left + pw * 0.305f, destino.top + ph * 0.045f,
                        dp(13), (int) (150 * pulsoAnt));
                desenharBrilho(c, destino.left + pw * 0.625f, destino.top + ph * 0.035f,
                        dp(13), (int) (150 * (1 - pulsoAnt * 0.5f)));

                // Piscada simulada: pálpebras suaves sobre os olhos
                double ciclo = tempo % 4.0;
                if (ciclo > 3.80 && ciclo < 3.94) {
                    Paint palpebra = pincel(Color.argb(235, 176, 214, 196), 0);
                    float ow = pw * 0.145f, oh = ph * 0.045f;
                    c.drawOval(new RectF(cx - pw * 0.185f - ow / 2, destino.top + ph * 0.285f - oh / 2,
                            cx - pw * 0.185f + ow / 2, destino.top + ph * 0.285f + oh / 2), palpebra);
                    c.drawOval(new RectF(cx + pw * 0.145f - ow / 2, destino.top + ph * 0.285f - oh / 2,
                            cx + pw * 0.145f + ow / 2, destino.top + ph * 0.285f + oh / 2), palpebra);
                }
                // Brilho da boca enquanto fala (preparação de lip-sync)
                if (estado == Estado.SPEAKING) {
                    float boca = 0.5f + 0.5f * (float) Math.abs(Math.sin(tempo * 11));
                    desenharBrilho(c, cx - pw * 0.01f, destino.top + ph * 0.365f,
                            dp(10) * boca + dp(4), 110);
                }
                c.restore();
            }

            desenharPedestal(c, cx, baseY, w);
            desenharParticulas(c, w, h);
        }

        private void desenharBrilho(Canvas c, float x, float y, float raio, int alfa) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new RadialGradient(x, y, raio,
                    Color.argb(alfa, 160, 240, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, raio, p);
        }

        private void desenharPedestal(Canvas c, float cx, float baseY, float w) {
            float larg = Math.min(w * 0.86f, dp(330));
            // Corpo do pedestal
            Paint corpo = new Paint(Paint.ANTI_ALIAS_FLAG);
            corpo.setShader(new LinearGradient(0, baseY, 0, baseY + dp(30),
                    Color.rgb(8, 42, 96), Color.rgb(2, 10, 30), Shader.TileMode.CLAMP));
            c.drawOval(new RectF(cx - larg / 2, baseY - dp(4), cx + larg / 2, baseY + dp(30)), corpo);
            // Anéis luminosos elípticos
            for (int i = 0; i < 3; i++) {
                float f = 1f - i * 0.16f;
                float alfa = 235 - i * 60 + (float) Math.sin(tempo * 3 + i * 1.4) * 20;
                Paint anel = pincel(Color.argb((int) alfa, 0, 215, 255), i == 0 ? 2.2f : 1.4f);
                anel.setShadowLayer(dp(7), 0, 0, Color.argb(170, 0, 190, 255));
                float ry = dp(15) * f;
                c.drawOval(new RectF(cx - larg / 2 * f, baseY + dp(10) - ry,
                        cx + larg / 2 * f, baseY + dp(10) + ry), anel);
            }
            // Luz central sob o personagem
            Paint luz = new Paint(Paint.ANTI_ALIAS_FLAG);
            luz.setShader(new RadialGradient(cx, baseY + dp(8), larg * 0.30f,
                    Color.argb(190, 120, 230, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            c.save();
            c.scale(1f, 0.20f, cx, baseY + dp(8));
            c.drawCircle(cx, baseY + dp(8), larg * 0.30f, luz);
            c.restore();
        }

        private void desenharParticulas(Canvas c, float w, float h) {
            Paint textoP = new Paint(Paint.ANTI_ALIAS_FLAG);
            textoP.setTextAlign(Paint.Align.CENTER);
            textoP.setTypeface(Typeface.DEFAULT_BOLD);
            if (estado == Estado.HAPPY) {
                for (int i = 0; i < 5; i++) {
                    float x = w * (0.14f + i * 0.18f);
                    float y = h * 0.20f + (float) Math.sin(tempo * 2.6 + i * 1.7) * dp(9)
                            - (i % 2) * dp(16);
                    desenharCoracao(c, x, y, dp(8) + (i % 3) * dpf(2.5f),
                            Color.argb(225, 255, 120, 170));
                }
            } else if (estado == Estado.THINKING || estado == Estado.CURIOUS) {
                textoP.setColor(COR_NEON);
                textoP.setTextSize(dp(44));
                float y = h * 0.24f + (float) Math.sin(tempo * 2.4) * dp(6);
                textoP.setShadowLayer(dp(10), 0, 0, Color.argb(180, 0, 190, 255));
                c.drawText("?", w * 0.86f, y, textoP);
            } else if (estado == Estado.SUCCESS || estado == Estado.EXECUTING) {
                float x = w * 0.86f, y = h * 0.20f + (float) Math.sin(tempo * 2.4) * dp(5);
                c.drawCircle(x, y, dp(17), pincel(Color.rgb(60, 255, 170), 2.4f));
                Path visto = new Path();
                visto.moveTo(x - dp(8), y);
                visto.lineTo(x - dp(2), y + dp(6));
                visto.lineTo(x + dp(9), y - dp(7));
                c.drawPath(visto, pincel(Color.rgb(60, 255, 170), 2.8f));
            } else if (estado == Estado.ERROR) {
                textoP.setColor(Color.rgb(255, 120, 120));
                textoP.setTextSize(dp(40));
                c.drawText("!", w * 0.86f, h * 0.24f, textoP);
            } else {
                // Faíscas discretas em repouso/ouvindo/falando
                for (int i = 0; i < 7; i++) {
                    float x = w * (0.08f + (i * 0.137f) % 0.86f);
                    float y = h * (0.14f + (i * 0.11f) % 0.55f)
                            + (float) Math.sin(tempo * 2 + i * 2.1) * dp(6);
                    float r = dpf(2.2f) + (float) Math.abs(Math.sin(tempo * 3 + i)) * dp(2);
                    desenharBrilho(c, x, y, r * 2.4f, 130);
                }
            }
        }

        private void desenharCoracao(Canvas c, float cx, float cy, float s, int cor) {
            Path p = new Path();
            p.moveTo(cx, cy + s * 0.85f);
            p.cubicTo(cx - s * 1.5f, cy - s * 0.1f, cx - s * 0.75f, cy - s * 1.15f, cx, cy - s * 0.35f);
            p.cubicTo(cx + s * 0.75f, cy - s * 1.15f, cx + s * 1.5f, cy - s * 0.1f, cx, cy + s * 0.85f);
            p.close();
            c.drawPath(p, pincel(cor, 0));
        }
    }
}
