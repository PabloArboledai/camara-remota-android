package com.camararemota.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Al encenderse el telefono, si el usuario habilito el reinicio automatico,
 * reabre la app para reconectar la transmision.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            Prefs prefs = new Prefs(context);
            if (prefs.autoStart() && !prefs.lastRoom().isEmpty()) {
                Intent i = new Intent(context, StreamActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                i.putExtra("room", prefs.lastRoom());
                i.putExtra("isServer", "server".equals(prefs.lastRole()));
                try { context.startActivity(i); } catch (Exception ignored) {}
            }
        }
    }
}
