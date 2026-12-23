package org.telegram.ui;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;

/** Nine linked native presentation groups sharing the donor's seventeen-bit mask. */
public final class NiagramXfTrendingSettingsActivity extends BaseFragment {
    private NiagramXfMoments.Owner owner;private LinearLayout list;
    private static final String[][] LABELS={{"پیشنهاد استیکر","Featured stickers"},{"پیشنهاد گیف","Featured GIFs"},{"پیشنهاد ایموجی","Featured emojis"},{"یادآوری‌ها و پیشنهاد پرمیوم","Premium suggestions and reminders"},{"یادآوری تولد مخاطب","Contact birthday hint"},{"پیشنهاد و میانبر برچسب ایموجی","Emoji tag suggestions and shortcuts"},{"گزینه‌های ارسال به‌عنوان با نیاز به پرمیوم","Premium-required send-as suggestions"},{"پیشنهاد اشتراک شماره","Phone sharing prompt"},{"نمایش هدیه و پیشنهاد عناصر پولی","Gifts and paid-element suggestions"}};
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){owner=new NiagramXfMoments.Owner(currentAccount);return owner.live()&&super.onFragmentCreate();}
    private boolean live(){return owner!=null&&owner.live()&&!isPaused()&&!isFinished&&getParentActivity()!=null;}
    @Override public View createView(Context context){actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(tr("پنهان‌کردن پیشنهادها","Hide promoted sections"));actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();}});ScrollView scroll=new ScrollView(context);list=new LinearLayout(context);list.setOrientation(1);list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));scroll.addView(list);fragmentView=scroll;refresh();return scroll;}
    @Override public void onResume(){super.onResume();if(list!=null)refresh();}
    private void refresh(){list.removeAllViews();HeaderCell header=new HeaderCell(list.getContext());header.setText(tr("گروه‌های غیرفعال: ","Disabled groups: ")+NiagramXfTrending.activeGroups()+"/9");list.addView(header);int mask=NiagramXfTrending.mask();for(int i=0;i<LABELS.length;i++){final int group=i;TextCheckCell cell=new TextCheckCell(list.getContext());cell.setTextAndCheck(tr(LABELS[i][0],LABELS[i][1]),NiagramXfTrending.active(mask,i),true);list.addView(cell);cell.setOnClickListener(v->{if(!live())return;NiagramXfTrending.toggle(group);changed();refresh();});}TextInfoPrivacyCell info=new TextInfoPrivacyCell(list.getContext());info.setText(tr("فقط نمایش و بارگذاری پیشنهادهای بومی تغییر می‌کند؛ هدیه، واکنش، مخاطب یا حق پرمیوم حذف یا ایجاد نمی‌شود. گزینه‌های نمایش تکی قبلی نیز معتبرند. بعضی بخش‌های بازشده را برای اعمال دوباره باز کن. پیش‌فرض نیاگرام حفظ شده است؛ اهداکننده سه گروه را از ابتدا خاموش می‌کرد.","Only native presentation and suggestion loading change. No gift, reaction, contact or Premium entitlement is removed or granted. Previous individual visibility settings still apply. Reopen an existing section to refresh it. Niagram's defaults are preserved; the donor initially disabled three groups."));list.addView(info);TextSettingsCell reset=new TextSettingsCell(list.getContext());reset.setText(tr("بازگشت به نمایش پیش‌فرض نیاگرام","Restore Niagram's native defaults"),false);list.addView(reset);reset.setOnClickListener(v->{if(!live())return;NiagramXfTrending.reset();changed();refresh();});}
    private void changed(){getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces,MessagesController.UPDATE_MASK_ALL);}
}
