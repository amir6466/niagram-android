package org.telegram.messenger;

import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;
import java.util.*;
import java.util.regex.*;

/** Entity offsets are rebuilt from returned tagged ranges, never copied onto translated text. */
public final class NiagramXfEntities {
    private static final int MAX_NATIVE_ENTITIES=100;
    private static final Pattern RAW_MARKER = Pattern.compile("</?(nxf\\d*-)",Pattern.CASE_INSENSITIVE);
    private static String marker(String text) {
        HashSet<String> used=new HashSet<>();Matcher found=RAW_MARKER.matcher(text);
        while(found.find())used.add(found.group(1).toLowerCase(Locale.ROOT));
        for(int i=0;;i++){String candidate=i==0?"nxf-":"nxf"+i+"-";if(!used.contains(candidate))return candidate;}
    }
    private NiagramXfEntities() {}
    private static boolean boundary(String text,int at){return at>=0&&at<=text.length()&&!(at>0&&at<text.length()&&Character.isHighSurrogate(text.charAt(at-1))&&Character.isLowSurrogate(text.charAt(at)));}
    public static String encode(TLRPC.TL_textWithEntities source) {
        String text=source.text; if(text==null||text.length()>32768)throw new IllegalArgumentException("Text is too long");
        String marker=marker(text);
        TreeMap<Integer,ArrayList<String>> events=new TreeMap<>(); int index=0;
        for(TLRPC.MessageEntity entity:source.entities){
            if(index>=100)break;
            if(entity.offset>=0&&entity.length>0&&(long)entity.offset+entity.length<=text.length()&&boundary(text,entity.offset)&&boundary(text,entity.offset+entity.length)){
                events.computeIfAbsent(entity.offset,k->new ArrayList<>()).add("<"+marker+index+">");
                events.computeIfAbsent(entity.offset+entity.length,k->new ArrayList<>()).add(0,"</"+marker+index+">");
            }index++;
        }
        StringBuilder result=new StringBuilder();int last=0;for(Map.Entry<Integer,ArrayList<String>> event:events.entrySet()){result.append(text,last,event.getKey());for(String tag:event.getValue())result.append(tag);last=event.getKey();}result.append(text,last,text.length());return result.toString();
    }
    private static TLRPC.MessageEntity copy(TLRPC.MessageEntity entity) {
        SerializedData output=new SerializedData();entity.serializeToStream(output);SerializedData input=new SerializedData(output.toByteArray());TLRPC.MessageEntity result=TLRPC.MessageEntity.TLdeserialize(input,input.readInt32(true),true);input.cleanup();output.cleanup();return result;
    }
    public static TLRPC.TL_textWithEntities snapshot(TLRPC.TL_textWithEntities source){TLRPC.TL_textWithEntities result=new TLRPC.TL_textWithEntities();result.text=source.text;if(source.entities!=null)for(TLRPC.MessageEntity e:source.entities)result.entities.add(copy(e));return result;}
    public static TLRPC.TL_textWithEntities decode(String tagged,TLRPC.TL_textWithEntities source) {
        TLRPC.TL_textWithEntities result=new TLRPC.TL_textWithEntities();result.text=tagged;
        Matcher matcher=Pattern.compile("<\\s*(/?)\\s*"+Pattern.quote(marker(source.text))+"\\s*(\\d+)\\s*>",Pattern.CASE_INSENSITIVE).matcher(tagged);StringBuilder plain=new StringBuilder();HashMap<Integer,Integer> starts=new HashMap<>(),ends=new HashMap<>();HashSet<Integer> invalid=new HashSet<>();int last=0;
        while(matcher.find()){plain.append(tagged,last,matcher.start());int id;try{id=Integer.parseInt(matcher.group(2));}catch(NumberFormatException bad){last=matcher.end();continue;}if(id<100&&id<source.entities.size()&&validEntity(source.text,source.entities.get(id))){Map<Integer,Integer> map=matcher.group(1).isEmpty()?starts:ends;if(map.put(id,plain.length())!=null)invalid.add(id);}last=matcher.end();}
        plain.append(tagged,last,tagged.length());result.text=plain.toString();
        for(Map.Entry<Integer,Integer> start:starts.entrySet()){int id=start.getKey();Integer end=ends.get(id);if(end==null||end<=start.getValue()||invalid.contains(id)||!boundary(result.text,start.getValue())||!boundary(result.text,end))continue;TLRPC.MessageEntity entity=copy(source.entities.get(id));entity.offset=start.getValue();entity.length=end-start.getValue();result.entities.add(entity);}
        result.entities.sort((a,b)->Integer.compare(a.offset,b.offset));return result;
    }
    public static TLRPC.TL_messages_translateText nativeRequest(TLRPC.TL_textWithEntities source,String language,boolean keep) {
        if(source==null||source.text==null||source.text.isEmpty()||source.text.length()>NiagramXfApi.MAX_TEXT||language==null||language.isEmpty()||keep&&source.entities!=null&&source.entities.size()>MAX_NATIVE_ENTITIES)throw new IllegalArgumentException("Invalid translation text");
        TLRPC.TL_messages_translateText request=new TLRPC.TL_messages_translateText();request.flags|=2;request.to_lang=language;
        TLRPC.TL_textWithEntities value=new TLRPC.TL_textWithEntities();value.text=source.text;
        if(keep&&source.entities!=null)for(TLRPC.MessageEntity entity:source.entities){if(!validEntity(source.text,entity))throw new IllegalArgumentException("Invalid translation entity");value.entities.add(copy(entity));}
        request.text.add(value);return request;
    }
    private static boolean validEntity(String text,TLRPC.MessageEntity entity){return entity!=null&&entity.offset>=0&&entity.length>0&&(long)entity.offset+entity.length<=text.length()&&boundary(text,entity.offset)&&boundary(text,entity.offset+entity.length);}
    public static TLRPC.TL_textWithEntities nativeResult(TLRPC.TL_textWithEntities source,boolean keep) {
        if(source==null||source.text==null||source.text.length()>NiagramXfApi.MAX_REPLY||keep&&source.entities!=null&&source.entities.size()>MAX_NATIVE_ENTITIES)throw new IllegalArgumentException("Invalid translation response");
        TLRPC.TL_textWithEntities value=new TLRPC.TL_textWithEntities();value.text=source.text;
        if(keep&&source.entities!=null)for(TLRPC.MessageEntity entity:source.entities)if(validEntity(source.text,entity))value.entities.add(copy(entity));
        return value;
    }
    public static TLRPC.TL_textWithEntities display(TLRPC.TL_textWithEntities source,TLRPC.TL_textWithEntities translated,boolean automatic) {
        int mode=NiagramXfTranslator.preferences().getInt("TranslatorMode",0);if(mode!=2&&(automatic||mode!=1))return translated;
        TLRPC.TL_textWithEntities result=new TLRPC.TL_textWithEntities();result.text=source.text+"\n\n"+translated.text;
        for(TLRPC.MessageEntity e:source.entities)result.entities.add(copy(e));for(TLRPC.MessageEntity e:translated.entities){TLRPC.MessageEntity c=copy(e);c.offset+=source.text.length()+2;result.entities.add(c);}return result;
    }
}
