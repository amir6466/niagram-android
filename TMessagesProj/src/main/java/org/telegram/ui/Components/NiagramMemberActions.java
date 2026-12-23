package org.telegram.ui.Components;

import org.telegram.messenger.*;
import org.telegram.tgnet.*;
import org.telegram.ui.*;
import org.telegram.ui.ActionBar.*;
import java.util.function.BooleanSupplier;

/** BGram message-member shortcuts; rights and requests remain native, bound to one owner. */
public final class NiagramMemberActions {
    private final BaseFragment host;
    private final int account,login;
    private final long owner,chatId,userId;
    private final BooleanSupplier scope;
    private int request;
    private boolean closed;
    public NiagramMemberActions(BaseFragment host,long chatId,long userId,BooleanSupplier scope){
        this.host=host;this.account=host.getCurrentAccount();this.chatId=chatId;this.userId=userId;this.scope=scope;
        UserConfig user=UserConfig.getInstance(account);owner=user.getClientUserId();login=user.loginTime;
    }
    private boolean owns(){UserConfig u=UserConfig.getInstance(account);return !closed&&!host.isFinished&&host.getParentActivity()!=null
            &&host.getCurrentAccount()==account&&scope.getAsBoolean()&&!SharedConfig.appLocked&&!NiagramConfig.accountOff(account)
            &&u.isClientActivated()&&u.getClientUserId()==owner&&u.loginTime==login&&!MessagesController.getInstance(account).isFrozen();}
    public static boolean allowed(TLRPC.Chat chat,Object participant,long target,long self,int action){
        if(chat==null||target<=0||target==self||ChatObject.isNotInChat(chat))return false;
        if(ChatObject.isChannel(chat)){
            TLRPC.ChannelParticipant p=participant instanceof TLRPC.ChannelParticipant?(TLRPC.ChannelParticipant)participant:
                    participant instanceof TLRPC.TL_chatChannelParticipant?((TLRPC.TL_chatChannelParticipant)participant).channelParticipant:null;
            boolean privileged=p instanceof TLRPC.TL_channelParticipantAdmin||p instanceof TLRPC.TL_channelParticipantCreator;
            boolean editable=!privileged||p.can_edit;
            if(action==0)return ChatObject.canAddAdmins(chat)&&editable&&!(p instanceof TLRPC.TL_channelParticipantCreator);
            if(action==1)return chat.megagroup&&!chat.gigagroup&&ChatObject.canBlockUsers(chat)&&editable;
            return ChatObject.canBlockUsers(chat)&&editable;
        }
        if(action==0||action==1)return chat.creator&&!(participant instanceof TLRPC.TL_chatParticipantCreator);
        TLRPC.ChatParticipant p=participant instanceof TLRPC.ChatParticipant?(TLRPC.ChatParticipant)participant:null;
        return chat.creator||p instanceof TLRPC.TL_chatParticipant&&(ChatObject.canBlockUsers(chat)||p.inviter_id==self);
    }
    public static Object cached(int account,long chatId,long target){
        TLRPC.ChatFull full=MessagesController.getInstance(account).getChatFull(chatId);
        if(full!=null&&full.participants!=null)for(TLRPC.ChatParticipant p:full.participants.participants)if(p.user_id==target)
            return p instanceof TLRPC.TL_chatChannelParticipant?((TLRPC.TL_chatChannelParticipant)p).channelParticipant:p;
        // Do not call getParticipant(): the native empty-cache branch dereferences a null admin map.
        return null;
    }
    public void open(int action){
        if(!owns()||action<0||action>2)return;MessagesController controller=MessagesController.getInstance(account);
        TLRPC.Chat chat=controller.getChat(chatId);TLRPC.User user=controller.getUser(userId);if(chat==null||user==null)return;
        if(ChatObject.isChannel(chat)){
            TLRPC.TL_channels_getParticipant req=new TLRPC.TL_channels_getParticipant();req.channel=controller.getInputChannel(chatId);req.participant=controller.getInputPeer(user);
            request=ConnectionsManager.getInstance(account).sendRequest(req,(response,error)->AndroidUtilities.runOnUIThread(()->{
                request=0;if(!owns())return;
                if(error!=null||!(response instanceof TLRPC.TL_channels_channelParticipant)){failure();return;}
                TLRPC.TL_channels_channelParticipant result=(TLRPC.TL_channels_channelParticipant)response;
                if(result.participant==null||result.participant.peer==null||result.participant.peer.user_id!=userId){failure();return;}
                perform(action,result.participant);
            }));ConnectionsManager.getInstance(account).bindRequestToGuid(request,host.getClassGuid());
        }else{
            Object participant=cached(account,chatId,userId);if(participant==null){failure();return;}perform(action,participant);
        }
    }
    private void failure(){if(owns())BulletinFactory.of(host).createErrorBulletin(LocaleController.getString(R.string.ErrorOccurred)).show();}
    private void perform(int action,Object participant){
        if(!owns())return;MessagesController controller=MessagesController.getInstance(account);TLRPC.Chat chat=controller.getChat(chatId);
        TLRPC.User user=controller.getUser(userId);if(user==null||!allowed(chat,participant,userId,owner,action)){failure();return;}
        TLRPC.ChannelParticipant channel=participant instanceof TLRPC.ChannelParticipant?(TLRPC.ChannelParticipant)participant:null;
        Runnable rights=()->{
            if(!owns()||!allowed(controller.getChat(chatId),participant,userId,owner,action))return;
            ChatRightsEditActivity editor=new ChatRightsEditActivity(userId,chatId,channel==null?null:channel.admin_rights,
                    chat.default_banned_rights,channel==null?null:channel.banned_rights,channel==null?"":channel.rank,action,true,false,null);
            editor.setCurrentAccount(account);host.presentFragment(editor);
        };
        if(action==2){
            host.showDialog(new AlertDialog.Builder(host.getParentActivity(),host.getResourceProvider()).setTitle(UserObject.getUserName(user))
                    .setMessage(LocaleController.getString(R.string.KickFromGroup)+"\n"+LocaleController.getString(R.string.AreYouSure))
                    .setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.OK),(d,w)->{
                        if(owns()&&allowed(controller.getChat(chatId),participant,userId,owner,2))controller.deleteParticipantFromChat(chatId,user);
                    }).create());
        }else if(action==1&&(participant instanceof TLRPC.TL_chatParticipantAdmin||participant instanceof TLRPC.TL_channelParticipantAdmin)){
            host.showDialog(new AlertDialog.Builder(host.getParentActivity(),host.getResourceProvider()).setTitle(LocaleController.getString(R.string.AppName))
                    .setMessage(LocaleController.formatString("AdminWillBeRemoved",R.string.AdminWillBeRemoved,UserObject.getUserName(user)))
                    .setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.OK),(d,w)->rights.run()).create());
        }else rights.run();
    }
    public void close(){closed=true;if(request!=0){ConnectionsManager.getInstance(account).cancelRequest(request,true);request=0;}}
}
