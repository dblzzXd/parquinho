package app.amado.falso;

import android.app.Activity;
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
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** Imita as telas Mesas Abertas e Parcial do iMenu, com nomes inventados e horas contadas a partir de agora. */
public class Tela extends Activity {
    static final Object[][] ITENS = {{"FULANO", 68, "1,000", "CARNE DE SOL C/MACAXEIRA ENT", "R$ 64,00"}, {"FULANO", 68, "1,000", "CER ORIGINAL 600ML", "R$ 20,00"},
            {"BELTRANA", 47, "2,000", "TACA DE VINHO SECO", "R$ 68,00"}, {"BELTRANA", 12, "1,000", "CASQUINHA DE SIRI NA MANTEIGA", "R$ 26,00"}};
    boolean detalhada;

    TextView texto(String s) { TextView t = new TextView(this); t.setText(s); t.setTextSize(17); t.setTextColor(Color.WHITE); t.setPadding(8, 0, 8, 0); return t; }
    LinearLayout coluna(String titulo) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundColor(Color.BLACK);
        c.setFitsSystemWindows(true);
        TextView t = texto(titulo);
        t.setGravity(Gravity.CENTER);
        c.addView(t);
        return c;
    }
    void onde(String nome, View v) { v.postDelayed(() -> { int[] p = new int[2]; v.getLocationOnScreen(p); Log.i("FALSO", nome + "=" + (p[0] + v.getWidth() / 2) + " " + (p[1] + v.getHeight() / 2)); }, 800); }

    @Override protected void onCreate(Bundle b) { super.onCreate(b); mesas(); }
    @Override public void onBackPressed() { mesas(); }

    void mesas() {
        detalhada = false;
        LinearLayout c = coluna("Mesas Abertas");
        ListView l = new ListView(this);
        l.setAdapter(new ArrayAdapter<String>(this, 0, new String[]{"MESA 7", "MESA 10", "MESA 16", "MESA 18"}) {
            @Override public View getView(int i, View v, ViewGroup g) { TextView t = texto(getItem(i)); t.setPadding(8, 30, 8, 30); if (i == 0) onde("mesa", t); return t; }
        });
        l.setOnItemClickListener((p, v, i, id) -> v.post(this::parcial)); // depois do toque terminar, como quem abre outra janela
        c.addView(l);
        setContentView(c);
    }

    void parcial() {
        LinearLayout c = coluna("Parcial");
        for (String[] s : new String[][]{{"Subtotal", "R$ 178,00"}, {"Tx Serviço", "R$ 17,80"}, {"Desconto", "R$ 0,00"}, {"Total", "R$ 195,80"}, {"Total Recebido", "R$ 0,00"}}) c.addView(linha(texto(s[0]), null, null, texto(s[1])));
        ListView l = new ListView(this);
        l.setAdapter(new ArrayAdapter<Object[]>(this, 0, ITENS) {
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
            if (s.equals("VOLTAR")) { x.setOnClickListener(v -> mesas()); onde("voltar", x); }
            if (s.endsWith("ADA")) { x.setOnClickListener(v -> { detalhada = !detalhada; parcial(); }); onde("detalhada", x); }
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
