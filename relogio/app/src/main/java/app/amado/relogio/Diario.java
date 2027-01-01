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
    /** Uma linha de trabalho que não derruba o app: anota o erro e segue. Um pedido no meio vale mais do que parar. */
    static final class Linha extends android.os.Handler {
        private final Context c;
        Linha(android.os.Looper l, Context c) { super(l); this.c = c; }
        @Override public void dispatchMessage(android.os.Message m) { try { super.dispatchMessage(m); } catch (RuntimeException e) { erro(c, e); } }
    }
    static void erro(Context c, Throwable e) {
        StackTraceElement[] p = e.getStackTrace();
        StringBuilder s = new StringBuilder("ERRO ").append(e);
        int n = 0;
        for (StackTraceElement x : p) if (x.getClassName().startsWith("app.amado") || n == 0) { s.append(" em ").append(x.getFileName()).append(':').append(x.getLineNumber()); if (++n > 4) break; }
        android.util.Log.e("RELOGIO", s.toString(), e);
        poe(c, s.toString());
        guarda(c);
    }
    private static boolean vigia;
    /** Se mesmo assim o app cair, o motivo fica no diário. */
    static void vigia(Context x) {
        if (vigia) return;
        vigia = true;
        Context c = x.getApplicationContext();
        Thread.UncaughtExceptionHandler antes = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> { try { erro(c, e); } catch (Throwable y) { /* já está caindo */ } if (antes != null) antes.uncaughtException(t, e); });
    }

    static synchronized void guarda(Context c) { carrega(c); try { Files.write(arquivo(c).toPath(), l, StandardCharsets.UTF_8); } catch (Exception e) { /* fica na memória */ } }
    static synchronized String tudo(Context c) { carrega(c); return String.join("\n", l); }
}
