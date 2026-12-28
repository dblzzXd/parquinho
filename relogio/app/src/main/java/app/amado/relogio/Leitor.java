package app.amado.relogio;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Rect;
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
 * Lê os textos do aplicativo de pedidos escolhido, e só dele. Nunca toca nem digita nada.
 * Cada leitura ocupa um pouco o aplicativo lido, por isso há um intervalo mínimo entre elas.
 */
public class Leitor extends AccessibilityService {
    private static final int ESPERA = 350, INTERVALO = 1200, CONFERE = 4000, TETO = 1500;
    static Leitor agora;

    private final Handler tela = new Handler(Looper.getMainLooper());
    private HandlerThread linha;
    private Handler fundo;
    private volatile String app = "";
    private long ultima, tocouEm;
    private String mesaTocada = "";
    private boolean tinhaItens;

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

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (fundo == null || app.isEmpty() || e.getPackageName() == null || !app.contentEquals(e.getPackageName())) return;
        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            // a tela Parcial do iMenu não diz o número da mesa: vale o da linha tocada na lista
            for (CharSequence t : e.getText()) { String m = t == null ? null : Regras.mesaSozinha(t.toString()); if (m != null) { mesaTocada = m; tocouEm = SystemClock.uptimeMillis(); } }
        }
        fundo.removeCallbacks(le);
        fundo.postDelayed(le, Math.max(ESPERA, ultima + INTERVALO - SystemClock.uptimeMillis()));
    }

    private final Runnable le = this::leia;

    private void leia() {
        ultima = SystemClock.uptimeMillis();
        fundo.removeCallbacks(le);
        Regras.Tela melhor = new Regras.Tela();
        StringBuilder bruto = new StringBuilder();
        boolean achou = false;
        try {
            for (AccessibilityWindowInfo w : getWindows()) { // da janela de cima para a de baixo
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null || r.getPackageName() == null || !app.contentEquals(r.getPackageName())) continue;
                achou = true;
                List<Regras.Pedaco> l = new ArrayList<>();
                junta(r, l, new int[]{TETO}, 0);
                for (Regras.Pedaco p : l) bruto.append(p.x0).append(',').append(p.y0).append(' ').append(p.x1).append(',').append(p.y1).append("  ").append(p.texto.replace("\n", " ⏎ ")).append('\n');
                Regras.Tela t = Regras.entende(l, Memoria.agora());
                int mesas = 0;
                for (Regras.Pedaco p : l) if (Regras.mesaSozinha(p.texto) != null) mesas++;
                if (mesas > 1 && SystemClock.uptimeMillis() - tocouEm > 2500) mesaTocada = ""; // voltou para a lista
                if (!t.itens.isEmpty()) { melhor = t; break; }
            }
        } catch (RuntimeException e) { bruto.append("erro: ").append(e); }
        if (melhor.mesa.isEmpty() && !mesaTocada.isEmpty()) {
            Regras.Tela t = new Regras.Tela();
            t.mesa = mesaTocada;
            for (Regras.Item i : melhor.itens) t.itens.add(new Regras.Item(mesaTocada, i.nome, i.hora, i.saiu));
            melhor = t;
        }
        boolean tem = !melhor.itens.isEmpty();
        final Regras.Tela t = melhor;
        final String b = bruto.toString();
        final boolean janela = achou;
        if (tem || tinhaItens || achou) tela.post(() -> {
            if (janela) { Memoria.lido = b; Memoria.lidoResumo = resumo(t, b); }
            Memoria.recebe(this, t);
            if (Servico.agora != null) Servico.agora.analisa();
        });
        tinhaItens = tem;
        if (tem) fundo.postDelayed(le, CONFERE); // sair do aplicativo não gera aviso: confere de tempos em tempos
    }

    private static String resumo(Regras.Tela t, String b) {
        if (b.isEmpty()) return "O aplicativo não entregou nenhum texto.";
        StringBuilder s = new StringBuilder(t.itens.isEmpty() ? "Nenhum item com hora nesta tela." : "Mesa " + (t.mesa.isEmpty() ? "?" : t.mesa));
        for (Regras.Item i : t.itens) s.append('\n').append(i.relogio()).append("  ").append(i.nome).append(i.saiu ? " (saiu)" : "");
        return s.toString();
    }

    /** Devolve true se achou texto neste pedaço da tela. */
    private static boolean junta(AccessibilityNodeInfo n, List<Regras.Pedaco> l, int[] resta, int fundura) {
        if (n == null || resta[0]-- <= 0 || fundura > 60 || !n.isVisibleToUser()) return false;
        CharSequence t = n.isPassword() ? null : n.getText();
        boolean tem = poe(n, t, l), dentro = false;
        for (int i = 0; i < n.getChildCount(); i++) dentro |= junta(n.getChild(i), l, resta, fundura + 1);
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
