package org.telegram.messenger;

/** Additional native presentation gates; never grants Premium, spends Stars or changes server data. */
public final class NiagramXfTrending {
    private NiagramXfTrending(){}
    public static final String KEY="DisableTrendingFlags";
    public static final int ALL=(1<<17)-1;
    private static final int[] GROUPS={1<<7,1<<8,1<<6,(1<<0)|(1<<1)|(1<<2)|(1<<3)|(1<<5),1<<4,(1<<9)|(1<<10)|(1<<12),1<<11,1<<13,(1<<14)|(1<<15)|(1<<16)};
    public static int mask(){return NiagramXfConfig.global().getInt(KEY,0);}
    public static boolean disabled(int bit){return bit>=0&&bit<17&&(mask()&(1<<bit))!=0;}
    public static int groupMask(int group){return group>=0&&group<GROUPS.length?GROUPS[group]:0;}
    public static boolean active(int mask,int group){return(mask&groupMask(group))!=0;}
    public static int changed(int mask,int group,boolean enabled){int bits=groupMask(group);return enabled?mask|bits:mask&~bits;}
    public static int activeGroups(){int mask=mask(),count=0;for(int g=0;g<GROUPS.length;g++)if(active(mask,g))count++;return count;}
    public static void toggle(int group){int mask=mask();NiagramXfConfig.global().edit().putInt(KEY,changed(mask,group,!active(mask,group))).apply();}
    public static void reset(){NiagramXfConfig.global().edit().remove(KEY).apply();}
}
