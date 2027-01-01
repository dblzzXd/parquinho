package app.amado.relogio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Números desenhados do jeito da logo do Amado Camarão: anel redondo e haste reta. Cada sinal tem 100 de altura; w é a grossura do traço. */
final class Numero extends View {
    private static final float W = 18, VAO = 11;
    private final Paint tinta = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path desenho = new Path();
    private String texto = "";
    private float altura, largura;
    private boolean fixo;

    Numero(Context c, int cor, float altura) {
        super(c);
        tinta.setStyle(Paint.Style.STROKE);
        tinta.setStrokeWidth(W);
        tinta.setStrokeMiter(6);
        tinta.setColor(cor);
        this.altura = altura;
    }

    void cor(int c) { if (tinta.getColor() != c) { tinta.setColor(c); invalidate(); } }
    void altura(float a) { if (altura != a) { altura = a; requestLayout(); } }
    /** Algarismos todos da mesma largura: com os segundos à vista, o relógio não dança. */
    void fixo(boolean f) { if (fixo != f) { fixo = f; String t = texto; texto = ""; mostra(t); } }

    void mostra(String s) {
        if (s.equals(texto)) return;
        texto = s;
        setContentDescription(s);
        desenho.reset();
        float x = 0;
        for (char c : s.toCharArray()) {
            Path p = new Path();
            float a = sinal(p, c), vaga = fixo && c >= '0' && c <= '9' ? 73 : a;
            desenho.addPath(p, x + (vaga - a) / 2, 0);
            x += vaga + VAO;
        }
        largura = Math.max(0, x - VAO);
        requestLayout();
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension((int) Math.ceil(largura * altura / 100), (int) Math.ceil(altura)); }

    @Override protected void onDraw(Canvas c) {
        c.save();
        c.scale(altura / 100, altura / 100);
        c.drawPath(desenho, tinta);
        c.restore();
    }

    private static void arco(Path p, float x, float y, float r, float de, float ate) { p.arcTo(new RectF(x - r, y - r, x + r, y + r), de, ate - de, true); }
    private static void risco(Path p, float... v) { p.moveTo(v[0], v[1]); for (int i = 2; i < v.length; i += 2) p.lineTo(v[i], v[i + 1]); }
    private static void ponte(Path p, float x, float r, float t) { arco(p, x + r, 24 + t + r, r, 180, 360); p.lineTo(x + 2 * r, 100); } // o arco do m, do n e do h

    /** Desenha um sinal e devolve a largura dele. */
    private static float sinal(Path p, char c) {
        float t = W / 2, b = 100 - t, r = (72 - W) / 2, q, x, y;
        double g;
        switch (c) {
            case '0': p.addRoundRect(new RectF(t, t, 72 - t, b), r, r, Path.Direction.CW); return 72;
            case '1': risco(p, 0, t, 26, t, 26, 100); return 26 + t;
            case '2': arco(p, 36, t + r, r, 185, 408); p.lineTo(t + 3 + W / 4, b); risco(p, 1, b, 71, b); return 72;
            case '3': q = (100 - W) / 4; x = 57 - t - q; arco(p, x, t + q, q, 205, 450); arco(p, x, b - q, q, 270, 515); risco(p, x - q * .45f, 50, x + 1, 50); return 57;
            case '4': risco(p, 44, 0, t + 1, 74 - t * .3f, 76, 74 - t * .3f); risco(p, 56, 42, 56, 100); return 77;
            case '5': q = (70 - W) / 2; x = 70 - t - q; y = b - q; g = Math.toRadians(218);
                risco(p, 64, t, (float) (x + q * Math.cos(g)), t, (float) (x + q * Math.cos(g)), (float) (y + q * Math.sin(g))); arco(p, x, y, q, 226, 500); return 70;
            case '6': g = Math.toRadians(207); x = (float) (36 + r * Math.cos(g)); y = (float) (b - r + r * Math.sin(g)); p.addCircle(36, b - r, r, Path.Direction.CW); risco(p, x, y, x + y * .51f, 0); return 72;
            case '7': risco(p, 0, t, 66, t); risco(p, 64 - t * 1.05f, t * .6f, 20 + t * .4f, 100); return 66;
            case '8': q = (100 - W) / 2; p.addCircle(36, t + q * .45f, q * .45f, Path.Direction.CW); p.addCircle(36, b - q * .55f, q * .55f, Path.Direction.CW); return 68;
            case '9': g = Math.toRadians(27); x = (float) (36 + r * Math.cos(g)); y = (float) (t + r + r * Math.sin(g)); p.addCircle(36, t + r, r, Path.Direction.CW); risco(p, x, y, x - (100 - y) * .51f, 100); return 72;
            case 'h': q = (60 - W) / 2; risco(p, t, 0, t, 100); ponte(p, t, q, t); return 60;
            case 'n': q = (60 - W) / 2; risco(p, t, 24, t, 100); ponte(p, t, q, t); return 60;
            case 'm': q = (54 - W) / 2; risco(p, t, 24, t, 100); ponte(p, t, q, t); ponte(p, t + 2 * q, q, t); return 54 + 2 * q;
            case 'i': risco(p, t, 24, t, 100); risco(p, t, 0, t, 15); return W;
            case ':': risco(p, 0, 40, W, 40); risco(p, 0, b, W, b); return W;
            case '?': arco(p, 36, t + r, r, 185, 440); p.lineTo(40, 70); risco(p, 40, 84, 40, 100); return 72;
            default: return 22;
        }
    }
}
