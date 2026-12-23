package org.telegram.messenger;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.tl.TL_iv;
import java.util.*;
import java.lang.reflect.*;

/** Bounded clone/leaf traversal. Photos, documents, poll options and URL destinations remain native. */
public final class NiagramXfRichText {
    private NiagramXfRichText() {}
    public static TL_iv.RichMessage copy(TL_iv.RichMessage source){
        SerializedData size=new SerializedData(true);source.serializeToStream(size);int count=size.length();size.cleanup();if(count>2097152)throw new IllegalArgumentException("Rich message is too large");
        SerializedData bytes=new SerializedData(count);source.serializeToStream(bytes);SerializedData input=new SerializedData(bytes.toByteArray());TL_iv.RichMessage result=TL_iv.RichMessage.TLdeserialize(input,input.readInt32(true),true);input.cleanup();bytes.cleanup();return result;
    }
    public static ArrayList<TL_iv.textPlain> leaves(TL_iv.RichMessage message){ArrayList<TL_iv.textPlain> result=new ArrayList<>();Set<Object> seen=Collections.newSetFromMap(new IdentityHashMap<>());int[] budget={0,0};walk(message,result,seen,budget,0);return result;}
    private static void walk(Object value,ArrayList<TL_iv.textPlain> result,Set<Object> seen,int[] budget,int depth){
        if(value==null)return;if(depth>64||++budget[0]>20000)throw new IllegalArgumentException("Rich message is too deep");
        if(!seen.add(value))return;
        if(value instanceof TL_iv.textPlain){TL_iv.textPlain leaf=(TL_iv.textPlain)value;if(leaf.text!=null&&!leaf.text.trim().isEmpty()){if(leaf.text.length()>32768||result.size()>=2000||(budget[1]+=leaf.text.length())>1048576)throw new IllegalArgumentException("Rich message exceeds translation limits");result.add(leaf);}return;}
        if(value instanceof List){for(Object child:(List<?>)value)walk(child,result,seen,budget,depth+1);return;}
        if(!(value instanceof TLObject)||!value.getClass().getName().startsWith(TL_iv.class.getName()+"$"))return;
        for(Field field:value.getClass().getFields()){if(Modifier.isStatic(field.getModifiers())||field.getType().isPrimitive())continue;try{Object child=field.get(value);if(child instanceof TLObject||child instanceof List)walk(child,result,seen,budget,depth+1);}catch(IllegalAccessException ignored){}}
    }
}
