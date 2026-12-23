package org.telegram.messenger;

import java.io.*;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Selected-file parsing: bounded working memory, private disk staging, no network. */
public final class NiagramContactFileParser {
    public static final long MAX_BYTES=8L*1024*1024*1024;
    public static final int MAX_RECORDS=1_000_000,MAX_ENTRIES=1_000_000;
    public static final int MAX_NAME_CODEPOINTS=256,MAX_COLUMNS=256,MAX_CELL_CHARS=65536,MAX_ROW_CHARS=1024*1024;
    private NiagramContactFileParser(){}
    public enum Code {
        INVALID_PHONE, EMPTY_PHONE, MISSING_COUNTRY_CODE, INVALID_COUNTRY_CODE,
        NEEDS_TRUNK_REVIEW, MISSING_PHONE_COLUMN, MALFORMED_CSV, MALFORMED_VCARD,
        NAME_TOO_LONG, FORMULA_CELL, UNSUPPORTED_ENCODING, UNSUPPORTED_FORMAT,
        FILE_TOO_LARGE, TOO_MANY_RECORDS, TOO_MANY_COLUMNS, CANCELLED, UNSAFE_WORKBOOK, UNSUPPORTED_CELL,
        INVALID_ARCHIVE, ARCHIVE_CONTENTS, ARCHIVE_SIZE
    }
    public static final class ParseFailure extends IOException {
        public final Code code;public final int sourceLine;
        public ParseFailure(Code code,int sourceLine){super(code.name());this.code=code;this.sourceLine=sourceLine;}
    }
    public static final class Entry {
        public final String phone,phoneE164,firstName,lastName,sourceSheet;public final int sourceLine;
        Entry(String phone,String first,String last,int line,String sheet){this.phone=phone;phoneE164=phone;firstName=first;lastName=last;sourceLine=line;sourceSheet=sheet;}
    }
    public static final class Issue {
        public final int sourceLine;public final String sourceSheet;public final Code code;
        Issue(int line,String sheet,Code code){sourceLine=line;sourceSheet=sheet;this.code=code;}
    }
    public static final class Result implements Closeable {
        public final List<Entry> entries;public final List<Issue> issues;
        public final int duplicateCount,totalRecords;public final String format;
        private final NiagramContactFileStore store;
        public final boolean fromArchive;
        Result(Accumulator value,String format,boolean fromArchive){this.fromArchive=fromArchive;store=value.store;entries=store.entries();issues=store.issues();duplicateCount=value.duplicates;totalRecords=value.records;this.format=format;}
        public boolean diskBacked(){return true;}
        /** Caller must run disk reads on its worker; every returned page is bounded. */
        public List<Entry> page(int from,int limit){
            if(from<0||from>entries.size()||limit<1||limit>500)throw new IllegalArgumentException("Bounded page required");
            List<Entry> page=new ArrayList<>(Math.min(limit,entries.size()-from));for(int i=from;i<entries.size()&&i<from+limit;i++)page.add(entries.get(i));return page;
        }
        public void close(){store.close();}
    }
    static final class Record {
        final List<String> cells;final int line;final String sheet;final Set<Integer> formulas,invalid;
        Record(List<String> cells,int line,String sheet,Set<Integer> formulas){this(cells,line,sheet,formulas,Collections.emptySet());}
        Record(List<String> cells,int line,String sheet,Set<Integer> formulas,Set<Integer> invalid){this.cells=cells;this.line=line;this.sheet=sheet;this.formulas=formulas;this.invalid=invalid;}
    }
    public static Result parse(InputStream input,String name,String country)throws IOException{return parse(input,name,country,false,()->false);}
    public static Result parse(InputStream input,String name,String country,BooleanSupplier cancel)throws IOException{return parse(input,name,country,false,cancel);}
    public static Result parse(InputStream input,String name,String country,boolean zero)throws IOException{return parse(input,name,country,zero,()->false);}
    public static Result parse(InputStream input,String name,String country,boolean zero,BooleanSupplier cancel)throws IOException {
        String temporary=System.getProperty("java.io.tmpdir");if(temporary==null)throw new IOException("Private staging unavailable");
        return parseToDisk(input,name,country,zero,new File(temporary,"niagram-contact-parser"),cancel);
    }
    /** Android callers supply their private cache directory. Caller owns input and Result. */
    public static Result parseToDisk(InputStream input,String name,String country,boolean zero,File parent,BooleanSupplier cancel)throws IOException {
        if(input==null||cancel==null||parent==null)throw new IllegalArgumentException("Parser collaborators");
        String code=normalizeCallingCode(country);NiagramContactFileStore.cleanupAbandoned(parent);
        NiagramContactFileStore store=NiagramContactFileStore.create(parent,cancel);boolean success=false;
        try {
            File source = new File(store.directory(), "source.input");
            String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
            // SAF display names are not reliable: sniff the local ZIP header and replay the probe.
            PushbackInputStream probe = new PushbackInputStream(input, 4);
            byte[] magic = new byte[4];
            int magicLength = 0;
            while (magicLength < magic.length) {
                int n = probe.read(magic, magicLength, magic.length - magicLength);
                if (n < 0) break;
                if (n == 0) {
                    int one = probe.read();
                    if (one < 0) break;
                    magic[magicLength++] = (byte) one;
                } else {
                    magicLength += n;
                }
            }
            if (magicLength > 0) probe.unread(magic, 0, magicLength);
            boolean zipMagic = magicLength == 4 && magic[0] == 'P' && magic[1] == 'K' && magic[2] == 3 && magic[3] == 4;
            boolean fromArchive = lower.endsWith(".zip") || zipMagic;
            if (fromArchive) {
                File archive = new File(store.directory(), "contacts.zip");
                copy(probe, archive, cancel, NiagramContactArchive.MAX_ARCHIVE_BYTES, Code.ARCHIVE_SIZE);
                lower = NiagramContactArchive.unpack(archive, source, cancel);
                if (!archive.delete()) throw new IOException("Private archive cleanup failed");
            } else {
                copy(probe, source, cancel, MAX_BYTES, Code.FILE_TOO_LARGE);
            }
            String format;
            Accumulator out=new Accumulator(code,zero,cancel,store);
            if(lower.endsWith(".xlsx")){
                Table table=new Table(out);NiagramContactXlsxReader.read(source,store.directory(),cancel,table::row);format="xlsx";
            }else{
                if(lower.endsWith(".xls")||lower.endsWith(".xlsm"))throw new ParseFailure(Code.UNSUPPORTED_FORMAT,0);
                String start=prefix(source,cancel);
                if(lower.endsWith(".vcf")||start.regionMatches(true,0,"BEGIN:VCARD",0,11)){
                    try(CharInput chars=characters(source,cancel)){vcard(chars,out);}format="vcf";
                }else{
                    char separator;try(CharInput chars=characters(source,cancel)){separator=delimiter(chars);}
                    Table table=new Table(out);
                    if(lower.endsWith(".csv")||separator!=0){try(CharInput chars=characters(source,cancel)){csv(chars,separator==0?',':separator,table,cancel);}format="csv";}
                    else{try(CharInput chars=characters(source,cancel)){lines(chars,table);}format="txt";}
                }
            }
            check(cancel);store.seal();source.delete();Result result=new Result(out,format,fromArchive);success=true;return result;
        }catch(CharacterCodingException bad){throw new ParseFailure(Code.UNSUPPORTED_ENCODING,0);}
        finally{if(!success)store.close();}
    }
    static void check(BooleanSupplier cancelled)throws ParseFailure {
        boolean stop;try{stop=cancelled.getAsBoolean();}catch(RuntimeException unavailable){stop=true;}
        if(stop||Thread.currentThread().isInterrupted())throw new ParseFailure(Code.CANCELLED,0);
    }
    static void copy(InputStream input,File output,BooleanSupplier cancel,long limit,Code tooLarge)throws IOException {
        byte[] buffer=new byte[65536];long count=0,spaceCheck=0;
        try(OutputStream target=new BufferedOutputStream(new FileOutputStream(output),65536)){
            for(;;){check(cancel);int n=input.read(buffer);if(n<0)break;if(n==0){int one=input.read();if(one<0)break;buffer[0]=(byte)one;n=1;}
                count+=n;if(count>limit)throw new ParseFailure(tooLarge,0);
                if(count>=spaceCheck){long free=output.getParentFile().getUsableSpace();if(free>0&&free<8L*1024*1024)throw new IOException("Private staging space unavailable");spaceCheck=count+1024*1024;}
                target.write(buffer,0,n);
            }
        }
        check(cancel);
    }
    private static CharInput characters(File source,BooleanSupplier cancelled)throws IOException {
        PushbackInputStream input=new PushbackInputStream(new BufferedInputStream(new FileInputStream(source),65536),3);
        try{
            byte[] head=new byte[3];int count=0;while(count<3){int n=input.read(head,count,3-count);if(n<0)break;count+=n;}
            int skip=0;java.nio.charset.Charset encoding=StandardCharsets.UTF_8;
            if(count>=3&&head[0]==(byte)0xef&&head[1]==(byte)0xbb&&head[2]==(byte)0xbf)skip=3;
            else if(count>=2&&head[0]==(byte)0xff&&head[1]==(byte)0xfe){skip=2;encoding=StandardCharsets.UTF_16LE;}
            else if(count>=2&&head[0]==(byte)0xfe&&head[1]==(byte)0xff){skip=2;encoding=StandardCharsets.UTF_16BE;}
            if(count>skip)input.unread(head,skip,count-skip);
            CharInput chars=new CharInput(new InputStreamReader(input,encoding.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)),cancelled);
            if(chars.peek()==0xfeff)chars.read();return chars;
        }catch(IOException|RuntimeException failure){input.close();throw failure;}
    }
    private static final class CharInput implements Closeable {
        final Reader reader;final BooleanSupplier cancelled;final char[] buffer=new char[8192];int offset,length,pushed=-2,line=1;
        CharInput(Reader reader,BooleanSupplier cancelled){this.reader=reader;this.cancelled=cancelled;}
        int read()throws IOException {
            if(pushed!=-2){int c=pushed;pushed=-2;return c;}
            if(offset>=length){check(cancelled);length=reader.read(buffer);offset=0;if(length<0)return -1;if(length==0)return read();}
            return buffer[offset++];
        }
        int peek()throws IOException {if(pushed==-2)pushed=read();return pushed;}
        void newline()throws ParseFailure{if(line==Integer.MAX_VALUE)throw new ParseFailure(Code.TOO_MANY_RECORDS,line);line++;}
        String physicalLine()throws IOException {
            StringBuilder text=new StringBuilder();int c;
            while((c=read())!=-1){if(c=='\n'||c=='\r'){if(c=='\r'&&peek()=='\n')read();newline();return text.toString();}text.append((char)c);if(text.length()>MAX_CELL_CHARS)throw new ParseFailure(Code.FILE_TOO_LARGE,line);}
            return text.length()==0?null:text.toString();
        }
        public void close()throws IOException{reader.close();}
    }
    private static String prefix(File source,BooleanSupplier cancel)throws IOException {
        try(CharInput input=characters(source,cancel)){
            StringBuilder text=new StringBuilder();int c;while((c=input.read())!=-1){if(text.length()==0&&Character.isWhitespace((char)c))continue;text.append((char)c);if(text.length()==11)break;}return text.toString();
        }
    }
    private static char delimiter(CharInput input)throws IOException {
        int[] counts=new int[3];char[] candidates={',',';','\t'};boolean quoted=false,content=false;int c;
        while((c=input.read())!=-1){
            if(c=='"'){content=true;if(quoted&&input.peek()=='"')input.read();else quoted=!quoted;}
            else if(!quoted&&(c=='\r'||c=='\n')){if(content)break;}
            else if(!quoted){if(!Character.isWhitespace((char)c))content=true;for(int n=0;n<3;n++)if(c==candidates[n])counts[n]++;}
        }
        int best=-1;for(int n=0;n<3;n++)if(counts[n]>0&&(best<0||counts[n]>counts[best]))best=n;return best<0?0:candidates[best];
    }
    private static void lines(CharInput input,Table table)throws IOException {
        int rows=0;for(;;){int line=input.line;String value=input.physicalLine();if(value==null)return;if(value.trim().isEmpty())continue;
            // A recognized phone-column header is not a data record. The
            // accumulator still rejects headerless record 1,000,001 exactly.
            if(++rows>MAX_RECORDS+1)throw new ParseFailure(Code.TOO_MANY_RECORDS,line);table.row(new Record(Collections.singletonList(value),line,"",Collections.emptySet()));}
    }
    private static void append(StringBuilder field,char c,int line)throws ParseFailure{field.append(c);if(field.length()>MAX_CELL_CHARS)throw new ParseFailure(Code.FILE_TOO_LARGE,line);}
    private static void csv(CharInput input,char separator,Table table,BooleanSupplier cancelled)throws IOException {
        List<String> cells=new ArrayList<>();StringBuilder field=new StringBuilder();boolean quoted=false,closed=false;int recordLine=1,recordChars=0,rows=0;
        for(;;){int value=input.read();boolean eof=value<0;char c=eof?'\n':(char)value;
            if(++recordChars>MAX_ROW_CHARS)throw new ParseFailure(Code.FILE_TOO_LARGE,recordLine);
            if(quoted){
                if(eof)throw new ParseFailure(Code.MALFORMED_CSV,recordLine);
                if(c=='"'){if(input.peek()=='"'){append(field,'"',recordLine);input.read();}else{quoted=false;closed=true;}}
                else{append(field,c,recordLine);if(c=='\n'||c=='\r'&&input.peek()!='\n')input.newline();}
                continue;
            }
            if(c=='"'){if(closed||!field.toString().trim().isEmpty())throw new ParseFailure(Code.MALFORMED_CSV,recordLine);field.setLength(0);quoted=true;}
            else if(c==separator||c=='\r'||c=='\n'){
                cells.add(field.toString());if(cells.size()>MAX_COLUMNS)throw new ParseFailure(Code.TOO_MANY_COLUMNS,recordLine);field.setLength(0);closed=false;
                if(c!=separator){boolean empty=true;for(String cell:cells)if(!cell.trim().isEmpty()){empty=false;break;}
                    if(!empty){if(++rows>MAX_RECORDS+16)throw new ParseFailure(Code.TOO_MANY_RECORDS,recordLine);table.row(new Record(cells,recordLine,"",Collections.emptySet()));}
                    cells=new ArrayList<>();if(c=='\r'&&input.peek()=='\n')input.read();input.newline();recordLine=input.line;recordChars=0;
                }
            }else if(closed){if(!Character.isWhitespace(c))throw new ParseFailure(Code.MALFORMED_CSV,recordLine);}
            else append(field,c,recordLine);
            if(eof)return;
        }
    }
    private static final class Accumulator {
        final String country;final boolean stripZero;final BooleanSupplier cancelled;final NiagramContactFileStore store;int records,duplicates,issues;
        Accumulator(String country,boolean stripZero,BooleanSupplier cancel,NiagramContactFileStore store){this.country=country;this.stripZero=stripZero;cancelled=cancel;this.store=store;}
        void record(int line)throws IOException{check(cancelled);if(++records>MAX_RECORDS)throw new ParseFailure(Code.TOO_MANY_RECORDS,line);}
        void issue(int line,String sheet,Code code)throws IOException{store.issue(new Issue(line,sheet,code));issues++;}
        void add(String raw,String first,String last,int line,String sheet)throws IOException{
            check(cancelled);first=first==null?"":first.trim();last=last==null?"":last.trim();
            if(first.codePointCount(0,first.length())>MAX_NAME_CODEPOINTS||last.codePointCount(0,last.length())>MAX_NAME_CODEPOINTS){issue(line,sheet,Code.NAME_TOO_LONG);return;}
            final String canonical;try{canonical=phone(raw,country,stripZero);}catch(PhoneFailure failure){issue(line,sheet,failure.code);return;}
            if(!store.add(new Entry(canonical,first,last,line,sheet)))duplicates++;
        }
    }
    private static String digits(String value) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length();) {
            int cp = value.codePointAt(i); i += Character.charCount(cp);
            int digit = Character.digit(cp, 10); if(digit>=0)out.append((char)('0'+digit));else out.appendCodePoint(cp);
        }
        return out.toString();
    }
    private static String normalizeCallingCode(String value) throws ParseFailure {
        if (value == null || value.trim().isEmpty()) return "";
        String code = digits(value.trim()); if (code.startsWith("+")) code = code.substring(1);
        if (!code.matches("[1-9][0-9]{0,2}")) throw new ParseFailure(Code.INVALID_COUNTRY_CODE, 0);
        return code;
    }
    private static String phone(String value, String country, boolean stripZero) throws PhoneFailure {
        if(value!=null&&(value.indexOf('\r')>=0||value.indexOf('\n')>=0||value.indexOf('\u2028')>=0||value.indexOf('\u2029')>=0))throw new PhoneFailure(Code.INVALID_PHONE);
        String raw = value == null ? "" : value.trim();
        if (raw.isEmpty()) throw new PhoneFailure(Code.EMPTY_PHONE);
        if (raw.regionMatches(true, 0, "tel:", 0, 4)) raw = raw.substring(4);
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < raw.length();) {
            int cp = raw.codePointAt(i); i += Character.charCount(cp);
            int digit = Character.digit(cp, 10);
            if (digit >= 0) clean.append((char)('0' + digit));
            else if ((cp == '+' || cp == 0xff0b) && clean.length() == 0) clean.append('+');
            else if (Character.isSpaceChar(cp) || cp=='\t' || cp == '(' || cp == ')' || cp == '.' || Character.getType(cp) == Character.DASH_PUNCTUATION
                    ||cp==0x200e||cp==0x200f||cp>=0x202a&&cp<=0x202e||cp>=0x2066&&cp<=0x2069) {}
            else throw new PhoneFailure(Code.INVALID_PHONE);
        }
        String number = clean.toString();
        if(number.isEmpty()||number.equals("+")||number.equals("00"))throw new PhoneFailure(Code.INVALID_PHONE);
        boolean international = number.startsWith("+") || number.startsWith("00");
        if (number.startsWith("00")) number = "+" + number.substring(2);
        if (!international) {
            if (country.isEmpty()) throw new PhoneFailure(Code.MISSING_COUNTRY_CODE);
            if (number.startsWith("0")) {
                if (!stripZero) throw new PhoneFailure(Code.NEEDS_TRUNK_REVIEW);
                number = number.substring(1); // Exactly one explicitly selected national trunk zero.
                if (number.startsWith("0")) throw new PhoneFailure(Code.NEEDS_TRUNK_REVIEW);
            }
            number = "+" + country + number;
        }
        if (!number.matches("\\+[1-9][0-9]{1,14}")) throw new PhoneFailure(Code.INVALID_PHONE);
        return number;
    }
    private static final class PhoneFailure extends Exception {
        final Code code; PhoneFailure(Code code) { this.code = code; }
    }
    private static String header(String value) {
        String s = value.trim().toLowerCase(Locale.ROOT); StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) if (Character.isLetterOrDigit(s.charAt(i))) out.append(s.charAt(i));
        return out.toString();
    }
    private static boolean phoneHeader(String value) {
        String h = header(value);
        return h.equals("number") || h.equals("شماره") || h.equals("شمارهتلفن") || h.equals("شمارهتلگرام") || h.equals("شمارهتماس") || h.equals("تلفن") || h.equals("موبایل")
                || h.equals("phonee164") || h.equals("e164") || h.equals("telegramnumber")
                || h.matches("(?:phone|phonenumber|mobile|telephone|tel)[1-9]?[0-9]*(?:value|number)?");
    }
    private static String at(Record row, int index) { return index >= 0 && index < row.cells.size() ? row.cells.get(index) : ""; }
    private static String unescape(String value) {
        StringBuilder out = new StringBuilder(); boolean slash = false;
        for (int i=0;i<value.length();i++) { char c=value.charAt(i); if(slash){out.append(c=='n'||c=='N'?'\n':c);slash=false;}else if(c=='\\')slash=true;else out.append(c); }
        if(slash)out.append('\\'); return out.toString();
    }
    private static List<String> splitEscaped(String value, char separator) {
        List<String> out=new ArrayList<>();StringBuilder token=new StringBuilder();boolean slash=false;
        for(int i=0;i<value.length();i++){char c=value.charAt(i);if(slash){token.append('\\').append(c);slash=false;}else if(c=='\\')slash=true;else if(c==separator){out.add(unescape(token.toString()));token.setLength(0);}else token.append(c);}
        if(slash)token.append('\\');out.add(unescape(token.toString()));return out;
    }
    private static final class Table {
        final Accumulator out;String sheet=null;List<Integer> phones=null;int first=-1,last=-1,full=-1,headerless=-1;boolean rejected=false;
        Table(Accumulator out){this.out=out;}
        void row(Record row)throws IOException{
            check(out.cancelled);
            if (sheet == null || !sheet.equals(row.sheet)) {
                sheet = row.sheet; phones = new ArrayList<>(); first = last = full = headerless = -1; rejected = false;
                for (int i = 0; i < row.cells.size(); i++) {
                    String h = header(row.cells.get(i)); if (phoneHeader(h)) phones.add(i);
                    if (h.equals("firstname") || h.equals("givenname") || h.equals("نام")) first = i;
                    else if (h.equals("lastname") || h.equals("familyname") || h.equals("surname") || h.equals("نامخانوادگی")) last = i;
                    else if (h.equals("name") || h.equals("fullname") || h.equals("نامکامل")) full = i;
                }
                if (!phones.isEmpty()) {
                    if (!row.formulas.isEmpty()) { out.issue(row.line, sheet, Code.FORMULA_CELL); rejected = true; }
                    return;
                }
                if(first>=0||last>=0||full>=0){out.issue(row.line,sheet,Code.MISSING_PHONE_COLUMN);rejected=true;return;}
                // Headerless files accept only an unambiguous single phone column.
                // Multiple columns without named phone fields are never guessed.
                for(int i=0;i<row.cells.size();i++)if(!row.cells.get(i).trim().isEmpty()){
                    if(headerless!=-1){headerless=-2;break;}headerless=i;
                }
                if(headerless>=0)phones.add(headerless);
                else { out.issue(row.line, sheet, Code.MISSING_PHONE_COLUMN); rejected = true; }
            }
            if (rejected) return;
            out.record(row.line);
            if(headerless>=0){boolean ambiguous=false;for(int i=0;i<row.cells.size();i++)if(i!=headerless&&(!row.cells.get(i).trim().isEmpty()||row.formulas.contains(i)||row.invalid.contains(i)))ambiguous=true;
                if(ambiguous){out.issue(row.line,sheet,Code.MISSING_PHONE_COLUMN);return;}}
            Set<Integer> used = new HashSet<>(phones); if (first >= 0) used.add(first); if (last >= 0) used.add(last); if (full >= 0) used.add(full);
            boolean formula = false; for (Integer index : used) if (row.formulas.contains(index)) formula = true;
            if (formula) { out.issue(row.line, sheet, Code.FORMULA_CELL); return; }
            boolean invalid=false;for(Integer index:used)if(row.invalid.contains(index))invalid=true;
            if(invalid){out.issue(row.line,sheet,Code.UNSUPPORTED_CELL);return;}
            String firstName = at(row, first); if (firstName.trim().isEmpty()) firstName = at(row, full);
            boolean anyPhone=false;for(Integer index:phones)if(!at(row,index).trim().isEmpty())anyPhone=true;
            if(!anyPhone)out.issue(row.line,sheet,Code.EMPTY_PHONE);
            else for (Integer index : phones) if(!at(row,index).trim().isEmpty())out.add(at(row,index), firstName, at(row,last), row.line, sheet);
        }
    }

    private static final class Card {
        final Accumulator out;boolean active,invalid;int cardLine;String first="",last="",fn="";final List<Record> phones=new ArrayList<>();
        Card(Accumulator out){this.out=out;}
        void property(String value,int line)throws IOException {
            check(out.cancelled);
            if(value.trim().equalsIgnoreCase("BEGIN:VCARD")){if(active)throw new ParseFailure(Code.MALFORMED_VCARD,line);active=true;invalid=false;cardLine=line;first=last=fn="";phones.clear();return;}
            if(value.trim().equalsIgnoreCase("END:VCARD")){
                if(!active)throw new ParseFailure(Code.MALFORMED_VCARD,line);out.record(cardLine);
                if(invalid)out.issue(cardLine,"",Code.MALFORMED_VCARD);else if(phones.isEmpty())out.issue(cardLine,"",Code.EMPTY_PHONE);
                else for(Record p:phones)out.add(p.cells.get(0),first.isEmpty()&&last.isEmpty()?fn:first,last,p.line,"");active=false;return;
            }
            if(!active)throw new ParseFailure(Code.MALFORMED_VCARD,line);int colon=value.indexOf(':');if(colon<1){invalid=true;return;}
            String property=value.substring(0,colon),payload=value.substring(colon+1);int semicolon=property.indexOf(';');String field=semicolon<0?property:property.substring(0,semicolon);
            int group=field.lastIndexOf('.');if(group>=0)field=field.substring(group+1);field=field.toUpperCase(Locale.ROOT);String upper=property.toUpperCase(Locale.ROOT);
            if((field.equals("FN")||field.equals("N")||field.equals("TEL"))&&(upper.contains("ENCODING=")||upper.contains("CHARSET=")&&!upper.contains("CHARSET=UTF-8"))){invalid=true;return;}
            if(field.equals("FN"))fn=unescape(payload);
            else if(field.equals("N")){List<String> parts=splitEscaped(payload,';');last=parts.get(0);first=parts.size()>1?parts.get(1):"";if(parts.size()>2&&!parts.get(2).isEmpty())first+=(first.isEmpty()?"":" ")+parts.get(2);}
            else if(field.equals("TEL")){if(phones.size()>=32)throw new ParseFailure(Code.TOO_MANY_RECORDS,line);phones.add(new Record(Collections.singletonList(unescape(payload)),line,"",Collections.emptySet()));}
        }
    }
    private static void vcard(CharInput input,Accumulator out)throws IOException {
        Card card=new Card(out);StringBuilder pending=null;int propertyLine=1;long properties=0;
        for(;;){int line=input.line;String value=input.physicalLine();if(value==null)break;
            if((value.startsWith(" ")||value.startsWith("\t"))&&pending!=null){pending.append(value,1,value.length());if(pending.length()>MAX_CELL_CHARS)throw new ParseFailure(Code.FILE_TOO_LARGE,propertyLine);}
            else if(!value.trim().isEmpty()){
                if(pending!=null){card.property(pending.toString(),propertyLine);if(++properties>MAX_RECORDS*32L+1)throw new ParseFailure(Code.TOO_MANY_RECORDS,line);}
                pending=new StringBuilder(value);propertyLine=line;
            }
        }
        if(pending!=null)card.property(pending.toString(),propertyLine);
        if(card.active)throw new ParseFailure(Code.MALFORMED_VCARD,card.cardLine);
    }
}
