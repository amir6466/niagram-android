package org.telegram.ui;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;

/** Native local-only cleanup choices. Opening or Cancel performs no deletion. */
public final class NiagramXfMomentsCleanerActivity extends BaseFragment {
    private NiagramXfMoments.Owner owner;private LinearLayout list;private TextInfoPrivacyCell status;private volatile int generation;private boolean busy;
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){owner=new NiagramXfMoments.Owner(currentAccount);return owner.live()&&super.onFragmentCreate();}
    private boolean owned(){return owner!=null&&owner.live()&&!isFinished&&getParentActivity()!=null;}
    private boolean live(){return owned()&&!isPaused();}
    @Override public void onFragmentDestroy(){generation++;super.onFragmentDestroy();}
    @Override public View createView(Context context){actionBar.setTitle(tr("پاک‌سازی انتخابی","Selective cleanup"));actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();}});ScrollView scroll=new ScrollView(context);scroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));list=new LinearLayout(context);list.setOrientation(1);scroll.addView(list);fragmentView=scroll;
        option(0,tr("کپی‌های ضمیمهٔ ذخیره‌شده","Saved attachment copies"));option(1,tr("سابقه و مشخصات جدید نیامومنت","New Moments history and dialog metadata"));option(2,tr("پاک‌سازی محافظت‌شدهٔ حافظهٔ تلگرام","Telegram local-cache cleanup (guarded)"));
        TextInfoPrivacyCell info=new TextInfoPrivacyCell(context);info.setText(tr("فقط موارد انتخاب‌شدهٔ همین حساب پاک می‌شوند؛ انتخاب‌کردن به‌تنهایی چیزی را پاک نمی‌کند. سابقه شامل ویرایش‌ها، رسیدها، حضور و مشخصات گفتگوهاست. کپی‌ها مستقل از سابقه‌اند. پاک‌سازی حافظه از همان روش بومی تلگرام استفاده می‌کند و گفتگوهای رمزگذاری‌شده را در حلقهٔ پیام‌ها پاک نمی‌کند؛ اگر پیام در انتظار یا دادهٔ محلی و تجاری تأییدنشده وجود داشته باشد، گزینهٔ حافظه اجرا نمی‌شود؛ ممکن است داده‌های ابری دوباره دریافت شوند. تنظیمات و نشست‌ها پاک نمی‌شوند. آرشیو حذف‌شدهٔ بومی پاک‌سازی جداگانهٔ خود را دارد.","Only the selected data for this account is cleared. Selecting an option performs no deletion. History includes edits, receipts, presence and dialog metadata; attachment copies are independent. Cache cleanup uses Telegram's native method, which excludes encrypted dialogs in its message cleanup. The cache option is skipped while pending or unverified local/business data exists. Cloud data may be downloaded again. Settings and sessions remain. The native deleted-message archive has its own separate cleanup."));list.addView(info);
        row(tr("پاک‌کردن موارد انتخاب‌شده","Clear selected data"),this::confirm);row(tr("بازکردن آرشیو حذف‌شدهٔ بومی","Open native deleted-message archive"),()->{NiagramDeletedMessagesActivity activity=new NiagramDeletedMessagesActivity();activity.setCurrentAccount(currentAccount);presentFragment(activity);});status=new TextInfoPrivacyCell(context);list.addView(status);return scroll;
    }
    private void option(int index,String title){TextCheckCell cell=new TextCheckCell(list.getContext());cell.setTextAndCheck(title,NiagramXfMomentsCleaner.selected(index),true);list.addView(cell);cell.setOnClickListener(v->{if(live()&&!busy){boolean checked=!NiagramXfMomentsCleaner.selected(index);NiagramXfMomentsCleaner.select(index,checked);cell.setChecked(checked);}});}
    private void row(String title,Runnable action){TextSettingsCell cell=new TextSettingsCell(list.getContext());cell.setText(title,true);list.addView(cell);cell.setOnClickListener(v->{if(live()&&!busy)action.run();});}
    private String cacheFailure(String reason){
        if(NiagramXfCacheClearGuard.PENDING.equals(reason))return tr("پاک نشد؛ پیام‌هایی برای ارسال، ویرایش یا تلاش دوباره در انتظارند، یا وضعیت محلی نامشخص دارند.","Kept: messages may still need sending, editing or retrying, or have an unknown local state.");
        if(NiagramXfCacheClearGuard.LOCAL.equals(reason))return tr("پاک نشد؛ دادهٔ محلی، فرم، پاسخ سریع یا دادهٔ پیام رمزگذاری‌شده وجود دارد که بازیابی آن قابل تأیید نیست.","Kept: local, form, quick-reply or encrypted-message data cannot be verified as recoverable.");
        if(NiagramXfCacheClearGuard.UNAVAILABLE.equals(reason))return tr("پاک نشد؛ بررسی امن پیام‌های محلی ممکن نشد.","Kept: local messages could not be checked safely.");
        return tr("کامل نشد","incomplete");
    }
    private void confirm(){if(!live()||busy)return;NiagramXfMomentsCleaner.Plan plan=new NiagramXfMomentsCleaner.Plan(NiagramXfMomentsCleaner.selected(0),NiagramXfMomentsCleaner.selected(1),NiagramXfMomentsCleaner.selected(2));if(!plan.any()){status.setText(tr("ابتدا یک مورد را انتخاب کنید","Select an option first"));return;}
        String scope=(plan.attachments?tr("• کپی‌های ضمیمه\n","• Attachment copies\n"):"")+(plan.history?tr("• سابقه و مشخصات جدید نیامومنت\n","• New Moments history and metadata\n"):"")+(plan.cache?tr("• پاک‌سازی حافظهٔ تلگرام\n","• Guarded Telegram cache cleanup\n"):"");showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("موارد انتخاب‌شده پاک شوند؟","Clear selected data?")).setMessage(scope+tr("این عملیات فقط محلی است و قابل واگرد نیست.","This local cleanup cannot be undone.")).setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.Delete),(dialog,which)->{if(!live()||busy)return;busy=true;int request=++generation;status.setText(tr("در حال پاک‌سازی…","Clearing…"));NiagramXfMomentsCleaner.run(owner,plan,()->owned()&&request==generation,result->{if(!owned()||request!=generation)return;busy=false;String text="";if(plan.attachments)text+=tr("کپی‌ها: ","Copies: ")+(result.attachments?tr("پاک شد","cleared"):tr("کامل نشد؛ مجوز پوشه را بررسی کنید","incomplete; check folder permission"))+"\n";if(plan.history)text+=tr("سابقه: ","History: ")+(result.history?tr("پاک شد","cleared"):tr("کامل نشد","incomplete"))+"\n";if(plan.cache)text+=tr("حافظهٔ تلگرام: ","Telegram cache: ")+(result.cache?tr("پاک‌سازی بومی کامل شد","native cleanup completed"):cacheFailure(result.cacheRefusal));status.setText(text);});}).create());
    }
}
