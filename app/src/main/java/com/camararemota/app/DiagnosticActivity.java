package com.camararemota.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.camararemota.app.databinding.ActivityDiagnosticBinding;

public class DiagnosticActivity extends AppCompatActivity {

    private ActivityDiagnosticBinding b;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityDiagnosticBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        renderDiagnostics();

        b.btnPerms.setOnClickListener(v -> openAppDetails());
        b.btnBattery.setOnClickListener(v -> requestIgnoreBattery());
        b.btnAutostart.setOnClickListener(v -> openAutostart());
        b.btnDev.setOnClickListener(v -> openDeveloperOptions());
        b.btnAppInfo.setOnClickListener(v -> openAppDetails());

        b.instructionsText.setText(
                "GUÍA RÁPIDA:\n\n" +
                "• Botón 1: concede Cámara, Micrófono y Ubicación (permite 'Permitir todo el tiempo' para que funcione en segundo plano).\n\n" +
                "• Botón 2: al abrirse, elige 'No optimizar' / 'Sin restricciones' para que el sistema no cierre la app.\n\n" +
                "• Botón 3: abre los ajustes de inicio automático del fabricante (Huawei/Honor: Administrador del teléfono > Inicio de apps > activa 'Cámara Remota' en manual y permite las 3 opciones).\n\n" +
                "• Botón 4: en Opciones de desarrollador busca 'Seleccionar app de ubicación simulada' y elige 'Cámara Remota'. Eso hace que Google Maps muestre la posición del otro celular cuando uses el GPS falso.\n\n" +
                "• Si el teléfono tiene ROOT, la app intentará usar superusuario para mayor estabilidad y, en el cliente, control total. Si no hay root, todo funciona igual salvo el control táctil remoto.");
    }

    @SuppressLint("BatteryLife")
    private void requestIgnoreBattery() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
                toast("La optimización de batería ya está desactivada para esta app.");
                return;
            }
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            // Respaldo: abrir la lista general
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ex) { toast("No se pudo abrir el ajuste de batería."); }
        }
    }

    private void openDeveloperOptions() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)); }
            catch (Exception ex) { toast("Abre manualmente: Ajustes > Sistema > Opciones de desarrollador"); }
        }
    }

    private void openAutostart() {
        // Intentos especificos de fabricantes comunes, con respaldo a info de la app.
        String[][] intents = {
                {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"},
                {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"},
                {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                {"com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"}
        };
        for (String[] c : intents) {
            try {
                Intent i = new Intent();
                i.setClassName(c[0], c[1]);
                startActivity(i);
                return;
            } catch (Exception ignored) {}
        }
        openAppDetails();
        toast("Abre 'Inicio automático' / 'Batería' y permite que la app se ejecute siempre.");
    }

    private void openAppDetails() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) { toast("No se pudo abrir la información de la app."); }
    }

    private void renderDiagnostics() {
        boolean rooted = SystemInfo.isRooted();
        boolean dev = SystemInfo.isDeveloperOptionsEnabled(this);
        boolean adb = SystemInfo.isAdbEnabled(this);

        StringBuilder sb = new StringBuilder();
        sb.append("Modelo: ").append(android.os.Build.MANUFACTURER)
          .append(" ").append(android.os.Build.MODEL).append("\n");
        sb.append("Android: ").append(android.os.Build.VERSION.RELEASE)
          .append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n\n");
        sb.append("Root detectado: ").append(rooted ? "SÍ ✓" : "No").append("\n");
        sb.append("Opciones de desarrollador: ").append(dev ? "Activadas ✓" : "Desactivadas").append("\n");
        sb.append("Depuración USB (ADB): ").append(adb ? "Activada ✓" : "Desactivada").append("\n\n");

        if (rooted) {
            sb.append("» Este celular puede usar funciones de superusuario para máxima estabilidad y control remoto total.\n");
        } else {
            sb.append("» Sin root: la app funciona en modo estándar. Una app no puede rootear el teléfono por sí sola; el root se hace desde PC con el método de cada fabricante.\n");
        }
        if (!dev) {
            sb.append("» Para el GPS falso necesitas activar Opciones de desarrollador (Botón 4).\n");
        }
        b.diagText.setText(sb.toString());
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    @Override protected void onResume() {
        super.onResume();
        renderDiagnostics();
    }
}
