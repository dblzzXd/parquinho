package app.amado.relogio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Tablet reiniciou ou o app foi atualizado: o relógio volta sozinho. */
public class LigouReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        try { Servico.liga(c); } catch (RuntimeException e) { /* o sistema barrou: volta ao abrir o app */ }
    }
}
