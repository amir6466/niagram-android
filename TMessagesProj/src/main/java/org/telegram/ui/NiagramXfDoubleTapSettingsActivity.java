package org.telegram.ui;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;

public final class NiagramXfDoubleTapSettingsActivity extends BaseFragment {
    private NiagramRestrictedAccess.Token token;private long uid;private int login;private LinearLayout list;
    private static final int[] VALUES={-1,0,1,2,3,4,5,6,7,8,9,10,11};
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    private static String[] labels(){return new String[]{tr("پیش‌فرض بومی","Native default"),tr("غیرفعال","Disabled"),tr("ارسال واکنش بومی","Send native reaction"),tr("منوی پیام و واکنش","Message and reaction menu"),tr("ترجمه","Translate"),tr("پاسخ","Reply"),tr("ذخیره در پیام‌های ذخیره‌شده","Save to Saved Messages"),tr("ویرایشگر بازنشر","Repost editor"),tr("ارسال نسخه بدون نام به همین گفتگو","Send copy without author to this chat"),tr("ویرایش بومی","Native edit"),tr("ترجمه با هوش مصنوعی","Translate with AI"),tr("پنجرهٔ حذف بومی","Native delete dialog"),tr("ارسال رسید تا این پیام","Send receipt through this message")};}
    @Override public boolean onFragmentCreate(){uid=getUserConfig().getClientUserId();login=getUserConfig().loginTime;token=NiagramRestrictedAccess.capture(currentAccount);return uid>0&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi()&&super.onFragmentCreate();}
    private boolean live(){return !isFinished&&!isPaused()&&getParentActivity()!=null&&currentAccount==UserConfig.selectedAccount&&getUserConfig().getClientUserId()==uid&&getUserConfig().loginTime==login&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi();}
    @Override public View createView(Context c){actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(tr("دو بار لمس پیام","Double-tap message"));actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();}});ScrollView scroll=new ScrollView(c);list=new LinearLayout(c);list.setOrientation(1);list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));scroll.addView(list);fragmentView=scroll;refresh();return scroll;}
    private void row(String key,String title){SharedPreferences p=NiagramXfConfig.global();int value=NiagramXfDoubleTap.supported(p.getInt(key,-1)),index=0;for(int i=0;i<VALUES.length;i++)if(VALUES[i]==value)index=i;TextSettingsCell r=new TextSettingsCell(list.getContext());r.setTextAndValue(title,labels()[index],true);list.addView(r);r.setOnClickListener(v->{if(!live())return;showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(title).setItems(labels(),(d,i)->{if(!live())return;SharedPreferences.Editor edit=p.edit();if(VALUES[i]<0)edit.remove(key);else edit.putInt(key,VALUES[i]);edit.apply();refresh();}).create());});}
    private void refresh(){list.removeAllViews();row("DoubleTapAction",tr("پیام ورودی","Incoming message"));row("DoubleTapActionOut",tr("پیام خروجی","Outgoing message"));TextInfoPrivacyCell info=new TextInfoPrivacyCell(list.getContext());info.setText(tr("کنش‌های تازه فقط برای پیام معمولیِ همان گفتگو اجرا می‌شوند و باید در منوی بومی همان پیام مجاز باشند. ویرایش، بازنشر و حذف مسیر تأیید بومی خود را دارند. ارسال رسید، وضعیت خواندن تا پیام لمس‌شده را به سرور اعلام می‌کند و بازگرداندنی نیست.","New actions apply only to ordinary messages in this chat and must be eligible in that message's native menu. Edit, repost and delete retain their native review flow. The receipt action acknowledges messages through the tapped message on the server and cannot be undone."));list.addView(info);}
}
