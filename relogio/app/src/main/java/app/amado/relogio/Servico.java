package app.amado.relogio;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Mantém o relógio por cima dos outros aplicativos. Cresce para dar um aviso. Arrastar muda de lugar; tocar abre ou fecha a lista; segurar abre os ajustes. */
public class Servico extends Service implements SharedPreferences.OnSharedPreferenceChangeListener {
    static final String DESLIGAR = "desligar";
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm"), HMS = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Handler relogio = new Diario.Linha(Looper.getMainLooper(), this);
    private WindowManager wm;
    private Ilha caixa, grande; // o relógio; e o aviso, que nasce por cima dele
    private LinearLayout rel;
    private FrameLayout bola; // quantos pratos atrasados
    private static final int CRESCE = 20000, CADA = 3000; // a janelinha fica crescida 20 s, trocando de aviso a cada 3 s
    private Numero hora, atrasos, avisoHora, avisoMesa, avisoTempo;
    private Pontos pontos;
    private TextView avisoNome, avisoTxt;
    private String noAviso = "";
    private boolean crescido;
    private LinearLayout aviso;
    private List<Memoria.Aviso> fila = new ArrayList<>();
    private int vez;
    private long ate, trocaEm;
    private Painel painel;
    private boolean flutua; // false: tablet de garçom, sem nada por cima da tela
    private String mesaVista = "", mesaFechada = "";
    static Servico agora;

    static void liga(Context c) {
        if (Ajustes.ligado(c) && (!Ajustes.flutua(c) || Settings.canDrawOverlays(c))) c.startForegroundService(new Intent(c, Servico.class));
    }

    private final Runnable passa = new Runnable() {
        @Override public void run() {
            mostra();
            long volta = Ajustes.segundos(Servico.this) ? 1000 : 60000;
            relogio.postDelayed(this, volta - System.currentTimeMillis() % volta + 5);
        }
    };
    private final BroadcastReceiver tela = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            relogio.removeCallbacks(passa);
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) Rede.acordou();
            if (!Intent.ACTION_SCREEN_OFF.equals(i.getAction())) relogio.post(passa); // tela acesa ou hora do tablet corrigida
        }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        Diario.vigia(this);
        Ajustes.migra(this);
        Ajustes.devolvePratos(this);
        avisoFixo();
        flutua = Ajustes.flutua(this);
        if (flutua && !Settings.canDrawOverlays(this)) { stopSelf(); return; }
        wm = getSystemService(WindowManager.class);
        Rede.liga(this);
        if (flutua) { monta(); painel = new Painel(this, null); }
        Ajustes.de(this).registerOnSharedPreferenceChangeListener(this);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        registerReceiver(tela, f);
        agora = this;
        relogio.post(passa);
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        if (i != null && DESLIGAR.equals(i.getAction())) {
            Ajustes.de(this).edit().putBoolean("ligado", false).apply();
            stopSelf();
            return START_NOT_STICKY;
        }
        return agora != this ? START_NOT_STICKY : START_STICKY;
    }

    @Override public void onDestroy() {
        relogio.removeCallbacksAndMessages(null);
        Rede.desliga();
        if (agora == this) {
            agora = null;
            Ajustes.de(this).unregisterOnSharedPreferenceChangeListener(this);
            unregisterReceiver(tela);
        }
        if (caixa != null) {
            painel.larga();
            grande.larga();
            caixa.larga();
            caixa = null;
        }
        super.onDestroy();
    }

    private void avisoFixo() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel canal = new NotificationChannel("relogio", "Relógio ligado", NotificationManager.IMPORTANCE_LOW);
        canal.setShowBadge(false);
        nm.createNotificationChannel(canal);
        PendingIntent abre = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent para = PendingIntent.getService(this, 1, new Intent(this, Servico.class).setAction(DESLIGAR), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "relogio").setSmallIcon(R.drawable.aviso_peq).setContentTitle(Ajustes.flutua(this) ? "Relógio na tela" : "Lendo os pedidos")
                .setContentText("Toque para ver os pratos.").setContentIntent(abre).setOngoing(true)
                .setActions(Ajustes.flutua(this) ? new Notification.Action[]{new Notification.Action.Builder(null, "Desligar", para).build()} : new Notification.Action[0]).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
    }

    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    private TextView texto(float sp, boolean forte) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        t.setTypeface(Ajustes.letra(this, forte));
        t.setIncludeFontPadding(false);
        return t;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void monta() {
        WindowManager.LayoutParams l = new WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
        l.gravity = Gravity.TOP | Gravity.START;
        l.windowAnimations = 0;
        l.setTitle("Relogio na tela");
        caixa = new Ilha(this, wm, l);

        rel = new LinearLayout(this);
        rel.setGravity(Gravity.CENTER_VERTICAL);
        rel.setLayoutParams(new ViewGroup.LayoutParams(-2, -2));
        hora = new Numero(this, Color.WHITE, 0);
        atrasos = new Numero(this, Color.WHITE, 0);
        bola = new FrameLayout(this);
        bola.addView(atrasos, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        rel.addView(hora, new LinearLayout.LayoutParams(-2, -2));
        rel.addView(bola, new LinearLayout.LayoutParams(0, 0));

        // o aviso: mesa e tempo enormes, o prato e o que fazer
        aviso = new LinearLayout(this);
        aviso.setOrientation(LinearLayout.VERTICAL);
        LinearLayout cima = new LinearLayout(this), meio = new LinearLayout(this);
        cima.setGravity(Gravity.CENTER_VERTICAL);
        meio.setGravity(Gravity.BOTTOM);
        avisoHora = new Numero(this, Color.WHITE, dp(24));
        avisoMesa = new Numero(this, Color.WHITE, dp(112));
        avisoTempo = new Numero(this, Color.WHITE, dp(62));
        pontos = new Pontos(this);
        cima.addView(avisoHora, new LinearLayout.LayoutParams(-2, -2));
        cima.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        cima.addView(pontos, new LinearLayout.LayoutParams(-2, -2));
        meio.addView(avisoMesa, new LinearLayout.LayoutParams(-2, -2));
        meio.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        meio.addView(avisoTempo, new LinearLayout.LayoutParams(-2, -2));
        avisoNome = texto(30, true);
        avisoNome.setMaxLines(2);
        avisoNome.setEllipsize(TextUtils.TruncateAt.END);
        avisoTxt = texto(21, false);
        aviso.addView(cima);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(22);
        p.bottomMargin = dp(24);
        aviso.addView(meio, p);
        aviso.addView(avisoNome);
        avisoTxt.setPadding(0, dp(7), 0, 0);
        aviso.addView(avisoTxt);
        aviso.setPadding(dp(36), dp(28), dp(36), dp(30));
        aviso.setLayoutParams(new ViewGroup.LayoutParams(larguraAviso(), -2));

        caixa.camada(rel);
        WindowManager.LayoutParams g = new WindowManager.LayoutParams();
        g.copyFrom(l);
        g.setTitle("Aviso do prato");
        grande = new Ilha(this, wm, g);
        grande.camada(aviso);
        grande.setOnTouchListener(new Arrasta());
        aparencia();
        caixa.setOnTouchListener(new Arrasta());
        hora.mostra(ZonedDateTime.now(Ajustes.BRASILIA).format(Ajustes.segundos(this) ? HMS : HM));
        caixa.mostra(rel);
        forma();
        caixa.prende();
    }

    /** Os pontinhos dizem em qual aviso está e quantos são; o da vez é um traço. */
    private static final class Pontos extends View {
        private final Paint tinta = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float p = getResources().getDisplayMetrics().density;
        private int n, vez;
        Pontos(Context c) { super(c); }
        void mostra(int n, int vez, int cor) {
            if (this.n != n) requestLayout();
            this.n = n; this.vez = vez;
            tinta.setColor(cor);
            setContentDescription(n > 1 ? "Aviso " + (vez + 1) + " de " + n : null);
            invalidate();
        }
        @Override protected void onMeasure(int a, int b) { int k = Math.min(n, 8); setMeasuredDimension(Math.round(k < 2 ? 0 : (k * 17 + 9) * p), Math.round(10 * p)); }
        @Override protected void onDraw(Canvas c) {
            float x = 0;
            int k = Math.min(n, 8);
            for (int i = 0; i < k; i++) { boolean eu = i == Math.min(vez, k - 1); float w = (eu ? 26 : 10) * p; tinta.setAlpha(eu ? 255 : 90); c.drawRoundRect(x, 0, x + w, 10 * p, 5 * p, 5 * p, tinta); x += w + 7 * p; }
        }
    }

    private int larguraAviso() { return Math.min(getResources().getDisplayMetrics().widthPixels - dp(60), dp(560)); }

    private void aparencia() {
        int s = Ajustes.tamanho(this);
        float a = s * 1.1f;
        hora.altura(dp(a));
        hora.fixo(true); // largura sempre igual: o relógio não muda de tamanho a cada minuto
        rel.setPadding(dp(a * .66f), dp(a * .42f), dp(a * .38f), dp(a * .42f));
        atrasos.altura(dp(a * .46f));
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) bola.getLayoutParams();
        p.width = p.height = dp(a * .94f);
        p.leftMargin = dp(a * .3f);
        bola.setLayoutParams(p);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Ajustes.FUNDO[Regras.VERMELHO]);
        bola.setBackground(g);
    }

    /** O lugar é guardado em fração da tela, para valer deitado e em pé. */
    private int[] lugarDe(Ilha i, View v) {
        int[] t = i.mede(v);
        SharedPreferences p = Ajustes.de(this);
        DisplayMetrics d = getResources().getDisplayMetrics();
        int x = Math.round(p.getFloat("x", .5f) * Math.max(0, d.widthPixels - t[0])), y = Math.round(p.getFloat("y", 0f) * Math.max(0, d.heightPixels - t[1]));
        return new int[]{x, Math.max(y, Math.min(dp(6), d.heightPixels - t[1])), t[0], t[1]};
    }

    /** O relógio fica sempre embaixo, parado; o aviso nasce dele, cresce e depois volta para ele. */
    private void forma() {
        rel.setPadding(rel.getPaddingLeft(), rel.getPaddingTop(), bola.getVisibility() == View.VISIBLE ? dp(Ajustes.tamanho(this) * .42f) : rel.getPaddingLeft(), rel.getPaddingBottom());
        int[] r = lugarDe(caixa, rel);
        if (r[0] != caixa.destinoX() || r[1] != caixa.destinoY() || r[2] != caixa.destinoW() || r[3] != caixa.destinoH()) caixa.fica(r[0], r[1], r[2], r[3], r[3] / 2f, Color.BLACK);
        if (crescido) {
            int[] a = lugarDe(grande, aviso);
            boolean novo = !grande.presa();
            if (novo) grande.nasce(caixa);
            grande.prende(a[0], a[1], a[2], a[3], dp(44), Ajustes.FUNDO[fila.get(vez).cor]);
            grande.mostra(aviso);
        } else if (grande.presa() && !grande.saindo()) grande.volta(caixa);
    }

    private void letras(int cor) {
        for (Numero n : new Numero[]{avisoHora, avisoMesa, avisoTempo}) n.cor(cor);
        avisoNome.setTextColor(cor);
        avisoTxt.setTextColor(cor);
    }

    private void mostra() {
        ZonedDateTime a = ZonedDateTime.now(Ajustes.BRASILIA);
        if (flutua) { hora.mostra(a.format(Ajustes.segundos(this) ? HMS : HM)); avisoHora.mostra(a.format(HM)); }
        Memoria.decide(this);
        redesenha();
    }

    /** Chegou uma leitura nova da tela do aplicativo de pedidos. */
    void analisa() {
        if (!flutua) { redesenha(); return; }
        String m = Memoria.tela.isEmpty() ? "" : "m" + Memoria.mesa;
        if (!m.equals(mesaVista)) { // abriu outra mesa, ou saiu dela
            mesaVista = m;
            mesaFechada = "";
            painel.fecha();
        }
        redesenha();
    }

    private final Runnable troca = new Runnable() {
        @Override public void run() {
            if (SystemClock.uptimeMillis() >= trocaEm) {
                vez = fila.isEmpty() ? 0 : (vez + 1) % fila.size();
                trocaEm = SystemClock.uptimeMillis() + CADA;
            }
            redesenha();
        }
    };

    /** O relógio cresce para dar os avisos novos e depois volta, só com o número do que falta conferir. */
    void redesenha() {
        MainActivity.atualiza();
        if (caixa == null || painel == null) return;
        List<Memoria.Aviso> novos = Memoria.novos(this);
        long a = SystemClock.uptimeMillis();
        if (!novos.isEmpty()) {
            if (a >= ate) { fila = novos; vez = 0; }
            else for (Memoria.Aviso n : novos) { fila.removeIf(v -> v.chave.equals(n.chave)); fila.add(n); }
            fila.sort(Comparator.comparing((Memoria.Aviso v) -> -v.passou));
            if (vez >= fila.size()) vez = 0;
            ate = a + Math.max(CRESCE, Math.min(8, fila.size()) * CADA);
            trocaEm = a + CADA;
        }
        if (a >= ate) fila.clear();
        boolean cresce = !fila.isEmpty() && !painel.salao(); // com a lista aberta, ela mesma mostra a mudança
        relogio.removeCallbacks(troca);
        if (cresce) relogio.postDelayed(troca, Math.max(50, Math.min(trocaEm, ate) - a));

        int faltam = 0;
        for (Memoria.Aviso v : Memoria.avisos(this)) if (v.cor == Regras.VERMELHO) faltam++;
        atrasos.mostra(String.valueOf(faltam));
        bola.setContentDescription(faltam + (faltam == 1 ? " prato atrasado" : " pratos atrasados"));
        bola.setVisibility(faltam == 0 ? View.GONE : View.VISIBLE);
        if (cresce) {
            Memoria.Aviso v = fila.get(vez);
            int letra = Ajustes.LETRA[v.cor];
            letras(letra);
            pontos.mostra(fila.size(), vez, letra);
            avisoMesa.mostra(v.mesa.isEmpty() ? "?" : v.mesa);
            avisoMesa.setContentDescription("Mesa " + v.mesa);
            avisoTempo.mostra(v.tempo);
            avisoNome.setText(Regras.naTela(v.nome));
            avisoTxt.setText(v.texto);
            if (crescido && !noAviso.equals(v.chave)) grande.troca(aviso);
            noAviso = v.chave;
        }
        crescido = cresce;
        forma();
        if (painel.consultando()) painel.mostraSalao();
        else if (!mesaVista.isEmpty()) { if (!mesaVista.equals(mesaFechada)) painel.mostraMesa(); }
        else if (painel.aberto()) painel.mostraSalao();
    }

    /** Toque no relógio: abre ou fecha a lista. */
    void tocou() {
        if (!flutua) return;
        if (Leitor.agora != null) Leitor.agora.leiaJa();
        ate = 0;
        if (painel.aberto()) { mesaFechada = mesaVista; painel.fecha(); }
        else if (!mesaVista.isEmpty()) mesaFechada = "";
        else painel.mostraSalao();
        redesenha();
    }

    /** Mostra o relatório da mesa; vazio: os números para tocar. */
    void consulta(String m) { if (!flutua) return; ate = 0; painel.consulta(m); redesenha(); }

    void fechouPainel() { mesaFechada = mesaVista; }

    /** O relógio, para onde a lista volta. */
    Ilha ilha() { return caixa; }
    /** De onde a lista nasce: do aviso, se ele estiver na tela. */
    Ilha origem() { return grande.presa() ? grande : caixa; }

    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); if (caixa != null) { aviso.getLayoutParams().width = larguraAviso(); forma(); painel.girou(); } }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String k) {
        if (!flutua) return;
        if (caixa == null || "x".equals(k) || "y".equals(k) || "painelY".equals(k)) return;
        aparencia();
        relogio.removeCallbacks(passa);
        relogio.post(passa);
    }

    private class Arrasta implements View.OnTouchListener {
        private float tx, ty;
        private int x0, y0;
        private boolean andou, segurou;
        private Ilha peca(View v) { return (Ilha) v; }
        private final Runnable segura = () -> {
            segurou = true;
            startActivity(new Intent(Servico.this, TelaAjustes.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        };

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    tx = e.getRawX(); ty = e.getRawY(); x0 = peca(v).destinoX(); y0 = peca(v).destinoY(); andou = segurou = false;
                    relogio.postDelayed(segura, 700);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - tx, dy = e.getRawY() - ty;
                    if (!andou && Math.hypot(dx, dy) < ViewConfiguration.get(Servico.this).getScaledTouchSlop()) return true;
                    if (segurou) return true;
                    andou = true;
                    relogio.removeCallbacks(segura);
                    DisplayMetrics d = getResources().getDisplayMetrics();
                    peca(v).segue(Math.max(0, Math.min(Math.round(x0 + dx), d.widthPixels - peca(v).destinoW())), Math.max(0, Math.min(Math.round(y0 + dy), d.heightPixels - peca(v).destinoH())));
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    relogio.removeCallbacks(segura);
                    if (andou) {
                        DisplayMetrics m = getResources().getDisplayMetrics();
                        Ajustes.de(Servico.this).edit().putFloat("x", peca(v).destinoX() / (float) Math.max(1, m.widthPixels - peca(v).destinoW()))
                                .putFloat("y", peca(v).destinoY() / (float) Math.max(1, m.heightPixels - peca(v).destinoH())).apply();
                    } else if (!segurou && e.getActionMasked() == MotionEvent.ACTION_UP)
                        tocou();
                    return true;
                default: return false;
            }
        }
    }
}
