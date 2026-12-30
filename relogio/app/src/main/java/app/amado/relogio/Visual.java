package app.amado.relogio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.View;

/** A cara do app: comanda de papel colorida, número em letra grande de três tipos e o resto em letra de placa. */
final class Visual {
    private Visual() {}
    static final int PRETO = 0xFF000000, BRANCO = 0xFFFFFFFF, SOL = 0xFFFFD21F, TOMATE = 0xFFFF4A3D, ESCURO = 0xFF1B1B1B;
    /** Na ordem de Regras: no tempo, perto do limite, passou. O texto em cima é sempre preto. */
    static final int[] PAPEL = {BRANCO, SOL, TOMATE};
    static final String[] LETRAS = {"Gibi", "Pincel", "Letreiro"};
    private static final int[] FONTES = {R.font.gibi, R.font.pincel, R.font.letreiro};

    static Typeface letra(Context c, int qual) { return c.getResources().getFont(FONTES[qual]); }
    /** Número da mesa, tempo e hora: a letra que a pessoa escolheu nos ajustes. */
    static Typeface numero(Context c) { return letra(c, Ajustes.letra(c)); }
    static Typeface forte(Context c) { return c.getResources().getFont(R.font.placa_forte); }
    static Typeface corrido(Context c) { return c.getResources().getFont(R.font.placa); }

    static int dp(Context c, float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics())); }

    /** "Chapa p/3" não pode quebrar de linha no meio do p/3. */
    static String junto(String nome) { return nome.replaceAll(" p/(\\d)$", "\u00a0p/\u2060$1"); }

    /** Número da mesa ou tempo, na maior letra que cabe. Desenha pelo contorno da letra: as inclinadas saem da própria caixa e um TextView cortaria a ponta. */
    static final class Numero extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final Rect r = new Rect();
        private String s = "";
        Numero(Context c) { super(c); p.setColor(PRETO); }
        /** alto: a altura dos algarismos quando sobra largura. */
        void mostra(Typeface f, String texto, int largura, int alto) {
            s = texto;
            setContentDescription(texto);
            p.setTypeface(f);
            p.setTextSize(100);
            p.getTextBounds("0", 0, 1, r);
            float px = 100f * alto / r.height();
            p.getTextBounds(s, 0, s.length(), r);
            p.setTextSize(Math.min(px, 100f * largura / r.width()));
            p.getTextBounds(s, 0, s.length(), r);
            requestLayout();
            invalidate();
        }
        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(r.width() + 2, r.height() + 2); }
        @Override protected void onDraw(Canvas c) { c.drawText(s, 1 - r.left, 1 - r.top, p); }
    }

    /** Papel com sombra dura; embaixo, os dentes de quem foi rasgado na impressora. O canhoto é onde ficam os dois furos do picote. */
    static final class Papel extends Drawable {
        private final Paint tinta = new Paint(Paint.ANTI_ALIAS_FLAG), sombra = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int dente, cai, canhoto, furo;
        private final Path f = new Path();
        Papel(Context c, int cor, boolean dentes, int canhoto) {
            tinta.setColor(cor);
            sombra.setColor(0x73000000);
            dente = dentes ? dp(c, 9) : 0;
            cai = dentes ? dp(c, 4) : 0;
            this.canhoto = canhoto;
            furo = dp(c, 7);
        }
        void cor(int cor) { if (tinta.getColor() != cor) { tinta.setColor(cor); invalidateSelf(); } }
        /** Quanto do fundo é ocupado pelos dentes e pela sombra. */
        int rodape() { return dente + cai; }
        @Override protected void onBoundsChange(Rect b) {
            f.reset();
            f.moveTo(b.left, b.top);
            f.lineTo(b.right, b.top);
            if (dente > 0) {
                float y = b.bottom - cai - dente;
                int n = Math.max(3, Math.round(b.width() / (dente * 2f)));
                float l = b.width() / (float) n;
                f.lineTo(b.right, y);
                for (int i = 0; i < n; i++) { f.lineTo(b.right - (i + .5f) * l, y + dente); f.lineTo(b.right - (i + 1) * l, y); }
            } else { f.lineTo(b.right, b.bottom); f.lineTo(b.left, b.bottom); }
            f.close();
            if (canhoto > 0) {
                Path o = new Path();
                o.addCircle(b.left + canhoto, b.top, furo, Path.Direction.CW);
                o.addCircle(b.left + canhoto, b.bottom, furo, Path.Direction.CW);
                f.op(o, Path.Op.DIFFERENCE);
            }
        }
        @Override public void draw(Canvas c) {
            if (cai > 0) { c.save(); c.translate(0, cai); c.drawPath(f, sombra); c.restore(); }
            c.drawPath(f, tinta);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter x) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** O tracejado do picote, deitado ou em pé. */
    static final class Picote extends View {
        private final Paint p = new Paint();
        private final int traco, vao;
        Picote(Context c) { super(c); p.setColor(PRETO); traco = dp(c, 7); vao = dp(c, 5); }
        @Override protected void onDraw(Canvas c) {
            boolean deitado = getWidth() > getHeight();
            int fim = deitado ? getWidth() : getHeight();
            for (int i = 0; i < fim; i += traco + vao)
                if (deitado) c.drawRect(i, 0, Math.min(fim, i + traco), getHeight(), p); else c.drawRect(0, i, getWidth(), Math.min(fim, i + traco), p);
        }
    }
}
