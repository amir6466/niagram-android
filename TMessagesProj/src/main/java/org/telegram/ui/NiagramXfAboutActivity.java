package org.telegram.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.io.File;
import org.telegram.messenger.*;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.EditTextBoldCursor;

/** Additional About controls; existing Niagram About/support routes remain unchanged. */
public final class NiagramXfAboutActivity extends BaseFragment {
    private final SharedPreferences prefs=NiagramXfConfig.global();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final int[] probes=new int[5];
    private final String[] times={"—","—","—","—","—"};
    private long uid;private int login;private LinearLayout list;private int probeGeneration;
    private NiagramXfUpdates.Job update;
    private String updateState="";
    private File downloaded;
    private NiagramXfUpdateManifest release;
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){uid=getUserConfig().getClientUserId();login=getUserConfig().loginTime;return uid>0&&super.onFragmentCreate();}
    private boolean live(){return !isFinished&&!isPaused()&&getParentActivity()!=null&&getUserConfig().isClientActivated()&&getUserConfig().getClientUserId()==uid&&getUserConfig().loginTime==login&&currentAccount==UserConfig.selectedAccount&&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter&&!NiagramConfig.accountOff(currentAccount)&&NiagramRestrictedAccess.fullUi();}
    @Override public View createView(Context context){actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(tr("گزینه‌های درباره", "About options"));actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){if(id==-1)finishFragment();}});ScrollView scroll=new ScrollView(context);list=new LinearLayout(context);list.setOrientation(LinearLayout.VERTICAL);list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));scroll.addView(list);fragmentView=scroll;refresh();return scroll;}
    private void header(String title){HeaderCell c=new HeaderCell(list.getContext());c.setText(title);list.addView(c);}
    private void row(String label,String value,Runnable r){TextSettingsCell c=new TextSettingsCell(list.getContext());c.setTextAndValue(label,value,true);list.addView(c);c.setOnClickListener(v->{if(live())r.run();});}
    private void info(String message){if(live())showDialog(new AlertDialog.Builder(getParentActivity()).setMessage(message).setPositiveButton(LocaleController.getString(R.string.OK),null).create());}
    private void confirm(String message,Runnable r){if(live())showDialog(new AlertDialog.Builder(getParentActivity()).setMessage(message).setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.OK),(d,w)->{if(live())r.run();}).create());}
    private int channel(){int c=prefs.getInt("XfAutoUpdateChannel",1);return c>=0&&c<=2?c:1;}
    private String sourceKey(){return channel()==2?"XfUpdateBetaUrl":"XfUpdateReleaseUrl";}
    private void refresh(){if(list==null)return;list.removeAllViews();header("Niagram");
        String version=BuildVars.BUILD_VERSION_STRING;try{android.content.pm.PackageInfo p=getParentActivity().getPackageManager().getPackageInfo(getParentActivity().getPackageName(),0);version=p.versionName+" ("+p.versionCode+")";}catch(Exception ignored){}
        row(tr("نسخهٔ نصب‌شده", "Installed version"),version,()->{});
        TextCheckCell logs=new TextCheckCell(list.getContext());logs.setTextAndCheck(tr("گزارش عیب‌یابی", "Diagnostic logs"),BuildVars.LOGS_ENABLED,true);list.addView(logs);logs.setOnClickListener(v->{if(!live())return;boolean enable=!BuildVars.LOGS_ENABLED;ApplicationLoader.applicationContext.getSharedPreferences("systemConfig",Context.MODE_PRIVATE).edit().putBoolean("logsEnabled",enable).apply();BuildVars.LOGS_ENABLED=enable;if(enable)FileLog.ensureInitied();refresh();});
        if(BuildVars.LOGS_ENABLED){row(tr("اشتراک گزارش‌ها", "Share logs"),"",()->confirm(tr("گزارش‌ها و دادهٔ تشخیصی موجود با انتخاب مقصد در اندروید به اشتراک گذاشته شوند؟", "Share available logs and diagnostic data using Android's chooser?"),()->ProfileActivity.sendLogs(getParentActivity(),false)));row(tr("پاک‌سازی گزارش‌های قدیمی", "Clean old logs"),"",()->confirm(tr("گزارش‌های غیرفعال پاک شوند؟ فایل گزارش جاری باقی می‌ماند.", "Delete inactive log files? Current logs remain."),()->{FileLog.cleanupLogs();info(tr("پاک‌سازی انجام شد", "Cleanup complete"));}));}
        header(tr("به‌روزرسانی Niagram", "Niagram updates"));
        row(tr("بررسی خودکار", "Automatic checks"),new String[]{tr("خاموش", "Off"),"Release","Beta"}[channel()],()->showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("کانال به‌روزرسانی", "Update channel")).setItems(new CharSequence[]{tr("خاموش", "Off"),"Release","Beta"},(d,w)->{if(!live())return;cancelUpdate();prefs.edit().putInt("XfAutoUpdateChannel",w).apply();downloaded=null;release=null;updateState="";refresh();}).create()));
        row(tr("منبع Release", "Release source"),prefs.getString("XfUpdateReleaseUrl", ""),()->editUrl("XfUpdateReleaseUrl"));
        row(tr("منبع Beta", "Beta source"),prefs.getString("XfUpdateBetaUrl", ""),()->editUrl("XfUpdateBetaUrl"));
        row(tr("بررسی اکنون", "Check now"),updateState,()->checkUpdate(true));
        if(downloaded!=null&&release!=null)row(tr("نصب به‌روزرسانی تأییدشده", "Install verified update"),release.versionName,()->{try{NiagramXfUpdates.install(getParentActivity(),downloaded,release);}catch(Exception e){info(tr("هویت یا نصب فایل تأیید نشد", "Update identity or installation could not be verified"));}});
        row(tr("لغو دریافت", "Cancel download"),"",()->{cancelUpdate();updateState=tr("لغو شد", "Cancelled");refresh();});
        row(tr("هویت به‌روزرسانی", "Update identity"),tr("فقط package و امضای فعلی Niagram", "Current Niagram package and signer only"),()->info(tr("منبع انتشار Niagram را خودتان تنظیم کنید. هیچ APK یا کانال به‌روزرسانی Nagram به‌عنوان Niagram نصب نمی‌شود. فایل باید نسخهٔ جدیدتر با همان package و امضای نصب فعلی و SHA256 اعلام‌شده باشد؛ نصب از تأیید اندروید عبور می‌کند.", "Configure a Niagram release source. Nagram APKs are never installed as Niagram. The APK must be newer, match the current package/signer and advertised SHA256; Android confirms installation.")));
        header(tr("پاسخ دیتاسنتر", "Datacenter response"));row(tr("روش بررسی", "Probe method"),"help.getConfig · MTProto",()->info(tr("هر ردیف یک RPC فقط‌خواندنی help.getConfig به همان DC با مسیر شبکه و پروکسی جاری این حساب می‌فرستد. عدد، زمان رفت‌وبرگشت RPC است؛ حساب یا DC اصلی جابه‌جا نمی‌شود.", "Each row sends a read-only help.getConfig RPC to that DC through this account's current network/proxy. The number is RPC round-trip time; the account and primary DC are unchanged.")));
        for(int i=0;i<5;i++){final int dc=i+1;row("DC"+dc,times[i],()->probe(dc));}
        header(tr("منابع پروژهٔ مرجع", "Donor project references"));
        row("Nagram XF","@NagramXF",()->getMessagesController().openByUserName("NagramXF",this,1));row("Nagram X","@NagramX",()->getMessagesController().openByUserName("NagramX",this,1));row(tr("گفتگوی مرجع", "Donor discussion"),"@Nagram_XF_Chat",()->open("https://t.me/Nagram_XF_Chat"));row(tr("سورس Nagram XF", "Nagram XF source"),"Keeperorowner/NagramXF",()->open("https://github.com/Keeperorowner/NagramXF"));row(tr("حمایت از پروژهٔ مرجع", "Support the donor project"),"Afdian / Ko-fi",()->showDialog(new AlertDialog.Builder(getParentActivity()).setTitle("Nagram XF").setItems(new CharSequence[]{"Afdian","Ko-fi"},(d,w)->{if(live())open(w==0?"https://ifdian.net/a/nagramxf":"https://ko-fi.com/nagramxf");}).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create()));
    }
    private void open(String url){if(live())Browser.openUrl(getParentActivity(),url);}
    private void editUrl(String key){EditTextBoldCursor input=new EditTextBoldCursor(getParentActivity());input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));input.setText(prefs.getString(key,""));input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);input.setPadding(AndroidUtilities.dp(16),AndroidUtilities.dp(12),AndroidUtilities.dp(16),AndroidUtilities.dp(12));showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("نشانی HTTPS فرادادهٔ Niagram", "Niagram HTTPS metadata URL")).setView(input).setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.Done),(d,w)->{if(!live())return;String url=input.getText().toString().trim();try{if(!url.isEmpty())url=NiagramXfUpdateManifest.https(url);cancelUpdate();prefs.edit().putString(key,url).remove("XfUpdateLastCheck").apply();refresh();}catch(Exception e){info(tr("نشانی HTTPS معتبر نیست", "Invalid HTTPS URL"));}}).create());}
    private void checkUpdate(boolean forced){if(!live())return;if(channel()==0){if(forced)info(tr("بررسی به‌روزرسانی خاموش است", "Update checks are off"));return;}String url=prefs.getString(sourceKey(),"");if(url.isEmpty()){if(forced)info(tr("منبع انتشار Niagram تنظیم نشده است", "Niagram release source is not configured"));return;}if(!forced&&Math.abs(System.currentTimeMillis()-prefs.getLong("XfUpdateLastCheck",0))<3600000)return;cancelUpdate();prefs.edit().putLong("XfUpdateLastCheck",System.currentTimeMillis()).apply();updateState=tr("در حال بررسی", "Checking");refresh();update=NiagramXfUpdates.check(currentAccount,url,channel()==2?"beta":"release",this::live,(m,file,error)->{if(!live())return;update=null;updateState=error==null?m.versionName:error;refresh();if(error!=null){if(forced)info(error);return;}release=m;downloaded=null;confirm(tr("دریافت نسخهٔ جدید Niagram: ", "Download Niagram update: ")+m.versionName,()->download(m));});}
    private void download(NiagramXfUpdateManifest m){cancelUpdate();updateState=tr("در حال دریافت", "Downloading");refresh();update=NiagramXfUpdates.download(currentAccount,m,this::live,(release,file,error)->{if(!live())return;update=null;if(error!=null){updateState=error;info(error);}else{this.release=release;downloaded=file;updateState=tr("هویت و فایل تأیید شد", "File and identity verified");}refresh();});}
    private void cancelUpdate(){if(update!=null){update.close();updateState=tr("لغو شد", "Cancelled");}update=null;}
    private void probe(int dc){if(!live()||probes[dc-1]!=0)return;final int token=probeGeneration;final long started=SystemClock.elapsedRealtime();times[dc-1]=tr("در حال بررسی", "Checking");refresh();TLRPC.TL_help_getConfig req=new TLRPC.TL_help_getConfig();probes[dc-1]=getConnectionsManager().sendRequest(req,(response,error)->main.post(()->{if(!live()||token!=probeGeneration||probes[dc-1]==0)return;probes[dc-1]=0;times[dc-1]=error==null&&response instanceof TLRPC.TL_config?(SystemClock.elapsedRealtime()-started)+" ms":"RPC "+(error==null?"INVALID":error.code);refresh();}),null,null,ConnectionsManager.RequestFlagWithoutLogin,dc,ConnectionsManager.ConnectionTypeGeneric,true);final int id=probes[dc-1];main.postDelayed(()->{if(token==probeGeneration&&probes[dc-1]==id){getConnectionsManager().cancelRequest(id,true);probes[dc-1]=0;times[dc-1]=tr("پایان مهلت", "Timed out");if(live())refresh();}},10000);}
    private void cancelProbes(){probeGeneration++;for(int i=0;i<probes.length;i++){if(probes[i]!=0){getConnectionsManager().cancelRequest(probes[i],true);times[i]=tr("لغو شد", "Cancelled");}probes[i]=0;}main.removeCallbacksAndMessages(null);}
    @Override public void onResume(){super.onResume();if(list!=null){refresh();checkUpdate(false);}}
    @Override public void onPause(){cancelUpdate();cancelProbes();super.onPause();}
    @Override public void onFragmentDestroy(){cancelUpdate();cancelProbes();super.onFragmentDestroy();}
}
