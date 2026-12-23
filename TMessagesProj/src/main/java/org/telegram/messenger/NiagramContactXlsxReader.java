package org.telegram.messenger;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.io.RandomAccessFile;
import java.io.Reader;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

/** Stream only the selected workbook's contact rows; temporary bytes stay in its private job. */
final class NiagramContactXlsxReader {
    static final int MAX_ZIP_ENTRIES = 128, MAX_XML_DEPTH = 64, MAX_SHEETS = 16;
    static final long MAX_UNCOMPRESSED = 8L * 1024 * 1024 * 1024, MAX_XML_PART = 4L * 1024 * 1024 * 1024;
    static final long MAX_XML_EVENTS = 128000000L, MAX_SHARED_TEXT = 4L * 1024 * 1024 * 1024;
    static final int MAX_SHARED_STRINGS = 4000000, MAX_CELL_TEXT = 65536;
    private static final int MAX_XML_TOKEN = 262144;
    interface RowSink { void row(NiagramContactFileParser.Record row) throws IOException; }
    private static final String MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String STRICT = "http://purl.oclc.org/ooxml/spreadsheetml/main";
    private static final String REL = "http://schemas.openxmlformats.org/package/2006/relationships";
    private NiagramContactXlsxReader() {}

    static void read(File archive, File workDirectory, BooleanSupplier cancelled, RowSink sink) throws IOException {
        if (archive == null || workDirectory == null || cancelled == null || sink == null) throw new IllegalArgumentException("XLSX collaborators");
        try (Parts parts = zip(archive, workDirectory, cancelled)) {
            DiskStrings strings = null;
            try {
                Relations root = new Relations(cancelled); xml(parts.required("_rels/.rels"), root);
                String workbook = null;
                for (Relationship relation : root.rows.values()) if (relation.type.endsWith("/officeDocument")) {
                    if (workbook != null || relation.external) throw failure();
                    workbook = resolve("", relation.target);
                }
                if (workbook == null || !parts.files.containsKey("[Content_Types].xml")) throw failure();
                Workbook book = new Workbook(cancelled); xml(parts.required(workbook), book);
                String folder = workbook.substring(0, workbook.lastIndexOf('/') + 1);
                String file = workbook.substring(workbook.lastIndexOf('/') + 1);
                Relations relations = new Relations(cancelled); xml(parts.required(folder+"_rels/"+file+".rels"), relations);
                for (Relationship relation : relations.rows.values()) if (relation.type.endsWith("/sharedStrings")) {
                    if (strings != null || relation.external) throw failure();
                    strings = new DiskStrings(parts);
                    xml(parts.required(resolve(folder, relation.target)), new SharedStrings(cancelled, strings));
                    strings.finish();
                }
                Set<String> seen = new HashSet<>(); RowBudget budget = new RowBudget();
                for (Sheet sheet : book.sheets) {
                    NiagramContactFileParser.check(cancelled);
                    if (!sheet.visible) continue;
                    Relationship relationship = relations.rows.get(sheet.id);
                    if (relationship == null || relationship.external || !relationship.type.endsWith("/worksheet")) throw failure();
                    String path = resolve(folder, relationship.target);
                    if (!seen.add(path)) throw failure();
                    xml(parts.required(path), new Worksheet(cancelled, sheet.name, strings, sink, budget));
                }
                if (book.sheets.isEmpty()) throw failure();
            } finally { if (strings != null) strings.close(); }
        }
    }
    private static final class RowBudget { int emitted; }
    /** ZIP entry names are keys only. Every on-disk name is generated inside a new private child. */
    private static final class Parts implements Closeable {
        final File directory; final Map<String,File> files = new HashMap<>(); final List<File> owned = new ArrayList<>();
        Parts(File parent) throws IOException {
            File root = parent.getCanonicalFile();
            if (!root.isDirectory()) throw failure();
            directory = new File(root,"xlsx-"+UUID.randomUUID().toString());
            if (!directory.mkdir() || !root.equals(directory.getCanonicalFile().getParentFile())) throw failure();
        }
        File create(String name) throws IOException {
            if (!name.matches("part-[0-9]{3}\\.xml|strings\\.(idx|bin)")) throw failure();
            File file = new File(directory,name);
            if (!directory.getCanonicalFile().equals(file.getCanonicalFile().getParentFile()) || !file.createNewFile()) throw failure();
            owned.add(file); return file;
        }
        File required(String name) throws IOException { File file=files.get(name);if(file==null)throw failure();return file; }
        @Override public void close() throws IOException {
            IOException failure = null;
            for (int i=owned.size()-1;i>=0;i--) {
                File file=owned.get(i);
                if (!directory.getCanonicalFile().equals(file.getCanonicalFile().getParentFile()) || file.exists()&&!file.delete()) failure=new IOException("Private XLSX cleanup failed");
            }
            if (directory.exists()&&!directory.delete()) failure=new IOException("Private XLSX cleanup failed");
            if(failure!=null)throw failure;
        }
    }
    /** Fixed-width offsets provide random shared-string reads without holding the table in memory. */
    private static final class DiskStrings implements Closeable {
        final File indexFile, dataFile;
        DataOutputStream indexOutput; BufferedOutputStream dataOutput;
        RandomAccessFile index, data;
        final LinkedHashMap<Integer,String> cache=new LinkedHashMap<>(16,0.75f,true);
        int count, cachedChars; long total;
        DiskStrings(Parts parts) throws IOException {
            indexFile=parts.create("strings.idx");dataFile=parts.create("strings.bin");
            indexOutput=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(indexFile)));
            try { dataOutput=new BufferedOutputStream(new FileOutputStream(dataFile)); }
            catch(IOException error){indexOutput.close();throw error;}
        }
        void add(String value) throws IOException {
            if(count>=MAX_SHARED_STRINGS || value.length()>MAX_CELL_TEXT)throw failure();
            byte[] bytes=value.getBytes(StandardCharsets.UTF_8);
            if(total+bytes.length>MAX_SHARED_TEXT)throw failure();
            indexOutput.writeLong(total);indexOutput.writeInt(bytes.length);
            dataOutput.write(bytes);total+=bytes.length;count++;
        }
        void finish() throws IOException {
            indexOutput.close();indexOutput=null;dataOutput.close();dataOutput=null;
            index=new RandomAccessFile(indexFile,"r");data=new RandomAccessFile(dataFile,"r");
        }
        String get(int position) throws IOException {
            if(position<0||position>=count)throw failure();String value=cache.get(position);if(value!=null)return value;
            byte[] record=new byte[12];index.seek((long)position*12);index.readFully(record);
            ByteBuffer descriptor=ByteBuffer.wrap(record);long offset=descriptor.getLong();int length=descriptor.getInt();
            if(offset<0||length<0||length>4*MAX_CELL_TEXT||offset+length>total)throw failure();
            byte[] bytes=new byte[length];data.seek(offset);data.readFully(bytes);
            value=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            cache.put(position,value);cachedChars+=value.length();
            while(cache.size()>128||cachedChars>262144){Map.Entry<Integer,String> first=cache.entrySet().iterator().next();cachedChars-=first.getValue().length();cache.remove(first.getKey());}
            return value;
        }
        @Override public void close() throws IOException {
            IOException failed=null;
            for(Closeable resource:new Closeable[]{indexOutput,dataOutput,index,data})if(resource!=null)try{resource.close();}catch(IOException error){failed=error;}
            cache.clear();if(failed!=null)throw failed;
        }
    }
    private static NiagramContactFileParser.ParseFailure failure() {
        return new NiagramContactFileParser.ParseFailure(NiagramContactFileParser.Code.UNSAFE_WORKBOOK,0);
    }
    private static String normalized(String path) throws IOException {
        if(path.isEmpty()||path.startsWith("/")||path.indexOf('\\')>=0||path.indexOf(':')>=0||path.indexOf('\0')>=0)throw failure();
        String[] segments=path.split("/",-1);
        for(int i=0;i<segments.length;i++)if(segments[i].equals("..")||segments[i].equals(".")||segments[i].isEmpty()&&i<segments.length-1)throw failure();
        return path;
    }
    private static String resolve(String folder,String target) throws IOException {
        try {
            URI uri=new URI(target);
            if(uri.isAbsolute()||uri.getRawAuthority()!=null||uri.getQuery()!=null||uri.getFragment()!=null)throw failure();
            String path=uri.getPath();if(path==null||path.indexOf('\\')>=0||path.indexOf(':')>=0||path.indexOf('\0')>=0)throw failure();
            path=path.startsWith("/")?path.substring(1):folder+path;
            List<String> output=new ArrayList<>();
            for(String part:path.split("/",-1)){
                if(part.equals("..")){if(output.isEmpty())throw failure();output.remove(output.size()-1);}
                else if(!part.equals(".")&&!part.isEmpty())output.add(part);
            }
            StringBuilder joined=new StringBuilder();for(String part:output){if(joined.length()>0)joined.append('/');joined.append(part);}
            return normalized(joined.toString());
        } catch(URISyntaxException bad){throw failure();}
    }
    private static Parts zip(File archive,File workDirectory,BooleanSupplier cancelled) throws IOException {
        Parts parts=new Parts(workDirectory);boolean success=false;
        try {
            if(archive.length()<4||archive.length()>MAX_UNCOMPRESSED)throw failure();
            try(FileInputStream signature=new FileInputStream(archive)){if(signature.read()!='P'||signature.read()!='K')throw failure();}
            Set<String> names=new HashSet<>();int count=0;long total=0;
            try(ZipInputStream stream=new ZipInputStream(new BufferedInputStream(new FileInputStream(archive)))){
                ZipEntry entry;byte[] buffer=new byte[8192];
                while((entry=stream.getNextEntry())!=null){
                    NiagramContactFileParser.check(cancelled);
                    if(++count>MAX_ZIP_ENTRIES)throw failure();
                    String name=normalized(entry.getName());if(!names.add(name))throw failure();
                    if(entry.getSize()>MAX_XML_PART)throw failure();
                    boolean keep=!entry.isDirectory()&&(name.endsWith(".xml")||name.endsWith(".rels"));
                    File file=keep?parts.create(String.format(Locale.ROOT,"part-%03d.xml",count)):null;
                    try(FileOutputStream output=file==null?null:new FileOutputStream(file)){
                        int read;long part=0;
                        while((read=stream.read(buffer))!=-1){
                            NiagramContactFileParser.check(cancelled);if(read==0)continue;
                            part+=read;total+=read;if(part>MAX_XML_PART||total>MAX_UNCOMPRESSED)throw failure();
                            if(output!=null)output.write(buffer,0,read);
                        }
                    }
                    if(keep)parts.files.put(name,file);stream.closeEntry();
                }
            }
            success=true;return parts;
        } catch(NiagramContactFileParser.ParseFailure exact){throw exact;}
        catch(IOException invalid){throw failure();}
        finally {if(!success)parts.close();}
    }
    /** Decode the same private bytes twice: mandatory DTD/entity scan, then SAX streaming. */
    private static Reader xmlReader(File file) throws IOException {
        PushbackInputStream stream=new PushbackInputStream(new BufferedInputStream(new FileInputStream(file)),4);
        try {
            byte[] prefix=new byte[4];int count=0,read;
            while(count<4&&(read=stream.read(prefix,count,4-count))>0)count+=read;
            int skip=0;java.nio.charset.Charset charset=StandardCharsets.UTF_8;
            if(count>=3&&prefix[0]==(byte)0xef&&prefix[1]==(byte)0xbb&&prefix[2]==(byte)0xbf)skip=3;
            else if(count>=2&&prefix[0]==(byte)0xff&&prefix[1]==(byte)0xfe){charset=StandardCharsets.UTF_16LE;skip=2;}
            else if(count>=2&&prefix[0]==(byte)0xfe&&prefix[1]==(byte)0xff){charset=StandardCharsets.UTF_16BE;skip=2;}
            else if(count>=4&&prefix[0]==0&&prefix[1]=='<'&&prefix[2]==0&&prefix[3]=='?')charset=StandardCharsets.UTF_16BE;
            else if(count>=4&&prefix[0]=='<'&&prefix[1]==0&&prefix[2]=='?'&&prefix[3]==0)charset=StandardCharsets.UTF_16LE;
            if(count>skip)stream.unread(prefix,skip,count-skip);
            return new InputStreamReader(stream,charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT));
        }catch(IOException|RuntimeException error){stream.close();throw error;}
    }
    private static void scanXml(File file,BooleanSupplier cancelled) throws IOException {
        final String dtd="<!DOCTYPE",entity="<!ENTITY";int d=0,e=0;long total=0;char[] buffer=new char[8192];
        int markup=0,tokenLength=0,previous=0,beforePrevious=0;char quote=0;StringBuilder prefix=new StringBuilder(9);
        try(Reader reader=xmlReader(file)){int length;
            while((length=reader.read(buffer))!=-1){
                NiagramContactFileParser.check(cancelled);total+=length;if(total>MAX_XML_PART)throw failure();
                for(int i=0;i<length;i++){
                    char raw=buffer[i],c=raw;if(c>='a'&&c<='z')c-=32;
                    d=c==dtd.charAt(d)?d+1:c=='<'?1:0;e=c==entity.charAt(e)?e+1:c=='<'?1:0;
                    if(d==dtd.length()||e==entity.length())throw failure();
                    // A SAX implementation may assemble an attribute/comment before
                    // startElement. Bound complete lexical tokens on this first pass.
                    if(markup==0){
                        if(raw=='<'){markup=1;tokenLength=1;quote=0;prefix.setLength(0);prefix.append('<');}
                    }else{
                        if(++tokenLength>MAX_XML_TOKEN)throw failure();
                        if(markup==1){
                            if(prefix.length()<9)prefix.append(raw);
                            if(prefix.length()==4&&prefix.charAt(1)=='!'&&prefix.charAt(2)=='-'&&prefix.charAt(3)=='-')markup=2;
                            else if(prefix.length()==9&&prefix.charAt(1)=='!'&&prefix.toString().equals("<![CDATA["))markup=3;
                            else if(quote!=0){if(raw==quote)quote=0;}
                            else if(raw=='\''||raw=='"')quote=raw;
                            else if(raw=='>')markup=0;
                        }else if(raw=='>'&&(markup==2&&beforePrevious=='-'&&previous=='-'||markup==3&&beforePrevious==']'&&previous==']'))markup=0;
                    }
                    beforePrevious=previous;previous=raw;
                }
            }
        }catch(java.nio.charset.CharacterCodingException bad){throw failure();}
    }
    private static void feature(XMLReader reader,String name,boolean value) {
        try{reader.setFeature(name,value);}catch(SAXException unsupported){/* DTD scan+resolver remain mandatory independent fences. */}
    }
    private static void xml(File file,Base handler) throws IOException {
        scanXml(file,handler.cancelled);
        try(Reader source=xmlReader(file)) {
            SAXParserFactory factory=SAXParserFactory.newInstance();factory.setNamespaceAware(true);factory.setValidating(false);
            XMLReader reader=factory.newSAXParser().getXMLReader();
            feature(reader,"http://apache.org/xml/features/disallow-doctype-decl",true);
            feature(reader,"http://xml.org/sax/features/external-general-entities",false);
            feature(reader,"http://xml.org/sax/features/external-parameter-entities",false);
            feature(reader,"http://apache.org/xml/features/nonvalidating/load-external-dtd",false);
            reader.setEntityResolver((publicId,systemId)->{throw new SAXException("External entity refused");});
            reader.setContentHandler(handler);reader.setErrorHandler(handler);reader.parse(new InputSource(source));
        } catch(SAXException bad){
            if(handler.cancelledFailure!=null)throw handler.cancelledFailure;
            if(handler.ioFailure!=null)throw handler.ioFailure;
            throw failure();
        } catch(javax.xml.parsers.ParserConfigurationException bad){throw failure();}
    }
    private static abstract class Base extends DefaultHandler {
        final BooleanSupplier cancelled;int depth;long events,textCount;NiagramContactFileParser.ParseFailure cancelledFailure;IOException ioFailure;
        final List<String>pathNames=new ArrayList<>(),pathUris=new ArrayList<>();
        Base(BooleanSupplier cancelled){this.cancelled=cancelled;}
        final void tick() throws SAXException {
            try{NiagramContactFileParser.check(cancelled);}catch(NiagramContactFileParser.ParseFailure stop){cancelledFailure=stop;throw new SAXException("Cancelled");}
            if(++events>MAX_XML_EVENTS)throw new SAXException("XML bound");
        }
        @Override public final void startElement(String uri,String local,String qName,Attributes attributes) throws SAXException {
            tick();if(++depth>MAX_XML_DEPTH)throw new SAXException("XML depth");start(uri,local,attributes);pathNames.add(local);pathUris.add(uri);
        }
        @Override public final void endElement(String uri,String local,String qName) throws SAXException {tick();end(uri,local);pathNames.remove(pathNames.size()-1);pathUris.remove(pathUris.size()-1);depth--;}
        @Override public final void characters(char[] value,int start,int length) throws SAXException {
            tick();textCount+=length;if(textCount>MAX_XML_PART)throw new SAXException("XML text bound");text(value,start,length);
        }
        void start(String uri,String name,Attributes a)throws SAXException{}
        void end(String uri,String name)throws SAXException{}
        void text(char[] v,int s,int n)throws SAXException{}
        boolean main(String uri){return MAIN.equals(uri)||STRICT.equals(uri);}
        boolean parentMain(String name){return !pathNames.isEmpty()&&pathNames.get(pathNames.size()-1).equals(name)&&main(pathUris.get(pathUris.size()-1));}
    }
    private static final class Relationship {
        final String type,target;final boolean external;
        Relationship(String type,String target,boolean external){this.type=type;this.target=target;this.external=external;}
    }
    private static final class Relations extends Base {
        final Map<String,Relationship>rows=new LinkedHashMap<>();
        Relations(BooleanSupplier cancelled){super(cancelled);}
        @Override void start(String uri,String name,Attributes a)throws SAXException{
            if(depth==1&&!name.equals("Relationships"))throw new SAXException("Relationships required");
            if(!REL.equals(uri))throw new SAXException("Relationship namespace");
            if(name.equals("Relationship")){
                if(depth!=2)throw new SAXException("Relationship position");
                String id=a.getValue("Id"),type=a.getValue("Type"),target=a.getValue("Target");
                if(id==null||id.isEmpty()||type==null||target==null||id.length()>128||target.length()>2048||rows.size()>=128||rows.containsKey(id))throw new SAXException("Relationship bound");
                String mode=a.getValue("TargetMode");if(mode!=null&&!mode.equals("External")&&!mode.equals("Internal"))throw new SAXException("Relationship mode");
                rows.put(id,new Relationship(type,target,"External".equals(mode)));
            }
        }
    }
    private static final class Sheet {
        final String id,name;final boolean visible;
        Sheet(String id,String name,boolean visible){this.id=id;this.name=name;this.visible=visible;}
    }
    private static final class Workbook extends Base {
        final List<Sheet>sheets=new ArrayList<>();final Set<String>ids=new HashSet<>(),names=new HashSet<>();
        Workbook(BooleanSupplier cancelled){super(cancelled);}
        @Override void start(String uri,String name,Attributes a)throws SAXException{
            if(depth==1&&(!name.equals("workbook")||!main(uri)))throw new SAXException("Workbook required");
            if(name.equals("sheet")&&main(uri)){
                if(depth!=3||!parentMain("sheets"))throw new SAXException("Sheet position");
                String id=a.getValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships","id");
                if(id==null)id=a.getValue("http://purl.oclc.org/ooxml/officeDocument/relationships","id");
                String label=a.getValue("name"),state=a.getValue("state");
                if(id==null||label==null||label.isEmpty()||label.length()>256||!ids.add(id)||!names.add(label)||sheets.size()>=MAX_SHEETS)throw new SAXException("Sheet declaration");
                if(state!=null&&!state.equals("visible")&&!state.equals("hidden")&&!state.equals("veryHidden"))throw new SAXException("Sheet state");
                sheets.add(new Sheet(id,label,state==null||state.equals("visible")));
            }
        }
    }
    private static final class SharedStrings extends Base {
        final DiskStrings values;StringBuilder value;boolean inText;int phoneticDepth;
        SharedStrings(BooleanSupplier cancelled,DiskStrings values){super(cancelled);this.values=values;}
        @Override void start(String uri,String name,Attributes a)throws SAXException{
            if(depth==1&&(!name.equals("sst")||!main(uri)))throw new SAXException("Shared strings required");
            if(main(uri)&&name.equals("si")){if(depth!=2||!parentMain("sst")||value!=null||values.count>=MAX_SHARED_STRINGS)throw new SAXException("Shared bound");value=new StringBuilder();}
            if(main(uri)&&name.equals("rPh"))phoneticDepth=depth;
            if(main(uri)&&name.equals("t")&&value!=null&&phoneticDepth==0&&(parentMain("si")||parentMain("r")))inText=true;
        }
        @Override void text(char[]v,int s,int n)throws SAXException{if(inText){value.append(v,s,n);if(value.length()>MAX_CELL_TEXT)throw new SAXException("Shared text bound");}}
        @Override void end(String uri,String name)throws SAXException{
            if(main(uri)&&name.equals("t"))inText=false;
            if(main(uri)&&name.equals("rPh"))phoneticDepth=0;
            if(main(uri)&&name.equals("si")){if(value==null)throw new SAXException("Shared shape");try{values.add(value.toString());}catch(IOException error){ioFailure=error;throw new SAXException(error);}value=null;}
        }
    }
    private static final class Worksheet extends Base {
        final String sheet;final DiskStrings shared;final RowSink sink;final RowBudget budget;
        List<String>cells;Set<Integer>formulas,invalid;int row,lastRow,column,nextColumn,declaredRows;String type;
        boolean cell,inValue,inInlineText,formula;StringBuilder value,inline;
        Worksheet(BooleanSupplier cancelled,String sheet,DiskStrings shared,RowSink sink,RowBudget budget){super(cancelled);this.sheet=sheet;this.shared=shared;this.sink=sink;this.budget=budget;}
        @Override void start(String uri,String name,Attributes a)throws SAXException{
            if(depth==1&&(!name.equals("worksheet")||!main(uri)))throw new SAXException("Worksheet required");
            if(!main(uri))return;
            if(name.equals("row")){
                if(depth!=3||!parentMain("sheetData"))throw new SAXException("Row position");
                if(cells!=null||++declaredRows>NiagramContactFileParser.MAX_RECORDS+1)throw new SAXException("Row bound");
                String number=a.getValue("r");row=number==null?lastRow+1:integer(number,1,1048576);
                if(row<=lastRow)throw new SAXException("Row order");lastRow=row;nextColumn=0;cells=new ArrayList<>();formulas=new HashSet<>();invalid=new HashSet<>();
            }else if(name.equals("c")){
                if(depth!=4||!parentMain("row"))throw new SAXException("Cell position");
                if(cells==null||cell)throw new SAXException("Cell outside row");
                column=coordinate(a.getValue("r"),row,nextColumn);
                if(column<nextColumn||column>=NiagramContactFileParser.MAX_COLUMNS)throw new SAXException("Column bound/order");
                nextColumn=column+1;while(cells.size()<=column)cells.add("");
                type=a.getValue("t");if(type==null)type="n";
                cell=true;formula=false;value=new StringBuilder();inline=new StringBuilder();
            }else if(cell&&name.equals("f"))formula=true;
            else if(cell&&name.equals("v"))inValue=true;
            else if(cell&&name.equals("t"))inInlineText=true;
        }
        @Override void text(char[]v,int s,int n)throws SAXException{
            if(inValue)value.append(v,s,n);if(inInlineText)inline.append(v,s,n);
            if(value!=null&&(value.length()>MAX_CELL_TEXT||inline.length()>MAX_CELL_TEXT))throw new SAXException("Cell text bound");
        }
        @Override void end(String uri,String name)throws SAXException{
            if(!main(uri))return;
            if(name.equals("v"))inValue=false;if(name.equals("t"))inInlineText=false;
            if(name.equals("c")){
                if(!cell)throw new SAXException("Cell shape");String decoded="";
                if(formula)formulas.add(column);
                else if(type.equals("inlineStr"))decoded=inline.toString();
                else if(type.equals("s")){
                    if(shared==null)throw new SAXException("Missing shared strings");int index=integer(value.toString().trim(),0,shared.count-1);try{decoded=shared.get(index);}catch(IOException error){ioFailure=error;throw new SAXException(error);}
                }else if(type.equals("str"))decoded=value.toString();
                else if(type.equals("n")){
                    String number=value.toString().trim();
                    if(!number.isEmpty())try{
                        if(number.length()>128)throw new NumberFormatException();BigDecimal decimal=new BigDecimal(number).stripTrailingZeros();
                        if(decimal.scale()>0||(long)decimal.precision()+Math.max(0L,-(long)decimal.scale())>64L)throw new NumberFormatException();
                        decoded=decimal.toPlainString();
                    }catch(NumberFormatException bad){invalid.add(column);}
                }else invalid.add(column);
                cells.set(column,decoded);cell=false;value=inline=null;
            }else if(name.equals("row")){
                if(cells==null||cell)throw new SAXException("Row shape");boolean used=!formulas.isEmpty()||!invalid.isEmpty();for(String text:cells)if(!text.trim().isEmpty())used=true;
                if(used){
                    if(++budget.emitted>NiagramContactFileParser.MAX_RECORDS+MAX_SHEETS)throw new SAXException("Row bound");
                    try{sink.row(new NiagramContactFileParser.Record(cells,row,sheet,formulas,invalid));}
                    catch(IOException error){ioFailure=error;throw new SAXException(error);}
                }
                cells=null;
            }
        }
        private int coordinate(String value,int row,int fallback)throws SAXException{
            if(value==null)return fallback;int i=0,column=0;
            while(i<value.length()&&value.charAt(i)>='A'&&value.charAt(i)<='Z'){
                column=column*26+(value.charAt(i)-'A'+1);if(column>NiagramContactFileParser.MAX_COLUMNS)throw new SAXException("Column bound");i++;
            }
            if(i==0||i==value.length()||integer(value.substring(i),1,1048576)!=row)throw new SAXException("Cell reference");return column-1;
        }
    }
    private static int integer(String value,int minimum,int maximum)throws SAXException{
        try{if(!value.matches("[0-9]{1,10}"))throw new NumberFormatException();int result=Integer.parseInt(value);if(result<minimum||result>maximum)throw new NumberFormatException();return result;}
        catch(NumberFormatException bad){throw new SAXException("Invalid numeric index");}
    }
}
