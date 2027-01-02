package app.amado.relogio;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.function.Consumer;
import javax.net.ssl.SSLException;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Junta os tablets: manda os pratos lançados aqui e busca, a cada 20 segundos, os que os outros lançaram.
 * Usa o mesmo Firebase e a mesma conta dos tablets do app Em falta, por HTTPS comum: a biblioteca do Firebase travava em alguns tablets do restaurante.
 * Só sai daqui: mesa, prato, hora, tempo previsto e quantas mesas estão abertas. Sem internet, os lançamentos esperam na fila.
 */
final class Rede {
    private Rede() {}
    private static final boolean TESTE = !BuildConfig.BANCO.isEmpty(); // só no teste automático: banco de mentira
    private static final String CONTA = "tablet@example.com", CHAVE = "AIzaSyCTQol0Xj06A-m4AL3r540ezeEgI15MUpU", PROJETO = TESTE ? "demo-relogio" : "em-falta";
    private static final String ENTRAR = TESTE ? "http://10.0.2.2:9099/" : "https://", BANCO = TESTE ? "http://10.0.2.2:8080/v1/" : "https://firestore.googleapis.com/v1/";
    private static final String RAIZ = "projects/" + PROJETO + "/databases/(default)/documents";
    private static final int PASSO = 20000, DEPRESSA = 10000, CALMA = 60000, HORAS = 4, DIAS = 30;

    private static final Handler tela = new Handler(Looper.getMainLooper()) { @Override public void dispatchMessage(android.os.Message m) { try { super.dispatchMessage(m); } catch (RuntimeException e) { if (c != null) Diario.erro(c, e); } } };
    private static Handler fundo;
    private static Context c;
    private static String token = "";
    private static long tokenAte;
    private static int espera = PASSO;
    private static volatile long contato = -1;
    private static volatile String problema = "";
    private static volatile boolean ligada, olhando;
    /** O tablet do gerente busca mais depressa. O do garçom só precisa dos outros quando alguém abre a lista; o que ele lê vai na hora, sempre. */
    private static int passo() { return Ajustes.flutua(c) ? DEPRESSA : olhando ? PASSO : CALMA; }
    /** A lista dentro do aplicativo abriu ou fechou. */
    static void abriu(boolean sim) { olhando = sim; if (sim && ligada && fundo != null) acordou(); }
    /** Falhas seguidas desde o último contato ou desde que a tela acendeu, e quando começaram. */
    private static volatile int falhas, rodadas, perdidas;
    private static volatile long falhaEm;
    private static volatile String motivo = "";
    private static String dito = "";
    private static volatile int mandou, recebeu;
    private static volatile LocalDateTime mandouEm, recebeuEm;
    private static volatile String erroEnvio = "";
    private static String as(LocalDateTime h) { return h == null ? "" : String.format(" (o último às %02d:%02d)", h.getHour(), h.getMinute()); }
    /** Para saber de que lado está o problema: se este tablet mandou, se recebeu e o que está parado. */
    static String contas(Context x) {
        if (!junto(x)) return "";
        int f = c == null ? 0 : fila().length();
        return "Desde que o relógio ligou: mandou " + mandou + as(mandouEm) + ", recebeu " + recebeu + as(recebeuEm) + "." + (f > 0 ? " Esperando para ir: " + f + "." : "") + (erroEnvio.isEmpty() ? "" : " " + erroEnvio);
    }
    /** Para a tela O que foi lido: por que a conexão falhou. */
    static String falha(Context x) { return !junto(x) ? "" : perdidas == 0 ? "\nNenhuma falha de conexão em " + rodadas + " tentativas." : "\nFalhou " + perdidas + " de " + rodadas + " tentativas. A última: " + motivo; }
    private static String porque(Exception e) {
        String s = e instanceof UnknownHostException ? "o Wi-Fi não achou o endereço do banco" : e instanceof SocketTimeoutException ? "o banco demorou demais para responder"
                : e instanceof SSLException ? "a conexão segura não fechou (confira a data e a hora do tablet)" : e instanceof JSONException ? "outra página respondeu no lugar do banco (o Wi-Fi pede login?)"
                : e instanceof IOException ? "a conexão caiu no caminho" : "erro do aplicativo";
        LocalDateTime h = Memoria.agora();
        return String.format("%02d:%02d, ", h.getHour(), h.getMinute()) + s + " [" + e.getClass().getSimpleName() + "].";
    }
    /** A tela de ajustes, quando está aberta. */
    static Runnable aoMudar;

    private static final class Falha extends IOException {
        final int codigo;
        Falha(int codigo, String s) { super(s); this.codigo = codigo; }
    }

    private static SharedPreferences pasta() { return c.getSharedPreferences("rede", Context.MODE_PRIVATE); }

    static void liga(Context x) {
        if (c == null) {
            c = x.getApplicationContext();
            HandlerThread l = new HandlerThread("rede", Process.THREAD_PRIORITY_BACKGROUND); // nunca disputa com o aplicativo de pedidos
            l.start();
            fundo = new Diario.Linha(l.getLooper(), c);
            try { // o Wi-Fi voltou: não espera a próxima volta
                c.getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() { @Override public void onAvailable(Network n) { if (ligada) ja(); } });
            } catch (RuntimeException e) { Diario.erro(c, e); }
        }
        ligada = true;
        ja();
    }
    static void desliga() { ligada = false; if (fundo != null) fundo.removeCallbacks(volta); }
    /** Com a tela apagada o tablet não busca nada, e o tempo de espera do Android para junto. Ao acender, busca na hora, sem chamar isso de falta de conexão. */
    static void acordou() {
        if (!ligada || fundo == null) return;
        fundo.post(() -> { falhas = 0; ja(); });
    }
    private static void ja() { fundo.removeCallbacks(volta); fundo.post(volta); }
    private static void avisa() { tela.post(() -> { if (aoMudar != null) aoMudar.run(); if (Servico.agora != null) Servico.agora.redesenha(); }); }

    static boolean junto(Context x) { return !x.getSharedPreferences("rede", Context.MODE_PRIVATE).getString("refresca", "").isEmpty(); }
    static boolean noAr() { return contato >= 0 && SystemClock.elapsedRealtime() - contato < (c != null && passo() == CALMA ? 150000 : 90000); }
    static String estado(Context x) {
        return !junto(x) ? "Este tablet está sozinho: mostra só o que passa por ele."
                : !problema.isEmpty() ? problema
                : noAr() ? "Junto com os outros tablets."
                : falhas < 3 || SystemClock.elapsedRealtime() - falhaEm < 45000 ? "Conectando com os outros tablets…"
                : "Sem conexão agora. Os pedidos dos outros entram quando a internet voltar.";
    }

    /* ---------- entrar e sair ---------- */
    /** A senha é usada uma vez e não fica guardada. fim recebe o que deu errado, ou um texto vazio. */
    static void junta(Context x, String senha, Consumer<String> fim) {
        liga(x);
        fundo.post(() -> {
            String erro = "";
            try {
                JSONObject r = new JSONObject(pede(ENTRAR + "identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + CHAVE,
                        new JSONObject().put("email", CONTA).put("password", senha).put("returnSecureToken", true).toString(), false));
                pasta().edit().putString("refresca", r.getString("refreshToken")).remove("desde").apply();
                guardaToken(r.getString("idToken"), r.optLong("expiresIn", 3600));
                problema = "";
                espera = PASSO;
                tela.post(() -> { Memoria.compartilha(c); ja(); });
            } catch (Falha e) {
                String m = String.valueOf(e.getMessage());
                erro = m.contains("INVALID") || m.contains("NOT_FOUND") ? "Senha errada. É a senha dos tablets, a mesma do Em falta." : m.contains("TOO_MANY") ? "Muitas tentativas. Espere alguns minutos." : "O banco respondeu: " + m;
            } catch (IOException e) { erro = "Sem internet. Tente de novo."; }
            catch (JSONException e) { erro = "O banco deu uma resposta estranha. Tente de novo."; }
            String s = erro;
            tela.post(() -> fim.accept(s));
        });
    }

    static void separa() {
        pasta().edit().clear().apply();
        fundo.post(() -> { token = ""; contato = -1; problema = ""; avisa(); });
    }

    private static void guardaToken(String t, long segundos) { token = t; tokenAte = SystemClock.elapsedRealtime() + (segundos - 300) * 1000; }

    private static void confereToken() throws IOException, JSONException {
        if (!token.isEmpty() && SystemClock.elapsedRealtime() < tokenAte) return;
        try {
            JSONObject r = new JSONObject(pede(ENTRAR + "securetoken.googleapis.com/v1/token?key=" + CHAVE,
                    new JSONObject().put("grant_type", "refresh_token").put("refresh_token", pasta().getString("refresca", "")).toString(), false));
            guardaToken(r.getString("id_token"), r.optLong("expires_in", 3600));
            pasta().edit().putString("refresca", r.optString("refresh_token", pasta().getString("refresca", ""))).apply();
        } catch (Falha e) {
            if (e.codigo == 400) { pasta().edit().remove("refresca").apply(); token = ""; } // a senha dos tablets mudou: pede de novo
            throw e;
        }
    }

    /* ---------- mandar ---------- */
    private static JSONObject texto(String s) throws JSONException { return new JSONObject().put("stringValue", s); }
    private static JSONObject numero(int n) throws JSONException { return new JSONObject().put("integerValue", String.valueOf(n)); }

    static void manda(Regras.Item i) {
        if (c == null || !junto(c) || i.mesa.isEmpty() && i.fonte == Regras.DETALHADA) return; // a Detalhada lida antes de saber a mesa
        String hora = i.hora.truncatedTo(ChronoUnit.MINUTES).toString();
        // o nome do registro leva a mesa em que o prato nasceu: mudar de mesa é gravar de novo por cima, com a mesa nova e a vez somada na base
        String mesa = i.mesa.isEmpty() ? Memoria.pista(i.hora) + "?" : i.mesa;
        try { poe((i.origem() + "_" + Regras.simples(i.nome) + "_" + hora).replaceAll("[^A-Za-z0-9_-]", "-"), new JSONObject().put("mesa", texto(mesa)).put("nome", texto(i.nome)).put("hora", texto(hora)).put("base", numero(i.base + VEZ * i.vez))); }
        catch (JSONException e) { /* não acontece com estes campos */ }
    }

    private static final int VEZ = 1000;
    /** Um pedido que não deu para ler inteiro aparece para todos, até alguém abrir a Detalhada da mesa. */
    static void falta(String mesa, LocalDateTime quando, String nome) {
        if (c == null || !junto(c)) return;
        String hora = quando.truncatedTo(ChronoUnit.MINUTES).toString();
        try { poe(("falta_" + mesa + "_" + hora).replaceAll("[^A-Za-z0-9_-]", "-"), new JSONObject().put("mesa", texto(mesa.isEmpty() ? "?" : mesa)).put("nome", texto(nome)).put("hora", texto(hora)).put("base", numero(60))); }
        catch (JSONException e) { /* idem */ }
    }

    private static long travaEm;
    /** A senha dos ajustes, embaralhada, para os outros tablets. */
    static void trava(String s) {
        if (c == null || !junto(c)) return;
        travaEm = SystemClock.elapsedRealtime();
        try { poe("ajustes", new JSONObject().put("mesa", texto("senha")).put("nome", texto(s.isEmpty() ? "-" : s)).put("hora", texto(Memoria.agora().truncatedTo(ChronoUnit.MINUTES).toString())).put("base", numero(0))); }
        catch (JSONException e) { /* idem */ }
    }

    private static int ultimaConta = -1;
    private static long contaEm;
    static void movimento(int abertas) {
        if (c == null || !junto(c) || abertas == ultimaConta && SystemClock.elapsedRealtime() - contaEm < 600000) return;
        ultimaConta = abertas;
        contaEm = SystemClock.elapsedRealtime();
        try { poe("movimento", new JSONObject().put("abertas", numero(abertas))); } catch (JSONException e) { /* idem */ }
    }

    private static JSONArray fila() { try { return new JSONArray(pasta().getString("fila", "[]")); } catch (JSONException e) { return new JSONArray(); } }

    private static void poe(String id, JSONObject campos) throws JSONException {
        synchronized (Rede.class) {
            JSONArray f = fila(), n = new JSONArray();
            for (int i = 0; i < f.length(); i++) if (!f.getJSONObject(i).getString("id").equals(id)) n.put(f.getJSONObject(i));
            n.put(new JSONObject().put("id", id).put("campos", campos).put("quando", System.currentTimeMillis()));
            pasta().edit().putString("fila", n.toString()).apply();
        }
        ja();
    }

    private static void enviaFila() throws IOException, JSONException {
        JSONArray f, w = new JSONArray();
        synchronized (Rede.class) { f = fila(); }
        if (f.length() == 0) return;
        for (int i = 0; i < f.length(); i++) {
            JSONObject o = f.getJSONObject(i);
            if (System.currentTimeMillis() - o.getLong("quando") > HORAS * 3600000L) continue; // velho demais para interessar
            w.put(new JSONObject().put("update", new JSONObject().put("name", RAIZ + "/pratos/" + o.getString("id")).put("fields", o.getJSONObject("campos")))
                    .put("updateTransforms", new JSONArray().put(new JSONObject().put("fieldPath", "em").put("setToServerValue", "REQUEST_TIME"))));
        }
        for (int de = 0; de < w.length(); de += 100) {
            JSONArray parte = new JSONArray();
            for (int i = de; i < Math.min(w.length(), de + 100); i++) parte.put(w.getJSONObject(i));
            try { pede(BANCO + RAIZ + ":commit", new JSONObject().put("writes", parte).toString(), true); mandou += parte.length(); }
            catch (Falha e) { // o banco aceita tudo ou nada: um registro ruim não pode segurar os outros
                if (e.codigo != 400 && e.codigo != 403) throw e;
                int foram = 0;
                for (int i = 0; i < parte.length(); i++) try { pede(BANCO + RAIZ + ":commit", new JSONObject().put("writes", new JSONArray().put(parte.getJSONObject(i))).toString(), true); foram++; }
                catch (Falha x) { if (x.codigo != 400 && x.codigo != 403) throw x; }
                mandou += foram;
                if (foram == 0 && e.codigo == 403) throw e; // recusou todos: faltam as regras no banco, e os pedidos esperam na fila
            }
        }
        if (w.length() > 0) mandouEm = Memoria.agora();
        synchronized (Rede.class) { // tira só o que foi: algo pode ter entrado enquanto enviava
            JSONArray agora = fila(), n = new JSONArray();
            for (int i = 0; i < agora.length(); i++) {
                boolean foi = false;
                for (int k = 0; k < f.length(); k++) foi |= f.getJSONObject(k).toString().equals(agora.getJSONObject(i).toString());
                if (!foi) n.put(agora.getJSONObject(i));
            }
            pasta().edit().putString("fila", n.toString()).apply();
        }
    }

    /* ---------- buscar ---------- */
    private static JSONArray procura(String sinal, Instant quando) throws IOException, JSONException {
        JSONObject em = new JSONObject().put("fieldPath", "em");
        JSONObject q = new JSONObject().put("from", new JSONArray().put(new JSONObject().put("collectionId", "pratos")))
                .put("where", new JSONObject().put("fieldFilter", new JSONObject().put("field", em).put("op", sinal).put("value", new JSONObject().put("timestampValue", quando.toString()))))
                .put("orderBy", new JSONArray().put(new JSONObject().put("field", em))).put("limit", 300);
        JSONArray r = new JSONArray(pede(BANCO + RAIZ + ":runQuery", new JSONObject().put("structuredQuery", q).toString(), true)), l = new JSONArray();
        for (int i = 0; i < r.length(); i++) if (r.getJSONObject(i).has("document")) l.put(r.getJSONObject(i).getJSONObject("document"));
        return l;
    }

    private static void busca() throws IOException, JSONException {
        Instant cedo = Instant.now().minus(HORAS, ChronoUnit.HOURS), desde = Instant.parse(pasta().getString("desde", "2000-01-01T00:00:00Z"));
        JSONArray l = procura("GREATER_THAN", desde.isBefore(cedo) ? cedo : desde.minusSeconds(3)); // 3 s de folga: dois envios quase juntos podem aparecer fora de ordem
        List<Runnable> r = new ArrayList<>();
        for (int i = 0; i < l.length(); i++) try {
            JSONObject f = l.getJSONObject(i).getJSONObject("fields");
            Instant em = Instant.parse(f.getJSONObject("em").getString("timestampValue"));
            if (em.isAfter(desde)) desde = em;
            if (l.getJSONObject(i).getString("name").endsWith("/ajustes")) { String t = f.getJSONObject("nome").getString("stringValue"); r.add(() -> Ajustes.recebeTrava(c, t.equals("-") ? "" : t)); continue; }
            if (f.has("abertas")) { int n = Integer.parseInt(f.getJSONObject("abertas").getString("integerValue")); r.add(() -> Memoria.movimentoDaRede(c, n, LocalDateTime.ofInstant(em, Ajustes.BRASILIA))); continue; }
            String mesa = f.getJSONObject("mesa").getString("stringValue"), nome = f.getJSONObject("nome").getString("stringValue");
            LocalDateTime hora = LocalDateTime.parse(f.getJSONObject("hora").getString("stringValue"));
            int base = Integer.parseInt(f.getJSONObject("base").getString("integerValue"));
            String id = l.getJSONObject(i).getString("name");
            id = id.substring(id.lastIndexOf('/') + 1);
            int vez = base / VEZ, k = id.indexOf('_');
            String de = k > 0 && (vez > 0 || mesa.endsWith("?")) ? id.substring(0, k) : mesa;
            r.add(() -> { if (Memoria.daRede(c, de, mesa, nome, hora, base % VEZ, vez)) { recebeu++; recebeuEm = Memoria.agora(); } });
        } catch (JSONException | RuntimeException e) { /* registro estranho: pula */ }
        pasta().edit().putString("desde", desde.toString()).apply();
        if (!r.isEmpty()) tela.post(() -> { for (Runnable x : r) x.run(); });
    }

    /** Uma vez por dia, apaga o que passou de 30 dias. */
    private static void limpa() throws IOException, JSONException {
        String hoje = LocalDate.now(Ajustes.BRASILIA).toString();
        if (hoje.equals(pasta().getString("limpou", ""))) return;
        JSONArray l = procura("LESS_THAN", Instant.now().minus(DIAS, ChronoUnit.DAYS).minus(1, ChronoUnit.HOURS)), w = new JSONArray();
        for (int i = 0; i < l.length(); i++) w.put(new JSONObject().put("delete", l.getJSONObject(i).getString("name")));
        if (w.length() > 0) pede(BANCO + RAIZ + ":commit", new JSONObject().put("writes", w).toString(), true);
        pasta().edit().putString("limpou", hoje).apply();
    }

    private static final Runnable volta = new Runnable() {
        @Override public void run() {
            fundo.removeCallbacks(this);
            if (!junto(c)) return;
            boolean acordado = c.getSystemService(PowerManager.class).isInteractive();
            if (acordado || fila().length() > 0) try {
                rodadas++;
                confereToken();
                Falha ruim = null;
                try { enviaFila(); erroEnvio = ""; } catch (Falha e) { ruim = e; erroEnvio = "O envio foi recusado (erro " + e.codigo + ")."; } // não conseguir mandar não impede de receber
                if (acordado) { busca(); limpa(); }
                if (ruim != null) throw ruim;
                if (Ajustes.de(c).getBoolean("travaMinha", false) && (travaEm == 0 || SystemClock.elapsedRealtime() - travaEm > 1800000)) trava(Ajustes.trava(c)); // a busca só olha 4 h para trás: repete para quem estava desligado
                contato = SystemClock.elapsedRealtime();
                problema = "";
                falhas = 0;
                espera = passo();
            } catch (Falha e) {
                if (e.codigo == 401) token = "";
                problema = !junto(c) ? "" : e.codigo == 403 ? "O banco ainda não liberou os pratos: falta publicar as regras no Firebase." : e.codigo == 429 ? "O limite grátis de hoje acabou. Por enquanto, só os pedidos deste tablet." : "O banco respondeu com erro " + e.codigo + ". Tentando de novo.";
                espera = e.codigo == 429 ? 600000 : Math.min(Math.max(espera, PASSO) * 2, 120000);
            } catch (IOException | JSONException | RuntimeException e) { // nada daqui pode derrubar o relógio
                if (falhas++ == 0) falhaEm = SystemClock.elapsedRealtime();
                perdidas++;
                motivo = porque(e);
                espera = falhas > 3 ? PASSO : 1500 << falhas; // 3, 6 e 12 s: um tropeço do Wi-Fi não deixa o tablet um minuto parado
            }
            String s = estado(c);
            if (!s.equals(dito)) { dito = s; String d = "rede: " + s + (falhas > 0 ? " " + motivo : ""); Diario.poe(c, d); android.util.Log.i("RELOGIO", d); avisa(); }
            fundo.postDelayed(this, espera);
        }
    };

    /** Uma conexão velha costuma cair na primeira tentativa depois que o Wi-Fi oscila: tenta de novo na hora. Repetir é seguro, porque o registro tem nome fixo. */
    private static String pede(String url, String corpo, boolean comToken) throws IOException {
        try { return pedeUma(url, corpo, comToken, 7000); } // a velha não dá sinal de que morreu: espera pouco por ela
        catch (Falha e) { throw e; }
        catch (IOException e) { return pedeUma(url, corpo, comToken, 15000); }
    }
    private static String pedeUma(String url, String corpo, boolean comToken, int prazo) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(Math.min(prazo, 10000));
            h.setReadTimeout(prazo);
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json");
            if (comToken) h.setRequestProperty("Authorization", "Bearer " + token);
            try (OutputStream o = h.getOutputStream()) { o.write(corpo.getBytes(StandardCharsets.UTF_8)); }
            int cod = h.getResponseCode();
            String r = "";
            try (InputStream i = cod < 400 ? h.getInputStream() : h.getErrorStream()) { if (i != null) { Scanner s = new Scanner(i, "UTF-8").useDelimiter("\\A"); r = s.hasNext() ? s.next() : ""; } }
            if (cod >= 400) {
                String m = "erro " + cod;
                try { m = new JSONObject(r).getJSONObject("error").getString("message"); } catch (JSONException e) { /* fica o número */ }
                throw new Falha(cod, m);
            }
            return r;
        } finally { h.disconnect(); }
    }
}
