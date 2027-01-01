package app.amado.relogio;

import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;

/**
 * Diário curto do que a leitura percebeu, para descobrir o que falhou no restaurante: tipo de tela, demora, mesa e prato.
 * Nunca senha nem nome de cliente ou de garçom. Fica só no tablet; a pessoa manda se quiser, em "Ver o que foi lido".
 */
final class Diario {
    private Diario() {}
    private static final int LINHAS = 400;
    private static final ArrayDeque<String> l = new ArrayDeque<>();
    private static boolean carregou;

    private static File arquivo(Context c) { return new File(c.getFilesDir(), "diario.txt"); }
    private static void carrega(Context c) {
        if (carregou) return;
        carregou = true;
        try { if (arquivo(c).exists()) l.addAll(Files.readAllLines(arquivo(c).toPath(), StandardCharsets.UTF_8)); } catch (Exception e) { /* começa vazio */ }
    }
    static synchronized void poe(Context c, String s) {
        carrega(c);
        l.addLast(Memoria.agora().toString().substring(5).replace('T', ' ') + "  " + s);
        while (l.size() > LINHAS) l.removeFirst();
    }
    static synchronized void guarda(Context c) { carrega(c); try { Files.write(arquivo(c).toPath(), l, StandardCharsets.UTF_8); } catch (Exception e) { /* fica na memória */ } }
    static synchronized String tudo(Context c) { carrega(c); return String.join("\n", l); }
}
