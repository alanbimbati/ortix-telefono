package it.ortix.prova.operatore;

import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.telecom.*;
import java.util.ArrayList;

/** adb shell am broadcast -n it.ortix.prova.operatore/.Comandi -a arriva|riaggancia --es numero 333… [--es linea A] */
public class Comandi extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String numero = i.getStringExtra("numero");
        if ("arriva".equals(i.getAction())) {
            PhoneAccountHandle conto = new PhoneAccountHandle(new ComponentName(c, Operatore.class), i.getStringExtra("linea") == null ? "A" : i.getStringExtra("linea"));
            Bundle b = new Bundle(); b.putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, Uri.fromParts("tel", numero, null));
            c.getSystemService(TelecomManager.class).addNewIncomingCall(conto, b);
        } else for (Operatore.Linea l : new ArrayList<>(Operatore.linee)) if (l.getAddress().getSchemeSpecificPart().equals(numero)) {
            Conference g = l.getConference(); if (g != null) g.removeConnection(l);
            l.chiudi(l.getState() == Connection.STATE_RINGING ? DisconnectCause.MISSED : DisconnectCause.REMOTE);
            if (g != null) ((Operatore.Gruppo) g).resto();
        }
    }
}
