package org.telegram.messenger.niagram;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
/** Notification Stop runs in the main process, which owns the proxy lease. */
public final class NiagramTorActionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent) {
        if (intent!=null && NiagramTorProtocol.ACTION_STOP.equals(intent.getAction())) NiagramTorController.stop();
    }
}
