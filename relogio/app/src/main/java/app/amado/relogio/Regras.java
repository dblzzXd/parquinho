package app.amado.relogio;

import java.text.Normalizer;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Transforma os textos soltos da tela em "item + hora do lançamento". Java puro, testado em testes/RegrasTeste.java.
 * Primeiro tenta o formato do iMenu (tela Parcial, botão Detalhada). Se não for, entende três outros: hora na mesma linha do item; hora embaixo do item; e hora no título, valendo para os itens seguintes.
 */
final class Regras {
    private Regras() {}
    /** Lançamento mais antigo que isso não é prato em espera: é outra hora qualquer da tela. */
    static final int MAXIMO = 8 * 60;

    static final class Pedaco {
        final String texto; final int x0, y0, x1, y1;
        Pedaco(String t, int x0, int y0, int x1, int y1) { texto = t; this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1; }
    }
    static final class Item {
        final String mesa, nome; final LocalDateTime hora; final boolean saiu;
        int base; // tempo de prato que valia quando o item apareceu: 40, 60 ou 90
        char fonte = DETALHADA; // de onde veio a hora
        /** A mesa em que o prato nasceu, se hoje ele está em outra; SEM_MESA se foi lido sem o número. Vazio: nunca mudou. */
        String de;
        int vez; // quantas vezes mudou de mesa: entre dois tablets, vale a maior
        Item(String m, String n, LocalDateTime h, boolean s) { mesa = m; nome = n; hora = h; saiu = s; de = m.isEmpty() ? SEM_MESA : ""; }
        String chave() { return mesa + "|" + simples(nome) + "|" + hora + (vez == 0 ? "" : "~" + de); }
        String origem() { return de.isEmpty() ? mesa : de; }
        /** O mesmo prato com outro nome, hora ou mesa. */
        Item com(String m, String n, LocalDateTime h) { Item i = new Item(m, n, h, saiu); i.base = base; i.fonte = fonte; i.de = de; i.vez = vez; return i; }
        Item naMesa(String m, int v) { Item i = com(m, nome, hora); i.de = origem(); i.vez = v; return i; }
        long minutos(LocalDateTime agora) { return Math.max(0, Duration.between(hora, agora).toMinutes()); }
        String relogio() { return String.format("%02d:%02d", hora.getHour(), hora.getMinute()); }
    }
    /** LANCADO: a hora em que este tablet enviou, a única certa. DETALHADA: a hora do servidor do iMenu, já acertada. REDE: veio de outro tablet. */
    static final String SEM_MESA = "x";
    static final char LANCADO = 'L', DETALHADA = 'D', REDE = 'R';
    /** O relógio do servidor pode estar adiantado: em 30/12/2026 estava uns 17 min na frente. */
    static final int ADIANTE = 60;
    /**
     * Quantos minutos o servidor está na frente do tablet. Compara um prato lançado aqui com a hora dele na Detalhada; só vale se ele aparece uma vez só de cada lado.
     * Sem isso, uma hora no futuro já mostra que ele está pelo menos tanto na frente. Devolve {minutos, 1 se foi por comparação}; null: nada a aprender. Depois de saber, só muda com duas comparações iguais.
     */
    static int[] acerto(List<Item> daTela, java.util.Collection<Item> vistos, LocalDateTime agora, int atual, boolean sabe) {
        List<Integer> l = new ArrayList<>();
        int futuro = 0;
        for (Item i : daTela) {
            futuro = Math.max(futuro, (int) Duration.between(agora, i.hora).toMinutes());
            if (i.mesa.isEmpty()) continue; // sem saber a mesa, compararia com um pedido "Mesa ?" de outra hora
            int aqui = 0, la = 0;
            Item x = null;
            for (Item y : daTela) if (mesmoPrato(y.nome, i.nome)) aqui++;
            for (Item y : vistos) if (y.mesa.equals(i.mesa) && mesmoPrato(y.nome, i.nome) && y.fonte != DETALHADA) { la++; x = y; }
            if (aqui != 1 || la != 1 || x.fonte == REDE && sabe) continue;
            int d = (int) Duration.between(x.hora, i.hora).toMinutes();
            if (Math.abs(d) <= 90) l.add(d);
        }
        if (l.isEmpty()) return futuro > atual + 1 ? new int[]{futuro, 0} : null;
        l.sort(null);
        int r = l.get(l.size() / 2), iguais = 0;
        for (int x : l) if (Math.abs(x - r) <= 1) iguais++;
        return sabe && (Math.abs(r - atual) <= 1 || iguais < 2) ? null : new int[]{r, 1};
    }
    static final class Tela { String mesa = ""; final List<Item> itens = new ArrayList<>(); }

    private static final int I = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern HORA = Pattern.compile("(?<![\\d:,./])(?:([01]?\\d|2[0-3]):([0-5]\\d)(?::[0-5]\\d)?|([01]\\d|2[0-3])h([0-5]\\d))(?![\\d:])", I);
    private static final Pattern DIA = Pattern.compile("(?<!\\d)([0-3]?\\d)/([01]?\\d)(?:/(\\d{4}|\\d{2}))?(?!\\d)");
    private static final Pattern PRECO = Pattern.compile("(?:R\\$\\s*)?\\d{1,3}(?:\\.\\d{3})*,\\d{2}(?!\\d)|R\\$\\s*\\d+", I);
    private static final Pattern QTD = Pattern.compile("^\\s*\\d{1,3}(?:[.,]\\d{1,3})?\\s*(?:x|un\\.?|und\\.?|unid\\.?)?(?=\\s|$|[-–])\\s*[-–]?\\s*", I);
    private static final Pattern MESA = Pattern.compile("\\bmesas?\\b[^\\d\\n]{0,4}(\\d{1,4})", I);
    // a hora destas linhas não é de lançamento
    private static final Pattern OUTRA_HORA = Pattern.compile("abert|abriu|previs|fechament|permanenc|atualizad|entrada:|reserva");
    private static final Pattern SAIU = Pattern.compile("(?<!nao )\\b(entregue|servid[oa]|finalizad[oa]|saiu|concluid[oa])\\b");
    private static final Pattern FORA = Pattern.compile("\\b(cancelad[oa]|estornad[oa]|devolvid[oa])\\b");
    private static final Pattern NAO_E_NOME = Pattern.compile("^(mesas?|comandas?|garcom|garconete|atendente|vendedor|operador|usuario|cliente|total|subtotal|valor|preco|qtde?|quant|quantidade|couvert|rolha|diferenca|adicional|adicionais|acrescimo|detalhes?|voltar|fechar|hora|horario|lancad[oa]|lancamento|lancar|pedidos?|produtos?|itens|item|descricao|obs|observac\\w+|data|status|situacao|taxa|servico|desconto|enviad[oa]|enviar|imprim\\w*|cancelar|confirmar|conta|pagar|pagamento|pessoas|n|no|cod|codigo|hoje|ontem|aberta|aberto|ocupada|livre|pendente|preparando|em preparo|pronto|pronta|cozinha|bar|copa|entregue|finalizad[oa]|transferir|buscar|menu|as|ha|min|un|und)\\b");

    static String simples(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase().replaceAll("\\s+", " ").trim(); }

    private static final class Linha {
        final List<Pedaco> p = new ArrayList<>(); int y0, y1; String nome; LocalDateTime hora; boolean forte; String texto = "";
        int horas;
    }

    static LocalDateTime hora(String s, LocalDateTime agora) { return hora(s, agora, 3); }
    /** adiante: quantos minutos no futuro ainda valem. */
    private static LocalDateTime hora(String s, LocalDateTime agora, int adiante) {
        Matcher m = HORA.matcher(s);
        while (m.find()) {
            int h = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(3)), min = Integer.parseInt(m.group(2) != null ? m.group(2) : m.group(4));
            LocalDateTime t = agora.toLocalDate().atTime(h, min);
            Matcher d = DIA.matcher(s);
            if (d.find()) try {
                int ano = d.group(3) == null ? agora.getYear() : Integer.parseInt(d.group(3)) % 100 + 2000;
                t = t.withDayOfMonth(1).withYear(ano).withMonth(Integer.parseInt(d.group(2))).withDayOfMonth(Integer.parseInt(d.group(1)));
            } catch (RuntimeException e) { /* não era data */ }
            else if (t.isAfter(agora.plusMinutes(adiante))) t = t.minusDays(1); // lançado antes da meia-noite
            else if (t.isBefore(agora.minusMinutes(24 * 60 - adiante))) t = t.plusDays(1); // o servidor já virou o dia
            long atras = Duration.between(t, agora).toMinutes();
            if (atras >= -adiante && atras <= MAXIMO) return t;
        }
        return null;
    }

    /** O nome do item, sem hora, preço e quantidade; null se o texto não parece item. */
    static String nome(String s, boolean mesaVale) {
        String t = HORA.matcher(DIA.matcher(PRECO.matcher(s).replaceAll(" ")).replaceAll(" ")).replaceAll(" ");
        t = QTD.matcher(t.trim()).replaceFirst("").replaceAll("^[\\s\\-–•.:|()]+|[\\s\\-–•:|(]+$", "").replaceAll("\\s+", " ");
        String c = simples(t);
        if (c.replaceAll("[^a-z]", "").length() < 3) return null;
        if (mesaVale && MESA.matcher(t).lookingAt()) return t;
        return NAO_E_NOME.matcher(c).find() ? null : t.length() > 48 ? t.substring(0, 47).trim() + "…" : t;
    }

    private static List<Linha> linhas(List<Pedaco> tudo, LocalDateTime agora, boolean mesaVale) {
        List<Pedaco> l = new ArrayList<>();
        for (Pedaco p : tudo) { // um bloco com várias linhas de texto vira uma faixa para cada linha
            String[] s = p.texto.split("\\n+");
            int h = Math.max(1, (p.y1 - p.y0) / s.length);
            for (int i = 0; i < s.length; i++) if (!s[i].trim().isEmpty()) l.add(new Pedaco(s[i].trim(), p.x0, p.y0 + h * i, p.x1, p.y0 + h * (i + 1)));
        }
        l.sort(Comparator.comparingInt((Pedaco p) -> p.y0 + p.y1).thenComparingInt(p -> p.x0));
        List<Linha> r = new ArrayList<>();
        for (Pedaco p : l) {
            Linha u = r.isEmpty() ? null : r.get(r.size() - 1);
            int junto = u == null ? 0 : Math.min(u.y1, p.y1) - Math.max(u.y0, p.y0);
            if (u == null || junto * 2 <= Math.min(u.y1 - u.y0, p.y1 - p.y0)) { u = new Linha(); u.y0 = p.y0; u.y1 = p.y1; r.add(u); }
            u.p.add(p);
        }
        for (Linha u : r) {
            u.p.sort(Comparator.comparingInt(p -> p.x0));
            StringBuilder b = new StringBuilder();
            for (Pedaco p : u.p) { b.append(b.length() > 0 ? " | " : "").append(p.texto); if (HORA.matcher(p.texto).find()) u.horas++; }
            u.texto = b.toString();
            String c = simples(u.texto);
            if (!OUTRA_HORA.matcher(c).find()) u.hora = hora(u.texto, agora);
            String primeiro = null; // título como "Pedido 31 | 18:31 | João" não é item
            for (Pedaco p : u.p) if (primeiro == null && simples(p.texto).replaceAll("[^a-z]", "").length() > 1) primeiro = p.texto;
            if (primeiro != null && nome(primeiro, mesaVale) != null) u.nome = nome(primeiro, mesaVale);
            for (Pedaco p : u.p) { Matcher q = QTD.matcher(p.texto); if (PRECO.matcher(p.texto).find() || q.find() && q.end() > 0) u.forte = true; }
        }
        return r;
    }

    static Tela entende(List<Pedaco> tudo, LocalDateTime agora) {
        Tela t = new Tela();
        TreeSet<String> mesas = new TreeSet<>();
        for (Pedaco p : tudo) { Matcher m = MESA.matcher(p.texto); while (m.find()) mesas.add(m.group(1)); }
        if (imenu(t, tudo, agora)) return t;
        boolean mapa = mesas.size() > 1; // tela com várias mesas: cada mesa conta como um item
        if (mesas.size() == 1) t.mesa = mesas.first();
        List<Linha> l = linhas(tudo, agora, mapa);
        Map<String, Item> r = new LinkedHashMap<>();

        boolean temForte = false;
        int soltas = 0, primeira = -1;
        for (int i = 0; i < l.size(); i++) {
            Linha u = l.get(i);
            if (u.nome != null && u.forte) temForte = true;
            if (u.hora != null && u.nome == null) { soltas++; if (primeira < 0) primeira = i; }
        }
        for (int i = 0; i < l.size(); i++) {
            Linha u = l.get(i);
            if (u.hora == null) continue;
            if (u.horas > 1 && (u.nome == null || mapa)) { grade(t, r, l, i, agora, mapa); continue; }
            if (u.nome == null) continue;
            String s = u.texto; // a situação às vezes vem na linha de baixo
            if (i + 1 < l.size() && l.get(i + 1).nome == null && l.get(i + 1).hora == null) s += " " + l.get(i + 1).texto;
            poe(t, r, u.nome, u.hora, s);
        }
        if (soltas > 0) {
            boolean acima = false;
            for (int i = 0; i < primeira; i++) { Linha u = l.get(i); if (u.hora == null && u.nome != null && (u.forte || !temForte)) acima = true; }
            int de = 0;
            for (int i = 0; i < l.size(); i++) {
                Linha u = l.get(i);
                if (u.hora == null) continue;
                if (u.nome != null || u.horas > 1) { de = i + 1; continue; }
                if (acima) { // hora embaixo do item
                    if (temForte) {
                        for (int k = de; k < i; k++) if (l.get(k).nome != null && l.get(k).forte) poe(t, r, l.get(k).nome, u.hora, trecho(l, k, i, true));
                    } else { // sobe até o começo do bloco colado nesta hora
                        int k = i - 1, topo = -1;
                        for (int base = u.y0; k >= de && base - l.get(k).y1 <= (l.get(k).y1 - l.get(k).y0) * 1.2; base = l.get(k).y0, k--) if (l.get(k).nome != null) topo = k;
                        if (topo >= 0) poe(t, r, l.get(topo).nome, u.hora, trecho(l, topo, i, false));
                    }
                } else { // hora no título: vale para os itens seguintes
                    for (int k = i + 1; k < l.size() && l.get(k).hora == null; k++)
                        if (l.get(k).nome != null && (l.get(k).forte || !temForte)) {
                            String s = l.get(k).texto;
                            if (k + 1 < l.size() && l.get(k + 1).nome == null && l.get(k + 1).hora == null) s += " " + l.get(k + 1).texto;
                            poe(t, r, l.get(k).nome, u.hora, s);
                        }
                }
                de = i + 1;
            }
        }
        t.itens.addAll(r.values());
        t.itens.sort(Comparator.comparing((Item i) -> i.hora));
        return t;
    }

    /**
     * iMenu: à esquerda o garçom e, embaixo dele, a hora; ao lado "1,000", o nome e o preço, no meio da altura dos dois.
     * Junta cada quantidade com o nome à direita e com a hora mais próxima na altura.
     */
    private static boolean imenu(Tela t, List<Pedaco> tudo, LocalDateTime agora) {
        List<Pedaco> l = new ArrayList<>();
        for (Pedaco p : tudo) {
            String[] s = p.texto.split("\\n+");
            int h = Math.max(1, (p.y1 - p.y0) / s.length);
            for (int i = 0; i < s.length; i++) l.add(new Pedaco(s[i].trim(), p.x0, p.y0 + h * i, p.x1, p.y0 + h * (i + 1)));
        }
        Map<String, Item> r = new LinkedHashMap<>();
        for (Pedaco q : l) {
            if (!q.texto.matches("\\d{1,3}[.,]\\d{3}")) continue;
            Pedaco nome = null, hora = null;
            for (Pedaco p : l) {
                int longe = Math.abs(p.y0 + p.y1 - q.y0 - q.y1) / 2, alto = Math.max(p.y1 - p.y0, q.y1 - q.y0);
                if (p == q || longe > alto) continue;
                if (p.x0 >= q.x0 && nome(p.texto, false) != null && longe * 2 <= alto && (nome == null || p.x0 < nome.x0)) nome = p;
                if (p.x0 < q.x0 && HORA.matcher(p.texto).find() && (hora == null || longe < Math.abs(hora.y0 + hora.y1 - q.y0 - q.y1) / 2)) hora = p;
            }
            LocalDateTime h = hora == null ? null : hora(hora.texto, agora, ADIANTE);
            if (nome != null && h != null) poe(t, r, legivel(nome(nome.texto, false)), h, nome.texto);
        }
        t.itens.addAll(r.values());
        t.itens.sort(Comparator.comparing((Item i) -> i.hora));
        return !r.isEmpty();
    }

    private static final Pattern PESSOAS = Pattern.compile("^p\\s*/\\s*(\\d)\\s+(.+)$", I);
    /** "P/3 PICANHA ARGENTINA" vira "Picanha argentina p/3". */
    static String legivel(String s) {
        Matcher m = PESSOAS.matcher(s);
        String fim = "";
        if (m.matches()) { s = m.group(2); fim = " p/" + m.group(1); }
        s = s.replaceAll(",(?=\\p{L})", ", "); // "CAMARAO,LULA,POLVO" não quebra no meio da palavra
        return (s.equals(s.toUpperCase()) ? s.charAt(0) + s.substring(1).toLowerCase() : s) + fim;
    }

    private static final String[] ACENTOS = ("camarao=camarão camaraozada=camarãozada camaroes=camarões file=filé files=filés salmao=salmão tilapia=tilápia feijao=feijão pirao=pirão pure=purê bobo=bobó oleo=óleo pao=pão limao=limão "
            + "maracuja=maracujá manjericao=manjericão brocolis=brócolis requeijao=requeijão acafrao=açafrão melao=melão sertao=sertão agua=água guarnicao=guarnição porcao=porção macarrao=macarrão baiao=baião dende=dendê cafe=café pate=patê tropeiro=tropeiro").split(" ");
    /** Para a tela: "p/3" e "c/camarão" não quebram no meio da linha. */
    static String naTela(String nome) { return bonito(nome).replaceAll("(?<=\\b\\p{L}/)(?=\\S)", "\u2060"); }

    /** O nome como se escreve. O iMenu não usa acentos. Só para mostrar: o que fica guardado e vai para os outros tablets é o nome original. */
    static String bonito(String nome) {
        StringBuilder b = new StringBuilder();
        Matcher m = Pattern.compile("\\p{L}+|[^\\p{L}]+").matcher(nome);
        while (m.find()) {
            String p = m.group(), s = p.toLowerCase();
            for (String a : ACENTOS) { int i = a.indexOf('='); if (i == s.length() && a.startsWith(s)) { p = Character.isUpperCase(p.charAt(0)) ? a.substring(i + 1, i + 2).toUpperCase() + a.substring(i + 2) : a.substring(i + 1); break; } }
            b.append(p);
        }
        return b.toString().replaceAll("(?<=\\p{L} )a (?=(grega|parmegiana|milanesa|oswaldo|moda|bolonhesa|provencal|baiana|mineira|francesa|italiana|portuguesa|dore)\\b)", "à ").replaceAll("(?<=à )oswaldo( aranha)?", "Oswaldo Aranha");
    }

    private static final Pattern FIM = Pattern.compile("^(.*?)( p/\\d)?$");
    /** A tela Itens corta o nome em 25 letras ("P/3 CAMARAO,LULA,POLVO,LA") e a Detalhada mostra inteiro: é o mesmo prato se um começa com o outro. */
    static boolean mesmoPrato(String a, String b) {
        Matcher x = FIM.matcher(simples(a)), y = FIM.matcher(simples(b));
        if (!x.matches() || !y.matches()) return false;
        if (!String.valueOf(x.group(2)).equals(String.valueOf(y.group(2)))) return false;
        String p = x.group(1).replaceAll("[ …]", ""), q = y.group(1).replaceAll("[ …]", "");
        return p.equals(q) || Math.min(p.length(), q.length()) >= 16 && (p.startsWith(q) || q.startsWith(p));
    }

    /* ---------- que tela do iMenu é esta ---------- */
    enum Qual { SENHA, NUMERO, PRODUTOS, ITENS, ENVIADO, FALHOU, ABERTAS, OUTRA }
    /**
     * O título da tela ajuda, mas não é obrigatório: se ele vier diferente ou escondido, vale o jeito da tela (teclado, botão Enviar, linhas "1,000").
     * Na dúvida, teclado é senha: nada dele é usado nem guardado.
     */
    static Qual qual(List<Pedaco> l) {
        java.util.Set<String> t = new java.util.HashSet<>();
        int teclas = 0;
        boolean enviar = false, mesa = false, mesas = false, numero = false, envio = false, itens = false, sucesso = false, erro = false, quantidade = false;
        for (Pedaco p : l) {
            String c = simples(p.texto);
            if (c.contains("senha") || c.matches("[*•●]{2,}")) return Qual.SENHA;
            if (!t.add(c)) continue;
            if (c.matches("\\d")) teclas++;
            enviar |= c.startsWith("enviar") && c.length() < 20;
            mesa |= c.matches("mesa( \\d{1,4})?");
            mesas |= c.startsWith("mesas abertas");
            numero |= c.contains("numero da mesa");
            envio |= c.startsWith("envio de pedido");
            itens |= c.startsWith("itens");
            quantidade |= c.startsWith("quantidade") || c.matches("\\d{1,3}[.,]\\d"); // também tem teclado: "1" e "1.0"
            sucesso |= c.contains("sucesso") && c.length() < 60;
            erro |= c.length() < 120 && deuErro(c);
        }
        if (envio) return erro ? Qual.FALHOU : sucesso ? Qual.ENVIADO : Qual.OUTRA; // sem uma coisa nem outra, ainda não respondeu
        if (numero || teclas >= 9 && mesa) return Qual.NUMERO;
        if (teclas >= 9) return quantidade ? Qual.OUTRA : Qual.SENHA;
        if (enviar && (itens || quantidades(l) > 0)) return Qual.ITENS;
        if (mesas) return Qual.ABERTAS;
        if (quantidades(l) > 0) { // linhas "1,000" sem hora, e sem nada da conta da mesa: é o pedido sendo montado, mesmo que o botão Enviar seja só um desenho
            boolean conta = false;
            for (String c : t) conta |= c.matches("(sub)?total.*|detalhada|agrupada|emitir.*|parcial.*|desconto.*|tx .*|taxa.*") || HORA.matcher(c).find();
            if (!conta) return Qual.ITENS;
        }
        if (t.size() <= 3 && (erro || sucesso)) return erro ? Qual.FALHOU : Qual.ENVIADO; // um recado pequeno, só com "Sucesso" e OK
        if (t.contains("produtos")) return Qual.PRODUTOS;
        return Qual.OUTRA;
    }

    /** A tela inicial do iMenu: Pedido, Conta e Mapa de mesas. */
    static boolean comeco(List<Pedaco> l) { int n = 0; for (Pedaco p : l) { String c = simples(p.texto); if (c.equals("pedido") || c.equals("conta") || c.equals("mapa de mesas")) n++; } return n >= 2; }

    private static final Pattern ERRO = Pattern.compile("\\b(erro|falh\\w*|nao|sem sucesso|sem conexao|recusad\\w*|negad\\w*|expirou|timeout)\\b");
    /** O recado do envio diz que o pedido não foi. */
    static boolean deuErro(String s) { String c = simples(s); return !c.equals("nao") && ERRO.matcher(c).find(); } // "NÃO" sozinho é um botão

    /** Este prato, visto sem saber a mesa, já está anotado numa mesa com número. */
    static boolean emOutraMesa(java.util.Collection<Item> l, Item i) {
        for (Item x : l) if (!x.mesa.isEmpty() && mesmoPrato(x.nome, i.nome) && Math.abs(Duration.between(x.hora, i.hora).toMinutes()) <= 3) return true;
        return false;
    }

    /** O prato que nasceu nesta mesa, onde quer que esteja hoje; o de hora mais perto. null se não há. */
    static Item nascido(java.util.Collection<Item> l, String origem, String nome, LocalDateTime hora) {
        Item r = null;
        long perto = 4;
        for (Item x : l) if (x.origem().equals(origem) && mesmoPrato(x.nome, nome)) { long d = Math.abs(Duration.between(x.hora, hora).toMinutes()); if (d < perto) { perto = d; r = x; } }
        return r;
    }

    /**
     * A ordem que a pessoa deu arrastando. Cada linha: a mesa, a chave do prato que ficou logo abaixo e a mesa dele (vazios: foi para o fim).
     * A mesa vai inteira. Se o prato de baixo já saiu, vale a mesa dele; se ela também saiu, volta à ordem normal.
     */
    static List<Item> arruma(List<Item> l, List<String[]> ordem) {
        List<Item> r = new ArrayList<>(l);
        for (String[] o : ordem) {
            List<Item> bloco = new ArrayList<>(), resto = new ArrayList<>();
            for (Item i : r) (i.mesa.equals(o[0]) ? bloco : resto).add(i);
            int onde = o[2].isEmpty() ? resto.size() : -1;
            for (int k = 0; k < resto.size() && onde < 0; k++) if (resto.get(k).chave().equals(o[1])) onde = k;
            for (int k = 0; k < resto.size() && onde < 0; k++) if (resto.get(k).mesa.equals(o[2])) onde = k;
            if (bloco.isEmpty() || onde < 0) continue;
            resto.addAll(onde, bloco);
            r = resto;
        }
        return r;
    }

    /** Um prato lançado sem a mesa ("Mesa ?") que é este mesmo, visto agora numa mesa com número; null se não há. */
    static Item semMesa(java.util.Collection<Item> l, Item i) {
        if (i.mesa.isEmpty()) return null;
        for (Item x : l) if (x.mesa.isEmpty() && mesmoPrato(x.nome, i.nome) && Math.abs(Duration.between(x.hora, i.hora).toMinutes()) <= 3) return x;
        return null;
    }

    /** Os números de mesa que aparecem sozinhos na tela. */
    static List<String> mesas(List<Pedaco> l) { List<String> r = new ArrayList<>(); for (Pedaco p : l) { String m = mesaSozinha(p.texto); if (m != null && !r.contains(m)) r.add(m); } return r; }

    /** A tela Itens, antes de Enviar: "1,000 AGUA S/GAS", num texto só ou em dois. */
    static List<String> itensDoPedido(List<Pedaco> l, LocalDateTime agora) {
        List<String> r = new ArrayList<>();
        for (Linha u : linhas(l, agora, false)) if (u.nome != null && u.forte) r.add(legivel(u.nome));
        return r;
    }

    /**
     * A mesa pela ordem dos toques: PEDIDO, os números e AVANÇAR. Não depende de ler a tela a tempo.
     * Só junta entre PEDIDO e AVANÇAR, então a senha, que vem depois, fica de fora; com 4 números ou qualquer outro toque, esquece tudo.
     */
    static final class Teclas {
        private String n; // null: não está juntando
        void para() { n = null; }
        boolean juntando() { return n != null; }
        /** Devolve a mesa quando a pessoa toca em AVANÇAR; nos outros toques, null. */
        String toque(String texto) {
            String s = simples(texto);
            if (s.equals("pedido")) { n = ""; return null; }
            if (n == null) return null;
            if (s.matches("\\d")) { n = n.length() == 3 ? null : n + s; return null; }
            if (s.equals("<<<")) { if (!n.isEmpty()) n = n.substring(0, n.length() - 1); return null; }
            String r = s.equals("avancar") && n.matches("[1-9]\\d*") ? n : null; // a 23 existe no iMenu e não está no mapa das praças
            n = null;
            return r;
        }
    }

    /** Quantas linhas "1,000" aparecem na tela Itens, contando o que não é prato nem bebida. */
    static int quantidades(List<Pedaco> l) { int n = 0; for (Pedaco p : l) if (QUANTAS.matcher(p.texto).find()) n++; return n; }
    private static final Pattern QUANTAS = Pattern.compile("^\\s*\\d+,\\d{3}\\b");

    static boolean temPreco(String s) { return PRECO.matcher(s).find(); }

    /* ---------- salão ---------- */
    /** As mesas do salão, na lista que o dono do app mandou em 01/01/2027. São 33: a 23 existe, mas ainda não se sabe a praça dela. */
    private static final List<String> SALAO = List.of("2", "4", "6", "7", "8", "10", "12", "14", "15", "16", "17", "18", "19", "20", "21", "22", "23", "24", "26", "28", "29", "30", "31", "32", "33", "36", "37", "39", "40", "42", "43", "44", "47");
    static final int MESAS = SALAO.size();
    /** Só estas ocupam lugar na conta das vagas. Um número de fora da lista, aberto no iMenu, não tira mesa de ninguém. */
    static boolean contaVaga(String mesa) { return SALAO.contains(mesa); }
    private static final String[] PRACAS = {" 14 12 10 6 7 8 4 2 ", " 26 17 20 18 15 16 19 ", " 36 33 32 31 28 27 29 30 22 24 21 ", " 37 47 40 43 42 44 39 "};
    /** De 1 a 4; 0 se a mesa não está no mapa. */
    static int praca(String mesa) { for (int i = 0; i < 4; i++) if (PRACAS[i].contains(" " + mesa + " ")) return i + 1; return 0; }
    /** Todas as mesas que a pessoa pode escolher: a lista do salão e as do mapa das praças. */
    static List<String> todas() {
        List<String> l = new ArrayList<>(SALAO);
        for (String p : PRACAS) for (String m : p.trim().split(" ")) if (!l.contains(m)) l.add(m);
        l.sort(java.util.Comparator.comparingInt(Integer::parseInt));
        return l;
    }
    private static final Map<String, Integer> FALADOS = new java.util.HashMap<>();
    static {
        String[] u = "zero um dois tres quatro cinco seis sete oito nove dez onze doze treze quatorze quinze dezesseis dezessete dezoito dezenove".split(" "), d = "vinte trinta quarenta cinquenta sessenta setenta oitenta noventa".split(" ");
        for (int i = 0; i < u.length; i++) FALADOS.put(u[i], i);
        for (int i = 0; i < d.length; i++) FALADOS.put(d[i], 20 + 10 * i);
        FALADOS.put("catorze", 14); FALADOS.put("meia", 6); FALADOS.put("duas", 2);
    }
    /** A mesa que a pessoa falou, em número ou por extenso. Recebe o que o reconhecimento entendeu, do mais provável ao menos; vale a primeira mesa que existe. */
    static String mesaFalada(List<String> frases) {
        for (String f : frases) {
            List<String> p = new ArrayList<>(java.util.Arrays.asList(java.text.Normalizer.normalize(f.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").split("[^a-z0-9]+")));
            int mesa = Math.max(p.lastIndexOf("mesa"), p.lastIndexOf("mesas"));
            for (int de : new int[]{mesa + 1, 0}) for (int i = de; i < p.size(); i++) {
                int n = falado(p.get(i));
                if (n < 0) continue;
                int j = i + 1;
                if (n >= 20 && n % 10 == 0 && j < p.size()) { // trinta e seis
                    if (p.get(j).equals("e")) j++;
                    int x = j < p.size() ? falado(p.get(j)) : -1;
                    if (x > 0 && x < 10 && !p.get(i).matches("[0-9]+")) n += x;
                } else if (n > 0 && n < 10 && j < p.size()) { // três seis
                    int x = falado(p.get(j));
                    if (x >= 0 && x < 10) n = n * 10 + x;
                }
                if (todas().contains("" + n)) return "" + n;
                break;
            }
        }
        return "";
    }
    private static int falado(String s) { return s.matches("[0-9]{1,3}") ? Integer.parseInt(s) : FALADOS.getOrDefault(s, -1); }
    /** No relatório de uma mesa: quando foi lançado e quanto falta. */
    static String relatorio(Item i, long m) {
        int lim = limite(i);
        return "Lançado às " + i.relogio() + ". " + (m < lim ? (lim - m == 1 ? "Falta 1 min" : "Faltam " + tempo(lim - m)) : m == lim ? "Chegou no limite agora" : "Passou " + tempo(m - lim) + " do limite") + ".";
    }
    /** "1" não é mesa, mas há várias que começam com 1: faltou ler o resto. Devolve o começo do número, ou vazio se o número está inteiro. */
    static String pista(String m) {
        if (m.length() != 1 || todas().contains(m)) return "";
        for (String x : todas()) if (x.startsWith(m)) return m;
        return "";
    }
    /** De que mesa deve ser: a única que começa assim e ainda não pediu prato. Vazio se sobra mais de uma, ou nenhuma. */
    static String deduz(String pista, java.util.Collection<String> jaPediram) { return deduz(pista, jaPediram, 0); }
    /** pracas: as deste tablet. Se sobra mais de uma mesa no salão, mas só uma nas praças dele, é essa. */
    static String deduz(String pista, java.util.Collection<String> jaPediram, int pracas) {
        if (pista.isEmpty()) return "";
        List<String> l = new ArrayList<>();
        for (String x : todas()) if (x.startsWith(pista) && !jaPediram.contains(x)) l.add(x);
        if (l.size() > 1 && pracas != 0) l.removeIf(x -> praca(x) == 0 || !naPraca(x, pracas));
        return l.size() == 1 ? l.get(0) : "";
    }
    /** Quais praças um tablet mostra: um bit para cada; 0 são todas. Mesa que não está no mapa e "Mesa ?" aparecem sempre, para ninguém perder prato. */
    static boolean naPraca(String mesa, int quais) { int p = praca(mesa); return quais == 0 || p == 0 || (quais >> (p - 1) & 1) == 1; }
    /** A pessoa tocou na praça p (0: todas). Com as quatro marcadas, volta a ser todas. */
    static int trocaPraca(int quais, int p) { int r = p == 0 ? 0 : quais ^ 1 << (p - 1); return r == 15 ? 0 : r; }
    static String pracas(int quais) {
        List<String> l = new ArrayList<>();
        for (int p = 1; p <= 4; p++) if ((quais >> (p - 1) & 1) == 1) l.add("" + p);
        return l.isEmpty() ? "" : l.size() == 1 ? "praça " + l.get(0) : "praças " + String.join(", ", l.subList(0, l.size() - 1)) + " e " + l.get(l.size() - 1);
    }
    /** Viagem e iFood usam de 101 a 299; 100 em diante não é mesa do salão. */
    static boolean salao(String mesa) { return mesa.isEmpty() || mesa.length() < 3; }
    static int base(int vagas) { return vagas >= 7 ? 40 : vagas >= 3 ? 60 : 90; }
    /** Lasanhas e tilápia crocante demoram mais. */
    static boolean lento(String nome) { String s = simples(nome); return s.contains("lasanha") || s.contains("tilapia croc"); }
    static int limite(Item i) { return (i.base == 0 ? 60 : i.base) + (lento(i.nome) ? 30 : 0); }

    private static final Pattern SO_MESA = Pattern.compile("^\\s*mesa\\s*(\\d{1,4})\\s*(?:\\(.*\\))?\\s*$", I | Pattern.DOTALL);
    /** O número da mesa num texto que é só isso, como "MESA 7" ou "MESA 100 ( )"; null se não for. O que vem entre parênteses é ignorado. */
    static String mesaSozinha(String s) { Matcher m = SO_MESA.matcher(s); return m.matches() ? m.group(1) : null; }

    /** Vários quadros lado a lado: o nome é o texto mais perto, acima da hora e na mesma coluna. */
    private static void grade(Tela t, Map<String, Item> r, List<Linha> l, int i, LocalDateTime agora, boolean mapa) {
        for (Pedaco h : l.get(i).p) {
            LocalDateTime q = hora(h.texto, agora);
            if (q == null) continue;
            String n = nome(h.texto, mapa);
            for (int k = i; n == null && k >= 0 && k >= i - 4; k--) for (Pedaco p : l.get(k).p)
                if (n == null && p != h && Math.min(p.x1, h.x1) - Math.max(p.x0, h.x0) > 0) n = nome(p.texto, mapa);
            if (n != null) poe(t, r, n, q, h.texto);
        }
    }

    /** Textos do item k até a linha fim, parando no item seguinte. */
    private static String trecho(List<Linha> l, int k, int fim, boolean soForte) {
        StringBuilder b = new StringBuilder(l.get(k).texto);
        for (int j = k + 1; j <= fim; j++) { if (soForte && l.get(j).nome != null && l.get(j).forte) break; b.append(' ').append(l.get(j).texto); }
        return b.toString();
    }

    private static void poe(Tela t, Map<String, Item> r, String nome, LocalDateTime h, String contexto) {
        String c = simples(contexto);
        if (FORA.matcher(c).find()) return;
        Item i = new Item(t.mesa, nome, h, SAIU.matcher(c).find());
        r.putIfAbsent(i.chave(), i);
    }

    /* ---------- bebida ou prato ---------- */
    private static final Pattern COMIDA = Pattern.compile("\\b(camar\\w*|peix\\w*|file|filet|frango|carne|picanha|arroz|risoto|moqueca|salada|molho|sorvete|pudim|mousse|petit|cheesecake|torta|bolo|bolinho|cald\\w+|pastel|pasteis|isca\\w*|espeto|casquinha|siri|polvo|lula|lagost\\w*|salmao|tilapia|bacalhau|macaxeira|batata\\w*|frita\\w*|escondidinho|strogonoff|espaguete|fettuc\\w*|fetuc\\w*|lasanha|mariscada|chapa|chapinha|carpaccio|prato|kids|pure|pirao|farofa|legumes|queijo\\w*|sobremesa|parmegiana)\\b");
    private static final Pattern BEBIDA = Pattern.compile("\\b(cer|cerv|cerveja\\w*|chopp?s?|chope|long neck|longneck|ln|lt|lata|garrafa|gfa?|taca|dose|balde|jarra|copo|agua\\w*|gas|refri\\w*|refrigerante|coca|cola|guarana|fanta|sprite|soda|schweppes|tonica|tonic|suco\\w*|limonada|h2oh?|aquarius|energetico|red bull|redbull|monster|cafe\\w*|cappuccino|expresso|espresso|cha|vinho\\w*|espumante|prosecco|champagne|frisante|brut|cabernet|merlot|malbec|chardonnay|sauvignon|pinot|tannat|carmenere|syrah|shiraz|tempranillo|moscatel|moscato|whisk\\w*|uisque|vodk?ka|vodca|gin|ginger|tanqueray|gordon\\w*|highball|aperol|spritz|campari|martini|conhaque|cachaca|caninha|caracuipe|licor|cointreau|tequila|rum|caipi\\w*|coquetel|drinks?|batida|mojito|margarita|colada|negroni|mule|sangria|red exhibition|old parr|chivas|walker|jw|buchanan\\w*|red label|black label|heineken|stella|corona|spaten|brahma|skol|antarctica|original|bohemia|budweiser|bud|amstel|eisenbahn|devassa|itaipava|petra|smirnoff|absolut)\\b|\\d\\s*(ml|lts?|litros?)\\b");
    /** Pelo nome. Comida ganha: "filé ao molho de vinho" é prato. O que errar, a pessoa corrige com um toque no painel. */
    static boolean bebida(String nome) {
        String s = simples(nome).replace('/', ' ');
        return !COMIDA.matcher(s).find() && BEBIDA.matcher(s).find();
    }

    private static final Pattern PRINCIPAL = Pattern.compile("\\bp ?/ ?\\d\\b|lasanha|tilapia croc|mariscada|risoto|moqueca|peixada|strogonoff|estrogonofe|parmegiana|fett?uc|espaguete|chiclete|camaraozada|thermidor|trufado|oswaldo|arroz de (frutos|polvo|camarao)|prato kids|\\bkids\\b");
    /** Prato principal: no iMenu quase todos trazem "P/1", "P/2" ou "P/3". Bebida, entrada, salada, guarnição e sobremesa ficam de fora. */
    static boolean prato(String nome) { return PRINCIPAL.matcher(simples(nome)).find(); }

    /* ---------- como o resultado é dito ---------- */
    static final int VERDE = 0, AMARELO = 1, VERMELHO = 2;
    static final int ANTES = 10; // minutos antes do limite em que o prato fica amarelo
    static int cor(long min, int limite) { return min >= limite ? VERMELHO : min >= limite - ANTES ? AMARELO : VERDE; }
    /** A ordem da lista: vermelhos em cima, depois os amarelos, os brancos embaixo; em cada cor, o mais apertado primeiro. */
    static Comparator<Item> urgencia(LocalDateTime a) {
        return Comparator.comparingInt((Item i) -> { int q = cor(i.minutos(a), limite(i)); return q == VERMELHO ? 0 : q == AMARELO ? 1 : 2; })
                .thenComparingLong(i -> limite(i) - i.minutos(a)).thenComparing(i -> i.hora);
    }
    static String tempo(long m) { return m < 60 ? m + " min" : m / 60 + "h" + String.format("%02d", m % 60); }
    static String limite(int m) { return m == 60 ? "1 hora" : tempo(m); }
    /** O que dizer do prato, em poucas palavras. */
    static String situacao(long m, int lim) { return m >= lim ? "Confere se já saiu" : m >= lim - ANTES ? (lim - m == 1 ? "Falta 1 min" : "Faltam " + (lim - m) + " min") : "No tempo"; }
}
