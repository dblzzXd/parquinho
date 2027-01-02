package app.amado.relogio;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/** A lista de pratos dentro do aplicativo. Nos tablets dos garçons é só aqui que ela aparece; no do gerente, aqui e por cima dos outros aplicativos. */
public class MainActivity extends Activity {
    private static MainActivity aberta;
    private Painel painel;

    /** Chegou prato, mudou o minuto ou a conexão. */
    static void atualiza() { if (aberta != null) aberta.painel.mostraSalao(); }

    private int dp(int v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ajustes.migra(this);
        painel = new Painel(this, () -> startActivity(new Intent(this, TelaAjustes.class)));
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(Color.BLACK);
        f.addView(painel.vista(), new FrameLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels, dp(760)), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL));
        setContentView(f);
        if (b == null && (!Leitor.ligado(this) || Ajustes.app(this).isEmpty())) startActivity(new Intent(this, TelaAjustes.class)); // ainda falta preparar este tablet
    }

    @Override protected void onResume() {
        super.onResume();
        aberta = this;
        painel.vista().setPadding(0, dp(Ajustes.flutua(this) ? 76 : 20), 0, 0); // em cima fica o relógio, se houver
        Servico.liga(this);
        Rede.aoMudar = MainActivity::atualiza;
        Rede.abriu(true);
        painel.mostraSalao();
    }

    @Override protected void onPause() {
        aberta = null;
        Rede.aoMudar = null;
        Rede.abriu(false);
        painel.fecha();
        super.onPause();
    }
}
