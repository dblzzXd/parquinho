package app.amado.relogio;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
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
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** A janelinha do analista: uma linha por item, com o botão "Saiu". Fica embaixo e pode ser arrastada pelo título. */
final class Painel {
    private static final int[] CORES = {0xFF3DDC84, 0xFFFFD91A, 0xFFFF6B5E};
    private final Context c;
    private final WindowManager wm;
    private final WindowManager.LayoutParams lugar;
    private final LinearLayout caixa, lista;
    private final ScrollView rolo;
    private final TextView titulo, resumo, todos;
    private boolean aberto, verBebidas;
    private String assinatura = "";
    private List<Regras.Item> mostrados = new ArrayList<>();
    private List<Regras.Item> desfaz;

    Painel(Context c) {
        this.c = c;
        wm = c.getSystemService(WindowManager.class);
        caixa = new LinearLayout(c);
        caixa.setOrientation(LinearLayout.VERTICAL);
        caixa.setPadding(dp(14), dp(6), dp(8), dp(10));
        GradientDrawable f = new GradientDrawable();
        f.setColor(0xF7101114);
        f.setCornerRadius(dp(16));
        f.setStroke(dp(1.5f), 0x66FFFFFF);
        caixa.setBackground(f);

        LinearLayout topo = new LinearLayout(c);
        topo.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout nomes = new LinearLayout(c);
        nomes.setOrientation(LinearLayout.VERTICAL);
        titulo = texto(22, Color.WHITE, true);
        resumo = texto(16, 0xFFB9BDC9, false);
        nomes.addView(titulo);
        nomes.addView(resumo);
        topo.addView(nomes, new LinearLayout.LayoutParams(0, -2, 1));
        todos = botao("Todos saíram", v -> marca(new ArrayList<>(mostrados)));
        topo.addView(todos);
        TextView x = botao("✕", v -> { if (Servico.agora != null) Servico.agora.fechouPainel(); fecha(); });
        x.setContentDescription("Fechar");
        topo.addView(x, margem(dp(8)));
        caixa.addView(topo);

        lista = new LinearLayout(c);
        lista.setOrientation(LinearLayout.VERTICAL);
        rolo = new ScrollView(c) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec((int) (getResources().getDisplayMetrics().heightPixels * .38f), MeasureSpec.AT_MOST)); }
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
        if (forte) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView botao(String s, View.OnClickListener f) {
        TextView b = texto(16, Color.WHITE, true);
        b.setText(s);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(44));
        b.setMinWidth(dp(48));
        b.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF2B2D35);
        g.setCornerRadius(dp(10));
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

    void fecha() { if (aberto) { wm.removeView(caixa); aberto = false; } assinatura = ""; desfaz = null; verBebidas = false; }

    private void marca(List<Regras.Item> l) {
        if (l.isEmpty()) return;
        Memoria.saiu(c, l);
        desfaz = l;
        if (Servico.agora != null) Servico.agora.redesenha();
    }

    /** Corrige quando o app confunde prato e bebida; ele lembra pelo nome. */
    private TextView tipo(Regras.Item i, String rotulo) {
        TextView t = botao(rotulo, v -> { Ajustes.trocaTipo(c, i.nome); if (Servico.agora != null) Servico.agora.redesenha(); });
        t.setTextSize(14);
        t.setTextColor(0xFFB9BDC9);
        t.setMinWidth(dp(92));
        t.setPadding(dp(6), 0, dp(6), 0);
        t.setContentDescription(i.nome + ": " + rotulo.toLowerCase());
        return t;
    }
    private LinearLayout.LayoutParams direita() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.rightMargin = dp(10); return p; }

    /** Em cima o que está em atraso, depois o que está perto; dentro de cada cor, do mais antigo para o mais novo. */
    void mostra(String nome, List<Regras.Item> itens, boolean comMesa) {
        LocalDateTime a = Memoria.agora();
        int lim = Ajustes.limite(c), ruins = 0, perto = 0;
        List<Regras.Item> bebidas = comMesa ? new ArrayList<>() : Memoria.bebidas(c);
        itens.sort(Comparator.comparing((Regras.Item i) -> -Regras.cor(i.minutos(a), lim)).thenComparing(i -> i.hora));
        StringBuilder s = new StringBuilder(nome).append(desfaz != null).append(verBebidas).append(bebidas.size()).append(lim);
        List<String> frases = new ArrayList<>();
        for (Regras.Item i : itens) {
            int q = Regras.cor(i.minutos(a), lim);
            if (q == Regras.VERMELHO) ruins++; else if (q == Regras.AMARELO) perto++;
            String f = (comMesa && !i.mesa.isEmpty() ? "Mesa " + i.mesa + ", " : "") + Regras.frase(i, a, lim);
            frases.add(f);
            s.append('\n').append(f);
        }
        if (aberto && assinatura.contentEquals(s)) return; // nada mudou: não mexe na rolagem
        assinatura = s.toString();
        mostrados = itens;
        titulo.setText(nome);
        resumo.setText(itens.isEmpty() ? "Nenhum prato pendente." : ruins == 0 && perto == 0 ? "Pratos no tempo." : (ruins > 0 ? ruins + " em atraso" : "") + (ruins > 0 && perto > 0 ? ", " : "") + (perto > 0 ? perto + " perto do limite" : ""));
        resumo.setTextColor(ruins > 0 ? CORES[2] : perto > 0 ? CORES[1] : 0xFFB9BDC9);
        todos.setVisibility(itens.size() > 1 ? View.VISIBLE : View.GONE);
        lista.removeAllViews();
        for (int k = 0; k < itens.size(); k++) {
            Regras.Item i = itens.get(k);
            LinearLayout l = new LinearLayout(c);
            l.setGravity(Gravity.CENTER_VERTICAL);
            l.setPadding(0, dp(3), 0, dp(3));
            l.addView(tipo(i, "Não contar"), direita());
            TextView t = texto(18, CORES[Regras.cor(i.minutos(a), lim)], true);
            t.setText(frases.get(k));
            t.setMaxLines(3);
            t.setEllipsize(TextUtils.TruncateAt.END);
            l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            TextView b = botao("Saiu", v -> marca(Collections.singletonList(i)));
            b.setContentDescription("Saiu: " + i.nome);
            l.addView(b, margem(dp(10)));
            lista.addView(l);
        }
        if (!bebidas.isEmpty()) {
            String n = bebidas.size() == 1 ? "1 bebida fora da conta" : bebidas.size() + " bebidas fora da conta";
            TextView b = botao(verBebidas ? "Esconder bebidas" : n + ": ver", v -> { verBebidas = !verBebidas; if (Servico.agora != null) Servico.agora.redesenha(); });
            b.setTextSize(15);
            b.setTextColor(0xFFB9BDC9);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = dp(6);
            lista.addView(b, p);
            if (verBebidas) for (Regras.Item i : bebidas) {
                LinearLayout l = new LinearLayout(c);
                l.setGravity(Gravity.CENTER_VERTICAL);
                l.setPadding(0, dp(3), 0, dp(3));
                l.addView(tipo(i, "Contar"), direita());
                TextView t = texto(17, 0xFFB9BDC9, false);
                t.setText(i.nome + " (lançado " + i.relogio() + ")");
                l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                lista.addView(l);
            }
        }
        if (desfaz != null) {
            List<Regras.Item> d = desfaz;
            TextView b = botao(d.size() == 1 ? "Desfazer: " + d.get(0).nome + " saiu" : "Desfazer: " + d.size() + " itens saíram", v -> {
                Memoria.naoSaiu(c, d);
                desfaz = null;
                if (Servico.agora != null) Servico.agora.redesenha();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = dp(8);
            lista.addView(b, p);
        }
        DisplayMetrics d = c.getResources().getDisplayMetrics();
        lugar.width = Math.min(d.widthPixels - dp(16), dp(620));
        if (aberto) wm.updateViewLayout(caixa, lugar);
        else { wm.addView(caixa, lugar); aberto = true; }
    }

    void girou() { if (aberto) { lugar.width = Math.min(c.getResources().getDisplayMetrics().widthPixels - dp(16), dp(620)); wm.updateViewLayout(caixa, lugar); } }
}
