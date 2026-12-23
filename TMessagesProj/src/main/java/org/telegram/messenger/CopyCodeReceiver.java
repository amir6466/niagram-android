package org.telegram.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class CopyCodeReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        ApplicationLoader.postInitApplication();
        if (intent == null) return;
        NiagramRestrictedBackground.Lease backgroundLease = NiagramRestrictedBackground.accept(intent, intent.getIntExtra("nr_account", UserConfig.selectedAccount));
        if (backgroundLease == null) return;
        String text = intent.getStringExtra("text");
        NiagramRestrictedBackground.publish(backgroundLease, () -> AndroidUtilities.addToClipboard(text));
    }

}
