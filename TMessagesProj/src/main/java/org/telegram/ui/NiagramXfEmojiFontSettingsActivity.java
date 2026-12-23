package org.telegram.ui;

import android.app.Activity;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;
import java.util.ArrayList;

/** Local emoji-font picker; this does not change ordinary text fonts or premium emoji permissions. */
public final class NiagramXfEmojiFontSettingsActivity extends BaseFragment{
    private static final int PICK_FONT=19418;
    private long uid;private int login;private NiagramRestrictedAccess.Token token;private LinearLayout list;private NiagramXfEmojiFonts.ImportJob job;private boolean choosing;
    private NiagramXfEmojiCatalog.Session catalog;
    private final ArrayList<NiagramXfEmojiCatalog.Entry> remote=NiagramXfEmojiCatalog.cached();
    private String catalogStatus="";
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){uid=getUserConfig().getClientUserId();login=getUserConfig().loginTime;token=NiagramRestrictedAccess.capture(currentAccount);return uid>0&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi()&&super.onFragmentCreate();}
    private boolean owner(){return !isFinished&&getParentActivity()!=null&&currentAccount==UserConfig.selectedAccount&&uid==getUserConfig().getClientUserId()&&login==getUserConfig().loginTime&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi();}
    private void cancel(){if(job!=null)job.cancel();job=null;if(catalog!=null)catalog.cancelDownload();}
    @Override public void onPause(){if(catalog!=null){catalog.cancel();catalog=null;}super.onPause();}
    @Override public void onFragmentDestroy(){cancel();if(catalog!=null)catalog.cancel();super.onFragmentDestroy();}
    @Override public View createView(Context context){actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(tr("بسته‌های شکلک","Emoji font packs"));actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){if(id==-1)finishFragment();}});ScrollView scroll=new ScrollView(context);list=new LinearLayout(context);list.setOrientation(1);list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));scroll.addView(list);fragmentView=scroll;refresh();return scroll;}
    private void row(String title,String value,Runnable action){TextSettingsCell cell=new TextSettingsCell(list.getContext());cell.setTextAndValue(title,value,true);list.addView(cell);cell.setOnClickListener(v->{if(owner()&&!isPaused())action.run();});}
    private void refresh(){if(list==null)return;list.removeAllViews();String selected=NiagramXfEmojiFonts.selected();row(tr("پیش‌فرض نیاگرام","Niagram native default"),!SharedConfig.useSystemEmoji&&selected.isEmpty()?"✓":"",()->{cancel();SharedConfig.useSystemEmoji=false;SharedConfig.saveConfig();NiagramXfEmojiFonts.select("");refresh();});row(tr("شکلک سیستم","System emoji"),SharedConfig.useSystemEmoji?"✓":"",()->{cancel();SharedConfig.useSystemEmoji=true;SharedConfig.saveConfig();NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.emojiLoaded);refresh();});row(tr("واردکردن فونت TTF، OTF یا TTC","Import TTF, OTF or TTC font"),"",this::pick);
        ArrayList<NiagramXfEmojiFonts.Pack> packs=NiagramXfEmojiFonts.packs();for(NiagramXfEmojiFonts.Pack pack:packs){TextSettingsCell cell=new TextSettingsCell(list.getContext());cell.setTextAndValue(pack.name,!SharedConfig.useSystemEmoji&&selected.equals(pack.id)?"✓":"",true);list.addView(cell);cell.setOnClickListener(v->{if(!owner()||isPaused())return;activate(pack);});cell.setOnLongClickListener(v->{if(!owner()||isPaused())return false;showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("حذف فونت محلی","Remove local font")).setMessage(pack.name).setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.Delete),(d,w)->{if(!owner())return;cancel();NiagramXfEmojiFonts.remove(pack.id);refresh();}).create());return true;});}
        row(tr("تازه‌سازی فهرست آنلاین","Refresh online catalog"),catalogStatus,this::loadCatalog);
        for(NiagramXfEmojiCatalog.Entry entry:remote)row(entry.name+" · v"+entry.version,NiagramXfEmojiCatalog.installed(entry)?tr("بارگیری‌شده","Downloaded"):tr("دریافت","Download"),()->remotePreview(entry));
        TextInfoPrivacyCell remoteInfo=new TextInfoPrivacyCell(list.getContext());remoteInfo.setText(tr("فهرست آنلاین فقط با درخواست شما از کانال عمومی مرجع ناگرام دریافت می‌شود. ابتدا پیش‌نمایش و نسخه را ببینید؛ پس از دانلود، اعمال فونت نیاز به تأیید شما دارد.","The online catalog is fetched from Nagram's public reference channel only when requested. Inspect the preview/version first; applying a downloaded font requires your confirmation."));list.addView(remoteInfo);
        TextInfoPrivacyCell info=new TextInfoPrivacyCell(list.getContext());info.setText(tr("این انتخاب فقط شکلک‌های معمولی را در همین برنامه تغییر می‌دهد. فونت رنگیِ معتبر را از فایل وارد کنید؛ هر فایل تا ۶۴ مگابایت. شکلک‌های متحرک و ترکیب‌های خاص، مسیر بومی خود را نگه می‌دارند.","This changes ordinary emoji only in this app. Import a valid color emoji font, up to 64 MiB per file. Animated emoji and special compound emoji keep their native renderer."));list.addView(info);
    }
    private void loadCatalog(){
        cancel();if(catalog!=null)catalog.cancel();catalogStatus=tr("در حال دریافت…","Loading…");refresh();
        catalog=NiagramXfEmojiCatalog.load(currentAccount,()->owner()&&!isPaused(),(entries,failure)->{if(!owner())return;if(entries==null){catalogStatus=tr("دریافت نشد؛ تلاش دوباره","Unavailable; retry");refresh();error(failure);return;}remote.clear();remote.addAll(entries);catalogStatus=Integer.toString(remote.size());refresh();});
    }
    private void remotePreview(NiagramXfEmojiCatalog.Entry entry){
        if(catalog==null||entry.previewDocument==null){loadCatalog();return;}
        org.telegram.ui.Components.BackupImageView image=new org.telegram.ui.Components.BackupImageView(getParentActivity());
        image.getImageReceiver().setCurrentAccount(currentAccount);
        image.setImage(ImageLocation.getForDocument(entry.previewDocument),"320_160",(android.graphics.drawable.Drawable)null,entry.previewParent);
        LinearLayout box=new LinearLayout(getParentActivity());box.setOrientation(1);box.addView(image,new LinearLayout.LayoutParams(-1,AndroidUtilities.dp(160)));
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(entry.name+" · v"+entry.version).setView(box).setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(tr("دریافت فونت","Download font"),(d,w)->{
            if(!owner()||catalog==null)return;cancel();catalogStatus=tr("در حال دانلود…","Downloading…");refresh();
            final AlertDialog progress=new AlertDialog(getParentActivity(),AlertDialog.ALERT_TYPE_SPINNER);progress.setCanCancel(true);showDialog(progress);
            progress.setOnCancelListener(dialog->{if(catalog!=null)catalog.cancelDownload();});
            catalog.download(entry,(pack,failure,percent)->{
                if(!owner())return;if(pack==null&&failure==null){progress.setMessage(tr("دریافت فونت: ","Downloading font: ")+percent+"%");return;}
                progress.dismiss();catalogStatus="";refresh();if(pack==null)error(failure);else preview(pack);
            });
        }).create());
    }
    private void preview(NiagramXfEmojiFonts.Pack pack){
        TextView preview=new TextView(getParentActivity());preview.setText("😀 😎 😍 ❤️ 🐱 🌈 🚀");preview.setTypeface(pack.preview);preview.setTextSize(32);preview.setGravity(Gravity.CENTER);preview.setPadding(24,24,24,24);
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("پیش‌نمایش فونت شکلک","Emoji font preview")).setView(preview).setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.ApplyTheme),(d,w)->{if(owner())activate(pack);}).create());
    }
    private void error(String text){if(owner())showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(R.string.ErrorOccurred)).setMessage(text==null?LocaleController.getString(R.string.UnsupportedAttachment):text).setPositiveButton(LocaleController.getString(R.string.OK),null).create());}
    private void activate(NiagramXfEmojiFonts.Pack pack){cancel();job=NiagramXfEmojiFonts.activate(currentAccount,pack,(ready,error)->{job=null;if(!owner())return;if(ready==null)error(error);else refresh();});}
    private void pick(){if(!owner())return;cancel();Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.setType("*/*");intent.addCategory(Intent.CATEGORY_OPENABLE);intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);choosing=true;try{startActivityForResult(intent,PICK_FONT);}catch(RuntimeException unavailable){choosing=false;error(unavailable.getMessage());}}
    @Override public void onActivityResultFragment(int request,int result,Intent data){if(request!=PICK_FONT){super.onActivityResultFragment(request,result,data);return;}boolean expected=choosing;choosing=false;if(!expected||!owner()||result!=Activity.RESULT_OK||data==null||data.getData()==null)return;cancel();job=NiagramXfEmojiFonts.importUri(currentAccount,data.getData(),null,(pack,failure)->{job=null;if(!owner())return;if(pack==null){error(failure);return;}preview(pack);refresh();});}
}
