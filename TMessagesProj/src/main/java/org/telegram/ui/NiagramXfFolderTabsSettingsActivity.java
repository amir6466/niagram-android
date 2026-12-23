package org.telegram.ui;
import android.content.Context;import android.view.View;import android.widget.*;
import org.telegram.messenger.*;import org.telegram.ui.ActionBar.*;import org.telegram.ui.Cells.*;
/** Native themed choice page; null preference preserves102's independent per-folder icons. */
public final class NiagramXfFolderTabsSettingsActivity extends BaseFragment {
 private NiagramRestrictedAccess.Token token;private long uid;private int login;
 private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
 @Override public boolean onFragmentCreate(){uid=getUserConfig().getClientUserId();login=getUserConfig().loginTime;token=NiagramRestrictedAccess.capture(currentAccount);return uid>0&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi()&&super.onFragmentCreate();}
 private boolean live(){return !isFinished&&!isPaused()&&getParentActivity()!=null&&currentAccount==UserConfig.selectedAccount&&getUserConfig().getClientUserId()==uid&&getUserConfig().loginTime==login&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi();}
 @Override public View createView(Context context){
  actionBar.setTitle(tr("نمایش روی تب‌های پوشه","Show on folder tabs"));actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();}});
  ScrollView scroll=new ScrollView(context);scroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));LinearLayout rows=new LinearLayout(context);rows.setOrientation(1);scroll.addView(rows);
  String[] names={tr("تنظیمات فعلی نیاگرام","Current Niagram settings"),tr("عنوان‌ها","Titles"),tr("آیکون‌ها","Icons"),tr("عنوان و آیکون","Titles and icons")};
  TextCheckCell[] choices=new TextCheckCell[4];for(int i=0;i<4;i++){final int mode=i-1;TextCheckCell cell=choices[i]=new TextCheckCell(context);cell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));cell.setTextAndCheck(names[i],org.telegram.ui.Components.NiagramXfFolderTabContent.mode()==mode,i<3);rows.addView(cell);cell.setOnClickListener(v->{if(!live())return;android.content.SharedPreferences.Editor edit=NiagramXfConfig.global().edit();if(mode<0)edit.remove("TabsTitleType");else edit.putInt("TabsTitleType",mode);edit.apply();for(int k=0;k<4;k++)choices[k].setChecked(k-1==mode);getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUpdated);});}
  TextInfoPrivacyCell info=new TextInfoPrivacyCell(context);info.setText(tr("آیکون اختصاصی هر پوشه حفظ می‌شود. بدون آیکون اختصاصی، شکل از نوع پوشه انتخاب می‌شود. عنوان اصلی پوشه تغییر نمی‌کند.","Per-folder custom icons are retained. Other icons follow the folder's filters. The original folder title is unchanged."));rows.addView(info);fragmentView=scroll;return scroll;
 }
}
