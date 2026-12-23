package org.telegram.ui;
import android.content.*; import android.view.*; import android.widget.*;
import org.telegram.messenger.*; import org.telegram.ui.ActionBar.*; import org.telegram.ui.Cells.*; import org.telegram.ui.Components.LayoutHelper;
/** Reference avatar card: numeric corner slider, live mock row, unified forum switch. */
public final class NiagramXfAvatarSettingsActivity extends BaseFragment {
    private NiagramRestrictedAccess.Token token; private long uid; private int login;
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){uid=getUserConfig().getClientUserId();login=getUserConfig().loginTime;token=NiagramRestrictedAccess.capture(currentAccount);return uid>0&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi()&&super.onFragmentCreate();}
    private boolean live(){return !isFinished&&!isPaused()&&getParentActivity()!=null&&currentAccount==UserConfig.selectedAccount&&getUserConfig().getClientUserId()==uid&&getUserConfig().loginTime==login&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi();}
    private void changed(){getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces,MessagesController.UPDATE_MASK_ALL);}
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back); actionBar.setTitle(tr("گوشه‌های آواتار","Avatar corners")); actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();}});
        ScrollView scroll=new ScrollView(context);scroll.setFillViewport(true);scroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        LinearLayout outer=new LinearLayout(context);outer.setOrientation(1);outer.setPadding(AndroidUtilities.dp(12),AndroidUtilities.dp(16),AndroidUtilities.dp(12),AndroidUtilities.dp(16));scroll.addView(outer);
        LinearLayout card=new LinearLayout(context);card.setOrientation(1);card.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(16),Theme.getColor(Theme.key_windowBackgroundWhite)));outer.addView(card,new LinearLayout.LayoutParams(-1,-2));
        NiagramXfAvatarCornersPreviewCell preview=new NiagramXfAvatarCornersPreviewCell(context,this::live,this::changed);card.addView(preview,new LinearLayout.LayoutParams(-1,AndroidUtilities.dp(222)));
        TextCheckCell unified=new TextCheckCell(context);unified.setTextAndCheck(tr("گردی یکسان برای آواتارها","Unified corner radius"),NiagramXfAvatarCorners.unified(),false);card.addView(unified);unified.setOnClickListener(v->{if(!live())return;boolean value=!NiagramXfAvatarCorners.unified();NiagramXfConfig.global().edit().putBoolean("singleCornerRadius",value).apply();unified.setChecked(value);preview.invalidate();changed();});
        TextInfoPrivacyCell info=new TextInfoPrivacyCell(context);info.setText(tr("گروه‌های موضوع‌دار از همان شکل آواتار پیام‌های گفتگو استفاده می‌کنند.","Topic groups will use the same avatar shape as chat messages."));outer.addView(info);
        TextSettingsCell reset=new TextSettingsCell(context);reset.setText(tr("بازگشت به گردی پیش‌فرض نیاگرام","Restore Niagram avatar defaults"),false);reset.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(16),Theme.getColor(Theme.key_windowBackgroundWhite)));outer.addView(reset);reset.setOnClickListener(v->{if(!live())return;NiagramXfAvatarCorners.reset();changed();finishFragment();});
        fragmentView=scroll;return scroll;
    }
}
