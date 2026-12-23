package org.telegram.messenger;
import java.util.*;
/** Local semantic schema; never interpret donor numeric IDs as accepted Niagram routes. */
public final class NiagramXfDrawerPolicy {
 private NiagramXfDrawerPolicy(){}
 public static final String DIVIDER="|",RECOVERY="niagram_settings";
 public static final String[] KEYS={"emoji_status","contacts_groups","calls","saved","marked","feed","settings",RECOVERY,"proxy","hints","direct_chats"};
 private static final int[] IDS={15,2,3,5,6,1012,8,9,11,12,99};
 public static String key(int id){for(int i=0;i<IDS.length;i++)if(IDS[i]==id)return KEYS[i];return null;}
 public static int id(String key){for(int i=0;i<KEYS.length;i++)if(KEYS[i].equals(key))return IDS[i];return -1;}
 public static ArrayList<String> defaults(){return new ArrayList<>(Arrays.asList("emoji_status",DIVIDER,"contacts_groups","calls",DIVIDER,"saved","marked","feed",DIVIDER,"settings",RECOVERY,DIVIDER,"proxy","hints",DIVIDER,"direct_chats"));}
 public static final class State {public final ArrayList<String> visible=new ArrayList<>(),hidden=new ArrayList<>();}
 public static State parse(String visible,String hidden){
  State s=new State();HashSet<String> seen=new HashSet<>();
  if(visible!=null&&visible.length()<=4096)for(String k:visible.split(",",-1)){if(s.visible.size()>=64)break;if(DIVIDER.equals(k))s.visible.add(k);else if(id(k)>=0&&seen.add(k))s.visible.add(k);}
  if(hidden!=null&&hidden.length()<=4096)for(String k:hidden.split(",",-1))if(id(k)>=0&&!RECOVERY.equals(k)&&seen.add(k))s.hidden.add(k);
  for(String k:KEYS)if(seen.add(k))s.visible.add(k);
  if(!s.visible.contains(RECOVERY)){s.hidden.remove(RECOVERY);s.visible.add(RECOVERY);}
  return s;
 }
 public static State defaultsState(){return parse(encode(defaults()),"");}
 public static String encode(List<String> keys){return String.join(",",keys);}
 public static ArrayList<String> project(List<String> available,State state){
  ArrayList<String> result=new ArrayList<>();HashSet<String> used=new HashSet<>();
  for(String key:state.visible){if(DIVIDER.equals(key)){if(!result.isEmpty()&&!DIVIDER.equals(result.get(result.size()-1)))result.add(DIVIDER);}else if(available.contains(key)&&used.add(key))result.add(key);}
  for(String key:available)if(id(key)<0&&used.add(key))result.add(key);
  while(!result.isEmpty()&&DIVIDER.equals(result.get(result.size()-1)))result.remove(result.size()-1);
  return result;
 }
}
