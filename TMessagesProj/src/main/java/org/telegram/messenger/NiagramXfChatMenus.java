package org.telegram.messenger;
import android.view.Menu;
import android.view.MenuItem;
import java.util.*;
import org.telegram.ui.ChatActivity;

/** Only removes explicitly hidden already-eligible actions. It never grants or adds a native action. */
public final class NiagramXfChatMenus {
    private NiagramXfChatMenus(){}
    public static String messageKey(int action){switch(action){case ChatActivity.OPTION_COPY_LINK:return "CopyLink";case ChatActivity.OPTION_ADD_TO_STICKERS_OR_MASKS:return "AddToStickers";case ChatActivity.OPTION_ADD_STICKER_TO_FAVORITES:case ChatActivity.OPTION_DELETE_STICKER_FROM_FAVORITES:return "AddToFavorites";case ChatActivity.OPTION_NIAGRAM_SAVE_CLOUD:return "showAddToSavedMessages";case ChatActivity.OPTION_NIAGRAM_BOOKMARK:return "ShowAddToBookmark";case ChatActivity.OPTION_NIAGRAM_REPOST:return "showRepeat";case ChatActivity.OPTION_TRANSLATE:case ChatActivity.OPTION_NIAGRAM_TRANSLATE_TEXT:return "showTranslate";case ChatActivity.OPTION_SHARE:return "showShareMessages";case ChatActivity.OPTION_REPORT_CHAT:return "showReport";case ChatActivity.OPTION_NIAGRAM_SET_ADMIN:return "showAdminActions";case ChatActivity.OPTION_NIAGRAM_RESTRICT_MEMBER:return "showChangePermissions";default:return null;}}
    public static <T> void filter(List<Integer> actions,List<T> titles,List<Integer> icons,Set<String> disabled){if(actions.size()!=titles.size()||actions.size()!=icons.size())throw new IllegalArgumentException("Menu arrays differ");for(int i=actions.size()-1;i>=0;i--){String key=messageKey(actions.get(i));if(key!=null&&disabled.contains(key)){actions.remove(i);titles.remove(i);icons.remove(i);}}}
    public static void message(ArrayList<Integer> icons,ArrayList<CharSequence> titles,ArrayList<Integer> actions){Set<String> disabled=new HashSet<>();for(int action:actions){String key=messageKey(action);if(key!=null&&!NiagramXfChatBehavior.bool(key,true))disabled.add(key);}filter(actions,titles,icons,disabled);}
    public static String textKey(int id){if(id==R.id.menu_bold)return "TextBold";if(id==R.id.menu_italic)return "TextItalic";if(id==R.id.menu_mono)return "TextMonospace";if(id==R.id.menu_strike)return "TextStrikethrough";if(id==R.id.menu_underline)return "TextUnderline";if(id==R.id.menu_quote)return "TextQuote";if(id==R.id.menu_spoiler)return "TextSpoiler";if(id==R.id.menu_link)return "TextLink";if(id==R.id.menu_regular)return "TextRegular";return null;}
    public static boolean textEnabled(int id){String key=textKey(id);return key==null||NiagramXfChatBehavior.bool(key,true);}
    public static void text(Menu menu){for(int i=0;i<menu.size();i++){MenuItem item=menu.getItem(i);if(!textEnabled(item.getItemId()))item.setVisible(false);if(item.hasSubMenu()){text(item.getSubMenu());if(!item.getSubMenu().hasVisibleItems())item.setVisible(false);}}}
}
