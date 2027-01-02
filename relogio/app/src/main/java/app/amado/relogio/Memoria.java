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

/** Os pratos lançados e o movimento da casa. Rede troca os pratos com os outros tablets, se este estiver junto. Usar sempre na linha principal. */
final class Memoria {
    private Memoria() {}
    static final int SOME = 30;          // minutos depois do limite em que o prato sai da lista: quase sempre já foi entregue
    static final int DE_NOVO = 15;       // segundo e último aviso
    private static final int TIRADO = 9; // no lugar do aviso: a pessoa tirou este prato da lista
    static final int VALE = 60;          // a contagem de mesas abertas vale por uma hora

    static List<Regras.Item> tela = new ArrayList<>();
    static String mesa = "", lido = "", lidoResumo = "";
    static long gasto; // milésimos de segundo da última leitura
    static volatile LocalDateTime lidoEm; // última vez que a tela do aplicativo de pedidos foi lida
    static final ArrayDeque<String> ultimos = new ArrayDeque<>();
    private static final Map<String, Regras.Item> vistos = new LinkedHashMap<>();
    private static final Map<String, Integer> avisado = new HashMap<>();
    private static final Map<String, LocalDateTime> fechada = new HashMap<>(); // mesas que fecharam: pratos de antes disso não voltam pela rede
    private static final Map<String, LocalDateTime> faltou = new LinkedHashMap<>(); // mesas com pedido enviado que não deu para ler inteiro
    static final int ESPERA_LER = 40;    // minutos em que a lista pede para abrir a Detalhada dessas mesas
    private static final Map<String, LocalDateTime> pediu = new HashMap<>(); // mesas que já pediram prato e não fecharam: servem para deduzir a mesa que não deu para ler
    private static final int SENTADA = 150; // minutos em que uma mesa ainda conta como quem já pediu
    private static final Map<LocalDateTime, String> pistas = new HashMap<>(); // pedido sem mesa, pela hora: o começo do número, se foi lido
    private static final List<String[]> ordem = new ArrayList<>(); // mesas que a pessoa arrastou, na ordem em que arrastou (Regras.arruma)
    private static int abertas = -1;
    private static LocalDateTime abertasEm;
    private static boolean carregou;

    static LocalDateTime agora() { return LocalDateTime.now(Ajustes.BRASILIA); }
    private static long min(LocalDateTime de, LocalDateTime ate) { return Duration.between(de, ate).toMinutes(); }

    /* ---------- guardar ---------- */
    private static SharedPreferences pasta(Context c) { return c.getSharedPreferences("salao", Context.MODE_PRIVATE); }

    private static SharedPreferences historico(Context c) { return c.getSharedPreferences("lancamentos", Context.MODE_PRIVATE); }

    private static void carrega(Context c) {
        if (carregou) return;
        carregou = true;
        c.getSharedPreferences("memoria", Context.MODE_PRIVATE).edit().clear().apply(); // formato das versões com o botão Saiu
        for (String s : pasta(c).getStringSet("pratos", new HashSet<>())) try {
            String[] p = s.split("\t");
            Regras.Item i = new Regras.Item(p[0], p[1], LocalDateTime.parse(p[2]), false);
            i.base = Integer.parseInt(p[3]);
            if (p.length > 5) i.fonte = p[5].charAt(0);
            if (p.length > 7) { i.de = p[6]; i.vez = Integer.parseInt(p[7]); }
            vistos.put(i.chave(), i);
            avisado.put(i.chave(), Integer.parseInt(p[4]));
        } catch (RuntimeException e) { /* linha estragada */ }
        for (String s : pasta(c).getStringSet("faltou", new HashSet<>())) try { String[] p = s.split("\t"); faltou.put(p[0], LocalDateTime.parse(p[1])); } catch (RuntimeException e) { /* linha estragada */ }
        for (String s : pasta(c).getStringSet("pediu", new HashSet<>())) try { String[] p = s.split("\t"); pediu.put(p[0], LocalDateTime.parse(p[1])); } catch (RuntimeException e) { /* linha estragada */ }
        for (String s : pasta(c).getStringSet("pistas", new HashSet<>())) try { String[] p = s.split("\t"); pistas.put(LocalDateTime.parse(p[0]), p[1]); } catch (RuntimeException e) { /* linha estragada */ }
        for (String s : pasta(c).getString("ordem", "").split("\n")) { String[] p = s.split("\t", -1); if (p.length == 3) ordem.add(p); }
        for (String s : historico(c).getString("ultimos", "").split("\n")) if (!s.isEmpty()) ultimos.addLast(s);
        for (String s : pasta(c).getStringSet("fechadas", new HashSet<>())) try { String[] p = s.split("\t"); fechada.put(p[0], LocalDateTime.parse(p[1])); } catch (RuntimeException e) { /* linha estragada */ }
    }

    private static void guarda(Context c) {
        LocalDateTime a = agora();
        for (Regras.Item i : vistos.values()) if (!i.mesa.isEmpty() && Regras.prato(i.nome)) pediu.merge(i.mesa, i.hora, (x, y) -> x.isAfter(y) ? x : y);
        pediu.values().removeIf(t -> min(t, a) > SENTADA);
        pistas.keySet().removeIf(t -> min(t, a) > SENTADA);
        vistos.values().removeIf(i -> i.minutos(a) > Regras.limite(i) + SOME);
        avisado.keySet().removeIf(k -> !vistos.containsKey(k));
        fechada.values().removeIf(t -> min(t, a) > 240);
        faltou.values().removeIf(t -> min(t, a) > ESPERA_LER);
        Set<String> p = new HashSet<>(), f = new HashSet<>(), q = new HashSet<>();
        for (Map.Entry<String, LocalDateTime> e : faltou.entrySet()) q.add(e.getKey() + "\t" + e.getValue());
        for (Map.Entry<String, LocalDateTime> e : fechada.entrySet()) f.add(e.getKey() + "\t" + e.getValue());
        for (Regras.Item i : vistos.values()) p.add(i.mesa + "\t" + i.nome + "\t" + i.hora + "\t" + i.base + "\t" + avisado.getOrDefault(i.chave(), 0) + "\t" + i.fonte + "\t" + i.de + "\t" + i.vez);
        ordem.removeIf(o -> { for (Regras.Item i : vistos.values()) if (i.mesa.equals(o[0])) return false; return true; });
        List<String> g = new ArrayList<>();
        for (String[] o : ordem) g.add(String.join("\t", o));
        Set<String> d = new HashSet<>(), t = new HashSet<>();
        for (Map.Entry<String, LocalDateTime> e : pediu.entrySet()) d.add(e.getKey() + "\t" + e.getValue());
        for (Map.Entry<LocalDateTime, String> e : pistas.entrySet()) t.add(e.getKey() + "\t" + e.getValue());
        pasta(c).edit().putStringSet("pediu", d).putStringSet("pistas", t).putString("ordem", String.join("\n", g)).putStringSet("pratos", p).putStringSet("fechadas", f).putStringSet("faltou", q).remove("mesas").apply();
        historico(c).edit().putString("ultimos", String.join("\n", ultimos)).apply();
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
                : nome + ", " + v + (v == 1 ? " vaga de " : " vagas de ") + Regras.MESAS + " mesas. Prato em " + Regras.limite(b);
    }
    /** O movimento foi escolhido à mão: vale também para o que já está na lista. */
    static void refazBase(Context c) { carrega(c); for (Regras.Item i : vistos.values()) i.base = base(c); for (Regras.Item i : tela) i.base = base(c); guarda(c); }

    /** Tela Mesas Abertas. total vem do próprio Android e conta também o que ficou fora da tela. */
    static void abriuLista(Context c, List<String> nums, int total, boolean inteira, LocalDateTime desde) {
        carrega(c);
        int fora = 0;
        for (String m : nums) if (!Regras.contaVaga(m)) fora++;
        abertas = Math.max(total, nums.size()) - fora;
        abertasEm = agora();
        Rede.movimento(abertas);
        if (inteira) { // o que não está nela já fechou. A lista pode ter uns minutos: prato novo de outro tablet não sai por causa dela
            LocalDateTime ate = desde.minusMinutes(5);
            for (Regras.Item i : new ArrayList<>(vistos.values())) if (!i.mesa.isEmpty() && !nums.contains(i.mesa) && !(i.vez > 0 && nums.contains(i.de)) && i.hora.isBefore(ate)) { // trocada só aqui: no iMenu, a mesa aberta ainda é a antiga
                vistos.remove(i.chave());
                fechada.put(i.mesa, ate);
                if (i.vez > 0) fechada.put(i.de, ate);
            }
            pediu.entrySet().removeIf(e -> !nums.contains(e.getKey()) && e.getValue().isBefore(ate));
            faltou.entrySet().removeIf(e -> !e.getKey().isEmpty() && !nums.contains(e.getKey()) && e.getValue().isBefore(ate)); // mesa fechada: não há mais o que conferir
        }
        guarda(c);
    }

    /* ---------- outros tablets ---------- */
    /** de: a mesa em que o prato nasceu. mesa: onde está agora; com "?" no fim, não deu para ler. vez: quantas vezes mudou. Devolve true se a lista mudou. */
    static boolean daRede(Context c, String de, String mesa, String nome, LocalDateTime hora, int base, int vez) {
        carrega(c);
        LocalDateTime a = agora();
        String comeco = "";
        boolean sem = mesa.endsWith("?");
        if (sem) { comeco = mesa.substring(0, mesa.length() - 1); mesa = ""; }
        if (nome.equals(FALTOU) || nome.equals(LIDO)) { // um pedido que o outro tablet não leu inteiro, ou que alguém já completou
            LocalDateTime f = faltou.get(mesa);
            boolean mesmo = f != null && Math.abs(min(f, hora)) <= 3, entra = nome.equals(FALTOU) && !mesmo && hora.isBefore(a.plusMinutes(5)) && min(hora, a) <= ESPERA_LER;
            if (nome.equals(LIDO) && mesmo) faltou.remove(mesa); else if (entra) faltou.put(mesa, hora); else return false;
            guarda(c);
            if (Servico.agora != null) Servico.agora.redesenha();
            return true;
        }
        if (mesa.isEmpty() && !sem || !Regras.salao(mesa) || nome.isEmpty() || nome.length() > 90 || hora.isAfter(a.plusMinutes(60))) return false;
        if (hora.isAfter(a)) hora = a.truncatedTo(ChronoUnit.MINUTES); // o relógio de um dos tablets está errado: não perde o prato por isso
        LocalDateTime f = fechada.get(mesa);
        if (f != null && hora.isBefore(f)) return false;
        Regras.Item x = Regras.nascido(vistos.values(), de, nome, hora);
        if (x != null) {
            if (vez < x.vez && Ajustes.flutua(c)) Rede.manda(x); // um tablet que estava sem internet mandou a mesa antiga: o do gerente repete a certa
            if (vez == 0 || vez < x.vez || x.mesa.equals(mesa) || mesa.isEmpty()) return false;
            poeEm(x, mesa, vez);
            guarda(c);
            if (Servico.agora != null) Servico.agora.redesenha();
            return true;
        }
        Regras.Item i = new Regras.Item(mesa, nome, hora, false);
        if (!de.equals(mesa)) { i.de = de; i.vez = vez; }
        if (sem && comeco.matches("[0-9]")) pistas.put(hora, comeco);
        i.base = base == 40 || base == 90 ? base : 60;
        i.fonte = Regras.REDE;
        long m = i.minutos(a);
        if (igual(i) != null || m > Regras.limite(i) + SOME) return false;
        vistos.put(i.chave(), i);
        avisado.put(i.chave(), m < 5 ? 0 : estagio(m - Regras.limite(i))); // chegou atrasado pela rede: entra na lista sem disparar vários avisos de uma vez
        guarda(c);
        if (Servico.agora != null) Servico.agora.redesenha();
        return true;
    }
    static void movimentoDaRede(Context c, int n, LocalDateTime em) {
        if (n < 0 || n > 200 || abertasEm != null && !em.isAfter(abertasEm)) return;
        abertas = n;
        abertasEm = em;
        if (Servico.agora != null) Servico.agora.redesenha();
    }
    /** Este tablet acabou de se juntar: os outros recebem o que ele já tinha. */
    private static final String FALTOU = "?", LIDO = "!";
    private static void faltou(String m, LocalDateTime hora) { faltou.put(m, hora); Rede.falta(m, hora, FALTOU); }
    static void compartilha(Context c) { for (Regras.Item i : pratos(c, 0)) Rede.manda(i); }

    /* ---------- pratos ---------- */
    /** O mesmo prato já anotado: visto no envio, na Detalhada (com a hora do servidor) ou em outro tablet. */
    private static Regras.Item igual(Regras.Item i) {
        for (Regras.Item x : vistos.values()) if (x.mesa.equals(i.mesa) && Regras.mesmoPrato(x.nome, i.nome) && Math.abs(min(x.hora, i.hora)) <= 3) return x;
        return null;
    }

    /** A pessoa tirou este prato da lista. Fica guardado, escondido, para a Detalhada ou outro tablet não trazerem de volta. */
    static void tira(Context c, Regras.Item i) {
        carrega(c);
        Regras.Item x = igual(i);
        if (x == null) { x = i; vistos.put(i.chave(), i); }
        avisado.put(x.chave(), TIRADO);
        guarda(c);
    }
    private static boolean tirado(Regras.Item i) { Regras.Item x = igual(i); return x != null && avisado.getOrDefault(x.chave(), 0) == TIRADO; }

    /* ---------- trocar de mesa ---------- */
    /** Põe o prato em outra mesa, sem avisar a rede. Se ele já está lá (a Detalhada mostrou primeiro), não duplica. */
    private static Regras.Item poeEm(Regras.Item x, String para, int vez) {
        int e = avisado.getOrDefault(x.chave(), 0);
        vistos.remove(x.chave());
        avisado.remove(x.chave());
        Regras.Item i = x.naMesa(para, vez);
        if (igual(i) == null) { vistos.put(i.chave(), i); avisado.put(i.chave(), e); }
        return i;
    }
    static boolean temPrato(Context c, String m) { return !daMesa(c, m).isEmpty(); }
    /** As pessoas da mesa "de" foram para "para". troca: as de lá vêm para cá; senão, os pratos das duas ficam juntos. Vale só para o que já foi pedido. */
    static void transfere(Context c, String de, String para, boolean troca) {
        carrega(c);
        if (de.equals(para) || de.isEmpty() || para.isEmpty()) return;
        List<Regras.Item> vao = new ArrayList<>(), vem = new ArrayList<>();
        for (Regras.Item x : vistos.values()) if (x.mesa.equals(de)) vao.add(x); else if (troca && x.mesa.equals(para)) vem.add(x);
        Map<String, Integer> e = new HashMap<>();
        for (List<Regras.Item> l : List.of(vao, vem)) for (Regras.Item x : l) { e.put(x.chave(), avisado.getOrDefault(x.chave(), 0)); vistos.remove(x.chave()); avisado.remove(x.chave()); } // tira todos antes: o mesmo prato nas duas mesas não pode se confundir
        for (List<Regras.Item> l : List.of(vao, vem)) for (Regras.Item x : l) {
            Regras.Item i = x.naMesa(l == vao ? para : de, x.vez + 1);
            vistos.put(i.chave(), i);
            avisado.put(i.chave(), e.get(x.chave()));
            if (!Ajustes.fora(c, i.nome)) Rede.manda(i);
        }
        LocalDateTime f = faltou.remove(de), g = troca ? faltou.remove(para) : null;
        if (f != null) faltou.put(para, f);
        if (g != null) faltou.put(de, g);
        LocalDateTime p = pediu.remove(de), q = troca ? pediu.remove(para) : null;
        if (p != null) pediu.put(para, p);
        if (q != null) pediu.put(de, q);
        ordem.removeIf(o -> o[0].equals(de) || troca && o[0].equals(para));
        Diario.poe(c, (troca ? "trocou as mesas " : "mudou a mesa ") + de + " e " + para + ": " + vao.size() + " e " + vem.size());
        guarda(c);
    }

    /* ---------- ordem da lista ---------- */
    /** A pessoa arrastou a mesa para cima deste prato; null: para o fim. Só neste tablet. */
    static void poeAntes(Context c, String mesa, Regras.Item alvo) {
        carrega(c);
        ordem.removeIf(o -> o[0].equals(mesa));
        ordem.add(new String[]{mesa, alvo == null ? "" : alvo.chave(), alvo == null ? "" : alvo.mesa});
        guarda(c);
    }
    static boolean temOrdem() { return !ordem.isEmpty(); }
    static void ordemNormal(Context c) { ordem.clear(); guarda(c); }

    /* ---------- pedido sem a mesa ---------- */
    /** A mesa que deve ser, ou vazio. A pessoa confirma, porque um prato na mesa errada ninguém percebe. */
    static String palpite(Context c, LocalDateTime hora) { return Regras.deduz(pistas.getOrDefault(hora, ""), pediu.keySet(), Ajustes.pracas(c)); }
    /** Ele aprende: depois de tantos palpites certos seguidos, decide sozinho, mas ainda dá alguns minutos para a pessoa corrigir. Um erro, e volta a perguntar. */
    static final int CERTOS = 10, PRAZO = 5;
    static boolean sabe(Context c) { return pasta(c).getInt("certos", 0) >= CERTOS; }
    private static void confereu(Context c, LocalDateTime hora, String m) {
        String p = palpite(c, hora);
        if (p.isEmpty()) return;
        int n = p.equals(m) ? pasta(c).getInt("certos", 0) + 1 : 0;
        pasta(c).edit().putInt("certos", n).apply();
        Diario.poe(c, "palpite " + p + ", era " + m + ": " + n + " certos seguidos");
    }
    /** De minuto em minuto: o que ele já sabe deduzir e ninguém corrigiu vai para a mesa. */
    static boolean decide(Context c) {
        carrega(c);
        if (pistas.isEmpty() || !sabe(c)) return false;
        boolean fez = false;
        LocalDateTime a = agora();
        for (LocalDateTime h : new ArrayList<>(pistas.keySet())) {
            String p = palpite(c, h);
            if (p.isEmpty() || min(h, a) < PRAZO) continue;
            Diario.poe(c, "decidiu sozinho: mesa " + p);
            poeMesa(c, h, p);
            fez = true;
        }
        return fez;
    }
    static String pista(LocalDateTime hora) { return pistas.getOrDefault(hora, ""); }
    /** O que aparece no lugar da mesa: "15", "15?", "1?" ou "?". */
    static String rotulo(Context c, Regras.Item i) { if (!i.mesa.isEmpty()) return i.mesa; String p = palpite(c, i.hora); return (p.isEmpty() ? pista(i.hora) : p) + "?"; }
    /** A pessoa disse de que mesa é o pedido: vale para todos os pratos dele, e os outros tablets recebem. */
    static void disseMesa(Context c, LocalDateTime hora, String m) {
        carrega(c);
        confereu(c, hora, m);
        Diario.poe(c, "a pessoa disse: mesa " + m);
        poeMesa(c, hora, m);
    }
    private static void poeMesa(Context c, LocalDateTime hora, String m) {
        for (Regras.Item x : new ArrayList<>(vistos.values())) if (x.mesa.isEmpty() && x.hora.equals(hora)) {
            Regras.Item i = poeEm(x, m, x.vez + 1);
            if (!Ajustes.fora(c, i.nome)) Rede.manda(i);
        }
        pistas.remove(hora);
        LocalDateTime f = faltou.get("");
        if (f != null && f.equals(hora)) { faltou.remove(""); faltou.put(m, f); }
        guarda(c);
    }

    private static void anota(Context c, Regras.Item i, boolean novo) {
        Regras.Item velho = igual(i), foi = novo || velho != null ? null : Regras.nascido(vistos.values(), i.mesa, i.nome, i.hora);
        if (foi != null && foi.vez > 0) return; // a mesa foi trocada aqui, e o iMenu ainda mostra na antiga
        if (i.mesa.isEmpty() && !novo && Regras.emOutraMesa(vistos.values(), i)) return; // Detalhada lida antes de saber a mesa: o prato já está na lista, na mesa certa
        if (velho == null && !novo) { // estava como "Mesa ?" e a Detalhada mostrou a mesa. Num pedido novo, não: duas mesas podem pedir o mesmo prato
            Regras.Item x = Regras.semMesa(vistos.values(), i);
            if (x != null) {
                if (pistas.containsKey(x.hora)) { confereu(c, x.hora, i.mesa); pistas.remove(x.hora); } // a Detalhada respondeu
                i.base = x.base;
                int e = avisado.getOrDefault(x.chave(), 0);
                vistos.remove(x.chave());
                avisado.remove(x.chave());
                if (x.nome.length() > i.nome.length()) i = i.com(i.mesa, x.nome, i.hora);
                i.fonte = x.fonte;
                i.de = x.de;
                i.vez = x.vez + 1;
                vistos.put(i.chave(), i);
                avisado.put(i.chave(), e);
                if (!Ajustes.fora(c, i.nome)) Rede.manda(i);
                return;
            }
        }
        if (velho != null && velho.nome.length() > i.nome.length()) i = i.com(i.mesa, velho.nome, i.hora); // fica o nome inteiro
        int est = 0;
        if (velho != null && !novo && velho.fonte == Regras.LANCADO) { i = i.com(i.mesa, i.nome, velho.hora); i.fonte = velho.fonte; } // a hora em que este tablet enviou é a certa
        if (velho != null) { i.base = velho.base; i.de = velho.de; i.vez = velho.vez; est = avisado.getOrDefault(velho.chave(), 0); vistos.remove(velho.chave()); avisado.remove(velho.chave()); }
        else { i.base = base(c); if (!novo) est = estagio(i.minutos(agora()) - Regras.limite(i)); } // já estava assim ao abrir a mesa: a pessoa está vendo
        if (i.minutos(agora()) > Regras.limite(i) + SOME) return;
        vistos.put(i.chave(), i);
        avisado.put(i.chave(), est);
        if (velho == null && !Ajustes.fora(c, i.nome)) Rede.manda(i);
    }

    /** O pedido foi enviado. visto: o "Sucesso" apareceu; senão, tocaram em Enviar e não houve recado de erro. inteiro: todos os itens foram lidos. */
    static void lancou(Context c, String m, List<String> nomes, LocalDateTime quando, boolean visto, boolean inteiro) {
        carrega(c);
        LocalDateTime a = quando.truncatedTo(ChronoUnit.MINUTES);
        String pi = Regras.pista(m);
        if (!pi.isEmpty()) { m = ""; pistas.put(a, pi); }
        ultimos.addFirst(String.format("%02d:%02d", a.getHour(), a.getMinute()) + "  Mesa " + (m.isEmpty() ? pi + "?" : m) + ": " + (nomes.isEmpty() ? "enviado, mas não deu tempo de ler os pratos" : String.join(", ", nomes)) + (visto ? "" : " (sem ver o Sucesso)") + (inteiro || nomes.isEmpty() ? "" : " (lista incompleta)"));
        while (ultimos.size() > 8) ultimos.removeLast();
        if (!Regras.salao(m)) { guarda(c); return; }
        if (nomes.isEmpty() || !inteiro) faltou(m, a);
        int p = 0;
        for (String n : nomes) { Regras.Item i = new Regras.Item(m, n, a, false); i.fonte = Regras.LANCADO; anota(c, i, true); if (!Ajustes.fora(c, n)) p++; }
        guarda(c);
        if (!Ajustes.flutua(c)) return; // no tablet do garçom, nada aparece por cima do iMenu
        // confirma na hora: dá para saber se funcionou sem abrir a lista. Só bebida ou entrada não diz nada
        String onde = "Mesa " + rotulo(c, new Regras.Item(m, "", a, false)) + (Regras.naPraca(m, Ajustes.pracas(c)) ? "" : ", praça " + Regras.praca(m)); // de outra praça: vai para a lista dos outros tablets
        if (nomes.isEmpty()) android.widget.Toast.makeText(c, onde + ": não li os pratos", android.widget.Toast.LENGTH_SHORT).show();
        else if (p > 0) android.widget.Toast.makeText(c, onde + ": " + p + (p == 1 ? " prato na lista" : " pratos na lista"), android.widget.Toast.LENGTH_SHORT).show();
    }

    /** Minutos que o relógio do servidor do iMenu está na frente deste tablet. */
    static int adianto(Context c) { return pasta(c).getInt("adianto", 0); }
    private static void acerta(Context c, int d, boolean sabe) {
        int muda = d - adianto(c);
        pasta(c).edit().putInt("adianto", d).putBoolean("sabe", sabe || pasta(c).getBoolean("sabe", false)).apply();
        Diario.poe(c, "relógio do servidor: " + d + " min na frente");
        if (muda == 0) return;
        for (Regras.Item i : new ArrayList<>(vistos.values())) if (i.fonte == Regras.DETALHADA) { // entraram com o acerto antigo
            int e = avisado.getOrDefault(i.chave(), 0);
            vistos.remove(i.chave());
            avisado.remove(i.chave());
            Regras.Item n = i.com(i.mesa, i.nome, i.hora.minusMinutes(muda));
            vistos.putIfAbsent(n.chave(), n);
            avisado.putIfAbsent(n.chave(), e);
        }
    }

    /** Leitura da Detalhada. */
    static void recebe(Context c, Regras.Tela t) {
        carrega(c);
        if (!t.itens.isEmpty()) {
            int[] d = Regras.acerto(t.itens, vistos.values(), agora(), adianto(c), pasta(c).getBoolean("sabe", false));
            if (d != null) acerta(c, d[0], d[1] == 1);
        }
        int adianto = adianto(c);
        List<Regras.Item> certos = new ArrayList<>();
        for (Regras.Item i : t.itens) { LocalDateTime h = i.hora.minusMinutes(adianto), a = agora(); certos.add(new Regras.Item(i.mesa, i.nome, h.isAfter(a) ? a.truncatedTo(ChronoUnit.MINUTES) : h, i.saiu)); }
        Regras.Tela lida = t;
        t = new Regras.Tela();
        t.mesa = lida.mesa;
        t.itens.addAll(certos);
        mesa = t.mesa;
        tela = t.itens;
        if (t.itens.isEmpty() || !Regras.salao(t.mesa)) return;
        LocalDateTime f = faltou.get(t.mesa);
        if (f != null) for (Regras.Item i : t.itens) if (Math.abs(min(i.hora, f)) <= 3) { faltou.remove(t.mesa); Rede.falta(t.mesa, f, LIDO); break; } // o pedido que faltava está aqui
        for (Regras.Item i : t.itens) if (!i.saiu) anota(c, i, false);
        guarda(c);
    }

    /** O que a pessoa precisa abrir para completar a lista; vazio se não falta nada. */
    static String falta(Context c) {
        carrega(c);
        LocalDateTime a = agora();
        List<String> l = new ArrayList<>();
        String semMesa = "";
        for (Map.Entry<String, LocalDateTime> e : faltou.entrySet()) if (min(e.getValue(), a) <= ESPERA_LER) {
            if (e.getKey().isEmpty()) semMesa = String.format("Um pedido das %02d:%02d não foi lido. Abra a Detalhada da mesa dele.", e.getValue().getHour(), e.getValue().getMinute());
            else l.add(e.getKey());
        }
        String s = l.isEmpty() ? "" : l.size() == 1 ? "Não li tudo da mesa " + l.get(0) + ". Abra a Detalhada dela." : "Não li tudo das mesas " + String.join(", ", l) + ". Abra a Detalhada delas.";
        return s + (s.isEmpty() || semMesa.isEmpty() ? "" : "\n") + semMesa;
    }

    /** Os pratos da mesa que está na tela. */
    static List<Regras.Item> daTela(Context c) { List<Regras.Item> r = new ArrayList<>(); for (Regras.Item i : tela) if (!Ajustes.fora(c, i.nome) && !tirado(i)) r.add(i); return r; }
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
    /** Todos os pratos lembrados, na ordem da lista. */
    static List<Regras.Item> pratos(Context c) { return pratos(c, Ajustes.pracas(c)); }
    /** O relatório de uma mesa, de qualquer praça. */
    static List<Regras.Item> daMesa(Context c, String m) { List<Regras.Item> r = new ArrayList<>(pratos(c, 0)); r.removeIf(i -> !i.mesa.equals(m)); return r; }
    /** Trocou de praça: o que já estava atrasado nela aparece na lista, mas não dispara todos os avisos de uma vez. */
    static void trocouPraca(Context c) {
        for (Aviso v : avisos(c)) if (v.estagio > avisado.getOrDefault(v.chave, 0)) avisado.put(v.chave, v.estagio);
        guarda(c);
    }
    private static List<Regras.Item> pratos(Context c, int pracas) {
        carrega(c);
        LocalDateTime a = agora();
        List<Regras.Item> r = new ArrayList<>();
        for (Regras.Item i : vistos.values()) if (!Ajustes.fora(c, i.nome) && avisado.getOrDefault(i.chave(), 0) != TIRADO && Regras.naPraca(i.mesa, pracas) && i.minutos(a) <= Regras.limite(i) + SOME) r.add(i);
        r.sort(Regras.urgencia(a));
        return Regras.arruma(r, ordem);
    }

    /* ---------- avisos ---------- */
    static final class Aviso {
        String chave, mesa, nome, tempo, texto; long passou; int estagio, cor;
    }
    private static int estagio(long passou) { return passou >= DE_NOVO ? 3 : passou >= 0 ? 2 : passou >= -Regras.ANTES ? 1 : 0; }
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
            v.chave = i.chave(); v.mesa = rotulo(c, i);
            v.cor = v.passou >= 0 ? Regras.VERMELHO : Regras.AMARELO;
            v.nome = i.nome;
            v.tempo = Regras.tempo(m);
            int p = Regras.praca(i.mesa);
            v.texto = (p > 0 ? "Praça " + p + ". " : "") + Regras.situacao(m, Regras.limite(i));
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
