package app.amado.relogio;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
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
import java.util.Comparator;
import java.util.List;

/** A janelinha do analista: uma comanda por prato, com a cor do tempo. Fica embaixo e pode ser arrastada pelo título. */
final class Painel {
    private final Context c;
    private final WindowManager wm;
    private final WindowManager.LayoutParams lugar;
    private final LinearLayout caixa, lista;
    private final ScrollView rolo;
    private final TextView titulo, resumo;
    private boolean aberto, verFora;
    private float alto = .38f; // quanto da tela a lista pode ocupar
    private String assinatura = "";

    Painel(Context c) {
        this.c = c;
        wm = c.getSystemService(WindowManager.class);
        caixa = new LinearLayout(c);
        caixa.setOrientation(LinearLayout.VERTICAL);
        caixa.setPadding(dp(12), dp(8), dp(12), dp(12));
        caixa.setBackgroundColor(Visual.ESCURO);

        LinearLayout topo = new LinearLayout(c);
        topo.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout nomes = new LinearLayout(c);
        nomes.setOrientation(LinearLayout.VERTICAL);
        titulo = texto(36, Color.WHITE, true);
        titulo.setIncludeFontPadding(true); // o til de Salão sobe além da letra
        resumo = texto(19, 0xFFD6D6D6, false);
        nomes.addView(titulo);
        nomes.addView(resumo);
        topo.addView(nomes, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = botao("Fechar", v -> { if (Servico.agora != null) Servico.agora.fechouPainel(); fecha(); });
        topo.addView(x, margem(dp(8)));
        caixa.addView(topo);

        lista = new LinearLayout(c);
        lista.setOrientation(LinearLayout.VERTICAL);
        rolo = new ScrollView(c) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec((int) (getResources().getDisplayMetrics().heightPixels * alto), MeasureSpec.AT_MOST)); }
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
        t.setTypeface(forte ? Visual.forte(c) : Visual.corrido(c));
        t.setIncludeFontPadding(false);
        return t;
    }

    private TextView botao(String s, View.OnClickListener f) {
        TextView b = texto(20, Color.WHITE, true);
        b.setText(s);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));
        b.setMinWidth(dp(48));
        b.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF3A3A3A);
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

    void fecha() { if (aberto) { wm.removeView(caixa); aberto = false; } assinatura = ""; verFora = false; }

    /** Corrige quando o app erra o que é prato; ele lembra pelo nome. */
    private TextView tipo(Regras.Item i, String rotulo) {
        TextView t = botao(rotulo, v -> { Ajustes.trocaTipo(c, i.nome); if (Servico.agora != null) Servico.agora.redesenha(); });
        t.setTextSize(18);
        t.setTextColor(Visual.PRETO);
        t.setBackgroundColor(0x1F000000);
        t.setMinWidth(0);
        t.setMaxWidth(dp(76));
        t.setPadding(dp(10), 0, dp(10), 0);
        t.setContentDescription(i.nome + ": " + rotulo.toLowerCase());
        return t;
    }

    /** A mesa aberta na Detalhada. */
    void mostraMesa() {
        LocalDateTime a = Memoria.agora();
        List<Regras.Item> l = Memoria.daTela(c);
        l.sort(Comparator.comparing((Regras.Item i) -> Regras.limite(i) - i.minutos(a)));
        alto = .38f; // abre sozinha: deixa ver a mesa
        monta(Memoria.lugar(Memoria.mesa), "", l, Memoria.foraDaConta(c), false);
    }

    /** Tudo o que o tablet sabe do salão. */
    void mostraSalao() {
        alto = .55f;
        monta("Salão", Memoria.movimento(c) + "." + (Leitor.pausaAte > SystemClock.uptimeMillis() ? " Leitura em pausa: o aplicativo de pedidos ficou lento." : ""), Memoria.pratos(c), Memoria.foraDoSalao(c), true);
    }

    private void monta(String nome, String sub, List<Regras.Item> itens, List<Regras.Item> fora, boolean comMesa) {
        LocalDateTime a = Memoria.agora();
        int ruins = 0, perto = 0;
        StringBuilder s = new StringBuilder(nome).append(Ajustes.letra(c)).append(sub).append(verFora).append(fora.size());
        for (Regras.Item i : itens) {
            int lim = Regras.limite(i), q = Regras.cor(i.minutos(a), lim);
            if (q == Regras.VERMELHO) ruins++; else if (q == Regras.AMARELO) perto++;
            s.append('\n').append(i.mesa).append(Regras.frase(i, a, lim));
        }
        if (aberto && assinatura.contentEquals(s)) return; // nada mudou: não mexe na rolagem
        assinatura = s.toString();
        titulo.setTypeface(Visual.numero(c));
        titulo.setText(nome);
        String conta = itens.isEmpty() ? "Nenhum prato na lista." : ruins == 0 && perto == 0 ? "Pratos no tempo." : (ruins > 0 ? ruins + " para conferir" : "") + (ruins > 0 && perto > 0 ? ", " : "") + (perto > 0 ? perto + " perto do limite" : "") + ".";
        resumo.setText(sub.isEmpty() ? conta : sub + "\n" + conta);
        lista.removeAllViews();
        for (Regras.Item i : itens) lista.addView(comanda(i, i.minutos(a), comMesa), embaixo());
        if (!fora.isEmpty()) {
            TextView b = botao(verFora ? "Esconder" : fora.size() + (fora.size() == 1 ? " item fora da conta: ver" : " itens fora da conta: ver"), v -> { verFora = !verFora; if (Servico.agora != null) Servico.agora.redesenha(); });
            lista.addView(b, embaixo());
            if (verFora) for (Regras.Item i : fora) {
                LinearLayout l = faixa(0xFFBDBDBD, 0);
                l.setPadding(dp(14), dp(8), dp(10), dp(8));
                TextView t = texto(20, Visual.PRETO, false);
                t.setText(i.nome + " (lançado " + i.relogio() + ")");
                l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                l.addView(tipo(i, "Contar"), margem(dp(10)));
                lista.addView(l, embaixo());
            }
        }
        lugar.width = largura();
        if (aberto) wm.updateViewLayout(caixa, lugar);
        else { wm.addView(caixa, lugar); aberto = true; }
    }

    /** Um prato: canhoto com a mesa, nome, tempo grande e o que fazer. O papel inteiro tem a cor do tempo. */
    private LinearLayout comanda(Regras.Item i, long m, boolean comMesa) {
        int lim = Regras.limite(i), q = Regras.cor(m, lim), canhoto = comMesa ? dp(98) : 0;
        LinearLayout l = faixa(Visual.PAPEL[q], canhoto);
        l.setMinimumHeight(dp(88));
        if (comMesa) {
            Visual.Numero n = new Visual.Numero(c);
            n.mostra(Visual.numero(c), i.mesa.isEmpty() ? "?" : i.mesa, dp(74), dp(50));
            LinearLayout lado = new LinearLayout(c);
            lado.setGravity(Gravity.CENTER);
            lado.addView(n);
            l.addView(lado, new LinearLayout.LayoutParams(canhoto - dp(2), -2));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(4), -1);
            p.topMargin = p.bottomMargin = dp(10);
            l.addView(new Visual.Picote(c), p);
        }
        LinearLayout meio = new LinearLayout(c);
        meio.setOrientation(LinearLayout.VERTICAL);
        meio.setPadding(dp(14), dp(10), dp(10), dp(10));
        TextView nome = texto(23, Visual.PRETO, true);
        nome.setText(Visual.junto(i.nome));
        nome.setMaxLines(2);
        nome.setEllipsize(TextUtils.TruncateAt.END);
        meio.addView(nome);
        // o nome usa a largura toda; o botão fica ao lado do tempo
        LinearLayout baixo = new LinearLayout(c);
        baixo.setGravity(Gravity.BOTTOM);
        LinearLayout quando = new LinearLayout(c);
        quando.setOrientation(LinearLayout.VERTICAL);
        Visual.Numero t = new Visual.Numero(c);
        t.mostra(Visual.numero(c), Regras.tempo(m), dp(150), dp(28));
        LinearLayout.LayoutParams p = margem(0);
        p.topMargin = p.bottomMargin = dp(8);
        quando.addView(t, p);
        TextView d = texto(19, Visual.PRETO, false);
        d.setText(q == Regras.VERMELHO ? "Confere se já saiu. Lançado " + i.relogio() : q == Regras.AMARELO ? (lim - m == 1 ? "Falta 1 min para " : "Faltam " + (lim - m) + " min para ") + Regras.limite(lim) : "Lançado " + i.relogio());
        quando.addView(d);
        baixo.addView(quando, new LinearLayout.LayoutParams(0, -2, 1));
        baixo.addView(tipo(i, "Não contar"), margem(dp(8)));
        meio.addView(baixo);
        l.addView(meio, new LinearLayout.LayoutParams(0, -2, 1));
        return l;
    }

    private LinearLayout faixa(int cor, int canhoto) { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); l.setBackground(new Visual.Papel(c, cor, false, canhoto)); return l; }
    private LinearLayout.LayoutParams embaixo() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(8); return p; }
    private int largura() { return Math.min(c.getResources().getDisplayMetrics().widthPixels - dp(16), dp(620)); }

    void girou() { if (aberto) { lugar.width = largura(); wm.updateViewLayout(caixa, lugar); } }
}
