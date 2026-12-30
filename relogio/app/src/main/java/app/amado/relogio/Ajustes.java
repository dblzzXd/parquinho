package app.amado.relogio;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.ZoneId;
import java.util.TreeSet;

/** O que fica guardado no tablet. */
final class Ajustes {
    static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");
    static final int[] MINUTOS = {10, 15, 20, 25, 30, 40, 50, 60};
    static final int[] MOVIMENTOS = {0, 40, 60, 90};
    static final int MENOR = 20, MAIOR = 72;
    private Ajustes() {}

    static SharedPreferences de(Context c) { return c.getSharedPreferences("relogio", Context.MODE_PRIVATE); }
    static boolean ligado(Context c) { return de(c).getBoolean("ligado", true); }
    static boolean segundos(Context c) { return de(c).getBoolean("segundos", false); }
    static boolean aberto(Context c) { return de(c).getBoolean("aberto", true); }
    /** 0: o app conta as mesas vagas; 40, 60 ou 90: a pessoa escolheu o tempo de prato. */
    static int movimento(Context c) { return de(c).getInt("movimento", 0); }

    /** Só prato principal conta. Vale a correção da pessoa; sem correção, o que o nome indica. */
    static boolean fora(Context c, String nome) {
        String s = Regras.simples(nome);
        if (de(c).contains("tipo:" + s)) return de(c).getBoolean("tipo:" + s, false);
        return !Regras.prato(nome);
    }
    static void trocaTipo(Context c, String nome) { de(c).edit().putBoolean("tipo:" + Regras.simples(nome), !fora(c, nome)).apply(); }

    /** Primeira vez nesta versão: relógio em cima, no centro, e sem as marcas de minutos. */
    static void migra(Context c) { if (!de(c).contains("v2")) de(c).edit().putBoolean("v2", true).putFloat("x", .5f).putFloat("y", 0f).putString("marcas", "").putBoolean("aberto", true).apply(); }

    /** O aplicativo de pedidos que o analista pode ler; vazio enquanto não houver. */
    static String app(Context c) { return de(c).getString("app", ""); }
    /** Qual das Visual.LETRAS desenha os números. */
    static int letra(Context c) { return Math.max(0, Math.min(Visual.LETRAS.length - 1, de(c).getInt("letra", 0))); }
    static int tamanho(Context c) { return de(c).getInt("tamanho", 38); }

    /** Marcas "30 min atrás", em ordem: servem para comparar com a hora em que o prato foi lançado. */
    static TreeSet<Integer> marcas(Context c) {
        TreeSet<Integer> r = new TreeSet<>();
        for (String s : de(c).getString("marcas", "").split(",")) if (!s.isEmpty()) r.add(Integer.parseInt(s));
        return r;
    }

    static void marcas(Context c, TreeSet<Integer> m) {
        StringBuilder b = new StringBuilder();
        for (int i : m) b.append(b.length() > 0 ? "," : "").append(i);
        de(c).edit().putString("marcas", b.toString()).apply();
    }
}
