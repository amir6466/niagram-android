package org.telegram.messenger;
import java.util.*;

/** Bounded preference normalization and UTF-16 selection checks, independent of Android. */
public final class NiagramXfTextStylePolicy {
    private NiagramXfTextStylePolicy(){}
    public static final String[] NATIVE_ORDER={"quote","spoiler","bold","italic","mono","strike","underline","link","date","regular","translate","code","mention"};
    public static List<String> order(String csv){
        LinkedHashSet<String> result=new LinkedHashSet<>();Set<String> allowed=new HashSet<>(Arrays.asList(NATIVE_ORDER));
        if(csv!=null&&csv.length()<=4096)for(String token:csv.split(",",64)){String key=token.trim();if(allowed.contains(key))result.add(key);}
        result.addAll(Arrays.asList(NATIVE_ORDER));return new ArrayList<>(result);
    }
    public static String encode(List<String> order){return String.join(",",order(String.join(",",order)));}
    public static boolean range(String text,int start,int end){return text!=null&&start>=0&&end>start&&end<=text.length()&&end-start<=32768&&!split(text,start)&&!split(text,end);}
    private static boolean split(String text,int at){return at>0&&at<text.length()&&Character.isHighSurrogate(text.charAt(at-1))&&Character.isLowSurrogate(text.charAt(at));}
    public static boolean current(String before,String now,long version,long currentVersion,int start,int end){return version==currentVersion&&Objects.equals(before,now)&&range(now,start,end);}
    public static boolean language(String language){return language!=null&&language.length()<=32&&language.matches("[A-Za-z0-9_+.#-]*");}
}
