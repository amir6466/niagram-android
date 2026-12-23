package org.telegram.messenger;
import java.net.*;import java.io.UnsupportedEncodingException;import java.nio.charset.StandardCharsets;import java.security.MessageDigest;
/** Pure endpoint/registration policy; contains no Android or network work. */
public final class NiagramXfUnifiedPushPolicy {
 private NiagramXfUnifiedPushPolicy(){}
 public static final String DEFAULT_GATEWAY="https://p2p.belloworld.it/";
 public static boolean accepts(int configured,int pushType){return configured==0?false:configured==2?pushType==4:configured==3?pushType==2:pushType!=4;}
 public static URL https(String value)throws MalformedURLException {URL url=new URL(value);if(!"https".equalsIgnoreCase(url.getProtocol())||url.getHost().isEmpty()||url.getUserInfo()!=null||url.getRef()!=null||url.getPort()==0||url.getPort()>65535)throw new MalformedURLException("HTTPS URL without credentials or fragment required");return url;}
 public static String gateway(String value)throws MalformedURLException {String text=value.trim();if(text.isEmpty())text=DEFAULT_GATEWAY;URL url=https(text);if(url.getQuery()!=null)throw new MalformedURLException("Gateway must not contain a query");return text.endsWith("/")?text:text+"/";}
 public static String instance(String distributor,String gateway)throws Exception {if(distributor==null||distributor.isEmpty())throw new MalformedURLException("Distributor required");byte[] digest=MessageDigest.getInstance("SHA-256").digest((distributor+":"+gateway(gateway)).getBytes(StandardCharsets.UTF_8));StringBuilder result=new StringBuilder("niagram-");for(int i=0;i<16;i++)result.append(String.format(java.util.Locale.US,"%02x",digest[i]&255));return result.toString();}
 public static String token(String endpoint,String distributor,String gateway)throws MalformedURLException {https(endpoint);if(endpoint.length()>8192)throw new MalformedURLException("Endpoint too long");if("io.heckel.ntfy".equals(distributor))return endpoint;try{return gateway(gateway)+URLEncoder.encode(endpoint,"UTF-8");}catch(UnsupportedEncodingException impossible){throw new AssertionError(impossible);}}
}
