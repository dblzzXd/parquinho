package app.amado.relogio;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.ZoneId;
import java.util.TreeSet;

/** O que fica guardado no tablet. */
final class Ajustes {
    static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");
    static final int[] MINUTOS = {10, 15, 20, 25, 30, 40, 50, 60};
    static final int[] LIMITES = {20, 30, 40, 45, 50, 60, 75, 90}, LIMITES_BEBIDA = {5, 10, 15, 20, 25, 30, 40, 60};
    static final int MENOR = 20, MAIOR = 72;
    private Ajustes() {}

    static SharedPreferences de(Context c) { return c.getSharedPreferences("relogio", Context.MODE_PRIVATE); }
    static boolean ligado(Context c) { return de(c).getBoolean("ligado", true); }
    static boolean segundos(Context c) { return de(c).getBoolean("segundos", false); }
    static boolean aberto(Context c) { return de(c).getBoolean("aberto", true); }
    /** Em quantos minutos um item conta como atraso. */
    static int limitePrato(Context c) { return de(c).getInt("limite", 60); }
    static int limiteBebida(Context c) { return de(c).getInt("limiteBebida", 10); }
    static int limite(Context c, Regras.Item i) { return bebida(c, i.nome) ? limiteBebida(c) : limitePrato(c); }

    /** Vale a correção da pessoa; sem correção, o que o nome indica. */
    static boolean bebida(Context c, String nome) {
        String s = Regras.simples(nome);
        if (de(c).contains("tipo:" + s)) return de(c).getBoolean("tipo:" + s, false);
        return Regras.bebida(nome);
    }
    static void trocaTipo(Context c, String nome) { de(c).edit().putBoolean("tipo:" + Regras.simples(nome), !bebida(c, nome)).apply(); }

    /** O aplicativo de pedidos que o analista pode ler; vazio enquanto não houver. */
    static String app(Context c) { return de(c).getString("app", ""); }
    static int tamanho(Context c) { return de(c).getInt("tamanho", 38); }

    /** Marcas "30 min atrás", em ordem: servem para comparar com a hora em que o prato foi lançado. */
    static TreeSet<Integer> marcas(Context c) {
        TreeSet<Integer> r = new TreeSet<>();
        for (String s : de(c).getString("marcas", "30").split(",")) if (!s.isEmpty()) r.add(Integer.parseInt(s));
        return r;
    }

    static void marcas(Context c, TreeSet<Integer> m) {
        StringBuilder b = new StringBuilder();
        for (int i : m) b.append(b.length() > 0 ? "," : "").append(i);
        de(c).edit().putString("marcas", b.toString()).apply();
    }
}
