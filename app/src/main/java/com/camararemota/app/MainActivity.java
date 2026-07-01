package com.camararemota.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.camararemota.app.databinding.ActivityMainBinding;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding b;
    private Prefs prefs;
    private static final int REQ_PERMS = 100;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        prefs = new Prefs(this);

        // Restaurar ultimo estado
        b.roomInput.setText(prefs.lastRoom());
        if ("server".equals(prefs.lastRole())) b.radioServer.setChecked(true);
        else b.radioClient.setChecked(true);

        b.connectBtn.setOnClickListener(v -> onConnect());
        b.settingsBtn.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        b.diagnosticBtn.setOnClickListener(v ->
                startActivity(new Intent(this, DiagnosticActivity.class)));
    }

    private void onConnect() {
        String room = b.roomInput.getText() != null ? b.roomInput.getText().toString().trim() : "";
        if (TextUtils.isEmpty(room)) {
            Toast.makeText(this, "Escribe un código de emparejamiento (igual en ambos celulares)", Toast.LENGTH_LONG).show();
            return;
        }
        boolean isServer = b.radioServer.isChecked();
        prefs.setLastRoom(room);
        prefs.setLastRole(isServer ? "server" : "client");

        if (!hasPermissions(isServer)) {
            requestPermissions(isServer);
            return;
        }
        launchStream(room, isServer);
    }

    private void launchStream(String room, boolean isServer) {
        Intent i = new Intent(this, StreamActivity.class);
        i.putExtra("room", room);
        i.putExtra("isServer", isServer);
        startActivity(i);
    }

    private boolean hasPermissions(boolean isServer) {
        for (String p : neededPermissions(isServer)) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private List<String> neededPermissions(boolean isServer) {
        List<String> perms = new ArrayList<>();
        if (isServer) {
            perms.add(Manifest.permission.CAMERA);
            perms.add(Manifest.permission.RECORD_AUDIO);
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        } else {
            // cliente: ubicacion para inyectar mock
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        return perms;
    }

    private void requestPermissions(boolean isServer) {
        List<String> perms = neededPermissions(isServer);
        ActivityCompat.requestPermissions(this, perms.toArray(new String[0]), REQ_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMS) {
            boolean isServer = b.radioServer.isChecked();
            boolean essentialGranted = true;
            for (int i = 0; i < permissions.length; i++) {
                boolean isNotif = Manifest.permission.POST_NOTIFICATIONS.equals(permissions[i]);
                if (!isNotif && grantResults[i] != PackageManager.PERMISSION_GRANTED) {
                    essentialGranted = false;
                }
            }
            if (essentialGranted) {
                String room = b.roomInput.getText().toString().trim();
                launchStream(room, isServer);
            } else {
                Toast.makeText(this, "Faltan permisos. Ábrelos en Diagnóstico y permisos.",
                        Toast.LENGTH_LONG).show();
            }
        }
    }
}
