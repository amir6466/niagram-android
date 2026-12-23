package org.telegram.messenger.voip;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Created by grishka on 28.07.17.
 */

public class VoIPActionsReceiver extends BroadcastReceiver {
	@Override
	public void onReceive(Context context, Intent intent) {

        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
            if (!(intent!=null && (org.telegram.messenger.NiagramRestrictedBackground.accept(intent,intent.getIntExtra("nr_account",org.telegram.messenger.UserConfig.selectedAccount))!=null || (context.getPackageName()+".HIDE_CALL").equals(intent.getAction())))) { return; }

		if (!intent.hasExtra("group_call_invite_msg_id") && VoIPService.getSharedInstance() != null) {
			if(!VoIPService.getSharedInstance().niagramAcceptIntent(intent))return;
            VoIPService.getSharedInstance().handleNotificationAction(intent);
		} else {
			if(!intent.hasExtra("group_call_invite_msg_id")&&!VoIPPreNotificationService.niagramAcceptIntent(intent))return;
            if(intent.hasExtra("group_call_invite_msg_id") && !VoIPGroupNotification.niagramAcceptIntent(intent))return;
            final String packageName = context.getPackageName();
			if ((packageName + ".END_CALL").equals(intent.getAction())) {
				if (intent.hasExtra("group_call_invite_msg_id")) {
					VoIPGroupNotification.decline(context, intent.getIntExtra("currentAccount", 0), intent.getIntExtra("group_call_invite_msg_id", 0));
				} else {
					VoIPPreNotificationService.decline(context, VoIPService.DISCARD_REASON_HANGUP);
				}
			} else if ((packageName + ".DECLINE_CALL").equals(intent.getAction())) {
				if (intent.hasExtra("group_call_invite_msg_id")) {
					VoIPGroupNotification.decline(context, intent.getIntExtra("currentAccount", 0), intent.getIntExtra("group_call_invite_msg_id", 0));
				} else {
					VoIPPreNotificationService.decline(context, VoIPService.DISCARD_REASON_LINE_BUSY);
				}
			} else if ((packageName + ".ANSWER_CALL").equals(intent.getAction())) {
				if (intent.hasExtra("group_call_invite_msg_id")) {
					VoIPGroupNotification.answer(context, intent.getIntExtra("currentAccount", 0), intent.getIntExtra("group_call_invite_msg_id", 0));
				} else {
					VoIPPreNotificationService.answer(context);
				}
			} else if ((packageName + ".HIDE_CALL").equals(intent.getAction())) {
				if (intent.hasExtra("group_call_invite_msg_id")) {
					VoIPGroupNotification.hide(context, intent.getIntExtra("currentAccount", 0), intent.getIntExtra("group_call_invite_msg_id", 0));
				} else {
					VoIPPreNotificationService.dismiss(context, false);
				}
			}
		}
	
        }
    }
}
