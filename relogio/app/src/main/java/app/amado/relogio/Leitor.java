package app.amado.relogio;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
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
    private static final int ESPERA = 120, INTERVALO = 200, CONFERE = 4000, TETO = 1500, LENTO = 1500, PAUSA = 30000;
    /**
     * Quando olhar uma tela nova, em milésimos desde que ela abriu. Uma vez só não basta: enquanto a tela desliza, o Android ainda mostra a anterior,
     * e depois que ela para não vem mais aviso nenhum. Em 31/12/2026 a leitura única, aos 50 ms, perdeu todos os lançamentos no restaurante.
     */
    private static final int[] OLHADAS = {60, 250, 600, 1200};
    static Leitor agora;
    static volatile long pausaAte;

    private final Handler tela = new Handler(Looper.getMainLooper());
    private HandlerThread linha, linhaToque;
    private Handler fundo, toque; // toque: pergunta ao aplicativo o que mudou, sem prender a linha principal nem esperar uma leitura
    private volatile String app = "";
    private volatile Regras.Qual qual = Regras.Qual.OUTRA;
    private volatile String mesa = "";
    private long mesaEm; // quando a pessoa fez o que definiu a mesa; o que é de antes não muda mais nada
    private volatile boolean pedindo; // passou pela senha: há um pedido em andamento para esta mesa
    private volatile long proxima, proximaTela, tocouEm, avancou, telaEm;
    private final Regras.Teclas teclas = new Regras.Teclas();
    private long marcada; // quando está marcada a próxima leitura; 0 se nenhuma
    private final java.util.Set<String> abertas = new java.util.LinkedHashSet<>(); // só na linha de leitura
    private java.time.LocalDateTime abertasDesde;
    private int lentas;
    private boolean tinhaItens;
    private final List<String> pedido = new ArrayList<>(); // o que a tela Itens mostrou; só na linha de leitura
    private final List<String> tocados = new ArrayList<>(); // os produtos em que a pessoa tocou, para quando Itens passa rápido demais; só na linha de leitura
    private boolean inteiro; // a tela Itens apareceu completa
    private long enviouEm;

    static boolean ligado(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (s != null) for (String x : s.split(":")) if (new ComponentName(c, Leitor.class).equals(ComponentName.unflattenFromString(x))) return true;
        return false;
    }

    @Override protected void onServiceConnected() {
        if (linha != null) linha.quit();
        if (linhaToque != null) linhaToque.quit();
        linha = new HandlerThread("leitor");
        linha.start();
        linhaToque = new HandlerThread("toque");
        linhaToque.start();
        synchronized (this) { fundo = new Handler(linha.getLooper()); toque = new Handler(linhaToque.getLooper()); marcada = 0; }
        Diario.poe(this, "leitura ligada, versão " + BuildConfig.VERSION_NAME);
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

    /** Só vale se for mais novo do que aquilo que definiu a mesa atual. */
    private synchronized boolean poeMesa(String m, long quando) {
        if (quando < mesaEm) return false;
        if (!m.equals(mesa)) Diario.poe(this, m.isEmpty() ? "sem mesa" : "mesa " + m);
        mesa = m;
        mesaEm = quando;
        return true;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (fundo == null || app.isEmpty() || e.getPackageName() == null || !app.contentEquals(e.getPackageName())) return;
        long a = SystemClock.uptimeMillis();
        switch (e.getEventType()) {
            case AccessibilityEvent.TYPE_VIEW_CLICKED:
                boolean senha = qual == Regras.Qual.SENHA; // só procura preço, que tecla de senha não tem: quem é rápido já pode estar tocando no produto
                if (senha) teclas.para();
                else if (!e.getText().isEmpty()) {
                    String um = String.valueOf(e.getText().get(0)), m = teclas.toque(um);
                    if (m != null) { poeMesa(m, a); avancou = a; }
                    if (Regras.simples(um).equals("pedido")) { pedindo = false; poeMesa("", a); fundo.post(this::limpa); }
                }
                String produto = null;
                boolean preco = false;
                for (CharSequence t : e.getText()) {
                    if (t == null) continue;
                    String s = t.toString(), m = senha ? null : Regras.mesaSozinha(s);
                    if (m != null) tocouMesa(m, a);
                    if (Regras.temPreco(s)) preco = true;
                    if (produto == null && !senha) produto = Regras.nome(s, false);
                }
                if (senha && preco) for (CharSequence t : e.getText()) if (t != null && produto == null) produto = Regras.nome(t.toString(), false);
                if (qual == Regras.Qual.ABERTAS && a - tocouEm > 300) { // a linha tocada veio sem texto: procura dentro dela
                    AccessibilityEvent c = AccessibilityEvent.obtain(e);
                    toque.post(() -> { String m = mesaDentro(fonte(c), new int[]{40}); if (m != null) tocouMesa(m, a); });
                }
                // linha com nome e preço: é um produto. Não espera a leitura da tela Produtos, nem o recado "Item adicionado!", que atrasa quando há outro na frente
                if (qual != Regras.Qual.ABERTAS && qual != Regras.Qual.ITENS && preco && produto != null) { String p = Regras.legivel(produto); fundo.post(() -> tocados.add(p)); Diario.poe(this, "tocou em " + p); }
                if (senha) return;
                break;
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                if (tem(e, "envio de pedido") && tem(e, "sucesso")) { String m = mesa; qual = Regras.Qual.ENVIADO; fundo.post(() -> enviou(m, a, "aviso")); return; } // a mesa deste instante: quem é rápido já vai começar outra
                qual = Regras.Qual.OUTRA; // ainda não se sabe que tela é esta
                telaEm = a;
                marca(a + OLHADAS[0], true);
                return;
            case AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:
                // quem digita rápido sai da tela antes da leitura: pega "Mesa 22" na hora em que o texto muda
                if (qual != Regras.Qual.SENHA && qual != Regras.Qual.ABERTAS && (qual == Regras.Qual.NUMERO || (e.getContentChangeTypes() & AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT) != 0) && a > pausaAte && a - avancou > 500) {
                    AccessibilityEvent c = AccessibilityEvent.obtain(e);
                    toque.removeCallbacksAndMessages(MUDOU);
                    toque.postAtTime(() -> { String m = mesaDentro(fonte(c), new int[]{40}); if (m != null && a - avancou > 500) poeMesa(m, a); }, MUDOU, a);
                }
                break;
            case AccessibilityEvent.TYPE_VIEW_SCROLLED:
                if (qual == Regras.Qual.PRODUTOS) return; // rolar o cardápio não traz nada: menos trabalho para o aplicativo de pedidos
                break;
            default:
        }
        marca(a + ESPERA, a - telaEm < OLHADAS[OLHADAS.length - 1]);
    }

    private static final Object MUDOU = new Object();
    private static AccessibilityNodeInfo fonte(AccessibilityEvent e) { try { return e.getSource(); } catch (RuntimeException x) { return null; } }

    /** Marca a leitura. Nunca adia uma que já está marcada para antes. nova: a tela acabou de abrir, e o descanso é curto. */
    private synchronized void marca(long quando, boolean nova) {
        quando = Math.max(quando, Math.max(nova ? proximaTela : proxima, pausaAte));
        if (marcada != 0 && marcada <= quando && SystemClock.uptimeMillis() - marcada < 10000) return;
        fundo.removeCallbacks(le);
        marcada = quando;
        fundo.postAtTime(le, quando);
    }

    /** Conta ou Mapa de mesas, a mesa, "+" e a senha: é outro jeito de começar um pedido, sem digitar o número. */
    private void tocouMesa(String m, long quando) {
        if (!poeMesa(m, quando)) return;
        tocouEm = quando;
        pedindo = false;
        fundo.post(this::limpa); // itens de um pedido abandonado não passam para esta mesa
    }

    private void limpa() { pedido.clear(); tocados.clear(); inteiro = false; }

    private static String mesaDentro(AccessibilityNodeInfo n, int[] sobra) {
        if (n == null || sobra[0]-- <= 0) return null;
        String m = n.getText() == null ? null : Regras.mesaSozinha(n.getText().toString());
        for (int i = 0; m == null && sobra[0] > 0 && i < n.getChildCount(); i++) m = mesaDentro(n.getChild(i), sobra);
        return m;
    }

    private final Runnable le = this::leia;

    /** A pessoa tocou no relógio: lê já, mesmo que o Android não tenha avisado que a tela mudou. */
    void leiaJa() { if (fundo != null && !app.isEmpty() && SystemClock.uptimeMillis() > pausaAte) { fundo.post(le); } }

    /** O que dizer quando a leitura não está funcionando; vazio se está tudo certo. */
    static String parada(Context c) {
        return !ligado(c) ? "A leitura da tela está desligada: este tablet não vê os pedidos dele."
                : agora == null ? "A leitura da tela parou. Em Acessibilidade, desligue e ligue de novo o Analista dos pratos."
                : pausaAte > SystemClock.uptimeMillis() ? "Leitura em pausa: o aplicativo de pedidos ficou lento." : "";
    }

    /** O pedido foi aceito: a hora de agora vale para todos os itens. */
    private void enviou(String m, long a, String como) {
        List<String> l = new ArrayList<>(pedido);
        if (!inteiro) for (String p : tocados) { boolean ja = false; for (String x : l) ja |= Regras.mesmoPrato(x, p); if (!ja) l.add(p); }
        if (l.isEmpty() && a - enviouEm < 5000) return; // o mesmo "Sucesso", visto de novo
        enviouEm = a;
        Diario.poe(this, "SUCESSO pelo " + como + ", mesa " + (m.isEmpty() ? "?" : m) + ": " + pedido.size() + " da tela Itens" + (inteiro ? ", inteira" : "") + ", " + tocados.size() + " pelos toques");
        Diario.guarda(this);
        limpa();
        if (poeMesa("", a)) pedindo = false;
        tela.post(() -> { Memoria.lancou(this, m, l); if (Servico.agora != null) Servico.agora.redesenha(); });
    }

    private void leia() {
        long comeco = SystemClock.uptimeMillis();
        String mesaAntes = mesa;
        synchronized (this) { fundo.removeCallbacks(le); marcada = 0; }
        Regras.Tela t = new Regras.Tela();
        String bruto = null;
        try {
            for (AccessibilityNodeInfo r : raizes()) {
                List<Regras.Pedaco> l = new ArrayList<>();
                int[] conta = {TETO, 0};
                junta(r, l, conta, 0);
                if (l.isEmpty()) continue;
                Regras.Qual q = Regras.qual(l);
                if (q == Regras.Qual.ABERTAS && qual != q) { abertas.clear(); abertasDesde = Memoria.agora(); }
                boolean outra = qual != q;
                if (telaEm <= comeco) qual = q; // se abriu outra durante a leitura, esta já passou, mas o que foi lido vale
                if (outra) Diario.poe(this, "tela " + q + ", " + (comeco - telaEm) + " ms depois de abrir");
                if (q == Regras.Qual.SENHA) { if (!pedindo) limpa(); pedindo = true; break; } // o pedido começa aqui
                bruto = texto(l);
                Memoria.lidoEm = Memoria.agora();
                List<String> ms = Regras.mesas(l);
                if (q == Regras.Qual.ENVIADO) { if (outra) enviou(mesaAntes, comeco, "texto da tela"); }
                else if (q == Regras.Qual.NUMERO) { limpa(); pedindo = false; poeMesa(ms.isEmpty() ? "" : ms.get(0), comeco); } // começa um pedido novo
                else if (q == Regras.Qual.ITENS) {
                    List<String> i = Regras.itensDoPedido(l, Memoria.agora());
                    if (!i.isEmpty() && conta[1] <= Regras.quantidades(l)) { pedido.clear(); pedido.addAll(i); inteiro = true; } // lista inteira na tela: ela é a certa
                    else { inteiro = false; for (String n : i) if (!pedido.contains(n)) pedido.add(n); }
                } else if (q == Regras.Qual.ABERTAS) {
                    abertas.addAll(ms);
                    List<String> todas = new ArrayList<>(abertas);
                    int total = Math.max(conta[1], todas.size());
                    boolean inteira = conta[1] > 0 && todas.size() >= conta[1];
                    if (!pedindo && comeco - tocouEm > 2500) poeMesa("", comeco);
                    java.time.LocalDateTime desde = abertasDesde;
                    if (!ms.isEmpty()) tela.post(() -> { Memoria.abriuLista(this, todas, total, inteira, desde); if (Servico.agora != null) Servico.agora.redesenha(); });
                } else if (q == Regras.Qual.OUTRA) t = Regras.entende(l, Memoria.agora());
                break; // só a tela que a pessoa está vendo
            }
        } catch (RuntimeException e) { bruto = "erro: " + e; }

        long gasto = SystemClock.uptimeMillis() - comeco;
        // descansa pelo menos 3 vezes o que leu; mais que isso, a tela Itens passa sem ser vista e o pedido se perde
        proxima = SystemClock.uptimeMillis() + Math.max(INTERVALO, Math.min(3000, gasto * 3));
        proximaTela = SystemClock.uptimeMillis() + Math.max(80, gasto);
        for (int o : OLHADAS) if (telaEm + o > comeco) { marca(telaEm + o, true); break; } // olha de novo, mesmo sem aviso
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
        if (tem) synchronized (this) { if (marcada == 0) { marcada = Math.max(SystemClock.uptimeMillis() + CONFERE, Math.max(proxima, pausaAte)); fundo.postAtTime(le, marcada); } } // sair do aplicativo não gera aviso: confere de tempos em tempos
    }

    /** As telas do aplicativo de pedidos. Primeiro a que está em uso: o Android troca essa na hora, e a lista de janelas só depois que a animação acaba. */
    private List<AccessibilityNodeInfo> raizes() {
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        // do Android 13 em diante, pede vários pedaços da tela de uma vez: menos idas e vindas
        int junto = AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_HYBRID;
        AccessibilityNodeInfo r = Build.VERSION.SDK_INT >= 33 ? getRootInActiveWindow(junto) : getRootInActiveWindow();
        if (r != null && r.getPackageName() != null && app.contentEquals(r.getPackageName())) { l.add(r); return l; }
        for (AccessibilityWindowInfo w : getWindows()) { // da janela de cima para a de baixo
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            r = Build.VERSION.SDK_INT >= 33 ? w.getRoot(junto) : w.getRoot();
            if (r != null && r.getPackageName() != null && app.contentEquals(r.getPackageName())) l.add(r);
        }
        return l;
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
        Diario.poe(this, "leitura desligada");
        Diario.guarda(this);
        if (linha != null) linha.quit();
        if (linhaToque != null) linhaToque.quit();
        super.onDestroy();
    }
}
