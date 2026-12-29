package app.amado.relogio;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** O que o analista já viu: itens da tela, itens lembrados e os marcados como "Saiu". Só na linha principal. */
final class Memoria {
    private Memoria() {}
    static final int LEMBRA = 30; // depois do limite, um item fora da tela é lembrado por mais estes minutos

    static List<Regras.Item> tela = new ArrayList<>();
    static String mesa = "", lido = "", lidoResumo = "";
    private static final Map<String, Regras.Item> vistos = new LinkedHashMap<>();
    private static final Set<String> sairam = new HashSet<>();
    private static boolean carregou;

    static LocalDateTime agora() { return LocalDateTime.now(Ajustes.BRASILIA); }

    private static SharedPreferences pasta(Context c) { return c.getSharedPreferences("memoria", Context.MODE_PRIVATE); }

    private static void carrega(Context c) {
        if (carregou) return;
        carregou = true;
        sairam.addAll(pasta(c).getStringSet("sairam", new HashSet<>()));
        for (String s : pasta(c).getStringSet("vistos", new HashSet<>())) {
            String[] p = s.split("\t");
            try { Regras.Item i = new Regras.Item(p[0], p[1], LocalDateTime.parse(p[2]), false); vistos.put(i.chave(), i); } catch (RuntimeException e) { /* linha estragada */ }
        }
    }

    private static void guarda(Context c) {
        LocalDateTime a = agora();
        vistos.values().removeIf(i -> i.minutos(a) > Regras.MAXIMO + 60);
        sairam.removeIf(k -> { try { return LocalDateTime.parse(k.substring(k.lastIndexOf('|') + 1)).isBefore(a.minusHours(12)); } catch (RuntimeException e) { return true; } });
        Set<String> v = new HashSet<>();
        for (Regras.Item i : vistos.values()) v.add(i.mesa + "\t" + i.nome + "\t" + i.hora);
        pasta(c).edit().putStringSet("vistos", v).putStringSet("sairam", new HashSet<>(sairam)).apply();
    }

    static void recebe(Context c, Regras.Tela t) {
        carrega(c);
        tela = t.itens;
        mesa = t.mesa;
        boolean mudou = false;
        for (Regras.Item i : t.itens) {
            if (i.saiu) mudou |= sairam.add(i.chave());
            mudou |= vistos.put(i.chave(), i) == null;
        }
        if (mudou) guarda(c);
    }

    static void saiu(Context c, Collection<Regras.Item> l) { carrega(c); for (Regras.Item i : l) sairam.add(i.chave()); guarda(c); }
    static void naoSaiu(Context c, Collection<Regras.Item> l) { for (Regras.Item i : l) sairam.remove(i.chave()); guarda(c); }

    /** As bebidas da mesa aberta: ficam fora da conta, mas dá para vê-las e corrigir um prato tomado por bebida. */
    static List<Regras.Item> bebidas(Context c) {
        List<Regras.Item> r = new ArrayList<>();
        for (Regras.Item i : tela) if (Ajustes.bebida(c, i.nome)) r.add(i);
        return r;
    }

    /** Da mesa que está aberta, os pratos que ainda não saíram. */
    static List<Regras.Item> pendentes(Context c) {
        carrega(c);
        List<Regras.Item> r = new ArrayList<>();
        for (Regras.Item i : tela) if (!sairam.contains(i.chave()) && !Ajustes.bebida(c, i.nome)) r.add(i);
        return r;
    }

    /** De mesas já fechadas na tela, o que passou do limite há pouco. */
    static List<Regras.Item> lembrados(Context c) {
        carrega(c);
        LocalDateTime a = agora();
        int lim = Ajustes.limite(c);
        Set<String> naTela = new HashSet<>();
        for (Regras.Item i : tela) naTela.add(i.chave());
        List<Regras.Item> r = new ArrayList<>();
        for (Regras.Item i : vistos.values()) {
            long m = i.minutos(a);
            if (m >= lim && m <= lim + LEMBRA && !naTela.contains(i.chave()) && !sairam.contains(i.chave()) && !Ajustes.bebida(c, i.nome)) r.add(i);
        }
        r.sort(Comparator.comparing((Regras.Item i) -> i.hora));
        return r;
    }
}
