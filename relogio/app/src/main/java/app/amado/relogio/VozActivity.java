package app.amado.relogio;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.widget.Toast;
import java.util.List;

/** "Quanto tempo está a mesa 36?": abre o reconhecimento de voz do Google e mostra o relatório da mesa. Não grava nada, e o app não precisa de permissão de microfone. Só aparece se ligado nos ajustes. */
public class VozActivity extends Activity {
    static void abre(Context c) { c.startActivity(new Intent(c, VozActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) return; // girou enquanto ouvia
        String t = getIntent().getStringExtra("texto"); // o teste automático não tem voz
        if (t != null) { ouviu(List.of(t)); return; }
        try {
            startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR").putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5).putExtra(RecognizerIntent.EXTRA_PROMPT, "Diga: quanto tempo está a mesa 36"), 1);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "Este tablet não tem a voz do Google. Use Ver mesa.", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override protected void onActivityResult(int q, int r, Intent i) {
        List<String> l = r == RESULT_OK && i != null ? i.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
        if (l == null || l.isEmpty()) { finish(); return; }
        ouviu(l);
    }

    private void ouviu(List<String> l) {
        String m = Regras.mesaFalada(l);
        if (m.isEmpty()) Toast.makeText(this, "Não entendi a mesa. Ouvi: " + l.get(0), Toast.LENGTH_LONG).show();
        if (Servico.agora != null) Servico.agora.consulta(m);
        finish();
    }
}
