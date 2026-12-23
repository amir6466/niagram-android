package org.telegram.messenger;
import java.util.*;

/** Ordinary-message local presentation IDs, stored in the canonical per-account/per-UID Moments preferences. */
public final class NiagramXfLocalHidden {
    private static final String KEY="LocalHiddenMessageIds";public static final int MAX=20000;
    private NiagramXfLocalHidden(){}
    private static String key(MessageObject message){return message.getDialogId()+":"+message.getId();}
    public static boolean contains(MessageObject message){if(!NiagramXfMoments.ordinary(message)||message.getId()<=0)return false;try{return NiagramXfMoments.prefs(message.currentAccount).getStringSet(KEY,Collections.emptySet()).contains(key(message));}catch(RuntimeException retired){return false;}}
    public static int size(int account){try{return NiagramXfMoments.prefs(account).getStringSet(KEY,Collections.emptySet()).size();}catch(RuntimeException retired){return 0;}}
    public static boolean hide(List<MessageObject> messages,java.util.function.BooleanSupplier scope){
        if(messages==null||messages.isEmpty()||scope==null||!scope.getAsBoolean())return false;int account=messages.get(0).currentAccount;NiagramXfMoments.Owner owner=new NiagramXfMoments.Owner(account);if(!owner.live())return false;
        HashSet<String> next=new HashSet<>(owner.preferences().getStringSet(KEY,Collections.emptySet()));
        for(MessageObject message:messages){if(message==null||message.currentAccount!=account||!NiagramXfMediaActions.eligible(message)||message.getId()<=0)return false;next.add(key(message));if(next.size()>MAX)return false;}
        if(!owner.live()||!scope.getAsBoolean())return false;owner.preferences().edit().putStringSet(KEY,next).apply();NiagramXfFilters.invalidate();return true;
    }
    public static void clear(NiagramXfMoments.Owner owner){if(owner==null||!owner.live())return;owner.preferences().edit().remove(KEY).apply();NiagramXfFilters.invalidate();NotificationCenter.getInstance(owner.account).postNotificationName(NotificationCenter.updateInterfaces,MessagesController.UPDATE_MASK_ALL);}
}
