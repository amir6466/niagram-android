package org.telegram.messenger;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.json.*;

/** BGram's two explicit translation providers. No request runs until the caller starts it. */
public final class NiagramTranslationClient implements AutoCloseable {
    private volatile boolean closed;
    private volatile HttpURLConnection connection;
    public interface Result { void finished(String text); }
    public static ArrayList<String> chunks(String text,int limit) {
        if(text==null||limit<2)throw new IllegalArgumentException();
        ArrayList<String> out=new ArrayList<>();
        for(int start=0;start<text.length();) {
            int end=Math.min(text.length(),start+limit);
            if(end<text.length()&&Character.isHighSurrogate(text.charAt(end-1))&&Character.isLowSurrogate(text.charAt(end)))end--;
            out.add(text.substring(start,end));start=end;
        }
        return out;
    }
    public static String language(String code,boolean auto) {
        if(auto&&"auto".equals(code))return code;
        if(code==null||!code.matches("[a-zA-Z]{2,3}(-[a-zA-Z]{2,4})?"))return "en";
        return code;
    }
    public static String requestUrl(int provider,String from,String to,String text,String key) throws IOException {
        from=language(from,true);to=language(to,false);
        if(provider==0)return "https://translate.googleapis.com/translate_a/single?client=gtx&sl="+enc(from)+"&tl="+enc(to)+"&dt=t&ie=UTF-8&oe=UTF-8&q="+enc(text);
        if(provider!=1||key==null||key.trim().isEmpty())throw new IOException("Missing provider configuration");
        from=from.startsWith("zh-")?"zh":from.equals("iw")?"he":from;
        to=to.startsWith("zh-")?"zh":to.equals("iw")?"he":to;
        return "https://translate.yandex.net/api/v1.5/tr.json/translate?srv=android&key="+enc(key)+"&text="+enc(text)+"&lang="+enc(from.equals("auto")?to:from+"-"+to);
    }
    private static String enc(String value) throws UnsupportedEncodingException {return URLEncoder.encode(value,"UTF-8");}
    public static String parse(int provider,String json) throws JSONException {
        StringBuilder result=new StringBuilder();
        if(provider==0){JSONArray segments=new JSONArray(json).getJSONArray(0);for(int i=0;i<segments.length();i++){
            Object line=segments.getJSONArray(i).opt(0);if(line instanceof String)result.append((String)line);
        }}else if(provider==1){JSONObject root=new JSONObject(json);if(root.optInt("code",200)!=200)throw new JSONException("Provider failure");JSONArray lines=root.getJSONArray("text");for(int i=0;i<lines.length();i++)result.append(lines.getString(i));}
        else throw new JSONException("Unknown provider");
        if(result.length()==0)throw new JSONException("Empty translation");return result.toString();
    }
    public void start(int provider,String from,String to,String text,String key,BooleanSupplier transportOwner,BooleanSupplier uiOwner,Result callback) {
        if(closed||text==null||text.isEmpty()||text.length()>32768||!uiOwner.getAsBoolean())return;
        new Thread(()->{
            String translated=null;
            try {
                StringBuilder result=new StringBuilder();
                for(String part:chunks(text,provider==1?1000:2000)){
                    if(closed||!transportOwner.getAsBoolean())return;
                    HttpURLConnection active=(HttpURLConnection)new URL(requestUrl(provider,from,to,part,key)).openConnection();
                    connection=active;active.setConnectTimeout(15000);active.setReadTimeout(20000);active.setInstanceFollowRedirects(false);
                    active.setRequestProperty("User-Agent","Mozilla/5.0");active.setRequestMethod("GET");
                    if(closed||!transportOwner.getAsBoolean())return;
                    try {
                        if(active.getResponseCode()!=200)throw new IOException("Provider unavailable");
                        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                        try(InputStream input=active.getInputStream()){
                            byte[] buffer=new byte[4096];int count;while((count=input.read(buffer))!=-1){
                                if(closed||!transportOwner.getAsBoolean()||bytes.size()+count>1048576)throw new IOException("Translation cancelled or too large");
                                bytes.write(buffer,0,count);
                            }
                        }
                        result.append(parse(provider,bytes.toString("UTF-8")));
                        if(result.length()>262144)throw new IOException("Translation too large");
                    } finally {active.disconnect();if(connection==active)connection=null;}
                }
                translated=result.toString();
            } catch(Exception ignored) { /* Never log message text, provider URL or API key. */ }
            finally {HttpURLConnection active=connection;connection=null;if(active!=null)active.disconnect();}
            final String answer=translated;
            AndroidUtilities.runOnUIThread(()->{if(!closed&&uiOwner.getAsBoolean())callback.finished(answer);});
        },"NiagramTranslation").start();
    }
    @Override public void close(){closed=true;HttpURLConnection active=connection;connection=null;if(active!=null)active.disconnect();}
}
