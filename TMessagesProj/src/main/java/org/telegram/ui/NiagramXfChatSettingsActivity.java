package org.telegram.ui;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;

/** Additional chat controls appear here only after their native consumer is staged. */
public final class NiagramXfChatSettingsActivity extends BaseFragment {
    private NiagramRestrictedAccess.Token access;private long uid;private int login;private LinearLayout list;private boolean premiumExpanded;
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){uid=getUserConfig().getClientUserId();login=getUserConfig().loginTime;access=NiagramRestrictedAccess.capture(currentAccount);return uid>0&&NiagramRestrictedAccess.current(access)&&NiagramRestrictedAccess.fullUi()&&super.onFragmentCreate();}
    private boolean live(){return !isFinished&&!isPaused()&&getParentActivity()!=null&&currentAccount==UserConfig.selectedAccount&&getUserConfig().getClientUserId()==uid&&getUserConfig().loginTime==login&&NiagramRestrictedAccess.current(access)&&NiagramRestrictedAccess.fullUi();}
    @Override public View createView(Context context){actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(tr("رفتار گفتگو","Chat behavior"));actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();}});ScrollView scroll=new ScrollView(context);list=new LinearLayout(context);list.setOrientation(1);list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));scroll.addView(list);fragmentView=scroll;refresh();return scroll;}
    private void bool(String key,String title,boolean fallback){SharedPreferences p=NiagramXfConfig.global();TextCheckCell row=new TextCheckCell(list.getContext());row.setTextAndCheck(title,p.getBoolean(key,fallback),true);list.addView(row);row.setOnClickListener(v->{if(!live())return;p.edit().putBoolean(key,!p.getBoolean(key,fallback)).apply();if(key.equals("ReplaceTelegramAiEditor")||key.equals("ReplaceTelegramAiSummaries"))getMessagesController().getTranslateController().cancelAllTranslations();refresh();});}
    private void section(String fa,String en){HeaderCell h=new HeaderCell(list.getContext());h.setText(tr(fa,en));list.addView(h);}
    private void navigation(String fa,String en,java.util.function.Supplier<BaseFragment> destination){TextSettingsCell r=new TextSettingsCell(list.getContext());r.setText(tr(fa,en),true);list.addView(r);r.setOnClickListener(v->{if(!live())return;BaseFragment screen=destination.get();screen.setCurrentAccount(currentAccount);presentFragment(screen);});}
    private void appearance(){
        section("ظاهر پیام‌ها","Message appearance");
        bool("RemoveMessageTail",tr("حذف دنبالهٔ حباب پیام","Remove message tail"),false);
        bool("UseEditedIcon",tr("نشان ویرایش به‌جای نوشته","Use edited icon"),false);
        bool("ShowMessageID",tr("نمایش شناسهٔ پیام","Show message ID"),false);
        bool("DateOfForwardedMsg",tr("تاریخ پیام فورواردشده","Date of forwarded message"),false);
        bool("ShowOnlineStatus",tr("نشان آنلاین کنار تصویر فرستنده","Online status beside sender avatar"),false);
        TextSettingsCell premium=new TextSettingsCell(list.getContext());premium.setTextAndValue(tr("اجزای پریمیوم","Premium items"),premiumExpanded?"−":"+",true);list.addView(premium);premium.setOnClickListener(v->{if(!live())return;premiumExpanded=!premiumExpanded;refresh();});
        if(premiumExpanded){
            bool("PremiumItemEmojiStatus",tr("وضعیت ایموجی فرستنده","Sender emoji status"),true);
            bool("PremiumItemEmojiInReplies",tr("ایموجی در پاسخ‌ها","Emoji in replies"),true);
            bool("PremiumItemCustomColorInReplies",tr("رنگ‌های اختصاصی پاسخ","Custom reply colors"),true);
            bool("PremiumItemCustomWallpaper",tr("تصویر زمینهٔ اختصاصی گفتگو","Custom chat wallpaper"),true);
            bool("PremiumItemVideoAvatar",tr("ویدیوی تصویر پروفایل","Video avatars"),true);
            bool("PremiumItemStarInReactions",tr("ستاره در واکنش‌ها","Stars in reactions"),true);
            bool("PremiumItemStickerEffects",tr("جلوه‌های استیکر","Sticker effects"),true);
            bool("PremiumItemBoosts",tr("شمارندهٔ بوست کنار نام","Boost counter beside name"),true);
        }
        bool("DeleteChatForBothSides",tr("انتخاب پیش‌فرض «برای هر دو طرف» در حذف","Select delete for both sides by default"),false);
        TextInfoPrivacyCell deletion=new TextInfoPrivacyCell(list.getContext());deletion.setText(tr("فقط انتخاب اولیهٔ پنجرهٔ حذف مجاز تغییر می‌کند؛ تأیید نهایی همچنان لازم است. تغییر تصویر زمینه ممکن است به بازکردن دوبارهٔ گفتگو نیاز داشته باشد.","Only the eligible delete dialog's initial selection changes; final confirmation is still required. Wallpaper changes may require reopening the chat."));list.addView(deletion);
    }
    private void refresh(){
        list.removeAllViews();section("گزینه‌های گفتگو","Chat controls");
        navigation("رفتار پیام و ورودی","Message and input behavior",NiagramXfChatBehaviorSettingsActivity::new);
        navigation("رفتار پیشرفتهٔ گفتگو","Advanced chat behavior",NiagramXfChatAdvancedSettingsActivity::new);
        navigation("رسانه، دانلود و نمایشگر","Media, downloads and viewer",NiagramXfMediaSettingsActivity::new);
        navigation("منوی قالب‌بندی متن","Text formatting menu",NiagramXfTextStyleSettingsActivity::new);
        navigation("منوی گفتگو","Chat menu",NiagramXfChatMenuSettingsActivity::new);
        navigation("دو بار لمس پیام","Double-tap message",NiagramXfDoubleTapSettingsActivity::new);
        navigation("گزینه‌های بیشتر منوی پیام","Extra message menu actions",NiagramXfExtraMessageMenuSettingsActivity::new);
        appearance();section("سرویس شخصی هوش مصنوعی","Your AI service");
        bool("ReplaceTelegramAiEditor",tr("ویرایشگر متن بومی با سرویس انتخابی من","Use my service in the native text AI editor"),false);bool("ReplaceTelegramAiSummaries",tr("خلاصهٔ پیام معمولی با سرویس انتخابی من","Use my service for ordinary message summaries"),false);
        navigation("تنظیم سرویس و مدل هوش مصنوعی","Configure AI service and model",NiagramXfAiChatActivity::new);
        TextInfoPrivacyCell info=new TextInfoPrivacyCell(list.getContext());info.setText(tr("پس از انتخاب این گزینه، متن درخواست بومی به سرویس تنظیم‌شدهٔ خودتان فرستاده می‌شود و در سابقهٔ AIChat ثبت نمی‌شود. سرویس باید تنظیم شده باشد. این انتخاب اشتراک پریمیوم تلگرام یا محدودیت‌های سرور را تغییر نمی‌دهد.","When enabled, a native text request goes to your configured service and is not saved in AIChat history. Configure a service first. This choice does not change Telegram Premium entitlement or server limits."));list.addView(info);
    }
}
