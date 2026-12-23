package org.telegram.messenger;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.AbstractList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** One private, disposable parse job. Rows live on disk with fast in-memory dedup & sequential reads. */
public final class NiagramContactFileStore implements Closeable {
    private static final String PREFIX="niagram-contact-stage-", MARKER=".niagram-contact-stage-v1";
    private static final byte[] MARKER_BYTES="Niagram contact staging1\n".getBytes(StandardCharsets.US_ASCII);
    private static final Set<String> ACTIVE=new HashSet<>();
    private final File directory;
    private final BooleanSupplier cancelled;
    private DataOutputStream entryData,entryIndex,issueData,issueIndex;
    private RandomAccessFile entryReader,entryOffsets,issueReader,issueOffsets;
    private DataInputStream seqEntryReader;
    private int nextSeqEntryIndex=-1;
    private long entryPosition,issuePosition;
    private int entries,issues;
    private long[] seenTable=new long[1024];
    private int seenUsed;
    private final long seed=new SecureRandom().nextLong();
    private boolean sealed,closed;

    public static NiagramContactFileStore create(File parent,BooleanSupplier cancelled)throws IOException {
        if(parent==null||cancelled==null)throw new IllegalArgumentException();
        parent=parent.getCanonicalFile();
        if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Staging unavailable");
        File job=new File(parent,PREFIX+UUID.randomUUID());
        synchronized(ACTIVE){if(!job.mkdir())throw new IOException("Staging unavailable");ACTIVE.add(job.getCanonicalPath());}
        try{return new NiagramContactFileStore(job,cancelled);}
        catch(IOException|RuntimeException failure){synchronized(ACTIVE){ACTIVE.remove(job.getCanonicalPath());}deleteOwned(job);job.delete();throw failure;}
    }
    private NiagramContactFileStore(File job,BooleanSupplier cancelled)throws IOException {
        directory=job.getCanonicalFile();this.cancelled=cancelled;
        try(FileOutputStream marker=new FileOutputStream(new File(directory,MARKER))){marker.write(MARKER_BYTES);}
        try{
            entryData=output("entries.data");entryIndex=output("entries.offsets");
            issueData=output("issues.data");issueIndex=output("issues.offsets");
            synchronized(ACTIVE){ACTIVE.add(directory.getPath());}
        }catch(IOException|RuntimeException failure){close();throw failure;}
    }
    private DataOutputStream output(String name)throws IOException {
        return new DataOutputStream(new BufferedOutputStream(new FileOutputStream(new File(directory,name)),65536));
    }
    public File directory(){return directory;}
    private void writable()throws IOException {NiagramContactFileParser.check(cancelled);if(closed||sealed)throw new IOException("Staging closed");}
    private void space(long extra)throws IOException {long free=directory.getUsableSpace();if(free>0&&free<extra+8L*1024*1024)throw new IOException("Private staging space unavailable");}
    private static int bucket(long key,long seed,int slots){long x=key^seed;x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;x=(x^(x>>>27))*0x94d049bb133111ebL;x^=x>>>31;return (int)x&(slots-1);}
    private boolean markSeen(long key)throws IOException {
        if((seenUsed+1)*2>seenTable.length){growTable();}
        int mask=seenTable.length-1;
        int pos=bucket(key,seed,seenTable.length);
        for(int n=0;n<seenTable.length;n++){
            long existing=seenTable[pos];
            if(existing==0){seenTable[pos]=key;seenUsed++;return true;}
            if(existing==key)return false;
            pos=(pos+1)&mask;
        }
        throw new IOException("Phone index full");
    }
    private void growTable()throws IOException {
        int nextCap=seenTable.length*2;
        if(nextCap<=seenTable.length)throw new IOException("Phone index capacity");
        long[] next=new long[nextCap];
        int mask=nextCap-1;
        for(long key:seenTable){
            if(key==0)continue;
            int pos=bucket(key,seed,nextCap);
            while(next[pos]!=0){pos=(pos+1)&mask;}
            next[pos]=key;
        }
        seenTable=next;
    }
    synchronized boolean add(NiagramContactFileParser.Entry entry)throws IOException {
        writable();long key=Long.parseLong(entry.phone.substring(1));
        if((entries&16383)==0)space(0);
        if(!markSeen(key))return false;
        if(entries>=NiagramContactFileParser.MAX_ENTRIES)throw new NiagramContactFileParser.ParseFailure(NiagramContactFileParser.Code.TOO_MANY_RECORDS,entry.sourceLine);
        entryIndex.writeLong(entryPosition);
        entryPosition+=write(entryData,entry.phone)+write(entryData,entry.firstName)+write(entryData,entry.lastName)+4+write(entryData,entry.sourceSheet);
        entryData.writeInt(entry.sourceLine);entries++;return true;
    }
    synchronized void issue(NiagramContactFileParser.Issue issue)throws IOException {
        writable();if(issues>=NiagramContactFileParser.MAX_RECORDS)throw new NiagramContactFileParser.ParseFailure(NiagramContactFileParser.Code.TOO_MANY_RECORDS,issue.sourceLine);
        if((issues&16383)==0)space(0);
        issueIndex.writeLong(issuePosition);issueData.writeInt(issue.sourceLine);issueData.writeInt(issue.code.ordinal());
        issuePosition+=8+write(issueData,issue.sourceSheet);issues++;
    }
    private static long write(DataOutputStream output,String value)throws IOException {
        byte[] bytes=value.getBytes(StandardCharsets.UTF_8);if(bytes.length>262144)throw new IOException("Oversize staging field");output.writeInt(bytes.length);output.write(bytes);return bytes.length+4L;
    }
    private static String read(RandomAccessFile input)throws IOException {
        int length=input.readInt();if(length<0||length>262144)throw new IOException("Corrupt staging field");byte[] bytes=new byte[length];input.readFully(bytes);return new String(bytes,StandardCharsets.UTF_8);
    }
    private static String readStream(DataInputStream input)throws IOException {
        int length=input.readInt();if(length<0||length>262144)throw new IOException("Corrupt staging field");byte[] bytes=new byte[length];input.readFully(bytes);return new String(bytes,StandardCharsets.UTF_8);
    }
    synchronized void seal()throws IOException {
        writable();entryData.close();entryIndex.close();issueData.close();issueIndex.close();
        seenTable=null;sealed=true;
        entryReader=new RandomAccessFile(new File(directory,"entries.data"),"r");
        entryOffsets=new RandomAccessFile(new File(directory,"entries.offsets"),"r");
        issueReader=new RandomAccessFile(new File(directory,"issues.data"),"r");
        issueOffsets=new RandomAccessFile(new File(directory,"issues.offsets"),"r");
        seqEntryReader=new DataInputStream(new BufferedInputStream(new FileInputStream(new File(directory,"entries.data")),65536));
        nextSeqEntryIndex=0;
    }
    private void resetSeqReader()throws IOException {
        if(seqEntryReader!=null){try{seqEntryReader.close();}catch(IOException ignored){}seqEntryReader=null;}
        seqEntryReader=new DataInputStream(new BufferedInputStream(new FileInputStream(new File(directory,"entries.data")),65536));
        nextSeqEntryIndex=0;
    }
    private synchronized NiagramContactFileParser.Entry entry(int index)throws IOException {
        if(closed||!sealed)throw new IOException("Staging closed");if(index<0||index>=entries)throw new IndexOutOfBoundsException();
        if(index==0&&nextSeqEntryIndex!=0){resetSeqReader();}
        if(seqEntryReader!=null&&index==nextSeqEntryIndex){
            String phone=readStream(seqEntryReader),first=readStream(seqEntryReader),last=readStream(seqEntryReader),sheet=readStream(seqEntryReader);
            int line=seqEntryReader.readInt();
            nextSeqEntryIndex++;
            return new NiagramContactFileParser.Entry(phone,first,last,line,sheet);
        }
        entryOffsets.seek(index*8L);entryReader.seek(entryOffsets.readLong());
        String phone=read(entryReader),first=read(entryReader),last=read(entryReader),sheet=read(entryReader);int line=entryReader.readInt();
        return new NiagramContactFileParser.Entry(phone,first,last,line,sheet);
    }
    private synchronized NiagramContactFileParser.Issue issue(int index)throws IOException {
        if(closed||!sealed)throw new IOException("Staging closed");if(index<0||index>=issues)throw new IndexOutOfBoundsException();
        issueOffsets.seek(index*8L);issueReader.seek(issueOffsets.readLong());int line=issueReader.readInt(),code=issueReader.readInt();
        if(code<0||code>=NiagramContactFileParser.Code.values().length)throw new IOException("Corrupt staging issue");
        return new NiagramContactFileParser.Issue(line,read(issueReader),NiagramContactFileParser.Code.values()[code]);
    }
    private abstract static class StoredRows<E> extends AbstractList<E>{}
    List<NiagramContactFileParser.Entry> entries(){return new StoredRows<NiagramContactFileParser.Entry>(){
        public int size(){return entries;}
        public NiagramContactFileParser.Entry get(int index){try{return entry(index);}catch(IOException failure){throw new StagingUnavailable(failure);}}
    };}
    List<NiagramContactFileParser.Issue> issues(){return new StoredRows<NiagramContactFileParser.Issue>(){
        public int size(){return issues;}
        public NiagramContactFileParser.Issue get(int index){try{return issue(index);}catch(IOException failure){throw new StagingUnavailable(failure);}}
    };}
    public static final class StagingUnavailable extends IllegalStateException {StagingUnavailable(IOException failure){super("Contact staging unavailable",failure);}}
    public static boolean diskBacked(List<?> rows){return rows instanceof StoredRows;}
    public synchronized void close(){
        if(closed)return;closed=true;seenTable=null;
        for(Closeable stream:new Closeable[]{entryData,entryIndex,issueData,issueIndex,entryReader,entryOffsets,issueReader,issueOffsets,seqEntryReader})if(stream!=null)try{stream.close();}catch(IOException ignored){}
        synchronized(ACTIVE){ACTIVE.remove(directory.getPath());}deleteOwned(directory);
    }
    public static void cleanupAbandoned(File parent)throws IOException {
        File canonical=parent.getCanonicalFile();File[] jobs=canonical.listFiles();if(jobs==null)return;
        for(File job:jobs){String path=job.getCanonicalPath();synchronized(ACTIVE){if(ACTIVE.contains(path))continue;}if(job.getName().startsWith(PREFIX))deleteOwned(job);}
    }
    private static void deleteOwned(File job){
        try{
            if(!job.getName().startsWith(PREFIX)||!job.isDirectory())return;
            String id=job.getName().substring(PREFIX.length());
            if(!UUID.fromString(id).toString().equals(id))return;
            File root=job.getCanonicalFile();if(!root.equals(job.getAbsoluteFile()))return;
            File marker=new File(root,MARKER);
            if(!marker.isFile()||!marker.getCanonicalFile().equals(marker.getAbsoluteFile())||marker.length()!=MARKER_BYTES.length)return;
            try(FileInputStream input=new FileInputStream(marker)){for(byte expected:MARKER_BYTES)if(input.read()!=(expected&255))return;if(input.read()!=-1)return;}
            delete(root,root);
        }catch(IOException|IllegalArgumentException ignored){}
    }
    private static void delete(File file,File root)throws IOException {
        File canonical=file.getCanonicalFile();if(!canonical.equals(file.getAbsoluteFile())||!canonical.equals(root)&&!canonical.getPath().startsWith(root.getPath()+File.separator))return;
        if(file.isDirectory()){File[] children=file.listFiles();if(children==null)return;for(File child:children)delete(child,root);}
        file.delete();
    }
}
