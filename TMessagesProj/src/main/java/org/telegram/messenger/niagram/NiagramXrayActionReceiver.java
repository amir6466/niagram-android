package org.telegram.messenger.niagram;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
/** Private explicit control receiver; the main process owns restoration. */
public final class NiagramXrayActionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        if(intent==null)return;String id=intent.getStringExtra(NiagramXrayProtocol.LEASE);
        if(!NiagramXrayProtocol.ACTION_STOP.equals(intent.getAction())&&!NiagramXrayProtocol.ACTION_TASK_REMOVED.equals(intent.getAction()))return;
        org.telegram.messenger.ApplicationLoader.postInitApplication();
        if(NiagramXrayProtocol.ACTION_STOP.equals(intent.getAction()))NiagramXrayController.stopIfMatches(id);
        else if(NiagramXrayProtocol.ACTION_TASK_REMOVED.equals(intent.getAction()))NiagramXrayController.stopForTaskRemoval(id);
    }
}
