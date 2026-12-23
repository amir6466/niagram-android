package org.telegram.messenger;

/** Explicit optional ordinary-message actions, separate from native option IDs and plugin ID allocation. */
public final class NiagramXfExtraMenu {
    private NiagramXfExtraMenu(){}
    public static final int FRAME=71201,PHOTO=71202,NOQUOTE=71203,HISTORY=71204,DETAILS=71205,REMINDER=71206,PRIVATE_REPLY=71207,AI_TRANSLATE=71208,STICKER_COPY=71209,CLEAR_FILE=71210,LOCAL_HIDE=71211,REPEAT_COPY=71212;
    public static String key(int action){switch(action){case FRAME:return "MessageMenuCopyFrame";case PHOTO:return "CopyPhoto";case NOQUOTE:return "NoQuoteForward";case HISTORY:return "showViewHistory";case DETAILS:return "showMessageDetails";case REMINDER:return "SetReminder";case PRIVATE_REPLY:return "ReplyInPrivate";case AI_TRANSLATE:return "TranslateMessageLLM";case STICKER_COPY:return "CopyPhotoAsSticker";case CLEAR_FILE:return "showDeleteDownloadedFile";case LOCAL_HIDE:return "showMessageHide";case REPEAT_COPY:return "RepeatAsCopy";default:return null;}}
    public static boolean enabled(int action){String key=key(action);return key!=null&&NiagramXfConfig.globalBool(key,false);}
}
