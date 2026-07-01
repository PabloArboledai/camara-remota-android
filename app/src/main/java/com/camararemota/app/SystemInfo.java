package com.camararemota.app;

import android.content.Context;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;

/**
 * Utilidades para detectar root, estado de opciones de desarrollador y ubicacion simulada.
 * No realiza ninguna accion peligrosa: solo lee informacion del sistema.
 */
public class SystemInfo {

    /** Detecta si el dispositivo tiene root probando varias rutas comunes de "su" y Magisk. */
    public static boolean isRooted() {
        String[] paths = {
                "/system/app/Superuser.apk",
                "/sbin/su", "/system/bin/su", "/system/xbin/su",
                "/data/local/xbin/su", "/data/local/bin/su",
                "/system/sd/xbin/su", "/system/bin/failsafe/su",
                "/data/local/su", "/su/bin/su",
                "/sbin/.magisk", "/data/adb/magisk", "/data/adb/modules"
        };
        for (String p : paths) {
            if (new File(p).exists()) return true;
        }
        // Intento de ejecutar "which su"
        try {
            Process process = Runtime.getRuntime().exec(new String[]{"which", "su"});
            BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream()));
            String line = in.readLine();
            in.close();
            if (line != null && !line.isEmpty()) return true;
        } catch (Exception ignored) {}
        // Tag de build de test-keys
        String tags = android.os.Build.TAGS;
        return tags != null && tags.contains("test-keys");
    }

    /** Intenta obtener acceso de superusuario ejecutando "su -c id". Solo si el usuario lo autoriza. */
    public static boolean canGetSuperuser() {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"su", "-c", "id"});
            BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String out = in.readLine();
            in.close();
            return out != null && out.contains("uid=0");
        } catch (Exception e) {
            return false;
        } finally {
            if (p != null) p.destroy();
        }
    }

    /** ¿Estan activadas las Opciones de desarrollador? */
    public static boolean isDeveloperOptionsEnabled(Context ctx) {
        try {
            return Settings.Global.getInt(ctx.getContentResolver(),
                    Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1;
        } catch (Exception e) {
            return false;
        }
    }

    /** ¿Esta activada la depuracion USB? */
    public static boolean isAdbEnabled(Context ctx) {
        try {
            return Settings.Global.getInt(ctx.getContentResolver(),
                    Settings.Global.ADB_ENABLED, 0) == 1;
        } catch (Exception e) {
            return false;
        }
    }

    /** ¿Esta seleccionada esta app como app de ubicaciones simuladas? (heuristica) */
    public static boolean isMockLocationAppEnabled(Context ctx) {
        try {
            // En versiones modernas la unica forma fiable es intentar usar el provider.
            // Aqui devolvemos si las opciones de desarrollador estan activas como indicador.
            String mock = Settings.Secure.getString(ctx.getContentResolver(), "mock_location");
            return "1".equals(mock);
        } catch (Exception e) {
            return false;
        }
    }
}
