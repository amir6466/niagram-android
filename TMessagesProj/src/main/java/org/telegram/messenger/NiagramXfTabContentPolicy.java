package org.telegram.messenger;
/** Pure choice normalization; -1 preserves the accepted native BGram folder-icon settings. */
public final class NiagramXfTabContentPolicy {
 private NiagramXfTabContentPolicy(){}
 public static int mode(int raw){return raw>=-1&&raw<=2?raw:-1;}
 public static String icon(boolean all,int flags,int allFlags,int contacts,int nonContacts,int groups,int bots,int channels,int unread,int unmuted){
  if(all)return "tab_all";
  int included=flags&allFlags;
  if(included==allFlags){if((flags&unread)!=0)return "tab_unread";if((flags&unmuted)!=0)return "tab_unread_unmute";}
  if(included!=0&&(included&~(contacts|nonContacts))==0)return "tab_user";
  if(included==groups)return "tab_all_groups";
  if(included==bots)return "tab_bot";
  if(included==channels)return "tab_channel";
  return "tab_album";
 }
}
