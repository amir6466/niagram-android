package org.telegram.messenger.voip;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Build;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.DragAndDropPermissions;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_phone;
import org.telegram.ui.Components.voip.VoIPHelper;
import org.telegram.ui.GroupCallSheet;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.VoIPFragment;

import java.util.ArrayList;
import java.util.HashSet;

public class VoIPGroupNotification {

    public static final class State implements VoIPServiceState {

        private final int currentAccount;
        public final long dialogId;
        public final long call_id;
        public final int msg_id;
        private final TLRPC.InputGroupCall inputGroupCall;
        private final boolean video;
        private final TLRPC.GroupCall groupCall;
        private final ArrayList<TLRPC.GroupCallParticipant> participants;
        private boolean destroyed;
        private final org.telegram.messenger.NiagramRestrictedBackground.Lease niagramLease;
        private final String niagramGeneration = java.util.UUID.randomUUID().toString();

        public State(int currentAccount, long dialogId, long call_id, int msg_id, boolean video, TLRPC.GroupCall groupCall, ArrayList<TLRPC.GroupCallParticipant> participants) {
            this(currentAccount, dialogId, call_id, msg_id, video, groupCall, participants, org.telegram.messenger.NiagramRestrictedBackground.captureFull(currentAccount));
        }
        private State(int currentAccount, long dialogId, long call_id, int msg_id, boolean video, TLRPC.GroupCall groupCall, ArrayList<TLRPC.GroupCallParticipant> participants, org.telegram.messenger.NiagramRestrictedBackground.Lease lease) {
            this.niagramLease = lease;
            this.currentAccount = currentAccount;
            this.dialogId = dialogId;
            this.call_id = call_id;
            this.msg_id = msg_id;
            this.inputGroupCall = new TLRPC.TL_inputGroupCallInviteMessage();
            this.inputGroupCall.msg_id = msg_id;
            this.groupCall = groupCall;
            this.participants = participants;
            this.video = video;
        }

        @Override
        public TLRPC.User getUser() {
            synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
                if (org.telegram.messenger.NiagramRestrictedAccess.featureActive() && !niagramCurrent(this, currentAccount, msg_id)) return null;
            return MessagesController.getInstance(currentAccount).getUser(dialogId);
        
            }
        }

        @Override
        public boolean isOutgoing() {
            return false;
        }

        @Override
        public int getCallState() {
            return destroyed ? VoIPService.STATE_ENDED : VoIPService.STATE_WAITING_INCOMING;
        }

        @Override
        public TL_phone.PhoneCall getPrivateCall() {
            return null;
        }

        @Override
        public boolean isCallingVideo() {
            return video;
        }

        @Override
        public void acceptIncomingCall() {
            answer(ApplicationLoader.applicationContext, currentAccount, msg_id, this);
        }

        @Override
        public void declineIncomingCall() {
            decline(ApplicationLoader.applicationContext, currentAccount, msg_id, this);
        }

        @Override
        public void stopRinging() {
            synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
                if (org.telegram.messenger.NiagramRestrictedAccess.featureActive() && !niagramCurrent(this, currentAccount, msg_id)) return;
                VoIPPreNotificationService.stopRinging();
            }
        }

        public void destroy() {
            synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
                if (org.telegram.messenger.NiagramRestrictedAccess.featureActive() && !niagramCurrent(this, currentAccount, msg_id)) { destroyed = true; return; }
            if (destroyed) return;
            destroyed = true;
            if (VoIPFragment.getInstance() != null) {
                VoIPFragment.getInstance().onStateChanged(getCallState());
            }
        
            }
        }

        @Override
        public boolean isConference() {
            return true;
        }

        @Override
        public TLRPC.GroupCall getGroupCall() {
            synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
                if (org.telegram.messenger.NiagramRestrictedAccess.featureActive() && !niagramCurrent(this, currentAccount, msg_id)) return null;
            return groupCall;
        
            }
        }

        @Override
        public ArrayList<TLRPC.GroupCallParticipant> getGroupParticipants() {
            synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
                if (org.telegram.messenger.NiagramRestrictedAccess.featureActive() && !niagramCurrent(this, currentAccount, msg_id)) return new ArrayList<>();
            return participants;
        
            }
        }
    }

    
    private static long niagramRequestGeneration;
    private static boolean niagramCurrent(State expected, int account, int mid) {
        return !org.telegram.messenger.NiagramRestrictedAccess.featureActive() || expected != null && currentState == expected && !expected.destroyed
                && expected.currentAccount == account && expected.msg_id == mid && expected.call_id == currentCallId
                && org.telegram.messenger.NiagramRestrictedBackground.currentFull(expected.niagramLease);
    }
    private static Intent niagramStamp(Intent intent, State expected) {
        if (!org.telegram.messenger.NiagramRestrictedAccess.featureActive()) return intent;
        return org.telegram.messenger.NiagramRestrictedBackground.stamp(intent, expected.niagramLease)
                .putExtra("nr_group_call", expected.call_id).putExtra("nr_group_generation", expected.niagramGeneration);
    }
    public static boolean niagramAcceptIntent(Intent intent) {
        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
            if (!org.telegram.messenger.NiagramRestrictedAccess.featureActive()) return true;
            if (intent == null) return false;
            State expected = currentState;
            int account = intent.getIntExtra("nr_account", -1);
            return niagramCurrent(expected, account, intent.getIntExtra("group_call_invite_msg_id", 0))
                    && expected.call_id == intent.getLongExtra("nr_group_call", 0)
                    && expected.niagramGeneration.equals(intent.getStringExtra("nr_group_generation"))
                    && intent.getIntExtra("currentAccount", account) == account
                    && org.telegram.messenger.NiagramRestrictedBackground.accept(intent, account) != null;
        }
    }

    public static long currentCallId;
    public static State currentState;
    private static HashSet<Integer> ignoreCalls;
    private static Runnable missRunnable;
    public static void request(Context context, int account, long dialogId, String names, long call_id, int msg_id, boolean video) {

        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
            if (!(org.telegram.messenger.NiagramRestrictedBackground.full(account))) { return; }

        final org.telegram.messenger.NiagramRestrictedBackground.Lease niagramOrigin=org.telegram.messenger.NiagramRestrictedBackground.captureFull(account);
        if(!org.telegram.messenger.NiagramRestrictedBackground.currentFull(niagramOrigin))return;
        if (Build.VERSION.SDK_INT < 26 || currentCallId == call_id || currentState != null && currentState.call_id == call_id) return;

        if (VoIPService.getSharedInstance() != null) {
            if (currentState != null) {
                hide(context);
            }
            return;
        }
        if (MessagesController.getInstance(account).callRequestsDisabled) return;
        if (ignoreCalls != null && ignoreCalls.contains(msg_id))
            return;

        currentCallId = call_id;
        final long niagramRequest = ++niagramRequestGeneration;
        final TL_phone.getGroupCall req = new TL_phone.getGroupCall();
        req.call = new TLRPC.TL_inputGroupCallInviteMessage();
        req.call.msg_id = msg_id;
        req.limit = 3;
        ConnectionsManager.getInstance(account).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
            synchronized(org.telegram.messenger.NiagramRestrictedAccess.class){
            if(!org.telegram.messenger.NiagramRestrictedBackground.currentFull(niagramOrigin) || (org.telegram.messenger.NiagramRestrictedAccess.featureActive() && (niagramRequest != niagramRequestGeneration || currentCallId != call_id)))return;
            if (res instanceof TL_phone.groupCall) {
                final TL_phone.groupCall r = (TL_phone.groupCall) res;
                MessagesController.getInstance(account).putUsers(r.users, false);
                MessagesController.getInstance(account).putChats(r.chats, false);

                currentState = new State(account, dialogId, call_id, msg_id, video, r.call, r.participants, niagramOrigin);
                showNotification(context, account, call_id, msg_id, dialogId, names);
            } else {
                if (ignoreCalls == null) ignoreCalls = new HashSet<>();
                ignoreCalls.add(msg_id);
            }
            }
        }));
    
        }
    }

    private static void showNotification(Context context, int account, long call_id, int msg_id, long dialogId, String names) {

        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
            if (!(org.telegram.messenger.NiagramRestrictedBackground.full(account))) { return; }

        final State niagramState = currentState;
        if (org.telegram.messenger.NiagramRestrictedAccess.featureActive() && !niagramCurrent(niagramState, account, msg_id)) return;
        if (Build.VERSION.SDK_INT < 26) return;
        final NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);

        final Intent intent = new Intent(context, LaunchActivity.class)
            .setAction("voip")
            .putExtra("group_call_invite_msg_id", msg_id)
            .putExtra("currentAccount", account);
        final Notification.Builder builder = new Notification.Builder(context)
            .setContentTitle(LocaleController.getString(R.string.VoipGroupInCallBranding))
            .setSmallIcon(R.drawable.call)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 0, niagramStamp(intent,niagramState),
                    PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_CANCEL_CURRENT
                )
            );
        SharedPreferences nprefs = MessagesController.getGlobalNotificationsSettings();
        int chanIndex = nprefs.getInt("calls_notification_channel", 0);
        NotificationChannel oldChannel = nm.getNotificationChannel("incoming_calls2" + chanIndex);
        if (oldChannel != null) {
            nm.deleteNotificationChannel(oldChannel.getId());
        }
        oldChannel = nm.getNotificationChannel("incoming_calls3" + chanIndex);
        if (oldChannel != null) {
            nm.deleteNotificationChannel(oldChannel.getId());
        }
        NotificationChannel existingChannel = nm.getNotificationChannel("incoming_calls4" + chanIndex);
        boolean needCreate = true;
        if (existingChannel != null) {
            if (existingChannel.getImportance() < NotificationManager.IMPORTANCE_HIGH || existingChannel.getSound() != null) {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.d("User messed up the notification channel; deleting it and creating a proper one");
                }
                nm.deleteNotificationChannel("incoming_calls4" + chanIndex);
                chanIndex++;
                nprefs.edit().putInt("calls_notification_channel", chanIndex).commit();
            } else {
                needCreate = false;
            }
        }
        if (needCreate) {
            AudioAttributes attrs = new AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setLegacyStreamType(AudioManager.STREAM_RING)
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .build();
            NotificationChannel chan = new NotificationChannel("incoming_calls4" + chanIndex, LocaleController.getString(R.string.IncomingCallsSystemSetting), NotificationManager.IMPORTANCE_HIGH);
            try {
                chan.setSound(null, attrs);
            } catch (Exception e) {
                FileLog.e(e);
            }
            chan.setDescription(LocaleController.getString(R.string.IncomingCallsSystemSettingDescription));
            chan.enableVibration(false);
            chan.enableLights(false);
            chan.setBypassDnd(true);
            try {
                nm.createNotificationChannel(chan);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
        builder.setChannelId("incoming_calls4" + chanIndex);

        final Intent endIntent = new Intent(context, VoIPActionsReceiver.class);
        endIntent.setAction(context.getPackageName() + ".DECLINE_CALL");
        endIntent.putExtra("call_id", call_id);
        endIntent.putExtra("group_call_invite_msg_id", msg_id);
        endIntent.putExtra("currentAccount", account);
        CharSequence endTitle = LocaleController.getString(R.string.VoipDeclineCall);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            endTitle = new SpannableString(endTitle);
            ((SpannableString) endTitle).setSpan(new ForegroundColorSpan(0xFFF44336), 0, endTitle.length(), 0);
        }
        final PendingIntent endPendingIntent =
            PendingIntent.getBroadcast(
                context,
                0, niagramStamp(endIntent,niagramState),
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_CANCEL_CURRENT
            );

        final Intent answerIntent = new Intent(context, VoIPActionsReceiver.class);
        answerIntent.setAction(context.getPackageName() + ".ANSWER_CALL");
        answerIntent.putExtra("call_id", call_id);
        answerIntent.putExtra("group_call_invite_msg_id", msg_id);
        answerIntent.putExtra("currentAccount", account);
        CharSequence answerTitle = LocaleController.getString(R.string.VoipAnswerCall);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            answerTitle = new SpannableString(answerTitle);
            ((SpannableString) answerTitle).setSpan(new ForegroundColorSpan(0xFF00AA00), 0, answerTitle.length(), 0);
        }
        final PendingIntent answerPendingIntent =
            PendingIntent.getActivity(
                context,
                0, niagramStamp(new Intent(context, LaunchActivity.class)
                    .setAction("voip_answer")
                    .putExtra(LaunchActivity.EXTRA_VOIP_ANSWER_TOKEN, LaunchActivity.VOIP_ANSWER_TOKEN)
                    .putExtra("group_call_invite_msg_id", msg_id)
                    .putExtra("currentAccount", account),niagramState),
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_CANCEL_CURRENT
            );

        builder.setPriority(Notification.PRIORITY_MAX);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            builder.setShowWhen(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            builder.setColor(0xff2ca5e0);
            builder.setVibrate(new long[0]);
            builder.setCategory(Notification.CATEGORY_CALL);
            builder.setFullScreenIntent(PendingIntent.getActivity(context, 0, niagramStamp(intent,niagramState), PendingIntent.FLAG_MUTABLE), true);
        }

        final Intent hideIntent = new Intent(ApplicationLoader.applicationContext, VoIPActionsReceiver.class);
        hideIntent.setAction(context.getPackageName() + ".HIDE_CALL");
        hideIntent.putExtra("group_call_invite_msg_id", msg_id);
        hideIntent.putExtra("currentAccount", account);
        final PendingIntent hidePendingIntent =
            PendingIntent.getBroadcast(
                ApplicationLoader.applicationContext,
                0, niagramStamp(hideIntent,niagramState),
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
            );
        builder.setDeleteIntent(hidePendingIntent);

        TLObject obj = MessagesController.getInstance(account).getUserOrChat(dialogId);
        Bitmap avatar = VoIPService.getRoundAvatarBitmap(context, account, obj);
        String personName = !TextUtils.isEmpty(names) ? names : ContactsController.formatName(obj);
        if (TextUtils.isEmpty(personName)) {
            //java.lang.IllegalArgumentException: person must have a non-empty a name
            personName = "___";
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            Person person = new Person.Builder()
                .setName(personName)
                .setIcon(Icon.createWithAdaptiveBitmap(avatar)).build();
            Notification.CallStyle notificationStyle = Notification.CallStyle.forIncomingCall(person, endPendingIntent, answerPendingIntent);
            builder.setStyle(notificationStyle);
        }

        Notification notification = builder.build();

        nm.notify(VoIPService.ID_INCOMING_CALL_PRENOTIFICATION, notification);
        VoIPPreNotificationService.startRinging(context, account, dialogId);

        if (missRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(missRunnable);
        }
        AndroidUtilities.runOnUIThread(missRunnable = () -> decline(context, account, msg_id, niagramState), MessagesController.getInstance(account).callRingTimeout);
    
        }
    }

    public static void open(Context context, int account, int msg_id) {
        open(context, account, msg_id, currentState);
    }

    private static void open(Context context, int account, int msg_id, State expected) {

        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
            if (!(org.telegram.messenger.NiagramRestrictedBackground.full(account))) { return; }
            if (org.telegram.messenger.NiagramRestrictedAccess.featureActive() && !niagramCurrent(expected, account, msg_id)) return;

        if (missRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(missRunnable);
        }
        VoIPPreNotificationService.stopRinging();
        if (currentState == null || currentState.msg_id != msg_id) {
            return;
        }
        final NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.cancel(VoIPService.ID_INCOMING_CALL_PRENOTIFICATION);
        VoIPPreNotificationService.stopRinging();

        Activity activity = AndroidUtilities.findActivity(ApplicationLoader.applicationContext);
        if (activity == null) activity = LaunchActivity.instance;
        if (activity != null) {
            VoIPFragment.show(activity, account);
        }
    
        }
    }

    public static void answer(Context context, int account, int msg_id) {
        answer(context, account, msg_id, currentState);
    }

    private static void answer(Context context, int account, int msg_id, State expected) {

        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
            if (!(org.telegram.messenger.NiagramRestrictedBackground.full(account))) { return; }
            if (org.telegram.messenger.NiagramRestrictedAccess.featureActive() && !niagramCurrent(expected, account, msg_id)) return;

        if (missRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(missRunnable);
        }
        VoIPPreNotificationService.stopRinging();
        if (currentState == null || currentState.msg_id != msg_id) {
            return;
        }
        final TLRPC.GroupCall groupCall = currentState.groupCall;
        final boolean video = currentState.isCallingVideo();
        currentState = null;
        currentCallId = 0;
        final NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.cancel(VoIPService.ID_INCOMING_CALL_PRENOTIFICATION);

        final TLRPC.TL_inputGroupCallInviteMessage call = new TLRPC.TL_inputGroupCallInviteMessage();
        call.msg_id = msg_id;
        VoIPHelper.joinConference(LaunchActivity.instance, account, call, video, groupCall);
    
        }
    }

    public static void decline(Context context, int account, int msg_id) {
        decline(context, account, msg_id, currentState);
    }

    private static void decline(Context context, int account, int msg_id, State expected) {
        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
            if (org.telegram.messenger.NiagramRestrictedAccess.featureActive() && !niagramCurrent(expected, account, msg_id)) return;
        if (missRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(missRunnable);
        }
        currentState = null;
        currentCallId = 0;
        final NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.cancel(VoIPService.ID_INCOMING_CALL_PRENOTIFICATION);
        VoIPPreNotificationService.stopRinging();

        final TL_phone.declineConferenceCallInvite req = new TL_phone.declineConferenceCallInvite();
        req.msg_id = msg_id;
        final org.telegram.messenger.NiagramRestrictedBackground.Lease niagramOrigin = expected == null ? null : expected.niagramLease;
        ConnectionsManager.getInstance(account).sendRequest(req, (res, err) -> {
            synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
                if (org.telegram.messenger.NiagramRestrictedAccess.featureActive() && !org.telegram.messenger.NiagramRestrictedBackground.currentFull(niagramOrigin)) return;
            if (res instanceof TLRPC.Updates) {
                MessagesController.getInstance(account).processUpdates((TLRPC.Updates) res, false);
            }
            }
        });

        if (VoIPFragment.getInstance() != null) {
            VoIPFragment.getInstance().finish();
        }
    
        }
    }

    public static void hide(Context context) {
        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
        if (currentState == null) return;
        hide(context, currentState.currentAccount, currentState.msg_id);
    
        }
    }
    public static void hide(Context context, int currentAccount, int msg_id) {
        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
        if (currentState == null || currentState.currentAccount != currentAccount || currentState.msg_id != msg_id) {
            return;
        }
        if (missRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(missRunnable);
        }
        currentState = null;
        currentCallId = 0;
        final NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.cancel(VoIPService.ID_INCOMING_CALL_PRENOTIFICATION);
        VoIPPreNotificationService.stopRinging();

        if (VoIPFragment.getInstance() != null) {
            VoIPFragment.getInstance().finish();
        }
    
        }
    }
    public static void hideByCallId(Context context, int currentAccount, long call_id) {
        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
        if (currentState == null || currentState.currentAccount != currentAccount || currentState.call_id != call_id) {
            return;
        }
        if (missRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(missRunnable);
        }
        currentState = null;
        currentCallId = 0;
        final NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.cancel(VoIPService.ID_INCOMING_CALL_PRENOTIFICATION);
        VoIPPreNotificationService.stopRinging();

        if (VoIPFragment.getInstance() != null) {
            VoIPFragment.getInstance().finish();
        }
    
        }
    }

}
