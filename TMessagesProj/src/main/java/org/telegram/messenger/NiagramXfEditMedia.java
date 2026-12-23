package org.telegram.messenger;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.google.gson.*;
import org.telegram.tgnet.TLRPC;
import java.util.*;

/** Observed ordinary edit versions. No media reference is ever used to download historical bytes. */
public final class NiagramXfEditMedia {
    public static final String DDL="CREATE TABLE IF NOT EXISTS edit_media (event_key TEXT PRIMARY KEY NOT NULL,fingerprint TEXT NOT NULL,summary TEXT NOT NULL,copy_id TEXT,external INTEGER NOT NULL DEFAULT 0)";
    public static final int MAX_SUMMARY=4096;
    private NiagramXfEditMedia() {}

    public static final class Metadata {
        public String kind,id,mime="",name="";
        public long bytes;
        public int width,height;
        public double duration;
        public boolean spoiler,round;
        public String json() {
            JsonObject j=new JsonObject();j.addProperty("v",1);j.addProperty("kind",kind);j.addProperty("id",id);
            j.addProperty("bytes",bytes);j.addProperty("width",width);j.addProperty("height",height);j.addProperty("duration",duration);
            j.addProperty("mime",mime);j.addProperty("name",name);j.addProperty("spoiler",spoiler);j.addProperty("round",round);
            String value=j.toString();if(value.length()>MAX_SUMMARY)throw new IllegalArgumentException("Media metadata exceeds bound");return value;
        }
        public String fingerprint(){return NiagramXfHistory.digest(json());}
    }
    private static String text(String value,int maximum){
        if(value==null)return "";StringBuilder clean=new StringBuilder();
        for(int i=0;i<value.length()&&clean.length()<maximum;i++){
            char c=value.charAt(i);
            if(Character.isHighSurrogate(c)){if(i+1<value.length()&&Character.isLowSurrogate(value.charAt(i+1))){if(clean.length()+2>maximum)break;clean.append(c).append(value.charAt(++i));}else clean.append('\uFFFD');}
            else if(Character.isLowSurrogate(c))clean.append('\uFFFD');else clean.append(Character.isISOControl(c)?' ':c);
        }
        return clean.toString();
    }
    public static Metadata describe(TLRPC.Message message) {
        if(message==null||message.media==null||message.media.live_photo)return null;
        Metadata m=new Metadata();m.spoiler=message.media.spoiler;
        if(message.media instanceof TLRPC.TL_messageMediaPhoto) {
            TLRPC.Photo p=MessageObject.getPhoto(message);if(!(p instanceof TLRPC.TL_photo)||p.id==0)return null;
            m.kind="photo";m.id=Long.toString(p.id);
            for(TLRPC.PhotoSize size:p.sizes)if(size!=null&&size.w>0&&size.h>0&&(long)size.w*size.h>(long)m.width*m.height){m.width=size.w;m.height=size.h;m.bytes=Math.max(0,size.size);}
        } else if(message.media instanceof TLRPC.TL_messageMediaDocument) {
            TLRPC.Document d=MessageObject.getDocument(message);if(!(d instanceof TLRPC.TL_document)||d.id==0||d.key!=null)return null;
            m.id=Long.toString(d.id);m.bytes=d.size;m.mime=text(d.mime_type,128);
            m.kind=MessageObject.isVoiceMessage(message)?"voice":MessageObject.isRoundVideoMessage(message)?"video":MessageObject.isVideoMessage(message)?"video":MessageObject.isMusicMessage(message)?"audio":"document";
            m.round=MessageObject.isRoundVideoMessage(message);
            for(TLRPC.DocumentAttribute a:d.attributes){
                if(a instanceof TLRPC.TL_documentAttributeFilename)m.name=text(a.file_name,256);
                if(a instanceof TLRPC.TL_documentAttributeImageSize||a instanceof TLRPC.TL_documentAttributeVideo){m.width=a.w;m.height=a.h;}
                if(a instanceof TLRPC.TL_documentAttributeVideo||a instanceof TLRPC.TL_documentAttributeAudio)m.duration=a.duration;
            }
        } else return null;
        return valid(m)?m:null;
    }
    private static boolean valid(Metadata m){
        if(!Arrays.asList("photo","video","voice","audio","document").contains(m.kind)||m.id==null||!m.id.matches("-?[0-9]{1,19}"))return false;
        try{long id=Long.parseLong(m.id);if(id==0||!Long.toString(id).equals(m.id))return false;}catch(NumberFormatException invalid){return false;}
        return m.bytes>=0&&m.width>=0&&m.height>=0&&Double.isFinite(m.duration)&&m.duration>=0
                &&m.mime!=null&&m.mime.length()<=128&&m.name!=null&&m.name.length()<=256
                &&m.mime.equals(text(m.mime,128))&&m.name.equals(text(m.name,256));
    }
    /** Logical backups contain typed metadata only: no native blobs, paths, copy IDs or remote access references. */
    public static Metadata parse(String value) {
        if(value==null||value.length()>MAX_SUMMARY)throw new IllegalArgumentException("Media metadata exceeds bound");
        try {
            JsonObject j=JsonParser.parseString(value).getAsJsonObject();Set<String> keys=new HashSet<>(Arrays.asList("v","kind","id","bytes","width","height","duration","mime","name","spoiler","round"));
            if(!j.keySet().equals(keys)||j.get("v").getAsInt()!=1)throw new IllegalArgumentException("Unknown media metadata");
            Metadata m=new Metadata();m.kind=j.get("kind").getAsString();m.id=j.get("id").getAsString();m.bytes=j.get("bytes").getAsLong();m.width=j.get("width").getAsInt();m.height=j.get("height").getAsInt();m.duration=j.get("duration").getAsDouble();m.mime=j.get("mime").getAsString();m.name=j.get("name").getAsString();m.spoiler=j.get("spoiler").getAsBoolean();m.round=j.get("round").getAsBoolean();
            if(!valid(m)||!m.json().equals(value))throw new IllegalArgumentException("Invalid media metadata");return m;
        }catch(RuntimeException malformed){throw new IllegalArgumentException("Invalid media metadata",malformed);}
    }
    public static final class View {
        public Metadata metadata;
        public String fingerprint,copyId;
        public boolean external;
    }
    private static void put(SQLiteDatabase db,String eventKey,Metadata metadata){
        if(metadata==null)return;ContentValues v=new ContentValues();v.put("event_key",eventKey);v.put("fingerprint",metadata.fingerprint());v.put("summary",metadata.json());db.insertWithOnConflict("edit_media",null,v,SQLiteDatabase.CONFLICT_IGNORE);
    }
    private static void observed(SQLiteDatabase db,String eventKey,Metadata metadata,long observed){
        put(db,eventKey,metadata);
        if(metadata!=null){ContentValues values=new ContentValues();values.put("origin",0);values.put("observed_at",observed);db.update("events",values,"event_key=? AND kind='edit' AND origin=1",new String[]{eventKey});}
    }
    public static View read(SQLiteDatabase db,String eventKey){
        try(Cursor c=db.rawQuery("SELECT fingerprint,summary,copy_id,external FROM edit_media WHERE event_key=?",new String[]{eventKey})){
            if(!c.moveToFirst())return null;View v=new View();v.metadata=parse(c.getString(1));v.fingerprint=c.getString(0);if(!v.fingerprint.equals(v.metadata.fingerprint()))return null;v.copyId=c.isNull(2)?null:c.getString(2);v.external=c.getInt(3)!=0;return v;
        }
    }
    public static void trim(SQLiteDatabase db){db.execSQL("DELETE FROM edit_media WHERE NOT EXISTS (SELECT 1 FROM events e WHERE e.event_key=edit_media.event_key)");}
    public static void restore(SQLiteDatabase db,String eventKey,String summary){if(summary!=null)put(db,eventKey,parse(summary));}
    private static String key(long dialog,int mid,int date,String body,Metadata metadata){return NiagramXfHistory.eventKey("edit",dialog,mid,date,body,metadata==null?null:metadata.fingerprint());}
    public static boolean supported(TLRPC.Message message){return message!=null&&(message.media instanceof TLRPC.TL_messageMediaPhoto||message.media instanceof TLRPC.TL_messageMediaDocument);}
    public static boolean capture(NiagramXfMoments.Owner owner,TLRPC.Message before,TLRPC.Message after,long dialog,String oldText,String newText) {
        Metadata oldMedia=describe(before),newMedia=describe(after);
        if(!supported(before)&&!supported(after))return false;
        // An optimistic replacement is never a historical version. Its preceding stored content is observed.
        boolean oldKnown=before.send_state==MessageObject.MESSAGE_SEND_STATE_SENT;
        boolean newKnown=after.send_state==MessageObject.MESSAGE_SEND_STATE_SENT&&after.edit_date>0;
        if(!oldKnown&&!newKnown)return true;
        String oldHash=oldMedia==null?"":oldMedia.fingerprint(),newHash=newMedia==null?"":newMedia.fingerprint();
        if(oldKnown&&newKnown&&oldText.equals(newText)&&oldHash.equals(newHash))return true;
        java.util.function.BooleanSupplier copyScope=NiagramXfAttachments.copyScope(owner);long generation=NiagramXfHistory.epoch(owner),observed=System.currentTimeMillis()/1000;
        int mid=after.id,oldDate=before.edit_date,newDate=after.edit_date;
        String oldKey=key(dialog,mid,oldDate,oldText,oldMedia),newKey=key(dialog,mid,newDate,newText,newMedia);
        boolean queued=NiagramXfHistory.submit(owner,"EnableSaveEditsHistory",generation,db->{db.beginTransaction();try{
            if(oldKnown){NiagramXfHistory.event(db,"edit",dialog,mid,oldDate,observed,oldText,false,oldHash.isEmpty()?null:oldHash);observed(db,oldKey,oldMedia,observed);}
            if(newKnown){NiagramXfHistory.event(db,"edit",dialog,mid,newDate,observed,newText,false,newHash.isEmpty()?null:newHash);observed(db,newKey,newMedia,observed);}
            NiagramXfHistory.trim(db);db.setTransactionSuccessful();
        }finally{db.endTransaction();}});
        if(queued){if(oldKnown)archive(owner,before,oldMedia,oldKey,generation,copyScope);if(newKnown)archive(owner,after,newMedia,newKey,generation,copyScope);}return true;
    }
    private static void archive(NiagramXfMoments.Owner owner,TLRPC.Message source,Metadata metadata,String eventKey,long generation,java.util.function.BooleanSupplier copyScope){
        if(metadata==null)return;
        NiagramXfAttachments.captureEditVersion(owner,source,eventKey,()->copyScope.getAsBoolean()&&generation==NiagramXfHistory.epoch(owner),item->{
            if(item==null)return;
            NiagramXfHistory.submit(owner,"EnableSaveEditsHistory",generation,db->{
                ContentValues v=new ContentValues();v.put("copy_id",item.id);v.put("external",item.external?1:0);
                db.update("edit_media",v,"event_key=? AND fingerprint=? AND EXISTS (SELECT 1 FROM events e WHERE e.event_key=edit_media.event_key)",new String[]{eventKey,metadata.fingerprint()});
            });
        });
    }
}
