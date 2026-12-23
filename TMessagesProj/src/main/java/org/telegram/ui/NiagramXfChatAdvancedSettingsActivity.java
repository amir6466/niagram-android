package org.telegram.ui;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;

public final class NiagramXfChatAdvancedSettingsActivity extends BaseFragment {
    private NiagramRestrictedAccess.Token token;private long uid;private int login;private LinearLayout list;
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){uid=getUserConfig().getClientUserId();login=getUserConfig().loginTime;token=NiagramRestrictedAccess.capture(currentAccount);return uid>0&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi()&&super.onFragmentCreate();}
    private boolean live(){return !isFinished&&!isPaused()&&getParentActivity()!=null&&currentAccount==UserConfig.selectedAccount&&getUserConfig().getClientUserId()==uid&&getUserConfig().loginTime==login&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi();}
    @Override public View createView(Context c){actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(tr("رفتار پیشرفتهٔ گفتگو","Advanced chat behavior"));actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();}});ScrollView scroll=new ScrollView(c);list=new LinearLayout(c);list.setOrientation(1);list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));scroll.addView(list);fragmentView=scroll;refresh();return scroll;}
    private void header(String text){HeaderCell h=new HeaderCell(list.getContext());h.setText(text);list.addView(h);}
    private void changed(){getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces,MessagesController.UPDATE_MASK_ALL);}
    private void bool(SharedPreferences p,String key,String title,boolean fallback){TextCheckCell r=new TextCheckCell(list.getContext());r.setTextAndCheck(title,p.getBoolean(key,fallback),true);list.addView(r);r.setOnClickListener(v->{if(!live())return;p.edit().putBoolean(key,!p.getBoolean(key,fallback)).apply();changed();refresh();});}
    private void bool(String key,String fa,String en){bool(NiagramXfConfig.global(),key,tr(fa,en),false);}
    private void bit(int bit,String title){SharedPreferences p=NiagramXfConfig.global();TextCheckCell r=new TextCheckCell(list.getContext());r.setTextAndCheck(title,NiagramXfChatAdvanced.deleteDefault(p.getInt("DefaultDeleteMenu",0),bit),true);list.addView(r);r.setOnClickListener(v->{if(!live())return;int mask=p.getInt("DefaultDeleteMenu",0);p.edit().putInt("DefaultDeleteMenu",mask^(1<<bit)).apply();refresh();});}
    private void refresh(){list.removeAllViews();header(tr("پیمایش و نوشتن","Navigation and composer"));bool("rememberAllBackMessages","به‌خاطر‌سپردن مسیر پاسخ‌ها در همین صفحه","Remember reply navigation in this page");bool("ShowSendAsUnderMessageHint","نمایش فرستنده زیر راهنمای نوشتن","Show sender under input hint");bool("ShowQuickReplyInBotCommands","پاسخ‌های سریع بومی در منوی فرمان‌ها","Native quick replies in command menu");bool(NiagramConfig.account(currentAccount),"BIFTOR_HIDE_CHANNEL_MUTE_BUTTON",tr("پنهان‌کردن نوار کانال خواندنی","Hide read-only channel bottom bar"),false);
        header(tr("تأییدها","Confirmations"));bool("repeatConfirm","پرسش پیش از بازکردن ویرایشگر بازنشر","Ask before opening repost editor");bool("DisableClickCommandToSend","پرسش پیش از ارسال فرمان ربات","Ask before sending bot command");
        header(tr("انتخاب اولیه در پنجرهٔ حذف مدیریتی","Initial moderation-delete selection"));bit(0,tr("مسدودسازی کاربران مجاز","Ban eligible users"));bit(1,tr("گزارش هرزنامه","Report spam"));bit(2,tr("همهٔ پیام‌های کاربر","All messages from selected users"));TextInfoPrivacyCell info=new TextInfoPrivacyCell(list.getContext());info.setText(tr("این انتخاب‌ها فقط پنجرهٔ بومی را مقداردهی می‌کنند. اقدام پس از تأیید شما و با دسترسی بومی انجام می‌شود. نسخهٔ پایه مسیر «گروه‌های مشترک» را ندارد.","These defaults only initialize the native dialog. Actions require your confirmation and native permission. The base has no common-groups action."));list.addView(info);
    }
}
