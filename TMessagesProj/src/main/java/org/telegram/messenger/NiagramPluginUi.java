package org.telegram.messenger;
import android.graphics.Typeface;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
public final class NiagramPluginUi {
 public static Typeface regular(){return AndroidUtilities.getTypeface("fonts/rlight.ttf");}
 public static void sticker(BackupImageView view,String setName,int index,String filter){final int account=UserConfig.selectedAccount;final long uid=UserConfig.getInstance(account).getClientUserId();final int login=UserConfig.getInstance(account).loginTime;TLRPC.TL_inputStickerSetShortName input=new TLRPC.TL_inputStickerSetShortName();input.short_name=setName;MediaDataController.getInstance(account).getStickerSet(input,0,false,set->{if(!NiagramPluginScope.matches(account)||UserConfig.getInstance(account).getClientUserId()!=uid||UserConfig.getInstance(account).loginTime!=login||set==null||index<0||index>=set.documents.size())return;TLRPC.Document doc=set.documents.get(index);if(doc!=null)view.setImage(ImageLocation.getForDocument(doc),filter,DocumentObject.getSvgThumb(doc,Theme.key_windowBackgroundWhiteGrayIcon,0.2f,1f,null),0,doc);});}
 private NiagramPluginUi(){}
}
