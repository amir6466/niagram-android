package org.telegram.messenger;
/** Local sort predicate only. Server read cursors and native pinned/folder ordering remain untouched. */
public final class NiagramXfUnreadSort {
    private NiagramXfUnreadSort() {}
    public static boolean priority(int unread,int mentions,int reactions,boolean muted){return mentions>0||reactions>0||unread>0&&!muted;}
    public static int compare(boolean first,boolean second){return first==second?0:first?-1:1;}
}
