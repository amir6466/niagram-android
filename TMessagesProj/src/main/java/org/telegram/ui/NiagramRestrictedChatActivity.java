package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;

/** Text projection of the chosen dialog. No native profile, embedded links, media or forwarding surface. */
public final class NiagramRestrictedChatActivity extends BaseFragment implements NiagramRestrictedSurface {
    private final long dialog;
    private final NiagramRestrictedAccess.Token token;
    private NiagramRestrictedHistoryPager pager;
    private NiagramRestrictedHistoryPager.Cursor cursor;
    private LinearLayout rows;
    private TextView more;
    private boolean end;
    private NiagramRestrictedComposer composer;
    private NiagramRestrictedUi.Watch watch;
    public NiagramRestrictedChatActivity(int account,long dialog){super();setCurrentAccount(account);this.dialog=dialog;token=NiagramRestrictedAccess.capture(account);}
    @Override public boolean ownsRestrictedSession(){return NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.restricted(currentAccount)
            &&NiagramRestrictedAccess.ordinaryDialog(currentAccount,dialog);}
    @Override public boolean onFragmentCreate(){
        if(!ownsRestrictedSession())return false;
        try{pager=new NiagramRestrictedHistoryPager(currentAccount,dialog);}catch(IllegalStateException retired){return false;}
        return super.onFragmentCreate();
    }
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(LocaleController.getString(R.string.NiagramRestrictedChat));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){if(id==-1)finishFragment();}});
        LinearLayout content=new LinearLayout(context);content.setOrientation(LinearLayout.VERTICAL);content.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        ScrollView scroll=new ScrollView(context);rows=new LinearLayout(context);rows.setOrientation(LinearLayout.VERTICAL);scroll.addView(rows);content.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView refresh=label(LocaleController.getString(R.string.NiagramRestrictedRefresh));
        refresh.setOnClickListener(v->{if(ownsRestrictedSession()){pager.cancel();pager=new NiagramRestrictedHistoryPager(currentAccount,dialog);cursor=null;end=false;while(rows.getChildCount()>2)rows.removeViewAt(1);load();}});
        rows.addView(refresh);more=label(LocaleController.getString(R.string.ShowMore));more.setOnClickListener(v->load());rows.addView(more);
        composer=new NiagramRestrictedComposer(context,this,dialog,this::ownsRestrictedSession,text->{
            if(ownsRestrictedSession())rows.addView(label(LocaleController.getString(R.string.NiagramRestrictedSent)+"\n"+text));
        });content.addView(composer,new LinearLayout.LayoutParams(-1,-2));fragmentView=content;load();return content;
    }
    private TextView label(String text){TextView row=new TextView(getParentActivity());row.setText(text);row.setTextSize(16);
        row.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));int pad=AndroidUtilities.dp(16);row.setPadding(pad,pad,pad,pad);return row;}
    private void load(){
        if(end||pager==null||!ownsRestrictedSession()||!pager.valid())return;
        pager.load(cursor,page->{
            if(isFinished||pager==null||!ownsRestrictedSession()||!pager.valid())return;
            if(page==null){more.setText(LocaleController.getString(R.string.NiagramRestrictedRetry));return;}
            for(MessageObject message:page.messages){
                if(!NiagramRestrictedAccess.canPresentOrdinarySaved(currentAccount,message.messageOwner))continue;
                String text=message.messageOwner.message;
                rows.addView(label(text==null||text.isEmpty()?LocaleController.getString(R.string.NiagramRestrictedMedia):text),rows.indexOfChild(more));
            }
            cursor=page.next;end=cursor==null;more.setText(LocaleController.getString(R.string.ShowMore));more.setVisibility(end?View.GONE:View.VISIBLE);
        });
    }
    private void clear(){if(pager!=null)pager.cancel();if(composer!=null)composer.retire();if(rows!=null)rows.removeAllViews();}
    @Override public void onResume(){super.onResume();if(watch!=null)watch.stop();watch=new NiagramRestrictedUi.Watch(this,this::clear);}
    @Override public void onPause(){if(watch!=null)watch.stop();if(composer!=null)composer.retire();super.onPause();}
    @Override public void onFragmentDestroy(){if(watch!=null)watch.stop();clear();pager=null;super.onFragmentDestroy();}
}
