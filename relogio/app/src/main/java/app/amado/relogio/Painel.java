package app.amado.relogio;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** A janelinha do analista: uma linha por prato. Branca no tempo, amarela perto do limite, vermelha quando passou. Fica embaixo e pode ser arrastada pelo título. */
final class Painel {
    private final Context c;
    private final WindowManager wm;
    private final WindowManager.LayoutParams lugar;
    private final LinearLayout caixa, lista;
    private final ScrollView rolo;
    private final TextView titulo, resumo;
    private boolean aberto, verFora;
    private String assinatura = "", tocado = "";
    private int vermelhos;

    Painel(Context c) {
        this.c = c;
        wm = c.getSystemService(WindowManager.class);
        caixa = new LinearLayout(c);
        caixa.setOrientation(LinearLayout.VERTICAL);
        caixa.setPadding(dp(18), dp(14), dp(18), dp(18));
        GradientDrawable f = new GradientDrawable();
        f.setColor(Color.BLACK);
        f.setStroke(dp(3), Color.WHITE);
        caixa.setBackground(f);

        LinearLayout topo = new LinearLayout(c);
        topo.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout nomes = new LinearLayout(c);
        nomes.setOrientation(LinearLayout.VERTICAL);
        titulo = texto(38, Color.WHITE, true);
        resumo = texto(18, Color.WHITE, false);
        nomes.addView(titulo);
        nomes.addView(resumo);
        topo.addView(nomes, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = botao("✕", v -> { if (Servico.agora != null) Servico.agora.fechouPainel(); fecha(); });
        x.setContentDescription("Fechar");
        topo.addView(x, margem(dp(8)));
        caixa.addView(topo);

        lista = new LinearLayout(c);
        lista.setOrientation(LinearLayout.VERTICAL);
        rolo = new ScrollView(c) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec((int) (getResources().getDisplayMetrics().heightPixels * .5f), MeasureSpec.AT_MOST)); }
        };
        rolo.addView(lista);
        caixa.addView(rolo);

        lugar = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
        lugar.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lugar.y = Ajustes.de(c).getInt("painelY", dp(84)); // acima dos botões do aplicativo de pedidos
        lugar.setTitle("Analista dos pratos");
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
        b.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.BLACK);
        g.setStroke(dp(2), Color.WHITE);
        b.setBackground(g);
        b.setClickable(true);
        b.setOnClickListener(f);
        return b;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void arrasta(View v) {
        float[] de = new float[2];
        v.setOnTouchListener((x, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { de[0] = e.getRawY(); de[1] = lugar.y; }
            else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                lugar.y = Math.max(0, Math.min(Math.round(de[1] + de[0] - e.getRawY()), c.getResources().getDisplayMetrics().heightPixels - caixa.getHeight()));
                wm.updateViewLayout(caixa, lugar);
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP) Ajustes.de(c).edit().putInt("painelY", lugar.y).apply();
            return true;
        });
    }

    boolean aberto() { return aberto; }

    void fecha() { if (aberto) { wm.removeView(caixa); aberto = false; } assinatura = ""; verFora = false; tocado = ""; }

    private void redesenha() { if (Servico.agora != null) Servico.agora.redesenha(); }

    /** A mesa aberta na Detalhada. */
    void mostraMesa() {
        LocalDateTime a = Memoria.agora();
        List<Regras.Item> l = Memoria.daTela(c);
        l.sort(Regras.urgencia(a));
        monta(Memoria.lugar(Memoria.mesa), "", l, Memoria.foraDaConta(c));
    }

    /** Tudo o que o tablet sabe do salão. */
    void mostraSalao() {
        String parada = Leitor.parada(c), falta = Memoria.falta(c);
        monta("Salão", Memoria.movimento(c) + ".\n" + Rede.estado(c) + (parada.isEmpty() ? "" : "\n" + parada) + (falta.isEmpty() ? "" : "\n" + falta), Memoria.pratos(c), Memoria.foraDoSalao(c));
    }

    private void monta(String nome, String sub, List<Regras.Item> itens, List<Regras.Item> fora) {
        LocalDateTime a = Memoria.agora();
        StringBuilder s = new StringBuilder(nome).append(sub).append(verFora).append(tocado).append(fora.size());
        for (Regras.Item i : itens) s.append('\n').append(i.chave()).append(i.minutos(a)).append(' ').append(Regras.limite(i));
        if (aberto && assinatura.contentEquals(s)) return; // nada mudou: não mexe na rolagem
        assinatura = s.toString();
        titulo.setText(nome);
        resumo.setText(itens.isEmpty() ? (sub.isEmpty() ? "" : sub + "\n") + "Nenhum prato na lista." : sub);
        resumo.setVisibility(resumo.length() == 0 ? View.GONE : View.VISIBLE);
        lista.removeAllViews();
        for (Regras.Item i : itens) lista.addView(linha(i, a), abaixo(dp(10)));
        if (!fora.isEmpty()) {
            TextView b = botao(verFora ? "Esconder" : fora.size() + (fora.size() == 1 ? " item fora da conta: ver" : " itens fora da conta: ver"), v -> { verFora = !verFora; redesenha(); });
            lista.addView(b, abaixo(dp(14)));
            if (verFora) for (Regras.Item i : fora) {
                LinearLayout l = new LinearLayout(c);
                l.setGravity(Gravity.CENTER_VERTICAL);
                TextView t = texto(20, Color.WHITE, false);
                t.setText(i.nome);
                l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                l.addView(botao("Contar", v -> { Ajustes.trocaTipo(c, i.nome); redesenha(); }), margem(dp(10)));
                lista.addView(l, abaixo(dp(8)));
            }
        }
        int v = 0;
        for (Regras.Item i : itens) if (Regras.cor(i.minutos(a), Regras.limite(i)) == Regras.VERMELHO) v++;
        if (!aberto || v > vermelhos) { rolo.scrollTo(0, 0); rolo.post(() -> rolo.scrollTo(0, 0)); } // ao abrir, ou se mais um atrasou, mostra o começo
        vermelhos = v;
        lugar.width = largura();
        if (aberto) wm.updateViewLayout(caixa, lugar);
        else { wm.addView(caixa, lugar); aberto = true; }
    }

    /** Mesa, prato e tempo. Tocar na linha mostra o botão que tira só este prato desta mesa. */
    private View linha(Regras.Item i, LocalDateTime a) {
        long m = i.minutos(a);
        int lim = Regras.limite(i), q = Regras.cor(m, lim), fundo = Ajustes.FUNDO[q], letra = Ajustes.LETRA[q];
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setMinimumHeight(dp(92));
        l.setPadding(dp(16), dp(10), dp(16), dp(10));
        l.setBackgroundColor(fundo);

        LinearLayout mesa = new LinearLayout(c); // todas com a mesma largura, para os nomes ficarem alinhados
        mesa.setGravity(Gravity.CENTER_VERTICAL);
        Numero n = new Numero(c, letra, dp(58));
        n.mostra(i.mesa.isEmpty() ? "?" : i.mesa);
        mesa.addView(n);
        l.addView(mesa, new LinearLayout.LayoutParams(dp(112), -2));

        LinearLayout meio = new LinearLayout(c);
        meio.setOrientation(LinearLayout.VERTICAL);
        TextView nome = texto(24, letra, true), diz = texto(18, letra, false);
        nome.setText(i.nome);
        nome.setMaxLines(2);
        nome.setEllipsize(TextUtils.TruncateAt.END);
        diz.setText(Regras.situacao(m, lim) + (i.mesa.isEmpty() ? ". Abra a Detalhada da mesa" : ""));
        diz.setPadding(0, dp(5), 0, 0);
        meio.addView(nome);
        meio.addView(diz);
        l.addView(meio, new LinearLayout.LayoutParams(0, -2, 1));

        if (tocado.equals(i.chave())) {
            boolean principal = Regras.prato(i.nome); // o que a pessoa mandou contar, mas não é prato principal, volta a não contar
            TextView b = botao(principal ? "Tirar da lista" : "Não contar", v -> { tocado = ""; if (principal) Memoria.tira(c, i); else Ajustes.trocaTipo(c, i.nome); redesenha(); });
            l.addView(b, margem(dp(14)));
        } else {
            Numero t = new Numero(c, letra, dp(36));
            t.mostra(Regras.tempo(m));
            l.addView(t, margem(dp(14)));
        }
        l.setOnClickListener(v -> { tocado = tocado.equals(i.chave()) ? "" : i.chave(); redesenha(); });
        return l;
    }

    private static LinearLayout.LayoutParams abaixo(int cima) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = cima; return p; }
    private int largura() { return Math.min(c.getResources().getDisplayMetrics().widthPixels - dp(24), dp(720)); }

    void girou() { if (aberto) { lugar.width = largura(); wm.updateViewLayout(caixa, lugar); } }
}
