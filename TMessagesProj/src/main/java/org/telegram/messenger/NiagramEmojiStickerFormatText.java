package org.telegram.messenger;
/** Native resource names stay reachable through the packaged ID map and keep declarations. */
public final class NiagramEmojiStickerFormatText {
    private NiagramEmojiStickerFormatText() {}
    public static String get(String name){int id=ApplicationLoader.applicationContext.getResources().getIdentifier(name,"string",ApplicationLoader.applicationContext.getPackageName());if(id==0)throw new android.content.res.Resources.NotFoundException(name);return LocaleController.getString(name,id);}
}
