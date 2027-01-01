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
    private static final int ESPERA = 120, TELA_NOVA = 50, INTERVALO = 200, CONFERE = 4000, RESPOSTA = 12000, TETO = 1500, LENTO = 1500, PAUSA = 180000;
    static Leitor agora;
    static volatile long pausaAte;

    private final Handler tela = new Handler(Looper.getMainLooper());
    private HandlerThread linha;
    private Handler fundo;
    private volatile String app = "";
    private volatile Regras.Qual qual = Regras.Qual.OUTRA;
    private volatile String mesa = "";
    private volatile boolean pedindo; // passou pela senha: há um pedido em andamento para esta mesa
    private volatile long proxima, proximaTela, tocouEm, viuMesa, avancou;
    private final Regras.Teclas teclas = new Regras.Teclas();
    private volatile int ligeiras; // leituras com descanso curto que ainda pode fazer nesta tela
    private long marcada; // quando está marcada a próxima leitura; 0 se nenhuma
    private final java.util.Set<String> abertas = new java.util.LinkedHashSet<>(); // só na linha de leitura
    private java.time.LocalDateTime abertasDesde;
    private int lentas;
    private boolean tinhaItens;
    private final List<String> pedido = new ArrayList<>(); // o que a tela Itens mostrou; só na linha de leitura
    private final List<String> tocados = new ArrayList<>(); // os produtos em que a pessoa tocou, para quando Itens passa rápido demais; só na linha de leitura
    private boolean inteiro; // a tela Itens apareceu completa
    private long enviouEm;
    private boolean passouItens; // a última tela do pedido foi Itens; só na linha de leitura
    private boolean provavel; // o último envio foi dado como certo sem ver o "Sucesso"; se ele aparecer depois, é o mesmo pedido
    private boolean conectando;
    private volatile boolean ouveEnviar; // já contou um toque em Enviar
    private volatile boolean ouve; // o aplicativo conta ao Android em que a pessoa tocou
    private long saiuItens; // quando a tela Itens deixou de ser a da frente
    private int linhas, lidas; // da tela Itens: quantas a lista tem e quantas foram lidas de uma vez
    private Regras.Qual topo; // a tela de cima na última leitura; null se o aplicativo de pedidos não estava na frente

    /** Um pedido que já saiu da tela Itens e espera a resposta. Não se mistura com o próximo, que a pessoa já pode estar lançando. */
    private static final class Envio { String mesa; List<String> itens; boolean inteiro, outro; long em; java.time.LocalDateTime hora; }
    private Envio envio; // só na linha de leitura

    /* Para descobrir onde uma leitura falhou: só o nome do passo e a hora, nunca o que foi digitado nem o texto da tela. */
    private static final java.util.ArrayDeque<String> PASSOS = new java.util.ArrayDeque<>();
    static void passo(String s) {
        java.time.LocalTime h = Memoria.agora().toLocalTime();
        android.util.Log.i("RELOGIO", "passo " + s);
        synchronized (PASSOS) { PASSOS.addFirst(String.format("%02d:%02d:%02d.%d ", h.getHour(), h.getMinute(), h.getSecond(), h.getNano() / 100000000) + s); while (PASSOS.size() > 60) PASSOS.removeLast(); }
    }
    static String passos() { synchronized (PASSOS) { return PASSOS.isEmpty() ? "nenhum ainda" : String.join("\n", PASSOS); } }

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
        for (CharSequence t : e.getText()) if (t != null && Regras.simples(t.toString()).contains(s)) return true;
        return false;
    }
    /** O que está escrito no botão tocado. Um quadro com ícone e legenda traz vários textos: vale a palavra conhecida. */
    private static String botao(AccessibilityEvent e) {
        for (CharSequence t : e.getText()) if (t != null) { String s = Regras.simples(t.toString()); if (s.equals("pedido") || s.startsWith("enviar") || s.equals("avancar") || s.equals("+")) return s; }
        if (!e.getText().isEmpty() && e.getText().get(0) != null) return e.getText().get(0).toString();
        return e.getContentDescription() == null ? "" : e.getContentDescription().toString(); // botão que é só um desenho
    }
    /** Procurar a mesa a cada texto que muda custa caro ao aplicativo de pedidos: só quando a pessoa pode estar digitando o número. */
    private boolean podeSerNumero() {
        if (qual == Regras.Qual.SENHA || qual == Regras.Qual.ABERTAS) return false;
        return qual == Regras.Qual.NUMERO || !ouve || teclas.juntando() || mesa.isEmpty() && (qual == Regras.Qual.OUTRA || qual == Regras.Qual.ENVIADO);
    }
    private static boolean erro(AccessibilityEvent e) { for (CharSequence t : e.getText()) if (t != null && Regras.deuErro(t.toString())) return true; return false; }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (fundo == null || app.isEmpty() || e.getPackageName() == null || !app.contentEquals(e.getPackageName())) return;
        int espera = ESPERA;
        boolean telaNova = false;
        switch (e.getEventType()) {
            case AccessibilityEvent.TYPE_VIEW_CLICKED:
                boolean senha = qual == Regras.Qual.SENHA; // só procura preço, que tecla de senha não tem: quem é rápido já pode estar tocando no produto
                String um = botao(e), b = Regras.simples(um);
                if (!b.isEmpty()) {
                    boolean pediu = b.equals("pedido");
                    ouve = true;
                    if (senha && !pediu) teclas.para();
                    String m = senha && !pediu ? null : teclas.toque(um);
                    if (m != null) { mesa = m; viuMesa = avancou = SystemClock.uptimeMillis(); passo("mesa pelos toques"); }
                    // Pedido e Enviar valem mesmo com a tela da senha ainda marcada: a leitura pode estar atrasada
                    if (pediu) { pedindo = false; mesa = ""; fundo.post(this::limpa); passo("toque em Pedido"); }
                    else if (b.startsWith("enviar")) { ouveEnviar = true; AccessibilityNodeInfo n = e.getSource(); String de = mesa; fundo.post(() -> tocouEnviar(de, n)); }
                    else if (!senha && b.equals("+")) { pedindo = false; fundo.post(this::limpa); passo("toque em +"); }
                    else if (!senha && m == null && b.equals("avancar")) { AccessibilityNodeInfo n = e.getSource(); fundo.post(() -> avancouSemMesa(n)); } // os toques não deram a mesa: olha a tela que está saindo
                }
                String produto = null;
                boolean preco = false;
                for (CharSequence t : e.getText()) {
                    if (t == null) continue;
                    String s = t.toString(), m = senha ? null : Regras.mesaSozinha(s);
                    if (m != null) tocouMesa(m);
                    if (Regras.temPreco(s)) preco = true;
                    if (produto == null && !senha) produto = Regras.nome(s, false);
                }
                if (senha && preco) for (CharSequence t : e.getText()) if (t != null && produto == null) produto = Regras.nome(t.toString(), false);
                if (qual == Regras.Qual.ABERTAS && SystemClock.uptimeMillis() - tocouEm > 300) { // a linha tocada veio sem texto: procura dentro dela
                    String m = mesaDentro(e.getSource(), new int[]{40});
                    if (m != null) tocouMesa(m);
                }
                if (qual == Regras.Qual.PRODUTOS && produto == null) { // a linha tocada veio sem texto: procura dentro dela
                    List<Regras.Pedaco> l = new ArrayList<>();
                    junta(e.getSource(), l, new int[]{12, 0}, 0);
                    for (Regras.Pedaco p : l) { preco |= Regras.temPreco(p.texto); if (produto == null) produto = Regras.nome(p.texto, false); }
                }
                if (qual == Regras.Qual.PRODUTOS && produto != null && Regras.prato(produto)) preco = true; // na tela Produtos, nome de prato já basta
                // linha com nome e preço: é um produto. Não espera a leitura da tela Produtos, nem o recado "Item adicionado!", que atrasa quando há outro na frente
                if (qual != Regras.Qual.ABERTAS && qual != Regras.Qual.ITENS && preco && produto != null) { String p = Regras.legivel(produto); fundo.post(() -> tocados.add(p)); passo("toque em produto"); }
                if (senha) return;
                espera = TELA_NOVA; // um toque quase sempre troca de tela, mesmo quando o aplicativo não avisa
                telaNova = true;
                break;
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                if (tem(e, "sucesso") && !erro(e) && (tem(e, "envio de pedido") || e.getText().size() <= 3)) { String m = mesa; boolean certo = tem(e, "envio de pedido"); passo("Sucesso pelo aviso"); qual = Regras.Qual.ENVIADO; fundo.post(() -> enviou(m, certo)); return; } // a mesa deste instante: quem é rápido já vai começar outra
                espera = TELA_NOVA;
                telaNova = true;
                break;
            case AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:
                // quem digita rápido sai da tela antes da leitura: pega "Mesa 22" na hora em que o texto muda
                if (podeSerNumero() && (qual == Regras.Qual.NUMERO || (e.getContentChangeTypes() & AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT) != 0) && SystemClock.uptimeMillis() > pausaAte) {
                    String m = mesaDentro(e.getSource(), new int[]{40});
                    if (m != null && SystemClock.uptimeMillis() - avancou > 500) { mesa = m; viuMesa = SystemClock.uptimeMillis(); }
                }
                break;
            case AccessibilityEvent.TYPE_VIEW_SCROLLED:
                if (qual == Regras.Qual.PRODUTOS) return; // rolar o cardápio não traz nada: menos trabalho para o aplicativo de pedidos
                break;
            default:
        }
        marca(espera, telaNova);
    }

    /** Marca a leitura. Uma tela nova nunca espera mais por causa dos avisos que vêm logo depois dela. */
    private synchronized void marca(int espera, boolean telaNova) {
        long a = SystemClock.uptimeMillis();
        if (telaNova) ligeiras = 2;
        long quando = Math.max(a + espera, Math.max(ligeiras > 0 ? proximaTela : proxima, pausaAte));
        if (marcada != 0 && marcada <= quando) return; // já vai ler antes disso
        fundo.removeCallbacks(le);
        marcada = quando;
        fundo.postAtTime(le, quando);
    }

    /** Conta ou Mapa de mesas, a mesa, "+" e a senha: é outro jeito de começar um pedido, sem digitar o número. */
    private void tocouMesa(String m) {
        mesa = m;
        tocouEm = SystemClock.uptimeMillis();
        pedindo = false;
        fundo.post(this::limpa); // itens de um pedido abandonado não passam para esta mesa
    }

    private void limpa() { pedido.clear(); tocados.clear(); inteiro = passouItens = false; saiuItens = 0; linhas = lidas = 0; if (envio != null) envio.outro = true; }

    /** A tela em que está este botão, mesmo que ela já esteja deslizando para fora. Devolve quantas linhas tem a maior lista. */
    private static int telaDe(AccessibilityNodeInfo n, List<Regras.Pedaco> l) {
        if (n == null) return 0;
        AccessibilityWindowInfo w = n.getWindow();
        AccessibilityNodeInfo r = w == null ? null : w.getRoot();
        if (r == null) { r = n; for (int i = 0; i < 40; i++) { AccessibilityNodeInfo p = r.getParent(); if (p == null) break; r = p; } }
        int[] conta = {TETO, 0};
        junta(r, l, conta, 0);
        return conta[1];
    }

    private void avancouSemMesa(AccessibilityNodeInfo n) {
        if (!mesa.isEmpty()) return;
        List<Regras.Pedaco> l = new ArrayList<>();
        try { telaDe(n, l); } catch (RuntimeException e) { return; }
        List<String> ms = Regras.mesas(l);
        if (Regras.qual(l) != Regras.Qual.NUMERO || ms.isEmpty() || !mesa.isEmpty()) return;
        mesa = ms.get(0);
        viuMesa = SystemClock.uptimeMillis();
        passo("mesa pela tela que saía");
    }

    /** A tela Itens, na frente ou deslizando para fora. */
    private void itens(List<Regras.Pedaco> l, int quantas) {
        List<String> i = Regras.itensDoPedido(l, Memoria.agora());
        int q = Regras.quantidades(l);
        linhas = Math.max(linhas, quantas);
        lidas = Math.max(lidas, q);
        passouItens = true;
        if (!i.isEmpty() && quantas <= q) { pedido.clear(); pedido.addAll(i); inteiro = true; } // lista inteira na tela: ela é a certa
        else { inteiro = false; for (String n : i) if (!pedido.contains(n)) pedido.add(n); }
    }

    /** Tocaram em Enviar. Guarda o pedido já: o "Sucesso" só confirma. */
    private void tocouEnviar(String m, AccessibilityNodeInfo n) {
        if (!inteiro) try {
            List<Regras.Pedaco> l = new ArrayList<>();
            int q = telaDe(n, l);
            if (Regras.qual(l) == Regras.Qual.ITENS) { itens(l, q); passo("itens pela tela que saía"); }
        } catch (RuntimeException e) { /* a tela já sumiu: ficam os toques */ }
        passo("toque em Enviar");
        if (envio != null && !envio.outro) { // tocou de novo no mesmo pedido
            List<String> l = junto();
            if (!l.isEmpty()) { envio.itens = l; envio.inteiro = completo(); }
            return;
        }
        espera(m.isEmpty() && !pedindoOutro() ? mesa : m);
    }
    private boolean pedindoOutro() { return teclas.juntando(); }

    private List<String> junto() {
        List<String> l = new ArrayList<>(pedido);
        if (!inteiro) for (String p : tocados) { boolean ja = false; for (String x : l) ja |= Regras.mesmoPrato(x, p); if (!ja) l.add(p); }
        return l;
    }
    /** Lista comprida, da qual só uma parte apareceu, e sem os toques nos produtos para completar. */
    private boolean completo() { return inteiro || linhas <= lidas || !tocados.isEmpty(); }

    private void espera(String m) {
        if (envio != null) fecha(false); // já enviou outro: o anterior foi
        Envio x = new Envio();
        x.mesa = m; x.itens = junto(); x.inteiro = completo(); x.em = SystemClock.uptimeMillis(); x.hora = Memoria.agora();
        limpa();
        if (mesa.equals(m)) { mesa = ""; pedindo = false; }
        provavel = false;
        envio = x;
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
    }

    /** O envio deu erro: o pedido volta a ser o que está sendo montado. */
    private void naoFoi() {
        Envio x = envio;
        envio = null;
        fundo.removeCallbacks(confere);
        passo("o envio não foi");
        if (x.outro) return;
        if (pedido.isEmpty()) pedido.addAll(x.itens);
        if (mesa.isEmpty()) mesa = x.mesa;
        pedindo = true;
    }

    private void registra(String m, List<String> l, java.time.LocalDateTime quando, boolean visto, boolean tudo) {
        tela.post(() -> { Memoria.lancou(this, m, l, quando, visto, tudo); if (Servico.agora != null) Servico.agora.redesenha(); });
    }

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
    private void enviou(String m, boolean certo) {
        // recado de "Sucesso" sem o título do envio: só vale logo depois da tela Itens; pode ser da conta, com um pedido abandonado na memória
        if (!certo && envio == null && !(passouItens && (saiuItens == 0 || SystemClock.uptimeMillis() - saiuItens < 15000))) return;
        if (envio != null) { fecha(true); return; }
        if (provavel) { provavel = false; return; } // é a resposta atrasada de um pedido que já está na lista
        long a = SystemClock.uptimeMillis();
        List<String> l = junto();
        boolean tudo = completo();
        if (l.isEmpty() && m.isEmpty() && !pedindo) return; // um "Sucesso" de outra coisa
        if (l.isEmpty() && a - enviouEm < 5000) return; // o mesmo "Sucesso", visto de novo
        enviouEm = a;
        limpa();
        if (mesa.equals(m)) { mesa = ""; pedindo = false; }
        passo("pedido confirmado, sem ver o toque em Enviar");
        registra(m, l, Memoria.agora(), true, tudo);
    }

    private void leia() {
        long comeco = SystemClock.uptimeMillis();
        synchronized (this) { fundo.removeCallbacks(le); marcada = 0; if (ligeiras > 0) ligeiras--; }
        Regras.Tela t = new Regras.Tela();
        String bruto = null;
        topo = null;
        conectando = false;
        try {
            for (AccessibilityWindowInfo w : getWindows()) { // da janela de cima para a de baixo
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                // do Android 13 em diante, pede vários pedaços da tela de uma vez: menos idas e vindas
                AccessibilityNodeInfo r = Build.VERSION.SDK_INT >= 33 ? w.getRoot(AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_HYBRID) : w.getRoot();
                if (r == null || r.getPackageName() == null || !app.contentEquals(r.getPackageName())) continue;
                List<Regras.Pedaco> l = new ArrayList<>();
                int[] conta = {TETO, 0};
                junta(r, l, conta, 0);
                if (l.isEmpty()) continue;
                Regras.Qual q = Regras.qual(l);
                if (topo != null) { // a tela de baixo ainda aparece enquanto a nova desliza por cima: pega o que passou rápido demais
                    if (q == Regras.Qual.ITENS && !inteiro) { itens(l, conta[1]); passo("itens pela tela de baixo"); }
                    else if (q == Regras.Qual.NUMERO && mesa.isEmpty() && !Regras.mesas(l).isEmpty()) { mesa = Regras.mesas(l).get(0); viuMesa = SystemClock.uptimeMillis(); passo("mesa pela tela de baixo"); }
                    break;
                }
                topo = q;
                if (q == Regras.Qual.ITENS) saiuItens = 0; else if (passouItens && saiuItens == 0) saiuItens = comeco;
                if (qual != q) passo("tela " + q);
                if (q == Regras.Qual.ABERTAS && qual != q) { abertas.clear(); abertasDesde = Memoria.agora(); }
                boolean outra = qual != q;
                qual = q;
                if (q == Regras.Qual.SENHA) { if (!pedindo) limpa(); pedindo = true; if (mesa.isEmpty()) continue; break; } // o pedido começa aqui
                bruto = texto(l);
                Memoria.lidoEm = Memoria.agora();
                List<String> ms = Regras.mesas(l);
                if (!mesa.isEmpty() || ms.size() != 1 || !pedindo) { /* já se sabe a mesa, ou esta tela não diz */ }
                else if (q == Regras.Qual.PRODUTOS || q == Regras.Qual.ITENS || q == Regras.Qual.OUTRA) { mesa = ms.get(0); viuMesa = comeco; passo("mesa pelo título da tela"); }
                if (q == Regras.Qual.ENVIADO) { if (outra || envio != null) { boolean certo = false; for (Regras.Pedaco p : l) certo |= Regras.simples(p.texto).startsWith("envio de pedido"); enviou(mesa, certo); } }
                else if (q == Regras.Qual.FALHOU) { if (envio != null) naoFoi(); }
                else if (q == Regras.Qual.NUMERO) { limpa(); pedindo = false; if (viuMesa < comeco) mesa = ms.isEmpty() ? "" : ms.get(0); } // começa um pedido novo
                else if (q == Regras.Qual.ITENS) { provavel = false; itens(l, conta[1]); }
                else if (q == Regras.Qual.PRODUTOS) passouItens = false;
                else if (q == Regras.Qual.ABERTAS) {
                    passouItens = false;
                    abertas.addAll(ms);
                    List<String> todas = new ArrayList<>(abertas);
                    int total = Math.max(conta[1], todas.size());
                    boolean inteira = conta[1] > 0 && todas.size() >= conta[1];
                    if (!pedindo && comeco - tocouEm > 2500) mesa = "";
                    java.time.LocalDateTime desde = abertasDesde;
                    if (!ms.isEmpty()) tela.post(() -> { Memoria.abriuLista(this, todas, total, inteira, desde); if (Servico.agora != null) Servico.agora.redesenha(); });
                } else if (q == Regras.Qual.OUTRA) {
                    for (Regras.Pedaco p : l) { String s = Regras.simples(p.texto); if ((s.startsWith("conectando") || s.startsWith("enviando") || s.startsWith("aguarde"))) conectando = true; else if (s.equals("grupos")) passouItens = false; }
                    if (!ouveEnviar && conectando && passouItens && envio == null && comeco - saiuItens < 3000) { passo("Conectando depois de Itens"); espera(mesa); } // não contou o toque em Enviar, mas está enviando
                    t = Regras.entende(l, Memoria.agora());
                }
                if (envio != null || q == Regras.Qual.ENVIADO || q == Regras.Qual.FALHOU || inteiro && !mesa.isEmpty()) break; // só a tela que a pessoa está vendo
            }
        } catch (RuntimeException e) { bruto = "erro: " + e; }

        long gasto = SystemClock.uptimeMillis() - comeco;
        // descansa pelo menos 3 vezes o que leu; mais que isso, a tela Itens passa sem ser vista e o pedido se perde
        proxima = SystemClock.uptimeMillis() + Math.max(INTERVALO, Math.min(3000, gasto * 3));
        proximaTela = SystemClock.uptimeMillis() + Math.max(80, gasto);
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
