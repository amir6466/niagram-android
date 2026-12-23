package org.telegram.messenger;

import java.io.*;
import java.net.*;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.xbill.DNS.ARecord;
import org.xbill.DNS.AAAARecord;
import org.xbill.DNS.CNAMERecord;
import org.xbill.DNS.DClass;
import org.xbill.DNS.Flags;
import org.xbill.DNS.Message;
import org.xbill.DNS.Name;
import org.xbill.DNS.Rcode;
import org.xbill.DNS.Record;
import org.xbill.DNS.Section;
import org.xbill.DNS.TXTRecord;
import org.xbill.DNS.Type;

/** Opt-in DoH for Telegram hostname and emergency TXT lookups. No network work on UI thread. */
public final class NiagramXfDns {
    private NiagramXfDns() {}
    public static int mode() { int value=NiagramXfConfig.globalInt("DnsType",0); return value>=0&&value<=3?value:0; }
    public static boolean doh() { return mode()==1||mode()==3; }
    public static URL endpoint(String value) throws MalformedURLException {
        URL url=new URL(value.trim());
        if (!"https".equalsIgnoreCase(url.getProtocol())||url.getHost().isEmpty()||url.getUserInfo()!=null||url.getRef()!=null||url.getPort()>65535||url.getPort()==0)
            throw new MalformedURLException("HTTPS URL without credentials or fragment required");
        return url;
    }
    public static List<URL> endpoints(int mode,String custom) throws MalformedURLException {
        ArrayList<URL> result=new ArrayList<>();
        String values=mode==3?custom:"https://1.1.1.1/dns-query,https://8.8.8.8/dns-query";
        String[] parts=values.split(",",-1);
        if(parts.length<1||parts.length>4)throw new MalformedURLException("Use one to four HTTPS endpoints");
        for(String part:parts)result.add(endpoint(part));
        return result;
    }
    private static List<URL> endpoints() throws MalformedURLException {
        return endpoints(mode(),NiagramXfConfig.globalString("CustomDoH",""));
    }
    public static ArrayList<String> lookup(String domain) {
        LinkedHashSet<String> result=new LinkedHashSet<>();
        if(doh())try {
            long deadline=System.nanoTime()+8_000_000_000L;
            for(int type:new int[]{Type.A,Type.AAAA}) {
                for(Record record:query(domain,type,deadline,new HashSet<>())) {
                    if(record instanceof ARecord)result.add(((ARecord)record).getAddress().getHostAddress());
                    else if(record instanceof AAAARecord)result.add(((AAAARecord)record).getAddress().getHostAddress());
                }
            }
        } catch(Exception error) { FileLog.e(error,false); }
        // Same system fallback as the donor. Custom DoH is not a DNS-leak prevention mode.
        if(result.isEmpty())try { for(InetAddress a:InetAddress.getAllByName(domain))result.add(a.getHostAddress()); }
        catch(Exception error){FileLog.e(error,false);}
        return new ArrayList<>(result);
    }
    public static ArrayList<String> txt(String domain) {
        ArrayList<String> result=new ArrayList<>();
        try { for(Record record:query(domain,Type.TXT,System.nanoTime()+5_000_000_000L,new HashSet<>()))
            if(record instanceof TXTRecord){StringBuilder value=new StringBuilder();for(Object part:((TXTRecord)record).getStrings())value.append((String)part);result.add(value.toString());}
        } catch(Exception error){FileLog.e(error,false);}
        return result;
    }
    private static List<Record> query(String domain,int type,long deadline,Set<Name> seen) throws Exception {
        Name name=Name.fromString(domain,Name.root);
        if(seen.size()>=8||!seen.add(name))throw new IOException("DNS alias cycle or depth exceeded");
        Message request=Message.newQuery(Record.newRecord(name,type,DClass.IN));
        for(URL url:endpoints()) {
            long remaining=(deadline-System.nanoTime())/1_000_000L;
            if(remaining<=0)break;
            HttpsURLConnection connection=null;
            try {
                connection=(HttpsURLConnection)url.openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout((int)Math.min(2000,remaining));
                connection.setReadTimeout((int)Math.min(2000,remaining));
                connection.setRequestMethod("POST");connection.setDoOutput(true);
                connection.setRequestProperty("Accept","application/dns-message");
                connection.setRequestProperty("Content-Type","application/dns-message");
                byte[] wire=request.toWire();connection.setFixedLengthStreamingMode(wire.length);
                try(OutputStream stream=connection.getOutputStream()){stream.write(wire);}
                if(connection.getResponseCode()!=200)continue;
                String contentType=connection.getContentType();
                if(contentType==null||!contentType.toLowerCase(Locale.US).startsWith("application/dns-message"))continue;
                byte[] response;
                try(InputStream stream=connection.getInputStream()){response=readBounded(stream,deadline);}
                Message reply=validatedReply(request,response);
                List<Record> answer=matchingRecords(reply,name,type);
                if(!answer.isEmpty()||reply.getRcode()==Rcode.NXDOMAIN)return answer;
                for(Record record:reply.getSection(Section.ANSWER)) {
                    if(record instanceof CNAMERecord&&record.getName().equals(name)&&record.getDClass()==DClass.IN)
                        return query(((CNAMERecord)record).getTarget().toString(),type,deadline,seen);
                }
            } catch(IOException error) { /* Another configured provider may answer within the shared deadline. */ }
            finally { if(connection!=null)connection.disconnect(); }
        }
        return Collections.emptyList();
    }
    public static byte[] readBounded(InputStream stream,long deadline) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[2048];int count;
        while((count=stream.read(buffer))!=-1) {
            if(out.size()+count>65535||System.nanoTime()>deadline)throw new IOException("DNS response limit");
            out.write(buffer,0,count);
        }
        return out.toByteArray();
    }
    public static Message validatedReply(Message request,byte[] wire) throws IOException {
        if(wire.length>65535)throw new IOException("Oversize DNS response");
        Message response=new Message(wire);
        if(response.getHeader().getID()!=request.getHeader().getID()||!response.getHeader().getFlag(Flags.QR)
                ||response.getHeader().getFlag(Flags.TC)||response.getHeader().getOpcode()!=request.getHeader().getOpcode()
                ||response.getHeader().getCount(Section.QUESTION)!=1||!request.getQuestion().equals(response.getQuestion())
                ||(response.getRcode()!=Rcode.NOERROR&&response.getRcode()!=Rcode.NXDOMAIN))throw new IOException("Mismatched DNS reply");
        return response;
    }
    public static List<Record> matchingRecords(Message reply,Name original,int type) {
        Set<Name> names=new HashSet<>(); names.add(original);
        List<Record> records=reply.getSection(Section.ANSWER);
        for(int pass=0;pass<8;pass++) {
            boolean changed=false;
            for(Record record:records)if(record instanceof CNAMERecord&&record.getDClass()==DClass.IN&&names.contains(record.getName()))
                changed|=names.add(((CNAMERecord)record).getTarget());
            if(!changed)break;
        }
        ArrayList<Record> result=new ArrayList<>();
        for(Record record:records)if(record.getDClass()==DClass.IN&&record.getType()==type&&names.contains(record.getName()))result.add(record);
        return result;
    }
}
