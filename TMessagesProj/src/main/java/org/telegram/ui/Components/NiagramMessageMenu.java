package org.telegram.ui.Components;

import android.util.Base64;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.R;
import org.telegram.tgnet.SerializedData;
import org.telegram.ui.ChatActivity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Collections;

/** Original BGram's optional ordered whitelist, applied only to already eligible native actions. */
public final class NiagramMessageMenu {
    public static final String PREF="BIFTOR_MSG_CONTEXT_MENU_CONFIG";
    public static final class Entry {
        public final String key;public final int title,icon;
        Entry(String key,int title,int icon){this.key=key;this.title=title;this.icon=icon;}
        public String label(){return "viewReplies".equals(key)?LocaleController.formatPluralString("ViewReplies",3):LocaleController.getString(title);}
    }
    public static final Entry[] ENTRIES={
        new Entry("copy",R.string.Copy,R.drawable.msg_copy),
        new Entry("cancelSending",R.string.CancelSending,R.drawable.msg_delete),
        new Entry("retry",R.string.Retry,R.drawable.msg_retry),
        new Entry("delete",R.string.Delete,R.drawable.msg_delete),
        new Entry("reply",R.string.Reply,R.drawable.msg_reply),
        new Entry("viewReplies",R.string.ViewThread,R.drawable.msg_viewreplies),
        new Entry("unpinMessage",R.string.UnpinMessage,R.drawable.msg_unpin),
        new Entry("pinMessage",R.string.PinMessage,R.drawable.msg_pin),
        new Entry("edit",R.string.Edit,R.drawable.msg_edit),
        new Entry("copyLink",R.string.CopyLink,R.drawable.msg_link),
        new Entry("setAsAdmin",R.string.SetAsAdmin,R.drawable.niagram_msg_admin_add),
        new Entry("changePermissions",R.string.ChangePermissions,R.drawable.niagram_msg_permissions),
        new Entry("kickFromGroup",R.string.KickFromGroup,R.drawable.niagram_msg_user_remove),
        new Entry("showUserMessages",R.string.ShowUserMessages,R.drawable.go_to_message),
        new Entry("showUserMedia",R.string.ShowUserMedia,R.drawable.go_to_message),
        new Entry("messageScheduleSend",R.string.MessageScheduleSend,R.drawable.msg_send),
        new Entry("callBack",R.string.CallBack,R.drawable.msg_callback),
        new Entry("callMessageReportProblem",R.string.CallMessageReportProblem,R.drawable.msg_fave),
        new Entry("viewThread",R.string.ViewThread,R.drawable.msg_viewreplies),
        new Entry("unvote",R.string.Unvote,R.drawable.msg_unvote),
        new Entry("stopQuiz",R.string.StopQuiz,R.drawable.msg_pollstop),
        new Entry("stopPoll",R.string.StopPoll,R.drawable.msg_pollstop),
        new Entry("saveToMusic",R.string.SaveToMusic,R.drawable.msg_download),
        new Entry("saveToChatFolder",R.string.BiftorSaveToChatFolder,R.drawable.msg_chatfolder),
        new Entry("saveToDownloads",R.string.SaveToDownloads,R.drawable.msg_download),
        new Entry("saveToGIFs",R.string.SaveToGIFs,R.drawable.msg_gif),
        new Entry("saveToGallery",R.string.SaveToGallery,R.drawable.msg_gallery),
        new Entry("shareFile",R.string.ShareFile,R.drawable.msg_shareout),
        new Entry("applyFontFile",R.string.BiftorApplyFontFile,R.drawable.tab_text),
        new Entry("applyBackUpFile",R.string.BiftorApplyBackUpFile,R.drawable.msg_language),
        new Entry("applyLocalizationFile",R.string.ApplyLocalizationFile,R.drawable.msg_language),
        new Entry("applyThemeFile",R.string.ApplyThemeFile,R.drawable.msg_theme),
        new Entry("addToMasks",R.string.AddToMasks,R.drawable.msg_sticker),
        new Entry("addToStickers",R.string.AddToStickers,R.drawable.msg_sticker),
        new Entry("addToFavorites",R.string.AddToFavorites,R.drawable.msg_fave),
        new Entry("deleteFromFavorites",R.string.DeleteFromFavorites,R.drawable.msg_unfave),
        new Entry("addContactTitle",R.string.AddContactTitle,R.drawable.msg_addcontact),
        new Entry("call",R.string.Call,R.drawable.msg_callback),
        new Entry("mentionMsg",R.string.BiftorMentionMsg,R.drawable.go_to_message),
        new Entry("selectMessText",R.string.BiftorSelectMessText,R.drawable.msg_seltext),
        new Entry("translate",R.string.BiftorTranslate,R.drawable.biftor_translate),
        new Entry("tgTranslate",R.string.TranslateMessage,R.drawable.msg_translate),
        new Entry("saveToCloud",R.string.SaveToCloud,R.drawable.biftor_save_to_cloud_big),
        new Entry("forward",R.string.Forward,R.drawable.msg_forward),
        new Entry("proForward",R.string.BiftorProForward,R.drawable.msg_editandrepost),
        new Entry("resetMarkedMsg",R.string.BiftorRemoveMarkedMsg,R.drawable.menu_msg_mark),
        new Entry("setMarkOnMsg",R.string.BiftorSetMarkOnMsg,R.drawable.menu_msg_mark),
        new Entry("messageScheduleEditTime",R.string.MessageScheduleEditTime,R.drawable.msg_calendar2),
        new Entry("blockContact",R.string.BlockContact,R.drawable.msg_block2),
        new Entry("reportChat",R.string.ReportChat,R.drawable.msg_report)
    };
    public static ArrayList<String> decode(String encoded){
        ArrayList<String> result=new ArrayList<>();if(encoded==null||encoded.isEmpty())return result;
        if(encoded.length()>65536)return null;SerializedData data=null;
        try{
            byte[] raw=Base64.decode(encoded,Base64.DEFAULT);if(raw.length>49152)return null;
            data=new SerializedData(raw);int count=data.readInt32(true);if(count<0||count>128)return null;
            HashSet<String> seen=new HashSet<>();
            for(int i=0;i<count;i++){String key=data.readString(true);if(key.isEmpty()||key.length()>128||!seen.add(key))return null;result.add(key);}
            return data.remaining()==0?result:null;
        }catch(Exception e){return null;}finally{if(data!=null)data.cleanup();}
    }
    public static String encode(ArrayList<String> order){
        if(order==null||order.size()>128)throw new IllegalArgumentException("Menu order");
        SerializedData data=new SerializedData();try{
            data.writeInt32(order.size());HashSet<String> seen=new HashSet<>();
            for(String key:order){if(key==null||key.isEmpty()||key.length()>128||!seen.add(key))throw new IllegalArgumentException("Menu key");data.writeString(key);}
            return Base64.encodeToString(data.toByteArray(),Base64.NO_WRAP);
        }finally{data.cleanup();}
    }
    private static final String[] OLD_FACTORY_KEYS={"copy","cancelSending","retry","delete","reply","viewReplies","unpinMessage","pinMessage","edit","copyLink","messageScheduleSend","callBack","callMessageReportProblem","viewThread","unvote","stopQuiz","stopPoll","saveToMusic","saveToDownloads","saveToGIFs","saveToGallery","shareFile","applyLocalizationFile","applyThemeFile","addToMasks","addToStickers","addToFavorites","deleteFromFavorites","addContactTitle","call","tgTranslate","forward","proForward","translate","saveToChatFolder","setAsAdmin","changePermissions","kickFromGroup","blockContact","selectMessText","mentionMsg","applyFontFile","applyBackUpFile","saveToCloud","showUserMessages","showUserMedia","resetMarkedMsg","setMarkOnMsg","messageScheduleEditTime","reportChat"};
    // Settings catalog order and the message popup are separate. The latter
    // follows the user's Saved/group reference: Reply first, Delete last.
    private static final String[] DEFAULT_POPUP_KEYS={"reply","copy","copyLink","saveToMusic","saveToDownloads","saveToChatFolder","saveToGIFs","saveToGallery","shareFile","mentionMsg","selectMessText","saveToCloud","forward","proForward","pinMessage","unpinMessage","translate","tgTranslate","resetMarkedMsg","setMarkOnMsg","viewReplies","viewThread","showUserMessages","showUserMedia","setAsAdmin","changePermissions","kickFromGroup","addContactTitle","call","callBack","callMessageReportProblem","unvote","stopQuiz","stopPoll","applyFontFile","applyBackUpFile","applyLocalizationFile","applyThemeFile","addToMasks","addToStickers","addToFavorites","deleteFromFavorites","messageScheduleSend","messageScheduleEditTime","retry","cancelSending","edit","blockContact","reportChat","delete"};
    public static ArrayList<String> factoryOrder(){
        return new ArrayList<>(java.util.Arrays.asList(DEFAULT_POPUP_KEYS));
    }
    private static boolean usesDefaultPopup(String encoded,ArrayList<String> stored){
        return encoded==null||encoded.isEmpty()||stored!=null&&stored.equals(java.util.Arrays.asList(OLD_FACTORY_KEYS));
    }
    /** Read-only migration: only absence or the exact old50-item factory list.
     * Customized subsets, ordering and unknown future keys remain untouched. */
    public static ArrayList<String> effectiveOrder(String encoded){
        ArrayList<String> result=decode(encoded);
        return usesDefaultPopup(encoded,result)?factoryOrder():result;
    }
    private static boolean label(CharSequence value,int resource){return value!=null&&LocaleController.getString(resource).contentEquals(value);}
    public static String key(int id,CharSequence title){
        switch(id){
            case ChatActivity.OPTION_COPY:return "copy";case ChatActivity.OPTION_CANCEL_SENDING:return "cancelSending";
            case ChatActivity.OPTION_RETRY:return "retry";case ChatActivity.OPTION_DELETE:return "delete";
            case ChatActivity.OPTION_REPLY:return "reply";case ChatActivity.OPTION_UNPIN:return "unpinMessage";
            case ChatActivity.OPTION_PIN:return "pinMessage";case ChatActivity.OPTION_EDIT:return "edit";
            case ChatActivity.OPTION_COPY_LINK:return "copyLink";case ChatActivity.OPTION_SEND_NOW:return "messageScheduleSend";
            case ChatActivity.OPTION_CALL_AGAIN:return "callBack";case ChatActivity.OPTION_RATE_CALL:return "callMessageReportProblem";
            case ChatActivity.OPTION_VIEW_REPLIES_OR_THREAD:return label(title,R.string.ViewThread)?"viewThread":"viewReplies";
            case ChatActivity.OPTION_UNVOTE:return "unvote";
            case ChatActivity.OPTION_STOP_POLL_OR_QUIZ:return label(title,R.string.StopQuiz)?"stopQuiz":"stopPoll";
            case ChatActivity.OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC:return label(title,R.string.SaveToMusic)?"saveToMusic":"saveToDownloads";
            case ChatActivity.OPTION_ADD_TO_GIFS:return "saveToGIFs";
            case ChatActivity.OPTION_SAVE_TO_GALLERY:case ChatActivity.OPTION_SAVE_TO_GALLERY2:return "saveToGallery";
            case ChatActivity.OPTION_SHARE:return "shareFile";
            case ChatActivity.OPTION_APPLY_LOCALIZATION_OR_THEME:return label(title,R.string.ApplyThemeFile)?"applyThemeFile":"applyLocalizationFile";
            case ChatActivity.OPTION_ADD_TO_STICKERS_OR_MASKS:return label(title,R.string.AddToMasks)?"addToMasks":"addToStickers";
            case ChatActivity.OPTION_ADD_STICKER_TO_FAVORITES:return "addToFavorites";
            case ChatActivity.OPTION_DELETE_STICKER_FROM_FAVORITES:return "deleteFromFavorites";
            case ChatActivity.OPTION_ADD_CONTACT:return "addContactTitle";case ChatActivity.OPTION_CALL:return "call";
            case ChatActivity.OPTION_NIAGRAM_REPOST:return "proForward";
            case ChatActivity.OPTION_NIAGRAM_TRANSLATE_TEXT:return "translate";
            case ChatActivity.OPTION_NIAGRAM_SAVE_CHAT_FOLDER:return "saveToChatFolder";
            case ChatActivity.OPTION_NIAGRAM_SET_ADMIN:return "setAsAdmin";
            case ChatActivity.OPTION_NIAGRAM_RESTRICT_MEMBER:return "changePermissions";
            case ChatActivity.OPTION_NIAGRAM_KICK_MEMBER:return "kickFromGroup";
            case ChatActivity.OPTION_NIAGRAM_SELECT_TEXT:return "selectMessText";
            case ChatActivity.OPTION_NIAGRAM_MENTION_MESSAGE:return "mentionMsg";
            case ChatActivity.OPTION_NIAGRAM_APPLY_FONT:return "applyFontFile";
            case ChatActivity.OPTION_NIAGRAM_APPLY_BACKUP:return "applyBackUpFile";
            case ChatActivity.OPTION_NIAGRAM_SAVE_CLOUD:return "saveToCloud";
            case ChatActivity.OPTION_NIAGRAM_USER_MESSAGES:return "showUserMessages";
            case ChatActivity.OPTION_NIAGRAM_USER_MEDIA:return "showUserMedia";
            case ChatActivity.OPTION_TRANSLATE:return "tgTranslate";case ChatActivity.OPTION_FORWARD:return "forward";
            case ChatActivity.OPTION_NIAGRAM_BOOKMARK:return label(title,R.string.BiftorRemoveMarkedMsg)?"resetMarkedMsg":"setMarkOnMsg";
            case ChatActivity.OPTION_EDIT_SCHEDULE_TIME:return "messageScheduleEditTime";case ChatActivity.OPTION_REPORT_CHAT:return label(title,R.string.BlockContact)?"blockContact":"reportChat";
            default:return null; // New native actions are never removed by an older whitelist.
        }
    }
    public static void apply(int account,ArrayList<Integer> icons,ArrayList<CharSequence> titles,ArrayList<Integer> actions){
        org.telegram.messenger.NiagramXfChatMenus.message(icons,titles,actions);
        apply(NiagramConfig.account(account).getString(PREF,""),icons,titles,actions);
    }
    public static void apply(String encoded,ArrayList<Integer> icons,ArrayList<CharSequence> titles,ArrayList<Integer> actions){
        ArrayList<String> stored=decode(encoded);final boolean defaultPopup=usesDefaultPopup(encoded,stored);
        final ArrayList<String> order=defaultPopup?factoryOrder():stored;
        if(order==null||order.isEmpty()||icons.size()!=titles.size()||actions.size()!=titles.size())return;
        ArrayList<Integer> take=new ArrayList<>();ArrayList<Integer> modern=new ArrayList<>();
        for(int i=0;i<actions.size();i++){String key=key(actions.get(i),titles.get(i));if(key==null)modern.add(i);else if(order.contains(key))take.add(i);}
        Collections.sort(take,(a,b)->Integer.compare(order.indexOf(key(actions.get(a),titles.get(a))),order.indexOf(key(actions.get(b),titles.get(b)))));
        take.addAll(modern);
        if(defaultPopup){
            ArrayList<Integer> terminalDelete=new ArrayList<>();
            for(java.util.Iterator<Integer> iterator=take.iterator();iterator.hasNext();){
                Integer index=iterator.next();if(actions.get(index)==ChatActivity.OPTION_DELETE){terminalDelete.add(index);iterator.remove();}
            }
            take.addAll(terminalDelete);
        }
        ArrayList<Integer> newIcons=new ArrayList<>(),newActions=new ArrayList<>();ArrayList<CharSequence> newTitles=new ArrayList<>();
        for(Integer i:take){newIcons.add(icons.get(i));newActions.add(actions.get(i));newTitles.add(titles.get(i));}
        icons.clear();icons.addAll(newIcons);actions.clear();actions.addAll(newActions);titles.clear();titles.addAll(newTitles);
    }
}
