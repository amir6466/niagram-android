package org.telegram.messenger;
import java.util.ArrayDeque;

/** Bounded, fragment-lifetime navigation only. Merge load indexes travel with their message IDs. */
public final class NiagramXfReplyHistory {
    public static final class Hop {public final int message,load;Hop(int message,int load){this.message=message;this.load=load;}}
    private final ArrayDeque<Hop> history=new ArrayDeque<>();
    public void record(int message,int load){if(message<=0||load<0||load>1)return;Hop last=history.peekLast();if(last!=null&&last.message==message&&last.load==load)return;if(history.size()==64)history.removeFirst();history.addLast(new Hop(message,load));}
    public Hop pop(){return history.pollLast();}
    public boolean empty(){return history.isEmpty();}
    public int size(){return history.size();}
    public void clear(){history.clear();}
}
