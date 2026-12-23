package org.telegram.messenger;
import org.telegram.ui.ChatActivity;

/** Upstream action numbers retained. Absent/unknown preferences use the native reaction path. */
public final class NiagramXfDoubleTap {
    public static final int ROUTE_NONE = 0;
    public static final int ROUTE_REACT = 1;
    public static final int ROUTE_MENU = 2;
    public static final int ROUTE_TRANSLATE = 3;
    public static final int ROUTE_REPLY = 4;
    public static final int ROUTE_SAVE = 5;
    public static final int ROUTE_REPOST = 6;
    public static final int ROUTE_REPEAT_COPY = 7;
    public static final int ROUTE_EDIT = 8;
    public static final int ROUTE_AI_TRANSLATE = 9;
    public static final int ROUTE_DELETE = 10;
    public static final int ROUTE_READ = 11;
    public static final int ROUTE_EDIT_TODO = 12;

    private NiagramXfDoubleTap(){}
    public static int supported(int action){switch(action){case 0:case 1:case 2:case 3:case 4:case 5:case 6:case 7:case 8:case 9:case 10:case 11:return action;default:return -1;}}
    public static int choice(MessageObject message){if(message==null)return -1;return supported(NiagramXfConfig.globalInt(message.isOutOwner()?"DoubleTapActionOut":"DoubleTapAction",-1));}

    public static int resolveRoute(
            int action, boolean hasOrdinaryMessage, boolean canReactQuick, boolean canOpenMenu,
            boolean canTranslate, boolean canTranslateAi, boolean canReply, boolean canSave,
            boolean canRepost, boolean canRepeatCopy, boolean canEdit, boolean isTodo,
            boolean canDelete, boolean canReadReceipt) {
        return NiagramRustBridge.resolveDoubleTapRoute(
                action, hasOrdinaryMessage, canReactQuick, canOpenMenu,
                canTranslate, canTranslateAi, canReply, canSave,
                canRepost, canRepeatCopy, canEdit, isTodo,
                canDelete, canReadReceipt);
    }

    public static int option(int action){return option(action, false);}
    public static int option(int action, boolean isTodo){
        switch(action){
            case 3: return ChatActivity.OPTION_NIAGRAM_TRANSLATE_TEXT;
            case 4: return ChatActivity.OPTION_REPLY;
            case 5: return ChatActivity.OPTION_NIAGRAM_SAVE_CLOUD;
            case 6: return ChatActivity.OPTION_NIAGRAM_REPOST;
            case 8: return isTodo ? ChatActivity.OPTION_EDIT_TODO : ChatActivity.OPTION_EDIT;
            case 10: return ChatActivity.OPTION_DELETE;
            default: return -1;
        }
    }
}
