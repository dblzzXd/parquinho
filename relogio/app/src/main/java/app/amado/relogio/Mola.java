package app.amado.relogio;

/** Um valor preso a uma mola. Guarda a velocidade: dá para mudar o destino no meio do caminho sem tranco. Java puro. */
final class Mola {
    /** Forma e lugar: passa um pouquinho do ponto e volta. Cor e transparência: direto, sem passar. */
    static final float FORMA = 330, FORMA_FREIO = .82f, COR = 900, COR_FREIO = 1;
    float v, alvo, vel;
    private final float k, freio, perto;

    /** perto: a que distância do alvo já se pode parar. */
    Mola(float v, float k, float freio, float perto) { this.v = alvo = v; this.k = k; this.freio = freio; this.perto = perto; }

    void ja(float x) { v = alvo = x; vel = 0; }

    /** Anda s segundos. Devolve true enquanto ainda se mexe. */
    boolean anda(float s) {
        if (v == alvo && vel == 0) return false;
        float h = Math.min(s, .034f) / 4, w = (float) Math.sqrt(k); // passos curtos: um quadro atrasado não faz a mola disparar
        for (int i = 0; i < 4; i++) { vel += (-k * (v - alvo) - 2 * freio * w * vel) * h; v += vel * h; }
        if (Math.abs(v - alvo) < perto && Math.abs(vel) < perto * 20) { ja(alvo); return false; }
        return true;
    }
}
