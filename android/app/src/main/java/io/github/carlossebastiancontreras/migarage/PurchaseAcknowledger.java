package io.github.carlossebastiancontreras.migarage;

import android.content.Context;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.browser.trusted.TrustedWebActivityCallbackRemote;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryPurchasesParams;
import com.google.androidbrowserhelper.trusted.ExtraCommandHandler;

/**
 * Google Play refunds a one-time purchase that is not acknowledged within three days.
 * Mi garage has no server, so the app acknowledges its own purchases on the phone.
 *
 * It runs when the app starts and whenever the web app talks to Play Billing (for example
 * right after a purchase, when the page calls listPurchases()). As an ExtraCommandHandler it
 * never claims a command, so the Digital Goods handler registered after it still answers.
 */
public class PurchaseAcknowledger implements ExtraCommandHandler {
    private static final String TAG = "PurchaseAcknowledger";
    private static final long MIN_INTERVAL_MS = 3000;
    private static long sLastRun = 0;

    public static synchronized void run(Context context) {
        long now = System.currentTimeMillis();
        if (now - sLastRun < MIN_INTERVAL_MS) return;
        sLastRun = now;

        final Context app = context.getApplicationContext();
        final BillingClient client = BillingClient.newBuilder(app)
                .setListener((result, purchases) -> { })
                .enablePendingPurchases(
                        PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .build();

        client.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(@NonNull BillingResult setup) {
                if (setup.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                    client.endConnection();
                    return;
                }
                QueryPurchasesParams params = QueryPurchasesParams.newBuilder()
                        .setProductType(BillingClient.ProductType.INAPP).build();
                client.queryPurchasesAsync(params, (result, purchases) -> {
                    int pending = 0;
                    for (Purchase p : purchases) {
                        if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED
                                && !p.isAcknowledged()) {
                            pending++;
                            AcknowledgePurchaseParams ack = AcknowledgePurchaseParams.newBuilder()
                                    .setPurchaseToken(p.getPurchaseToken()).build();
                            client.acknowledgePurchase(ack, r ->
                                    Log.d(TAG, "acknowledge: " + r.getResponseCode()));
                        }
                    }
                    Log.d(TAG, "purchases to acknowledge: " + pending);
                });
            }

            @Override
            public void onBillingServiceDisconnected() { }
        });
    }

    @NonNull
    @Override
    public Bundle handleExtraCommand(Context context, String commandName, Bundle args,
                                     @Nullable TrustedWebActivityCallbackRemote callback) {
        try {
            run(context);
        } catch (RuntimeException e) {
            Log.w(TAG, "could not check purchases", e);
        }
        Bundle result = new Bundle();
        result.putBoolean(EXTRA_COMMAND_SUCCESS, false);
        return result;
    }
}
