package app.amado.relogio;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.function.IntConsumer;

/** Tela de ajustes: liga e desliga, tamanho, segundos e as marcas de minutos. */
public class MainActivity extends Activity {
    private static final int SOL = Visual.SOL, CINZA = 0xFF333333;
    private Button liga, segundos;
    private TextView estado;
    private GridLayout grade, limites;
    private TextView analista, movimento;
    private LinearLayout letras;
    private Button app, leitura;

    private int dp(int v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    private TextView texto(String s, int sp, boolean forte) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(forte ? sp : sp + 3); // a letra de placa é mais estreita: pode ser maior
        t.setTextColor(forte ? Color.WHITE : 0xFFD6D6D6);
        t.setTypeface(forte ? Visual.forte(this) : Visual.corrido(this));
        t.setIncludeFontPadding(false);
        return t;
    }

    private Button botao(View.OnClickListener f) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextSize(22);
        b.setTypeface(Visual.forte(this));
        b.setMinHeight(dp(60));
        b.setStateListAnimator(null);
        b.setOnClickListener(f);
        return b;
    }

    private void pinta(Button b, CharSequence s, boolean on) {
        b.setText(s);
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? SOL : CINZA);
        b.setBackground(g);
        b.setTextColor(on ? Visual.PRETO : Color.WHITE);
        b.setSelected(on);
    }

    private static LinearLayout.LayoutParams linha(int cima) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = cima;
        return p;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ajustes.migra(this);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(24), dp(120), dp(24), dp(40)); // em cima fica o relógio
        c.addView(texto("Relógio na tela", 44, true));
        estado = texto("", 18, false);
        c.addView(estado, linha(dp(8)));
        liga = botao(v -> aperta());
        c.addView(liga, linha(dp(20)));

        c.addView(texto("Analista dos pratos", 32, true), linha(dp(36)));
        analista = texto("", 17, false);
        c.addView(analista, linha(dp(6)));
        leitura = botao(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        c.addView(leitura, linha(dp(12)));
        app = botao(v -> escolheApp());
        c.addView(app, linha(dp(10)));
        c.addView(texto("Movimento da casa", 24, true), linha(dp(20)));
        movimento = texto("", 16, false);
        c.addView(movimento, linha(dp(2)));
        limites = grade(Ajustes.MOVIMENTOS, m -> { Ajustes.de(this).edit().putInt("movimento", m).commit(); Memoria.refazBase(this); if (Servico.agora != null) Servico.agora.redesenha(); });
        limites.setColumnCount(2);
        c.addView(limites, linha(dp(6)));
        c.addView(texto("Só prato principal conta. Lasanhas e tilápia crocante têm 30 min a mais.", 16, false), linha(dp(6)));
        Button lido = botao(v -> mostraLido());
        pinta(lido, "Ver o que foi lido", false);
        c.addView(lido, linha(dp(12)));

        c.addView(texto("Letra dos números", 32, true), linha(dp(36)));
        letras = new LinearLayout(this);
        letras.setBaselineAligned(false);
        for (int i = 0; i < Visual.LETRAS.length; i++) {
            int qual = i;
            Button x = botao(v -> { Ajustes.de(this).edit().putInt("letra", qual).commit(); desenha(); });
            x.setTypeface(Visual.letra(this, i));
            x.setTextSize(19);
            x.setIncludeFontPadding(false);
            x.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(116), 1);
            p.setMargins(dp(4), dp(4), dp(4), dp(4));
            letras.addView(x, p);
        }
        c.addView(letras, linha(dp(8)));

        c.addView(texto("Tamanho do relógio", 32, true), linha(dp(36)));
        SeekBar s = new SeekBar(this);
        s.setMax(Ajustes.MAIOR - Ajustes.MENOR);
        s.setProgress(Ajustes.tamanho(this) - Ajustes.MENOR);
        s.setContentDescription("Tamanho do relógio");
        s.setPadding(dp(16), dp(16), dp(16), dp(16));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar x, int p, boolean deles) { if (deles) Ajustes.de(MainActivity.this).edit().putInt("tamanho", Ajustes.MENOR + p).apply(); }
            @Override public void onStartTrackingTouch(SeekBar x) {}
            @Override public void onStopTrackingTouch(SeekBar x) {}
        });
        c.addView(s, linha(dp(4)));
        segundos = botao(v -> { Ajustes.de(this).edit().putBoolean("segundos", !Ajustes.segundos(this)).apply(); desenha(); });
        c.addView(segundos, linha(dp(12)));

        c.addView(texto("Marcas de minutos", 32, true), linha(dp(32)));
        c.addView(texto("Mostra embaixo do relógio que horas eram há 30 min, por exemplo. Não precisa ligar: os avisos funcionam sem isso.", 17, false), linha(dp(6)));
        grade = grade(Ajustes.MINUTOS, m -> {
            TreeSet<Integer> l = Ajustes.marcas(this);
            if (!l.remove(m)) l.add(m);
            Ajustes.marcas(this, l);
        });
        c.addView(grade, linha(dp(10)));
        c.addView(texto("Arraste o relógio para mudar de lugar. Um toque abre a lista de pratos. Segurar abre esta tela.", 17, false), linha(dp(28)));

        LinearLayout meio = new LinearLayout(this); // no tablet deitado, a coluna não estica demais
        meio.setGravity(Gravity.CENTER_HORIZONTAL);
        meio.addView(c, new LinearLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels, dp(640)), ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView r = new ScrollView(this);
        r.addView(meio);
        setContentView(r);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    private GridLayout grade(int[] valores, IntConsumer f) {
        GridLayout g = new GridLayout(this);
        g.setColumnCount(4);
        for (int m : valores) {
            Button x = botao(v -> { f.accept(m); desenha(); });
            x.setTag(m);
            x.setTextSize(20);
            x.setPadding(0, 0, 0, 0);
            GridLayout.LayoutParams p = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            p.width = 0;
            p.setMargins(dp(4), dp(4), dp(4), dp(4));
            g.addView(x, p);
        }
        return g;
    }

    /** Aplicativos do tablet que têm ícone, em ordem de nome. */
    private List<ResolveInfo> apps() {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> l = new ArrayList<>(pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0));
        l.removeIf(r -> r.activityInfo.packageName.equals(getPackageName()));
        l.sort(Comparator.comparing((ResolveInfo r) -> r.loadLabel(pm).toString().toLowerCase()));
        return l;
    }

    private void guardaApp(String p) {
        Ajustes.de(this).edit().putString("app", p).apply();
        if (Leitor.agora != null) Leitor.agora.escolhe();
        desenha();
    }

    private void escolheApp() {
        List<ResolveInfo> l = apps();
        String[] n = new String[l.size()];
        for (int i = 0; i < n.length; i++) n[i] = l.get(i).loadLabel(getPackageManager()).toString();
        new AlertDialog.Builder(this).setTitle("Qual é o aplicativo de pedidos?").setItems(n, (d, i) -> guardaApp(l.get(i).activityInfo.packageName)).setNegativeButton("Cancelar", null).show();
    }

    private String nomeDoApp() {
        try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(Ajustes.app(this), 0)).toString(); }
        catch (PackageManager.NameNotFoundException e) { return ""; }
    }

    private void mostraLido() {
        String tudo = "Últimos lançamentos:\n" + (Memoria.ultimos.isEmpty() ? "nenhum ainda" : String.join("\n", Memoria.ultimos)) + "\n\nA última leitura levou " + Memoria.gasto + " milésimos de segundo.\n\nÚltima tela lida:\n" + (Memoria.lido.isEmpty() ? "nenhuma ainda" : Memoria.lidoResumo + "\n\n" + Memoria.lido);
        String t = tudo;
        new AlertDialog.Builder(this).setTitle("O que foi lido").setMessage(t).setPositiveButton("Fechar", null)
                .setNeutralButton("Copiar", (d, i) -> getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("leitura", t))).show();
    }

    @Override protected void onResume() {
        super.onResume();
        if (Ajustes.app(this).isEmpty()) for (ResolveInfo r : apps()) if (r.loadLabel(getPackageManager()).toString().trim().equalsIgnoreCase("iMenu")) guardaApp(r.activityInfo.packageName);
        Servico.liga(this); desenha(); }

    private static String nomeMovimento(int m) { return m == 0 ? "Automático" : (m == 40 ? "Tranquilo: " : m == 60 ? "Quase cheio: " : "Lotado: ") + Regras.limite(m); }

    private void aperta() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            return;
        }
        boolean on = !Ajustes.ligado(this);
        Ajustes.de(this).edit().putBoolean("ligado", on).apply();
        if (on) Servico.liga(this); else stopService(new Intent(this, Servico.class));
        desenha();
    }

    private void desenha() {
        boolean pode = Settings.canDrawOverlays(this), on = Ajustes.ligado(this);
        estado.setText(!pode ? "Falta uma permissão: aparecer por cima dos outros apps." : on ? "Ligado, no horário de Brasília." : "Desligado.");
        pinta(liga, !pode ? "Dar a permissão" : on ? "Desligar" : "Ligar", !pode || !on);
        pinta(segundos, Ajustes.segundos(this) ? "Segundos: aparecendo" : "Segundos: escondidos", Ajustes.segundos(this));
        for (int i = 0; i < letras.getChildCount(); i++) {
            SpannableString s = new SpannableString("22\n" + Visual.LETRAS[i]);
            s.setSpan(new RelativeSizeSpan(1.8f), 0, 2, 0);
            pinta((Button) letras.getChildAt(i), s, i == Ajustes.letra(this));
        }
        TreeSet<Integer> l = Ajustes.marcas(this);
        for (int i = 0; i < grade.getChildCount(); i++) {
            Button x = (Button) grade.getChildAt(i);
            pinta(x, x.getTag() + " min", l.contains((Integer) x.getTag()));
        }
        for (int i = 0; i < limites.getChildCount(); i++) { Button x = (Button) limites.getChildAt(i); pinta(x, nomeMovimento((Integer) x.getTag()), (Integer) x.getTag() == Ajustes.movimento(this)); }
        movimento.setText(Memoria.movimento(this) + (Ajustes.movimento(this) == 0 ? ". No automático, ele conta as mesas quando alguém abre Conta no iMenu." : "."));
        boolean le = Leitor.ligado(this);
        String nome = nomeDoApp();
        analista.setText(!le ? "Falta ligar a leitura da tela. Ela lê só o aplicativo de pedidos, e nada sai do tablet." : nome.isEmpty() ? "Falta escolher o aplicativo de pedidos." : !on || !pode ? "Ligue o relógio para o resultado aparecer." : "Pronto. No " + nome + ", é só lançar o pedido normalmente." + (Leitor.pausaAte > SystemClock.uptimeMillis() ? " A leitura está em pausa, porque ele ficou lento." : ""));
        pinta(leitura, le ? "Leitura da tela: ligada" : "Ligar a leitura da tela", !le);
        pinta(app, nome.isEmpty() ? "Escolher o aplicativo de pedidos" : "Aplicativo de pedidos: " + nome, nome.isEmpty());
    }
}
