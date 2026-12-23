package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
public final class NiagramXfGeneralDisplay {
 private NiagramXfGeneralDisplay(){}
 public static int mapChoice(){return NiagramXfConfig.globalInt("MapPreviewProvider",-1);}
 public static int mapProvider(int nativeProvider,boolean secret){return NiagramXfGeneralDisplayPolicy.provider(mapChoice(),nativeProvider,secret);}
 public static String mapUrl(int account,double lat,double lon,int width,int height,boolean marker,int zoom,int provider,boolean secret){if(!secret){int choice=mapChoice();if(choice==3)return null;if(choice>=0&&choice<=2)provider=mapProvider(provider,false);}return AndroidUtilities.formapMapUrl(account,lat,lon,width,height,marker,zoom,provider);}
 public static boolean greySparseUser(TLRPC.User user){return NiagramXfConfig.globalBool("ReplaceBlockedMyInfo",false)&&user!=null&&NiagramXfGeneralDisplayPolicy.sparseUser(user.id,UserObject.isDeleted(user),user.status!=null,user.photo!=null,user.apply_min_photo,user.stories_unavailable);}
}
