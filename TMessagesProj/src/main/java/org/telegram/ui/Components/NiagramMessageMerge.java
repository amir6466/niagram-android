package org.telegram.ui.Components;

import android.text.Spanned;
import android.text.SpannedString;
import android.text.TextUtils;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;
import org.telegram.messenger.*;
import org.telegram.tgnet.*;
import org.telegram.ui.ChatActivity;

/** Original BGram short-message merging; retain the input until the server acknowledges an edit. */
public final class NiagramMessageMerge {
    private boolean pending;
    private long generation;
    private int requestId;
    private Runnable delayed;

    public boolean start(ChatActivity host,ChatActivityEnterView composer,MessageObject last,CharSequence text,
            boolean notify,int scheduleDate,int repeat,long payStars,BooleanSupplier scope) {
        if(pending)return true;
        final int account=host.getCurrentAccount();
        if(!NiagramConfig.account(account).getBoolean("BIFTOR_MERGE_MSG",false)||!scope.getAsBoolean()
                ||scheduleDate!=0||repeat!=0||payStars!=0||text==null||text.length()==0||last==null||last.messageOwner==null
                ||last.currentAccount!=account||last.getDialogId()!=host.getDialogId()||DialogObject.isEncryptedDialog(host.getDialogId())
                ||last.deleted||last.isEphemeral()||last.scheduled||last.isSending()||!last.isSent()||!last.isOutOwner()
                ||last.type!=MessageObject.TYPE_TEXT||!last.isMediaEmpty()||!last.canEditMessage(host.getCurrentChat())
                ||last.replyMessageObject!=null||last.messageOwner.reply_to!=null||last.messageOwner.rich_message!=null
                ||TextUtils.isEmpty(last.messageText))return false;
        int chars=Math.max(20,Math.min(80,NiagramConfig.account(account).getInt("BIFTOR_MERGE_MSG_CHARS",30)));
        int seconds=Math.max(10,Math.min(60,NiagramConfig.account(account).getInt("BIFTOR_MERGE_MSG_TIME",20)));
        String incoming=text.toString();String previous=last.messageText.toString();
        if(incoming.length()>chars||previous.split("\n",2)[0].length()>=chars)return false;
        for(String prefix:new String[]{"@","!","/","|",".",",",">","<","#","*","`","__","www.","http://","https://"})
            if(incoming.startsWith(prefix))return false;
        final UserConfig user=UserConfig.getInstance(account);final long owner=user.getClientUserId();final int login=user.loginTime;
        final int id=last.getId(),date=last.messageOwner.edit_date!=0?last.messageOwner.edit_date:last.messageOwner.date;
        final long dialog=last.getDialogId();final String original=last.messageOwner.message;
        final ConnectionsManager connection=ConnectionsManager.getInstance(account);
        int age=connection.getCurrentTime()-date;
        if(owner<=0||!user.isClientActivated()||connection.getConnectionState()!=3||age<0||age>=seconds)return false;
        final SpannedString input=new SpannedString(text);
        final CharSequence[] combined={TextUtils.concat(last.messageText,"\n\n",input)};
        final ArrayList<TLRPC.MessageEntity> entities=MediaDataController.getInstance(account).getEntities(combined,true);
        if(combined[0].length()>MessagesController.getInstance(account).getMaxMessageLength())return false;
        final String body=combined[0].toString();
        final long token=++generation;pending=true;
        BooleanSupplier ownerAlive=()->UserConfig.getInstance(account).isClientActivated()
                &&UserConfig.getInstance(account).getClientUserId()==owner&&UserConfig.getInstance(account).loginTime==login
                &&!NiagramConfig.accountOff(account);
        BooleanSupplier validInput=()->pending&&token==generation&&ownerAlive.getAsBoolean()&&scope.getAsBoolean()
                &&composer.getParent()!=null&&sameInput(input,composer.getFieldText());
        BooleanSupplier valid=()->validInput.getAsBoolean()&&last.currentAccount==account
                &&!last.deleted&&last.getId()==id&&last.getDialogId()==dialog&&last.canEditMessage(host.getCurrentChat())
                &&TextUtils.equals(original,last.messageOwner.message)
                &&(last.messageOwner.edit_date!=0?last.messageOwner.edit_date:last.messageOwner.date)==date;
        delayed=()->{
            delayed=null;
            if(!valid.getAsBoolean()){finish(token);return;}
            TLRPC.TL_messages_getMessageEditData request=new TLRPC.TL_messages_getMessageEditData();
            request.peer=MessagesController.getInstance(account).getInputPeer(dialog);request.id=id;
            requestId=connection.sendRequest(request,(response,error)->AndroidUtilities.runOnUIThread(()->{
                requestId=0;
                if(!valid.getAsBoolean()){finish(token);return;}
                if(error!=null||!(response instanceof TLRPC.TL_messages_messageEditData)){finish(token);composer.niagramMergeFallback(notify);return;}
                requestId=SendMessagesHelper.getInstance(account).editMessage(last,body,false,host,entities,0,0,ownerAlive,success->{
                    requestId=0;
                    boolean same=validInput.getAsBoolean();finish(token);
                    if(success&&same)composer.niagramMergedMessageSent(input,notify);
                });
                if(requestId==0)finish(token);else connection.bindRequestToGuid(requestId,host.getClassGuid());
            }));
            connection.bindRequestToGuid(requestId,host.getClassGuid());
        };
        if(age>1)delayed.run();else AndroidUtilities.runOnUIThread(delayed,5000);
        return true;
    }
    private void finish(long token){if(token==generation){pending=false;delayed=null;}}
    public void cancel(int account){
        generation++;pending=false;
        if(delayed!=null){AndroidUtilities.cancelRunOnUIThread(delayed);delayed=null;}
        // Cancelling a transport does not undo an edit already accepted by the server. Keep the input.
        if(requestId!=0){ConnectionsManager.getInstance(account).cancelRequest(requestId,true);requestId=0;}
    }
    static boolean sameInput(Spanned original,CharSequence current){
        if(!TextUtils.equals(original,current))return false;
        Object[] before=original.getSpans(0,original.length(),Object.class);
        if(!(current instanceof Spanned))return before.length==0;
        Spanned after=(Spanned)current;Object[] now=after.getSpans(0,after.length(),Object.class);
        if(before.length!=now.length)return false;
        for(Object span:before)if(after.getSpanStart(span)!=original.getSpanStart(span)||after.getSpanEnd(span)!=original.getSpanEnd(span)
                ||after.getSpanFlags(span)!=original.getSpanFlags(span))return false;
        return true;
    }
}
