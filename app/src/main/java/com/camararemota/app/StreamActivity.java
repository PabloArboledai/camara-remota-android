package com.camararemota.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.camararemota.app.databinding.ActivityStreamBinding;

import org.json.JSONObject;
import org.webrtc.RendererCommon;
import org.webrtc.VideoTrack;

/**
 * Pantalla de transmision activa. Coordina senalizacion + WebRTC + ubicacion.
 * El SERVIDOR captura camara/GPS y los envia; el CLIENTE los recibe y muestra/inyecta.
 */
public class StreamActivity extends AppCompatActivity implements SignalingClient.Listener {

    private ActivityStreamBinding b;
    private Prefs prefs;
    private boolean isServer;
    private String room;

    private SignalingClient signaling;
    private WebRtcEngine engine;
    private LocationManagerHelper locationHelper;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean negotiated = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityStreamBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        prefs = new Prefs(this);
        isServer = getIntent().getBooleanExtra("isServer", false);
        room = getIntent().getStringExtra("room");

        // Iniciar servicio en primer plano para permanencia
        if (prefs.keepAlive()) {
            Intent svc = new Intent(this, ConnectionService.class);
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                startForegroundService(svc);
            } else {
                startService(svc);
            }
        }

        locationHelper = new LocationManagerHelper(this);

        b.hangupBtn.setOnClickListener(v -> finish());
        b.switchCamBtn.setOnClickListener(v -> { if (engine != null) engine.switchCamera(); });
        b.switchCamBtn.setVisibility(isServer ? android.view.View.VISIBLE : android.view.View.GONE);

        connectSignaling();

        if (isServer) {
            b.infoText.setText("Modo SERVIDOR · Transmitiendo cámara · Sala: " + room);
        } else {
            b.infoText.setText("Modo CLIENTE · Recibiendo cámara · Sala: " + room);
            if (prefs.mockLocation()) {
                boolean ok = locationHelper.enableMock();
                if (!ok) {
                    toast("Para GPS falso: activa esta app como 'app de ubicación simulada' en Opciones de desarrollador");
                }
            }
        }
    }

    private final WebRtcEngine.Events engineEvents = new WebRtcEngine.Events() {
        @Override public void onLocalTrack(VideoTrack track) {
            ui.post(() -> {
                engine.initRenderer(b.localView);
                b.localView.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);
                track.addSink(b.localView);
            });
        }
        @Override public void onRemoteTrack(VideoTrack track) {
            ui.post(() -> {
                engine.initRenderer(b.remoteView);
                b.remoteView.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT);
                track.addSink(b.remoteView);
            });
        }
        @Override public void onConnected() {
            ui.post(() -> b.infoText.setText((isServer ? "SERVIDOR" : "CLIENTE")
                    + " · Conectado · Sala: " + room));
        }
        @Override public void onDisconnected() {
            ui.post(() -> b.infoText.setText("Conexión perdida, reintentando…"));
        }
    };

    private void connectSignaling() {
        String role = isServer ? "server" : "client";
        signaling = new SignalingClient(prefs.signalingUrl(), room, role, this);
        // Reconstruir engine con la senalizacion ya disponible
        engine = new WebRtcEngine(this, isServer, prefs.videoQuality(), signaling, engineEvents);
        engine.init(prefs.turnUrl());
        signaling.connect();
    }

    // ---- Callbacks de senalizacion ----
    @Override public void onConnected() {
        ui.post(() -> b.infoText.setText("Señalización conectada, esperando al otro celular…"));
    }

    @Override public void onPeerJoined() {
        // El cliente inicia la negociacion cuando ambos estan presentes
        if (!isServer && !negotiated) {
            negotiated = true;
            ui.post(() -> engine.createOffer());
        }
        // El servidor empieza a enviar ubicacion
        if (isServer && prefs.shareLocation()) {
            locationHelper.startSendingLocation(loc -> signaling.send(loc));
        }
    }

    @Override public void onPeerLeft() {
        ui.post(() -> b.infoText.setText("El otro celular se desconectó. Esperando…"));
    }

    @Override public void onOffer(String sdp) {
        if (isServer) {
            negotiated = true;
            ui.post(() -> engine.onRemoteOffer(sdp));
            if (prefs.shareLocation()) {
                locationHelper.startSendingLocation(loc -> signaling.send(loc));
            }
        }
    }

    @Override public void onAnswer(String sdp) {
        if (!isServer) ui.post(() -> engine.onRemoteAnswer(sdp));
    }

    @Override public void onCandidate(String sdp, String sdpMid, int sdpMLineIndex) {
        ui.post(() -> engine.onRemoteCandidate(sdp, sdpMid, sdpMLineIndex));
    }

    @Override public void onLocation(JSONObject loc) {
        if (isServer) return;
        ui.post(() -> {
            double lat = loc.optDouble("lat");
            double lng = loc.optDouble("lng");
            b.locationText.setText(String.format("Ubicación del otro celular: %.6f, %.6f", lat, lng));
            if (prefs.mockLocation()) locationHelper.injectMock(loc);
        });
    }

    @Override public void onClosed(String reason) {
        ui.post(() -> {
            b.infoText.setText("Conexión cerrada, reintentando en 3s…");
            ui.postDelayed(this::reconnect, 3000);
        });
    }

    private void reconnect() {
        if (isFinishing()) return;
        try { if (signaling != null) signaling.close(); } catch (Exception ignored) {}
        negotiated = false;
        connectSignaling();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { if (signaling != null) signaling.close(); } catch (Exception ignored) {}
        try { if (engine != null) engine.dispose(); } catch (Exception ignored) {}
        try {
            locationHelper.stopSendingLocation();
            locationHelper.disableMock();
        } catch (Exception ignored) {}
        stopService(new Intent(this, ConnectionService.class));
    }
}
