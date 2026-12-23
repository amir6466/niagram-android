package tw.nekomimi.nekogram.helpers;
import java.io.File;
import org.telegram.messenger.*;
/** Ordinary file import only; never searches saved/expired/secret attachment archives. */
public final class MessageHelper {
 public static String getPathToMessage(MessageObject message){if(message==null||message.messageOwner==null||message.currentAccount!=UserConfig.selectedAccount||!message.canForwardMessage()||message.isSecretMedia()||DialogObject.isEncryptedDialog(message.getDialogId())||(message.messageOwner.ttl>0||message.messageOwner.ttl_period>0)||MessagesController.getInstance(message.currentAccount).isPeerNoForwards(message.getDialogId()))return null;String path=message.messageOwner.attachPath;File file=path==null||path.isEmpty()?null:new File(path);if(file==null||!file.isFile())file=FileLoader.getInstance(message.currentAccount).getPathToMessage(message.messageOwner);return file!=null&&file.isFile()?file.getAbsolutePath():null;}
 private MessageHelper(){}
}
