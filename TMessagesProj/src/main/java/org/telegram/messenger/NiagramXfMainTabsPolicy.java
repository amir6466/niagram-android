package org.telegram.messenger;
import java.util.*;
/** Semantic names map separately to canonical view IDs and pager positions. Chats stays first for drawer/native routing. */
public final class NiagramXfMainTabsPolicy {
 private NiagramXfMainTabsPolicy(){}
 public static final String[] KEYS={"CHATS","CONTACTS","SETTINGS","CALLS","PROFILE"};
 public static int id(String key){for(int i=0;i<KEYS.length;i++)if(KEYS[i].equals(key))return i;return -1;}
 public static final class State {public final ArrayList<Integer> order=new ArrayList<>();public final boolean[] enabled=new boolean[5];public int position(int canonical){if(canonical<0||canonical>=5||!enabled[canonical])return -1;int p=0;for(int id:order){if(enabled[id]){if(id==canonical)return p;p++;}}return -1;}public int count(){int n=0;for(boolean v:enabled)if(v)n++;return n;}public int at(int position){int p=0;for(int id:order)if(enabled[id]){if(p++==position)return id;}return -1;}}
 public static String nativeOrder(boolean calls){return calls?"CHATS,CONTACTS,!SETTINGS,CALLS,PROFILE":"CHATS,CONTACTS,SETTINGS,!CALLS,PROFILE";}
 public static State parse(String raw,boolean calls){
  State s=new State();boolean[] seen=new boolean[5];String value=raw==null||raw.length()>1024||raw.trim().isEmpty()?nativeOrder(calls):raw;
  for(String part:value.split(",")){part=part.trim();boolean active=!part.startsWith("!");int id=id(active?part:part.substring(1));if(id>=0&&!seen[id]){seen[id]=true;s.order.add(id);s.enabled[id]=active;}}
  for(int id=0;id<5;id++)if(!seen[id]){s.order.add(id);s.enabled[id]=id!=3;}
  s.order.remove(Integer.valueOf(0));s.order.add(0,0);s.enabled[0]=true;return s;
 }
 public static String encode(State state){StringBuilder value=new StringBuilder();for(int id:state.order){if(value.length()>0)value.append(',');if(!state.enabled[id])value.append('!');value.append(KEYS[id]);}return value.toString();}
}
