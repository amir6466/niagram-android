package org.telegram.messenger;

import java.io.*;

/** Bounded streaming used for the final user-selected document, including post-write revocation. */
public final class NiagramChatExportTransfer {
    private NiagramChatExportTransfer(){}
    public static long copy(InputStream input,OutputStream output,long expected,Runnable guard)throws IOException {
        return copy(input,output,expected,guard,new Object());
    }
    public static long copy(InputStream input,OutputStream output,long expected,Runnable guard,Object barrier)throws IOException {
        if(expected<0)throw new IOException("Invalid archive size");guard.run();byte[] buffer=new byte[64*1024];long copied=0;
        for(int count;(count=input.read(buffer))!=-1;){synchronized(barrier){guard.run();if(count>expected-copied)throw new IOException("Archive size changed");output.write(buffer,0,count);copied+=count;guard.run();}}
        if(copied!=expected)throw new IOException("Incomplete archive");synchronized(barrier){guard.run();output.flush();guard.run();}return copied;
    }
}
