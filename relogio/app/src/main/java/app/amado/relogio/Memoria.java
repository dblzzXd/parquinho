package app.amado.relogio;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Os pratos lançados, quando cada mesa foi atendida e o movimento da casa. Fica só no tablet. Usar sempre na linha principal. */
final class Memoria {
    private Memoria() {}
    static final int SOME = 30;          // minutos depois do limite em que o prato sai da lista: quase sempre já foi entregue
    static final int PARADA = 30, PARADA_FIM = 90; // mesa sem atendimento: avisa e, bem depois, desiste (já deve ter fechado)
    static final int DE_NOVO = 15;       // segundo e último aviso
    static final int VALE = 60;          // a contagem de mesas abertas vale por uma hora

    static List<Regras.Item> tela = new ArrayList<>();
    static String mesa = "", lido = "", lidoResumo = "";
    static long gasto; // milésimos de segundo da última leitura
    static final ArrayDeque<String> ultimos = new ArrayDeque<>();
    private static final Map<String, Regras.Item> vistos = new LinkedHashMap<>();
    private static final Map<String, LocalDateTime> atendida = new HashMap<>();
    private static final Map<String, Integer> avisado = new HashMap<>();
    private static int abertas = -1;
    private static LocalDateTime abertasEm;
    private static boolean carregou;

    static LocalDateTime agora() { return LocalDateTime.now(Ajustes.BRASILIA); }
    private static long min(LocalDateTime de, LocalDateTime ate) { return Duration.between(de, ate).toMinutes(); }

    /* ---------- guardar ---------- */
    private static SharedPreferences pasta(Context c) { return c.getSharedPreferences("salao", Context.MODE_PRIVATE); }

    private static void carrega(Context c) {
        if (carregou) return;
        carregou = true;
        c.getSharedPreferences("memoria", Context.MODE_PRIVATE).edit().clear().apply(); // formato das versões com o botão Saiu
        for (String s : pasta(c).getStringSet("pratos", new HashSet<>())) try {
            String[] p = s.split("\t");
            Regras.Item i = new Regras.Item(p[0], p[1], LocalDateTime.parse(p[2]), false);
            i.base = Integer.parseInt(p[3]);
            vistos.put(i.chave(), i);
            avisado.put(i.chave(), Integer.parseInt(p[4]));
        } catch (RuntimeException e) { /* linha estragada */ }
        for (String s : pasta(c).getStringSet("mesas", new HashSet<>())) try {
            String[] p = s.split("\t");
            atendida.put(p[0], LocalDateTime.parse(p[1]));
            avisado.put("mesa " + p[0], Integer.parseInt(p[2]));
        } catch (RuntimeException e) { /* linha estragada */ }
    }

    private static void guarda(Context c) {
        LocalDateTime a = agora();
        vistos.values().removeIf(i -> i.minutos(a) > Regras.limite(i) + SOME);
        atendida.values().removeIf(t -> min(t, a) > PARADA_FIM);
        avisado.keySet().removeIf(k -> !vistos.containsKey(k) && !(k.startsWith("mesa ") && atendida.containsKey(k.substring(5))));
        Set<String> p = new HashSet<>(), m = new HashSet<>();
        for (Regras.Item i : vistos.values()) p.add(i.mesa + "\t" + i.nome + "\t" + i.hora + "\t" + i.base + "\t" + avisado.getOrDefault(i.chave(), 0));
        for (Map.Entry<String, LocalDateTime> e : atendida.entrySet()) m.add(e.getKey() + "\t" + e.getValue() + "\t" + avisado.getOrDefault("mesa " + e.getKey(), 0));
        pasta(c).edit().putStringSet("pratos", p).putStringSet("mesas", m).apply();
    }

    /* ---------- movimento ---------- */
    /** Mesas vagas, ou -1 se ninguém abriu Mesas Abertas na última hora. */
    static int vagas() { return abertas < 0 || min(abertasEm, agora()) > VALE ? -1 : Math.max(0, Regras.MESAS - abertas); }
    static int base(Context c) { int m = Ajustes.movimento(c), v = vagas(); return m > 0 ? m : v < 0 ? 60 : Regras.base(v); }
    static String movimento(Context c) {
        int b = base(c), v = vagas();
        String nome = b == 40 ? "Tranquilo" : b == 60 ? "Quase cheio" : "Lotado";
        return Ajustes.movimento(c) > 0 ? nome + ", escolhido por você. Prato em " + Regras.limite(b)
                : v < 0 ? "Movimento ainda não contado. Prato em " + Regras.limite(b)
                : nome + ", " + v + (v == 1 ? " mesa vaga" : " mesas vagas") + ". Prato em " + Regras.limite(b);
    }
    /** O movimento foi escolhido à mão: vale também para o que já está na lista. */
    static void refazBase(Context c) { carrega(c); for (Regras.Item i : vistos.values()) i.base = base(c); for (Regras.Item i : tela) i.base = base(c); guarda(c); }

    /** Tela Mesas Abertas. total vem do próprio Android e conta também o que ficou fora da tela. */
    static void abriuLista(Context c, List<String> nums, int total, boolean inteira) {
        carrega(c);
        int fora = 0;
        for (String m : nums) if (!Regras.salao(m)) fora++;
        abertas = Math.max(total, nums.size()) - fora;
        abertasEm = agora();
        if (inteira) { // o que não está nela já fechou
            vistos.values().removeIf(i -> !i.mesa.isEmpty() && !nums.contains(i.mesa));
            atendida.keySet().removeIf(m -> !nums.contains(m));
        }
        guarda(c);
    }

    /* ---------- pratos ---------- */
    private static void anota(Context c, Regras.Item i, boolean novo) {
        Regras.Item velho = null; // o mesmo prato, visto no envio e depois na Detalhada, com a hora do servidor
        for (Regras.Item x : vistos.values()) if (x.mesa.equals(i.mesa) && Regras.simples(x.nome).equals(Regras.simples(i.nome)) && Math.abs(min(x.hora, i.hora)) <= 3) velho = x;
        int est = 0;
        if (velho != null) { i.base = velho.base; est = avisado.getOrDefault(velho.chave(), 0); vistos.remove(velho.chave()); avisado.remove(velho.chave()); }
        else { i.base = base(c); if (!novo) est = estagio(i.minutos(agora()) - Regras.limite(i)); } // já estava assim ao abrir a mesa: a pessoa está vendo
        if (i.minutos(agora()) > Regras.limite(i) + SOME) return;
        vistos.put(i.chave(), i);
        avisado.put(i.chave(), est);
    }

    /** "Envio de Pedido: Sucesso". */
    static void lancou(Context c, String m, List<String> nomes) {
        carrega(c);
        LocalDateTime a = agora().truncatedTo(ChronoUnit.MINUTES);
        ultimos.addFirst(String.format("%02d:%02d", a.getHour(), a.getMinute()) + "  Mesa " + (m.isEmpty() ? "?" : m) + ": " + String.join(", ", nomes));
        while (ultimos.size() > 8) ultimos.removeLast();
        if (!Regras.salao(m)) return;
        for (String n : nomes) anota(c, new Regras.Item(m, n, a, false), true);
        if (!m.isEmpty()) atendeu(c, m); else guarda(c);
    }

    /** Leitura da Detalhada. */
    static void recebe(Context c, Regras.Tela t) {
        carrega(c);
        mesa = t.mesa;
        tela = t.itens;
        if (t.itens.isEmpty() || !Regras.salao(t.mesa)) return;
        LocalDateTime ult = null;
        for (Regras.Item i : t.itens) { if (!i.saiu) anota(c, i, false); if (ult == null || i.hora.isAfter(ult)) ult = i.hora; }
        LocalDateTime tinha = atendida.get(t.mesa);
        if (!t.mesa.isEmpty() && min(ult, agora()) <= PARADA_FIM && (tinha == null || ult.isAfter(tinha))) {
            atendida.put(t.mesa, ult);
            avisado.put("mesa " + t.mesa, estMesa(min(ult, agora())));
        }
        guarda(c);
    }

    /** Lançou algo ou o garçom tocou em Já passei. */
    static void atendeu(Context c, String m) { carrega(c); atendida.put(m, agora()); avisado.put("mesa " + m, 0); guarda(c); }

    /** Os pratos da mesa que está na tela. */
    static List<Regras.Item> daTela(Context c) { List<Regras.Item> r = new ArrayList<>(); for (Regras.Item i : tela) if (!Ajustes.fora(c, i.nome)) r.add(i); return r; }
    static List<Regras.Item> foraDaConta(Context c) { List<Regras.Item> r = new ArrayList<>(); for (Regras.Item i : tela) if (Ajustes.fora(c, i.nome)) r.add(i); return r; }
    /** O que foi lançado e não conta como prato: um de cada nome, o mais novo primeiro. */
    static List<Regras.Item> foraDoSalao(Context c) {
        carrega(c);
        Map<String, Regras.Item> r = new LinkedHashMap<>();
        List<Regras.Item> l = new ArrayList<>(vistos.values());
        l.sort(Comparator.comparing((Regras.Item i) -> i.hora).reversed());
        for (Regras.Item i : l) if (Ajustes.fora(c, i.nome)) r.putIfAbsent(Regras.simples(i.nome), i);
        return new ArrayList<>(r.values());
    }
    /** Todos os pratos lembrados, do mais atrasado para o que tem mais folga. */
    static List<Regras.Item> pratos(Context c) {
        carrega(c);
        LocalDateTime a = agora();
        List<Regras.Item> r = new ArrayList<>();
        for (Regras.Item i : vistos.values()) if (!Ajustes.fora(c, i.nome) && i.minutos(a) <= Regras.limite(i) + SOME) r.add(i);
        r.sort(Comparator.comparing((Regras.Item i) -> Regras.limite(i) - i.minutos(a)));
        return r;
    }

    /* ---------- avisos ---------- */
    static final class Aviso {
        String chave, mesa, titulo, texto; long passou; int estagio, cor; boolean deMesa;
    }
    private static int estagio(long passou) { return passou >= DE_NOVO ? 3 : passou >= 0 ? 2 : passou >= -Regras.ANTES ? 1 : 0; }
    private static int estMesa(long m) { return m >= PARADA + DE_NOVO ? 2 : m >= PARADA ? 1 : 0; }
    static String lugar(String m) { int p = Regras.praca(m); return m.isEmpty() ? "Mesa ?" : "Mesa " + m + (p > 0 ? ", praça " + p : ""); }

    /** O que merece aviso agora, do mais atrasado para o menos. */
    static List<Aviso> avisos(Context c) {
        carrega(c);
        LocalDateTime a = agora();
        List<Aviso> r = new ArrayList<>();
        for (Regras.Item i : pratos(c)) {
            Aviso v = new Aviso();
            long m = i.minutos(a);
            v.passou = m - Regras.limite(i);
            v.estagio = estagio(v.passou);
            if (v.estagio == 0) continue;
            v.chave = i.chave(); v.mesa = i.mesa;
            v.cor = v.passou >= 0 ? Regras.VERMELHO : Regras.AMARELO;
            v.titulo = lugar(i.mesa);
            v.texto = i.nome + ": " + Regras.tempo(m) + (v.passou >= 0 ? ". Confere se já saiu." : ", faltam " + -v.passou + " min para " + Regras.limite(Regras.limite(i)) + ".");
            r.add(v);
        }
        for (Map.Entry<String, LocalDateTime> e : atendida.entrySet()) {
            long m = min(e.getValue(), a);
            if (m < PARADA || m > PARADA_FIM) continue;
            Aviso v = new Aviso();
            v.deMesa = true; v.chave = "mesa " + e.getKey(); v.mesa = e.getKey(); v.passou = m - PARADA; v.estagio = estMesa(m); v.cor = Regras.VERMELHO;
            v.titulo = lugar(v.mesa); v.texto = m + " min sem atendimento. Passa lá.";
            r.add(v);
        }
        r.sort(Comparator.comparing((Aviso v) -> -v.passou));
        return r;
    }

    /** Os avisos que ainda não foram dados; ao devolver, já conta como dados. */
    static List<Aviso> novos(Context c) {
        List<Aviso> r = new ArrayList<>();
        for (Aviso v : avisos(c)) if (v.estagio > avisado.getOrDefault(v.chave, 0)) { avisado.put(v.chave, v.estagio); r.add(v); }
        if (!r.isEmpty()) guarda(c);
        return r;
    }
}
