package it.ortix.prova.operatore;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.telecom.*;
import java.util.*;

/** Solo per le prove: linee telefoniche finte che passano dal Telecom vero. Non chiama nessuno. */
public class Operatore extends ConnectionService {
    static final List<Linea> linee = new ArrayList<>();

    static class Linea extends Connection {
        final PhoneAccountHandle conto;
        Linea(PhoneAccountHandle conto, Uri numero) {
            this.conto = conto;
            setAddress(numero, TelecomManager.PRESENTATION_ALLOWED);
            setConnectionCapabilities(CAPABILITY_HOLD | CAPABILITY_SUPPORT_HOLD | CAPABILITY_MUTE | CAPABILITY_RESPOND_VIA_TEXT
                | CAPABILITY_SEPARATE_FROM_CONFERENCE | CAPABILITY_DISCONNECT_FROM_CONFERENCE);
            setAudioModeIsVoip(false);
            linee.add(this);
        }
        void chiudi(int motivo) { setDisconnected(new DisconnectCause(motivo)); linee.remove(this); destroy(); collega(); }
        @Override public void onAnswer() { setActive(); collega(); }
        @Override public void onReject() { chiudi(DisconnectCause.REJECTED); }
        @Override public void onDisconnect() { chiudi(DisconnectCause.LOCAL); }
        @Override public void onHold() { setOnHold(); }
        @Override public void onUnhold() { setActive(); }
        @Override public void onStateChanged(int s) { collega(); }
    }

    static class Gruppo extends Conference {
        Gruppo(PhoneAccountHandle h) {
            super(h);
            setConnectionCapabilities(Connection.CAPABILITY_HOLD | Connection.CAPABILITY_SUPPORT_HOLD | Connection.CAPABILITY_MUTE | Connection.CAPABILITY_MANAGE_CONFERENCE);
        }
        @Override public void onDisconnect() {
            for (Connection c : new ArrayList<>(getConnections())) ((Linea) c).chiudi(DisconnectCause.LOCAL);
            setDisconnected(new DisconnectCause(DisconnectCause.LOCAL)); destroy();
        }
        @Override public void onSeparate(Connection c) { removeConnection(c); c.setActive(); resto(); }
        @Override public void onHold() { setOnHold(); for (Connection c : getConnections()) c.setOnHold(); }
        @Override public void onUnhold() { setActive(); for (Connection c : getConnections()) c.setActive(); }
        @Override public void onConnectionAdded(Connection c) { }
        void resto() {
            if (getConnections().size() > 1) return;
            for (Connection c : new ArrayList<>(getConnections())) removeConnection(c);
            setDisconnected(new DisconnectCause(DisconnectCause.OTHER)); destroy(); collega();
        }
    }

    static void collega() {
        for (Linea a : linee) {
            List<Connection> altre = new ArrayList<>();
            boolean pronta = a.getState() == Connection.STATE_ACTIVE || a.getState() == Connection.STATE_HOLDING;
            if (pronta && a.getConference() == null) for (Linea b : linee)
                if (b != a && b.getConference() == null && (b.getState() == Connection.STATE_ACTIVE || b.getState() == Connection.STATE_HOLDING)) altre.add(b);
            a.setConferenceableConnections(altre);
        }
    }

    @Override public Connection onCreateIncomingConnection(PhoneAccountHandle h, ConnectionRequest r) {
        Linea l = new Linea(h, r.getExtras().getParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS)); l.setRinging(); return l;
    }
    @Override public Connection onCreateOutgoingConnection(PhoneAccountHandle h, ConnectionRequest r) {
        Linea l = new Linea(h, r.getAddress()); l.setDialing();
        new Handler(Looper.getMainLooper()).postDelayed(() -> { if (l.getState() == Connection.STATE_DIALING) l.setActive(); }, 1500);
        return l;
    }
    @Override public void onConference(Connection a, Connection b) {
        Gruppo g = new Gruppo(((Linea) a).conto);
        g.addConnection(a); g.addConnection(b); a.setActive(); b.setActive(); g.setActive(); addConference(g); collega();
    }
}
