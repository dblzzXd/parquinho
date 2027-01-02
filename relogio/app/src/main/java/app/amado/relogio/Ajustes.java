package app.amado.relogio;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import java.time.ZoneId;

/** O que fica guardado no tablet. */
final class Ajustes {
    static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");
    static final int[] MOVIMENTOS = {0, 40, 60, 90};
    static final int MENOR = 20, MAIOR = 72;
    /** Cores do prato, na ordem de Regras: no tempo, perto do limite, atrasado. */
    static final int[] FUNDO = {0xFFFFFFFF, 0xFFFFD400, 0xFFD91E18}, LETRA = {0xFF000000, 0xFF000000, 0xFFFFFFFF};
    private Ajustes() {}

    static SharedPreferences de(Context c) { return c.getSharedPreferences("relogio", Context.MODE_PRIVATE); }
    static boolean ligado(Context c) { return de(c).getBoolean("ligado", true); }
    /**
     * O relógio e a lista por cima dos outros aplicativos: só no tablet do gerente (pedido dele em 02/01/2027). Nos dos garçons o app só lê a tela,
     * e a lista fica dentro dele, para quem quiser olhar.
     */
    static boolean flutua(Context c) { return de(c).getBoolean("flutua", de(c).getBoolean("voz", false)); }
    /* A senha dos ajustes: o gerente define no tablet dele, e os dos garçons passam a pedir. Só circula embaralhada (PBKDF2), nunca a senha. */
    static String trava(Context c) { return de(c).getString("trava", ""); }
    static boolean pedeSenha(Context c) { return !flutua(c) && !trava(c).isEmpty(); }
    /** senha vazia tira a trava de todos. */
    static void defineSenha(Context c, String senha) {
        byte[] sal = new byte[12];
        new java.security.SecureRandom().nextBytes(sal);
        String s = senha.isEmpty() ? "" : hexa(sal) + ":" + embaralha(senha, sal);
        de(c).edit().putString("trava", s).putBoolean("travaMinha", true).apply();
        Rede.trava(s);
    }
    /** Veio de outro tablet. */
    static void recebeTrava(Context c, String s) {
        if (s.equals(trava(c)) || !s.isEmpty() && !s.matches("[0-9a-f]{24}:[0-9a-f]{40,128}")) return;
        de(c).edit().putString("trava", s).putBoolean("travaMinha", false).apply();
    }
    static boolean senhaCerta(Context c, String senha) {
        String[] p = trava(c).split(":");
        if (p.length != 2) return true;
        byte[] sal = new byte[p[0].length() / 2];
        for (int i = 0; i < sal.length; i++) sal[i] = (byte) Integer.parseInt(p[0].substring(2 * i, 2 * i + 2), 16);
        return p[1].equals(embaralha(senha, sal));
    }
    private static String hexa(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
    private static String embaralha(String senha, byte[] sal) {
        try { return hexa(javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(new javax.crypto.spec.PBEKeySpec(senha.toCharArray(), sal, 20000, 160)).getEncoded()); }
        catch (java.security.GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    /** O botão Falar. Desligado de fábrica: o dono do app quer só no tablet dele. */
    static boolean voz(Context c) { return de(c).getBoolean("voz", false); }
    static boolean segundos(Context c) { return de(c).getBoolean("segundos", false); }
    /** 0: o app conta as mesas vagas; 40, 60 ou 90: a pessoa escolheu o tempo de prato. */
    static int movimento(Context c) { return de(c).getInt("movimento", 0); }

    /** Só prato principal conta. Vale a correção da pessoa; sem correção, o que o nome indica. */
    static boolean fora(Context c, String nome) {
        String s = Regras.simples(nome);
        if (de(c).contains("tipo:" + s)) return de(c).getBoolean("tipo:" + s, false);
        return !Regras.prato(nome);
    }
    static void trocaTipo(Context c, String nome) { de(c).edit().putBoolean("tipo:" + Regras.simples(nome), !fora(c, nome)).apply(); }

    /** Primeira vez nesta versão: relógio em cima, no centro. */
    static void migra(Context c) {
        if (!de(c).contains("flutua")) de(c).edit().putBoolean("flutua", voz(c)).apply(); // a voz só foi ligada no tablet do gerente
        if (!de(c).contains("v2")) de(c).edit().putBoolean("v2", true).putFloat("x", .5f).putFloat("y", 0f).remove("marcas").remove("aberto").apply();
    }

    /**
     * Até 01/01/2027 o botão da lista era "Não contar", que escondia o prato para sempre. Quem só queria tirar da lista o que já saiu acabou
     * escondendo pratos principais. Volta a contar todos uma vez; agora o botão tira só aquele prato daquela mesa.
     */
    static void devolvePratos(Context c) {
        if (de(c).contains("v3")) return;
        SharedPreferences.Editor e = de(c).edit().putBoolean("v3", true);
        for (java.util.Map.Entry<String, ?> x : de(c).getAll().entrySet())
            if (x.getKey().startsWith("tipo:") && Boolean.TRUE.equals(x.getValue()) && Regras.prato(x.getKey().substring(5))) e.remove(x.getKey());
        e.apply();
    }

    /** As praças que este tablet mostra e avisa; 0 são todas. Ele continua lendo e trocando os pratos de todas. */
    static int pracas(Context c) { return de(c).getInt("pracas", 0); }

    /** O aplicativo de pedidos que o analista pode ler; vazio enquanto não houver. */
    static String app(Context c) { return de(c).getString("app", ""); }
    static int tamanho(Context c) { return de(c).getInt("tamanho", 38); }

    /** Letra do app; cai na do Android se o arquivo falhar. */
    static Typeface letra(Context c, boolean forte) {
        try { return c.getResources().getFont(forte ? R.font.poppins_bold : R.font.poppins_medium); }
        catch (RuntimeException e) { return forte ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT; }
    }
}
