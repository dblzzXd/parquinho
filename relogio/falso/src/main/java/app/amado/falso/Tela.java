package app.amado.falso;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** Imita as telas do iMenu (lançar um pedido, Mesas Abertas e Parcial), com nomes inventados e horas contadas a partir de agora. */
public class Tela extends Activity {
    static final Object[][] ITENS = {{"FULANO", 68, "1,000", "P/3 PICANHA ARGENTINA NA CHAPA", "R$ 228,00"}, {"FULANO", 68, "1,000", "CER ORIGINAL 600ML", "R$ 20,00"}, {"FULANO", 60, "65,000", "DIFERENCA 4", "R$ 65,00"},
            {"BELTRANA", 47, "1,000", "CASQUINHA DE SIRI NA MANTEIGA", "R$ 26,00"}, {"BELTRANA", 12, "1,000", "P/2 PEIXE BRANCO C/CAMARAO", "R$ 158,00"}};
    /** Como no iMenu, cada tela é uma janela nova que desliza. Com "uma" tudo acontece na mesma janela. */
    /** calado: o "Sucesso" nunca aparece. falha: o envio dá erro. */
    static boolean uma, surdo, lerdo, calado, falha, semTitulo, peloMapa, rapido;
    static String aviso = "", ultima = "";
    static int adianta; // minutos que o "servidor" está na frente
    static ZonedDateTime enviadoEm;
    boolean detalhada;

    void ir(String nome) {
        if (uma) { DEDO.post(() -> mostra(nome)); return; } // o aviso do toque sai antes de a tela mudar
        android.content.Intent i = new android.content.Intent(this, Tela.class).putExtra("tela", nome);
        if (nome.equals("inicio")) i.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK | android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        overridePendingTransition(nome.equals("inicio") || nome.equals("grupos") ? android.R.anim.slide_in_left : R.anim.entra, R.anim.sai);
    }
    void mostra(String nome) {
        switch (nome) {
            case "numero": numero(); break;
            case "senha": senha(); break;
            case "grupos": grupos(); break;
            case "produtos": produtos(); break;
            case "itens": itens(); break;
            case "quantidade": quantidade(); break;
            case "mesas": mesas(); break;
            case "parcial": parcial(); break;
            default: inicio();
        }
    }
    Runnable vaiPara(String nome) { return () -> ir(nome); }

    /** surdo: o aplicativo não conta ao Android em que a pessoa tocou, nem o texto do recado. Só dá para ler a tela. */
    static final View.AccessibilityDelegate SURDO = new View.AccessibilityDelegate() {
        @Override public void sendAccessibilityEvent(View v, int t) { if (t != android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED) super.sendAccessibilityEvent(v, t); }
    };
    static final View.AccessibilityDelegate MUDO = new View.AccessibilityDelegate() {
        @Override public boolean dispatchPopulateAccessibilityEvent(View v, android.view.accessibility.AccessibilityEvent e) { return true; }
    };

    /* ---------- dedos rápidos: o próprio aplicativo de mentira aperta os botões. Como uma pessoa, só aperta o que já apareceu ---------- */
    static final java.util.Map<String, View> botoes = new java.util.HashMap<>();
    static final java.util.List<String> escolhidos = new java.util.ArrayList<>();
    static final android.os.Handler DEDO = new android.os.Handler(android.os.Looper.getMainLooper());

    void rapido(String mesas, int passo) {
        rapido = true;
        java.util.List<String> l = new java.util.ArrayList<>();
        for (String m : mesas.split(",")) {
            l.add("pedido");
            for (char d : m.toCharArray()) l.add("t" + d);
            l.add("avancar");
            for (int i = 0; i < 4; i++) l.add("digito");
            l.add("entrar");
            for (String p : PRODUTOS) { l.add("grupo"); l.add("produto " + p); l.add("quantos"); }
            l.add("finalizar"); l.add("enviar"); if (!calado) l.add("ok");
        }
        ultima = mesas.substring(mesas.lastIndexOf(',') + 1);
        if (adianta > 0) { l.add("conta"); l.add("linha"); l.add("detalhada"); } // e abre a Detalhada do que acabou de lançar
        proximo(l, 0, passo, 0);
    }
    static final String[] PRODUTOS = {"P/2 MOQUECA DE POLVO", "P/3 FILE AO FUNGHI", "LASANHA DE CAMARAO"};
    static void proximo(java.util.List<String> l, int i, int passo, int esperou) {
        if (i == l.size()) { Log.i("FALSO", "acabou=1 1"); return; }
        View b = botoes.get(l.get(i));
        if (b == null || !b.isAttachedToWindow() || !b.hasWindowFocus() || b.getWidth() == 0) {
            if (esperou > 20000) { Log.i("FALSO", "travou em " + l.get(i)); Log.i("FALSO", "acabou=1 1"); return; }
            DEDO.postDelayed(() -> proximo(l, i, passo, esperou + 16), 16);
            return;
        }
        DEDO.postDelayed(() -> { if (l.get(i).equals("pedido")) escolhidos.clear(); b.performClick(); DEDO.postDelayed(() -> proximo(l, i + 1, passo, 0), 30); }, Math.max(10, passo - 30));
    }

    TextView texto(String s) { TextView t = new TextView(this); t.setText(s); t.setTextSize(17); t.setTextColor(Color.WHITE); t.setPadding(8, 0, 8, 0); return t; }
    LinearLayout coluna(String titulo) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundColor(Color.BLACK);
        c.setFitsSystemWindows(true);
        TextView t = texto(semTitulo ? "" : titulo);
        t.setGravity(Gravity.CENTER);
        c.addView(t);
        c.addView(new View(this), new LinearLayout.LayoutParams(-1, 320)); // espaço para o relógio, que fica em cima no centro
        return c;
    }
    /** Diz ao teste onde está o botão, e repete enquanto ele estiver na tela. */
    void onde(String nome, View v) {
        v.postDelayed(new Runnable() {
            @Override public void run() {
                if (!v.isAttachedToWindow()) return;
                int[] p = new int[2];
                v.getLocationOnScreen(p);
                if (v.getWidth() > 0 && v.hasWindowFocus()) Log.i("FALSO", nome + "=" + (p[0] + v.getWidth() / 2) + " " + (p[1] + v.getHeight() / 2));
                v.postDelayed(this, 700);
            }
        }, 800);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        android.content.Intent i = getIntent();
        if (!i.hasExtra("tela")) { uma = i.getBooleanExtra("uma", false); surdo = i.getBooleanExtra("surdo", false); lerdo = i.getBooleanExtra("lerdo", false); calado = i.getBooleanExtra("calado", false); falha = i.getBooleanExtra("falha", false); semTitulo = i.getBooleanExtra("semTitulo", false); adianta = i.getIntExtra("adianta", 0); rapido = false; }
        mostra(i.hasExtra("tela") ? i.getStringExtra("tela") : "inicio");
        if (i.hasExtra("mesas")) DEDO.postDelayed(() -> rapido(i.getStringExtra("mesas"), i.getIntExtra("passo", 300)), 2500);
        if (!aviso.isEmpty() && "inicio".equals(i.getStringExtra("tela"))) { aviso = ""; conecta(); }
    }
    @Override public void onBackPressed() { ir("inicio"); }

    void vai(LinearLayout c, String s, String nome, Runnable f) { Button b = new Button(this); b.setText(s); b.setOnClickListener(v -> f.run()); if (surdo) b.setAccessibilityDelegate(SURDO); botoes.put(nome, b); if (!rapido) onde(nome, b); c.addView(b); }

    void inicio() {
        peloMapa = false;
        LinearLayout c = coluna("next food");
        vai(c, "PEDIDO", "pedido", vaiPara("numero"));
        vai(c, "CONTA", "conta", vaiPara("mesas"));
        vai(c, "MAPA DE MESAS", "mapa", vaiPara("mesas")); // no iMenu abre a mesma tela da Conta
        setContentView(c);
    }

    void numero() {
        LinearLayout c = coluna("Número da Mesa");
        TextView n = texto(""), m = texto("Mesa");
        c.addView(n); c.addView(m);
        vai(c, "2", "tecla", () -> { n.append("2"); m.setText("Mesa " + n.getText()); });
        LinearLayout r = new LinearLayout(this);
        for (int d = 0; d < 10; d++) { String s = "" + d; Button b = new Button(this); b.setText(s); b.setOnClickListener(v -> { n.append(s); m.setText("Mesa " + n.getText()); }); if (surdo) b.setAccessibilityDelegate(SURDO); botoes.put("t" + s, b); r.addView(b, new LinearLayout.LayoutParams(0, -2, 1)); }
        c.addView(r);
        vai(c, "AVANÇAR", "avancar", vaiPara("senha"));
        setContentView(c);
    }

    /** As teclas que o teste não usa, só para a tela ter a mesma cara. */
    void teclado(LinearLayout c) {
        LinearLayout r = new LinearLayout(this);
        for (String s : new String[]{"1", "2", "3", "4", "5", "6", "7", "8", "9", "<<<", "0"}) { Button b = new Button(this); b.setText(s); r.addView(b, new LinearLayout.LayoutParams(0, -2, 1)); }
        c.addView(r);
    }

    void senha() {
        LinearLayout c = coluna("Atendente");
        TextView n = texto("");
        teclado(c);
        c.addView(n); c.addView(texto("INSIRA A SENHA"));
        vai(c, "7", "digito", () -> n.append("*"));
        vai(c, "AVANÇAR", "entrar", vaiPara("grupos"));
        setContentView(c);
    }

    void grupos() {
        LinearLayout c = coluna("Grupos");
        vai(c, "CARNES P/3", "grupo", vaiPara("produtos"));
        vai(c, "FINALIZAR", "finalizar", vaiPara("itens"));
        setContentView(c);
    }

    void produtos() {
        LinearLayout c = coluna("Produtos");
        vai(c, "P/3 PICANHA ARGENTINA NA CHAPA R$ 228,00", "produto", () -> { Toast.makeText(this, "Item adicionado!", Toast.LENGTH_SHORT).show(); ir("grupos"); });
        if (rapido) for (String p : PRODUTOS) vai(c, p + " R$ 99,00", "produto " + p, () -> { escolhendo = p; ir("quantidade"); });
        setContentView(c);
    }

    static String escolhendo = "";
    void quantidade() {
        LinearLayout c = coluna("Quantidade");
        teclado(c);
        c.addView(texto("1")); c.addView(texto("1.0"));
        vai(c, "AVANÇAR", "quantos", () -> { escolhidos.add("1,000 " + escolhendo); Toast.makeText(this, "Item adicionado!", Toast.LENGTH_SHORT).show(); ir("grupos"); });
        setContentView(c);
    }

    /** lerdo: como um tablet simples num dia cheio, o aplicativo trava um pouco ao abrir cada tela. */
    @Override public void onWindowFocusChanged(boolean tem) {
        super.onWindowFocusChanged(tem);
        if (tem && lerdo) for (int i = 0; i < 3; i++) DEDO.postDelayed(() -> android.os.SystemClock.sleep(450), 20 + i * 500);
    }

    void itens() {
        LinearLayout c = coluna("Itens");
        ListView l = new ListView(this);
        l.setAdapter(new ArrayAdapter<String>(this, 0, rapido ? escolhidos.toArray(new String[0]) : peloMapa ? new String[]{"1,000 P/3 FILE A PARMEGIANA", "65,000 DIFERENCA 4"} : new String[]{"1,000 P/3 PICANHA ARGENTINA NA CHAPA", "2,000 AGUA S/GAS", "1,000 LASANHA BOLONHESA"}) {
            @Override public View getView(int i, View v, ViewGroup g) { return linha(texto(getItem(i)), null, null, texto("R$ 8,00")); }
        });
        c.addView(l, new LinearLayout.LayoutParams(-1, 600));
        vai(c, "ENVIAR", "enviar", () -> { enviadoEm = ZonedDateTime.now(ZoneId.of("America/Sao_Paulo")); botoes.remove("ok"); if (uma) { ir("inicio"); conecta(); } else { aviso = "x"; ir("inicio"); } });
        setContentView(c);
    }

    void conecta() {
        ProgressDialog p = ProgressDialog.show(this, "", "Conectando...");
        getWindow().getDecorView().postDelayed(() -> {
            p.dismiss();
            if (calado) return;
            AlertDialog d = new AlertDialog.Builder(this).setTitle(semTitulo ? null : "Envio de Pedido").setMessage(falha ? "Erro ao conectar" : "Sucesso").setPositiveButton("OK", null).create();
            if (surdo) d.getWindow().getDecorView().setAccessibilityDelegate(MUDO);
            d.show();
            botoes.put("ok", d.getButton(AlertDialog.BUTTON_POSITIVE));
        }, rapido ? 400 : 900);
    }

    void mesas() {
        detalhada = false;
        LinearLayout c = coluna("Mesas Abertas");
        ListView l = new ListView(this);
        l.setAdapter(new ArrayAdapter<String>(this, 0, adianta > 0 ? new String[]{"MESA " + ultima} : new String[]{"MESA 7 ( )", "MESA 10 ( )", "MESA 16 (CLIENTE INVENTADO)", "MESA 22 ( )", "MESA 101 ( )"}) {
            @Override public View getView(int i, View v, ViewGroup g) { TextView t = texto(getItem(i)); t.setPadding(8, 30, 8, 30); if (adianta > 0) { t.setOnClickListener(x -> ir("parcial")); botoes.put("linha", t); } if (i == 0) onde("mesa", t); if (i == 1) onde("dez", t); return t; }
        });
        l.setOnItemClickListener((p, v, i, id) -> ir("parcial"));
        c.addView(l);
        setContentView(c);
    }

    void parcial() {
        LinearLayout c = coluna("Parcial");
        for (String[] s : new String[][]{{"Subtotal", "R$ 178,00"}, {"Tx Serviço", "R$ 17,80"}, {"Desconto", "R$ 0,00"}, {"Total", "R$ 195,80"}, {"Total Recebido", "R$ 0,00"}}) c.addView(linha(texto(s[0]), null, null, texto(s[1])));
        ListView l = new ListView(this);
        l.setAdapter(new ArrayAdapter<Object[]>(this, 0, adianta > 0 ? escolhidos.stream().map(e -> new Object[]{"FULANO", (int) -java.time.Duration.between(ZonedDateTime.now(), enviadoEm.plusMinutes(adianta)).toMinutes(), e.substring(0, 5), e.substring(6), "R$ 99,00"}).toArray(Object[][]::new) : ITENS) {
            @Override public View getView(int i, View v, ViewGroup g) {
                Object[] o = getItem(i);
                LinearLayout quem = new LinearLayout(Tela.this);
                quem.setOrientation(LinearLayout.VERTICAL);
                if (detalhada) { quem.addView(texto((String) o[0])); quem.addView(texto(ZonedDateTime.now(ZoneId.of("America/Sao_Paulo")).minusMinutes((int) o[1]).format(DateTimeFormatter.ofPattern("HH:mm:ss")))); }
                return linha(quem, texto((String) o[2]), texto((String) o[3]), texto((String) o[4]));
            }
        });
        c.addView(l, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout r = new LinearLayout(this);
        for (String s : new String[]{"VOLTAR", detalhada ? "AGRUPADA" : "DETALHADA", "+", "EMITIR"}) {
            Button x = new Button(this);
            x.setText(s);
            if (s.equals("VOLTAR")) { x.setOnClickListener(v -> ir("mesas")); onde("voltar", x); }
            if (s.endsWith("ADA")) { x.setOnClickListener(v -> { detalhada = !detalhada; parcial(); }); botoes.put("detalhada", x); onde("detalhada", x); }
            if (s.equals("+")) { x.setOnClickListener(v -> { peloMapa = true; ir("senha"); }); onde("mais", x); }
            r.addView(x, new LinearLayout.LayoutParams(0, -2, 1));
        }
        c.addView(r);
        setContentView(c);
    }

    LinearLayout linha(View a, View q, View n, View p) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.addView(a);
        if (q != null) l.addView(q);
        if (n == null) n = texto("");
        l.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(p);
        return l;
    }
}
