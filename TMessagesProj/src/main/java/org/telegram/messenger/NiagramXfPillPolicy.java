package org.telegram.messenger;
import java.util.*;import java.math.*;
/** Pure local layout/coordinate/quote rules, independent of Android, server identities and provider transport. */
public final class NiagramXfPillPolicy {
 private NiagramXfPillPolicy(){}
 public static final String[] KEYS={"WEATHER","TON","BTC","USD","CACHE","PROXY","STATUS"};
 public static final String[] CURRENCIES={"USD","EUR","GBP","RUB","TRY","AED","CNY","JPY"};
 public static int id(String key){for(int i=0;i<KEYS.length;i++)if(KEYS[i].equals(key))return i;return -1;}
 public static String currency(String raw){for(String value:CURRENCIES)if(value.equals(raw))return value;return "USD";}
 public static final class State {public final ArrayList<String> order=new ArrayList<>();public final HashSet<String> enabled=new HashSet<>();public ArrayList<String> active(){ArrayList<String> result=new ArrayList<>();for(String key:order)if(enabled.contains(key))result.add(key);return result;}}
 public static State parse(String raw){State s=new State();if(raw!=null&&raw.length()<=2048)for(String token:raw.split(",")){token=token.trim();boolean on=!token.startsWith("!");String key=on?token:token.substring(1);if(id(key)>=0&&!s.order.contains(key)){s.order.add(key);if(on)s.enabled.add(key);}}for(String key:KEYS)if(!s.order.contains(key))s.order.add(key);return s;}
 public static String encode(State state){StringBuilder value=new StringBuilder();for(String key:state.order){if(value.length()>0)value.append(',');if(!state.enabled.contains(key))value.append('!');value.append(key);}return value.toString();}
 public static int cycle(int index,int delta,int count,boolean infinite){if(count<=0)return -1;int value=Math.max(0,Math.min(count-1,index))+Integer.signum(delta);return infinite?Math.floorMod(value,count):Math.max(0,Math.min(count-1,value));}
 public static double[] coordinates(String raw){if(raw==null||raw.length()>96)return null;StringBuilder normalized=new StringBuilder();for(int i=0;i<raw.length();i++){char c=raw.charAt(i);int digit=Character.digit(c,10);normalized.append(digit>=0?(char)('0'+digit):c=='\u066b'?'.':c=='\u060c'?',':c);}String[] values=normalized.toString().trim().split(",",-1);if(values.length!=2)return null;try{double lat=Double.parseDouble(values[0].trim()),lon=Double.parseDouble(values[1].trim());return Double.isFinite(lat)&&Double.isFinite(lon)&&lat>=-90&&lat<=90&&lon>=-180&&lon<=180?new double[]{lat,lon}:null;}catch(RuntimeException invalid){return null;}}
 public static BigDecimal quote(String sourcePerUsd,String targetPerUsd){try{if(sourcePerUsd==null||targetPerUsd==null||sourcePerUsd.length()>96||targetPerUsd.length()>96)return null;BigDecimal from=new BigDecimal(sourcePerUsd),to=new BigDecimal(targetPerUsd);if(from.signum()<=0||to.signum()<=0||from.precision()>40||to.precision()>40||Math.abs((long)from.scale())>40||Math.abs((long)to.scale())>40)return null;return to.divide(from,10,RoundingMode.HALF_UP).stripTrailingZeros();}catch(RuntimeException invalid){return null;}}
}
