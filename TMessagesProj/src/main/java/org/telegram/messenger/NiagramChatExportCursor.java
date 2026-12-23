package org.telegram.messenger;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;

/** A single peer's exclusive, decreasing positive server-ID history cursor. */
public final class NiagramChatExportCursor {
    public static final class Row {
        public final int id,date;
        public final long dialog,topic;
        public Row(int id,int date,long dialog,long topic){this.id=id;this.date=date;this.dialog=dialog;this.topic=topic;}
    }
    public final long dialog,topic;
    public final int from,to;
    private int before;
    private boolean done;
    public NiagramChatExportCursor(long dialog,long topic,int from,int to){
        if(dialog==0||topic<0||from<0||to<from)throw new IllegalArgumentException();
        this.dialog=dialog;this.topic=topic;this.from=from;this.to=to;
    }
    public int before(){return before;}
    public boolean done(){return done;}
    public boolean selected(Row row){return row.id>0&&row.dialog==dialog&&(topic==0||row.topic==topic)&&row.date>=from&&row.date<=to;}
    public void accept(List<Row> rows)throws IOException {
        if(done)throw new IOException("History already ended");
        if(rows.size()>100)throw new IOException("Unexpected history page size");
        if(rows.isEmpty()){done=true;return;}
        int next=Integer.MAX_VALUE;boolean older=false;HashSet<Integer> seen=new HashSet<>();
        for(Row row:rows){
            if(row.id<=0||row.dialog!=dialog)throw new IOException("Unexpected history peer or ID");
            if(!seen.add(row.id)||before!=0&&row.id>=before)throw new IOException("History cursor did not advance");
            next=Math.min(next,row.id);older|=row.date>0&&row.date<from;
        }
        before=next;done=older;
    }
}
