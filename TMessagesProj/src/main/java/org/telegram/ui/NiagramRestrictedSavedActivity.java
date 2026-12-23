package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;

/** Frozen selected Saved IDs plus text explicitly submitted here. Never loads surrounding self history. */
public final class NiagramRestrictedSavedActivity extends BaseFragment implements NiagramRestrictedSurface {
    private final NiagramRestrictedAccess.Token token;
    private final NiagramRestrictedPolicy policy;
    private NiagramRestrictedSavedPager pager;
    private NiagramRestrictedSavedPager.Cursor cursor;
    private LinearLayout rows;
    private TextView more;
    private boolean end;
    private NiagramRestrictedComposer composer;
    private NiagramRestrictedUi.Watch watch;
    public NiagramRestrictedSavedActivity(int account){super();setCurrentAccount(account);token=NiagramRestrictedAccess.capture(account);policy=NiagramRestrictedAccess.currentPolicy(account);}
    @Override public boolean ownsRestrictedSession(){return policy!=null&&!policy.savedIds().isEmpty()&&NiagramRestrictedAccess.current(token)
            &&NiagramRestrictedAccess.currentPolicy(currentAccount)==policy;}
    @Override public boolean onFragmentCreate(){
        if(!ownsRestrictedSession())return false;
        try{pager=new NiagramRestrictedSavedPager(currentAccount);}catch(IllegalStateException retired){return false;}
        return super.onFragmentCreate();
    }
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(LocaleController.getString(R.string.SavedMessages));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){if(id==-1)finishFragment();}});
        LinearLayout content=new LinearLayout(context);content.setOrientation(LinearLayout.VERTICAL);content.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        ScrollView scroll=new ScrollView(context);rows=new LinearLayout(context);rows.setOrientation(LinearLayout.VERTICAL);scroll.addView(rows);content.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        more=new TextView(context);more.setText(LocaleController.getString(R.string.ShowMore));more.setPadding(AndroidUtilities.dp(20),AndroidUtilities.dp(20),0,AndroidUtilities.dp(20));
        more.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));more.setOnClickListener(v->load());rows.addView(more);
        composer=new NiagramRestrictedComposer(context,this,policy.owner,this::ownsRestrictedSession,text->{
            if(ownsRestrictedSession())rows.addView(label(LocaleController.getString(R.string.NiagramRestrictedSent)+"\n"+text));
        });content.addView(composer,new LinearLayout.LayoutParams(-1,-2));fragmentView=content;load();return content;
    }
    private TextView label(String text){TextView row=new TextView(getParentActivity());row.setText(text);row.setTextSize(16);row.setSaveEnabled(false);
        row.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));int pad=AndroidUtilities.dp(16);row.setPadding(pad,pad,pad,pad);return row;}
    private void load(){
        if(end||pager==null||!ownsRestrictedSession()||!pager.valid())return;
        pager.load(cursor,page->{
            if(isFinished||pager==null||!ownsRestrictedSession()||!pager.valid())return;
            if(page==null){more.setText(LocaleController.getString(R.string.NiagramRestrictedRetry));return;}
            for(MessageObject message:page.messages){
                TextView row=new TextView(getParentActivity());String text=message.messageOwner.message;
                row.setText(text==null||text.isEmpty()?LocaleController.getString(R.string.NiagramRestrictedMedia):text);
                row.setSaveEnabled(false);row.setTextSize(16);row.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                int pad=AndroidUtilities.dp(16);row.setPadding(pad,pad,pad,pad);rows.addView(row,rows.indexOfChild(more));
            }
            cursor=page.next;end=cursor==null;more.setVisibility(end?View.GONE:View.VISIBLE);
        });
    }
    @Override public void onResume(){super.onResume();if(watch!=null)watch.stop();watch=new NiagramRestrictedUi.Watch(this,this::clear);if(pager!=null&&!ownsRestrictedSession()){
        if(rows!=null)rows.removeAllViews();if(parentLayout!=null&&parentLayout.getLastFragment()==this)finishFragment();else removeSelfFromStack();}}
    private void clear(){if(pager!=null)pager.cancel();if(composer!=null)composer.retire();if(rows!=null)rows.removeAllViews();}
    @Override public void onPause(){if(watch!=null)watch.stop();if(composer!=null)composer.retire();super.onPause();}
    @Override public void onFragmentDestroy(){if(watch!=null)watch.stop();clear();pager=null;super.onFragmentDestroy();}
}
