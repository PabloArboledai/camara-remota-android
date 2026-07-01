package com.camararemota.app;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

/** Acceso centralizado a la configuracion del usuario. */
public class Prefs {

    // Servidor de senalizacion publico por defecto (desplegado en Manus).
    // URL: https://github.com/PabloArboledai/camara-remota-signaling
    // Puede sobrescribirse desde Configuracion.
    public static final String DEFAULT_SIGNALING = "wss://3000-i0entgegnml1kkc0icpv7-7c08e2f1.us2.manus.computer/api/signal";

    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        sp = PreferenceManager.getDefaultSharedPreferences(ctx.getApplicationContext());
    }

    public boolean wifiOnly() { return sp.getBoolean("wifi_only", false); }

    public String signalingUrl() {
        String u = sp.getString("signaling_url", "");
        if (u == null || u.trim().isEmpty()) return DEFAULT_SIGNALING;
        return u.trim();
    }

    public String turnUrl() {
        String u = sp.getString("turn_url", "");
        return u == null ? "" : u.trim();
    }

    public int videoQuality() {
        try { return Integer.parseInt(sp.getString("video_quality", "720")); }
        catch (Exception e) { return 720; }
    }

    public boolean shareLocation() { return sp.getBoolean("share_location", true); }
    public boolean mockLocation() { return sp.getBoolean("mock_location", false); }
    public boolean autoStart() { return sp.getBoolean("auto_start", true); }
    public boolean keepAlive() { return sp.getBoolean("keep_alive", true); }

    public String lastRoom() { return sp.getString("last_room", ""); }
    public void setLastRoom(String r) { sp.edit().putString("last_room", r).apply(); }

    public String lastRole() { return sp.getString("last_role", "client"); }
    public void setLastRole(String r) { sp.edit().putString("last_role", r).apply(); }
}
