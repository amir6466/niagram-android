package org.telegram.messenger;

import java.util.*;
import org.telegram.tgnet.TLRPC;

/** Full-state, append-only reaction merge. This never invokes native toggle/eviction. */
public final class NiagramReactionPolicy {
    private NiagramReactionPolicy(){}
    public static String key(TLRPC.Reaction reaction){
        if(reaction instanceof TLRPC.TL_reactionEmoji){String e=((TLRPC.TL_reactionEmoji)reaction).emoticon;return e==null||e.isEmpty()||e.length()>128?null:"e:"+e;}
        if(reaction instanceof TLRPC.TL_reactionCustomEmoji){long id=((TLRPC.TL_reactionCustomEmoji)reaction).document_id;return id>0?"c:"+id:null;}
        return null;
    }
    public static TLRPC.Reaction fromQuick(String quick){
        if(quick==null||quick.isEmpty())return null;
        if(quick.startsWith("animated_")){try{long id=Long.parseLong(quick.substring(9));if(id<=0)return null;TLRPC.TL_reactionCustomEmoji r=new TLRPC.TL_reactionCustomEmoji();r.document_id=id;return r;}catch(NumberFormatException invalid){return null;}}
        TLRPC.TL_reactionEmoji r=new TLRPC.TL_reactionEmoji();r.emoticon=quick;return key(r)==null?null:r;
    }
    public static TLRPC.Reaction copy(TLRPC.Reaction reaction){String k=key(reaction);if(k==null)throw new IllegalArgumentException("Non-paid reaction");return k.startsWith("e:")?fromQuick(k.substring(2)):fromQuick("animated_"+k.substring(2));}
    public enum Decision { ADD, ALREADY, CAPACITY, UNAVAILABLE, INCOMPLETE }
    public static final class Merge {
        public final Decision decision;public final ArrayList<TLRPC.Reaction> reactions;
        private Merge(Decision decision,ArrayList<TLRPC.Reaction> reactions){this.decision=decision;this.reactions=reactions;}
    }
    public static Merge merge(TLRPC.TL_messageReactions full,TLRPC.Reaction quick,int userLimit,int uniqueLimit,boolean allowed){
        ArrayList<TLRPC.Reaction> result=new ArrayList<>();
        if(full==null||full.min)return new Merge(Decision.INCOMPLETE,result);
        String wanted=key(quick);if(wanted==null||!allowed)return new Merge(Decision.UNAVAILABLE,result);
        HashSet<String> all=new HashSet<>(),chosen=new HashSet<>();ArrayList<TLRPC.ReactionCount> own=new ArrayList<>();HashSet<Integer> order=new HashSet<>();
        for(TLRPC.ReactionCount r:full.results){
            if(r==null||r.count<0)return new Merge(Decision.INCOMPLETE,result);
            String k=key(r.reaction);
            if(k==null){if(r.chosen&&!(r.reaction instanceof TLRPC.TL_reactionPaid))return new Merge(Decision.INCOMPLETE,result);continue;}
            if(!all.add(k))return new Merge(Decision.INCOMPLETE,result);
            if(r.chosen){if(r.chosen_order<0||!order.add(r.chosen_order)||!chosen.add(k))return new Merge(Decision.INCOMPLETE,result);own.add(r);}
        }
        Collections.sort(own,(a,b)->Integer.compare(a.chosen_order,b.chosen_order));
        for(TLRPC.ReactionCount r:own)result.add(copy(r.reaction));
        if(chosen.contains(wanted))return new Merge(Decision.ALREADY,result);
        if(userLimit<=0||uniqueLimit<=0||result.size()>=userLimit||!all.contains(wanted)&&all.size()>=uniqueLimit)return new Merge(Decision.CAPACITY,result);
        result.add(copy(quick));return new Merge(Decision.ADD,result);
    }
    public static ArrayList<String> chosen(TLRPC.TL_messageReactions full){
        ArrayList<String> result=new ArrayList<>();if(full==null||full.min)return result;
        ArrayList<TLRPC.ReactionCount> rows=new ArrayList<>();for(TLRPC.ReactionCount r:full.results)if(r!=null&&r.chosen&&key(r.reaction)!=null)rows.add(r);
        Collections.sort(rows,(a,b)->Integer.compare(a.chosen_order,b.chosen_order));for(TLRPC.ReactionCount r:rows)result.add(key(r.reaction));return result;
    }
}
