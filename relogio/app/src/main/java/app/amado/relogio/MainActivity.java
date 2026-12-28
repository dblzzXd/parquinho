package app.amado.relogio;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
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
import java.util.TreeSet;

/** Tela de ajustes: liga e desliga, tamanho, segundos e as marcas de minutos. */
public class MainActivity extends Activity {
    private static final int SOL = 0xFFFFD91A, CINZA = 0xFF2B2D35;
    private Button liga, segundos;
    private TextView estado;
    private GridLayout grade;

    private int dp(int v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    private TextView texto(String s, int sp, boolean forte) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(forte ? Color.WHITE : 0xFFB9BDC9);
        if (forte) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button botao(View.OnClickListener f) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextSize(18);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinHeight(dp(60));
        b.setStateListAnimator(null);
        b.setOnClickListener(f);
        return b;
    }

    private void pinta(Button b, String s, boolean on) {
        b.setText(s);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        g.setColor(on ? SOL : CINZA);
        b.setBackground(g);
        b.setTextColor(on ? 0xFF1B1110 : Color.WHITE);
        b.setSelected(on);
    }

    private static LinearLayout.LayoutParams linha(int cima) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = cima;
        return p;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(24), dp(32), dp(24), dp(40));
        c.addView(texto("Relógio na tela", 34, true));
        estado = texto("", 18, false);
        c.addView(estado, linha(dp(8)));
        liga = botao(v -> aperta());
        c.addView(liga, linha(dp(20)));

        c.addView(texto("Tamanho", 22, true), linha(dp(32)));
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

        c.addView(texto("Marcas de minutos", 22, true), linha(dp(32)));
        c.addView(texto("Prato lançado antes da hora da marca já passou desse tempo. Escolha uma ou mais.", 17, false), linha(dp(6)));
        grade = new GridLayout(this);
        grade.setColumnCount(4);
        for (int m : Ajustes.MINUTOS) {
            Button x = botao(v -> {
                TreeSet<Integer> l = Ajustes.marcas(this);
                if (!l.remove(m)) l.add(m);
                Ajustes.marcas(this, l);
                desenha();
            });
            x.setTag(m);
            GridLayout.LayoutParams p = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            p.width = 0;
            p.setMargins(dp(4), dp(4), dp(4), dp(4));
            grade.addView(x, p);
        }
        c.addView(grade, linha(dp(10)));
        c.addView(texto("Arraste o relógio para mudar de lugar. Um toque mostra ou esconde as marcas. Segurar abre esta tela.", 17, false), linha(dp(28)));

        LinearLayout meio = new LinearLayout(this); // no tablet deitado, a coluna não estica demais
        meio.setGravity(Gravity.CENTER_HORIZONTAL);
        meio.addView(c, new LinearLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels, dp(640)), ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView r = new ScrollView(this);
        r.addView(meio);
        setContentView(r);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    @Override protected void onResume() { super.onResume(); Servico.liga(this); desenha(); }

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
        TreeSet<Integer> l = Ajustes.marcas(this);
        for (int i = 0; i < grade.getChildCount(); i++) {
            Button x = (Button) grade.getChildAt(i);
            pinta(x, x.getTag() + " min", l.contains((Integer) x.getTag()));
        }
    }
}
