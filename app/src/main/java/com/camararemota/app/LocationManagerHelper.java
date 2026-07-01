package com.camararemota.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;

/**
 * Gestiona la ubicacion en ambos lados:
 *  - SERVIDOR: escucha el GPS real y lo envia por senalizacion.
 *  - CLIENTE: recibe la ubicacion y, si el usuario lo habilito, la inyecta como
 *    ubicacion simulada para que Google Maps muestre la posicion del otro celular.
 *
 * La inyeccion mock requiere que el usuario seleccione esta app en
 * Opciones de desarrollador > Seleccionar app de ubicacion simulada.
 */
public class LocationManagerHelper {

    private static final String TAG = "LocationHelper";
    private static final String MOCK_PROVIDER = LocationManager.GPS_PROVIDER;

    private final Context ctx;
    private final LocationManager lm;
    private boolean mockEnabled = false;
    private boolean mockRegistered = false;

    public interface LocationSender { void send(JSONObject loc); }

    private android.location.LocationListener realListener;

    public LocationManagerHelper(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.lm = (LocationManager) this.ctx.getSystemService(Context.LOCATION_SERVICE);
    }

    // ----- Lado SERVIDOR: capturar y enviar -----
    @SuppressLint("MissingPermission")
    public void startSendingLocation(final LocationSender sender) {
        try {
            realListener = new android.location.LocationListener() {
                @Override public void onLocationChanged(Location loc) {
                    try {
                        JSONObject msg = new JSONObject();
                        msg.put("type", "location");
                        msg.put("lat", loc.getLatitude());
                        msg.put("lng", loc.getLongitude());
                        msg.put("acc", loc.getAccuracy());
                        msg.put("alt", loc.getAltitude());
                        msg.put("speed", loc.getSpeed());
                        msg.put("bearing", loc.getBearing());
                        sender.send(msg);
                    } catch (Exception e) { Log.e(TAG, "send loc", e); }
                }
                @Override public void onProviderEnabled(String p) {}
                @Override public void onProviderDisabled(String p) {}
                @Override public void onStatusChanged(String p, int s, android.os.Bundle b) {}
            };
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, realListener);
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 1000, 0, realListener);
            }
        } catch (SecurityException e) {
            Log.e(TAG, "Sin permiso de ubicacion", e);
        }
    }

    public void stopSendingLocation() {
        if (realListener != null) {
            try { lm.removeUpdates(realListener); } catch (Exception ignored) {}
            realListener = null;
        }
    }

    // ----- Lado CLIENTE: inyectar como mock -----
    public boolean enableMock() {
        try {
            lm.addTestProvider(MOCK_PROVIDER, false, false, false, false,
                    true, true, true, 1, 1);
            lm.setTestProviderEnabled(MOCK_PROVIDER, true);
            mockRegistered = true;
            mockEnabled = true;
            return true;
        } catch (SecurityException e) {
            // La app no esta seleccionada como app de ubicacion simulada.
            Log.e(TAG, "No autorizado para mock location", e);
            mockEnabled = false;
            return false;
        } catch (Exception e) {
            Log.e(TAG, "enableMock", e);
            return false;
        }
    }

    public void injectMock(JSONObject loc) {
        if (!mockEnabled) return;
        try {
            Location l = new Location(MOCK_PROVIDER);
            l.setLatitude(loc.optDouble("lat"));
            l.setLongitude(loc.optDouble("lng"));
            l.setAccuracy((float) loc.optDouble("acc", 5));
            l.setAltitude(loc.optDouble("alt", 0));
            l.setBearing((float) loc.optDouble("bearing", 0));
            l.setSpeed((float) loc.optDouble("speed", 0));
            l.setTime(System.currentTimeMillis());
            l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            lm.setTestProviderLocation(MOCK_PROVIDER, l);
        } catch (Exception e) {
            Log.e(TAG, "injectMock", e);
        }
    }

    public void disableMock() {
        if (mockRegistered) {
            try {
                lm.setTestProviderEnabled(MOCK_PROVIDER, false);
                lm.removeTestProvider(MOCK_PROVIDER);
            } catch (Exception ignored) {}
            mockRegistered = false;
            mockEnabled = false;
        }
    }
}
