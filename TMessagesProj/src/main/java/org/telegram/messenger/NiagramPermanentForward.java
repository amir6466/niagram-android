package org.telegram.messenger;
import java.util.List;
import org.telegram.tgnet.TLRPC;

/** Only extends native side-button visibility in an ordinary authenticated chat. */
public final class NiagramPermanentForward {
    private NiagramPermanentForward() {}
    private static boolean message(int account,MessageObject m) {
        return m!=null && m.currentAccount==account && m.messageOwner instanceof TLRPC.TL_message
                && m.getId()>0 && m.isSent() && !m.scheduled && !m.deleted && !m.niagramMarkedSnapshot
                && !m.isSponsored() && !m.isEphemeral() && !m.isSecretMedia()
                && !DialogObject.isEncryptedDialog(m.getDialogId()) && m.getDialogId()!=0
                && !m.messageOwner.noforwards && m.messageOwner.ttl==0
                && (m.messageOwner.media==null || m.messageOwner.media.ttl_seconds==0)
                && !MessagesController.getInstance(account).isPeerNoForwards(m.getDialogId()) && m.canForwardMessage();
    }
    public static boolean canShow(int account,MessageObject current,boolean ordinaryChat,List<MessageObject> group) {
        if(!ordinaryChat || !NiagramAccounts.isValidSlot(account) || UserConfig.selectedAccount!=account
                || SharedConfig.appLocked || NiagramConfig.accountOff(account)) return false;
        UserConfig user=UserConfig.getInstance(account);
        if(!user.isClientActivated() || user.getClientUserId()<=0 || !message(account,current))return false;
        if(group!=null){
            boolean found=false;
            for(MessageObject m:group){if(!message(account,m) || m.getDialogId()!=current.getDialogId())return false;if(m==current)found=true;}
            if(!found)return false;
        }
        return true;
    }
    public static boolean canTap(int account,long owner,int login,MessageObject current,boolean ordinaryChat,List<MessageObject> group) {
        if(!canShow(account,current,ordinaryChat,group))return false;
        UserConfig user=UserConfig.getInstance(account);
        return owner>0 && user.getClientUserId()==owner && user.loginTime==login;
    }
}
