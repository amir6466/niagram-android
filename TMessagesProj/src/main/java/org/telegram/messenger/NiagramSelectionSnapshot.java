package org.telegram.messenger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Immutable selected-message identities and account ownership for deferred classic actions. */
public final class NiagramSelectionSnapshot {
    public final int account, login;
    public final long owner, dialog;
    private final List<MessageObject> messages;
    private final int[] ids;
    private final long[] peers;
    private final BooleanSupplier host;
    private final NiagramRestrictedAccess.Token access;

    public NiagramSelectionSnapshot(int account,long dialog,List<MessageObject> selected,BooleanSupplier host) {
        NiagramAccounts.requireSlot(account);
        this.account=account;this.dialog=dialog;this.host=host;access=NiagramRestrictedAccess.capture(account);
        UserConfig user=UserConfig.getInstance(account);owner=user.getClientUserId();login=user.loginTime;
        if(selected==null || selected.isEmpty() || selected.size()>1000 || host==null)
            throw new IllegalArgumentException("Missing selection");
        ArrayList<MessageObject> copy=new ArrayList<>(selected);ids=new int[copy.size()];peers=new long[copy.size()];
        HashSet<String> unique=new HashSet<>();
        for(int i=0;i<copy.size();i++){
            MessageObject m=copy.get(i);
            if(m==null || m.currentAccount!=account || m.messageOwner==null || m.getId()==0
                    || !unique.add(m.getDialogId()+":"+m.getId()))throw new IllegalArgumentException("Foreign selection");
            ids[i]=m.getId();peers[i]=m.getDialogId();
        }
        messages=Collections.unmodifiableList(copy);
        if(!valid())throw new IllegalArgumentException("Retired selection");
    }
    /** Background dispatch checks ownership without reading the UI host or mutable selection list. */
    public boolean ownsAccount() {
        UserConfig user=UserConfig.getInstance(account);
        return owner>0&&user.isClientActivated()&&user.getClientUserId()==owner&&user.loginTime==login
                &&UserConfig.selectedAccount==account&&!SharedConfig.appLocked&&!NiagramConfig.accountOff(account)
                &&NiagramRestrictedAccess.current(access)&&NiagramRestrictedAccess.fullUi();
    }
    public boolean valid() {
        if(!ownsAccount()||!host.getAsBoolean())return false;
        for(int i=0;i<messages.size();i++){
            MessageObject m=messages.get(i);
            if(m.currentAccount!=account || m.messageOwner==null || m.getId()!=ids[i] || m.getDialogId()!=peers[i]
                    || m.deleted || m.isSponsored() || m.isEphemeral())return false;
        }
        return true;
    }
    public boolean forwardable() {
        if(!valid())return false;
        for(MessageObject m:messages)
            if(!NiagramPermanentForward.canShow(account,m,true,null))return false;
        return true;
    }
    public boolean repostable() {
        if(!forwardable())return false;
        for(MessageObject m:messages)if(!NiagramRepostDraft.eligible(account,m))return false;
        return true;
    }
    public boolean copyable() {
        if(!valid())return false;
        for(MessageObject m:messages)if(m.messageOwner.noforwards
                || MessagesController.getInstance(account).isPeerNoForwards(m.getDialogId()))return false;
        return true;
    }
    public int size(){return messages.size();}
    public MessageObject get(int index){return messages.get(index);}
    public ArrayList<MessageObject> messages(){return new ArrayList<>(messages);}
}
