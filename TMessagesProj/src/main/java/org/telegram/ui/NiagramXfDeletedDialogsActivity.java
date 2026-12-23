package org.telegram.ui;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;

/** Observed metadata only; this list never inserts or reopens a native dialog. */
public final class NiagramXfDeletedDialogsActivity extends BaseFragment {
    private NiagramXfMoments.Owner owner;private LinearLayout list;private long before;private volatile int generation;
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){owner=new NiagramXfMoments.Owner(currentAccount);return owner.live()&&super.onFragmentCreate();}
    private boolean live(){return owner!=null&&owner.live()&&!isFinished&&!isPaused()&&getParentActivity()!=null;}
    @Override public void onFragmentDestroy(){generation++;super.onFragmentDestroy();}
    @Override public View createView(Context context){actionBar.setTitle(tr("مشخصات گفتگوهای حذف‌شده","Deleted-dialog metadata"));actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();}});ScrollView scroll=new ScrollView(context);scroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));list=new LinearLayout(context);list.setOrientation(1);scroll.addView(list);fragmentView=scroll;return scroll;}
    @Override public void onResume(){super.onResume();load(0);}
    private String date(long seconds){return seconds<=0?tr("نامشخص","unknown"):LocaleController.formatDateTime(seconds,true);}
    private void load(long cursor){if(!live())return;int request=++generation;NiagramXfDeletedDialogs.load(owner,cursor,page->{if(!live()||request!=generation)return;before=cursor;list.removeAllViews();TextInfoPrivacyCell info=new TextInfoPrivacyCell(list.getContext());info.setText(tr("فقط مشخصات مشاهده‌شدهٔ گفتگوهای معمولی این حساب نگه داشته می‌شود. موارد واردشده تأییدنشده‌اند. این فهرست گفتگوها را به صفحهٔ اصلی برنمی‌گرداند و شامل متن یا فایل پیام نیست.","Only observed metadata for this account's ordinary dialogs is kept. Imported entries are unverified. This list contains no message text or files and does not restore dialogs to the home screen."));list.addView(info);
        if(page==null){row(tr("خواندن کامل نشد","Read incomplete"),"",null);return;}for(NiagramXfDeletedDialogs.Row row:page.rows){NiagramXfHistoryTransfer.Dialog d=row.metadata;String title=tr("گفتگو ","Dialog ")+d.dialog;String details=(row.imported?tr("واردشده · تأییدنشده","Imported · unverified"):tr("مشاهدهٔ محلی","Local observation"))+"\n"+tr("ثبت: ","Observed: ")+date(d.observed)+"\n"+tr("آخرین پیام: ","Last message: ")+date(d.lastDate)+tr(" · پوشه: "," · Folder: ")+d.folder;row(title,details,null);}
        if(page.rows.isEmpty())row(tr("موردی ثبت نشده است","No metadata recorded"),"",null);if(page.next>0)row(tr("صفحهٔ بعد","Next page"),"",()->load(page.next));if(before>0)row(tr("بازگشت به جدیدترین موارد","Back to newest"),"",()->load(0));row(tr("پاک‌کردن این مشخصات","Clear this metadata"),"",this::clear);
    });}
    private void row(String title,String value,Runnable action){TextDetailCell cell=new TextDetailCell(list.getContext(),getResourceProvider(),true,true);cell.setTextAndValue(title,value,true);list.addView(cell);if(action!=null)cell.setOnClickListener(v->{if(live())action.run();});}
    private void clear(){if(!live())return;showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("پاک‌کردن مشخصات گفتگوها؟","Clear dialog metadata?")).setMessage(tr("فقط مشخصات این فهرست پاک می‌شود.","Only metadata in this list will be removed.")).setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.Delete),(dialog,which)->{if(live())NiagramXfHistory.clear(owner,"dialogs",ok->{if(live())load(0);});}).create());}
}
