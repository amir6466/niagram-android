package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;
import org.telegram.ui.Components.*;
import java.util.ArrayList;

/** Separate local observations; this page never changes a Telegram message or user status. */
public final class NiagramXfHistoryActivity extends BaseFragment {
    private final String category;private final long dialog;private final int mid;
    private NiagramXfMoments.Owner owner;private final ArrayList<NiagramXfHistory.Item> items=new ArrayList<>();
    private long next;private int generation;private boolean loading;private Adapter adapter;private EmptyTextProgressView empty;
    public NiagramXfHistoryActivity(String category){this(category,0,0);}
    public NiagramXfHistoryActivity(String category,long dialog,int mid){this.category=category;this.dialog=dialog;this.mid=mid;}
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){owner=new NiagramXfMoments.Owner(currentAccount);return owner.live()&&super.onFragmentCreate();}
    private boolean live(){return !isFinished&&!isPaused()&&getParentActivity()!=null&&owner!=null&&owner.live();}
    private String title(){return category.equals("presence")?tr("آخرین حضور مشاهده‌شده","Observed presence"):category.equals("edits")?tr("نسخه‌های ویرایش‌شده","Edit versions"):category.equals("imported")?tr("سابقهٔ واردشده از فایل","History imported from a file"):tr("زمان مشاهدهٔ رسیدها","Receipt observations");}
    @Override public void onResume(){super.onResume();if(adapter!=null&&live()){loading=false;load(0);}}
    @Override public void onPause(){if(previewPermit!=null)previewPermit.set(false);super.onPause();generation++;loading=false;}
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(title());
        if(dialog==0&&mid==0&&!category.equals("imported"))actionBar.createMenu().addItem(1,R.drawable.msg_delete).setContentDescription(tr("پاک‌کردن سابقهٔ محلی","Clear local history"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();else if(id==1)clear();}});
        FrameLayout frame=new FrameLayout(context);frame.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));fragmentView=frame;
        RecyclerListView list=new RecyclerListView(context);list.setLayoutManager(new LinearLayoutManager(context));adapter=new Adapter(context);list.setAdapter(adapter);list.setOnItemClickListener((view,position)->{if(position==items.size()&&next>0)load(next);else if(position>=0&&position<items.size()&&items.get(position).media!=null)openVersion(items.get(position));});FrameLayout body=frame;if(category.equals("edits")){android.widget.LinearLayout column=new android.widget.LinearLayout(context);column.setOrientation(android.widget.LinearLayout.VERTICAL);TextInfoPrivacyCell info=new TextInfoPrivacyCell(context);info.setText(tr("فقط نسخه‌های مشاهده‌شده ثبت می‌شوند؛ رسانهٔ قدیمی یا گمشده دریافت نمی‌شود. پشتیبان فقط متن و اطلاعات رسانه را دارد. برخی پیش‌نمایش‌ها به نمایشگر محلی نیاز دارند؛ حافظهٔ موقت حداکثر ۲۵۶ مگابایت است.","Observed versions only. Missing and older media is never downloaded. Backups contain text and metadata only. Some previews need a local viewer; temporary cache is limited to 256 MiB."));column.addView(info,new android.widget.LinearLayout.LayoutParams(-1,-2));body=new FrameLayout(context);column.addView(body,new android.widget.LinearLayout.LayoutParams(-1,0,1f));frame.addView(column,LayoutHelper.createFrame(-1,-1));}body.addView(list,LayoutHelper.createFrame(-1,-1));
        empty=new EmptyTextProgressView(context);empty.setText(tr("هنوز رویدادی ثبت نشده است","No events recorded yet"));body.addView(empty,LayoutHelper.createFrame(-1,-1));list.setEmptyView(empty);empty.showProgress();list.post(()->load(0));return frame;
    }
    private void load(long before){if(!live()||loading)return;loading=true;int request=++generation;NiagramXfHistory.load(owner,category,before,dialog,mid,page->{if(!live()||generation!=request)return;loading=false;empty.showTextView();if(page==null){error();return;}if(before==0)items.clear();items.addAll(page.items);next=page.next;adapter.notifyDataSetChanged();});}
    private void error(){BulletinFactory.of(this).createErrorBulletin(LocaleController.getString(R.string.ErrorOccurred)).show();}
    private void clear(){if(!live()||loading)return;showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("پاک‌کردن سابقهٔ محلی","Clear local history")).setMessage(tr("تمام موارد این بخش برای حساب فعلی از این دستگاه پاک می‌شوند. پاک‌سازی کپی ضمیمه‌ها در قوانین ذخیره‌سازی و ضمیمه‌ها انجام می‌شود. پیام‌های تلگرام تغییر نمی‌کنند.","All records in this section for the current account will be removed from this device. Attachment copies have their own cleanup in Saving rules and attachments. Telegram messages remain unchanged.")).setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.Delete),(d,w)->{if(!live())return;loading=true;int request=++generation;NiagramXfHistory.clear(owner,category,ok->{if(!live()||request!=generation)return;loading=false;if(Boolean.TRUE.equals(ok)){items.clear();next=0;adapter.notifyDataSetChanged();empty.showTextView();}else error();});}).create());}
    private java.util.concurrent.atomic.AtomicBoolean previewPermit;
    private String mediaType(NiagramXfEditMedia.Metadata media){
        switch(media.kind){case "photo":return tr("عکس","Photo");case "video":return media.round?tr("ویدئوی گرد","Round video"):tr("ویدئو","Video");case "voice":return tr("پیام صوتی","Voice message");case "audio":return tr("فایل صوتی","Audio file");default:return tr("فایل","Document");}
    }
    private String mediaDetail(NiagramXfEditMedia.View media){
        NiagramXfEditMedia.Metadata m=media.metadata;String result=mediaType(m);
        if(!m.name.isEmpty())result+=" · "+m.name;if(m.bytes>0)result+=" · "+AndroidUtilities.formatFileSize(m.bytes);
        if(m.width>0&&m.height>0)result+=" · "+m.width+"×"+m.height;
        if(m.duration>0)result+=" · "+LocaleController.formatPluralString("Seconds",(int)Math.min(Integer.MAX_VALUE,Math.ceil(m.duration)));
        if(m.spoiler)result+=" · "+tr("اسپویلر","Spoiler");
        return result+"\n"+(media.copyId==null?tr("فقط اطلاعات در دسترس است؛ برای بررسیِ کپیِ در حال ثبت یا ناموجود لمس کنید.","Metadata is available; tap to check whether a local copy has finished or is unavailable."):tr("برای پیش‌نمایش، کپی محلی بررسی می‌شود؛ ممکن است پاک شده یا در دسترس نباشد.","Tap to verify the local copy; it may have been removed or become unavailable."));
    }
    private void unavailableMedia(){BulletinFactory.of(this).createErrorBulletin(tr("این نسخه کپی محلیِ قابل بررسی ندارد؛ دریافت رسانهٔ قدیمی انجام نمی‌شود.","No verified local copy is available for this version. Historical media is not downloaded.")).show();}
    private void openVersion(NiagramXfHistory.Item item){
        if(!live()||loading||item.media==null)return;
        final int request=++generation;loading=true;
        NiagramXfHistory.load(owner,"edits",item.sequence==Long.MAX_VALUE?Long.MAX_VALUE:item.sequence+1,item.dialog,item.messageId,page->{
            if(!live()||generation!=request)return;loading=false;
            NiagramXfHistory.Item current=null;if(page!=null)for(NiagramXfHistory.Item row:page.items)if(row.sequence==item.sequence){current=row;break;}
            if(current==null||current.media==null){unavailableMedia();return;}
            item.media=current.media;item.imported=current.imported;adapter.notifyDataSetChanged();openCachedVersion(item);
        });
    }
    private void openCachedVersion(NiagramXfHistory.Item item){
        if(!live()||loading||item.media==null)return;
        if(item.media.copyId==null||MessagesController.getInstance(currentAccount).isPeerNoForwards(item.dialog)){unavailableMedia();return;}
        if(previewPermit!=null)previewPermit.set(false);final java.util.concurrent.atomic.AtomicBoolean permit=new java.util.concurrent.atomic.AtomicBoolean(true);previewPermit=permit;
        final int request=++generation;final long archiveGeneration=NiagramXfHistory.epoch(owner);loading=true;
        NiagramXfAttachments.findVersion(owner,item.media.copyId,item.media.external,copy->{
            if(!live()||generation!=request||!permit.get())return;
            if(copy==null||!copy.available||copy.dialog!=item.dialog||copy.mid!=item.messageId){loading=false;unavailableMedia();return;}
            NiagramXfAttachments.preparePreview(owner,copy,()->permit.get()&&archiveGeneration==NiagramXfHistory.epoch(owner),preview->{
                if(!live()||generation!=request||!permit.get()){if(preview!=null)preview.discard();return;}loading=false;
                if(preview==null||MessagesController.getInstance(currentAccount).isPeerNoForwards(item.dialog)){if(preview!=null)preview.discard();unavailableMedia();return;}
                NiagramXfEditMedia.Metadata media=item.media.metadata;
                try{
                    if(media.kind.equals("photo")||media.kind.equals("video")){
                        boolean video=media.kind.equals("video");int duration=media.duration<=Integer.MAX_VALUE?(int)media.duration:0;
                        int width=media.width<=16384?media.width:0,height=media.height<=16384?media.height:0;
                        ArrayList<Object> photos=new ArrayList<>();photos.add(new MediaController.PhotoEntry(0,item.messageId,0,preview.file.getAbsolutePath(),video?duration:0,video,width,height,copy.bytes));
                        PhotoViewer viewer=PhotoViewer.getInstance();viewer.setParentActivity(getParentActivity(),getResourceProvider());
                        if(!live()||!preview.live()||generation!=request||MessagesController.getInstance(currentAccount).isPeerNoForwards(item.dialog)){preview.discard();return;}preview.retain();
                        boolean opened=viewer.openPhotoForSelect(photos,0,PhotoViewer.SELECT_TYPE_NO_SELECT,false,new PhotoViewer.EmptyPhotoViewerProvider(){
                            @Override public boolean allowCaption(){return false;}
                            @Override public boolean allowSendingSubmenu(){return false;}
                            @Override public void willHidePhotoViewer(){preview.discard();}
                        },null);
                        if(!opened){preview.discard();unavailableMedia();}
                    }else{
                        if(!live()||!preview.live()||generation!=request){preview.discard();return;}
                        preview.retain();String name=media.name.isEmpty()?copy.name:media.name;
                        if(!AndroidUtilities.openForView(preview.file,name,media.mime.isEmpty()?copy.mime:media.mime,getParentActivity(),getResourceProvider(),true)){preview.discard();unavailableMedia();}
                    }
                }catch(RuntimeException unavailable){preview.discard();unavailableMedia();}
            });
        });
    }

    private String date(long seconds){return seconds>0?LocaleController.formatDateAudio(seconds,false):tr("نامشخص","Unknown");}
    private String presenceDate(long seconds){if(seconds<=0)return date(seconds);if(!owner.preferences().getBoolean("RelativeLastSeen",false))return date(seconds);long age=Math.max(0,System.currentTimeMillis()/1000-seconds);return age<60?tr("کمتر از یک دقیقه پیش","Less than a minute ago"):age<3600?(age/60)+tr(" دقیقه پیش"," minutes ago"):age<86400?(age/3600)+tr(" ساعت پیش"," hours ago"):date(seconds);}
    private final class Adapter extends RecyclerListView.SelectionAdapter {
        private final Context context;Adapter(Context context){this.context=context;}
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder){int p=holder.getAdapterPosition();return !loading&&(holder.getItemViewType()==1||p>=0&&p<items.size()&&items.get(p).media!=null);}
        @Override public int getItemCount(){return items.size()+(next>0?1:0);}
        @Override public int getItemViewType(int position){return position==items.size()?1:0;}
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent,int type){return new RecyclerListView.Holder(type==1?new TextSettingsCell(context):new TextDetailCell(context,getResourceProvider(),true,true));}
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder,int position){if(holder.getItemViewType()==1){((TextSettingsCell)holder.itemView).setText(tr("بیشتر","More"),false);return;}NiagramXfHistory.Item item=items.get(position);String body,detail;
            if(item.kind.equals("presence")){body=tr("کاربر ","User ")+item.peer;detail=tr("آخرین آفلاین اعلام‌شده: ","Last reported offline: ")+presenceDate(item.sourceDate)+"\n"+tr("آنلاین مشاهده شد: ","Online observed: ")+presenceDate(item.onlineObservedAt);}
            else if(item.kind.equals("edit")){body=item.text.length()==0?(item.media==null?tr("[متن خالی]","[Empty text]"):mediaType(item.media.metadata)):item.text;detail=(item.sourceDate>0?tr("زمان ویرایش سرور: ","Server edit time: ")+date(item.sourceDate):tr("نسخهٔ اصلی مشاهده‌شده؛ زمان ویرایش نامشخص","Observed original version; edit time unknown"))+"\n"+tr("مشاهده در این دستگاه: ","Observed on this device: ")+date(item.observedAt)+" · "+item.dialog+"/"+item.messageId;if(item.media!=null)detail+="\n"+mediaDetail(item.media);}
            else if(item.kind.equals("deleted")){body=item.text.length()==0?tr("[متن خالی یا ضمیمهٔ قدیمی]","[Empty text or historical attachment]"):item.text;detail=tr("متنِ آرشیو حذف‌شده؛ زمان ثبت در آرشیو: ","Deleted archive text; archive capture time: ")+date(item.observedAt)+" · "+item.dialog+"/"+item.messageId;}
            else{body=item.kind.equals("contents_read")?tr("رسید مشاهدهٔ محتوا","Content receipt"):tr("رسید خوانده‌شدن پیام","Message read receipt");detail=tr("مشاهده در این دستگاه: ","Observed on this device: ")+date(item.observedAt)+" · "+item.dialog+"/"+item.messageId;}
            if(item.imported)detail=tr("واردشده از فایل؛ تأییدنشده","Imported from a file; unverified")+"\n"+detail;((TextDetailCell)holder.itemView).setTextAndValue(body,detail,position+1<items.size());}
    }
}
