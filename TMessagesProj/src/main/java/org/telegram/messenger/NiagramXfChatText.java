package org.telegram.messenger;
import android.text.SpannedString;
import org.telegram.tgnet.TLRPC;
import java.util.*;

/** Sources are copied from ordinary already loaded messages; no history fetch is performed. */
public final class NiagramXfChatText {
    private NiagramXfChatText(){}
    public static TLRPC.TL_textWithEntities source(int account,CharSequence text,boolean formatted){TLRPC.TL_textWithEntities value=new TLRPC.TL_textWithEntities();value.text=text==null?"":text.toString();if(formatted&&text!=null){CharSequence[] copy={new SpannedString(text)};ArrayList<TLRPC.MessageEntity> entities=MediaDataController.getInstance(account).getEntities(copy,true,!NiagramXfConfig.global().getBoolean("DisableMarkdown",false));if(entities!=null)value.entities=entities;value.text=copy[0]==null?"":copy[0].toString();}return value;}
    public static List<String> context(int account,long dialog,long topic,MessageObject selected,List<MessageObject> loaded){if(loaded==null||dialog==0||DialogObject.isEncryptedDialog(dialog)||MessagesController.getInstance(account).isPeerNoForwards(dialog))return Collections.emptyList();if(selected!=null)return NiagramXfTranslator.context(account,selected,loaded);ArrayList<MessageObject> ordinary=new ArrayList<>();for(MessageObject message:loaded)if(NiagramXfTranslator.ordinary(account,message)&&message.getDialogId()==dialog&&message.getTopicId()==topic&&message.messageOwner.message!=null&&!message.messageOwner.message.isEmpty())ordinary.add(message);ordinary.sort((a,b)->Integer.compare(a.getId(),b.getId()));ArrayList<String> result=new ArrayList<>();int chars=0;for(int i=ordinary.size()-1;i>=0&&result.size()<10;i--){String line=ordinary.get(i).messageOwner.message;if(line.length()+chars>16384)break;result.add(0,line);chars+=line.length();}return result;}
}
