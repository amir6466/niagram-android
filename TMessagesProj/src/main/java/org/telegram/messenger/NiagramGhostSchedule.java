package org.telegram.messenger;

import android.os.Looper;
import android.os.SystemClock;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.QuickAckDelegate;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ChatActivity;

import java.util.Collections;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;

/** Canonical private-message scheduling with native storage, upload and dispatch ownership fences. */
public final class NiagramGhostSchedule {
    private static final String KEY = "niagram_ghost_schedule_03";
    private static final int DELAY = 45;
    private static final int MIN_MARGIN = 10;
    private static final int WHEN_ONLINE = 0x7ffffffe;
    private static final ThreadLocal<Draft> current = new ThreadLocal<>();

    private NiagramGhostSchedule() {}

    public static final class Draft {
        private final int account;
        private final long peer;
        private final long owner;
        private final UserConfig config;
        private final TLRPC.User user;
        private final int login;
        private final long created = SystemClock.elapsedRealtime();
        public final int date;
        private HashMap<String, String> params;
        private TLRPC.Message pending;
        private boolean submitted;

        private Draft(int account, long peer, int date) {
            this.account = account;
            this.peer = peer;
            this.date = date;
            config = UserConfig.getInstance(account);
            user = config.getCurrentUser();
            owner = config.getClientUserId();
            login = config.loginTime;
        }

        private boolean live() {
            long age = SystemClock.elapsedRealtime() - created;
            return age >= 0 && age <= 60_000L && UserConfig.selectedAccount == account
                && UserConfig.getInstance(account) == config && user != null && config.getCurrentUser() == user
                && ownsAccount(account, owner, login) && NiagramPrivacy.shouldSchedule(account,peer);
        }
    }

    static final class Rejected extends RuntimeException {
        private final Draft draft;

        private Rejected(Draft draft) {
            super(null, null, false, false);
            this.draft = draft;
        }
    }

    private static final class Origin {
        final int account, login, id, date;
        final long owner, peer, random;

        Origin(int account, long owner, int login, long peer, int id, long random, int date) {
            this.account = account;
            this.owner = owner;
            this.login = login;
            this.peer = peer;
            this.id = id;
            this.random = random;
            this.date = date;
        }

        String encode() {
            return "3," + account + "," + owner + "," + login + "," + peer + "," + id + "," + random + "," + date;
        }

        boolean matches(int account, TLRPC.Message message) {
            return this.account == account && message != null && id < 0 && random != 0
                && message.id == id && message.random_id == random && message.dialog_id == peer
                && message.date == date && message.out;
        }
    }

    private static Origin origin(HashMap<String, String> params) {
        if (params == null) return null;
        String data = params.get(KEY);
        if (data == null || data.length() > 256) return null;
        String[] fields = data.split(",", -1);
        if (fields.length != 8 || !"3".equals(fields[0])) return null;
        try {
            Origin result = new Origin(Integer.parseInt(fields[1]), Long.parseLong(fields[2]), Integer.parseInt(fields[3]),
                Long.parseLong(fields[4]), Integer.parseInt(fields[5]), Long.parseLong(fields[6]), Integer.parseInt(fields[7]));
            return result.owner > 0 && DialogObject.isUserDialog(result.peer) && result.id < 0 && result.random != 0
                && result.date > 0 && result.date < WHEN_ONLINE ? result : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean ownsAccount(int account, long owner, int login) {
        if (!UserConfig.isValidAccount(account) || owner <= 0) return false;
        UserConfig config = UserConfig.getInstance(account);
        return config.isClientActivated() && config.getCurrentUser() != null
            && config.getClientUserId() == owner && config.loginTime == login;
    }

    private static boolean ready(int account, ConnectionsManager connection, int date) {
        if (NiagramConfig.accountOff(account) || connection.getConnectionState() != ConnectionsManager.ConnectionStateConnected) {
            return false;
        }
        int now = connection.getCurrentTime();
        return now > 0 && now < WHEN_ONLINE && date > 0 && date < WHEN_ONLINE && (long) date - now >= MIN_MARGIN;
    }

    public static Draft prepare(int account, long peer, CharSequence text, int maxLength) {
        if (!UserConfig.isValidAccount(account) || !DialogObject.isUserDialog(peer) || text == null
                || text.length() == 0 || text.length() > maxLength || Looper.myLooper() != Looper.getMainLooper()
                || current.get() != null) return null;
        ConnectionsManager connection = ConnectionsManager.getInstance(account);
        int now = connection.getCurrentTime();
        if (now <= 0 || (long) now + DELAY >= WHEN_ONLINE) return null;
        Draft draft = new Draft(account, peer, now + DELAY);
        return draft.live() && ready(account, connection, draft.date) ? draft : null;
    }

    public static boolean send(Draft draft, BooleanSupplier compose) {
        if (current.get() != null || !draft.live()) return false;
        current.set(draft);
        try {
            return compose.getAsBoolean() && draft.pending != null;
        } catch (Rejected e) {
            if (e.draft != draft) throw e;
            return false;
        } finally {
            current.remove();
        }
    }

    /** Called only at the native text params call belonging to the ordinary composer. */
    public static void mark(Draft draft, SendMessagesHelper.SendMessageParams params) {
        if (draft == null) return;
        if (draft != current.get() || draft.params != null || !draft.live() || params.peer != draft.peer
                || params.scheduleDate != draft.date || params.scheduleRepeatPeriod != 0 || params.message == null
                || params.payStars != 0 || params.mediaWebPage != null || params.replyToStoryItem != null
                || params.sendingStory != null || params.monoForumPeer != 0 || params.suggestionParams != null
                || !ready(draft.account, ConnectionsManager.getInstance(draft.account), draft.date)) {
            throw new Rejected(draft);
        }
        draft.params = params.params == null ? new HashMap<>() : new HashMap<>(params.params);
        draft.params.put(KEY, "pending");
        params.params = draft.params;
    }

    static boolean beforeNativeParams(SendMessagesHelper sender, SendMessagesHelper.SendMessageParams params) {
        int media=beforeMediaParams(sender,params);if(media>=0)return media==1;
        if (params.params == null || !params.params.containsKey(KEY)) return true;
        Draft draft = current.get();
        if (draft != null && draft.params == params.params && params.retryMessageObject == null) {
            if (sender.currentAccount != draft.account || params.peer != draft.peer || params.scheduleDate != draft.date
                    || !draft.live() || !ready(draft.account, sender.getConnectionsManager(), draft.date)) {
                throw new Rejected(draft);
            }
            return true;
        }
        MessageObject retry = params.retryMessageObject;
        if (retry == null) {
            params.params = new HashMap<>(params.params);
            params.params.remove(KEY);
            return true;
        }
        Origin origin = origin(params.params);
        if (origin == null || retry.currentAccount != sender.currentAccount || !origin.matches(sender.currentAccount, retry.messageOwner)
                || !ownsAccount(origin.account, origin.owner, origin.login)) return false;
        if (params.peer != origin.peer || !retry.scheduled || params.scheduleDate != origin.date
                || params.scheduleRepeatPeriod != 0 || !ready(origin.account, sender.getConnectionsManager(), origin.date)) {
            TLRPC.Message message = retry.messageOwner;
            AndroidUtilities.runOnUIThread(() -> {
                if (retry.messageOwner == message && origin.matches(sender.currentAccount, message)
                        && ownsAccount(origin.account, origin.owner, origin.login)) {
                    sender.getMessagesStorage().markMessageAsSendError(message, ChatActivity.MODE_SCHEDULED);
                    message.send_state = MessageObject.MESSAGE_SEND_STATE_SEND_ERROR;
                    sender.getNotificationCenter().postNotificationName(NotificationCenter.messageSendError, message.id);
                    sender.processSentMessage(message.id);
                    sender.removeFromSendingMessages(message.id, true);
                }
            });
            return false;
        }
        return true;
    }

    /** Seal the pending ID, random ID and date before MessagesStorage copies local metadata. */
    static void onCreated(int account,TLRPC.Message message) {
        if(sealMedia(account,message))return;
        Draft draft = current.get();
        if (draft == null || message.params == null || message.params != draft.params) return;
        if (!draft.live() || message.id >= 0 || message.random_id == 0 || message.dialog_id != draft.peer
                || message.date != draft.date || !message.out) throw new Rejected(draft);
        draft.pending = message;
        message.params.put(KEY, new Origin(draft.account, draft.owner, draft.login, draft.peer, message.id,
            message.random_id, draft.date).encode());
    }

    private static final class Ticket implements RequestDelegate {
        private final SendMessagesHelper sender;
        private final ConnectionsManager connection;
        private final TLObject request;
        private final RequestDelegate delegate;
        private final MessageObject message;
        private final TLRPC.Message pending;
        private final Origin origin;
        private final boolean scheduled;
        private boolean admitted;
        private boolean rejected;

        private Ticket(SendMessagesHelper sender, ConnectionsManager connection, TLObject request,
                       RequestDelegate delegate, MessageObject message, Origin origin, boolean scheduled) {
            this.sender = sender;
            this.connection = connection;
            this.request = request;
            this.delegate = delegate;
            this.message = message;
            this.pending = message.messageOwner;
            this.origin = origin;
            this.scheduled = scheduled;
        }

        private boolean owned() {
            return origin != null && message.messageOwner == pending && message.currentAccount == sender.currentAccount
                && origin.matches(sender.currentAccount, pending) && ownsAccount(origin.account, origin.owner, origin.login);
        }

        private boolean readyToDispatch() {
            if (!owned() || !scheduled || !message.scheduled || !(request instanceof TLRPC.TL_messages_sendMessage)) return false;
            if (pending.params == null || !origin.encode().equals(pending.params.get(KEY))) return false;
            TLRPC.TL_messages_sendMessage text = (TLRPC.TL_messages_sendMessage) request;
            boolean exactPeer = (text.peer instanceof TLRPC.TL_inputPeerUser && text.peer.user_id == origin.peer)
                || (text.peer instanceof TLRPC.TL_inputPeerSelf && origin.peer == origin.owner);
            return exactPeer && text.random_id == origin.random && text.schedule_date == origin.date
                && (text.flags & TLObject.FLAG_10) != 0 && text.schedule_repeat_period == 0
                && text.ephemeralReceiverBotId == 0 && text.quick_reply_shortcut == null && text.rich_message == null
                && ready(origin.account, connection, origin.date);
        }

        private synchronized void reject() {
            if (rejected) return;
            rejected = true;
            Utilities.stageQueue.postRunnable(() -> {
                if (!owned()) return;
                TLRPC.TL_error error = new TLRPC.TL_error();
                error.code = 400;
                error.text = "NIAGRAM_SCHEDULE_NOT_READY";
                delegate.run(null, error);
            });
        }

        @Override
        public void run(TLObject response, TLRPC.TL_error error) {
            delegate.run(response, error);
        }
    }

    public static boolean beforeNativeDispatch(ConnectionsManager connection, TLObject request, RequestDelegate delegate) {
        if(delegate instanceof MediaTicket){MediaTicket ticket=(MediaTicket)delegate;synchronized(ticket){if(ticket.cancelled||ticket.done)return false;if(ticket.admitted){ticket.reject();return false;}if(ticket.connection==connection&&ticket.request==request&&ticket.envelope(true)){for(MediaOrigin o:ticket.origins)if(!ticket.sender.isSendingMessage(o.id)){ticket.cancel();return false;}ticket.admitted=true;return true;}ticket.reject();return false;}}
        if (!(delegate instanceof Ticket)) return true;
        Ticket ticket = (Ticket) delegate;
        synchronized (ticket) {
            if (ticket.admitted || ticket.rejected) return false;
            if (ticket.connection == connection && ticket.request == request && ticket.readyToDispatch()) {
                ticket.admitted = true;
                return true;
            }
            ticket.reject();
            return false;
        }
    }

    private static final java.util.HashMap<String, MediaTicket> mediaTickets = new java.util.HashMap<>();
    private static final java.util.HashSet<String> cancelledMedia=new java.util.HashSet<>();
    private static volatile String mediaSession=java.util.UUID.randomUUID().toString();
    private static boolean retired(MediaOrigin origin){synchronized(mediaTickets){return cancelledMedia.contains(origin.key());}}
    private static boolean ordinaryPrivate(int account,long peer){TLRPC.Dialog dialog=MessagesController.getInstance(account).dialogs_dict.get(peer);return dialog!=null&&dialog.ttl_period==0;}
    private static boolean mediaTagged(java.util.Map<String,String> params) {
        String value=params==null?null:params.get(KEY);
        return value!=null&&(value.startsWith("4,")||value.startsWith("cancel:4,"));
    }
    private static boolean reservedMedia(TLRPC.Message message){return message!=null&&message.params!=null&&message.params.containsKey(KEY)&&(mediaTagged(message.params)||message.media instanceof TLRPC.TL_messageMediaPhoto||message.media instanceof TLRPC.TL_messageMediaDocument);}
    private static final class MediaOrigin {
        final int account,login,id,date;final long owner,peer,random,group,epoch;final String stamp,session;
        MediaOrigin(int account,long owner,int login,long peer,int id,long random,int date,long group,String stamp){this(account,owner,login,peer,id,random,date,group,stamp,mediaSession,NiagramRestrictedAccess.epoch());}
        MediaOrigin(int account,long owner,int login,long peer,int id,long random,int date,long group,String stamp,String session,long epoch){this.account=account;this.owner=owner;this.login=login;this.peer=peer;this.id=id;this.random=random;this.date=date;this.group=group;this.stamp=stamp;this.session=session;this.epoch=epoch;}
        String encode(){return "4,"+account+","+owner+","+login+","+peer+","+id+","+random+","+date+","+group+","+stamp+","+session+","+epoch;}
        String key(){return account+":"+owner+":"+login+":"+id+":"+random;}
        MediaOrigin sealed(TLRPC.Message message){return new MediaOrigin(account,owner,login,peer,message.id,message.random_id,date,group,stamp,session,epoch);}
        MediaOrigin dated(int value){return new MediaOrigin(account,owner,login,peer,id,random,value,group,stamp,session,epoch);}
        boolean policy(){return session.equals(mediaSession)&&epoch==NiagramRestrictedAccess.epoch()&&!retired(this)&&ownsAccount(account,owner,login)&&ordinaryPrivate(account,peer)&&NiagramPrivacy.shouldSchedule(account,peer)&&stamp.equals(NiagramPrivacy.scheduleStamp(account,peer));}
        boolean matches(TLRPC.Message message){return message!=null&&id<0&&random!=0&&message.id==id&&message.random_id==random&&message.date==date&&message.dialog_id==peer&&message.out&&message.grouped_id==group&&message.params!=null&&encode().equals(message.params.get(KEY))&&ordinaryMediaMessage(message);}
    }
    private static MediaOrigin mediaOrigin(java.util.Map<String,String> params){
        String value=params==null?null:params.get(KEY);if(value==null||value.length()>512)return null;String[] f=value.split(",",-1);if(f.length!=12||!"4".equals(f[0]))return null;
        try{MediaOrigin o=new MediaOrigin(Integer.parseInt(f[1]),Long.parseLong(f[2]),Integer.parseInt(f[3]),Long.parseLong(f[4]),Integer.parseInt(f[5]),Long.parseLong(f[6]),Integer.parseInt(f[7]),Long.parseLong(f[8]),f[9],f[10],Long.parseLong(f[11]));return UserConfig.isValidAccount(o.account)&&o.owner>0&&DialogObject.isUserDialog(o.peer)&&o.peer!=o.owner&&o.id<=0&&(o.id==0?o.random==0:o.random!=0)&&o.date>0&&o.date<WHEN_ONLINE&&!o.stamp.isEmpty()&&!o.session.isEmpty()?o:null;}catch(RuntimeException malformed){return null;}
    }
    private static boolean ordinaryMediaMessage(TLRPC.Message message){
        return message instanceof TLRPC.TL_message&&message.out&&!MessageObject.isEphemeral(message)&&!message.isThreadMessage&&message.ttl==0&&message.ttl_period==0&&message.destroyTime==0&&message.destroyTimeMillis==0&&!message.niagramMarkedOncePhoto&&!message.niagramMarkedEncryptedCache&&message.quick_reply_shortcut_id==0&&message.quick_reply_shortcut==null&&message.replyStory==null&&(message.reply_to==null||message.reply_to.reply_to_top_id==0)&&message.media!=null&&message.media.ttl_seconds==0&&(message.media instanceof TLRPC.TL_messageMediaPhoto||message.media instanceof TLRPC.TL_messageMediaDocument);
    }
    private static boolean ordinaryMediaParams(SendMessagesHelper.SendMessageParams p){
        if(p.photo==null&&p.document==null||p.ttl!=0||p.scheduleRepeatPeriod!=0||p.payStars!=0||p.stars!=0||p.ephemeralReceiverBotId!=0||p.replyToStoryItem!=null||p.sendingStory!=null||p.monoForumPeer!=0||p.suggestionParams!=null||p.richMessage!=null||p.isLivePhoto||p.replyToTopMsg!=null||p.quick_reply_shortcut!=null||p.quick_reply_shortcut_id!=0)return false;
        if(p.location!=null||p.user!=null||p.game!=null||p.poll!=null||p.pollSendParams!=null||p.todo!=null||p.invoice!=null||p.mediaWebPage!=null||p.replyMarkup!=null||p.dice_stake!=0||NiagramTextRepeatNative.tagged(p.params))return false;
        SendMessageChatArguments a=p.sendMessageChatArguments;if(a!=null&&(a.welcomeMessageChatId!=0||a.quickReplyShortcut!=null||a.quickReplyShortcutId!=0))return false;
        if(p.params!=null&&(p.params.containsKey("query_id")||p.params.containsKey("fwd_id")))return false;
        if(p.document!=null)for(TLRPC.DocumentAttribute a2:p.document.attributes)if(a2 instanceof TLRPC.TL_documentAttributeSticker||a2 instanceof TLRPC.TL_documentAttributeCustomEmoji||a2 instanceof TLRPC.TL_documentAttributeAnimated)return false;
        return true;
    }
    private static boolean access(int account){return UserConfig.selectedAccount==account&&NiagramRestrictedAccess.fullUi()&&NiagramRestrictedAccess.current(NiagramRestrictedAccess.capture(account));}
    private static void mediaFailure(SendMessagesHelper sender,MessageObject retry){
        if(retry==null){AndroidUtilities.runOnUIThread(()->android.widget.Toast.makeText(ApplicationLoader.applicationContext,"fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?"زمان‌بندی روح آماده نیست؛ پیامی فرستاده نشد.":"Ghost scheduling is unavailable; no message was sent.",android.widget.Toast.LENGTH_LONG).show());return;}
        MediaOrigin o=mediaOrigin(retry.messageOwner.params);if(o==null){mediaFailure(sender,null);return;}if(!o.matches(retry.messageOwner)||!ownsAccount(o.account,o.owner,o.login))return;
        sender.getMessagesStorage().markMessageAsSendError(retry.messageOwner,ChatActivity.MODE_SCHEDULED);retry.messageOwner.send_state=MessageObject.MESSAGE_SEND_STATE_SEND_ERROR;sender.getNotificationCenter().postNotificationName(NotificationCenter.messageSendError,retry.getId());sender.processSentMessage(retry.getId());sender.removeFromSendingMessages(retry.getId(),true);
    }
    /** -1 leaves an unrelated/manual native path unchanged; owned automatic media never falls through. */
    private static int beforeMediaParams(SendMessagesHelper sender,SendMessagesHelper.SendMessageParams p){
        int account=sender.currentAccount;
        if(mediaTagged(p.params)){
            MediaOrigin o=mediaOrigin(p.params);MessageObject retry=p.retryMessageObject;
            if(o==null||retry==null||o.account!=account||retry.currentAccount!=account||!retry.scheduled||p.scheduleDate!=o.date||p.peer!=o.peer||p.scheduleRepeatPeriod!=0||!o.matches(retry.messageOwner)||!o.policy()||!access(account)){mediaFailure(sender,retry);return 0;}
            return 1;
        }
        if(p.params!=null&&p.params.containsKey(KEY)&&(p.photo!=null||p.document!=null||p.retryMessageObject!=null&&reservedMedia(p.retryMessageObject.messageOwner))){mediaFailure(sender,p.retryMessageObject);return 0;}
        if(p.retryMessageObject!=null||p.scheduleDate!=0||p.params!=null&&p.params.containsKey(KEY))return -1;
        if(!DialogObject.isUserDialog(p.peer)||p.peer==UserConfig.getInstance(account).getClientUserId())return -1;
        MediaOrigin inherited=null;long group=0;
        if(p.params!=null&&p.params.containsKey("groupId"))try{group=Long.parseLong(p.params.get("groupId"));}catch(RuntimeException malformed){return -1;}
        if(group!=0){ArrayList<SendMessagesHelper.DelayedMessage> delayed=sender.getDelayedMessages("group_"+group);if(delayed!=null&&!delayed.isEmpty()){
            SendMessagesHelper.DelayedMessage batch=delayed.get(0);if(batch.messages==null||batch.messages.isEmpty())return -1;
            inherited=mediaOrigin(batch.messages.get(0).params);if(inherited==null){if(reservedMedia(batch.messages.get(0))){batch.markAsError();mediaFailure(sender,null);return 0;}return -1;}
            if(!ordinaryMediaParams(p)){batch.markAsError();mediaFailure(sender,null);return 0;}
        }}
        if(inherited==null&&(!ordinaryMediaParams(p)||!ordinaryPrivate(account,p.peer)||!NiagramPrivacy.shouldSchedule(account,p.peer)))return -1;
        if(inherited!=null&&!ordinaryPrivate(account,p.peer)){for(SendMessagesHelper.DelayedMessage batch:sender.getDelayedMessages("group_"+group))batch.markAsError();mediaFailure(sender,null);return 0;}
        int now=sender.getConnectionsManager().getCurrentTime();
        if(Looper.myLooper()!=Looper.getMainLooper()||!access(account)||now<=0||(long)now+DELAY>=WHEN_ONLINE){mediaFailure(sender,null);return 0;}
        UserConfig user=UserConfig.getInstance(account);MediaOrigin o=inherited==null?new MediaOrigin(account,user.getClientUserId(),user.loginTime,p.peer,0,0,now+DELAY,group,NiagramPrivacy.scheduleStamp(account,p.peer)):new MediaOrigin(inherited.account,inherited.owner,inherited.login,inherited.peer,0,0,inherited.date,group,inherited.stamp,inherited.session,inherited.epoch);
        if(o.account!=account||o.peer!=p.peer||!ownsAccount(account,o.owner,o.login)){mediaFailure(sender,null);return 0;}
        p.scheduleDate=o.date;p.params=p.params==null?new HashMap<>():new HashMap<>(p.params);p.params.put(KEY,o.encode());return 1;
    }
    private static boolean sealMedia(int account,TLRPC.Message message){
        if(!reservedMedia(message))return false;MediaOrigin o=mediaOrigin(message.params);
        if(o!=null&&o.account==account&&o.id<0&&o.matches(message))return true;
        if(o==null||o.account!=account||o.id!=0||message.id>=0||message.random_id==0||message.dialog_id!=o.peer||message.date!=o.date||message.grouped_id!=o.group||!ordinaryMediaMessage(message)||!ownsAccount(account,o.owner,o.login))throw new IllegalStateException("Invalid owned Ghost media schedule");
        message.params.put(KEY,o.sealed(message).encode());return true;
    }
    public static void onCancel(int account,MessageObject message){
        if(message==null||message.currentAccount!=account||message.messageOwner==null||!reservedMedia(message.messageOwner)||message.getId()>=0||message.messageOwner.random_id==0)return;MediaOrigin o=mediaOrigin(message.messageOwner.params);
        boolean owned=o!=null&&o.matches(message.messageOwner)&&ownsAccount(account,o.owner,o.login);UserConfig user=UserConfig.getInstance(account);String key=owned?o.key():account+":"+user.getClientUserId()+":"+user.loginTime+":"+message.getId()+":"+message.messageOwner.random_id;
        MediaTicket ticket;synchronized(mediaTickets){if(cancelledMedia.size()>=4096){mediaSession=java.util.UUID.randomUUID().toString();cancelledMedia.clear();}cancelledMedia.add(key);ticket=mediaTickets.get(key);}if(ticket!=null)ticket.cancel();
        if(owned){message.messageOwner.params.put(KEY,"cancel:"+o.encode());MessagesStorage.getInstance(account).markMessageAsSendError(message.messageOwner,ChatActivity.MODE_SCHEDULED);}
    }
    static boolean beforeRetry(SendMessagesHelper sender,MessageObject message,boolean unsent){
        if(message==null||message.messageOwner==null||!reservedMedia(message.messageOwner))return true;
        MediaOrigin o=mediaOrigin(message.messageOwner.params);
        if(o==null||retired(o)||o.account!=sender.currentAccount||message.currentAccount!=o.account||!message.scheduled||!o.matches(message.messageOwner)||!ownsAccount(o.account,o.owner,o.login)){return false;}
        if(unsent){if(o.policy()&&access(o.account))return true;mediaFailure(sender,message);return false;}
        if(!access(o.account)||!ordinaryPrivate(o.account,o.peer)||!NiagramPrivacy.shouldSchedule(o.account,o.peer)){mediaFailure(sender,message);return false;}
        MediaTicket previous;synchronized(mediaTickets){previous=mediaTickets.get(o.key());}if(previous!=null)previous.cancel();
        MediaOrigin renewed=new MediaOrigin(o.account,o.owner,o.login,o.peer,o.id,o.random,o.date,o.group,NiagramPrivacy.scheduleStamp(o.account,o.peer));message.messageOwner.params.put(KEY,renewed.encode());return true;
    }
    private static boolean mediaInput(TLRPC.InputMedia m){return m!=null&&m.ttl_seconds==0&&(m instanceof TLRPC.TL_inputMediaPhoto||m instanceof TLRPC.TL_inputMediaUploadedPhoto||m instanceof TLRPC.TL_inputMediaDocument||m instanceof TLRPC.TL_inputMediaUploadedDocument);}
    private static final class MediaTicket implements RequestDelegate {
        final SendMessagesHelper sender;final ConnectionsManager connection;final TLObject request;final RequestDelegate delegate;final QuickAckDelegate ack;final int flags;
        final ArrayList<MessageObject> messages;final ArrayList<TLRPC.Message> pending=new ArrayList<>();final ArrayList<MediaOrigin> origins=new ArrayList<>();final NiagramRestrictedAccess.Token lease;
        volatile boolean cancelled,done;boolean admitted;volatile int requestId;int date;
        MediaTicket(SendMessagesHelper sender,TLObject request,RequestDelegate delegate,QuickAckDelegate ack,int flags,ArrayList<MessageObject> messages){this.sender=sender;this.connection=sender.getConnectionsManager();this.request=request;this.delegate=delegate;this.ack=ack;this.flags=flags;this.messages=new ArrayList<>(messages);lease=NiagramRestrictedAccess.capture(sender.currentAccount);for(MessageObject m:messages){TLRPC.Message p=m==null?null:m.messageOwner;pending.add(p);origins.add(p==null?null:mediaOrigin(p.params));}}
        boolean owned(){if(origins.isEmpty()||origins.size()>100)return false;for(int i=0;i<origins.size();i++){MediaOrigin o=origins.get(i);if(o==null||o.account!=sender.currentAccount||messages.get(i).currentAccount!=o.account||messages.get(i).messageOwner!=pending.get(i)||!messages.get(i).scheduled||!o.matches(pending.get(i))||!ownsAccount(o.account,o.owner,o.login))return false;}return true;}
        boolean live(){if(cancelled||done||!owned()||!access(sender.currentAccount)||!NiagramRestrictedAccess.current(lease))return false;MediaOrigin first=origins.get(0);java.util.HashSet<Long> random=new java.util.HashSet<>();for(int i=0;i<origins.size();i++){MediaOrigin o=origins.get(i);if(o.peer!=first.peer||o.group!=first.group||!o.stamp.equals(first.stamp)||!o.policy()||pending.get(i).send_state!=MessageObject.MESSAGE_SEND_STATE_SENDING||!random.add(o.random))return false;}return true;}
        boolean envelope(boolean fresh){
            if(!live())return false;MediaOrigin first=origins.get(0);TLRPC.InputPeer peer;int scheduled;
            if(request instanceof TLRPC.TL_messages_sendMedia){TLRPC.TL_messages_sendMedia r=(TLRPC.TL_messages_sendMedia)request;peer=r.peer;scheduled=r.schedule_date;if(origins.size()!=1||r.random_id!=first.random||!mediaInput(r.media)||r.schedule_repeat_period!=0||r.reply_to instanceof TLRPC.TL_inputReplyToStory||r.send_as!=null||r.quick_reply_shortcut!=null||r.suggested_post!=null||r.allow_paid_stars!=0||r.ephemeralReceiverBotId!=0||(r.flags&1024)==0)return false;}
            else if(request instanceof TLRPC.TL_messages_sendMultiMedia){TLRPC.TL_messages_sendMultiMedia r=(TLRPC.TL_messages_sendMultiMedia)request;peer=r.peer;scheduled=r.schedule_date;if(r.multi_media.size()!=origins.size()||r.reply_to instanceof TLRPC.TL_inputReplyToStory||r.send_as!=null||r.quick_reply_shortcut!=null||r.allow_paid_stars!=0||(r.flags&1024)==0)return false;for(int i=0;i<origins.size();i++)if(r.multi_media.get(i).random_id!=origins.get(i).random||!mediaInput(r.multi_media.get(i).media))return false;}
            else return false;
            if(!(peer instanceof TLRPC.TL_inputPeerUser)||peer.user_id!=first.peer||scheduled!=(fresh?date:first.date))return false;
            if(fresh&&!ready(first.account,connection,date))return false;
            return true;
        }
        void release(){synchronized(mediaTickets){for(MediaOrigin o:origins)if(o!=null&&mediaTickets.get(o.key())==this)mediaTickets.remove(o.key());}}
        void cancel(){cancelled=true;release();if(requestId!=0)connection.cancelRequest(requestId,true);}
        synchronized void reject(){if(done)return;done=true;release();if(!owned())return;TLRPC.TL_error e=new TLRPC.TL_error();e.code=400;e.text="NIAGRAM_SCHEDULE_NOT_READY";Utilities.stageQueue.postRunnable(()->{if(owned())delegate.run(null,e);});}
        void start(){
            if(!envelope(false)){reject();return;}
            ArrayList<MessageObject> fresh=new ArrayList<>();boolean overlap=false;
            synchronized(mediaTickets){for(int i=0;i<origins.size();i++)if(mediaTickets.containsKey(origins.get(i).key()))overlap=true;else fresh.add(messages.get(i));if(!overlap)for(MediaOrigin o:origins)mediaTickets.put(o.key(),this);}
            if(overlap){for(MessageObject message:fresh)mediaFailure(sender,message);return;}
            sender.getMessagesStorage().getStorageQueue().postRunnable(()->{
                try{if(!live())throw new IllegalStateException();int now=connection.getCurrentTime();if(now<=0||(long)now+DELAY>=WHEN_ONLINE)throw new IllegalStateException();date=now+DELAY;
                    refreshMediaRows(this,date);
                    AndroidUtilities.runOnUIThread(()->{
                        if(!live()){reject();return;}
                        for(int i=0;i<origins.size();i++){MediaOrigin updated=origins.get(i).dated(date);pending.get(i).date=date;pending.get(i).params.put(KEY,updated.encode());origins.set(i,updated);}
                        if(request instanceof TLRPC.TL_messages_sendMedia)((TLRPC.TL_messages_sendMedia)request).schedule_date=date;else ((TLRPC.TL_messages_sendMultiMedia)request).schedule_date=date;
                        if(!envelope(true)){reject();return;}
                        requestId=connection.sendRequest(request,this,ack,flags);for(TLRPC.Message message:pending)message.reqId=requestId;
                        sender.getNotificationCenter().postNotificationName(NotificationCenter.scheduledMessagesUpdated,origins.get(0).peer);
                    });
                }catch(Exception failed){AndroidUtilities.runOnUIThread(this::reject);}
            });
        }
        @Override public synchronized void run(TLObject response,TLRPC.TL_error error){if(done)return;done=true;release();if(owned())delegate.run(response,error);}
    }
    /** Existing scheduled rows only: cancellation/deletion cannot be undone by this refresh. */
    private static void refreshMediaRows(MediaTicket ticket,int date)throws Exception{
        org.telegram.SQLite.SQLiteDatabase db=ticket.sender.getMessagesStorage().getDatabase();ArrayList<TLRPC.Message> copies=new ArrayList<>();boolean transaction=false;
        try{
            // A nested/uncommitted native transaction must fail rather than admit an undurable RPC.
            db.executeFast("BEGIN IMMEDIATE").stepThis().dispose();transaction=true;
            for(int i=0;i<ticket.origins.size();i++){
                MediaOrigin o=ticket.origins.get(i);if(!ticket.live())throw new IllegalStateException();
                if(!storedMediaMatches(db,o))throw new IllegalStateException();
                TLRPC.Message source=ticket.pending.get(i);org.telegram.tgnet.NativeByteBuffer snapshot=new org.telegram.tgnet.NativeByteBuffer(source.getObjectSize());TLRPC.Message copy;try{source.serializeToStream(snapshot);snapshot.position(0);copy=TLRPC.Message.TLdeserialize(snapshot,snapshot.readInt32(true),true);copy.readAttachPath(snapshot,o.owner);}finally{snapshot.reuse();}
                copy.id=o.id;copy.dialog_id=o.peer;copy.random_id=o.random;copy.date=date;copy.params=new HashMap<>(source.params);copy.params.put(KEY,o.dated(date).encode());copies.add(copy);
            }
            for(int i=0;i<copies.size();i++){
                if(!ticket.live())throw new IllegalStateException();TLRPC.Message copy=copies.get(i);MediaOrigin o=ticket.origins.get(i);org.telegram.tgnet.NativeByteBuffer data=new org.telegram.tgnet.NativeByteBuffer(copy.getObjectSize());org.telegram.SQLite.SQLitePreparedStatement statement=null;
                try{copy.serializeToStream(data);statement=db.executeFast("UPDATE scheduled_messages_v2 SET date=?,data=? WHERE mid=? AND uid=? AND send_state=1");statement.bindInteger(1,date);statement.bindByteBuffer(2,data);statement.bindInteger(3,o.id);statement.bindLong(4,o.peer);statement.step();if(!Integer.valueOf(1).equals(db.executeInt("SELECT changes()")))throw new IllegalStateException();}finally{if(statement!=null)statement.dispose();data.reuse();}
            }
            for(MediaOrigin o:ticket.origins)if(!storedMediaMatches(db,o.dated(date)))throw new IllegalStateException();
            if(!ticket.live())throw new IllegalStateException();db.executeFast("COMMIT").stepThis().dispose();transaction=false;
        }finally{if(transaction)db.executeFast("ROLLBACK").stepThis().dispose();}
    }
    private static boolean storedMediaMatches(org.telegram.SQLite.SQLiteDatabase db,MediaOrigin o)throws Exception{
        org.telegram.SQLite.SQLiteCursor c=db.queryFinalized("SELECT m.data,m.date,m.send_state,r.random_id FROM scheduled_messages_v2 m LEFT JOIN randoms_v2 r ON r.mid=m.mid AND r.uid=m.uid WHERE m.mid=? AND m.uid=?",o.id,o.peer);
        try{if(!c.next()||c.intValue(1)!=o.date||c.intValue(2)!=1||c.isNull(3)||c.longValue(3)!=o.random)return false;org.telegram.tgnet.NativeByteBuffer b=c.byteBufferValue(0);if(b==null)return false;TLRPC.Message stored;try{stored=TLRPC.Message.TLdeserialize(b,b.readInt32(true),true);stored.readAttachPath(b,o.owner);}finally{b.reuse();}stored.dialog_id=o.peer;stored.random_id=o.random;return o.matches(stored)&&!c.next();}finally{c.dispose();}
    }
    private static boolean sendMediaRequest(SendMessagesHelper sender,TLObject request,RequestDelegate delegate,QuickAckDelegate ack,int flags,ArrayList<MessageObject> messages,boolean scheduled){
        boolean owned=false;for(MessageObject m:messages)if(m!=null&&reservedMedia(m.messageOwner))owned=true;if(!owned)return false;
        MediaTicket ticket=new MediaTicket(sender,request,delegate,ack,flags,messages);if(!scheduled){ticket.reject();return true;}ticket.start();return true;
    }
    static int sendRequestMulti(SendMessagesHelper sender,TLObject request,RequestDelegate delegate,QuickAckDelegate ack,int flags,ArrayList<MessageObject> messages,boolean scheduled){
        if(sendMediaRequest(sender,request,delegate,ack,flags,messages,scheduled))return 0;return sender.getConnectionsManager().sendRequest(request,delegate,ack,flags);
    }
    public static void onNativeVeto(RequestDelegate delegate){if(delegate instanceof MediaTicket)((MediaTicket)delegate).reject();else if(delegate instanceof Ticket)((Ticket)delegate).reject();}

    static int sendRequest(SendMessagesHelper sender, TLObject request, RequestDelegate delegate,
                           QuickAckDelegate ack, int flags, MessageObject message, boolean scheduled) {
        ConnectionsManager connection = sender.getConnectionsManager();
        TLRPC.Message pending = message.messageOwner;
        if(request instanceof TLRPC.TL_messages_editMessage&&pending.id>0)return connection.sendRequest(request,delegate,ack,flags);
        if(sendMediaRequest(sender,request,delegate,ack,flags,new ArrayList<>(Collections.singletonList(message)),scheduled))return 0;
        if (pending.params == null || !pending.params.containsKey(KEY)) {
            return connection.sendRequest(request, delegate, ack, flags);
        }
        Draft draft = current.get();
        boolean initial = draft != null && draft.pending == pending;
        if (initial && draft.submitted) return 0;
        Ticket ticket = new Ticket(sender, connection, request, delegate, message, origin(pending.params), scheduled);
        if (ticket.readyToDispatch()) {
            if (initial) draft.submitted = true;
            return connection.sendRequest(request, ticket, ack, flags);
        }
        if (initial && pending.reqId == 0 && ticket.owned() && draft.live()) {
            // The native cache-only scheduled deletion is ordered after the pending insertion.
            sender.getMessagesController().deleteMessages(new ArrayList<>(Collections.singletonList(pending.id)),
                null, null, draft.peer, false, ChatActivity.MODE_SCHEDULED, true, 0, null, 0);
            sender.processSentMessage(pending.id);
            sender.removeFromSendingMessages(pending.id, true);
            throw new Rejected(draft);
        }
        if (ticket.owned()) ticket.reject();
        return 0;
    }
}
