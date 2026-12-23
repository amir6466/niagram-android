package org.telegram.ui;
import android.content.Context;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;
import org.telegram.ui.Components.*;
import java.util.ArrayList;

/** Per-account/per-UID signed-dialog rules. No network request or read cursor is emitted by this page. */
public final class NiagramGhostExceptionsActivity extends BaseFragment {
    private final long dialog;private NiagramXfMoments.Owner owner;private LinearLayout form;private Adapter adapter;private final ArrayList<Long> dialogs=new ArrayList<>();
    public NiagramGhostExceptionsActivity(){this(0);}public NiagramGhostExceptionsActivity(long dialog){this.dialog=dialog;}
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    private static String label(int type){return type==1?tr("نفرستادن خودکار","Block automatic activity"):type==2?tr("اجازهٔ بومی","Allow native activity"):tr("پیروی از تنظیمات حالت روح","Inherit Ghost settings");}
    @Override public boolean onFragmentCreate(){owner=new NiagramXfMoments.Owner(currentAccount);return owner.live()&&!DialogObject.isEncryptedDialog(dialog)&&super.onFragmentCreate();}
    private boolean live(){return !isFinished&&!isPaused()&&getParentActivity()!=null&&owner!=null&&owner.live();}
    private String title(long id){if(id>0){TLRPC.User user=getMessagesController().getUser(id);if(user!=null)return UserObject.getUserName(user);}else{TLRPC.Chat chat=getMessagesController().getChat(-id);if(chat!=null)return chat.title;}return Long.toString(id);}
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(dialog==0?tr("استثناهای خواندن و تایپ","Read and typing exceptions"):title(dialog));actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();else if(id==1)clearAll();}});actionBar.createMenu().addItem(1,R.drawable.msg_delete).setContentDescription(tr("پاک‌کردن استثناهای همین حساب","Clear this account's exceptions"));
        if(dialog!=0){ScrollView scroll=new ScrollView(context);form=new LinearLayout(context);form.setOrientation(1);form.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));scroll.addView(form);fragmentView=scroll;refresh();return scroll;}
        RecyclerListView list=new RecyclerListView(context);list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));list.setLayoutManager(new LinearLayoutManager(context));list.setAdapter(adapter=new Adapter(context));list.setOnItemClickListener((v,p)->{if(!live()||p<1||p>dialogs.size())return;NiagramGhostExceptionsActivity page=new NiagramGhostExceptionsActivity(dialogs.get(p-1));page.setCurrentAccount(currentAccount);presentFragment(page);});fragmentView=list;refresh();return list;
    }
    @Override public void onResume(){super.onResume();if(form!=null||adapter!=null)refresh();}
    private String explanation(){return tr("استثناها با خاموش‌بودن کلید اصلی هم می‌توانند فعال بمانند. این سیاست همین کلاینت است، نه تأیید سرور. کنش صریح ارسال رسید، یا ارسال موفق متن/واکنشِ پیوی با خواندن هنگام تعامل، می‌توانند رسید بدهند. رسید قبلی بازنمی‌گردد؛ سکرت و مصرف محتوای زمان‌دار بومی می‌مانند.","Exceptions can remain active when the master is off. This is this client's policy, not server confirmation. The explicit Send receipt action, or successful private text/reaction Read on Interact, can acknowledge messages. Prior receipts cannot be undone; secret and timed-content consumption remain native.");}
    private void refresh(){
        if(owner==null||!owner.live())return;
        if(form!=null){form.removeAllViews();TextSettingsCell read=new TextSettingsCell(form.getContext());read.setTextAndValue(tr("رسید خواندن خودکار","Automatic read receipt"),label(NiagramPrivacy.readException(currentAccount,dialog)),true);read.setOnClickListener(v->choose(true));form.addView(read);TextSettingsCell typing=new TextSettingsCell(form.getContext());typing.setTextAndValue(tr("اعلان تایپ و فعالیت","Typing and activity"),label(NiagramPrivacy.typingException(currentAccount,dialog)),true);typing.setOnClickListener(v->choose(false));form.addView(typing);TextInfoPrivacyCell info=new TextInfoPrivacyCell(form.getContext());info.setText(explanation()+"\n"+tr("سیاست فعلی: رسید ","Current policy: receipt ")+(NiagramPrivacy.hiddenReading(currentAccount,dialog)?tr("خودکار مسدود","automatic blocked"):tr("بومی","native"))+" · "+tr("تایپ ","typing ")+(NiagramPrivacy.hideTyping(currentAccount,dialog)?tr("مسدود","blocked"):tr("بومی","native")));form.addView(info);return;}
        dialogs.clear();dialogs.addAll(NiagramPrivacy.exceptionDialogs(currentAccount));if(adapter!=null)adapter.notifyDataSetChanged();
    }
    private void choose(boolean read){if(!live())return;String[] values={label(0),label(1),label(2)};showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(read?tr("رسید خودکار این گفتگو","This dialog's automatic receipt"):tr("تایپ این گفتگو","This dialog's typing")).setItems(values,(d,index)->{if(!live())return;if(!NiagramPrivacy.setException(currentAccount,dialog,read,index))BulletinFactory.of(this).createErrorBulletin(tr("ذخیره نشد؛ دادهٔ استثناها یا سقف ۱۰۰۰۰ شناسه را بررسی و در صورت نیاز بازنشانی کن.","Not saved; check exception data or the10,000-ID capacity and reset if needed.")).show();refresh();}).create());}
    private void clearAll(){if(!live())return;showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("پاک‌کردن استثناهای همین حساب","Clear this account's exceptions")).setMessage(tr("فقط استثناهای خواندن و تایپِ همین حساب پاک می‌شوند. تنظیمات پایه و حساب‌های دیگر تغییر نمی‌کنند؛ پیام یا رسیدی از سرور حذف نمی‌شود.","Only this account's read and typing exceptions are cleared. Base settings and other accounts stay as they are; no server message or receipt is removed.")).setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.OK),(d,w)->{if(live()){NiagramPrivacy.clearExceptions(currentAccount);refresh();}}).create());}
    private final class Adapter extends RecyclerListView.SelectionAdapter {
        final Context context;Adapter(Context context){this.context=context;}public boolean isEnabled(RecyclerView.ViewHolder holder){return holder.getItemViewType()==1;}public int getItemCount(){return dialogs.size()+1;}public int getItemViewType(int p){return p==0?0:1;}
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent,int type){return new RecyclerListView.Holder(type==0?new TextInfoPrivacyCell(context):new TextDetailCell(context,getResourceProvider(),true,true));}
        public void onBindViewHolder(RecyclerView.ViewHolder holder,int p){if(p==0){((TextInfoPrivacyCell)holder.itemView).setText((NiagramPrivacy.exceptionsValid(currentAccount)?"":tr("دادهٔ استثناها معتبر نیست؛ با دکمهٔ پاک‌کردن بازنشانی کن.\n","Exception data is invalid; clear it to reset.\n"))+explanation()+(dialogs.isEmpty()?"\n"+tr("برای افزودن، در منوی همان گفتگو «حالت روح این گفتگو» را باز کن.","To add a rule, open This chat's Ghost policy in that chat's menu."):""));return;}long id=dialogs.get(p-1);((TextDetailCell)holder.itemView).setTextAndValue(title(id),id+" · "+tr("رسید: ","receipt: ")+label(NiagramPrivacy.readException(currentAccount,id))+" · "+tr("تایپ: ","typing: ")+label(NiagramPrivacy.typingException(currentAccount,id)),p<dialogs.size());}
    }
}
