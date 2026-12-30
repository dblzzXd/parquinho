package app.amado.relogio;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Rect;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayList;
import java.util.List;

/**
 * Lê os textos do aplicativo de pedidos escolhido, e só dele. Nunca toca nem digita nada, e não usa as telas que pedem senha.
 * O caminho do pedido: Número da Mesa (ou a linha tocada em Mesas Abertas), Itens e "Envio de Pedido: Sucesso", que marca a hora.
 * Ler ocupa um pouco o aplicativo lido: o intervalo cresce se ele estiver lento e a leitura para sozinha se ele travar.
 */
public class Leitor extends AccessibilityService {
    private static final int ESPERA = 250, TELA_NOVA = 120, INTERVALO = 400, CONFERE = 4000, TETO = 1500, LENTO = 1500, PAUSA = 180000;
    static Leitor agora;
    static volatile long pausaAte;

    private final Handler tela = new Handler(Looper.getMainLooper());
    private HandlerThread linha;
    private Handler fundo;
    private volatile String app = "";
    private volatile Regras.Qual qual = Regras.Qual.OUTRA;
    private volatile String mesa = "", tocado;
    private volatile boolean pedindo; // passou pela senha: há um pedido em andamento para esta mesa
    private volatile long proxima, proximaTela, tocouEm;
    private long esperandoDesde;
    private final java.util.Set<String> abertas = new java.util.LinkedHashSet<>(); // só na linha de leitura
    private java.time.LocalDateTime abertasDesde;
    private int lentas;
    private boolean tinhaItens;
    private final List<String> pedido = new ArrayList<>(); // só na linha de leitura

    static boolean ligado(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (s != null) for (String x : s.split(":")) if (new ComponentName(c, Leitor.class).equals(ComponentName.unflattenFromString(x))) return true;
        return false;
    }

    @Override protected void onServiceConnected() {
        linha = new HandlerThread("leitor");
        linha.start();
        fundo = new Handler(linha.getLooper());
        agora = this;
        escolhe();
    }

    /** Pede ao Android só os avisos do aplicativo escolhido. Sem escolha, só os deste app, que não interessam. */
    void escolhe() {
        app = Ajustes.app(this);
        AccessibilityServiceInfo i = getServiceInfo();
        if (i == null) return;
        i.packageNames = new String[]{app.isEmpty() ? getPackageName() : app};
        setServiceInfo(i);
    }

    private static boolean tem(AccessibilityEvent e, String s) {
        for (CharSequence t : e.getText()) if (t != null && Regras.simples(t.toString()).startsWith(s)) return true;
        return false;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (fundo == null || app.isEmpty() || e.getPackageName() == null || !app.contentEquals(e.getPackageName())) return;
        int espera = ESPERA;
        boolean telaNova = false;
        switch (e.getEventType()) {
            case AccessibilityEvent.TYPE_VIEW_CLICKED:
                if (qual == Regras.Qual.SENHA) return; // teclas da senha: nem olha
                String produto = null;
                boolean preco = false;
                for (CharSequence t : e.getText()) {
                    if (t == null) continue;
                    String s = t.toString(), m = Regras.mesaSozinha(s);
                    if (m != null) tocouMesa(m);
                    if (Regras.temPreco(s)) preco = true;
                    if (produto == null) produto = Regras.nome(s, false);
                }
                if (qual == Regras.Qual.ABERTAS && SystemClock.uptimeMillis() - tocouEm > 300) { // a linha tocada veio sem texto: procura dentro dela
                    String m = mesaDentro(e.getSource(), 0);
                    if (m != null) tocouMesa(m);
                }
                if (qual == Regras.Qual.PRODUTOS && preco && produto != null) tocado = Regras.legivel(produto);
                break;
            case AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED: // recado rápido "Item adicionado!"
                String p = tocado;
                if (p != null && tem(e, "item adicionado")) { tocado = null; fundo.post(() -> pedido.add(p)); }
                return;
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                if (tem(e, "envio de pedido") && tem(e, "sucesso")) { fundo.post(this::enviou); return; }
                espera = TELA_NOVA;
                telaNova = true;
                break;
            case AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:
                if (qual == Regras.Qual.NUMERO && SystemClock.uptimeMillis() > pausaAte) { // quem digita rápido sai da tela antes da leitura: pega "Mesa 22" na hora
                    AccessibilityNodeInfo n = e.getSource();
                    String m = n == null || n.getText() == null ? null : Regras.mesaSozinha(n.getText().toString());
                    if (m != null) mesa = m;
                }
                break;
            default:
        }
        long a = SystemClock.uptimeMillis();
        fundo.removeCallbacks(le);
        if (esperandoDesde == 0) esperandoDesde = a;
        long quando = Math.min(a + espera, esperandoDesde + 700); // tela que não para de mexer não adia a leitura para sempre
        fundo.postAtTime(le, Math.max(quando, Math.max(telaNova ? proximaTela : proxima, pausaAte)));
    }

    /** Conta ou Mapa de mesas, a mesa, "+" e a senha: é outro jeito de começar um pedido, sem digitar o número. */
    private void tocouMesa(String m) {
        mesa = m;
        tocouEm = SystemClock.uptimeMillis();
        pedindo = false;
        fundo.post(pedido::clear); // itens de um pedido abandonado não passam para esta mesa
    }

    private static String mesaDentro(AccessibilityNodeInfo n, int fundura) {
        if (n == null || fundura > 4) return null;
        String m = n.getText() == null ? null : Regras.mesaSozinha(n.getText().toString());
        for (int i = 0; m == null && i < Math.min(n.getChildCount(), 6); i++) m = mesaDentro(n.getChild(i), fundura + 1);
        return m;
    }

    private final Runnable le = this::leia;

    /** A pessoa tocou no relógio: lê já, mesmo que o Android não tenha avisado que a tela mudou. */
    void leiaJa() { if (fundo != null && !app.isEmpty() && SystemClock.uptimeMillis() > pausaAte) { fundo.removeCallbacks(le); fundo.post(le); } }

    /** O que dizer quando a leitura não está funcionando; vazio se está tudo certo. */
    static String parada(Context c) {
        return !ligado(c) ? "A leitura da tela está desligada: este tablet não vê os pedidos dele."
                : agora == null ? "A leitura da tela parou. Em Acessibilidade, desligue e ligue de novo o Analista dos pratos."
                : pausaAte > SystemClock.uptimeMillis() ? "Leitura em pausa: o aplicativo de pedidos ficou lento." : "";
    }

    /** O pedido foi aceito: a hora de agora vale para todos os itens. */
    private void enviou() {
        if (pedido.isEmpty()) return;
        List<String> l = new ArrayList<>(pedido);
        String m = mesa;
        pedido.clear();
        pedindo = false;
        mesa = "";
        tela.post(() -> { Memoria.lancou(this, m, l); if (Servico.agora != null) Servico.agora.redesenha(); });
    }

    private void leia() {
        long comeco = SystemClock.uptimeMillis();
        fundo.removeCallbacks(le);
        esperandoDesde = 0;
        Regras.Tela t = new Regras.Tela();
        String bruto = null;
        try {
            for (AccessibilityWindowInfo w : getWindows()) { // da janela de cima para a de baixo
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null || r.getPackageName() == null || !app.contentEquals(r.getPackageName())) continue;
                List<Regras.Pedaco> l = new ArrayList<>();
                int[] conta = {TETO, 0};
                junta(r, l, conta, 0);
                if (l.isEmpty()) continue;
                Regras.Qual q = Regras.qual(l);
                if (q == Regras.Qual.ABERTAS && qual != q) { abertas.clear(); abertasDesde = Memoria.agora(); }
                qual = q;
                if (q == Regras.Qual.SENHA) { pedindo = true; break; }
                bruto = texto(l);
                Memoria.lidoEm = Memoria.agora();
                List<String> ms = Regras.mesas(l);
                if (q == Regras.Qual.ENVIADO) enviou();
                else if (q == Regras.Qual.NUMERO) { pedido.clear(); pedindo = false; mesa = ms.isEmpty() ? "" : ms.get(0); } // começa um pedido novo
                else if (q == Regras.Qual.ITENS) {
                    List<String> i = Regras.itensDoPedido(l, Memoria.agora());
                    if (!i.isEmpty() && conta[1] <= i.size()) { pedido.clear(); pedido.addAll(i); } // lista inteira na tela: ela é a certa
                    else for (String n : i) if (!pedido.contains(n)) pedido.add(n);
                } else if (q == Regras.Qual.ABERTAS) {
                    abertas.addAll(ms);
                    List<String> todas = new ArrayList<>(abertas);
                    int total = Math.max(conta[1], todas.size());
                    boolean inteira = conta[1] > 0 && todas.size() >= conta[1];
                    if (!pedindo && comeco - tocouEm > 2500) mesa = "";
                    java.time.LocalDateTime desde = abertasDesde;
                    if (!ms.isEmpty()) tela.post(() -> { Memoria.abriuLista(this, todas, total, inteira, desde); if (Servico.agora != null) Servico.agora.redesenha(); });
                } else if (q == Regras.Qual.OUTRA) t = Regras.entende(l, Memoria.agora());
                break; // só a tela que a pessoa está vendo
            }
        } catch (RuntimeException e) { bruto = "erro: " + e; }

        long gasto = SystemClock.uptimeMillis() - comeco;
        // descansa pelo menos 3 vezes o que leu; mais que isso, a tela Itens passa sem ser vista e o pedido se perde
        proxima = SystemClock.uptimeMillis() + Math.max(INTERVALO, Math.min(3000, gasto * 3));
        proximaTela = SystemClock.uptimeMillis() + Math.max(150, gasto);
        android.util.Log.i("RELOGIO", qual + " " + gasto + " ms"); // só o tipo da tela e a demora, nunca o conteúdo
        lentas = gasto > LENTO ? lentas + 1 : 0;
        if (lentas >= 3) { pausaAte = SystemClock.uptimeMillis() + PAUSA; lentas = 0; } // o aplicativo está travando: deixa ele respirar

        if (t.mesa.isEmpty() && !mesa.isEmpty() && !t.itens.isEmpty()) {
            Regras.Tela x = new Regras.Tela();
            x.mesa = mesa;
            for (Regras.Item i : t.itens) x.itens.add(new Regras.Item(mesa, i.nome, i.hora, i.saiu));
            t = x;
        }
        boolean tem = !t.itens.isEmpty();
        Regras.Tela pronta = t;
        String b = bruto;
        if (tem || tinhaItens || b != null) tela.post(() -> {
            if (b != null) { Memoria.gasto = gasto; Memoria.lido = b; Memoria.lidoResumo = resumo(pronta); }
            if (tem || !Memoria.tela.isEmpty()) { Memoria.recebe(this, pronta); if (Servico.agora != null) Servico.agora.analisa(); }
        });
        tinhaItens = tem;
        if (tem) fundo.postAtTime(le, Math.max(SystemClock.uptimeMillis() + CONFERE, Math.max(proxima, pausaAte))); // sair do aplicativo não gera aviso: confere de tempos em tempos
    }

    private static String texto(List<Regras.Pedaco> l) {
        StringBuilder b = new StringBuilder();
        for (Regras.Pedaco p : l) if (Regras.mesaSozinha(p.texto) != null) b.append("mesa ").append(Regras.mesaSozinha(p.texto)).append('\n'); // sem o nome do cliente
        else b.append(p.x0).append(',').append(p.y0).append(' ').append(p.x1).append(',').append(p.y1).append("  ").append(p.texto.replace("\n", " ⏎ ")).append('\n');
        return b.toString();
    }

    private static String resumo(Regras.Tela t) {
        StringBuilder s = new StringBuilder(t.itens.isEmpty() ? "Nenhum item com hora nesta tela." : "Mesa " + (t.mesa.isEmpty() ? "?" : t.mesa));
        for (Regras.Item i : t.itens) s.append('\n').append(i.relogio()).append("  ").append(i.nome);
        return s.toString();
    }

    /** conta: quantos pedaços ainda pode olhar, e quantas linhas tem a maior lista da tela. Devolve true se achou texto. */
    private static boolean junta(AccessibilityNodeInfo n, List<Regras.Pedaco> l, int[] conta, int fundura) {
        if (n == null || conta[0]-- <= 0 || fundura > 60 || !n.isVisibleToUser()) return false;
        AccessibilityNodeInfo.CollectionInfo li = n.getCollectionInfo();
        if (li != null && li.getColumnCount() <= 1) conta[1] = Math.max(conta[1], li.getRowCount());
        CharSequence t = n.isPassword() ? null : n.getText();
        boolean tem = poe(n, t, l), dentro = false;
        for (int i = 0; i < n.getChildCount(); i++) dentro |= junta(n.getChild(i), l, conta, fundura + 1);
        if (!tem && !dentro && !n.isPassword()) tem = poe(n, n.getContentDescription(), l);
        return tem || dentro;
    }

    private static boolean poe(AccessibilityNodeInfo n, CharSequence t, List<Regras.Pedaco> l) {
        if (t == null || t.toString().trim().isEmpty()) return false;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        l.add(new Regras.Pedaco(t.toString(), r.left, r.top, r.right, r.bottom));
        return true;
    }

    @Override public void onInterrupt() {}

    @Override public void onDestroy() {
        if (agora == this) agora = null;
        if (linha != null) linha.quit();
        super.onDestroy();
    }
}
