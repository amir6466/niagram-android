package org.telegram.messenger;

import android.content.SharedPreferences;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import java.io.File;
import java.io.FileInputStream;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Eligible locked emoji bytes become a new ordinary sticker upload; no custom-emoji entity is sent. */
public final class NiagramEmojiStickerSend {
    public static final String KEY="SendLockedCustomEmojiAsSticker";
    private static final AtomicLong epoch=new AtomicLong();
    private static final SharedPreferences preferences=NiagramXfConfig.global();
    private static final SharedPreferences.OnSharedPreferenceChangeListener listener=(prefs,key)->{if(key==null||KEY.equals(key))epoch.incrementAndGet();};
    static {preferences.registerOnSharedPreferenceChangeListener(listener);}
    private NiagramEmojiStickerSend() {}
    public static boolean enabled(){try{return preferences.getBoolean(KEY,false);}catch(RuntimeException invalid){return false;}}
    public static boolean eligible(TLRPC.Document document){
        if(!(document instanceof TLRPC.TL_document)||document.id==0||document.size<=0||!("image/webp".equals(document.mime_type)||"video/webm".equals(document.mime_type)))return false;
        for(TLRPC.DocumentAttribute attribute:document.attributes)if(attribute instanceof TLRPC.TL_documentAttributeCustomEmoji)return true;
        return false;
    }
    public static boolean magic(File file,String mime){
        if(file==null||!file.isFile())return false;
        byte[] head=new byte[12];try(FileInputStream input=new FileInputStream(file)){int read=input.read(head);return "image/webp".equals(mime)?read==12&&head[0]=='R'&&head[1]=='I'&&head[2]=='F'&&head[3]=='F'&&head[8]=='W'&&head[9]=='E'&&head[10]=='B'&&head[11]=='P':"video/webm".equals(mime)&&read>=4&&(head[0]&255)==0x1a&&(head[1]&255)==0x45&&(head[2]&255)==0xdf&&(head[3]&255)==0xa3;}catch(Exception invalid){return false;}
    }
    private static TLRPC.TL_document ordinary(TLRPC.Document source,String emoticon,File file,int now){
        if(!eligible(source)||!NiagramEmojiStickerFormat.valid(file)||now<=0)throw new IllegalArgumentException("Invalid converted sticker output");
        TLRPC.TL_document document=new TLRPC.TL_document();document.id=0;document.access_hash=0;document.dc_id=0;document.date=now;document.file_reference=new byte[0];document.size=file.length();document.mime_type="image/webp";
        TLRPC.TL_documentAttributeFilename name=new TLRPC.TL_documentAttributeFilename();name.file_name="sticker.webp";document.attributes.add(name);
        TLRPC.TL_documentAttributeSticker sticker=new TLRPC.TL_documentAttributeSticker();sticker.alt=emoticon==null?"":emoticon;sticker.stickerset=new TLRPC.TL_inputStickerSetEmpty();
        if(sticker.alt.isEmpty())for(TLRPC.DocumentAttribute attribute:source.attributes)if(attribute instanceof TLRPC.TL_documentAttributeCustomEmoji&&attribute.alt!=null){sticker.alt=attribute.alt;break;}
        document.attributes.add(sticker);
        TLRPC.TL_documentAttributeImageSize size=new TLRPC.TL_documentAttributeImageSize();size.w=NiagramEmojiStickerFormat.SIDE;size.h=NiagramEmojiStickerFormat.SIDE;document.attributes.add(size);
        return document;
    }
    private static volatile DispatchQueue formatQueue;
    private static synchronized DispatchQueue queue(){if(formatQueue==null)formatQueue=new DispatchQueue("niagramEmojiFormat");return formatQueue;}
    public static final class Prepared {
        public final File file;
        private final long bytes,modified;
        private final Ticket ticket;
        private Prepared(Ticket ticket,File file){this.ticket=ticket;this.file=file;bytes=file.length();modified=file.lastModified();}
        public boolean live(){return ticket.live()&&file.isFile()&&file.length()==bytes&&file.lastModified()==modified&&NiagramEmojiStickerFormat.valid(file);}
        public TLRPC.TL_document document(int now){if(!live())throw new IllegalStateException("Stale emoji upload");return ordinary(ticket.source,ticket.emoticon,file,now);}
        public boolean claim(){if(!live()||ticket.consumed||ticket.output==null)return false;ticket.consumed=true;ticket.output.retain();ticket.close();return true;}
    }
    public static final class Ticket implements NotificationCenter.NotificationCenterDelegate,AutoCloseable {
        private final int account,login;
        private final long uid,version;
        private final NiagramRestrictedAccess.Token token;
        private final BooleanSupplier owner;
        private final TLRPC.Document source;
        private final String emoticon,name;
        private final Runnable timeout=this::fail;
        private Consumer<Prepared> callback;
        private volatile boolean closed,consumed;
        private boolean delivered,observing;
        private NiagramEmojiStickerFormat.Result output;
        public Ticket(int account,TLRPC.Document source,String emoticon,BooleanSupplier owner){
            if(!eligible(source))throw new IllegalArgumentException("Ineligible custom emoji");
            this.account=account;this.source=TLObject.deepCopy(source,TLRPC.Document::TLdeserialize);this.emoticon=emoticon;this.owner=owner;UserConfig user=UserConfig.getInstance(account);uid=user.getClientUserId();login=user.loginTime;version=epoch.get();token=NiagramRestrictedAccess.capture(account);name=FileLoader.getAttachFileName(this.source);
        }
        public boolean live(){
            try{UserConfig user=UserConfig.getInstance(account);return !closed&&!consumed&&enabled()&&epoch.get()==version&&uid>0&&user.isClientActivated()&&!user.isPremium()&&user.getClientUserId()==uid&&user.loginTime==login&&account==UserConfig.selectedAccount&&!NiagramConfig.accountOff(account)&&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter&&NiagramRestrictedAccess.fullUi()&&NiagramRestrictedAccess.current(token)&&owner.getAsBoolean();}catch(RuntimeException invalid){return false;}
        }
        private File file(){FileLoader loader=FileLoader.getInstance(account);File value=loader.getPathToAttach(source);if(value==null||!value.isFile())value=loader.getPathToAttach(source,true);return value;}
        private void detach(){if(observing){NotificationCenter.getInstance(account).removeObserver(this,NotificationCenter.fileLoaded);NotificationCenter.getInstance(account).removeObserver(this,NotificationCenter.fileLoadFailed);observing=false;}AndroidUtilities.cancelRunOnUIThread(timeout);}
        public void load(Consumer<Prepared> callback){
            if(this.callback!=null||!live()){close();return;}this.callback=callback;File file=file();
            if(file!=null&&file.isFile()){finish(file);return;}
            if(name==null||name.isEmpty()){fail();return;}
            NotificationCenter center=NotificationCenter.getInstance(account);center.addObserver(this,NotificationCenter.fileLoaded);center.addObserver(this,NotificationCenter.fileLoadFailed);observing=true;
            AndroidUtilities.runOnUIThread(timeout,120000);
            try{FileLoader.getInstance(account).loadFile(source,null,FileLoader.PRIORITY_NORMAL,1);}catch(RuntimeException failure){FileLog.e(failure);fail();}
        }
        private void finish(File file){
            if(delivered)return;delivered=true;detach();
            if(!live()){close();return;}
            if(!magic(file,source.mime_type)||file.length()!=source.size){fail();return;}
            queue().postRunnable(()->{
                NiagramEmojiStickerFormat.Result result=null;
                try{if(live())result=NiagramEmojiStickerFormat.convert(file,source.mime_type,this::live);}catch(Exception|OutOfMemoryError failure){FileLog.e(failure);}
                final NiagramEmojiStickerFormat.Result converted=result;
                AndroidUtilities.runOnUIThread(()->{
                    if(!live()){if(converted!=null)converted.discard();close();return;}
                    if(converted==null){fail();return;}
                    output=converted;Consumer<Prepared> done=callback;callback=null;
                    if(done!=null)done.accept(new Prepared(this,converted.file));else close();
                });
            });
        }
        @Override public void didReceivedNotification(int id,int notifiedAccount,Object...args){
            if(notifiedAccount!=account||args==null||args.length==0||!name.equals(args[0]))return;
            if(!live()){close();return;}
            if(id==NotificationCenter.fileLoaded)finish(file());else if(id==NotificationCenter.fileLoadFailed)fail();
        }
        private void fail(){Consumer<Prepared> done=live()?callback:null;close();if(done!=null)done.accept(null);}
        @Override public void close(){closed=true;detach();callback=null;if(output!=null&&!consumed){output.discard();output=null;}}
    }
}
