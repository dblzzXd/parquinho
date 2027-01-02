package app.amado.relogio;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntConsumer;

/** Tela de ajustes: liga e desliga, relógio por cima da tela, movimento da casa, tamanho e segundos. */
public class TelaAjustes extends Activity {
    private static final int LIGADO = Color.WHITE, APAGADO = 0xFF242424;
    private Button liga, flutua, segundos, voz;
    private TextView comoFunciona, sobreTrava;
    private LinearLayout daTrava;
    private EditText novaSenha;
    private Button tiraSenha;
    private boolean liberado;
    private long saiuEm;
    private AlertDialog pergunta;
    private ScrollView tudo;
    private LinearLayout soRelogio;
    private TextView estado;
    private GridLayout limites, pracas;
    private TextView analista, movimento, rede, praca;
    private EditText senha;
    private Button app, leitura, juntar, bateria;

    private int dp(int v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    private TextView texto(String s, int sp, boolean forte) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        t.setTypeface(Ajustes.letra(this, forte));
        return t;
    }

    private Button botao(View.OnClickListener f) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextSize(20);
        b.setTypeface(Ajustes.letra(this, true));
        b.setMinHeight(dp(68));
        b.setStateListAnimator(null);
        Ilha.afunda(b);
        b.setOnClickListener(f);
        return b;
    }

    private void pinta(Button b, String s, boolean on) {
        b.setText(s);
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? LIGADO : APAGADO);
        g.setCornerRadius(dp(34));
        b.setBackground(g);
        b.setTextColor(on ? Color.BLACK : Color.WHITE);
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
        c.setPadding(dp(24), dp(96), dp(24), dp(40)); // em cima fica o relógio
        c.addView(texto("Relógio na tela", 40, true));
        c.addView(texto("Versão " + BuildConfig.VERSION_NAME, 16, false));
        estado = texto("", 18, false);
        c.addView(estado, linha(dp(8)));
        liga = botao(v -> aperta());
        c.addView(liga, linha(dp(20)));
        flutua = botao(v -> trocaFlutua());
        c.addView(flutua, linha(dp(10)));
        comoFunciona = texto("", 16, false);
        c.addView(comoFunciona, linha(dp(6)));

        c.addView(texto("Pratos", 32, true), linha(dp(36)));
        analista = texto("", 17, false);
        c.addView(analista, linha(dp(6)));
        leitura = botao(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        c.addView(leitura, linha(dp(12)));
        app = botao(v -> escolheApp());
        c.addView(app, linha(dp(10)));
        bateria = botao(v -> { // alguns tablets fecham o app para economizar, e a leitura para no meio do serviço
            try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + getPackageName()))); }
            catch (RuntimeException e) { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
        });
        pinta(bateria, "Não deixar a bateria fechar o app", true);
        c.addView(bateria, linha(dp(10)));
        c.addView(texto("Praças deste tablet", 24, true), linha(dp(20)));
        praca = texto("", 16, false);
        c.addView(praca, linha(dp(2)));
        pracas = grade(new int[]{0, 1, 2, 3, 4}, p -> { Ajustes.de(this).edit().putInt("pracas", Regras.trocaPraca(Ajustes.pracas(this), p)).commit(); Memoria.trocouPraca(this); if (Servico.agora != null) Servico.agora.redesenha(); });
        pracas.setColumnCount(5);
        c.addView(pracas, linha(dp(6)));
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

        c.addView(texto("Outros tablets", 32, true), linha(dp(36)));
        rede = texto("", 17, false);
        c.addView(rede, linha(dp(6)));
        senha = new EditText(this);
        senha.setHint("Senha dos tablets");
        senha.setHintTextColor(0xFFB5B5B5);
        senha.setTextColor(Color.WHITE);
        senha.setTextSize(20);
        senha.setSingleLine(true);
        senha.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        senha.setTypeface(Ajustes.letra(this, false));
        senha.setPadding(dp(28), dp(18), dp(28), dp(18));
        GradientDrawable borda = new GradientDrawable();
        borda.setColor(APAGADO);
        borda.setCornerRadius(dp(34));
        senha.setBackground(borda);
        c.addView(senha, linha(dp(12)));
        juntar = botao(v -> junta());
        c.addView(juntar, linha(dp(10)));

        daTrava = new LinearLayout(this);
        daTrava.setOrientation(LinearLayout.VERTICAL);
        c.addView(daTrava, linha(0));
        daTrava.addView(texto("Senha dos ajustes", 24, true), linha(dp(36)));
        sobreTrava = texto("", 16, false);
        daTrava.addView(sobreTrava, linha(dp(2)));
        novaSenha = campoSenha("Senha nova, só números");
        daTrava.addView(novaSenha, linha(dp(12)));
        Button define = botao(v -> {
            String n = novaSenha.getText().toString();
            if (n.length() < 4) { sobreTrava.setText("Use pelo menos 4 números."); return; }
            Ajustes.defineSenha(this, n);
            novaSenha.setText("");
            desenha();
        });
        pinta(define, "Definir a senha", true);
        daTrava.addView(define, linha(dp(10)));
        tiraSenha = botao(v -> { Ajustes.defineSenha(this, ""); desenha(); });
        pinta(tiraSenha, "Tirar a senha", false);
        daTrava.addView(tiraSenha, linha(dp(10)));
        soRelogio = new LinearLayout(this);
        soRelogio.setOrientation(LinearLayout.VERTICAL);
        c.addView(soRelogio, linha(0));
        soRelogio.addView(texto("Tamanho do relógio", 24, true), linha(dp(36)));
        SeekBar s = new SeekBar(this);
        s.setMax(Ajustes.MAIOR - Ajustes.MENOR);
        s.setProgress(Ajustes.tamanho(this) - Ajustes.MENOR);
        s.setProgressTintList(ColorStateList.valueOf(Color.WHITE));
        s.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        s.setContentDescription("Tamanho do relógio");
        s.setPadding(dp(16), dp(16), dp(16), dp(16));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar x, int p, boolean deles) { if (deles) Ajustes.de(TelaAjustes.this).edit().putInt("tamanho", Ajustes.MENOR + p).apply(); }
            @Override public void onStartTrackingTouch(SeekBar x) {}
            @Override public void onStopTrackingTouch(SeekBar x) {}
        });
        soRelogio.addView(s, linha(dp(4)));
        segundos = botao(v -> { Ajustes.de(this).edit().putBoolean("segundos", !Ajustes.segundos(this)).apply(); desenha(); });
        soRelogio.addView(segundos, linha(dp(12)));
        voz = botao(v -> { Ajustes.de(this).edit().putBoolean("voz", !Ajustes.voz(this)).apply(); desenha(); });
        soRelogio.addView(voz, linha(dp(10)));

        soRelogio.addView(texto("Arraste o relógio para mudar de lugar. Um toque abre a lista de pratos. Segurar abre esta tela.", 17, false), linha(dp(28)));

        LinearLayout meio = new LinearLayout(this); // no tablet deitado, a coluna não estica demais
        meio.setGravity(Gravity.CENTER_HORIZONTAL);
        meio.addView(c, new LinearLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels, dp(640)), ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView r = new ScrollView(this);
        r.addView(meio);
        setContentView(r);
        tudo = r;
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    /** Gerente: relógio, avisos e lista por cima de tudo. Garçom: o app só lê a tela, e a lista fica dentro dele. */
    private void trocaFlutua() {
        boolean on = !Ajustes.flutua(this);
        liberado = true; // quem trocou já estava dentro dos ajustes
        Ajustes.de(this).edit().putBoolean("flutua", on).commit();
        if (on) Memoria.trocouPraca(this); // o que já estava atrasado aparece na lista, sem disparar todos os avisos de uma vez
        stopService(new Intent(this, Servico.class));
        Servico.liga(this);
        desenha();
        if (on && !Settings.canDrawOverlays(this)) startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
    }

    private EditText campoSenha(String dica) {
        EditText e = new EditText(this);
        e.setHint(dica);
        e.setHintTextColor(0xFFB5B5B5);
        e.setTextColor(Color.WHITE);
        e.setTextSize(20);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setTypeface(Ajustes.letra(this, false));
        e.setPadding(dp(28), dp(18), dp(28), dp(18));
        GradientDrawable g = new GradientDrawable();
        g.setColor(APAGADO);
        g.setCornerRadius(dp(34));
        e.setBackground(g);
        return e;
    }

    /** No tablet do garçom, os ajustes só aparecem com a senha que o gerente definiu. */
    private void confere(String titulo) {
        boolean fechado = Ajustes.pedeSenha(this) && !liberado;
        tudo.setVisibility(fechado ? View.INVISIBLE : View.VISIBLE);
        if (!fechado || pergunta != null) return;
        EditText e = campoSenha("Senha");
        pergunta = new AlertDialog.Builder(this).setTitle(titulo).setView(e).setCancelable(false)
                .setPositiveButton("Entrar", (d, i) -> {
                    pergunta = null;
                    liberado = Ajustes.senhaCerta(this, e.getText().toString());
                    confere("Senha errada. Tente de novo");
                }).setNegativeButton("Voltar", (d, i) -> { pergunta = null; finish(); }).show();
        e.requestFocus();
    }
    @Override protected void onStop() { saiuEm = android.os.SystemClock.elapsedRealtime(); super.onStop(); }
    @Override protected void onDestroy() { if (pergunta != null) pergunta.dismiss(); super.onDestroy(); }

    private void junta() {
        if (Rede.junto(this)) {
            new AlertDialog.Builder(this).setTitle("Separar este tablet?").setMessage("Ele volta a mostrar só os pedidos que passam por ele.")
                    .setPositiveButton("Separar", (d, i) -> { Rede.separa(); desenha(); }).setNegativeButton("Cancelar", null).show();
            return;
        }
        String s = senha.getText().toString().trim();
        if (s.isEmpty()) { rede.setText("Digite a senha dos tablets, a mesma do Em falta."); return; }
        juntar.setEnabled(false);
        pinta(juntar, "Juntando…", false);
        Rede.junta(this, s, erro -> {
            juntar.setEnabled(true);
            if (erro.isEmpty()) senha.setText("");
            desenha();
            if (!erro.isEmpty()) rede.setText(erro);
        });
    }

    @Override protected void onPause() { Rede.aoMudar = null; super.onPause(); }

    private GridLayout grade(int[] valores, IntConsumer f) {
        GridLayout g = new GridLayout(this);
        g.setColumnCount(4);
        for (int m : valores) {
            Button x = botao(v -> { f.accept(m); desenha(); });
            x.setTag(m);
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
        Memoria.pratos(this); // traz os últimos lançamentos guardados
        String tudo = "Versão " + BuildConfig.VERSION_NAME + "\n\nÚltimos lançamentos:\n" + (Memoria.ultimos.isEmpty() ? "nenhum ainda" : String.join("\n", Memoria.ultimos)) + "\n\nOutros tablets:\n" + Rede.estado(this) + " " + Rede.contas(this) + Rede.falha(this) + "\n\nRelógio do iMenu: " + Memoria.adianto(this) + " min na frente deste tablet.\n\nA última leitura levou " + Memoria.gasto + " milésimos de segundo.\n\nÚltima tela lida:\n" + (Memoria.lido.isEmpty() ? "nenhuma ainda" : Memoria.lidoResumo + "\n\n" + Memoria.lido);
        String t = tudo;
        new AlertDialog.Builder(this).setTitle("O que foi lido").setMessage(t).setPositiveButton("Fechar", null)
                .setNeutralButton("Mandar o diário", (d, i) -> { // a pessoa escolhe para quem; nada sai sozinho
                    Diario.guarda(this);
                    startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t + "\n\nDiário:\n" + Diario.tudo(this)), "Mandar o diário"));
                }).show();
    }

    @Override protected void onResume() {
        super.onResume();
        if (Ajustes.app(this).isEmpty()) for (ResolveInfo r : apps()) if (r.loadLabel(getPackageManager()).toString().trim().equalsIgnoreCase("iMenu")) guardaApp(r.activityInfo.packageName);
        Rede.aoMudar = this::desenha;
        if (saiuEm > 0 && android.os.SystemClock.elapsedRealtime() - saiuEm > 180000) liberado = false; // voltou muito depois: pede de novo
        confere("Senha dos ajustes");
        Servico.liga(this); desenha(); }

    private static String nomeMovimento(int m) { return m == 0 ? "Automático" : (m == 40 ? "Tranquilo: " : m == 60 ? "Quase cheio: " : "Lotado: ") + Regras.limite(m); }

    private void aperta() {
        if (Ajustes.flutua(this) && !Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            return;
        }
        boolean on = !Ajustes.ligado(this);
        Ajustes.de(this).edit().putBoolean("ligado", on).apply();
        if (on) Servico.liga(this); else stopService(new Intent(this, Servico.class));
        desenha();
    }

    private void desenha() {
        boolean sobre = Ajustes.flutua(this), pode = !sobre || Settings.canDrawOverlays(this), on = Ajustes.ligado(this);
        pinta(flutua, sobre ? "Relógio por cima da tela: ligado" : "Relógio por cima da tela: desligado", sobre);
        comoFunciona.setText(sobre ? "Tablet do gerente: o relógio, os avisos e a lista aparecem por cima do iMenu." : "Tablet de garçom: só lê a tela e manda os pratos. A lista fica dentro deste aplicativo.");
        daTrava.setVisibility(sobre ? View.VISIBLE : View.GONE);
        boolean tem = !Ajustes.trava(this).isEmpty();
        sobreTrava.setText(!Rede.junto(this) ? "Junte este tablet com os outros primeiro, para a senha chegar neles." : tem ? "Definida. Os tablets dos garçons pedem a senha para abrir os ajustes. Para trocar, digite outra." : "Sem senha: qualquer um abre os ajustes nos tablets dos garçons.");
        tiraSenha.setVisibility(tem ? View.VISIBLE : View.GONE);
        soRelogio.setVisibility(sobre ? View.VISIBLE : View.GONE);
        estado.setText(!pode ? "Falta uma permissão: aparecer por cima dos outros apps." : !on ? "Desligado: não lê nem mostra nada." : sobre ? "Ligado, no horário de Brasília." : "Ligado, lendo a tela.");
        pinta(liga, !pode ? "Dar a permissão" : on ? "Desligar" : "Ligar", !pode || !on);
        pinta(segundos, Ajustes.segundos(this) ? "Segundos: aparecendo" : "Segundos: escondidos", Ajustes.segundos(this));
        pinta(voz, Ajustes.voz(this) ? "Comando de voz: ligado" : "Comando de voz: desligado", Ajustes.voz(this));
        int q = Ajustes.pracas(this);
        for (int i = 0; i < pracas.getChildCount(); i++) { Button x = (Button) pracas.getChildAt(i); int p = (Integer) x.getTag(); pinta(x, p == 0 ? "Todas" : "" + p, p == 0 ? q == 0 : (q >> (p - 1) & 1) == 1); x.setContentDescription(p == 0 ? "Todas as praças" : "Praça " + p); x.setPadding(0, 0, 0, 0); }
        praca.setText(q == 0 ? "Mostra e avisa os pratos do salão inteiro. Para separar, toque na praça." : (Integer.bitCount(q) == 1 ? "Mostra e avisa só a " : "Mostra e avisa só as ") + Regras.pracas(q) + ". Os outros tablets não mudam.");
        for (int i = 0; i < limites.getChildCount(); i++) { Button x = (Button) limites.getChildAt(i); pinta(x, nomeMovimento((Integer) x.getTag()), (Integer) x.getTag() == Ajustes.movimento(this)); }
        movimento.setText(Memoria.movimento(this) + (Ajustes.movimento(this) == 0 ? ". No automático, ele conta as mesas quando alguém abre Conta no iMenu." : "."));
        bateria.setVisibility(getSystemService(android.os.PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()) ? View.GONE : View.VISIBLE);
        boolean junto = Rede.junto(this);
        rede.setText(Rede.estado(this) + (junto ? "\n" + Rede.contas(this) : " Digite a senha do Em falta para juntar. Os tablets trocam só mesa, prato e hora."));
        senha.setVisibility(junto ? View.GONE : View.VISIBLE);
        pinta(juntar, junto ? "Separar este tablet" : "Juntar com os outros tablets", !junto);
        boolean le = Leitor.ligado(this);
        String nome = nomeDoApp();
        analista.setText(!le ? "Falta ligar a leitura da tela. Ela lê só o aplicativo de pedidos." : nome.isEmpty() ? "Falta escolher o aplicativo de pedidos." : !on || !pode ? "Toque em Ligar, lá em cima, para o resultado aparecer." : !Leitor.parada(this).isEmpty() ? Leitor.parada(this) : "Pronto. No " + nome + ", é só lançar o pedido normalmente." + (Memoria.lidoEm == null ? "" : String.format(" Última leitura às %02d:%02d.", Memoria.lidoEm.getHour(), Memoria.lidoEm.getMinute())));
        pinta(leitura, le ? "Leitura da tela: ligada" : "Ligar a leitura da tela", !le);
        pinta(app, nome.isEmpty() ? "Escolher o aplicativo de pedidos" : "Aplicativo de pedidos: " + nome, nome.isEmpty());
    }
}
