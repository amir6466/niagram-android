package org.telegram.messenger;
import org.telegram.tgnet.tl.TL_iv;
import java.util.*;

/** Read-only traversal of native Instant View RichText leaves. Never rewrites the cached page. */
public final class NiagramXfArticleText {
    private NiagramXfArticleText() {}
    public static ArrayList<String> collect(List<?> blocks) {
        LinkedHashSet<String> strings=new LinkedHashSet<>();Set<Object> visited=Collections.newSetFromMap(new IdentityHashMap<>());int[] budget={0,0};
        for(Object block:blocks)walk(block,strings,visited,budget,0);
        return new ArrayList<>(strings);
    }
    private static void add(String text,LinkedHashSet<String> strings,int[] budget){
        if(text==null||text.trim().isEmpty()||strings.contains(text))return;
        if(text.length()>32768||strings.size()>=2000||budget[1]+text.length()>1048576)throw new IllegalArgumentException("Article exceeds translation limits");
        strings.add(text);budget[1]+=text.length();
    }
    private static void walk(Object node,LinkedHashSet<String> strings,Set<Object> visited,int[] budget,int depth){
        if(node==null)return;if(depth>64||++budget[0]>20000)throw new IllegalArgumentException("Article structure is too deep");
        if(node instanceof String){add((String)node,strings,budget);return;}
        if(!(node instanceof TL_iv.RichText)||!visited.add(node))return;
        if(node instanceof TL_iv.textPlain){add(((TL_iv.textPlain)node).text,strings,budget);return;}
        if(node instanceof TL_iv.textConcat){for(TL_iv.RichText child:((TL_iv.textConcat)node).texts)walk(child,strings,visited,budget,depth+1);return;}
        // Native wrappers expose a public RichText field named text (bold/link/quote/spoiler/etc).
        try{Object child=node.getClass().getField("text").get(node);if(child instanceof TL_iv.RichText)walk(child,strings,visited,budget,depth+1);}catch(NoSuchFieldException|IllegalAccessException ignored){}
    }
}
