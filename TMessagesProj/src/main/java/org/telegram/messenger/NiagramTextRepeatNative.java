package org.telegram.messenger;

import java.util.HashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Optional native text-dispatch fence; ordinary messages have no token and are unchanged. */
public final class NiagramTextRepeatNative {
    public static final String PARAM="niagram_repeat_foreground_v1";
    private static final AtomicLong sequence=new AtomicLong();
    private static final ConcurrentHashMap<String,Attempt> attempts=new ConcurrentHashMap<>();
    private NiagramTextRepeatNative(){}
    public static final class Attempt {
        private final int account,login;
        private final long owner,dialog;
        private final BooleanSupplier gate;
        private final Consumer<MessageObject> queued;
        private final String token;
        private volatile MessageObject message;
        private volatile boolean closed;
        private boolean cancelled;
        private Attempt(int account,long dialog,BooleanSupplier gate,Consumer<MessageObject> queued){
            UserConfig user=UserConfig.getInstance(account);
            this.account=account;this.dialog=dialog;this.gate=gate;this.queued=queued;
            owner=user.getClientUserId();login=user.loginTime;
            token=Long.toHexString(System.nanoTime())+"-"+Long.toHexString(sequence.incrementAndGet());
        }
        public HashMap<String,String> parameters(){HashMap<String,String> result=new HashMap<>();result.put(PARAM,token);result.put(PARAM+"_owner",Long.toString(owner));result.put(PARAM+"_login",Integer.toString(login));result.put(PARAM+"_dialog",Long.toString(dialog));return result;}
        public MessageObject message(){return message;}
        public void release(){closed=true;attempts.remove(token,this);}
        public void accepted(){release();MessageObject target=message;if(target!=null&&target.getId()>0)strip(target.messageOwner.params);}
        public synchronized void cancel(){
            if(cancelled)return;cancelled=true;
            release();MessageObject target=message;
            // A server-accepted message can never be recalled by Stop.
            UserConfig user=UserConfig.getInstance(account);
            if(user.isClientActivated()&&user.getClientUserId()==owner&&user.loginTime==login
                    && target!=null && target.messageOwner!=null && target.currentAccount==account && target.getDialogId()==dialog
                    && target.getId()<0
                    && target.messageOwner.send_state==MessageObject.MESSAGE_SEND_STATE_SENDING)
                SendMessagesHelper.getInstance(account).cancelSendingMessage(target);
        }
        private boolean valid(){
            UserConfig user=UserConfig.getInstance(account);
            return !closed && attempts.get(token)==this && owner>0 && user.isClientActivated()
                    && user.getClientUserId()==owner && user.loginTime==login && UserConfig.selectedAccount==account
                    && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter && !NiagramConfig.accountOff(account)
                    && gateAlive();
        }
        private boolean gateAlive(){try{return gate.getAsBoolean();}catch(RuntimeException error){return false;}}
    }
    public static Attempt begin(int account,long dialog,BooleanSupplier gate,Consumer<MessageObject> queued){
        if(dialog==0 || gate==null || queued==null)throw new IllegalArgumentException("Repeat owner");
        Attempt attempt=new Attempt(account,dialog,gate,queued);attempts.put(attempt.token,attempt);return attempt;
    }
    public static boolean tagged(HashMap<String,String> params){return params!=null && params.containsKey(PARAM);}
    public static boolean canQueue(int account,long dialog,HashMap<String,String> params){
        if(!tagged(params))return true;Attempt attempt=attempts.get(params.get(PARAM));
        return attempt!=null && attempt.account==account && attempt.dialog==dialog && Long.toString(dialog).equals(params.get(PARAM+"_dialog")) && storedOwner(account,params) && attempt.valid()
                && MessagesController.getInstance(account).getSendPaidMessagesStars(dialog)<=0
                && DialogObject.getMessagesStarsPrice(MessagesController.getInstance(account).isUserContactBlocked(dialog))<=0;
    }
    public static boolean queued(int account,MessageObject message,HashMap<String,String> params){
        if(!tagged(params))return true;
        if(message==null || message.messageOwner==null || message.currentAccount!=account || message.getId()>=0 || message.scheduled
                || message.messageOwner.action!=null
                || message.type!=MessageObject.TYPE_TEXT&&message.type!=MessageObject.TYPE_EMOJIS
                || !canQueue(account,message.getDialogId(),params))return false;
        if(tagged(message.messageOwner.params) && effectiveParams(message,params)==null)return false;
        if(message.messageOwner.params==null)message.messageOwner.params=new HashMap<>();
        for(String key:new String[]{PARAM,PARAM+"_owner",PARAM+"_login",PARAM+"_dialog"})message.messageOwner.params.put(key,params.get(key));
        Attempt attempt=attempts.get(params.get(PARAM));if(attempt==null)return false;
        attempt.message=message;attempt.queued.accept(message);return canQueue(account,message.getDialogId(),params);
    }
    public static boolean canDispatch(int account,MessageObject message,HashMap<String,String> params){
        if(!tagged(params) && !tagged(message==null||message.messageOwner==null?null:message.messageOwner.params))return true;
        HashMap<String,String> effective=effectiveParams(message,params);
        if(effective!=null && message!=null && message.messageOwner!=null && message.currentAccount==account
                && canQueue(account,message.getDialogId(),effective))return true;
        // No active in-memory token after Stop/restart: leave a native failed item,
        // never enqueue a transport or auto-retry a stopped foreground job.
        if(mayRetire(account,message,params)){
            message.messageOwner.send_state=MessageObject.MESSAGE_SEND_STATE_SEND_ERROR;
            MessagesStorage.getInstance(account).markMessageAsSendError(message.messageOwner,0);
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.messageSendError,message.getId());
        }
        return false;
    }
    public static void explicitRetry(MessageObject message,boolean automatic){
        if(!automatic && message!=null && message.messageOwner!=null && message.messageOwner.params!=null)
            strip(message.messageOwner.params);
    }
    public static boolean mayRetire(int account,MessageObject message,HashMap<String,String> params){
        HashMap<String,String> effective=effectiveParams(message,params);
        return effective!=null&&tagged(effective)&&message!=null&&message.messageOwner!=null&&tagged(message.messageOwner.params)
                && message.currentAccount==account&&message.getId()<0&&storedOwner(account,effective)
                && Long.toString(message.getDialogId()).equals(effective.get(PARAM+"_dialog"));
    }
    private static HashMap<String,String> effectiveParams(MessageObject message,HashMap<String,String> supplied){
        HashMap<String,String> stored=message==null||message.messageOwner==null?null:message.messageOwner.params;
        if(tagged(supplied)&&tagged(stored)){
            for(String key:new String[]{PARAM,PARAM+"_owner",PARAM+"_login",PARAM+"_dialog"})
                if(!java.util.Objects.equals(supplied.get(key),stored.get(key)))return null;
        }
        return tagged(supplied)?supplied:tagged(stored)?stored:null;
    }
    private static void strip(HashMap<String,String> params){if(params!=null){params.remove(PARAM);params.remove(PARAM+"_owner");params.remove(PARAM+"_login");params.remove(PARAM+"_dialog");}}
    private static boolean storedOwner(int account,HashMap<String,String> params){
        if(params==null)return false;UserConfig user=UserConfig.getInstance(account);
        return user.isClientActivated() && user.getClientUserId()>0
                && Long.toString(user.getClientUserId()).equals(params.get(PARAM+"_owner"))
                && Integer.toString(user.loginTime).equals(params.get(PARAM+"_login"));
    }
}
