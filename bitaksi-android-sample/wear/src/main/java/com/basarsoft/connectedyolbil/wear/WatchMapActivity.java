package com.basarsoft.connectedyolbil.wear;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.basarsoft.yolbil.auth.GatewayTokenManager;
import com.basarsoft.yolbil.auth.GatewayTokenType;
import com.basarsoft.yolbil.core.MapPos;
import com.basarsoft.yolbil.datasources.HTTPTileDataSource;
import com.basarsoft.yolbil.datasources.MergedMBVTTileDataSource;
import com.basarsoft.yolbil.layers.VectorTileLayer;
import com.basarsoft.yolbil.styles.CompiledStyleSet;
import com.basarsoft.yolbil.ui.MapView;
import com.basarsoft.yolbil.utils.AssetUtils;
import com.basarsoft.yolbil.utils.ZippedAssetPackage;
import com.basarsoft.yolbil.vectortiles.MBVectorTileDecoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Minimal foreground Wear OS map using Connected's SDK and vector style. */
public class WatchMapActivity extends Activity {
    private static final String TAG = "ConnectedWatch";
    // Same guest-token service and tile datasets as Connected BaseSettings.
    private static final String GATEWAY = "https://yn-stage.basarsoft.com.tr";
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private MapView map;
    private TextView status;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout root = new FrameLayout(this);
        map = new MapView(this);
        root.addView(map, new FrameLayout.LayoutParams(-1, -1));
        map.getOptions().setZoomGestures(true);
        map.setTilt(90, 0);
        android.content.SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        map.setFocusPos(map.getOptions().getBaseProjection().fromWgs84(new MapPos(
                Double.longBitsToDouble(prefs.getLong("lon", Double.doubleToLongBits(32.8541))),
                Double.longBitsToDouble(prefs.getLong("lat", Double.doubleToLongBits(39.9208))))), 0);
        map.setZoom(prefs.getFloat("zoom", 15), 0);
        map.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) logCamera("touch");
            return false; // MapView handles pan, pinch and double tap itself.
        });
        status = new TextView(this);
        status.setText("Harita yükleniyor…");
        status.setTextColor(Color.WHITE);
        status.setTextSize(11);
        status.setGravity(Gravity.CENTER);
        status.setBackgroundColor(0xAA202020);
        FrameLayout.LayoutParams label = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        label.topMargin = dp(26);
        root.addView(status, label);
        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        addZoomButton(controls, "−", -1);
        addZoomButton(controls, "+", 1);
        FrameLayout.LayoutParams buttons = new FrameLayout.LayoutParams(-2, dp(44), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        buttons.bottomMargin = dp(24);
        root.addView(controls, buttons);
        setContentView(root);
        loader.execute(() -> {
            try {
                GatewayTokenManager token = GatewayTokenManager.getSharedInstance();
                token.setBaseUrl(GATEWAY);
                token.setGuestTokenEndpoint("/user-service/api/token/guest");
                token.setRefreshTokenEndpoint("/user-service/api/token/refresh");
                token.setTokenType(GatewayTokenType.AUTO_GUEST);
                token.setNetworkTimeouts(5, 10);
                token.setDebugLoggingEnabled(false);
                if (!token.ensureAccessToken()) throw new IllegalStateException("Guest authentication failed");
                HTTPTileDataSource local = new HTTPTileDataSource(0, 15,
                        GATEWAY + "/map-service/tiles/basarmaptiles-2.0.3-mobile/{z}/{x}/{y}.pbf");
                HTTPTileDataSource world = new HTTPTileDataSource(0, 10,
                        GATEWAY + "/map-service/tiles/basarmaptiles-dunya/{zoom}/{x}/{y}.pbf");
                local.setTokenManager(token);
                world.setTokenManager(token);
                CompiledStyleSet style = new CompiledStyleSet(
                        new ZippedAssetPackage(AssetUtils.loadAsset("bluegray_mobil.zip")), "transport_style");
                MBVectorTileDecoder decoder = new MBVectorTileDecoder(style);
                decoder.setStyleParameter("selectedTheme", "light");
                decoder.setStyleParameter("mapDimension", "2d");
                VectorTileLayer layer = new VectorTileLayer(new MergedMBVTTileDataSource(world, local), decoder);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    map.getLayers().add(layer);
                    status.setVisibility(android.view.View.GONE);
                    Log.i(TAG, "Map layer attached");
                });
            } catch (Exception error) {
                Log.e(TAG, "Map initialization failed", error);
                runOnUiThread(() -> {
                    if (!isDestroyed()) status.setText("Harita açılamadı.\nWi-Fi bağlantısını kontrol edin.");
                });
            }
        });
    }

    private void addZoomButton(LinearLayout controls, String title, int delta) {
        Button button = new Button(this);
        button.setText(title);
        button.setTextSize(22);
        button.setContentDescription(delta > 0 ? "Yakınlaştır" : "Uzaklaştır");
        button.setPadding(0, 0, 0, 0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setOnClickListener(view -> {
            map.setZoom(Math.max(3, Math.min(20, map.getZoom() + delta)), 0.2f);
            map.postDelayed(() -> logCamera("zoom"), 300);
        });
        controls.addView(button, new LinearLayout.LayoutParams(dp(44), dp(44)));
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void logCamera(String action) {
        MapPos pos = map.getOptions().getBaseProjection().toWgs84(map.getFocusPos());
        Log.i(TAG, action + " lon=" + pos.getX() + " lat=" + pos.getY() + " zoom=" + map.getZoom());
    }
    @Override protected void onResume() {
        super.onResume();
        if (map != null) map.onResume();
        Log.i(TAG, "resumed");
    }
    @Override protected void onPause() {
        if (map != null) {
            MapPos pos = map.getOptions().getBaseProjection().toWgs84(map.getFocusPos());
            getPreferences(MODE_PRIVATE).edit()
                    .putLong("lon", Double.doubleToLongBits(pos.getX()))
                    .putLong("lat", Double.doubleToLongBits(pos.getY()))
                    .putFloat("zoom", map.getZoom()).apply();
            map.onPause();
        }
        super.onPause();
        Log.i(TAG, "paused");
    }
    @Override protected void onDestroy() {
        loader.shutdownNow();
        super.onDestroy();
    }
}
