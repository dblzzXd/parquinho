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
 * O caminho do pedido: Número da Mesa (ou a linha tocada em Mesas Abertas), Itens, Enviar e "Envio de Pedido: Sucesso".
 * Cada peça tem mais de um jeito de ser vista: a tela, o toque e a tela que ainda está deslizando para fora. Perder uma não perde o pedido.
 * Ler ocupa um pouco o aplicativo lido: o intervalo cresce se ele estiver lento e a leitura para sozinha se ele travar.
 */
public class Leitor extends AccessibilityService {
    private static final int ESPERA = 120, SENHA_ESPERA = 700, INTERVALO = 200, CONFERE = 4000, RESPOSTA = 12000, TETO = 1500, LENTO = 1500, PAUSA = 30000;
    /**
     * Quando olhar uma tela nova, em milésimos desde que ela abriu. Uma vez só não basta: enquanto a tela desliza, o Android ainda mostra a anterior,
     * e depois que ela para não vem mais aviso nenhum. Em 31/12/2026 a leitura única, aos 50 ms, perdeu todos os lançamentos no restaurante.
     */
    private static final int[] OLHADAS = {60, 250, 600, 1200};
    static Leitor agora;
    static volatile long pausaAte;

    private final Handler tela = new Diario.Linha(Looper.getMainLooper(), this);
    private HandlerThread linha, linhaToque;
    private Handler fundo, toque; // toque: pergunta ao aplicativo o que mudou, sem prender a linha principal nem esperar uma leitura
    private volatile String app = "";
    private volatile Regras.Qual qual = Regras.Qual.OUTRA;
    private volatile String mesa = "";
    private long mesaEm; // quando a pessoa fez o que definiu a mesa; o que é de antes não muda mais nada
    private volatile boolean pedindo; // passou pela senha: há um pedido em andamento para esta mesa
    private volatile long proxima, proximaTela, tocouEm, avancou, telaEm, senhaEm;
    private volatile boolean digitando; // o número da mesa ainda está sendo digitado: "1" pode virar "12"
    private long itensEm; // quando começou a última leitura da tela Itens; só na linha de leitura
    private final Regras.Teclas teclas = new Regras.Teclas();
    private long marcada; // quando está marcada a próxima leitura; 0 se nenhuma
    private final java.util.Set<String> abertas = new java.util.LinkedHashSet<>(); // só na linha de leitura
    private java.time.LocalDateTime abertasDesde;
    private int lentas;
    private boolean tinhaItens;
    private final List<String> pedido = new ArrayList<>(); // o que a tela Itens mostrou; só na linha de leitura
    private final List<String> tocados = new ArrayList<>(); // os produtos em que a pessoa tocou, para quando Itens passa rápido demais; só na linha de leitura
    private boolean inteiro; // a tela Itens apareceu completa
    private long enviouEm, ultimoEnvio; // quando o último envio foi dado como certo; quando ele foi percebido
    private boolean passouItens; // o pedido chegou à tela Itens; só na linha de leitura
    private long saiuItens; // quando a tela Itens deixou de ser a da frente
    private boolean provavel; // o último envio foi dado como certo sem ver o "Sucesso"; se ele aparecer depois, é o mesmo pedido
    private boolean conectando, depressa;
    private int linhas, lidas; // da tela Itens: quantas a lista tem e quantas foram lidas de uma vez
    private Regras.Qual topo; // a tela na última leitura; null se o aplicativo de pedidos não estava na frente
    private volatile long ouviu = -60000; // último toque que o aplicativo contou ao Android; alguns não contam nenhum

    /** Um pedido que já saiu da tela Itens e espera a resposta. Não se mistura com o próximo, que a pessoa já pode estar lançando. */
    private static final class Envio { String mesa; List<String> itens; boolean inteiro, outro; long em; java.time.LocalDateTime hora; }
    private Envio envio; // só na linha de leitura
    private Envio deixado; // o pedido que a leitura apagou ao ver o próximo começar: num tablet engasgado, o aviso do toque em Enviar chega depois disso
    private void deixa(long quando) {
        List<String> l = junto();
        if (l.isEmpty() || mesa.isEmpty() || !passouItens && tocados.isEmpty()) return;
        Envio x = new Envio();
        x.mesa = mesa; x.itens = l; x.inteiro = completo(); x.em = quando; x.outro = true;
        deixado = x;
    }

    private void passo(String s) { Diario.poe(this, s); android.util.Log.i("RELOGIO", "passo " + s); }

    static boolean ligado(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (s != null) for (String x : s.split(":")) if (new ComponentName(c, Leitor.class).equals(ComponentName.unflattenFromString(x))) return true;
        return false;
    }

    @Override protected void onServiceConnected() {
        Diario.vigia(this);
        if (linha != null) linha.quit();
        if (linhaToque != null) linhaToque.quit();
        linha = new HandlerThread("leitor");
        linha.start();
        linhaToque = new HandlerThread("toque");
        linhaToque.start();
        synchronized (this) { fundo = new Diario.Linha(linha.getLooper(), this); toque = new Diario.Linha(linhaToque.getLooper(), this); marcada = 0; }
        Diario.poe(this, "leitura ligada, versão " + BuildConfig.VERSION_NAME);
        retoma();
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
        for (CharSequence t : e.getText()) if (t != null && Regras.simples(t.toString()).contains(s)) return true;
        return false;
    }
    private static boolean erro(AccessibilityEvent e) { for (CharSequence t : e.getText()) if (t != null && Regras.deuErro(t.toString())) return true; return false; }
    /** O que está escrito no botão tocado. Um quadro com ícone e legenda traz vários textos: vale a palavra conhecida. */
    private static String botao(AccessibilityEvent e) {
        for (CharSequence t : e.getText()) if (t != null) { String s = Regras.simples(t.toString()); if (s.equals("pedido") || s.startsWith("enviar") || s.equals("avancar") || s.equals("+")) return s; }
        if (!e.getText().isEmpty() && e.getText().get(0) != null) return e.getText().get(0).toString();
        return e.getContentDescription() == null ? "" : e.getContentDescription().toString(); // botão que é só um desenho
    }
    /** Procurar a mesa a cada texto que muda custa caro ao aplicativo de pedidos: só quando a pessoa pode estar digitando o número. */
    private boolean podeSerNumero() {
        if (qual == Regras.Qual.SENHA || qual == Regras.Qual.ABERTAS) return false;
        return qual == Regras.Qual.NUMERO || SystemClock.uptimeMillis() - ouviu > 3000 || teclas.juntando() || mesa.isEmpty() && (qual == Regras.Qual.OUTRA || qual == Regras.Qual.ENVIADO);
    }

    /** Está em Mesas Abertas: ainda não há mesa escolhida. Não mexe na hora da mesa: o aviso do toque na linha pode estar a caminho, e ele tem de valer. */
    private synchronized void esqueceMesa() { poeMesa("", mesaEm); }

    /** Só vale se for mais novo do que aquilo que definiu a mesa atual. */
    private synchronized boolean poeMesa(String m, long quando) {
        if (quando < mesaEm) { if (!m.equals(mesa)) Diario.poe(this, "chegou tarde: " + (m.isEmpty() ? "sem mesa" : "mesa " + m)); return false; }
        if (!m.equals(mesa)) passo(m.isEmpty() ? "sem mesa" : "mesa " + m);
        mesa = m;
        mesaEm = quando;
        lembra();
        return true;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { try { viu(e); } catch (RuntimeException x) { Diario.erro(this, x); } }

    private void viu(AccessibilityEvent e) {
        if (fundo == null || app.isEmpty() || e.getPackageName() == null || !app.contentEquals(e.getPackageName())) return;
        long ja = SystemClock.uptimeMillis(), a = Math.min(ja, e.getEventTime()); // a: quando aconteceu. Num tablet engasgado o aviso chega bem depois
        switch (e.getEventType()) {
            case AccessibilityEvent.TYPE_VIEW_CLICKED:
                boolean senha = qual == Regras.Qual.SENHA && a >= senhaEm; // só procura preço, que tecla de senha não tem: quem é rápido já pode estar tocando no produto
                String um = botao(e), b = Regras.simples(um);
                if (!b.isEmpty()) {
                    boolean pediu = b.equals("pedido");
                    ouviu = a;
                    if (senha && !pediu) teclas.para();
                    String m = senha && !pediu ? null : teclas.toque(um);
                    if (m != null) { digitando = false; avancou = a; poeMesa(m, a); }
                    // Pedido e Enviar valem mesmo com a tela da senha ainda marcada: a leitura pode estar atrasada
                    if (pediu) { pedindo = false; poeMesa("", a); fundo.post(() -> limpa(a)); passo("toque em Pedido"); }
                    else if (b.equals("x") && (qual == Regras.Qual.ITENS || qual == Regras.Qual.OUTRA)) fundo.post(() -> { tocados.clear(); pedido.clear(); inteiro = false; passo("tirou um item do pedido"); }); // vale o que a tela Itens mostrar agora
                    else if (b.startsWith("enviar")) { String de = mesa; AccessibilityEvent c = AccessibilityEvent.obtain(e); fundo.post(() -> tocouEnviar(de, c, a)); }
                    else if (!senha && b.equals("+")) { pedindo = false; fundo.post(() -> limpa(a)); passo("toque em +"); }
                    else if (!senha && m == null && b.equals("avancar")) { AccessibilityEvent c = AccessibilityEvent.obtain(e); toque.post(() -> avancouSemMesa(c, a)); } // os toques não deram a mesa: olha a tela que está saindo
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
                if (qual == Regras.Qual.PRODUTOS && produto != null && Regras.prato(produto)) preco = true; // na tela Produtos, nome de prato já basta
                // linha com nome e preço: é um produto. Não espera a leitura da tela Produtos, nem o recado "Item adicionado!", que atrasa quando há outro na frente
                if (qual != Regras.Qual.ABERTAS && qual != Regras.Qual.ITENS && preco && produto != null) { String p = Regras.legivel(produto); fundo.post(() -> { tocados.add(p); lembra(); }); Diario.poe(this, "tocou em " + p); }
                if (senha) return;
                if (b.matches("[0-9]")) break;
                telaEm = ja; // um toque quase sempre troca de tela, mesmo quando o aplicativo não avisa
                marca(ja + OLHADAS[0], true);
                return;
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                if (tem(e, "sucesso") && !erro(e) && (tem(e, "envio de pedido") || e.getText().size() <= 3)) { String m = mesa; boolean certo = tem(e, "envio de pedido"); qual = Regras.Qual.ENVIADO; fundo.post(() -> enviou(m, a, "aviso", certo)); return; } // a mesa deste instante: quem é rápido já vai começar outra
                if (erro(e) && e.getText().size() <= 4) fundo.post(() -> { if (envio != null) naoFoi(); }); // o recado de erro, mesmo que suma antes da leitura
                qual = Regras.Qual.OUTRA; // ainda não se sabe que tela é esta
                telaEm = ja;
                marca(ja + OLHADAS[0], true);
                return;
            case AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:
                // quem digita rápido sai da tela antes da leitura: pega "Mesa 22" na hora em que o texto muda
                if (podeSerNumero() && (qual == Regras.Qual.NUMERO || (e.getContentChangeTypes() & AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT) != 0) && a > pausaAte && a - avancou > 500) {
                    AccessibilityEvent c = AccessibilityEvent.obtain(e);
                    toque.removeCallbacksAndMessages(MUDOU);
                    toque.postAtTime(() -> { String m = mesaDentro(fonte(c), new int[]{40}); if (m != null && a - avancou > 500) { digitando = true; poeMesa(m, a); } }, MUDOU, a);
                }
                break;
            case AccessibilityEvent.TYPE_VIEW_SCROLLED:
                if (qual == Regras.Qual.PRODUTOS) return; // rolar o cardápio não traz nada: menos trabalho para o aplicativo de pedidos
                break;
            default:
        }
        if (qual == Regras.Qual.SENHA) { marca(ja + SENHA_ESPERA, false); return; } // a senha não interessa: só confere, de vez em quando, se já saiu dela
        boolean numero = qual == Regras.Qual.NUMERO; // o número da mesa é o mais importante, e some depressa: aqui quase não espera nem descansa
        marca(ja + (numero ? 30 : ESPERA), numero || ja - telaEm < OLHADAS[OLHADAS.length - 1]);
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
        digitando = false;
        tocouEm = quando;
        pedindo = false;
        fundo.post(() -> limpa(quando)); // itens de um pedido abandonado não passam para esta mesa
    }


    /* ---------- o pedido em andamento fica guardado: se o Android fechar o app no meio, ele continua de onde parou ---------- */
    private final Runnable lembrete = this::guardaPedido;
    private void lembra() { fundo.removeCallbacks(lembrete); fundo.post(lembrete); }
    private android.content.SharedPreferences pasta() { return getSharedPreferences("pedido", MODE_PRIVATE); }
    private void guardaPedido() {
        android.content.SharedPreferences.Editor e = pasta().edit().putLong("quando", System.currentTimeMillis()).putString("mesa", digitando && mesa.length() == 1 ? Regras.pista(mesa) : mesa) // fechado com "2" de "22" digitado: melhor "Mesa ?" do que a mesa errada
                .putBoolean("pedindo", pedindo).putBoolean("itens", passouItens)
                .putString("pedido", String.join("\n", pedido)).putString("tocados", String.join("\n", tocados)).remove("envio");
        if (envio != null) e.putString("envio", envio.mesa + "\n" + envio.hora + "\n" + String.join("\n", envio.itens));
        e.apply();
    }
    private static List<String> linhas(String s) { List<String> l = new ArrayList<>(); for (String x : s.split("\n")) if (!x.isEmpty()) l.add(x); return l; }
    private void retoma() {
        android.content.SharedPreferences p = pasta();
        long faz = System.currentTimeMillis() - p.getLong("quando", 0);
        if (faz < 0 || faz > 600000) return;
        mesa = p.getString("mesa", "");
        pedindo = p.getBoolean("pedindo", false);
        passouItens = p.getBoolean("itens", false);
        if (passouItens) saiuItens = SystemClock.uptimeMillis();
        pedido.clear();
        tocados.clear();
        pedido.addAll(linhas(p.getString("pedido", "")));
        tocados.addAll(linhas(p.getString("tocados", "")));
        String[] v = p.getString("envio", "").split("\n", 3);
        if (v.length == 3) try {
            Envio x = new Envio();
            x.mesa = v[0]; x.hora = java.time.LocalDateTime.parse(v[1]); x.itens = linhas(v[2]); x.inteiro = true; x.em = SystemClock.uptimeMillis();
            envio = x;
            fundo.postDelayed(confere, RESPOSTA);
        } catch (RuntimeException e) { /* guardado pela metade */ }
        if (!mesa.isEmpty() || envio != null) passo("retomou: mesa " + (mesa.isEmpty() ? "?" : mesa) + ", " + (pedido.size() + tocados.size()) + " itens" + (envio == null ? "" : ", e um envio esperando"));
        marca(SystemClock.uptimeMillis(), true); // o que há na tela agora?
    }

    /** Começou outro pedido. Se o aviso chegou atrasado e a tela Itens dele já foi lida, ela fica. */
    private void limpa(long quando) { if (itensEm > quando) tocados.clear(); else limpa(); }
    private void limpa() { pedido.clear(); tocados.clear(); inteiro = passouItens = false; saiuItens = 0; linhas = lidas = 0; if (envio != null) envio.outro = true; lembra(); }

    /** A tela em que está este botão, mesmo que ela já esteja deslizando para fora. Devolve quantas linhas tem a maior lista. */
    private static int telaDe(AccessibilityNodeInfo n, List<Regras.Pedaco> l) {
        if (n == null) return 0;
        AccessibilityWindowInfo w = n.getWindow();
        AccessibilityNodeInfo r = w == null ? null : raiz(w);
        if (r == null) { r = n; for (int i = 0; i < 40; i++) { AccessibilityNodeInfo p = r.getParent(); if (p == null) break; r = p; } }
        int[] conta = {TETO, 0};
        junta(r, l, conta, 0);
        return conta[1];
    }

    private void avancouSemMesa(AccessibilityEvent e, long quando) {
        List<Regras.Pedaco> l = new ArrayList<>();
        try { telaDe(fonte(e), l); } catch (RuntimeException x) { return; }
        List<String> ms = Regras.mesas(l);
        if (mesa.isEmpty() && Regras.qual(l) == Regras.Qual.NUMERO && !ms.isEmpty() && poeMesa(ms.get(0), quando)) { digitando = false; passo("mesa pela tela que saía"); }
    }

    /** A tela Itens, na frente ou deslizando para fora. */
    private void itens(List<Regras.Pedaco> l, int quantas) {
        List<String> i = Regras.itensDoPedido(l, Memoria.agora());
        int q = Regras.quantidades(l);
        linhas = Math.max(linhas, quantas);
        lidas = Math.max(lidas, q);
        if (!passouItens || q > pedido.size()) passo("itens lidos: " + i.size() + ", linhas: " + q + " de " + quantas);
        passouItens = true;
        // só é a lista inteira se o Android disser quantas linhas ela tem: lida enquanto ainda era montada, já faltou prato
        if (!i.isEmpty() && quantas > 0 && quantas <= q) { pedido.clear(); pedido.addAll(i); inteiro = true; }
        else { inteiro = false; for (String n : i) if (!pedido.contains(n)) pedido.add(n); }
        lembra();
    }

    /**
     * Depois de Enviar, a tela Itens ainda está à vista por um instante. Lida nessa hora, ela não é um pedido novo: sem isto, o mesmo pedido entrava
     * duas vezes, a segunda como "Mesa ?" (visto no teste em 02/01/2027).
     */
    private boolean mesmosItens(List<Regras.Pedaco> l, int quantas, long comeco) {
        if (envio == null || envio.outro || pedindo) return false;
        List<String> i = Regras.itensDoPedido(l, Memoria.agora());
        if (comeco - envio.em > 2500 && !i.equals(envio.itens)) return false;
        if (i.size() > envio.itens.size() && quantas > 0 && quantas <= Regras.quantidades(l)) { envio.itens = i; envio.inteiro = true; lembra(); } // agora deu para ler tudo
        passo("os itens do pedido enviado, vistos de novo");
        return true;
    }

    /** Tocaram em Enviar. Guarda o pedido já: o "Sucesso" só confirma. */
    private void tocouEnviar(String m, AccessibilityEvent e, long quando) {
        if (ultimoEnvio > quando) return; // chegou atrasado: este envio já foi percebido pela tela
        Envio d = deixado;
        deixado = null;
        long agorinha = SystemClock.uptimeMillis();
        if (d != null && quando < d.em && agorinha - d.em < 15000) { // chegou atrasado: a tela do pedido seguinte já tinha sido lida
            passo("toque em Enviar, atrasado " + (agorinha - quando) + " ms");
            if (envio != null) fecha(false);
            d.em = agorinha;
            d.hora = Memoria.agora().minusNanos((agorinha - quando) * 1000000L);
            provavel = false;
            envio = d;
            ultimoEnvio = quando;
            lembra();
            fundo.removeCallbacks(confere);
            fundo.postDelayed(confere, RESPOSTA);
            return;
        }
        if (!inteiro) try {
            List<Regras.Pedaco> l = new ArrayList<>();
            int q = telaDe(fonte(e), l);
            if (Regras.qual(l) == Regras.Qual.ITENS) { itens(l, q); passo("itens pela tela que saía"); }
        } catch (RuntimeException x) { /* a tela já sumiu: ficam os toques */ }
        passo("toque em Enviar");
        if (envio != null && !envio.outro) { // tocou de novo no mesmo pedido
            List<String> l = junto();
            List<String> tem = new ArrayList<>(envio.itens);
            for (String n : l) { boolean ja = false; for (String x : tem) ja |= Regras.mesmoPrato(x, n); if (!ja) tem.add(n); }
            if (!l.isEmpty()) { envio.itens = tem; envio.inteiro |= completo(); }
            return;
        }
        espera(m.isEmpty() && !pedindoOutro() ? mesa : m);
    }
    private boolean pedindoOutro() { return teclas.juntando(); }

    private List<String> junto() {
        List<String> l = new ArrayList<>(pedido);
        for (String p : tocados) { boolean ja = false; for (String x : l) ja |= Regras.mesmoPrato(x, p); if (!ja) l.add(p); }
        return l;
    }
    /** Lista comprida, da qual só uma parte apareceu, e sem os toques nos produtos para completar. */
    private boolean completo() { return inteiro || linhas <= lidas || !tocados.isEmpty(); }

    private void espera(String m) {
        if (envio != null) fecha(false); // já enviou outro: o anterior foi
        Envio x = new Envio();
        x.mesa = m; x.itens = junto(); x.inteiro = completo(); x.em = SystemClock.uptimeMillis(); x.hora = Memoria.agora();
        limpa();
        if (mesa.equals(m)) { poeMesa("", x.em); pedindo = false; }
        provavel = false;
        envio = x;
        lembra();
        ultimoEnvio = x.em;
        fundo.removeCallbacks(confere);
        fundo.postDelayed(confere, RESPOSTA);
    }

    /** Passou o tempo e o "Sucesso" não foi visto: olha a tela e decide. */
    private final Runnable confere = this::confereEnvio;
    private void confereEnvio() {
        if (envio == null) return;
        if (SystemClock.uptimeMillis() > pausaAte) leia();
        else { topo = null; conectando = false; }
        if (envio == null) return;
        if (conectando && SystemClock.uptimeMillis() - envio.em < 60000) { fundo.postDelayed(confere, 5000); return; }
        if (topo == Regras.Qual.ITENS && !envio.outro) { naoFoi(); return; } // continua na tela Itens: o pedido não saiu
        fecha(false);
    }

    private void fecha(boolean visto) {
        Envio x = envio;
        envio = null;
        fundo.removeCallbacks(confere);
        provavel = !visto;
        enviouEm = SystemClock.uptimeMillis();
        passo(visto ? "pedido confirmado" : "pedido dado como enviado, sem ver o Sucesso");
        registra(x.mesa, x.itens, x.hora, visto, x.inteiro);
        lembra();
        Diario.guarda(this);
    }

    /** O envio deu erro: o pedido volta a ser o que está sendo montado. */
    private void naoFoi() {
        Envio x = envio;
        envio = null;
        fundo.removeCallbacks(confere);
        passo("o envio não foi");
        if (x.outro) return;
        if (pedido.isEmpty()) pedido.addAll(x.itens);
        if (mesa.isEmpty()) poeMesa(x.mesa, SystemClock.uptimeMillis());
        pedindo = true;
        lembra();
    }

    private void registra(String m, List<String> l, java.time.LocalDateTime quando, boolean visto, boolean tudo) {
        passo("para a lista: mesa " + (m.isEmpty() ? "?" : m) + ", " + l.size() + " itens");
        tela.post(() -> { Memoria.lancou(this, m, l, quando, visto, tudo); if (Servico.agora != null) Servico.agora.redesenha(); });
    }

    private static String mesaDentro(AccessibilityNodeInfo n, int[] sobra) {
        if (n == null || sobra[0]-- <= 0) return null;
        String m = n.getText() == null ? null : Regras.mesaSozinha(n.getText().toString());
        for (int i = 0; m == null && sobra[0] > 0 && i < n.getChildCount(); i++) m = mesaDentro(filho(n, i), sobra);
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
    private void enviou(String m, long a, String como, boolean certo) {
        // recado de "Sucesso" sem o título do envio: só vale logo depois da tela Itens; pode ser da conta, com um pedido abandonado na memória
        if (!certo && envio == null && !(passouItens && (saiuItens == 0 || a - saiuItens < 15000))) return;
        if (envio != null && envio.outro && (passouItens || !pedido.isEmpty())) { fecha(false); provavel = false; enviouEm = 0; } // é a resposta do pedido seguinte: o anterior foi, e este ainda não tinha sido percebido
        if (envio != null) { passo("Sucesso pelo " + como); fecha(true); return; }
        if (provavel) { provavel = false; return; } // é a resposta atrasada de um pedido que já está na lista
        if (m.isEmpty() && !pedindo && a - enviouEm < 1500) { passo("o mesmo Sucesso, visto de novo"); limpa(); return; } // a leitura e o aviso do Android contam o mesmo recado
        List<String> l = junto();
        boolean tudo = completo();
        if (l.isEmpty() && m.isEmpty() && !pedindo) return; // um "Sucesso" de outra coisa
        if (l.isEmpty() && a - enviouEm < 5000) return; // o mesmo "Sucesso", visto de novo
        enviouEm = ultimoEnvio = a;
        passo("Sucesso pelo " + como + ", sem ver o toque em Enviar. Mesa " + (m.isEmpty() ? "?" : m) + ": " + pedido.size() + " da tela Itens" + (inteiro ? ", inteira" : "") + ", " + tocados.size() + " pelos toques");
        Diario.guarda(this);
        limpa();
        if (poeMesa("", a)) pedindo = false;
        registra(m, l, Memoria.agora(), true, tudo);
    }

    private void leia() {
        long comeco = SystemClock.uptimeMillis();
        String mesaAntes = mesa;
        synchronized (this) { fundo.removeCallbacks(le); marcada = 0; }
        Regras.Tela t = new Regras.Tela();
        String bruto = null;
        topo = null;
        conectando = false;
        try {
            for (AccessibilityNodeInfo r : raizes()) {
                List<Regras.Pedaco> l = new ArrayList<>();
                int[] conta = {TETO, 0};
                junta(r, l, conta, 0);
                if (l.isEmpty()) continue;
                Regras.Qual q = Regras.qual(l);
                if (q == Regras.Qual.ABERTAS && qual != q) { abertas.clear(); abertasDesde = Memoria.agora(); }
                boolean outra = qual != q;
                boolean passou = telaEm > comeco; // abriu outra durante a leitura: esta já não é a da frente, mas o que foi lido vale
                if (!passou) qual = topo = q;
                if (q == Regras.Qual.ITENS) saiuItens = 0; else if (passouItens && saiuItens == 0) saiuItens = comeco;
                if (outra) passo("tela " + q + ", " + (comeco - telaEm) + " ms depois de abrir");
                if (digitando && !passou && (q == Regras.Qual.SENHA || q == Regras.Qual.PRODUTOS || q == Regras.Qual.ITENS)) { digitando = false; lembra(); } // já avançou: o número está inteiro
                if (q == Regras.Qual.SENHA) { if (outra) senhaEm = comeco; if (!pedindo) { deixa(comeco); limpa(comeco); } pedindo = true; break; } // o pedido começa aqui
                bruto = texto(l);
                Memoria.lidoEm = Memoria.agora();
                List<String> ms = Regras.mesas(l);
                if ((mesa.isEmpty() || !Regras.pista(mesa).isEmpty()) && ms.size() == 1 && pedindo && (q == Regras.Qual.PRODUTOS || q == Regras.Qual.ITENS || q == Regras.Qual.OUTRA) && poeMesa(ms.get(0), comeco)) passo("mesa pelo título da tela");
                if (q == Regras.Qual.ENVIADO) { if (outra || envio != null) { boolean certo = false; for (Regras.Pedaco p : l) certo |= Regras.simples(p.texto).startsWith("envio de pedido"); enviou(mesaAntes, comeco, "texto da tela", certo); } }
                else if (q == Regras.Qual.FALHOU) { if (envio != null) naoFoi(); }
                else if (q == Regras.Qual.NUMERO) { deixa(comeco); limpa(); pedindo = false; if (!ms.isEmpty()) { digitando = comeco > avancou; poeMesa(ms.get(0), comeco); } else if (outra) poeMesa("", comeco); } // começa um pedido novo; uma leitura sem número não apaga o que já foi lido
                else if (q == Regras.Qual.ITENS && mesmosItens(l, conta[1], comeco)) { /* é a lista do pedido que acabou de ser enviado, deslizando para fora */ }
                else if (q == Regras.Qual.ITENS) { itensEm = comeco; provavel = false; itens(l, conta[1]); if (!inteiro && lidas == 0) { depressa = true; } } // abriu, mas a lista ainda não tinha sido montada
                else if (q == Regras.Qual.PRODUTOS) passouItens = false;
                else if (q == Regras.Qual.ABERTAS) {
                    passouItens = false;
                    abertas.addAll(ms);
                    List<String> todas = new ArrayList<>(abertas);
                    int total = Math.max(conta[1], todas.size());
                    boolean inteira = conta[1] > 0 && todas.size() >= conta[1];
                    if (!pedindo && comeco - tocouEm > 2500) esqueceMesa();
                    java.time.LocalDateTime desde = abertasDesde;
                    if (!ms.isEmpty()) tela.post(() -> { Memoria.abriuLista(this, todas, total, inteira, desde); if (Servico.agora != null) Servico.agora.redesenha(); });
                } else if (q == Regras.Qual.OUTRA) {
                    for (Regras.Pedaco p : l) { String x = Regras.simples(p.texto); if (x.startsWith("conectando") || x.startsWith("enviando") || x.startsWith("aguarde")) conectando = true; else if (x.equals("grupos")) passouItens = false; }
                    if (comeco - ouviu > 3000 && conectando && passouItens && (envio == null || envio.outro) && comeco - saiuItens < 3000) { passo("Conectando depois de Itens"); espera(mesa); } // não contou o toque em Enviar, mas está enviando
                    // o iMenu volta ao começo sozinho quando envia; quem desiste passa por Grupos
                    if (comeco - ouviu > 3000 && passouItens && (envio == null || envio.outro) && comeco - saiuItens < 4000 && Regras.comeco(l)) { passo("voltou ao começo depois de Itens"); espera(mesaAntes); }
                    t = Regras.entende(l, Memoria.agora());
                }
                break; // só a tela que a pessoa está vendo
            }
        } catch (RuntimeException e) { bruto = "erro: " + e; }

        long gasto = SystemClock.uptimeMillis() - comeco;
        // descansa pelo menos 3 vezes o que leu; mais que isso, a tela Itens passa sem ser vista e o pedido se perde
        proxima = SystemClock.uptimeMillis() + Math.max(INTERVALO, Math.min(3000, gasto * 3));
        proximaTela = SystemClock.uptimeMillis() + Math.max(80, gasto);
        if (depressa) { depressa = false; marca(SystemClock.uptimeMillis() + 60, true); }
        if (qual != Regras.Qual.SENHA || telaEm > comeco) for (int o : OLHADAS) if (telaEm + o > comeco) { marca(telaEm + o, true); break; } // olha de novo, mesmo sem aviso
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

    /** Do Android 13 em diante: até 50 pedaços da tela numa resposta só. Sem o "não interrompa", cada pedaço vira uma pergunta, e cada pergunta espera o aplicativo de pedidos. */
    private static final int JUNTO = AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_HYBRID | AccessibilityNodeInfo.FLAG_PREFETCH_UNINTERRUPTIBLE;
    /** O Android 13, o 15 e o 16 às vezes dão erro por dentro ao buscar os pedaços juntos (NullPointerException em AccessibilityInteractionClient). Antes isso derrubava o app no meio do pedido. */
    private static AccessibilityNodeInfo filho(AccessibilityNodeInfo n, int i) {
        if (Build.VERSION.SDK_INT >= 33) try { return n.getChild(i, JUNTO); } catch (NullPointerException e) { /* tenta do jeito simples */ }
        try { return n.getChild(i); } catch (NullPointerException e) { return null; }
    }
    private AccessibilityNodeInfo raiz() {
        if (Build.VERSION.SDK_INT >= 33) try { clearCache(); return getRootInActiveWindow(JUNTO); } catch (NullPointerException e) { /* idem */ } // clearCache: o Android guarda uma cópia da tela, que pode ser de antes do último toque
        return getRootInActiveWindow();
    }
    private static AccessibilityNodeInfo raiz(AccessibilityWindowInfo w) {
        if (Build.VERSION.SDK_INT >= 33) try { return w.getRoot(JUNTO); } catch (NullPointerException e) { /* idem */ }
        return w.getRoot();
    }

    /** As telas do aplicativo de pedidos. Primeiro a que está em uso: o Android troca essa na hora, e a lista de janelas só depois que a animação acaba. */
    private List<AccessibilityNodeInfo> raizes() {
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        // do Android 13 em diante, pede vários pedaços da tela de uma vez: menos idas e vindas
        AccessibilityNodeInfo r = raiz();
        if (r != null && r.getPackageName() != null && app.contentEquals(r.getPackageName())) { l.add(r); return l; }
        for (AccessibilityWindowInfo w : getWindows()) { // da janela de cima para a de baixo
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            r = raiz(w);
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
        for (int i = 0; i < n.getChildCount(); i++) dentro |= junta(filho(n, i), l, conta, fundura + 1);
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
