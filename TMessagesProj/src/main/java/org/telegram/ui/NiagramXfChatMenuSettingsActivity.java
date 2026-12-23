package org.telegram.ui;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;

/** Visibility choices only. New actions are explicit opt-in; existing native actions retain106 defaults. */
public final class NiagramXfChatMenuSettingsActivity extends BaseFragment {
    private NiagramRestrictedAccess.Token token;private long uid;private int login;private LinearLayout list;
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){uid=getUserConfig().getClientUserId();login=getUserConfig().loginTime;token=NiagramRestrictedAccess.capture(currentAccount);return uid>0&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi()&&super.onFragmentCreate();}
    private boolean live(){return !isFinished&&!isPaused()&&getParentActivity()!=null&&currentAccount==UserConfig.selectedAccount&&getUserConfig().getClientUserId()==uid&&getUserConfig().loginTime==login&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi();}
    @Override public View createView(Context c){actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(tr("منوی گفتگو","Chat menu"));actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();}});ScrollView scroll=new ScrollView(c);list=new LinearLayout(c);list.setOrientation(1);list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));scroll.addView(list);fragmentView=scroll;refresh();return scroll;}
    private void row(String key,String fa,String en,boolean fallback){SharedPreferences p=NiagramXfConfig.global();TextCheckCell r=new TextCheckCell(list.getContext());r.setTextAndCheck(tr(fa,en),p.getBoolean(key,fallback),true);list.addView(r);r.setOnClickListener(v->{if(!live())return;p.edit().putBoolean(key,!p.getBoolean(key,fallback)).apply();refresh();});}
    private void refresh(){list.removeAllViews();row("ChatMenuItemBoostGroup","تقویت گروه یا کانال","Boost group or channel",true);row("ChatMenuItemLinkedChat","گفتگوی مرتبطِ مجاز","Eligible linked discussion",true);row("ChatMenuItemToBeginning","رفتن به ابتدای گفتگو","Go to beginning",true);row("ChatMenuItemGoToMessage","رفتن به شناسهٔ پیام","Go to message ID",false);row("ChatMenuItemHideTitle","پنهان یا آشکارکردن عنوان","Toggle chat title",false);row("ChatMenuItemViewDeleted","بایگانی حذف‌های همین گفتگو","This chat deleted archive",false);row("ChatMenuItemDeleteOwnMessages","حذف پیام‌های خودم در گروه","Delete my own group messages",false);row("ChatMenuItemClearDeleted","پاک‌کردن بایگانی همین گفتگو","Clear this chat archive",false);TextInfoPrivacyCell info=new TextInfoPrivacyCell(list.getContext());info.setText(tr("نمایش و پاک‌سازی بایگانی، نسخه‌های محلی پیام‌های معمولیِ همان گفتگو را به‌کار می‌برد. پاک‌سازی به تأیید جداگانه نیاز دارد. برای موضوع‌ها و گفتگوی محرمانه این دو میان‌بر نمایش داده نمی‌شوند.","Archive view and clear use this chat's local ordinary-message snapshots. Clearing requires separate confirmation. Those shortcuts are hidden in topics and secret chats."));list.addView(info);}
}
