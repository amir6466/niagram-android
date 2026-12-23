package org.telegram.ui;
import android.content.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;
import org.telegram.ui.Components.EditTextBoldCursor;

/** نیامومنت: bridge canonical106 Ghost/archive controls and new current-owner local tools. */
public final class NiagramXfMomentsActivity extends BaseFragment {
    private NiagramXfMoments.Owner owner;private LinearLayout list;private int generation;
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){owner=new NiagramXfMoments.Owner(currentAccount);return owner.live()&&super.onFragmentCreate();}
    private boolean live(){return !isFinished&&!isPaused()&&getParentActivity()!=null&&owner!=null&&owner.live();}
    @Override public View createView(Context context){actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(tr("نیامومنت","Niamoments"));actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();}});ScrollView scroll=new ScrollView(context);list=new LinearLayout(context);list.setOrientation(LinearLayout.VERTICAL);list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));scroll.addView(list);fragmentView=scroll;refresh();return scroll;}
    @Override public void onResume(){super.onResume();if(list!=null)refresh();}
    private void section(String text){HeaderCell row=new HeaderCell(list.getContext());row.setText(text);list.addView(row);}
    private void row(String title,String value,Runnable click){TextSettingsCell row=new TextSettingsCell(list.getContext());row.setTextAndValue(title,value,true);list.addView(row);row.setOnClickListener(v->{if(live())click.run();});}
    private void bool(SharedPreferences p,String key,String title,boolean fallback,Runnable changed){TextCheckCell row=new TextCheckCell(list.getContext());row.setTextAndCheck(title,p.getBoolean(key,fallback),true);list.addView(row);row.setOnClickListener(v->{if(!live())return;p.edit().putBoolean(key,!p.getBoolean(key,fallback)).apply();if(changed!=null)changed.run();refresh();});}
    private void open(BaseFragment fragment){if(!live())return;fragment.setCurrentAccount(currentAccount);presentFragment(fragment);}
    private void changed(){getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces,MessagesController.UPDATE_MASK_ALL);}
    private void refresh(){
        if(owner==null||!owner.live())return;int request=++generation;list.removeAllViews();section(tr("روح، فیلتر و سابقه","Ghost, filters and history"));
        row(tr("حالت روح","Ghost mode"),NiagramPrivacy.isActive(currentAccount)?tr("فعال","Active"):tr("غیرفعال","Off"),()->open(new NiagramGhostSettingsActivity()));
        row(tr("فیلتر پیام‌ها و فهرست سایه","Message filters and shadow list"),"",()->open(new NiagramXfFilterSettingsActivity()));
        row(tr("قوانین ذخیره‌سازی و ضمیمه‌ها","Saving rules and attachments"),"",()->open(new NiagramXfSavingSettingsActivity()));
        bool(NiagramConfig.account(currentAccount),"bV4yo",tr("نشانگر حالت روح","Ghost indicator"),true,this::changed);
        TextCheckCell save=new TextCheckCell(list.getContext());save.setTextAndCheck(tr("نگه‌داشتن پیام‌های حذف‌شدهٔ معمولی","Keep ordinary deleted messages"),NiagramDeletedMessages.isEnabled(currentAccount),true);list.addView(save);save.setOnClickListener(v->{if(live()){NiagramDeletedMessages.setEnabled(currentAccount,!NiagramDeletedMessages.isEnabled(currentAccount));refresh();}});
        row(tr("پیام‌های حذف‌شدهٔ این حساب","This account's deleted messages"),"",()->open(new NiagramDeletedMessagesActivity()));
        section(tr("تاریخچهٔ محلی","Local history"));SharedPreferences account=owner.preferences();
        bool(account,"EnableSaveEditsHistory",tr("ذخیرهٔ نسخه‌های ویرایش پیام معمولی","Save ordinary message edit versions"),false,()->NiagramXfHistory.settingsChanged(owner));
        row(tr("نسخه‌های ویرایش‌شده","Edit versions"),"",()->open(new NiagramXfHistoryActivity("edits")));
        bool(account,"SaveReadDate",tr("ثبت زمان مشاهدهٔ رسیدهای خروجی","Record outgoing receipt observation time"),false,()->NiagramXfHistory.settingsChanged(owner));
        row(tr("زمان مشاهدهٔ رسیدها","Receipt observations"),"",()->open(new NiagramXfHistoryActivity("reads")));
        bool(account,"SaveLocalLastSeen",tr("ثبت حضور اعلام‌شدهٔ کاربران","Record reported user presence"),false,()->NiagramXfHistory.settingsChanged(owner));
        bool(account,"RelativeLastSeen",tr("نمایش نسبی زمان حضور در سابقه","Relative presence times in history"),false,null);
        row(tr("آخرین حضور مشاهده‌شده","Observed presence"),tr("نگه‌داری ۷ روز","7 day retention"),()->open(new NiagramXfHistoryActivity("presence")));
        row(tr("پشتیبان‌گیری، ورود و پاک‌سازی سابقه","History backup, import and cleanup"),"",()->open(new NiagramXfBackupActivity()));
        row(tr("پاک‌سازی انتخابی این حساب","Selective cleanup for this account"),"",()->open(new NiagramXfMomentsCleanerActivity()));
        TextDetailCell counts=new TextDetailCell(list.getContext(),getResourceProvider(),true,true);counts.setTextAndValue(tr("سوابق این حساب","This account's records"),"…",true);list.addView(counts);NiagramXfHistory.stats(owner,s->{if(!live()||generation!=request)return;counts.setTextAndValue(tr("سوابق این حساب","This account's records"),tr("نسخه‌های ویرایش: ","Edit versions: ")+s.edits+tr(" · رسیدها: "," · Receipts: ")+s.reads+tr(" · حضور: "," · Presence: ")+s.presence+"\n"+AndroidUtilities.formatFileSize(s.bytes)+(s.unavailable?tr(" · برخی ثبت‌ها ناموفق بودند"," · Some records could not be saved"):""),true);});
        row(tr("مشخصات گفتگوهای حذف‌شده", "Deleted-dialog metadata"),"",()->open(new NiagramXfDeletedDialogsActivity()));
        TextDetailCell metadataCount=new TextDetailCell(list.getContext(),getResourceProvider(),true,true);metadataCount.setTextAndValue(tr("مشخصات ثبت‌شدهٔ گفتگوهای حذف‌شده", "Recorded deleted-dialog metadata"),"…",true);list.addView(metadataCount);NiagramXfDeletedDialogs.count(owner,total->{if(live()&&generation==request)metadataCount.setTextAndValue(tr("مشخصات ثبت‌شدهٔ گفتگوهای حذف‌شده", "Recorded deleted-dialog metadata"),total<0?tr("خواندن کامل نشد", "Read incomplete"):Long.toString(total),true);});
        TextDetailCell archiveCounts=new TextDetailCell(list.getContext(),getResourceProvider(),true,true);archiveCounts.setTextAndValue(tr("آرشیو حذف‌شدهٔ بومی","Native deleted archive"),"…",true);list.addView(archiveCounts);NiagramDeletedMessages.loadStats(currentAccount,owner.uid,owner.login,s->{if(!live()||generation!=request)return;archiveCounts.setTextAndValue(tr("آرشیو حذف‌شدهٔ بومی","Native deleted archive"),tr("پیام‌ها: ","Messages: ")+s.messages+tr(" · گفتگوهای دارای پیام آرشیوشده: "," · Dialogs with archived messages: ")+s.dialogs+"\n"+AndroidUtilities.formatFileSize(s.bytes)+(s.unavailable?tr(" · خواندن کامل نشد"," · Read incomplete"):""),true);});
        TextInfoPrivacyCell limit=new TextInfoPrivacyCell(list.getContext());limit.setText(tr("ثبت از زمان فعال‌سازی انجام می‌شود: حداکثر ۲۰٬۰۰۰ رویداد و ۶۴ مگابایت اطلاعات. سابقهٔ ویرایش شامل نسخه‌های رسانهٔ مشاهده‌شده است و فقط فایلِ از قبل موجود را با محدودیت‌های ضمیمه کپی می‌کند؛ پیش‌نویس و محتوای جایگزینِ ناموفق نگه‌داری نمی‌شود. پشتیبان دادهٔ فایل رسانه را ندارد. زمان رسید، زمان مشاهده در این دستگاه است.","Recording begins when enabled: up to 20,000 events and 64 MiB of metadata. Edit history includes observed media versions and copies only files already present, under attachment size/folder limits; drafts and failed replacement payloads are not kept. Backups contain no media bytes. Receipt times describe observation on this device."));list.addView(limit);
        section(tr("ظاهر پیام حذف‌شده","Deleted message appearance"));
        TextDetailCell preview=new TextDetailCell(list.getContext(),getResourceProvider(),true,true);preview.setTextAndValue(tr("پیش‌نمایش ظاهری","Appearance preview"),NiagramXfMoments.deletedTime("12:34"),true);list.addView(preview);
        SharedPreferences p=NiagramXfMoments.global();bool(p,"TranslucentDeletedMessages",tr("نمایش نیمه‌شفاف","Translucent deleted messages"),false,this::changed);
        String[] styles={tr("متن","Text"),tr("سطل زباله","Trash"),tr("ضربدر","Cross"),tr("چشم بسته","Crossed eye")};int style=Math.max(0,Math.min(3,p.getInt("DeletedIconStyle",1)));row(tr("علامت حذف","Deleted mark"),styles[style],()->showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("علامت حذف","Deleted mark")).setItems(styles,(d,i)->{if(live()){p.edit().putInt("DeletedIconStyle",i).apply();changed();refresh();}}).create()));
        String[] colors={tr("رنگ بومی","Native color"),tr("قرمز","Red"),tr("قرمز تیره","Dark red"),tr("صورتی","Pink"),tr("سرخابی","Magenta"),tr("بنفش","Purple"),tr("نیلی","Indigo"),tr("آبی","Blue")};int color=Math.max(0,Math.min(7,p.getInt("DeletedIconColor",0)));row(tr("رنگ علامت","Mark color"),colors[color],()->showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("رنگ علامت","Mark color")).setItems(colors,(d,i)->{if(live()){p.edit().putInt("DeletedIconColor",i).apply();changed();refresh();}}).create()));
        if(style==0)row(tr("متن دلخواه علامت","Custom mark text"),p.getString("CustomDeletedMark",""),this::customMark);
        section(tr("ظاهر و تبلیغات","Appearance and ads"));bool(p,"localPremium",tr("نشان پریمیوم محلی در پروفایل خود","Local Premium badge on own profile"),false,this::changed);bool(p,"DisableAds",tr("پنهان‌کردن تبلیغات در این برنامه","Hide ads in this client"),false,()->{NiagramXfFilters.invalidate();changed();});
    }
    private void customMark(){EditTextBoldCursor edit=new EditTextBoldCursor(getParentActivity());edit.setTextSize(16);edit.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));edit.setSingleLine(true);edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});edit.setText(NiagramXfMoments.global().getString("CustomDeletedMark",""));showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("متن علامت حذف","Deleted mark text")).setView(edit).setPositiveButton(LocaleController.getString(R.string.Save),(d,w)->{if(live()){NiagramXfMoments.global().edit().putString("CustomDeletedMark",edit.getText().toString()).apply();changed();refresh();}}).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create());}
}
