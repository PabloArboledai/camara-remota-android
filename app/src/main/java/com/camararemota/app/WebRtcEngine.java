package com.camararemota.app;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;
import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraEnumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpReceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.SurfaceViewRenderer;
import org.webrtc.VideoCapturer;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;

import java.util.ArrayList;
import java.util.List;

/**
 * Encapsula toda la logica WebRTC: crea la PeerConnection, captura la camara (en el servidor),
 * negocia SDP/ICE a traves del SignalingClient y entrega los tracks remotos para renderizar.
 */
public class WebRtcEngine {

    public interface Events {
        void onLocalTrack(VideoTrack track);
        void onRemoteTrack(VideoTrack track);
        void onConnected();
        void onDisconnected();
    }

    private static final String TAG = "WebRtcEngine";

    private final Context ctx;
    private final boolean isServer; // servidor = el que tiene camara y la envia
    private final int quality;
    private final SignalingClient signaling;
    private final Events events;

    private EglBase eglBase;
    private PeerConnectionFactory factory;
    private PeerConnection peerConnection;

    private VideoCapturer videoCapturer;
    private VideoSource videoSource;
    private VideoTrack localVideoTrack;
    private AudioSource audioSource;
    private AudioTrack localAudioTrack;
    private SurfaceTextureHelper surfaceHelper;
    private boolean usingFront = false;

    public WebRtcEngine(Context ctx, boolean isServer, int quality,
                        SignalingClient signaling, Events events) {
        this.ctx = ctx.getApplicationContext();
        this.isServer = isServer;
        this.quality = quality;
        this.signaling = signaling;
        this.events = events;
    }

    public EglBase.Context getEglContext() {
        return eglBase.getEglBaseContext();
    }

    public void init(String turnUrl) {
        eglBase = EglBase.create();

        PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(ctx)
                        .createInitializationOptions());

        DefaultVideoEncoderFactory encoder =
                new DefaultVideoEncoderFactory(eglBase.getEglBaseContext(), true, true);
        DefaultVideoDecoderFactory decoder =
                new DefaultVideoDecoderFactory(eglBase.getEglBaseContext());

        factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(encoder)
                .setVideoDecoderFactory(decoder)
                .createPeerConnectionFactory();

        createPeerConnection(turnUrl);

        if (isServer) {
            startCapture();
        }
    }

    private void createPeerConnection(String turnUrl) {
        List<PeerConnection.IceServer> iceServers = new ArrayList<>();
        iceServers.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());
        // TURN publico gratuito de OpenRelay como respaldo para redes muy restringidas.
        iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
                .setUsername("openrelayproject").setPassword("openrelayproject").createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
                .setUsername("openrelayproject").setPassword("openrelayproject").createIceServer());
        if (turnUrl != null && !turnUrl.isEmpty()) {
            iceServers.add(PeerConnection.IceServer.builder(turnUrl).createIceServer());
        }

        PeerConnection.RTCConfiguration config = new PeerConnection.RTCConfiguration(iceServers);
        config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        config.continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY;
        config.bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE;
        config.rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE;

        peerConnection = factory.createPeerConnection(config, new PeerConnection.Observer() {
            @Override public void onIceCandidate(IceCandidate c) {
                try {
                    JSONObject msg = new JSONObject();
                    msg.put("type", "candidate");
                    msg.put("sdp", c.sdp);
                    msg.put("sdpMid", c.sdpMid);
                    msg.put("sdpMLineIndex", c.sdpMLineIndex);
                    signaling.send(msg);
                } catch (Exception e) { Log.e(TAG, "candidate", e); }
            }

            @Override public void onAddTrack(RtpReceiver receiver, MediaStream[] streams) {
                if (receiver.track() instanceof VideoTrack) {
                    VideoTrack remote = (VideoTrack) receiver.track();
                    events.onRemoteTrack(remote);
                }
            }

            @Override public void onConnectionChange(PeerConnection.PeerConnectionState newState) {
                if (newState == PeerConnection.PeerConnectionState.CONNECTED) {
                    events.onConnected();
                } else if (newState == PeerConnection.PeerConnectionState.DISCONNECTED
                        || newState == PeerConnection.PeerConnectionState.FAILED) {
                    events.onDisconnected();
                }
            }

            @Override public void onSignalingChange(PeerConnection.SignalingState s) {}
            @Override public void onIceConnectionChange(PeerConnection.IceConnectionState s) {}
            @Override public void onIceConnectionReceivingChange(boolean b) {}
            @Override public void onIceGatheringChange(PeerConnection.IceGatheringState s) {}
            @Override public void onIceCandidatesRemoved(IceCandidate[] c) {}
            @Override public void onAddStream(MediaStream s) {}
            @Override public void onRemoveStream(MediaStream s) {}
            @Override public void onDataChannel(org.webrtc.DataChannel d) {}
            @Override public void onRenegotiationNeeded() {}
        });
    }

    private void startCapture() {
        CameraEnumerator enumerator = new Camera2Enumerator(ctx);
        videoCapturer = createCapturer(enumerator, false); // trasera por defecto
        if (videoCapturer == null) {
            videoCapturer = createCapturer(enumerator, true);
            usingFront = true;
        }
        if (videoCapturer == null) {
            Log.e(TAG, "No se encontro camara");
            return;
        }

        surfaceHelper = SurfaceTextureHelper.create("CaptureThread", eglBase.getEglBaseContext());
        videoSource = factory.createVideoSource(false);
        videoCapturer.initialize(surfaceHelper, ctx, videoSource.getCapturerObserver());

        int width, height, fps = 30;
        switch (quality) {
            case 1080: width = 1920; height = 1080; break;
            case 480:  width = 640;  height = 480;  break;
            default:   width = 1280; height = 720;  break;
        }
        videoCapturer.startCapture(width, height, fps);

        localVideoTrack = factory.createVideoTrack("video0", videoSource);
        localVideoTrack.setEnabled(true);

        MediaConstraints audioConstraints = new MediaConstraints();
        audioSource = factory.createAudioSource(audioConstraints);
        localAudioTrack = factory.createAudioTrack("audio0", audioSource);

        List<String> stream = new ArrayList<>();
        stream.add("stream0");
        peerConnection.addTrack(localVideoTrack, stream);
        peerConnection.addTrack(localAudioTrack, stream);

        events.onLocalTrack(localVideoTrack);
    }

    private VideoCapturer createCapturer(CameraEnumerator enumerator, boolean front) {
        for (String name : enumerator.getDeviceNames()) {
            if (front == enumerator.isFrontFacing(name)) {
                VideoCapturer c = enumerator.createCapturer(name, null);
                if (c != null) return c;
            }
        }
        return null;
    }

    public void switchCamera() {
        if (videoCapturer instanceof CameraVideoCapturer) {
            ((CameraVideoCapturer) videoCapturer).switchCamera(null);
            usingFront = !usingFront;
        }
    }

    /** El cliente inicia la negociacion creando una oferta. El servidor responde. */
    public void createOffer() {
        MediaConstraints constraints = offerConstraints();
        peerConnection.createOffer(new SimpleSdpObserver() {
            @Override public void onCreateSuccess(SessionDescription sdp) {
                peerConnection.setLocalDescription(new SimpleSdpObserver(), sdp);
                sendSdp("offer", sdp);
            }
        }, constraints);
    }

    public void onRemoteOffer(String sdp) {
        peerConnection.setRemoteDescription(new SimpleSdpObserver(),
                new SessionDescription(SessionDescription.Type.OFFER, sdp));
        peerConnection.createAnswer(new SimpleSdpObserver() {
            @Override public void onCreateSuccess(SessionDescription answer) {
                peerConnection.setLocalDescription(new SimpleSdpObserver(), answer);
                sendSdp("answer", answer);
            }
        }, offerConstraints());
    }

    public void onRemoteAnswer(String sdp) {
        peerConnection.setRemoteDescription(new SimpleSdpObserver(),
                new SessionDescription(SessionDescription.Type.ANSWER, sdp));
    }

    public void onRemoteCandidate(String sdp, String mid, int index) {
        peerConnection.addIceCandidate(new IceCandidate(mid, index, sdp));
    }

    private MediaConstraints offerConstraints() {
        MediaConstraints c = new MediaConstraints();
        c.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"));
        c.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"));
        return c;
    }

    private void sendSdp(String type, SessionDescription sdp) {
        try {
            JSONObject msg = new JSONObject();
            msg.put("type", type);
            msg.put("sdp", sdp.description);
            signaling.send(msg);
        } catch (Exception e) { Log.e(TAG, "sendSdp", e); }
    }

    public void initRenderer(SurfaceViewRenderer view) {
        view.init(eglBase.getEglBaseContext(), null);
        view.setEnableHardwareScaler(true);
        view.setMirror(false);
    }

    public void dispose() {
        try {
            if (videoCapturer != null) { videoCapturer.stopCapture(); videoCapturer.dispose(); }
        } catch (Exception ignored) {}
        if (videoSource != null) videoSource.dispose();
        if (audioSource != null) audioSource.dispose();
        if (surfaceHelper != null) surfaceHelper.dispose();
        if (peerConnection != null) peerConnection.dispose();
        if (factory != null) factory.dispose();
        if (eglBase != null) eglBase.release();
    }

    /** SdpObserver con metodos vacios para no repetir codigo. */
    static class SimpleSdpObserver implements SdpObserver {
        @Override public void onCreateSuccess(SessionDescription sessionDescription) {}
        @Override public void onSetSuccess() {}
        @Override public void onCreateFailure(String s) { Log.e(TAG, "createFailure " + s); }
        @Override public void onSetFailure(String s) { Log.e(TAG, "setFailure " + s); }
    }
}
