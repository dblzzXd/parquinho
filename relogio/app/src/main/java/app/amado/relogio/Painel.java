package app.amado.relogio;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.GridLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A janelinha do analista: uma linha por prato. O número da mesa fica branco no tempo, amarelo perto do limite e vermelho quando passou. A do salão nasce do relógio; a da mesa fica embaixo e pode ser arrastada pelo título. Com "ajustes", fica dentro do aplicativo (MainActivity), sem janela. */
final class Painel {
    private final Context c;
    private final WindowManager wm;
    private final WindowManager.LayoutParams lugar;
    private final Ilha ilha;
    private final LinearLayout caixa, lista;
    private final Numero hora;
    private final ScrollView rolo;
    private final TextView titulo, resumo;
    private boolean aberto, verFora, doSalao;
    private int painelY;
    private String assinatura = "", tocado = "";
    private String consulta = ""; // a mesa do relatório
    private boolean numeros; // os números das mesas à mostra, para tocar
    private String mudando = "", para = ""; // a mesa que vai mudar de lugar, e para onde, se lá também há pratos
    private final boolean dentro;
    private LocalDateTime escolhendo; // o pedido sem mesa com as mesas à mostra
    private int vermelhos;

    Painel(Context c, Runnable ajustes) {
        this.c = c;
        dentro = ajustes != null;
        wm = c.getSystemService(WindowManager.class);
        caixa = new LinearLayout(c);
        caixa.setOrientation(LinearLayout.VERTICAL);
        caixa.setPadding(dp(22), dp(24), dp(22), dp(24));
        if (!dentro) caixa.setLayoutParams(new ViewGroup.LayoutParams(largura(), -2));

        LinearLayout topo = new LinearLayout(c);
        topo.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout nomes = new LinearLayout(c);
        nomes.setOrientation(LinearLayout.VERTICAL);
        titulo = texto(30, Color.WHITE, true);
        hora = new Numero(c, Color.WHITE, dp(34));
        resumo = texto(17, CINZA, false);
        resumo.setLineSpacing(dp(3), 1);
        nomes.setPadding(dp(12), dp(6), 0, dp(6));
        nomes.addView(hora, new LinearLayout.LayoutParams(-2, -2));
        nomes.addView(titulo);
        nomes.addView(resumo, abaixo(dp(12)));
        topo.addView(nomes, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = dentro ? botao("Ajustes", v -> ajustes.run()) : botao("✕", v -> fechaPessoa());
        if (!dentro) x.setContentDescription("Fechar");
        LinearLayout.LayoutParams lx = margem(dp(8));
        lx.gravity = Gravity.TOP;
        topo.addView(x, lx);
        caixa.addView(topo);

        lista = new LinearLayout(c);
        lista.setOrientation(LinearLayout.VERTICAL);
        rolo = new ScrollView(c) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, dentro ? h : MeasureSpec.makeMeasureSpec((int) (getResources().getDisplayMetrics().heightPixels * .6f), MeasureSpec.AT_MOST)); }
        };
        rolo.addView(lista);
        rolo.setVerticalFadingEdgeEnabled(true); // a lista some aos poucos embaixo, em vez de terminar num corte
        rolo.setFadingEdgeLength(dp(44));
        rolo.setVerticalScrollBarEnabled(false);
        caixa.addView(rolo, dentro ? new LinearLayout.LayoutParams(-1, 0, 1) : new LinearLayout.LayoutParams(-1, -2));
        if (dentro) { caixa.setPadding(0, 0, 0, 0); topo.setPadding(dp(22), 0, dp(22), 0); rolo.setPadding(dp(22), 0, dp(22), dp(24)); rolo.setClipToPadding(false); lugar = null; ilha = null; return; }

        lugar = new WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
        lugar.gravity = Gravity.TOP | Gravity.START;
        lugar.windowAnimations = 0;
        lugar.setTitle("Analista dos pratos");
        painelY = Ajustes.de(c).getInt("painelY", dp(84)); // a da mesa fica embaixo, acima dos botões do aplicativo de pedidos
        ilha = new Ilha(c, wm, lugar);
        ilha.camada(caixa);
        arrasta(topo);
    }

    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics())); }
    private static LinearLayout.LayoutParams margem(int esq) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.leftMargin = esq; return p; }

    private TextView texto(int sp, int cor, boolean forte) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(cor);
        t.setTypeface(Ajustes.letra(c, forte));
        t.setIncludeFontPadding(false);
        return t;
    }

    private TextView botao(String s, View.OnClickListener f) {
        TextView b = texto(18, Color.WHITE, true);
        b.setText(s);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(56));
        b.setMinWidth(dp(56));
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setBackground(redondo(ESCURO, 28));
        Ilha.afunda(b);
        b.setClickable(true);
        b.setOnClickListener(f);
        return b;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void arrasta(View v) {
        float[] de = new float[2];
        boolean[] andou = new boolean[1];
        v.setOnTouchListener((x, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { de[0] = e.getRawY(); de[1] = painelY; andou[0] = false; }
            else if (a == MotionEvent.ACTION_MOVE) {
                if (!andou[0] && Math.abs(e.getRawY() - de[0]) < ViewConfiguration.get(c).getScaledTouchSlop()) return true;
                andou[0] = true;
                if (doSalao) return true;
                painelY = Math.max(0, Math.min(Math.round(de[1] + de[0] - e.getRawY()), c.getResources().getDisplayMetrics().heightPixels - ilha.destinoH()));
                ilha.segue(ilha.destinoX(), c.getResources().getDisplayMetrics().heightPixels - ilha.destinoH() - painelY);
            } else if (a == MotionEvent.ACTION_UP) {
                if (!andou[0]) { if (doSalao) fechaPessoa(); } // tocar no relógio de novo fecha
                else if (!doSalao) Ajustes.de(c).edit().putInt("painelY", painelY).apply();
            }
            return true;
        });
    }

    View vista() { return caixa; }
    boolean aberto() { return aberto; }
    /** A lista do salão está aberta. */
    boolean salao() { return aberto && doSalao; }

    /** A lista volta a ser relógio; a da mesa desce. */
    void fecha() {
        solta(false);
        if (aberto && !dentro) {
            aberto = false;
            Ilha r = Servico.agora == null ? null : Servico.agora.ilha();
            if (doSalao && r != null) ilha.volta(r); else ilha.larga();
        } else aberto = false;
        assinatura = ""; verFora = false; tocado = ""; escolhendo = null; consulta = ""; numeros = false; mudando = ""; para = "";
    }
    boolean consultando() { return !consulta.isEmpty() || numeros; }
    void consulta(String m) { consulta = m; numeros = m.isEmpty(); }
    void larga() { solta(false); aberto = false; ilha.larga(); }
    private void fechaPessoa() {
        if (Servico.agora == null) { fecha(); return; }
        if (doSalao) Servico.agora.tocou(); else { Servico.agora.fechouPainel(); fecha(); }
    }

    private void redesenha() { if (Servico.agora != null) Servico.agora.redesenha(); else if (dentro) mostraSalao(); }

    /** A mesa aberta na Detalhada. */
    void mostraMesa() {
        LocalDateTime a = Memoria.agora();
        List<Regras.Item> l = Memoria.daTela(c);
        l.sort(Regras.urgencia(a));
        monta(false, Memoria.lugar(Memoria.mesa), "", l, Memoria.foraDaConta(c));
    }

    /** Tudo o que o tablet sabe do salão. */
    void mostraSalao() {
        if (!consulta.isEmpty()) { monta(true, Memoria.lugar(consulta), "", Memoria.daMesa(c, consulta), new ArrayList<>()); return; }
        String parada = Leitor.parada(c), falta = Memoria.falta(c);
        int q = Ajustes.pracas(c);
        monta(true, "Salão", (q == 0 ? "" : "Só " + Regras.pracas(q) + ". ") + Memoria.movimento(c) + ".\n" + Rede.estado(c) + (parada.isEmpty() ? "" : "\n" + parada) + (falta.isEmpty() ? "" : "\n" + falta), Memoria.pratos(c), Memoria.foraDoSalao(c));
    }

    /** Mudar mesa, ordem e o que conta é só no tablet do gerente; no do garçom a lista é para olhar. */
    private boolean gerente() { return Ajustes.flutua(c); }

    private void monta(boolean salao, String nome, String sub, List<Regras.Item> itens, List<Regras.Item> fora) {
        if (puxada != null) return; // a pessoa está arrastando: a lista espera
        LocalDateTime a = Memoria.agora();
        boolean mexe = gerente(), muda = salao && mexe && !mudando.isEmpty();
        StringBuilder s = new StringBuilder(nome).append(salao ? a.getHour() * 60 + a.getMinute() : 0).append(sub).append(verFora).append(tocado).append(escolhendo).append(consulta).append(numeros).append(Ajustes.voz(c)).append(mudando).append('>').append(para).append(mexe).append(Memoria.temOrdem()).append(fora.size());
        for (Regras.Item i : itens) s.append('\n').append(Memoria.rotulo(c, i)).append(i.chave()).append(i.minutos(a)).append(' ').append(Regras.limite(i));
        if (aberto && assinatura.contentEquals(s)) return; // nada mudou: não mexe na rolagem
        assinatura = s.toString();
        if (aberto && salao != doSalao) { aberto = false; ilha.larga(); }
        doSalao = salao;
        titulo.setText(nome);
        boolean relat = salao && !consulta.isEmpty();
        titulo.setVisibility(salao && !relat ? View.GONE : View.VISIBLE);
        hora.setVisibility(salao && !relat ? View.VISIBLE : View.GONE);
        hora.mostra(String.format("%02d:%02d", a.getHour(), a.getMinute()));
        Map<String, Integer> antes = new HashMap<>(); // onde cada prato estava, para ele deslizar até o lugar novo
        if (aberto) for (int i = 0; i < lista.getChildCount(); i++) { View x = lista.getChildAt(i); if (x.getTag() != null) antes.put((String) x.getTag(), Math.round(x.getTop() + x.getTranslationY())); }
        resumo.setText(itens.isEmpty() ? (sub.isEmpty() ? "" : sub + "\n") + "Nenhum prato na lista." : sub);
        resumo.setVisibility(resumo.length() == 0 ? View.GONE : View.VISIBLE);
        lista.removeAllViews();
        linhas.clear();
        naLista.clear();
        if (muda) lista.addView(mudaMesa(), abaixo(dp(8))); else if (salao) perguntas();
        Map<LocalDateTime, Integer> semMesa = new java.util.TreeMap<>();
        if (salao && !muda) for (Regras.Item i : itens) if (i.mesa.isEmpty()) semMesa.merge(i.hora, 1, Integer::sum);
        for (Map.Entry<LocalDateTime, Integer> e : semMesa.entrySet()) lista.addView(qualMesa(e.getKey(), e.getValue()), abaixo(dp(8)));
        if (!muda) for (Regras.Item i : itens) { View x = linha(i, a); linhas.add(x); naLista.add(i); lista.addView(x, abaixo(dp(8))); }
        if (salao && mexe && !muda && consulta.isEmpty() && Memoria.temOrdem()) lista.addView(botao("Voltar à ordem normal", v -> { Memoria.ordemNormal(c); redesenha(); }), abaixo(dp(14)));
        if (!fora.isEmpty() && mexe && !muda) {
            TextView b = botao(verFora ? "Esconder" : fora.size() + (fora.size() == 1 ? " item fora da conta: ver" : " itens fora da conta: ver"), v -> { verFora = !verFora; redesenha(); });
            lista.addView(b, abaixo(dp(14)));
            if (verFora) for (Regras.Item i : fora) {
                LinearLayout l = new LinearLayout(c);
                l.setGravity(Gravity.CENTER_VERTICAL);
                TextView t = texto(20, Color.WHITE, false);
                t.setText(Regras.naTela(i.nome));
                l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                l.addView(botao("Contar", v -> { Ajustes.trocaTipo(c, i.nome); redesenha(); }), margem(dp(10)));
                lista.addView(l, abaixo(dp(8)));
            }
        }
        int v = 0;
        for (Regras.Item i : itens) if (Regras.cor(i.minutos(a), Regras.limite(i)) == Regras.VERMELHO) v++;
        if (!aberto || v > vermelhos || muda) { rolo.scrollTo(0, 0); rolo.post(() -> rolo.scrollTo(0, 0)); } // ao abrir, ou se mais um atrasou, mostra o começo
        vermelhos = v;
        if (!dentro) caixa.getLayoutParams().width = largura();
        forma();
        if (!antes.isEmpty()) desliza(antes);
        if (!tocado.isEmpty()) rolo.post(() -> { // os botões do prato tocado não podem ficar escondidos embaixo
            for (int k = 0; k < lista.getChildCount(); k++) {
                View x = lista.getChildAt(k);
                int sobra = x.getBottom() + dp(50) - rolo.getScrollY() - rolo.getHeight();
                if (tocado.equals(x.getTag()) && sobra > 0) rolo.smoothScrollBy(0, sobra);
            }
        });
    }

    /** Pedido lido sem a mesa: o palpite num botão só e, se não for, todas as mesas. */
    private View qualMesa(LocalDateTime hora, int quantos) {
        String p = Memoria.palpite(c, hora), pista = Memoria.pista(hora);
        boolean abre = hora.equals(escolhendo);
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(18), dp(16), dp(18), dp(18));
        GradientDrawable g = redondo(Color.BLACK, 26);
        g.setStroke(dp(2), 0xFF6E6E6E);
        l.setBackground(g);
        TextView t = texto(21, Color.WHITE, true);
        boolean sozinho = !p.isEmpty() && Memoria.sabe(c);
        t.setText(String.format(sozinho ? "O pedido das %02d:%02d vai para a mesa " + p : "De que mesa é o pedido das %02d:%02d?", hora.getHour(), hora.getMinute()));
        l.addView(t);
        TextView d = texto(17, CINZA, false);
        d.setText((quantos == 1 ? "1 prato" : quantos + " pratos") + (pista.isEmpty() ? ". Não deu para ler o número." : ". Só deu para ler o começo: " + pista + ".") + (sozinho ? " Se não for, toque em É outra." : ""));
        d.setPadding(0, dp(5), 0, 0);
        l.addView(d);
        LinearLayout b = new LinearLayout(c);
        if (!p.isEmpty()) {
            TextView s = botao("É a mesa " + p, v -> disse(hora, p));
            s.setTextColor(Color.BLACK);
            s.setBackground(redondo(Color.WHITE, 28));
            LinearLayout.LayoutParams m = new LinearLayout.LayoutParams(0, -2, 1);
            m.rightMargin = dp(10);
            b.addView(s, m);
        }
        b.addView(botao(abre ? "Fechar" : p.isEmpty() ? "Escolher a mesa" : "É outra", v -> { escolhendo = abre ? null : hora; redesenha(); }), new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(b, abaixo(dp(14)));
        if (abre) {
            List<String> ms = new ArrayList<>();
            for (String m : Regras.todas()) if (!pista.isEmpty() && m.startsWith(pista)) ms.add(m); // as que combinam com o que foi lido, primeiro
            for (String m : Regras.todas()) if (!ms.contains(m)) ms.add(m);
            l.addView(teclado(ms, m -> disse(hora, m)), abaixo(dp(12)));
        }
        return l;
    }
    /** Falar (só no tablet em que foi ligado) e Ver mesa. */
    private void perguntas() {
        LinearLayout b = new LinearLayout(c);
        if (!consulta.isEmpty()) b.addView(botao("Ver todos os pratos", v -> { consulta = ""; numeros = false; redesenha(); }), new LinearLayout.LayoutParams(0, -2, 1));
        else b.addView(botao(numeros ? "Fechar os números" : "Ver mesa", v -> { numeros = !numeros; redesenha(); }), new LinearLayout.LayoutParams(0, -2, 1));
        if (gerente() && Ajustes.voz(c)) {
            LinearLayout.LayoutParams m = new LinearLayout.LayoutParams(0, -2, 1);
            m.leftMargin = dp(10);
            TextView f = botao("Falar", v -> { if (!dentro) fecha(); redesenha(); VozActivity.abre(c); });
            f.setTextColor(Color.BLACK);
            f.setBackground(redondo(Color.WHITE, 28));
            b.addView(f, m);
        }
        lista.addView(b, abaixo(dp(8)));
        if (numeros) lista.addView(teclado(Regras.todas(), m -> { consulta(m); redesenha(); }), abaixo(dp(10)));
    }
    private GridLayout teclado(List<String> ms, java.util.function.Consumer<String> f) {
        GridLayout q = new GridLayout(c);
        q.setColumnCount(6);
        for (String m : ms) {
            TextView x = botao(m, v -> f.accept(m));
            x.setTextSize(22);
            x.setPadding(0, 0, 0, 0);
            x.setContentDescription("Mesa " + m);
            GridLayout.LayoutParams k = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            k.width = 0;
            k.setMargins(dp(4), dp(4), dp(4), dp(4));
            q.addView(x, k);
        }
        return q;
    }
    private void disse(LocalDateTime hora, String m) { escolhendo = null; Memoria.disseMesa(c, hora, m); redesenha(); }

    /** Mesa, prato e tempo. Tocar na linha mostra o botão que tira só este prato desta mesa. */
    private View linha(Regras.Item i, LocalDateTime a) {
        long m = i.minutos(a);
        int lim = Regras.limite(i), q = Regras.cor(m, lim), fundo = Ajustes.FUNDO[q], letra = Ajustes.LETRA[q];
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setMinimumHeight(dp(84));
        l.setPadding(dp(6), dp(4), dp(10), dp(4));

        LinearLayout mesa = new LinearLayout(c); // a cor do prato fica aqui; todas com a mesma largura, para os nomes ficarem alinhados
        mesa.setGravity(Gravity.CENTER);
        mesa.setBackground(redondo(fundo, 22));
        Numero n = new Numero(c, letra, dp(42));
        n.mostra(Memoria.rotulo(c, i));
        mesa.addView(n);
        LinearLayout.LayoutParams lm = new LinearLayout.LayoutParams(dp(104), dp(74));
        lm.rightMargin = dp(20);
        l.addView(mesa, lm);

        LinearLayout meio = new LinearLayout(c);
        meio.setOrientation(LinearLayout.VERTICAL);
        TextView nome = texto(23, Color.WHITE, true), diz = texto(17, CINZA, false);
        nome.setText(Regras.naTela(i.nome));
        nome.setMaxLines(2);
        nome.setEllipsize(TextUtils.TruncateAt.END);
        diz.setText(doSalao && !consulta.isEmpty() ? Regras.relatorio(i, m) : Regras.situacao(m, lim) + (i.mesa.isEmpty() ? (doSalao ? ". Diga a mesa no começo da lista" : ". Abra a Detalhada da mesa") : ""));
        diz.setPadding(0, dp(5), 0, 0);
        meio.addView(nome);
        meio.addView(diz);
        l.addView(meio, new LinearLayout.LayoutParams(0, -2, 1));

        Numero t = new Numero(c, Color.WHITE, dp(31));
        t.mostra(Regras.tempo(m));
        l.addView(t, margem(dp(14)));

        LinearLayout tudo = new LinearLayout(c);
        tudo.setOrientation(LinearLayout.VERTICAL);
        tudo.setTag(i.chave());
        tudo.addView(l, new LinearLayout.LayoutParams(-1, -2));
        if (!gerente()) return tudo;
        if (tocado.equals(i.chave())) {
            LinearLayout b = new LinearLayout(c);
            if (doSalao && !i.mesa.isEmpty()) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
                p.rightMargin = dp(10);
                b.addView(botao("Mudar de mesa", v -> { mudando = i.mesa; para = ""; tocado = ""; redesenha(); }), p);
            }
            boolean principal = Regras.prato(i.nome); // o que a pessoa mandou contar, mas não é prato principal, volta a não contar
            b.addView(botao(principal ? "Tirar da lista" : "Não contar", v -> { tocado = ""; if (principal) Memoria.tira(c, i); else Ajustes.trocaTipo(c, i.nome); redesenha(); }), new LinearLayout.LayoutParams(0, -2, 1));
            tudo.addView(b, abaixo(dp(8)));
        }
        l.setOnClickListener(v -> { tocado = tocado.equals(i.chave()) ? "" : i.chave(); redesenha(); });
        if (doSalao && consulta.isEmpty() && !i.mesa.isEmpty()) arrastavel(l, tudo);
        return tudo;
    }

    /* ---------- segurar e arrastar uma mesa ---------- */
    private final List<View> linhas = new ArrayList<>();
    private final List<Regras.Item> naLista = new ArrayList<>();
    private View puxada;
    private int qual, cai, rolou;
    private float dedo, pegou;
    private final Runnable sobe = new Runnable() { // com o dedo perto da borda, a lista anda sozinha
        @Override public void run() {
            if (puxada == null) return;
            int[] o = new int[2];
            rolo.getLocationOnScreen(o);
            int anda = dedo < o[1] + dp(70) ? -dp(9) : dedo > o[1] + rolo.getHeight() - dp(70) ? dp(9) : 0;
            if (anda != 0) { rolo.scrollBy(0, anda); leva(); }
            rolo.postDelayed(this, 16);
        }
    };

    @SuppressLint("ClickableViewAccessibility")
    private void arrastavel(View l, View tudo) {
        l.setOnTouchListener((v, e) -> {
            dedo = e.getRawY();
            if (puxada != tudo) return false; // ainda pode ser um toque ou a rolagem
            int q = e.getActionMasked();
            if (q == MotionEvent.ACTION_MOVE) leva(); else if (q == MotionEvent.ACTION_UP) solta(true); else if (q == MotionEvent.ACTION_CANCEL) { solta(false); redesenha(); }
            return true;
        });
        l.setOnLongClickListener(v -> {
            int k = linhas.indexOf(tudo);
            if (k < 0 || puxada != null) return false;
            puxada = tudo;
            qual = cai = k;
            pegou = dedo;
            rolou = rolo.getScrollY();
            rolo.requestDisallowInterceptTouchEvent(true);
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            tudo.setBackground(redondo(ESCURO, 22));
            tudo.setTranslationZ(dp(10));
            for (int i = 0; i < linhas.size(); i++) if (i != k && naLista.get(i).mesa.equals(naLista.get(k).mesa)) linhas.get(i).setAlpha(.35f); // os outros pratos da mesa vão junto
            rolo.post(sobe);
            return true;
        });
    }

    /** A linha segue o dedo, e as outras abrem espaço onde ela vai cair. */
    private void leva() {
        puxada.setTranslationY(dedo - pegou + rolo.getScrollY() - rolou);
        float meio = puxada.getTop() + puxada.getTranslationY() + puxada.getHeight() / 2f;
        cai = linhas.size();
        for (int i = 0; i < linhas.size(); i++) if (i != qual && linhas.get(i).getTop() + linhas.get(i).getHeight() / 2f > meio) { cai = i; break; }
        int alto = puxada.getHeight() + dp(8);
        for (int i = 0; i < linhas.size(); i++) if (i != qual) {
            float y = i < qual && i >= cai ? alto : i > qual && i < cai ? -alto : 0;
            View x = linhas.get(i);
            if (x.getTranslationY() != y) x.animate().translationY(y).setDuration(160).start();
        }
    }

    private void solta(boolean vale) {
        if (puxada == null) return;
        View x = puxada;
        puxada = null;
        rolo.removeCallbacks(sobe);
        assinatura = "";
        for (View l : linhas) l.animate().cancel();
        x.setPressed(false);
        if (!vale) return;
        String mesa = naLista.get(qual).mesa;
        if (cai != qual && cai != qual + 1) {
            int k = cai;
            while (k < naLista.size() && naLista.get(k).mesa.equals(mesa)) k++;
            Memoria.poeAntes(c, mesa, k < naLista.size() ? naLista.get(k) : null);
        }
        redesenha();
    }

    /* ---------- mudar de mesa ---------- */
    private View mudaMesa() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(18), dp(16), dp(18), dp(18));
        GradientDrawable g = redondo(Color.BLACK, 26);
        g.setStroke(dp(2), 0xFF6E6E6E);
        l.setBackground(g);
        TextView t = texto(23, Color.WHITE, true), d = texto(17, CINZA, false);
        t.setText(para.isEmpty() ? "Para qual mesa vai a " + mudando + "?" : "A mesa " + para + " também tem pratos");
        d.setText(para.isEmpty() ? "Vão todos os pratos que ela já pediu." : "Trocar: uma vai para o lugar da outra. Juntar: os pratos das duas ficam na " + para + ".");
        d.setPadding(0, dp(5), 0, 0);
        l.addView(t);
        l.addView(d);
        if (para.isEmpty()) {
            List<String> ms = Regras.todas();
            ms.remove(mudando);
            l.addView(teclado(ms, m -> { if (Memoria.temPrato(c, m)) { para = m; redesenha(); } else vai(m, false); }), abaixo(dp(12)));
        } else {
            TextView b = botao("Trocar a " + mudando + " com a " + para, v -> vai(para, true));
            b.setTextColor(Color.BLACK);
            b.setBackground(redondo(Color.WHITE, 28));
            l.addView(b, abaixo(dp(14)));
            l.addView(botao("Juntar as duas na " + para, v -> vai(para, false)), abaixo(dp(10)));
        }
        l.addView(botao("Cancelar", v -> { mudando = ""; para = ""; redesenha(); }), abaixo(dp(10)));
        return l;
    }
    private void vai(String m, boolean troca) {
        String de = mudando;
        mudando = ""; para = ""; consulta = "";
        Memoria.transfere(c, de, m, troca);
        Toast.makeText(c, troca ? "Mesas " + de + " e " + m + " trocadas" : "Mesa " + de + " foi para a " + m, Toast.LENGTH_SHORT).show();
        redesenha();
    }

    private static LinearLayout.LayoutParams abaixo(int cima) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = cima; return p; }
    private int largura() { return Math.min(c.getResources().getDisplayMetrics().widthPixels - dp(24), dp(720)); }

    void girou() { if (aberto) { caixa.getLayoutParams().width = largura(); forma(); } }

    private static final int CINZA = 0xFFB9B9B9, ESCURO = 0xFF242424;
    private GradientDrawable redondo(int cor, int raio) { GradientDrawable g = new GradientDrawable(); g.setColor(cor); g.setCornerRadius(dp(raio)); return g; }

    /** A do salão nasce do relógio e cresce para baixo; a da mesa sobe de baixo. */
    private void forma() {
        if (dentro) { aberto = true; return; }
        DisplayMetrics d = c.getResources().getDisplayMetrics();
        int[] t = ilha.mede(caixa);
        Ilha r = Servico.agora == null ? null : Servico.agora.ilha();
        int x = (d.widthPixels - t[0]) / 2, y = d.heightPixels - t[1] - painelY;
        if (doSalao && r != null) {
            x = Math.max(dp(12), Math.min(r.destinoX() + r.destinoW() / 2 - t[0] / 2, d.widthPixels - t[0] - dp(12)));
            y = Math.min(r.destinoY(), d.heightPixels - t[1] - dp(12));
        }
        y = Math.max(0, y);
        aberto = true;
        if (!ilha.presa()) {
            if (doSalao && r != null) ilha.nasce(Servico.agora.origem());
            else ilha.fica(x, y + dp(70), t[0], t[1], dp(44), Color.BLACK);
        }
        ilha.prende(x, y, t[0], t[1], dp(44), Color.BLACK);
        ilha.mostra(caixa);
    }

    private void desliza(Map<String, Integer> antes) {
        lista.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                lista.getViewTreeObserver().removeOnPreDrawListener(this);
                for (int i = 0; i < lista.getChildCount(); i++) {
                    View x = lista.getChildAt(i);
                    Integer de = x.getTag() == null ? null : antes.get((String) x.getTag());
                    if (x.getTag() == null || de != null && de == x.getTop()) continue;
                    if (de == null) x.setAlpha(0); else x.setTranslationY(de - x.getTop());
                    x.animate().translationY(0).alpha(1).setDuration(420).setInterpolator(Ilha.SUAVE).start();
                }
                return true;
            }
        });
    }
}
