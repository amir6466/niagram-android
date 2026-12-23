package org.telegram.messenger;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Offline archive codec. No Android APIs, network, global contacts, or destination discovery. */
public final class NiagramChatExportArchive {
    public static final int PHOTO=1, VIDEO=2, AUDIO=4, FILE=8;
    private static final int MAGIC=0x4e584531, MAX_STRING=1024*1024, MAX_NATIVE=2*1024*1024;
    private NiagramChatExportArchive() {}

    public static final class Config {
        public final boolean html, downloadMissing, includeMigrated;
        public final int fromDate, toDate, media;
        public final long maxFileBytes;
        public Config(boolean html,int fromDate,int toDate,int media,long maxFileBytes,boolean downloadMissing,boolean includeMigrated) {
            if(fromDate<0||toDate<fromDate||(media&~15)!=0||maxFileBytes<1||maxFileBytes>4L*1024*1024*1024)throw new IllegalArgumentException("Export options");
            this.html=html;this.fromDate=fromDate;this.toDate=toDate;this.media=media;this.maxFileBytes=maxFileBytes;this.downloadMissing=downloadMissing;this.includeMigrated=includeMigrated;
        }
    }

    public static final class Entity {
        public String type="",value="";public int offset,length;
    }

    public static final class Message {
        public long dialog,author;public int id,date,reply,category;
        public String authorName="",text="",kind="message",fileName="",extension="bin",mediaKind="";
        public long fileBytes;
        public boolean ordinary;
        public long[] peerProof=new long[0];
        public byte[] nativeMessage=new byte[0];
        public final ArrayList<Entity> entities=new ArrayList<>();
    }

    public interface Guard { void check();void check(Message message); }
    public interface Assets { File resolve(Message message) throws Exception; }
    public interface Progress { void message(int count); }
    public static final class Stats {public int messages,assets,missing,excludedAssets;}

    private static void string(DataOutputStream out,String value)throws IOException {
        byte[] bytes=(value==null?"":value).getBytes(StandardCharsets.UTF_8);
        if(bytes.length>MAX_STRING)throw new IOException("Text field too large");out.writeInt(bytes.length);out.write(bytes);
    }
    private static String string(DataInputStream in)throws IOException {
        int size=in.readInt();if(size<0||size>MAX_STRING)throw new IOException("Invalid text size");byte[] bytes=new byte[size];in.readFully(bytes);return new String(bytes,StandardCharsets.UTF_8);
    }
    public static void writePage(File file,List<Message> messages,Guard guard)throws IOException {
        guard.check();if(messages.size()>100)throw new IOException("Invalid page size");
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file)))) {
            out.writeInt(MAGIC);out.writeInt(messages.size());
            for(Message m:messages) {
                guard.check(m);out.writeLong(m.dialog);out.writeInt(m.id);out.writeInt(m.date);out.writeLong(m.author);out.writeInt(m.reply);out.writeInt(m.category);out.writeBoolean(m.ordinary);out.writeLong(m.fileBytes);
                string(out,m.authorName);string(out,m.text);string(out,m.kind);string(out,m.fileName);string(out,m.extension);string(out,m.mediaKind);
                if(m.peerProof.length>16)throw new IOException("Invalid peer chain");out.writeInt(m.peerProof.length);for(long peer:m.peerProof)out.writeLong(peer);
                if(m.nativeMessage.length>MAX_NATIVE)throw new IOException("Native message too large");out.writeInt(m.nativeMessage.length);out.write(m.nativeMessage);
                if(m.entities.size()>10000)throw new IOException("Invalid entities");out.writeInt(m.entities.size());
                for(Entity entity:m.entities){string(out,entity.type);string(out,entity.value);out.writeInt(entity.offset);out.writeInt(entity.length);}
            }
            guard.check();
        }
    }
    public static ArrayList<Message> readPage(File file,Guard guard)throws IOException {
        guard.check();ArrayList<Message> result=new ArrayList<>();
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if(in.readInt()!=MAGIC)throw new IOException("Invalid page");int count=in.readInt();if(count<0||count>100)throw new IOException("Invalid page size");
            for(int i=0;i<count;i++) {
                Message m=new Message();m.dialog=in.readLong();m.id=in.readInt();m.date=in.readInt();m.author=in.readLong();m.reply=in.readInt();m.category=in.readInt();m.ordinary=in.readBoolean();m.fileBytes=in.readLong();
                m.authorName=string(in);m.text=string(in);m.kind=string(in);m.fileName=string(in);m.extension=string(in);m.mediaKind=string(in);
                int peers=in.readInt();if(peers<0||peers>16)throw new IOException("Invalid peer chain");m.peerProof=new long[peers];for(int p=0;p<peers;p++)m.peerProof[p]=in.readLong();
                int bytes=in.readInt();if(bytes<0||bytes>MAX_NATIVE)throw new IOException("Invalid native message");m.nativeMessage=new byte[bytes];in.readFully(m.nativeMessage);
                int entities=in.readInt();if(entities<0||entities>10000)throw new IOException("Invalid entities");
                for(int e=0;e<entities;e++){Entity entity=new Entity();entity.type=string(in);entity.value=string(in);entity.offset=in.readInt();entity.length=in.readInt();m.entities.add(entity);}
                guard.check(m);result.add(m);
            }
            if(in.read()!=-1)throw new IOException("Trailing page data");
        }
        Collections.sort(result,ORDER);return result;
    }
    private static final Comparator<Message> ORDER=(a,b)->{int date=Integer.compare(a.date,b.date);if(date!=0)return date;int dialog=Long.compare(a.dialog,b.dialog);return dialog!=0?dialog:Integer.compare(a.id,b.id);};
    private static final class Source {
        final List<File> pages;final Guard guard;int page;ArrayList<Message> values;int index;Message last;
        Source(List<File> pages,Guard guard){this.pages=pages;this.guard=guard;page=pages.size()-1;}
        Message next()throws IOException {
            while(values==null||index>=values.size()){if(page<0)return null;values=readPage(pages.get(page--),guard);index=0;}
            Message value=values.get(index++);if(last!=null&&ORDER.compare(last,value)>=0)throw new IOException("History ordering changed");last=value;return value;
        }
    }
    private static final class Head {final Source source;Message message;Head(Source source,Message message){this.source=source;this.message=message;}}

    public static Stats writeArchive(File file,String title,Config config,List<? extends List<File>> pages,Guard guard,Assets assets,Progress progress)throws Exception {
        guard.check();Stats stats=new Stats();PriorityQueue<Head> queue=new PriorityQueue<>((a,b)->ORDER.compare(a.message,b.message));
        for(List<File> source:pages){Source stream=new Source(source,guard);Message first=stream.next();if(first!=null)queue.add(new Head(stream,first));}
        File assetIndex=File.createTempFile(".export-assets-",".bin",file.getAbsoluteFile().getParentFile());
        // The asset manifest is also streamed, so histories with many media items do not grow heap usage.
        try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(file)));
            DataOutputStream assetOut=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(assetIndex)))) {
            zip.putNextEntry(new ZipEntry(config.html?"index.html":"messages.json"));Writer writer=new OutputStreamWriter(zip,StandardCharsets.UTF_8);
            if(config.html)writer.write("<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; img-src 'self'; media-src 'self'; style-src 'self'\"><link rel=\"stylesheet\" href=\"style.css\"><title>"+html(title)+"</title></head><body><h1 dir=\"auto\">"+html(title)+"</h1><main>");
            else writer.write("{\"format\":\"Niagram chat export\",\"version\":1,\"title\":"+json(title)+",\"messages\":[");
            while(!queue.isEmpty()) {
                guard.check();Head head=queue.remove();Message message=head.message;guard.check(message);
                String mediaPath="",mediaStatus=message.category==0?"none":"not_selected";
                if(message.category!=0&&(config.media&message.category)!=0) {
                    if(message.fileBytes<0||message.fileBytes>config.maxFileBytes){mediaStatus="too_large";stats.excludedAssets++;}
                    else {
                        File asset=assets.resolve(message);guard.check(message);
                        if(asset!=null&&asset.isFile()&&asset.length()<=config.maxFileBytes) {
                            String extension=message.extension!=null&&message.extension.matches("[a-zA-Z0-9]{1,8}")?message.extension.toLowerCase(Locale.US):"bin";
                            mediaPath="media/"+Long.toHexString(message.dialog)+"_"+message.id+"."+extension;
                            string(assetOut,asset.getAbsolutePath());string(assetOut,mediaPath);assetOut.writeLong(asset.length());
                            assetOut.writeLong(message.dialog);assetOut.writeInt(message.id);assetOut.writeInt(message.date);assetOut.writeBoolean(message.ordinary);
                            assetOut.writeInt(message.peerProof.length);for(long peer:message.peerProof)assetOut.writeLong(peer);
                            mediaStatus="included";stats.assets++;
                        }else{mediaStatus=asset!=null&&asset.length()>config.maxFileBytes?"too_large":"not_downloaded";stats.missing++;}
                    }
                }
                if(config.html)writeHtml(writer,message,mediaPath,mediaStatus);else{if(stats.messages>0)writer.write(',');writeJson(writer,message,mediaPath,mediaStatus);}
                stats.messages++;progress.message(stats.messages);
                Message next=head.source.next();if(next!=null){head.message=next;queue.add(head);}
            }
            guard.check();writer.write(config.html?"</main></body></html>":"]}");writer.flush();zip.closeEntry();
            if(config.html){zip.putNextEntry(new ZipEntry("style.css"));zip.write("body{font:16px system-ui,sans-serif;margin:2rem auto;max-width:960px;padding:0 1rem;color:#17222d;background:#f6f8fa}article{background:white;border:1px solid #dbe2e9;border-radius:12px;padding:1rem;margin:1rem 0}.body{white-space:pre-wrap;overflow-wrap:anywhere}time,.meta{font-size:12px;color:#607080}img,video{max-width:100%;max-height:75vh}audio{max-width:100%}".getBytes(StandardCharsets.UTF_8));zip.closeEntry();}
            assetOut.flush();byte[] buffer=new byte[64*1024];
            try(DataInputStream manifest=new DataInputStream(new BufferedInputStream(new FileInputStream(assetIndex)))) {
              for(int i=0;i<stats.assets;i++) {
                File asset=new File(string(manifest));String assetName=string(manifest);long expected=manifest.readLong();
                Message proof=new Message();proof.dialog=manifest.readLong();proof.id=manifest.readInt();proof.date=manifest.readInt();proof.ordinary=manifest.readBoolean();
                int peers=manifest.readInt();if(peers<0||peers>16)throw new IOException("Invalid asset proof");proof.peerProof=new long[peers];for(int p=0;p<peers;p++)proof.peerProof[p]=manifest.readLong();
                guard.check(proof);zip.putNextEntry(new ZipEntry(assetName));long copied=0;
                try(InputStream input=new BufferedInputStream(new FileInputStream(asset))) {
                    for(int read;(read=input.read(buffer))!=-1;){guard.check(proof);if(read>expected-copied||read>config.maxFileBytes-copied)throw new IOException("Media size changed");zip.write(buffer,0,read);copied+=read;guard.check(proof);}
                    if(copied!=expected)throw new IOException("Media size changed");
                }
                zip.closeEntry();
              }
              if(manifest.read()!=-1)throw new IOException("Trailing asset manifest data");
            }
            guard.check();zip.finish();guard.check();
        }finally{assetIndex.delete();}
        return stats;
    }
    private static void writeHtml(Writer out,Message m,String path,String status)throws IOException {
        SimpleDateFormat date=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'",Locale.US);date.setTimeZone(TimeZone.getTimeZone("UTC"));
        out.write("<article id=\"m"+Long.toHexString(m.dialog)+"_"+m.id+"\"><strong dir=\"auto\">"+html(m.authorName)+"</strong><br><time>"+html(date.format(new Date(m.date*1000L)))+"</time><p class=\"body\" dir=\"auto\">"+html(m.text)+"</p>");
        if(!path.isEmpty()) {
            String escaped=html(path);
            if(m.category==PHOTO)out.write("<img loading=\"lazy\" src=\""+escaped+"\" alt=\"Photo\">");
            else if(m.category==VIDEO)out.write("<video controls preload=\"none\" src=\""+escaped+"\"></video>");
            else if(m.category==AUDIO)out.write("<audio controls preload=\"none\" src=\""+escaped+"\"></audio>");
            out.write("<p><a download href=\""+escaped+"\" dir=\"auto\">"+html(m.fileName.isEmpty()?m.mediaKind:m.fileName)+"</a></p>");
        }else if(m.category!=0)out.write("<p class=\"meta\">"+html(m.mediaKind)+": "+html(status)+"</p>");
        out.write("</article>");
    }
    private static void writeJson(Writer out,Message m,String path,String status)throws IOException {
        out.write("{\"id\":"+m.id+",\"dialog_id\":"+m.dialog+",\"date_unixtime\":"+m.date+",\"type\":"+json(m.kind)+",\"from_id\":"+m.author+",\"from_name\":"+json(m.authorName)+",\"text\":"+json(m.text)+",\"reply_to_message_id\":"+m.reply+",\"media_type\":"+json(m.mediaKind)+",\"media_file\":"+json(path)+",\"media_status\":"+json(status)+",\"entities\":[");
        for(int i=0;i<m.entities.size();i++){Entity e=m.entities.get(i);if(i>0)out.write(',');out.write("{\"type\":"+json(e.type)+",\"offset\":"+e.offset+",\"length\":"+e.length+",\"value\":"+json(e.value)+"}");}out.write("]}");
    }
    public static String html(String value) {
        if(value==null)return "";StringBuilder out=new StringBuilder();for(int i=0;i<value.length();i++){char c=value.charAt(i);if(c=='&')out.append("&amp;");else if(c=='<')out.append("&lt;");else if(c=='>')out.append("&gt;");else if(c=='\"')out.append("&quot;");else if(c=='\'')out.append("&#39;");else out.append(c);}return out.toString();
    }
    public static String json(String value) {
        if(value==null)value="";StringBuilder out=new StringBuilder("\"");for(int i=0;i<value.length();i++){char c=value.charAt(i);if(c=='\"'||c=='\\')out.append('\\').append(c);else if(c<32||c=='\u2028'||c=='\u2029'){out.append(String.format(Locale.US,"\\u%04x",(int)c));}else out.append(c);}return out.append('"').toString();
    }
}
