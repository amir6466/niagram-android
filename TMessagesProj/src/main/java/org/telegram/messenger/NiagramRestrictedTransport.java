package org.telegram.messenger;

import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

/** Final native RPC boundary. A restricted text permit belongs to one exact in-memory request object. */
public final class NiagramRestrictedTransport {
    private static final WeakHashMap<TLObject,Permit> permits=new WeakHashMap<>();
    private NiagramRestrictedTransport(){}
    private static final WeakHashMap<TLObject,ContactPermit> contactPermits=new WeakHashMap<>();
    private static final WeakHashMap<NiagramReactionRpc,ReactionPermit> reactionPermits=new WeakHashMap<>();
    private static final class ReactionPermit {
        final int account;final NiagramRestrictedAccess.Token token;BooleanSupplier guard;boolean used;
        ReactionPermit(int account,NiagramRestrictedAccess.Token token,BooleanSupplier guard){this.account=account;this.token=token;this.guard=guard;}
    }
    /** Job reads and sends both require an original FULL lease and a one-shot live job guard. */
    public static boolean issueReaction(NiagramReactionRpc request,int account,NiagramRestrictedAccess.Token token,BooleanSupplier guard){
        synchronized(NiagramRestrictedAccess.class){synchronized(permits){
            if(request==null||reactionPermits.containsKey(request)||!contactOrigin(account,token,guard)||request.selfPeer&&request.dialog!=token.owner)return false;
            reactionPermits.put(request,new ReactionPermit(account,token,guard));return true;
        }}
    }
    public static void retireReaction(NiagramReactionRpc request){
        synchronized(permits){ReactionPermit permit=reactionPermits.get(request);if(permit!=null){permit.used=true;permit.guard=null;}}
    }
    private static final java.util.HashMap<Integer,Long> contactResolveTimes=new java.util.HashMap<>();
    /** Only explicit file-import jobs issue these one-shot, exact-payload permits. */
    private static final class ContactPermit {
        final int account;final NiagramRestrictedAccess.Token token;BooleanSupplier guard;
        final java.util.ArrayList<String> payload;boolean used;
        ContactPermit(int account,NiagramRestrictedAccess.Token token,BooleanSupplier guard,java.util.ArrayList<String> payload){
            this.account=account;this.token=token;this.guard=guard;this.payload=payload;
        }
    }
    private static boolean contactOrigin(int account,NiagramRestrictedAccess.Token token,BooleanSupplier guard){
        if(token==null||token.account!=account||account!=UserConfig.selectedAccount
                ||!NiagramRestrictedAccess.current(token)||NiagramRestrictedAccess.mode(account)!=NiagramRestrictedAccess.Mode.FULL||guard==null)return false;
        try{return guard.getAsBoolean();}catch(RuntimeException invalid){return false;}
    }
    private static boolean contactPhone(String phone){return phone!=null&&phone.matches("\\+[1-9][0-9]{1,14}");}
    private static java.util.ArrayList<String> contactPayload(TLObject request){
        java.util.ArrayList<String> value=new java.util.ArrayList<>();
        if(request instanceof TLRPC.TL_contacts_resolvePhone){
            String phone=((TLRPC.TL_contacts_resolvePhone)request).phone;
            if(!contactPhone(phone))return null;
            value.add("resolve");value.add(phone);return value;
        }
        if(!(request instanceof TLRPC.TL_contacts_importContacts))return null;
        TLRPC.TL_contacts_importContacts contacts=(TLRPC.TL_contacts_importContacts)request;
        if(contacts.contacts==null||contacts.contacts.isEmpty()||contacts.contacts.size()>500)return null;
        java.util.HashSet<Long> ids=new java.util.HashSet<>();java.util.HashSet<String> phones=new java.util.HashSet<>();
        value.add("import");
        for(TLRPC.TL_inputPhoneContact row:contacts.contacts){
            if(row==null||row.client_id<=0||!ids.add(row.client_id)||!contactPhone(row.phone)||!phones.add(row.phone)
                    ||row.first_name==null||row.last_name==null||row.flags!=0||row.note!=null)return null;
            value.add(Long.toString(row.client_id));value.add(row.phone);value.add(row.first_name);value.add(row.last_name);
        }
        return value;
    }
    private static boolean issueContact(TLObject request,int account,NiagramRestrictedAccess.Token token,BooleanSupplier guard){
        synchronized(NiagramRestrictedAccess.class){synchronized(permits){
            if(permits.containsKey(request)||contactPermits.containsKey(request)||!contactOrigin(account,token,guard))return false;
            java.util.ArrayList<String> payload=contactPayload(request);if(payload==null)return false;
            contactPermits.put(request,new ContactPermit(account,token,guard,payload));return true;
        }}
    }
    public static boolean issueContactImport(TLRPC.TL_contacts_importContacts request,int account,NiagramRestrictedAccess.Token token,BooleanSupplier guard){
        return issueContact(request,account,token,guard);
    }
    public static boolean issueContactResolve(TLRPC.TL_contacts_resolvePhone request,int account,NiagramRestrictedAccess.Token token,BooleanSupplier guard){
        return issueContact(request,account,token,guard);
    }

    /** Release callbacks on cancellation or completion, including a request cancelled before the JNI queue. */
    public static void retireContactRequest(TLObject request){
        synchronized(permits){
            ContactPermit contact=contactPermits.get(request);
            if(contact!=null){contact.used=true;contact.guard=null;contact.payload.clear();}
        }
    }

    private static final class Permit {
        final int account;final NiagramRestrictedAccess.Token token;final BooleanSupplier guard;
        final String text;final TLRPC.InputPeer peer;
        final boolean inactiveOrigin;
        final long enforcementGeneration;
        boolean used;
        Permit(int account,NiagramRestrictedAccess.Token token,BooleanSupplier guard,TLRPC.TL_messages_sendMessage request){
            this(account,token,guard,request,false);
        }
        Permit(int account,NiagramRestrictedAccess.Token token,BooleanSupplier guard,TLRPC.TL_messages_sendMessage request,boolean inactiveOrigin){
            this.account=account;this.token=token;this.guard=guard;text=request==null?null:request.message;peer=request==null?null:request.peer;
            this.inactiveOrigin=inactiveOrigin;
            enforcementGeneration=inactiveOrigin?NiagramRestrictedAccess.enforcementGeneration():-1;
        }
    }
    static void issue(TLRPC.TL_messages_sendMessage request,int account,NiagramRestrictedAccess.Token token,BooleanSupplier guard){
        synchronized(permits){if(permits.containsKey(request))throw new IllegalStateException("One restricted RPC permit");permits.put(request,new Permit(account,token,guard,request));}
    }
    /** Captures the original active or inactive session before stageQueue work; later unlocks cannot revive it. */
    public static void remember(int account,TLObject request){
        if(request==null||!outgoingAction(request))return;
        synchronized(NiagramRestrictedAccess.class){synchronized(permits){
            if(!permits.containsKey(request)&&!contactPermits.containsKey(request))permits.put(request,new Permit(account,NiagramRestrictedAccess.capture(account),null,null,!NiagramRestrictedAccess.featureActive()));
        }}
    }
    /** Invoked with the Access monitor held immediately before native_sendRequest, after queueing/serialization. */
    public static boolean allow(int account,TLObject request){
        if(request==null)return false;
        synchronized(permits){
            if(request instanceof NiagramReactionRpc){
                ReactionPermit reaction=reactionPermits.get(request);
                if(reaction==null||reaction.used)return false;
                reaction.used=true;BooleanSupplier origin=reaction.guard;reaction.guard=null;
                return reaction.account==account&&contactOrigin(account,reaction.token,origin);
            }
            ContactPermit contact=contactPermits.get(request);
            if(contact!=null){
                if(contact.used)return false;
                contact.used=true;
                BooleanSupplier originGuard=contact.guard;contact.guard=null;
                boolean exact;
                try{exact=contact.payload.equals(contactPayload(request));}catch(RuntimeException invalid){exact=false;}
                finally{contact.payload.clear();}
                if(contact.account!=account||!contactOrigin(account,contact.token,originGuard)
                        ||!exact)return false;
                if(request instanceof TLRPC.TL_contacts_resolvePhone){
                    long now=android.os.SystemClock.elapsedRealtime();Long previous=contactResolveTimes.get(account);
                    if(previous!=null&&(now<previous||now-previous<3000))return false;
                    contactResolveTimes.put(account,now);
                }
                return true;
            }
            Permit permit=permits.get(request);
            if(permit!=null){
                if(permit.account!=account)return false;
                if(permit.inactiveOrigin){
                    if(permit.enforcementGeneration!=NiagramRestrictedAccess.enforcementGeneration()||NiagramRestrictedAccess.featureActive()||permit.token==null)return false;
                    UserConfig user=UserConfig.getInstance(account);
                    return user.getClientUserId()==permit.token.owner&&user.loginTime==permit.token.login;
                }
                if(!NiagramRestrictedAccess.current(permit.token))return false;
                if(permit.guard==null)return NiagramRestrictedAccess.mode(account)==NiagramRestrictedAccess.Mode.FULL;
                if(permit.used||!(request instanceof TLRPC.TL_messages_sendMessage))return false;
                TLRPC.TL_messages_sendMessage text=(TLRPC.TL_messages_sendMessage)request;
                if(!permit.text.equals(text.message)||permit.peer!=text.peer||!text.no_webpage||text.clear_draft||text.allow_paid_floodskip
                        ||text.allow_paid_stars!=0||text.flags!=2||text.reply_to!=null||text.reply_markup!=null
                        ||text.send_as!=null||!text.entities.isEmpty()||text.schedule_date!=0)return false;
                boolean valid;try{valid=permit.guard.getAsBoolean();}catch(RuntimeException failure){valid=false;}
                if(!valid)return false;
                permit.used=true;return true;
            }
        }
        if(!NiagramRestrictedAccess.featureActive()||NiagramRestrictedAccess.mode(account)==NiagramRestrictedAccess.Mode.FULL)return true;
        return !outgoingAction(request);
    }
    /** Receipt/control RPCs retain the native lifecycle, including encrypted service actions and once-media reads. */
    static boolean outgoingAction(TLObject request){
        return request instanceof org.telegram.tgnet.TLRPC.TL_contacts_importContacts
                ||request instanceof org.telegram.tgnet.TLRPC.TL_contacts_resolvePhone
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editChatAdmin
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendMessage
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendMedia
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_forwardMessages
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editChatTitle
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editChatPhoto
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_forwardMessage
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_startBot
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendInlineBotResult
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendInlineBotResult_layer199
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editMessage
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editMessage_layer226
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editInlineBotMessage
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_getBotCallbackAnswer
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editMessageWidgetData
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editInlineBotMessageWidgetData
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editWidgetData
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_saveDraft
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendMultiMedia
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendMultiMedia_layer199
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendVote
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editChatAbout
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editChatDefaultBannedRights
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_requestUrlAuth
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_acceptUrlAuth
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendScheduledMessages
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendReaction
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendPaidReaction
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendWebViewData
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editExportedChatInvite
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendEncryptedFile
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendEncryptedMultiMedia
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendEncrypted
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_requestWebView
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_requestMainWebView
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_prolongWebView
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_requestAppWebView
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_requestSimpleWebView
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendWebViewResultMessage
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendBotRequestedPeer
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editQuickReplyShortcut
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_sendQuickReplyMessages
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_toggleTodoCompleted
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_editChatParticipantRank
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_addPollAnswer
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_deletePollAnswer
                ||request instanceof org.telegram.tgnet.TLRPC.TL_messages_requestChatJoinWebView
                ||request instanceof org.telegram.tgnet.tl.TL_ephemeral.TL_sendMessage
                ||request instanceof org.telegram.tgnet.tl.TL_ephemeral.TL_editMessage
                ||request instanceof org.telegram.tgnet.tl.TL_forum.TL_messages_editForumTopic
                ||request instanceof org.telegram.tgnet.tl.TL_stories.TL_stories_sendStory
                ||request instanceof org.telegram.tgnet.tl.TL_stories.TL_stories_editStory
                ||request instanceof org.telegram.tgnet.tl.TL_stories.TL_stories_sendReaction;
    }
}
