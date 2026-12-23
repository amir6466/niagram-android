package org.telegram.messenger;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** One all-or-nothing clipboard result, preserving selection order despite async replies. */
public final class NiagramOrderedPostLinks {
    private final String[] links;
    private final boolean[] done;
    private final BooleanSupplier valid;
    private final Consumer<String> publish;
    private final Runnable failure;
    private int remaining;
    private boolean failed,finished;
    public NiagramOrderedPostLinks(int size,BooleanSupplier valid,Consumer<String> publish,Runnable failure) {
        if(size<1||size>1000||valid==null||publish==null||failure==null)throw new IllegalArgumentException("Post link batch");
        links=new String[size];done=new boolean[size];remaining=size;
        this.valid=valid;this.publish=publish;this.failure=failure;
    }
    public void complete(int index,String link) {
        if(finished||index<0||index>=links.length||done[index])return;
        done[index]=true;remaining--;
        if(link==null||link.isEmpty()||link.indexOf('\n')>=0||link.indexOf('\r')>=0)failed=true;
        else links[index]=link;
        if(remaining!=0)return;
        finished=true;
        if(!valid.getAsBoolean())return;
        if(failed){failure.run();return;}
        StringBuilder result=new StringBuilder();
        for(String value:links){if(result.length()>0)result.append('\n');result.append(value);}
        publish.accept(result.toString());
    }
}
