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
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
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

    private final Handler relogio = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private WindowManager.LayoutParams lugar;
    private LinearLayout caixa;
    private static final int CRESCE = 20000, CADA = 3000; // a janelinha fica crescida 20 s, trocando de aviso a cada 3 s
    private TextView hora, marcas, atrasos, avisoTit, avisoTxt, passei;
    private List<Memoria.Aviso> fila = new ArrayList<>();
    private int vez;
    private long ate, trocaEm;
    private Painel painel;
    private String mesaVista = "", mesaFechada = "";
    static Servico agora;

    static void liga(Context c) {
        if (Ajustes.ligado(c) && Settings.canDrawOverlays(c)) c.startForegroundService(new Intent(c, Servico.class));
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
            if (!Intent.ACTION_SCREEN_OFF.equals(i.getAction())) relogio.post(passa); // tela acesa ou hora do tablet corrigida
        }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        Ajustes.migra(this);
        avisoFixo();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        wm = getSystemService(WindowManager.class);
        monta();
        Ajustes.de(this).registerOnSharedPreferenceChangeListener(this);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        registerReceiver(tela, f);
        painel = new Painel(this);
        agora = this;
        relogio.post(passa);
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        if (i != null && DESLIGAR.equals(i.getAction())) {
            Ajustes.de(this).edit().putBoolean("ligado", false).apply();
            stopSelf();
            return START_NOT_STICKY;
        }
        return caixa == null ? START_NOT_STICKY : START_STICKY;
    }

    @Override public void onDestroy() {
        relogio.removeCallbacksAndMessages(null);
        if (agora == this) agora = null;
        if (caixa != null) {
            painel.fecha();
            Ajustes.de(this).unregisterOnSharedPreferenceChangeListener(this);
            unregisterReceiver(tela);
            wm.removeView(caixa);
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
        Notification n = new Notification.Builder(this, "relogio").setSmallIcon(R.drawable.aviso_peq).setContentTitle("Relógio na tela")
                .setContentText("Toque para abrir os ajustes.").setContentIntent(abre).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Desligar", para).build()).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
    }

    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    private TextView texto(int cor) {
        TextView t = new TextView(this);
        t.setTextColor(cor);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setFontFeatureSettings("tnum"); // os números não dançam quando a hora muda
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void monta() {
        caixa = new LinearLayout(this);
        caixa.setOrientation(LinearLayout.VERTICAL);
        caixa.setGravity(Gravity.CENTER);
        GradientDrawable fundo = new GradientDrawable();
        fundo.setColor(0xF2000000);
        fundo.setCornerRadius(dp(14));
        fundo.setStroke(dp(1.5f), 0x66FFFFFF); // aparece também em tela preta
        caixa.setBackground(fundo);
        hora = texto(Color.WHITE);
        marcas = texto(0xFFFFD91A);
        marcas.setLineSpacing(0, 1.2f);
        caixa.addView(hora);
        caixa.addView(marcas);
        atrasos = texto(0xFFFF6B5E);
        caixa.addView(atrasos);
        avisoTit = texto(Color.WHITE);
        avisoTxt = texto(Color.WHITE);
        avisoTit.setTextSize(24);
        avisoTxt.setTextSize(20);
        avisoTit.setPadding(0, dp(8), 0, 0);
        avisoTxt.setPadding(0, dp(4), 0, 0);
        avisoTxt.setLineSpacing(0, 1.15f);
        avisoTxt.setMaxWidth(dp(380));
        passei = texto(0xFF1B1110);
        passei.setText("Já passei");
        passei.setTextSize(18);
        passei.setMinHeight(dp(48));
        passei.setPadding(dp(24), 0, dp(24), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFFFD91A);
        g.setCornerRadius(dp(10));
        passei.setBackground(g);
        passei.setOnClickListener(v -> {
            if (vez >= fila.size()) return;
            Memoria.atendeu(this, fila.get(vez).mesa);
            fila.remove(vez);
            if (vez >= fila.size()) vez = 0;
            redesenha();
        });
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, -2);
        pp.topMargin = dp(10);
        // largura do próprio texto: no padrão do Android ela seguiria só o botão, e o aviso sairia cortado
        caixa.addView(avisoTit, new LinearLayout.LayoutParams(-2, -2));
        caixa.addView(avisoTxt, new LinearLayout.LayoutParams(-2, -2));
        caixa.addView(passei, pp);

        lugar = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
        lugar.gravity = Gravity.TOP | Gravity.START;
        lugar.setTitle("Relogio na tela");
        aparencia();
        coloca();
        caixa.setOnTouchListener(new Arrasta());
        // só depois de medir dá para saber se cabe
        caixa.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol || b - t != ob - ot) v.post(this::coloca); });
        wm.addView(caixa, lugar);
    }

    private void aparencia() {
        int s = Ajustes.tamanho(this);
        hora.setTextSize(TypedValue.COMPLEX_UNIT_SP, s);
        marcas.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(14, s * .45f));
        marcas.setPadding(0, dp(s * .12f), 0, 0);
        atrasos.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(14, s * .45f));
        atrasos.setPadding(0, dp(s * .12f), 0, 0);
        caixa.setPadding(dp(s * .38f), dp(s * .22f), dp(s * .38f), dp(s * .24f));
    }

    private void mostra() {
        ZonedDateTime a = ZonedDateTime.now(Ajustes.BRASILIA);
        hora.setText(a.format(Ajustes.segundos(this) ? HMS : HM));
        StringBuilder b = new StringBuilder();
        if (Ajustes.aberto(this)) for (int m : Ajustes.marcas(this)) b.append(b.length() > 0 ? "\n" : "").append(m).append(" min atrás: ").append(a.minusMinutes(m).format(HM));
        marcas.setText(b);
        marcas.setVisibility(b.length() > 0 ? View.VISIBLE : View.GONE);
        redesenha();
    }

    /** Chegou uma leitura nova da tela do aplicativo de pedidos. */
    void analisa() {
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
        boolean cresce = !fila.isEmpty();
        relogio.removeCallbacks(troca);
        if (cresce) relogio.postDelayed(troca, Math.max(50, Math.min(trocaEm, ate) - a));

        int faltam = 0;
        for (Memoria.Aviso v : Memoria.avisos(this)) if (v.cor == Regras.VERMELHO) faltam++;
        atrasos.setText(faltam + (faltam == 1 ? " aviso" : " avisos"));
        atrasos.setVisibility(faltam == 0 || cresce ? View.GONE : View.VISIBLE);
        avisoTit.setVisibility(cresce ? View.VISIBLE : View.GONE);
        avisoTxt.setVisibility(cresce ? View.VISIBLE : View.GONE);
        passei.setVisibility(cresce && fila.get(vez).deMesa ? View.VISIBLE : View.GONE);
        if (cresce) {
            Memoria.Aviso v = fila.get(vez);
            avisoTit.setText(v.titulo + (fila.size() > 1 ? "  (" + (vez + 1) + " de " + fila.size() + ")" : ""));
            avisoTit.setTextColor(v.cor == Regras.VERMELHO ? 0xFFFF6B5E : 0xFFFFD91A);
            avisoTxt.setText(v.texto);
        }
        if (!mesaVista.isEmpty()) { if (!mesaVista.equals(mesaFechada)) painel.mostraMesa(); }
        else if (painel.aberto()) painel.mostraSalao();
    }

    /** Toque no relógio: abre ou fecha a lista. */
    private void tocou() {
        ate = 0;
        if (painel.aberto()) { mesaFechada = mesaVista; painel.fecha(); }
        else if (!mesaVista.isEmpty()) mesaFechada = "";
        else painel.mostraSalao();
        redesenha();
    }

    void fechouPainel() { mesaFechada = mesaVista; }

    /** O lugar é guardado em fração da tela, para valer deitado e em pé. */
    private void coloca() {
        if (caixa == null) return;
        SharedPreferences p = Ajustes.de(this);
        DisplayMetrics d = getResources().getDisplayMetrics();
        lugar.x = Math.round(p.getFloat("x", .5f) * Math.max(0, d.widthPixels - caixa.getWidth()));
        lugar.y = Math.round(p.getFloat("y", 0f) * Math.max(0, d.heightPixels - caixa.getHeight()));
        if (caixa.isAttachedToWindow()) wm.updateViewLayout(caixa, lugar);
    }

    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); if (caixa != null) { caixa.post(this::coloca); painel.girou(); } }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String k) {
        if (caixa == null || "x".equals(k) || "y".equals(k) || "painelY".equals(k)) return;
        aparencia();
        relogio.removeCallbacks(passa);
        relogio.post(passa);
    }

    private class Arrasta implements View.OnTouchListener {
        private float tx, ty;
        private int x0, y0;
        private boolean andou, segurou;
        private final Runnable segura = () -> {
            segurou = true;
            startActivity(new Intent(Servico.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        };

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    tx = e.getRawX(); ty = e.getRawY(); x0 = lugar.x; y0 = lugar.y; andou = segurou = false;
                    relogio.postDelayed(segura, 700);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - tx, dy = e.getRawY() - ty;
                    if (!andou && Math.hypot(dx, dy) < ViewConfiguration.get(Servico.this).getScaledTouchSlop()) return true;
                    if (segurou) return true;
                    andou = true;
                    relogio.removeCallbacks(segura);
                    DisplayMetrics d = getResources().getDisplayMetrics();
                    lugar.x = Math.max(0, Math.min(Math.round(x0 + dx), d.widthPixels - v.getWidth()));
                    lugar.y = Math.max(0, Math.min(Math.round(y0 + dy), d.heightPixels - v.getHeight()));
                    wm.updateViewLayout(caixa, lugar);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    relogio.removeCallbacks(segura);
                    if (andou) {
                        DisplayMetrics m = getResources().getDisplayMetrics();
                        Ajustes.de(Servico.this).edit().putFloat("x", lugar.x / (float) Math.max(1, m.widthPixels - v.getWidth()))
                                .putFloat("y", lugar.y / (float) Math.max(1, m.heightPixels - v.getHeight())).apply();
                    } else if (!segurou && e.getActionMasked() == MotionEvent.ACTION_UP)
                        tocou();
                    return true;
                default: return false;
            }
        }
    }
}
