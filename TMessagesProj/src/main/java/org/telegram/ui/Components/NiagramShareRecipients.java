package org.telegram.ui.Components;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NiagramDialogFlags;
import org.telegram.messenger.NiagramHiddenChats;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import java.util.ArrayList;
import java.util.HashSet;

/** BGram's thirteen recipient categories, followed by native permission checks in ShareAlert. */
public final class NiagramShareRecipients {
    public static final String PREF="BIFTOR_SHAREMENU_TAB_CONFIG";
    public static final String DEFAULT="BwAAAAdDT05UQUNUA0FMTAVVU0VSUwAACENIQU5ORUxTAAAACUFMTEdST1VQUwAABkFETUlOUwAEQk9UUwAAAA==";
    public static final NiagramMessageMenu.Entry[] TABS={
        new NiagramMessageMenu.Entry("CONTACT",R.string.Contacts,R.drawable.niagram_share_tab_contact),
        new NiagramMessageMenu.Entry("ALL",R.string.All,R.drawable.niagram_share_tab_all),
        new NiagramMessageMenu.Entry("USERS",R.string.Users,R.drawable.niagram_share_tab_user),
        new NiagramMessageMenu.Entry("ALLGROUPS",R.string.AllGroups,R.drawable.niagram_share_tab_all_groups),
        new NiagramMessageMenu.Entry("ADMINGROUPS",R.string.AdminGroups,R.drawable.niagram_share_tab_group_admin),
        new NiagramMessageMenu.Entry("OWNGROUPS",R.string.OwnGroups,R.drawable.niagram_share_tab_own_group),
        new NiagramMessageMenu.Entry("CHANNELS",R.string.Channels,R.drawable.niagram_share_tab_channel),
        new NiagramMessageMenu.Entry("OWNCHANNELS",R.string.OwnChannels,R.drawable.niagram_share_tab_own_channel),
        new NiagramMessageMenu.Entry("BOTS",R.string.Bots,R.drawable.niagram_share_tab_bot),
        new NiagramMessageMenu.Entry("ADMINS",R.string.AllAdmins,R.drawable.niagram_share_tab_admin),
        new NiagramMessageMenu.Entry("HIDDEN_CHATS",R.string.BiftorHiddenChats,R.drawable.niagram_share_tab_null),
        new NiagramMessageMenu.Entry("SECRETS",R.string.Secrets,R.drawable.niagram_share_tab_secret),
        new NiagramMessageMenu.Entry("FAVS",R.string.Favorites,R.drawable.niagram_share_tab_favs)
    };
    public static ArrayList<NiagramMessageMenu.Entry> tabs(String encoded){
        ArrayList<String> order=NiagramMessageMenu.decode(encoded);if(order==null||order.isEmpty())order=NiagramMessageMenu.decode(DEFAULT);
        ArrayList<NiagramMessageMenu.Entry> out=new ArrayList<>();
        for(String key:order)for(NiagramMessageMenu.Entry tab:TABS)if(key.equals(tab.key)){out.add(tab);break;}
        if(out.isEmpty())for(NiagramMessageMenu.Entry tab:TABS)if(tab.key.equals("ALL"))out.add(tab);
        return out;
    }
    public static ArrayList<TLRPC.Dialog> candidates(int account,String category,MessagesController.DialogFilter filter,NiagramHiddenChats.Session hidden){
        MessagesController mc=MessagesController.getInstance(account);ArrayList<TLRPC.Dialog> source=new ArrayList<>(mc.getNiagramAllDialogsRaw());
        if(category.equals("CONTACT")){
            HashSet<Long> present=new HashSet<>();for(TLRPC.Dialog dialog:source)if(dialog!=null)present.add(dialog.id);
            for(TLRPC.TL_contact contact:ContactsController.getInstance(account).contacts)if(contact!=null&&contact.user_id>0&&present.add(contact.user_id)){
                TLRPC.TL_dialog dialog=new TLRPC.TL_dialog();dialog.id=contact.user_id;source.add(dialog);
            }
        }
        ArrayList<TLRPC.Dialog> result=new ArrayList<>();HashSet<Long> seen=new HashSet<>();
        for(TLRPC.Dialog dialog:source)if(dialog instanceof TLRPC.TL_dialog&&seen.add(dialog.id)&&matches(account,category,filter,hidden,dialog))result.add(dialog);
        if(filter!=null)result.sort((a,b)->{
            int ai=filter.pinnedDialogs.indexOfKey(a.id),bi=filter.pinnedDialogs.indexOfKey(b.id);
            return ai<0&&bi<0?0:ai<0?1:bi<0?-1:Integer.compare(filter.pinnedDialogs.valueAt(ai),filter.pinnedDialogs.valueAt(bi));
        });
        return result;
    }
    public static boolean matches(int account,String category,MessagesController.DialogFilter filter,NiagramHiddenChats.Session session,TLRPC.Dialog dialog){
        if(dialog==null||dialog.id==0||!UserConfig.getInstance(account).isClientActivated())return false;
        boolean hidden;try{hidden=NiagramDialogFlags.isHidden(account,dialog.id);}catch(IllegalStateException e){return false;}
        if(category.equals("HIDDEN_CHATS"))return hidden&&session!=null&&session.validFor(account);
        if(hidden)return false;
        MessagesController mc=MessagesController.getInstance(account);
        if(filter!=null)return !filter.locked&&filter.includesDialog(AccountInstance.getInstance(account),dialog.id,dialog);
        if(DialogObject.isEncryptedDialog(dialog.id)){
            TLRPC.EncryptedChat encrypted=mc.getEncryptedChat(DialogObject.getEncryptedChatId(dialog.id));
            return encrypted instanceof TLRPC.TL_encryptedChat&&(category.equals("ALL")||category.equals("SECRETS")||category.equals("USERS")||category.equals("FAVS")&&NiagramDialogFlags.isFavorite(account,dialog.id));
        }
        if(category.equals("ALL"))return true;
        if(category.equals("FAVS"))return NiagramDialogFlags.isFavorite(account,dialog.id);
        if(DialogObject.isUserDialog(dialog.id)){
            TLRPC.User user=mc.getUser(dialog.id);if(user==null)return false;
            if(category.equals("BOTS"))return user.bot;
            if(category.equals("USERS"))return !user.bot;
            if(category.equals("CONTACT"))return !user.bot&&ContactsController.getInstance(account).contactsDict.get(dialog.id)!=null;
            return false;
        }
        TLRPC.Chat chat=mc.getChat(-dialog.id);if(chat==null)return false;
        boolean channel=ChatObject.isChannel(chat)&&!chat.megagroup,group=!channel;
        switch(category){
            case "ALLGROUPS":return group;case "ADMINGROUPS":return group&&ChatObject.hasAdminRights(chat);
            case "OWNGROUPS":return group&&chat.creator;case "CHANNELS":return channel;
            case "OWNCHANNELS":return channel&&chat.creator;case "ADMINS":return ChatObject.hasAdminRights(chat);
            default:return false;
        }
    }
}
