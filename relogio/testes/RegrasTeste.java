package app.amado.relogio;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class RegrasTeste {
    static final LocalDateTime AGORA = LocalDateTime.of(2026, 12, 28, 19, 39);
    static int ruins = 0;
    static Regras.Pedaco p(String t, int x, int y) { int n = 0; for (String s : t.split("\n")) n = Math.max(n, s.length()); return new Regras.Pedaco(t, x, y, x + n * 14, y + 30 * t.split("\n").length); }
    /** Cada linha é uma fileira; | separa as colunas. */
    static List<Regras.Pedaco> tela(String... l) {
        List<Regras.Pedaco> r = new ArrayList<>();
        for (int i = 0; i < l.length; i++) { String[] c = l[i].split("\\|"); for (int k = 0; k < c.length; k++) if (!c[k].trim().isEmpty()) r.add(p(c[k].trim(), 20 + k * 300, 100 + i * 50)); }
        return r;
    }
    static void ok(String n, LocalDateTime a, List<Regras.Pedaco> l, String quer) {
        Regras.Tela t = Regras.entende(l, a);
        StringBuilder b = new StringBuilder(t.mesa);
        for (Regras.Item i : t.itens) b.append("; ").append(i.nome).append(' ').append(i.relogio()).append(i.saiu ? " saiu" : "");
        boolean v = b.toString().equals(quer);
        if (!v) ruins++;
        System.out.println((v ? "OK  " : "XX  ") + n + (v ? "" : "\n   quer " + quer + "\n   veio " + b));
    }
    static void ok(String n, List<Regras.Pedaco> l, String quer) { ok(n, AGORA, l, quer); }

    static void sim(String n, boolean v) { if (!v) ruins++; System.out.println((v ? "OK  " : "XX  ") + n); }

    private static String inteiroP() { return Regras.legivel("P/3 CAMARAO,LULA,POLVO,LAGOSTIN,PEIXE NA CHAPA"); }
    private static boolean igual(int[] a, int x, int y) { return a != null && a[0] == x && a[1] == y; }
    private static String toques(String... l) { Regras.Teclas k = new Regras.Teclas(); String r = ""; for (String s : l) { String m = k.toque(s); if (m != null) r += m; } return r; }

    private static String ordem(List<Regras.Item> l) { StringBuilder s = new StringBuilder(); for (Regras.Item i : l) s.append(i.mesa); return s.toString(); }
    public static void main(String[] a) {
        // medidas da tela real do iMenu (1080 de largura)
        List<Regras.Pedaco> im = new ArrayList<>();
        im.add(new Regras.Pedaco("Parcial", 494, 12, 586, 48)); im.add(new Regras.Pedaco("Subtotal", 8, 50, 98, 82)); im.add(new Regras.Pedaco("R$ 178,00", 970, 50, 1072, 82)); im.add(new Regras.Pedaco("1", 14, 180, 460, 254)); im.add(new Regras.Pedaco("Total Recebido", 8, 256, 168, 288));
        String[][] it = {{"FULANO", "19:09:56", "1,000", "CER ORIGINAL 600ML", "R$ 20,00"}, {"FULANO", "19:09:56", "1,000", "CARNE DE SOL C/MACAXEIRA ENT", "R$ 64,00"}, {"BELTRANA", "18:13:32", "2,000", "TACA DE VINHO SECO", "R$ 68,00"}, {"BELTRANA", "19:28:31", "1,000", "CASQUINHA DE SIRI NA MANTEIGA", "R$ 26,00"}};
        List<Regras.Pedaco> im2 = new ArrayList<>(im);
        for (int i = 0; i < 4; i++) {
            int y = 296 + i * 78; String[] c = it[i];
            im.add(new Regras.Pedaco(c[0], 8, y, 120, y + 37)); im.add(new Regras.Pedaco(c[1], 8, y + 37, 120, y + 74)); im2.add(new Regras.Pedaco(c[0] + "\n" + c[1], 8, y, 120, y + 74));
            for (List<Regras.Pedaco> k : List.of(im, im2)) { k.add(new Regras.Pedaco(c[2], 136, y + 18, 210, y + 55)); k.add(new Regras.Pedaco(c[3], 224, y + 18, 700, y + 55)); k.add(new Regras.Pedaco(c[4], 956, y + 18, 1072, y + 55)); }
        }
        im.add(new Regras.Pedaco("VOLTAR", 0, 1630, 270, 1704)); im.add(new Regras.Pedaco("AGRUPADA", 270, 1630, 540, 1704));
        String quer = "; Taca de vinho seco 18:13; Cer original 600ml 19:09; Carne de sol c/macaxeira ent 19:09; Casquinha de siri na manteiga 19:28";
        ok("iMenu detalhada", im, quer); ok("iMenu com garçom e hora num texto só", im2, quer);
        List<Regras.Pedaco> ag = new ArrayList<>(); for (Regras.Pedaco k : im) if (!k.texto.contains(":")) ag.add(k);
        ok("iMenu agrupada não tem hora", ag, "");
        System.out.println("7".equals(Regras.mesaSozinha("MESA 7")) && Regras.mesaSozinha("Transferir mesa 7 agora") == null ? "OK  linha da mesa" : "XX  linha da mesa " + ruins++);
        ok("hora na mesma linha", tela("Detalhes da mesa 12", "Garçom: Fulano|Abertura 17:40", "Qtd|Produto|Hora|Valor", "1|Moqueca de camarão|18:31|R$ 146,00", "2|Suco de caju|18:52|24,00", "1|Pastel|19:27|46,00", "Total|||216,00"),
            "12; Moqueca de camarão 18:31; Suco de caju 18:52; Pastel 19:27");
        ok("hora embaixo do item", tela("Mesa 7", "2x Caipirinha|R$ 50,00", "sem açúcar", "Lançado às 18:10", "1x Peixe frito|R$ 90,00", "Lançado às 19:05", "Total: R$ 140,00"), "7; Caipirinha 18:10; Peixe frito 19:05");
        ok("hora embaixo, sem quantidade nem preço", tela("Mesa 7", "", "", "Caipirinha", "sem açúcar", "18:10", "", "", "Peixe frito", "19:05"), "7; Caipirinha 18:10; Peixe frito 19:05");
        ok("hora no título do pedido", tela("Mesa 30", "Pedido 101|18:20|Fulano", "1|Camarão alho e óleo|80,00", "3|Cerveja|45,00", "Pedido 102|19:20|Fulano", "1|Petit gateau|30,00"), "30; Camarão alho e óleo 18:20; Cerveja 18:20; Petit gateau 19:20");
        ok("título em um texto só", tela("Mesa 30", "Pedido #101 - 28/12/2026 18:20:33 - Fulano", "1 Camarão alho e óleo", "3 Cerveja"), "30; Camarão alho e óleo 18:20; Cerveja 18:20");
        List<Regras.Pedaco> f = new ArrayList<>(); f.add(p("Mesa 5", 20, 20)); f.add(p("1x Moqueca\nLançado 18:31\nR$ 146,00", 20, 100)); f.add(p("1x Arroz\nLançado 19:01\nR$ 12,00", 20, 240));
        ok("tudo junto num bloco", f, "5; Moqueca 18:31; Arroz 19:01");
        ok("o que já saiu e o cancelado", tela("Mesa 9", "1|Moqueca|18:00|Entregue", "1|Suco|18:05|Cancelado", "1|Bobó|18:06|Não entregue"), "9; Moqueca 18:00 saiu; Bobó 18:06");
        ok("situação na linha de baixo", tela("Mesa 9", "1|Moqueca|18:00", "Entregue", "1|Bobó|18:06", "Pendente"), "9; Moqueca 18:00 saiu; Bobó 18:06");
        ok("mapa com várias mesas", tela("Mesa 1|Mesa 2|Mesa 3", "18:10||19:20"), "; Mesa 1 18:10; Mesa 3 19:20");
        ok("virada da meia-noite", LocalDateTime.of(2026, 12, 29, 0, 20), tela("Mesa 4", "1|Moqueca|23:10"), "4; Moqueca 23:10");
        ok("hora velha ou do futuro não conta", tela("Mesa 4", "1|Moqueca|08:10", "1|Suco|21:00", "1|Pastel|00:35:12"), "4");
        ok("hora com h", tela("Mesa 4", "1|Moqueca|18h31"), "4; Moqueca 18:31");
        ok("tela sem hora", tela("Mesa 4", "Moqueca|R$ 146,00", "Adicionar"), "4");
        for (String n : new String[]{"CER ORIGINAL 600ML", "TACA DE VINHO SECO", "AGUA S/GAS", "AGUA DE COCO", "REFRI LATA", "SUCO COPO", "CAIPIROSKA SMIRNOFF", "HEINEKEN LN", "Vinho Malbec 750ml", "Café expresso", "Aperol Spritz", "DOSE OLD PARR"}) if (!Regras.bebida(n)) { ruins++; System.out.println("XX  devia ser bebida: " + n); }
        for (String n : new String[]{"CARNE DE SOL C/MACAXEIRA ENT", "CASQUINHA DE SIRI NA MANTEIGA", "FILE AO MOLHO DE VINHO", "CAMARAOZADA AO COCO", "MOUSSE DE CHOCOLATE", "CALDINHO DE PEIXE", "Picanha Argentina"}) if (Regras.bebida(n)) { ruins++; System.out.println("XX  devia ser prato: " + n); }
sim("situação do prato", (Regras.situacao(68, 60) + "/" + Regras.situacao(60, 60) + "/" + Regras.situacao(59, 60) + "/" + Regras.situacao(52, 60) + "/" + Regras.situacao(49, 60)).equals("Confere se já saiu/Confere se já saiu/Falta 1 min/Faltam 8 min/No tempo"));
        // telas do vídeo de lançamento
        sim("tela do número da mesa", Regras.qual(tela("Número da Mesa", "1|2|3", "<<<|0", "22", "Mesa 22", "VOLTAR|AVANÇAR")) == Regras.Qual.NUMERO && Regras.mesas(tela("Número da Mesa", "22", "Mesa 22")).toString().equals("[22]"));
        sim("tela da senha é ignorada", Regras.qual(tela("Atendente", "1|2|3", "****", "INSIRA A SENHA", "VOLTAR|AVANÇAR")) == Regras.Qual.SENHA && Regras.qual(tela("Config", "User / Senha|a|b")) == Regras.Qual.SENHA);
        List<Regras.Pedaco> it1 = tela("Itens", "1,000 AGUA S/GAS|R$ 8,00|X", "2,000 P/3 PICANHA ARGENTINA NA CHAPA|R$ 228,00|X", "65,000 DIFERENCA 4|R$ 65,00|X", "VOLTAR|ENVIAR");
        List<Regras.Pedaco> it2 = tela("Itens", "1,000|AGUA S/GAS|R$ 8,00|X", "2,000|P/3 PICANHA ARGENTINA NA CHAPA|R$ 228,00|X", "65,000|DIFERENCA 4|R$ 65,00|X", "VOLTAR|ENVIAR");
        String qi = "[Agua s/gas, Picanha argentina na chapa p/3]";
        sim("itens do pedido", Regras.qual(it1) == Regras.Qual.ITENS && Regras.itensDoPedido(it1, AGORA).toString().equals(qi) && Regras.itensDoPedido(it2, AGORA).toString().equals(qi));
        sim("mesa pelos toques", toques("PEDIDO", "2", "3", "<<<", "2", "AVANÇAR").equals("22") && toques("PEDIDO", "1", "0", "1", "AVANÇAR").equals("101") && toques("Pedido", "4", "AVANÇAR").equals("4") && toques("PEDIDO", "2", "3", "AVANÇAR").equals("23"));
        sim("senha nunca vira mesa", toques("2", "2", "AVANÇAR").isEmpty() && toques("PEDIDO", "1", "2", "1", "2", "AVANÇAR").isEmpty() && toques("PEDIDO", "VOLTAR", "2", "2", "AVANÇAR").isEmpty() && toques("PEDIDO", "2", "2", "AVANÇAR", "1", "0", "AVANÇAR").equals("22"));
        sim("teclado da quantidade não é senha", Regras.qual(tela("Quantidade", "1", "2", "3", "4", "5", "6", "7", "8", "9", "<<<", "0", "1", "1.0", "AVANÇAR")) == Regras.Qual.OUTRA && Regras.qual(tela("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "1.0", "AVANÇAR")) == Regras.Qual.OUTRA
                && Regras.qual(tela("Atendente", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "**", "AVANÇAR")) == Regras.Qual.SENHA && Regras.qual(tela("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "AVANÇAR")) == Regras.Qual.SENHA);
        sim("acentos: " + Regras.bonito("File a parmegiana p/3") + "; " + Regras.bonito("Bobo de camarao, tilapia e pure p/2"), Regras.bonito("File a parmegiana p/3").equals("Filé à parmegiana p/3") && Regras.bonito("Bobo de camarao, tilapia e pure p/2").equals("Bobó de camarão, tilápia e purê p/2")
                && Regras.bonito("Camarao a oswaldo aranha p/1").equals("Camarão à Oswaldo Aranha p/1") && Regras.bonito("Peixe c/camarao a grega").equals("Peixe c/camarão à grega") && Regras.bonito("Picanha argentina na chapa p/3").equals("Picanha argentina na chapa p/3"));
        sim("botão Não não é erro", Regras.qual(tela("Deseja sair?", "SIM", "NÃO")) == Regras.Qual.OUTRA && Regras.deuErro("Pedido não enviado") && Regras.deuErro("Sem conexão com o servidor!"));
        sim("praças", Regras.naPraca("22", 0) && Regras.naPraca("14", 1) && !Regras.naPraca("22", 1) && Regras.naPraca("22", 5) && Regras.naPraca("", 1) && Regras.naPraca("23", 1) && Regras.trocaPraca(0, 1) == 1 && Regras.trocaPraca(1, 3) == 5 && Regras.trocaPraca(5, 1) == 4 && Regras.trocaPraca(7, 4) == 0 && Regras.trocaPraca(5, 0) == 0
                && Regras.pracas(1).equals("praça 1") && Regras.pracas(7).equals("praças 1, 2 e 3"));
        sim("p/3 não quebra", Regras.naTela("Picanha argentina na chapa p/3").equals("Picanha argentina na chapa p/\u20603"));
        Regras.Item lan = new Regras.Item("24", "Chiclete de camarao p/2", AGORA.minusMinutes(24), false), det = new Regras.Item("24", "Chiclete de camarao p/2", AGORA.minusMinutes(7), false), novo = new Regras.Item("24", "Agua c/gas", AGORA.plusMinutes(15), false);
        lan.fonte = Regras.LANCADO;
        Regras.Item semM = new Regras.Item("", lan.nome, lan.hora, false), detM = new Regras.Item("", det.nome, det.hora, false);
        semM.fonte = Regras.LANCADO;
        sim("prato que já está numa mesa", Regras.emOutraMesa(List.of(lan), semM) && !Regras.emOutraMesa(List.of(lan), detM) && !Regras.emOutraMesa(List.of(semM), semM));
        sim("servidor adiantado, sem saber a mesa", Regras.acerto(List.of(detM), List.of(semM), AGORA, 0, false) == null);
        sim("servidor adiantado", igual(Regras.acerto(List.of(det), List.of(lan), AGORA, 0, false), 17, 1) && Regras.acerto(List.of(det), List.of(lan), AGORA, 17, true) == null
                && igual(Regras.acerto(List.of(novo), List.of(), AGORA, 0, false), 15, 0) && Regras.acerto(List.of(novo), List.of(), AGORA, 17, true) == null
                && Regras.acerto(List.of(det, det), List.of(lan), AGORA, 0, false) == null && Regras.acerto(List.of(det), List.of(), AGORA, 0, false) == null && Regras.acerto(List.of(det), List.of(lan), AGORA, 0, true) == null);
        sim("33 mesas no salão", Regras.MESAS == 33 && Regras.contaVaga("23") && Regras.contaVaga("47") && !Regras.contaVaga("27") && !Regras.contaVaga("1") && !Regras.contaVaga("101"));
        sim("número pela metade", Regras.pista("1").equals("1") && Regras.pista("3").equals("3") && Regras.pista("2").isEmpty() && Regras.pista("7").isEmpty() && Regras.pista("12").isEmpty() && Regras.pista("5").isEmpty() && Regras.pista("").isEmpty());
        sim("deduz a mesa: a única que começa com 1 e ainda não pediu", Regras.deduz("1", List.of("10", "12", "14", "16", "17", "18", "19", "22")).equals("15") && Regras.deduz("1", List.of("10", "12", "14", "16", "17", "18")).isEmpty()
                && Regras.deduz("1", List.of("10", "12", "14", "15", "16", "17", "18", "19")).isEmpty() && Regras.deduz("", List.of("2")).isEmpty()
                && Regras.deduz("1", List.of("10", "14"), 1).equals("12") && Regras.deduz("1", List.of("10", "14"), 2).isEmpty() && Regras.deduz("1", List.of("10", "14"), 0).isEmpty());
        sim("mesa falada", Regras.mesaFalada(List.of("quanto tempo está a mesa 36")).equals("36") && Regras.mesaFalada(List.of("Quanto tempo está a mesa trinta e seis?")).equals("36") && Regras.mesaFalada(List.of("mesa doze")).equals("12")
                && Regras.mesaFalada(List.of("36")).equals("36") && Regras.mesaFalada(List.of("mesa três seis")).equals("36") && Regras.mesaFalada(List.of("mesa 30 e 6", "mesa 36")).equals("30") && Regras.mesaFalada(List.of("a mesa 99", "a mesa 39")).equals("39")
                && Regras.mesaFalada(List.of("a 42 está há 2 horas na mesa")).equals("42") && Regras.mesaFalada(List.of("quanto tempo")).isEmpty() && Regras.mesaFalada(List.of("mesa vinte")).equals("20") && Regras.mesaFalada(List.of("mesa dois")).equals("2"));
        Regras.Item re = new Regras.Item("36", "Moqueca p/2", AGORA.minusMinutes(25), false); re.base = 40;
        sim("relatório: " + Regras.relatorio(re, 25) + " " + Regras.relatorio(re, 52), Regras.relatorio(re, 25).endsWith("Faltam 15 min.") && Regras.relatorio(re, 52).endsWith("Passou 12 min do limite."));
        Regras.Item na = new Regras.Item("12", "Moqueca p/2", AGORA, false), m15 = na.naMesa("15", 1), m18 = m15.naMesa("18", 2), mx = new Regras.Item("", "Moqueca p/2", AGORA, false);
        sim("trocar de mesa guarda a mesa em que nasceu", m18.mesa.equals("18") && m18.origem().equals("12") && m18.vez == 2 && !m18.chave().equals(na.chave()) && mx.origem().equals("x") && mx.naMesa("15", 1).origem().equals("x")
                && Regras.nascido(List.of(m18), "12", "Moqueca p/2", AGORA.plusMinutes(2)) == m18 && Regras.nascido(List.of(m18), "18", "Moqueca p/2", AGORA) == null && Regras.nascido(List.of(m18), "12", "Moqueca p/2", AGORA.plusMinutes(9)) == null);
        List<Regras.Item> fi = new ArrayList<>();
        for (String x : "1 2 3 2 4 5".split(" ")) fi.add(new Regras.Item(x, "Prato " + fi.size(), AGORA, false));
        sim("arrastar a mesa 4 para cima da 2", ordem(Regras.arruma(fi, List.<String[]>of(new String[]{"4", fi.get(1).chave(), "2"}))).equals("142325"));
        sim("a mesa vai inteira, e para o fim", ordem(Regras.arruma(fi, List.<String[]>of(new String[]{"2", fi.get(0).chave(), "1"}))).equals("221345") && ordem(Regras.arruma(fi, List.<String[]>of(new String[]{"2", "", ""}))).equals("134522"));
        sim("o prato de baixo saiu: vale a mesa dele, ou a ordem normal", ordem(Regras.arruma(fi, List.<String[]>of(new String[]{"5", "sumiu", "3"}))).equals("125324") && ordem(Regras.arruma(fi, List.<String[]>of(new String[]{"5", "sumiu", "99"}))).equals("123245"));
        sim("linhas da tela Itens", Regras.quantidades(it1) == 3 && Regras.quantidades(it2) == 3);
        sim("envio com sucesso", Regras.qual(tela("Envio de Pedido", "Sucesso", "OK")) == Regras.Qual.ENVIADO && Regras.qual(tela("Envio de Pedido", "Enviado com sucesso!", "OK")) == Regras.Qual.ENVIADO);
        sim("envio que deu erro ou ainda espera", Regras.qual(tela("Envio de Pedido", "Erro ao conectar", "OK")) == Regras.Qual.FALHOU && Regras.qual(tela("Envio de Pedido", "Não enviado com sucesso", "OK")) == Regras.Qual.FALHOU && Regras.qual(tela("Envio de Pedido", "Aguarde")) == Regras.Qual.OUTRA);
        List<Regras.Item> sm = List.of(new Regras.Item("", "Camarao, lula, polvo, la p/3", AGORA, false), new Regras.Item("5", "Moqueca p/2", AGORA, false));
        sim("Mesa ? vira a mesa certa", Regras.semMesa(sm, new Regras.Item("7", inteiroP(), AGORA.minusMinutes(1), false)) == sm.get(0) && Regras.semMesa(sm, new Regras.Item("7", "Moqueca p/2", AGORA, false)) == null && Regras.semMesa(sm, new Regras.Item("7", inteiroP(), AGORA.minusMinutes(9), false)) == null);
        sim("telas reconhecidas mesmo sem título", Regras.qual(tela("1|2|3", "4|5|6", "7|8|9", "<<<|0", "22", "Mesa 22", "VOLTAR|AVANÇAR")) == Regras.Qual.NUMERO
                && Regras.qual(tela("1,000 AGUA S/GAS|R$ 8,00|X", "VOLTAR|ENVIAR")) == Regras.Qual.ITENS && Regras.qual(tela("Sucesso", "OK")) == Regras.Qual.ENVIADO && Regras.qual(tela("Erro ao conectar", "OK")) == Regras.Qual.FALHOU);
        List<Regras.Pedaco> agrupada = tela("Parcial", "Subtotal|R$ 178,00", "1,000|P/3 PICANHA|R$ 228,00", "VOLTAR|DETALHADA|+|EMITIR");
        sim("itens sem o botão Enviar; a conta agrupada não é pedido", Regras.qual(tela("1,000 P/2 MOQUECA|R$ 8,00")) == Regras.Qual.ITENS && Regras.qual(agrupada) == Regras.Qual.OUTRA && Regras.qual(tela("1,000|P/3 PICANHA|18:31:02")) == Regras.Qual.OUTRA);
        sim("teclado sem mesa é tratado como senha", Regras.qual(tela("Atendente", "1|2|3", "4|5|6", "7|8|9", "<<<|0", "VOLTAR|AVANÇAR")) == Regras.Qual.SENHA && Regras.qual(tela("1|2", "****")) == Regras.Qual.SENHA);
        sim("a Detalhada não se confunde com outra tela", Regras.qual(im) == Regras.Qual.OUTRA && Regras.qual(im2) == Regras.Qual.OUTRA);
        List<Regras.Pedaco> ab = tela("Mesas Abertas", "MESA 7 ( )", "MESA 42 (FULANO)", "MESA 100 ( )", "VOLTAR");
        sim("mesas abertas, sem o nome do cliente", Regras.qual(ab) == Regras.Qual.ABERTAS && Regras.mesas(ab).toString().equals("[7, 42, 100]"));
        sim("viagem fora do salão", !Regras.salao("101") && !Regras.salao("299") && Regras.salao("47"));
        sim("praças", Regras.praca("42") == 4 && Regras.praca("27") == 3 && Regras.praca("16") == 2 && Regras.praca("2") == 1 && Regras.praca("99") == 0);
        sim("tempo pelo movimento", Regras.base(28) == 40 && Regras.base(7) == 40 && Regras.base(6) == 60 && Regras.base(3) == 60 && Regras.base(2) == 90 && Regras.base(0) == 90);
        Regras.Item la = new Regras.Item("1", "Lasanha de camarao", AGORA, false); la.base = 90;
        sim("lasanha com casa lotada: 2 horas", Regras.limite(la) == 120);
        List<Regras.Item> or = new ArrayList<>();
        for (String[] x : new String[][]{{"1", "Moqueca", "5"}, {"2", "Moqueca", "55"}, {"3", "Lasanha bolonhesa", "75"}, {"4", "Moqueca", "61"}, {"5", "Moqueca", "30"}, {"6", "Moqueca", "80"}, {"7", "Moqueca", "51"}, {"8", "Lasanha bolonhesa", "92"}}) or.add(new Regras.Item(x[0], x[1], AGORA.minusMinutes(Integer.parseInt(x[2])), false));
        or.sort(Regras.urgencia(AGORA));
        StringBuilder os = new StringBuilder();
        for (Regras.Item i : or) os.append(i.mesa);
        sim("vermelhos em cima, amarelos no meio, brancos embaixo: " + os, os.toString().equals("68427351"));
        for (String n : new String[]{"Picanha argentina na chapa p/3", "P/3 PEIXE BRANCO C/CAMARAO E LEGUMES NA CHAPA", "LASANHA BOLONHESA", "TILAPIA CROCANTE", "Chiclete de camarao p/2", "RISOTO DE CAMARAO"}) sim("prato: " + n, Regras.prato(n));
        for (String n : new String[]{"AGUA S/GAS", "PASTEL DE CAMARAO", "CASQUINHA DE SIRI", "CARNE DE SOL C/MACAXEIRA ENT", "CAMARAO ALHO E OLEO", "PUDIM DE LEITE", "SALADA TROPICAL", "ISCA DE PEIXE", "ARROZ BRANCO", "CER ORIGINAL 600ML"}) sim("fora: " + n, !Regras.prato(n));
        String corta = Regras.legivel("P/3 CAMARAO,LULA,POLVO,LA"), inteiro = Regras.legivel("P/3 CAMARAO,LULA,POLVO,LAGOSTIN,PEIXE NA CHAPA");
        sim("nome cortado é o mesmo prato", corta.equals("Camarao, lula, polvo, la p/3") && Regras.mesmoPrato(corta, inteiro) && Regras.mesmoPrato(inteiro, corta) && Regras.mesmoPrato("Camarao,lula,polvo,la p/3", inteiro));
        sim("pratos diferentes não se juntam", !Regras.mesmoPrato("Chiclete de camarao p/2", "Chiclete de camarao p/3") && !Regras.mesmoPrato("Camarao p/2", "Camarao c/legumes p/2") && !Regras.mesmoPrato("Lasanha bolonhesa", "Lasanha de camarao"));
        if (ruins > 0) { System.out.println(ruins + " ruins"); System.exit(1); }
    }
}
