package org.telegram.messenger;

import android.os.Bundle;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import org.telegram.tgnet.TLRPC;

/** Memory-only visibility lease. All restricted UI is admitted through explicit, scoped surfaces. */
public final class NiagramRestrictedAccess {
    public enum Mode { LOCKED, FULL, RESTRICTED }
    private static long epoch;
    private static long enforcementGeneration;
    private static boolean observedEnforcement;
    private static Mode installed=Mode.LOCKED;
    private static String binding;
    private static NiagramRestrictedPolicy policy;
    private NiagramRestrictedAccess() {}
    public static synchronized long epoch(){return epoch;}
    /** Activation history is distinct from ordinary native app-lock epochs while the feature is disabled. */
    public static synchronized long enforcementGeneration(){
        boolean active=featureActive();
        if(active&&!observedEnforcement)enforcementGeneration++;
        observedEnforcement=active;return enforcementGeneration;
    }
    public static void revoke(){
        synchronized(NiagramRestrictedAccess.class){invalidateStateLocked();}
        org.telegram.messenger.NiagramRestrictedBackground.onModeChanged();
    }
    static void invalidateStateLocked(){
        if(!Thread.holdsLock(NiagramRestrictedAccess.class))throw new IllegalStateException("Access state lock");
        enforcementGeneration();
        epoch++;installed=Mode.LOCKED;policy=null;binding=null;
    }
    /** UserConfig holds this monitor before the selected slot's canonical owner/login mutation. */
    static boolean invalidateIdentityLocked(int account){
        if(!Thread.holdsLock(NiagramRestrictedAccess.class))throw new IllegalStateException("Identity lock order");
        if(account!=UserConfig.selectedAccount||!featureActive())return false;
        invalidateStateLocked();return true;
    }
    public static boolean featureActive(){
        return NiagramRestrictedCoverage.ready()&&!SharedConfig.passcodeHash.isEmpty()
                &&NiagramRestrictedUnlockStore.enabledRecord();
    }
    public static boolean fresh(NiagramAppUnlockVerifier.Grant grant){
        if(grant==null||grant.consumed.get()||grant.epoch!=epoch())return false;
        UserConfig user=UserConfig.getInstance(grant.account);
        long age=SystemClock.elapsedRealtime()-grant.issued;
        boolean identity=grant.owner>0?user.isClientActivated():grant.primary&&grant.purpose==NiagramAppUnlockVerifier.Purpose.APP_UNLOCK&&!user.isClientActivated();
        return age>=0&&age<=300000&&UserConfig.selectedAccount==grant.account&&identity
                &&user.getClientUserId()==grant.owner&&user.loginTime==grant.login
                &&grant.primaryBinding.equals(NiagramRestrictedUnlockStore.primaryBinding())
                &&(grant.primary&&grant.purpose==NiagramAppUnlockVerifier.Purpose.APP_UNLOCK||!NiagramConfig.accountOff(grant.account));
    }
    public static boolean validConfirmation(NiagramAppUnlockVerifier.Grant grant){
        return fresh(grant)&&grant.primary&&grant.purpose==NiagramAppUnlockVerifier.Purpose.PRIMARY_CONFIRM
                &&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter;
    }
    public static boolean consumeConfirmation(NiagramAppUnlockVerifier.Grant grant){
        return validConfirmation(grant)&&grant.consumed.compareAndSet(false,true);
    }
    public static boolean requiresCallEnd(NiagramAppUnlockVerifier.Grant grant){
        return grant!=null&&!grant.primary&&!org.telegram.messenger.NiagramRestrictedServiceSurfaces.canEnterRestricted();
    }
    public static boolean install(NiagramAppUnlockVerifier.Grant grant){
        synchronized(NiagramRestrictedAccess.class){
            enforcementGeneration();
            if(!fresh(grant)||grant.purpose!=NiagramAppUnlockVerifier.Purpose.APP_UNLOCK)return false;
            if(!grant.primary&&(!featureActive()||grant.policy==null||requiresCallEnd(grant)))return false;
            if(!grant.consumed.compareAndSet(false,true))return false;
            epoch++;
            binding=grant.primaryBinding;policy=grant.policy;
            installed=grant.primary?Mode.FULL:Mode.RESTRICTED;
        }
        org.telegram.messenger.NiagramRestrictedBackground.onModeChanged();
        return true;
    }
    public static synchronized Mode mode(int account){
        if(account<0||account>=UserConfig.MAX_ACCOUNT_COUNT)return Mode.LOCKED;
        if(!featureActive())return Mode.FULL; // Exact legacy behavior while disabled/interlocked.
        if(SharedConfig.appLocked||SharedConfig.isWaitingForPasscodeEnter||binding==null
                ||!binding.equals(NiagramRestrictedUnlockStore.primaryBinding()))return Mode.LOCKED;
        if(installed==Mode.FULL)return Mode.FULL;
        UserConfig user=UserConfig.getInstance(account);
        if(installed!=Mode.RESTRICTED||policy==null||UserConfig.selectedAccount!=account
                ||!user.isClientActivated()||!policy.owns(account,user.getClientUserId(),user.loginTime)
                ||NiagramConfig.accountOff(account))return Mode.LOCKED;
        return Mode.RESTRICTED;
    }
    public static boolean restricted(int account){return mode(account)==Mode.RESTRICTED;}
    /** Only used before native unlock clears appLocked/waiting flags. */
    public static synchronized boolean preparedRestricted(){return featureActive()&&installed==Mode.RESTRICTED&&policy!=null&&binding!=null;}
    /** Original app-primary/secondary role; only the concrete account-authentication surfaces may use this bypass. */
    public static boolean nativeFullUiRole(){return !featureActive()||mode(UserConfig.selectedAccount)==Mode.FULL;}
    public static boolean fullUi(){return nativeFullUiRole()&&NiagramXfPasscodes.fullPresentationAllowed();}
    public static boolean ordinaryDialog(int account,long dialog){
        return dialog!=0&&!DialogObject.isEncryptedDialog(dialog)&&canViewDialog(account,dialog)
                &&!NiagramDialogFlags.isHidden(account,dialog)&&!MessagesController.getInstance(account).isPeerNoForwards(dialog);
    }
    public static void enforceColdLock(){
        boolean changed=false;
        synchronized(NiagramRestrictedAccess.class){enforcementGeneration();if(featureActive()&&binding==null&&!SharedConfig.appLocked){epoch++;SharedConfig.appLocked=true;changed=true;}}
        if(changed)org.telegram.messenger.NiagramRestrictedBackground.onModeChanged();
    }
    public static synchronized boolean canViewDialog(int account,long dialog){
        if(!featureActive())return true;
        Mode mode=mode(account);return mode==Mode.FULL||mode==Mode.RESTRICTED&&policy.canViewDialog(dialog);
    }
    public static synchronized boolean canViewMessage(int account,long dialog,int mid){
        if(!featureActive())return true;
        Mode mode=mode(account);return mode==Mode.FULL||mode==Mode.RESTRICTED&&policy.canViewMessage(dialog,mid);
    }
    public static synchronized boolean canWriteDialog(int account,long dialog){
        if(!featureActive())return true;
        Mode mode=mode(account);return mode==Mode.FULL||mode==Mode.RESTRICTED&&policy.canWriteDialog(dialog);
    }
    /** Native Saved chat loads surrounding history: restricted Saved must use the dedicated projection. */
    public static boolean canOpenNativeChat(int account,long dialog){
        return canViewDialog(account,dialog)&&(!restricted(account)||dialog!=UserConfig.getInstance(account).getClientUserId());
    }
    public static boolean canNavigate(int account,Bundle arguments){
        if(!featureActive()||mode(account)==Mode.FULL)return true;
        if(arguments==null)return false;
        long dialog=arguments.getLong("user_id",0),chat=arguments.getLong("chat_id",0);
        if(dialog==0&&chat!=0)dialog=-chat;
        if(dialog==0&&arguments.getInt("enc_id",0)!=0)dialog=DialogObject.makeEncryptedDialogId(arguments.getInt("enc_id"));
        if(dialog==0)dialog=arguments.getLong("dialog_id",0);
        return dialog!=0&&canOpenNativeChat(account,dialog);
    }
    public static boolean canPresentMessage(int account,TLRPC.Message message){
        if(!featureActive()||mode(account)==Mode.FULL)return true;
        IdentityHashMap<TLRPC.Message,Boolean> seen=new IdentityHashMap<>();int depth=0;
        for(TLRPC.Message part=message;part!=null;part=part.replyMessage){
            if(++depth>16||seen.put(part,true)!=null
                    ||!canViewMessage(account,MessageObject.getDialogId(part),part.id))return false;
        }
        return message!=null;
    }
    /** The temporary text-only Saved surface does not display protected/expiring snapshots. */
    public static boolean canPresentOrdinarySaved(int account,TLRPC.Message message){
        if(!canPresentMessage(account,message))return false;
        IdentityHashMap<TLRPC.Message,Boolean> seen=new IdentityHashMap<>();int depth=0;
        for(TLRPC.Message part=message;part!=null;part=part.replyMessage){
            long peer=MessageObject.getDialogId(part);
            if(++depth>16||seen.put(part,true)!=null||part.id<=0||DialogObject.isEncryptedDialog(peer)
                    ||part instanceof TLRPC.TL_message_secret||part instanceof TLRPC.TL_message_secret_layer72
                    ||part.noforwards||MessagesController.getInstance(account).isPeerNoForwards(peer)
                    ||part.niagramMarkedOncePhoto||part.niagramMarkedEncryptedCache
                    ||part.ttl!=0||part.ttl_period!=0||part.destroyTime!=0||part.media!=null&&part.media.ttl_seconds!=0)return false;
        }
        return message!=null;
    }
    public static ArrayList<TLRPC.Dialog> dialogs(int account,ArrayList<TLRPC.Dialog> source){
        if(!featureActive()||mode(account)==Mode.FULL)return source;
        ArrayList<TLRPC.Dialog> visible=new ArrayList<>();
        if(source!=null)for(TLRPC.Dialog dialog:source)if(dialog!=null&&canViewDialog(account,dialog.id))visible.add(dialog);
        return visible;
    }
    public static ArrayList<MessageObject> messages(int account,ArrayList<MessageObject> source){
        if(!featureActive()||mode(account)==Mode.FULL)return source;
        ArrayList<MessageObject> visible=new ArrayList<>();
        if(source!=null)for(MessageObject message:source)if(message!=null&&message.currentAccount==account
                &&canPresentMessage(account,message.messageOwner))visible.add(message);
        return visible;
    }
    public static final class Token {
        public final int account,login;public final long owner,epoch;final Mode mode;
        private Token(int account){this.account=account;UserConfig user=UserConfig.getInstance(account);
            owner=user.getClientUserId();login=user.loginTime;epoch=NiagramRestrictedAccess.epoch();mode=NiagramRestrictedAccess.mode(account);}
    }
    public static synchronized Token capture(int account){return mode(account)==Mode.LOCKED?null:new Token(account);}
    public static synchronized boolean current(Token token){
        if(token==null||token.epoch!=epoch()||token.mode!=mode(token.account)||SharedConfig.appLocked||SharedConfig.isWaitingForPasscodeEnter)return false;
        UserConfig user=UserConfig.getInstance(token.account);
        return user.isClientActivated()&&user.getClientUserId()==token.owner&&user.loginTime==token.login&&!NiagramConfig.accountOff(token.account);
    }
    /** Bulk export is an explicit FULL-only action, never inferred from a visible restricted dialog. */
    public static boolean canExport(int account,long dialog){
        if(account<0||account>=UserConfig.MAX_ACCOUNT_COUNT||dialog==0||DialogObject.isEncryptedDialog(dialog)
                ||UserConfig.selectedAccount!=account||SharedConfig.appLocked||SharedConfig.isWaitingForPasscodeEnter
                ||NiagramConfig.accountOff(account)||mode(account)!=Mode.FULL)return false;
        UserConfig user=UserConfig.getInstance(account);
        return user.isClientActivated()&&user.getClientUserId()>0
                &&!MessagesController.getInstance(account).isPeerNoForwards(dialog);
    }
    public static synchronized NiagramRestrictedPolicy currentPolicy(int account){return restricted(account)?policy:null;}
}
