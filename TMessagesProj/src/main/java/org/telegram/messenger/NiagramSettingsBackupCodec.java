package org.telegram.messenger;

import java.io.*;
import java.util.*;

/** Reads BGram's settings-only Java stream without instantiating serialized classes. */
public final class NiagramSettingsBackupCodec {
    public static final int MAX_BYTES=4*1024*1024, MAX_ITEMS=4096, MAX_STRING_BYTES=1024*1024;
    private NiagramSettingsBackupCodec() {}

    public static byte[] encode(Map<String,?> values) throws IOException {
        HashMap<String,Object> copy=validate(values);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        OutputStream limited=new OutputStream() {
            @Override public void write(int value)throws IOException { if(bytes.size()>=MAX_BYTES)throw new IOException("Settings backup too large");bytes.write(value); }
            @Override public void write(byte[] data,int offset,int count)throws IOException { if(count>MAX_BYTES-bytes.size())throw new IOException("Settings backup too large");bytes.write(data,offset,count); }
        };
        try(ObjectOutputStream output=new ObjectOutputStream(limited)) { output.writeObject(copy); }
        byte[] result=bytes.toByteArray(); if(result.length>MAX_BYTES)throw new IOException("Settings backup too large");
        return result;
    }
    public static HashMap<String,Object> validate(Map<String,?> values) throws IOException {
        if(values==null || values.size()>MAX_ITEMS)throw new IOException("Invalid settings count");
        HashMap<String,Object> copy=new HashMap<>();
        for(Map.Entry<String,?> entry:values.entrySet()) {
            String key=entry.getKey(); Object value=entry.getValue();
            if(key==null || key.length()>4096 || key.isEmpty())throw new IOException("Invalid setting name");
            if(value instanceof Set) {
                Set<?> source=(Set<?>)value;if(source.size()>MAX_ITEMS)throw new IOException("Invalid set size");
                HashSet<String> set=new HashSet<>();
                for(Object item:source) { if(!(item instanceof String) || ((String)item).length()>MAX_STRING_BYTES)throw new IOException("Invalid set member");set.add((String)item); }
                copy.put(key,set);
            } else if(value instanceof String) {
                if(((String)value).length()>MAX_STRING_BYTES)throw new IOException("Setting too large"); copy.put(key,value);
            } else if(value instanceof Boolean || value instanceof Integer || value instanceof Long)copy.put(key,value);
            else if(value instanceof Float && !Float.isNaN((Float)value) && !Float.isInfinite((Float)value))copy.put(key,value);
            else throw new IOException("Unsupported setting value");
        }
        return copy;
    }
    public static HashMap<String,Object> decode(byte[] bytes) throws IOException {
        if(bytes==null || bytes.length<5 || bytes.length>MAX_BYTES)throw new IOException("Invalid backup length");
        Reader reader=new Reader(bytes);
        if(reader.in.readInt()!=0xaced0005)throw new IOException("Not a BGram settings backup");
        Object value=reader.object(0);
        if(!(value instanceof HashMap) || reader.in.available()!=0)throw new IOException("Invalid backup root or trailing data");
        return validate((HashMap<String,Object>)value);
    }

    private static final class Field {
        char type;String name;Field(char type,String name){this.type=type;this.name=name;}
    }
    private static final class Desc {
        String name;int flags;ArrayList<Field> fields=new ArrayList<>();Desc parent;
    }
    private static final class Reader {
        final DataInputStream in;final ArrayList<Object> handles=new ArrayList<>();
        static final Object PENDING=new Object();int objects;
        Reader(byte[] data){in=new DataInputStream(new ByteArrayInputStream(data));}
        int handle(Object value)throws IOException { if(handles.size()>=MAX_ITEMS*8)throw new IOException("Too many handles");handles.add(value);return handles.size()-1; }
        Object reference()throws IOException {
            int index=in.readInt()-0x7e0000;
            if(index<0 || index>=handles.size() || handles.get(index)==PENDING)throw new IOException("Invalid or cyclic reference");
            return handles.get(index);
        }
        String utf(long length)throws IOException {
            if(length<0 || length>MAX_STRING_BYTES || length>in.available())throw new IOException("Invalid string length");
            byte[] bytes=new byte[(int)length];in.readFully(bytes);char[] chars=new char[bytes.length];int count=0;
            for(int i=0;i<bytes.length;) {
                int a=bytes[i++]&255,c;
                if(a>0 && a<128)c=a;
                else if((a&0xe0)==0xc0) {
                    if(i>=bytes.length)throw new IOException("Truncated UTF");int b=bytes[i++]&255;
                    if((b&0xc0)!=0x80)throw new IOException("Invalid UTF");c=((a&31)<<6)|(b&63);
                    if(c<128 && c!=0)throw new IOException("Overlong UTF");
                } else if((a&0xf0)==0xe0) {
                    if(i+1>=bytes.length)throw new IOException("Truncated UTF");int b=bytes[i++]&255,d=bytes[i++]&255;
                    if((b&0xc0)!=0x80 || (d&0xc0)!=0x80)throw new IOException("Invalid UTF");c=((a&15)<<12)|((b&63)<<6)|(d&63);
                    if(c<2048)throw new IOException("Overlong UTF");
                } else throw new IOException("Invalid modified UTF");
                chars[count++]=(char)c;
            }
            return new String(chars,0,count);
        }
        Desc descriptor(int depth)throws IOException {
            if(depth>8)throw new IOException("Class hierarchy too deep");int token=in.readUnsignedByte();
            if(token==0x70)return null;
            if(token==0x71){Object reference=reference();if(!(reference instanceof Desc))throw new IOException("Invalid class reference");return (Desc)reference;}
            if(token!=0x72)throw new IOException("Unsupported class token");
            Desc desc=new Desc();desc.name=utf(in.readUnsignedShort());in.readLong();desc.flags=in.readUnsignedByte();handle(desc);
            if(!Arrays.asList("java.util.HashMap","java.util.HashSet","java.lang.Number","java.lang.Boolean","java.lang.Integer","java.lang.Long","java.lang.Float").contains(desc.name))throw new IOException("Unsupported settings class");
            int fields=in.readUnsignedShort();if(fields>2)throw new IOException("Invalid field count");
            for(int i=0;i<fields;i++) {
                char type=(char)in.readUnsignedByte();String name=utf(in.readUnsignedShort());
                if("ZIFJ".indexOf(type)<0)throw new IOException("Unsupported settings field");
                desc.fields.add(new Field(type,name));
            }
            if(in.readUnsignedByte()!=0x78)throw new IOException("Unsupported class annotation");
            desc.parent=descriptor(depth+1);
            boolean map=desc.name.equals("java.util.HashMap"),set=desc.name.equals("java.util.HashSet"),number=desc.name.equals("java.lang.Number"),bool=desc.name.equals("java.lang.Boolean");
            if(desc.flags!=(map||set?3:2))throw new IOException("Invalid class flags");
            if(map) {
                if(desc.parent!=null || fields!=2 || !field(desc,0,'F',"loadFactor") || !field(desc,1,'I',"threshold"))throw new IOException("Invalid HashMap descriptor");
            } else if(set||number) {
                if(desc.parent!=null || fields!=0)throw new IOException("Invalid set/number descriptor");
            } else {
                char type=bool?'Z':desc.name.equals("java.lang.Integer")?'I':desc.name.equals("java.lang.Long")?'J':'F';
                if(fields!=1 || !field(desc,0,type,"value") || (bool?desc.parent!=null:desc.parent==null || !desc.parent.name.equals("java.lang.Number")))throw new IOException("Invalid scalar descriptor");
            }
            return desc;
        }
        boolean field(Desc d,int at,char type,String name){Field f=d.fields.get(at);return f.type==type && f.name.equals(name);}
        Object scalar(char type)throws IOException {
            switch(type){case 'Z':int value=in.readUnsignedByte();if(value>1)throw new IOException("Invalid Boolean");return value==1;case 'I':return in.readInt();case 'J':return in.readLong();case 'F':return in.readFloat();default:throw new IOException("Unsupported field");}
        }
        void block(int size)throws IOException {
            int token=in.readUnsignedByte();int length=token==0x77?in.readUnsignedByte():token==0x7a?in.readInt():-1;
            if(length!=size)throw new IOException("Invalid collection header");
        }
        Object object(int depth)throws IOException {
            if(depth>8 || ++objects>MAX_ITEMS*8)throw new IOException("Settings graph too large");
            int token=in.readUnsignedByte();
            if(token==0x70)return null;
            if(token==0x71)return reference();
            if(token==0x74 || token==0x7c){String value=utf(token==0x74?in.readUnsignedShort():in.readLong());handle(value);return value;}
            if(token!=0x73)throw new IOException("Unsupported object token");
            Desc desc=descriptor(0);if(desc==null)throw new IOException("Missing descriptor");int slot=handle(PENDING);Object value;
            if(desc.name.equals("java.util.HashMap")) {
                float load=in.readFloat();int threshold=in.readInt();block(8);int capacity=in.readInt(),count=in.readInt();
                if(Float.isNaN(load) || Float.isInfinite(load) || load<=0 || capacity<0 || threshold<0 || count<0 || count>MAX_ITEMS)throw new IOException("Invalid map size");
                HashMap<String,Object> map=new HashMap<>();
                for(int i=0;i<count;i++){Object key=object(depth+1),item=object(depth+1);if(!(key instanceof String) || map.containsKey(key))throw new IOException("Invalid/duplicate setting");map.put((String)key,item);}
                if(in.readUnsignedByte()!=0x78)throw new IOException("Invalid map footer");value=map;
            } else if(desc.name.equals("java.util.HashSet")) {
                block(12);int capacity=in.readInt();float load=in.readFloat();int count=in.readInt();
                if(capacity<0 || Float.isNaN(load) || Float.isInfinite(load) || load<=0 || count<0 || count>MAX_ITEMS)throw new IOException("Invalid set size");
                HashSet<String> set=new HashSet<>();for(int i=0;i<count;i++){Object item=object(depth+1);if(!(item instanceof String) || !set.add((String)item))throw new IOException("Invalid/duplicate set member");}
                if(in.readUnsignedByte()!=0x78)throw new IOException("Invalid set footer");value=set;
            } else if(desc.name.equals("java.lang.Number"))throw new IOException("Abstract Number object");
            else value=scalar(desc.fields.get(0).type);
            handles.set(slot,value);return value;
        }
    }
}
