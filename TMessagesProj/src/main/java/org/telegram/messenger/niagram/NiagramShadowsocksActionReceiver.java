package org.telegram.messenger.niagram;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
/** Private explicit control receiver; the main process owns restoration. */
public final class NiagramShadowsocksActionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        if(intent==null)return;String id=intent.getStringExtra(NiagramShadowsocksProtocol.LEASE);
        if(!NiagramShadowsocksProtocol.ACTION_STOP.equals(intent.getAction())&&!NiagramShadowsocksProtocol.ACTION_TASK_REMOVED.equals(intent.getAction()))return;
        org.telegram.messenger.ApplicationLoader.postInitApplication();
        if(NiagramShadowsocksProtocol.ACTION_STOP.equals(intent.getAction()))NiagramShadowsocksController.stopIfMatches(id);
        else if(NiagramShadowsocksProtocol.ACTION_TASK_REMOVED.equals(intent.getAction()))NiagramShadowsocksController.stopForTaskRemoval(id);
    }
}
