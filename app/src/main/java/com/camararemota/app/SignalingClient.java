package com.camararemota.app;

import android.util.Log;

import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * Cliente WebSocket de senalizacion. Conecta a un servidor sencillo que reenvia
 * mensajes JSON entre los dos peers que comparten el mismo "room".
 *
 * Protocolo de mensajes (JSON):
 *   {"type":"join","room":"<codigo>","role":"server|client"}
 *   {"type":"offer","sdp":"..."}
 *   {"type":"answer","sdp":"..."}
 *   {"type":"candidate","sdp":"...","sdpMid":"...","sdpMLineIndex":N}
 *   {"type":"location","lat":..,"lng":..,"acc":..,"speed":..,"bearing":..}
 *   {"type":"peer-joined"} / {"type":"peer-left"}
 */
public class SignalingClient {

    public interface Listener {
        void onConnected();
        void onPeerJoined();
        void onPeerLeft();
        void onOffer(String sdp);
        void onAnswer(String sdp);
        void onCandidate(String sdp, String sdpMid, int sdpMLineIndex);
        void onLocation(JSONObject loc);
        void onClosed(String reason);
    }

    private static final String TAG = "SignalingClient";
    private final OkHttpClient http;
    private WebSocket ws;
    private final String url;
    private final String room;
    private final String role;
    private final Listener listener;
    private volatile boolean closedByUser = false;

    public SignalingClient(String url, String room, String role, Listener listener) {
        this.url = url;
        this.room = room;
        this.role = role;
        this.listener = listener;
        this.http = new OkHttpClient.Builder()
                .pingInterval(15, TimeUnit.SECONDS)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .build();
    }

    public void connect() {
        Request req = new Request.Builder().url(url).build();
        ws = http.newWebSocket(req, new WebSocketListener() {
            @Override public void onOpen(WebSocket webSocket, Response response) {
                try {
                    JSONObject join = new JSONObject();
                    join.put("type", "join");
                    join.put("room", room);
                    join.put("role", role);
                    webSocket.send(join.toString());
                } catch (Exception e) { Log.e(TAG, "join", e); }
                listener.onConnected();
            }

            @Override public void onMessage(WebSocket webSocket, String text) {
                try {
                    JSONObject msg = new JSONObject(text);
                    String type = msg.optString("type");
                    switch (type) {
                        case "peer-joined": listener.onPeerJoined(); break;
                        case "peer-left":   listener.onPeerLeft();   break;
                        case "offer":       listener.onOffer(msg.optString("sdp")); break;
                        case "answer":      listener.onAnswer(msg.optString("sdp")); break;
                        case "candidate":
                            listener.onCandidate(
                                    msg.optString("sdp"),
                                    msg.optString("sdpMid"),
                                    msg.optInt("sdpMLineIndex"));
                            break;
                        case "location":    listener.onLocation(msg); break;
                        default: break;
                    }
                } catch (Exception e) { Log.e(TAG, "onMessage", e); }
            }

            @Override public void onClosing(WebSocket webSocket, int code, String reason) {
                webSocket.close(1000, null);
            }

            @Override public void onClosed(WebSocket webSocket, int code, String reason) {
                if (!closedByUser) listener.onClosed(reason);
            }

            @Override public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                Log.e(TAG, "ws failure", t);
                if (!closedByUser) listener.onClosed(t.getMessage());
            }
        });
    }

    public void send(JSONObject obj) {
        if (ws != null) ws.send(obj.toString());
    }

    public void close() {
        closedByUser = true;
        if (ws != null) ws.close(1000, "bye");
        http.dispatcher().executorService().shutdown();
    }
}
