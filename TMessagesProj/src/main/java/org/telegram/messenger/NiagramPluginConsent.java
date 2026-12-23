package org.telegram.messenger;
import com.exteragram.messenger.ExteraConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
public final class NiagramPluginConsent {
 public static boolean sdk(){return ExteraConfig.preferences.getBoolean("pluginsSdkRemoteEnabled",false);}
 public static void sdk(BaseFragment fragment,Runnable accepted){
  final NiagramPluginScope.Lease lease=new NiagramPluginScope.Lease();
  if(!lease.live()||fragment.getParentActivity()==null)return;
  fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(),fragment.getResourceProvider())
   .setTitle(LocaleController.isRTL?"به‌روزرسانی SDK افزونه":"Plugin SDK updates")
   .setMessage(LocaleController.isRTL?"SDK دریافتی از کانال NagramXF کد اجرایی با دسترسی‌های همین برنامه است. کلید عمومی تأیید امضای ناشر در نسخهٔ مرجع تنظیم نشده است؛ دریافت از کانال، تأیید رمزنگاری‌شدهٔ ناشر نیست. فقط در صورت اعتماد به ناشر ادامه دهید. بستهٔ داخلی بدون این اجازه کار می‌کند.":"Downloaded NagramXF SDK code runs with this app's privileges. The reference publisher public key is not configured; channel delivery does not authenticate a code signature. Continue only if you trust the publisher. The bundled SDK works without remote updates.")
   .setNegativeButton(LocaleController.getString(org.telegram.messenger.R.string.Cancel),null)
   .setPositiveButton(LocaleController.getString(org.telegram.messenger.R.string.Continue),(dialog,which)->{if(!lease.live())return;ExteraConfig.preferences.edit().putBoolean("pluginsSdkRemoteEnabled",true).apply();accepted.run();}).create());
 }
 private NiagramPluginConsent(){}
}
