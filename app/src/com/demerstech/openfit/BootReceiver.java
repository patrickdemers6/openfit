package com.demerstech.openfit;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(action);
        boolean replaced = Intent.ACTION_PACKAGE_REPLACED.equals(action);
        if (replaced) {
            String pkg = intent.getData() != null ? intent.getData().getSchemeSpecificPart() : null;
            if (pkg != null && !context.getPackageName().equals(pkg)) return;
        }
        if (!boot && !replaced) return;
        Log.d("openFit", action + " -> starting OpenFitGuardService");
        try {
            context.startService(new Intent(context, OpenFitGuardService.class));
        } catch (Exception e) {
            Log.w("openFit", "Failed to start guard service: " + e.getMessage());
        }
        if (replaced) {
            try {
                Intent launch = new Intent(context, MainActivity.class);
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                launch.putExtra(OpenFitGuardService.EXTRA_SHOW_SELECTOR, true);
                context.startActivity(launch);
            } catch (Exception e) {
                Log.w("openFit", "Failed to reopen openFit after update: " + e.getMessage());
            }
        }
    }
}
