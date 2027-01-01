package app.amado.relogio;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import java.util.ArrayList;
import java.util.List;

/**
 * A peça preta e redonda que flutua: vira relógio, aviso ou lista esticando de uma forma para a outra.
 * x, y, w e h são o lugar dela na tela. Só o desenho se mexe; a janela do Android não. Quando o canto de cima de uma janela muda, o Android move a janela
 * antes de o desenho novo chegar, e a peça pula para o lado por um instante. Por isso o aviso e a lista são janelas que já nascem no tamanho final,
 * por cima do relógio, e no fim só a borda de baixo pode encolher.
 */
@SuppressLint("ViewConstructor")
final class Ilha extends ViewGroup implements Choreographer.FrameCallback {
    private static final class Camada {
        final View v;
        final Mola a = new Mola(0, Mola.COR, Mola.COR_FREIO, .004f), dy = new Mola(0, Mola.FORMA, Mola.FORMA_FREIO, .5f);
        Camada(View v) { this.v = v; }
    }
    private final WindowManager wm;
    final WindowManager.LayoutParams lugar;
    private final Mola x = reta(), y = reta(), w = reta(), h = lado(), raio = lado();
    private final Mola[] cor = {tom(), tom(), tom()};
    private final List<Camada> camadas = new ArrayList<>();
    private final Paint fio = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float ponto;
    private boolean rodando, presa, some, acabando, pintou;
    private int esperas;
    private long antes;
    private Runnable fim;

    private static Mola lado() { return new Mola(0, Mola.FORMA, Mola.FORMA_FREIO, .5f); }
    /** Para os lados não passa do ponto: a janela acaba ali. */
    private static Mola reta() { return new Mola(0, Mola.FORMA, 1, .5f); }
    private static Mola tom() { return new Mola(0, Mola.COR, Mola.COR_FREIO, .6f); }

    Ilha(Context c, WindowManager wm, WindowManager.LayoutParams lugar) {
        super(c);
        this.wm = wm;
        this.lugar = lugar;
        ponto = getResources().getDisplayMetrics().density;
        fio.setStyle(Paint.Style.STROKE);
        fio.setStrokeWidth(3 * ponto); // metade fica para fora do recorte
        setWillNotDraw(false);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                int l = Math.round(x.v - Ilha.this.lugar.x), t = Math.round(y.v - Ilha.this.lugar.y), r = l + Math.max(1, Math.round(w.v)), b = t + Math.max(1, Math.round(h.v));
                o.setRoundRect(l, t, r, b, Math.max(0, Math.min(raio.v, Math.min(r - l, b - t) / 2f)));
            }
        });
    }

    void camada(View v) { camadas.add(new Camada(v)); v.setVisibility(INVISIBLE); addView(v); }
    private Camada de(View v) { for (Camada c : camadas) if (c.v == v) return c; return null; }

    /** Qual conteúdo aparece; os outros somem. null esconde todos. */
    void mostra(View v) { for (Camada c : camadas) c.a.alvo = c.v == v ? 1 : 0; anima(); }
    /** O conteúdo trocou: o novo sobe para o lugar. */
    void troca(View v) { Camada c = de(v); if (c == null || !ValueAnimator.areAnimatorsEnabled()) return; c.a.v = .15f; c.dy.v = 22 * ponto; c.dy.vel = 0; anima(); }

    /** O tamanho que este conteúdo quer ter. */
    int[] mede(View v) { mede1(v); return new int[]{v.getMeasuredWidth(), v.getMeasuredHeight()}; }
    private static void mede1(View v) {
        LayoutParams p = v.getLayoutParams();
        int livre = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        v.measure(p.width > 0 ? MeasureSpec.makeMeasureSpec(p.width, MeasureSpec.EXACTLY) : livre, livre);
    }

    /** Coloca a forma direto, sem movimento. */
    void fica(int nx, int ny, int nw, int nh, float r, int c) {
        x.ja(nx); y.ja(ny); w.ja(nw); h.ja(nh); raio.ja(r);
        cor[0].ja(Color.red(c)); cor[1].ja(Color.green(c)); cor[2].ja(Color.blue(c));
        janela(false);
        desenha();
    }
    /** Estica até a forma nova. Chamar de novo com a mesma forma não faz nada. */
    void vai(int nx, int ny, int nw, int nh, float r, int c) {
        if (x.alvo == nx && y.alvo == ny && w.alvo == nw && h.alvo == nh && raio.alvo == r && Color.rgb((int) cor[0].alvo, (int) cor[1].alvo, (int) cor[2].alvo) == c) return;
        if (!ValueAnimator.areAnimatorsEnabled()) { fica(nx, ny, nw, nh, r, c); acaba(); return; }
        x.alvo = nx; y.alvo = ny; w.alvo = nw; h.alvo = nh; raio.alvo = r;
        cor[0].alvo = Color.red(c); cor[1].alvo = Color.green(c); cor[2].alvo = Color.blue(c);
        janela(true);
        anima();
    }
    /** A pessoa está arrastando: segue o dedo. */
    void segue(int nx, int ny) { x.ja(nx); y.ja(ny); w.ja(w.alvo); h.ja(h.alvo); janela(false); desenha(); }

    int destinoX() { return Math.round(x.alvo); }
    int destinoY() { return Math.round(y.alvo); }
    int destinoW() { return Math.round(w.alvo); }
    int destinoH() { return Math.round(h.alvo); }
    int corDestino() { return Color.rgb((int) cor[0].alvo, (int) cor[1].alvo, (int) cor[2].alvo); }
    float raioDestino() { return raio.alvo; }

    /** Começa exatamente por cima de outra, com a mesma forma e cor. */
    void nasce(Ilha o) {
        x.ja(o.x.v); y.ja(o.y.v); w.ja(o.w.v); h.ja(o.h.v); raio.ja(Math.min(o.raio.v, o.h.v / 2));
        for (int i = 0; i < 3; i++) cor[i].ja(o.cor[i].v);
    }

    void prende() { some = false; fim = null; setAlpha(1); if (!presa) { presa = true; pintou = false; esperas = 0; wm.addView(this, lugar); } }
    /** Abre já no tamanho de chegada, desenhada na forma de partida, e cresce depois do primeiro desenho. */
    void prende(int nx, int ny, int nw, int nh, float r, int c) {
        boolean nova = !presa;
        if (nova && ValueAnimator.areAnimatorsEnabled()) {
            x.alvo = nx; y.alvo = ny; w.alvo = nw; h.alvo = nh; raio.alvo = r;
            cor[0].alvo = Color.red(c); cor[1].alvo = Color.green(c); cor[2].alvo = Color.blue(c);
            janela(true);
            prende();
            desenha();
            anima();
        } else { prende(); vai(nx, ny, nw, nh, r, c); }
    }
    boolean presa() { return presa; }
    boolean saindo() { return some; }
    void larga() { fim = null; some = false; if (presa) { presa = false; wm.removeView(this); } para(); }
    /** Encolhe até o lugar de outra peça e sai da tela. */
    void volta(Ilha o) {
        if (!presa) return;
        if (!ValueAnimator.areAnimatorsEnabled()) { larga(); return; }
        some = true;
        fim = this::larga;
        mostra(null);
        x.alvo = o.x.alvo; y.alvo = o.y.alvo; w.alvo = o.w.alvo; h.alvo = o.h.alvo; raio.alvo = o.raio.alvo; // a janela fica como está
        for (int i = 0; i < 3; i++) cor[i].alvo = o.cor[i].alvo;
        anima();
    }

    private void janela(boolean movendo) {
        int l = (int) x.alvo, t = (int) y.alvo, r = l + (int) w.alvo, b = t + (int) h.alvo;
        if (movendo) { // cobre de onde está até onde vai; embaixo, uma folga para a mola passar do ponto
            l = Math.min(l, (int) x.v); t = Math.min(t, (int) y.v);
            r = Math.max(r, (int) Math.ceil(x.v + w.v)); b = Math.max(b, (int) Math.ceil(y.v + h.v)) + Math.round(14 * ponto);
        } else if (presa && acabando && (lugar.x < l || lugar.y < t)) { l = lugar.x; t = lugar.y; } // mudar o canto de cima faria a peça pular
        if (lugar.x == l && lugar.y == t && lugar.width == r - l && lugar.height == b - t) return;
        lugar.x = l; lugar.y = t; lugar.width = Math.max(1, r - l); lugar.height = Math.max(1, b - t);
        if (presa) wm.updateViewLayout(this, lugar);
    }

    private void anima() {
        if (!ValueAnimator.areAnimatorsEnabled()) { for (Camada c : camadas) { c.a.ja(c.a.alvo); c.dy.ja(0); } desenha(); return; }
        if (!rodando) { rodando = true; antes = 0; Choreographer.getInstance().postFrameCallback(this); }
    }
    private void para() { rodando = false; Choreographer.getInstance().removeFrameCallback(this); }

    @Override public void doFrame(long t) {
        if (!rodando) return;
        if (!pintou && presa && ++esperas < 20) { antes = 0; Choreographer.getInstance().postFrameCallback(this); return; } // a janela ainda não apareceu: não gasta o movimento
        float s = antes == 0 ? .016f : (t - antes) / 1e9f;
        antes = t;
        boolean vivo = x.anda(s) | y.anda(s) | w.anda(s) | h.anda(s) | raio.anda(s) | cor[0].anda(s) | cor[1].anda(s) | cor[2].anda(s);
        for (Camada c : camadas) vivo |= c.a.anda(s) | c.dy.anda(s);
        if (some) setAlpha(Math.max(0, Math.min(1, (w.v - w.alvo) / (40 * ponto)))); // no fim, revela o relógio que está embaixo
        desenha();
        if (vivo) Choreographer.getInstance().postFrameCallback(this);
        else { rodando = false; if (!some) { acabando = true; janela(false); acabando = false; desenha(); } acaba(); }
    }
    private void acaba() { Runnable f = fim; fim = null; if (f != null) f.run(); }

    private void desenha() {
        float l = x.v - lugar.x, t = y.v - lugar.y;
        for (Camada c : camadas) {
            float a = Math.max(0, Math.min(1, c.a.v)), cheio = Math.max(1, c.v.getMeasuredWidth()), q = Math.max(.72f, Math.min(1.04f, .45f + .55f * w.v / cheio));
            c.v.setAlpha(c.a.alvo > .5f ? a * a : Math.max(0, a * 2 - 1)); // quem sai some antes, quem entra aparece depois
            c.v.setVisibility(a < .01f ? INVISIBLE : VISIBLE);
            c.v.setPivotX(cheio / 2);
            c.v.setPivotY(0);
            c.v.setScaleX(q);
            c.v.setScaleY(q);
            c.v.setTranslationX(l + (w.v - cheio) / 2);
            c.v.setTranslationY(t + c.dy.v);
        }
        invalidateOutline();
        invalidate();
    }

    @Override protected void onMeasure(int a, int b) { for (int i = 0; i < getChildCount(); i++) mede1(getChildAt(i)); setMeasuredDimension(MeasureSpec.getSize(a), MeasureSpec.getSize(b)); }
    @Override protected void onLayout(boolean m, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight()); }
        desenha();
    }

    private int parte(int i) { return Math.max(0, Math.min(255, Math.round(cor[i].v))); }
    @Override protected void onDraw(Canvas c) {
        pintou = true;
        int r = parte(0), g = parte(1), b = parte(2);
        c.drawColor(Color.rgb(r, g, b));
        // um fio cinza, só no preto: o aplicativo de baixo também pode ser escuro
        int claro = Math.max(r, Math.max(g, b));
        if (claro > 60) return;
        fio.setColor(Color.argb(255 - claro * 4, 78, 78, 78));
        float l = x.v - lugar.x, t = y.v - lugar.y, q = Math.min(raio.v, Math.min(w.v, h.v) / 2);
        c.drawRoundRect(l, t, l + w.v, t + h.v, q, q, fio);
    }

    /* ---------- movimentos pequenos ---------- */
    static final PathInterpolator SUAVE = new PathInterpolator(.2f, .9f, .25f, 1.06f);
    /** O botão afunda um pouco no toque. */
    @SuppressLint("ClickableViewAccessibility")
    static void afunda(View v) {
        v.setOnTouchListener((b, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) b.animate().scaleX(.96f).scaleY(.96f).setDuration(90).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) b.animate().scaleX(1).scaleY(1).setDuration(260).setInterpolator(SUAVE).start();
            return false;
        });
    }
}
