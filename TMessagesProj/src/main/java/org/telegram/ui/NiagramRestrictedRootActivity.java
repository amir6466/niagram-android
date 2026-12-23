package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.*;

/** Dedicated restricted entry: no drawer, accounts, contacts, global search, profile or cached previews. */
public final class NiagramRestrictedRootActivity extends BaseFragment implements NiagramRestrictedSurface {
    private final NiagramRestrictedAccess.Token token;
    private final NiagramRestrictedPolicy policy;
    private LinearLayout rows;
    private NiagramRestrictedUi.Watch watch;
    public NiagramRestrictedRootActivity(int account){
        super();setCurrentAccount(account);token=NiagramRestrictedAccess.capture(account);policy=NiagramRestrictedAccess.currentPolicy(account);
    }
    @Override public boolean ownsRestrictedSession(){return policy!=null&&NiagramRestrictedAccess.current(token)
            &&NiagramRestrictedAccess.currentPolicy(currentAccount)==policy;}
    @Override public boolean onFragmentCreate(){return ownsRestrictedSession()&&super.onFragmentCreate();}
    @Override public View createView(Context context){
        actionBar.setTitle(LocaleController.getString(R.string.NiagramRestrictedRoot));
        ScrollView scroll=new ScrollView(context);scroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        rows=new LinearLayout(context);rows.setOrientation(LinearLayout.VERTICAL);scroll.addView(rows);
        fragmentView=scroll;rebuild();return scroll;
    }
    private void row(String label,Runnable action){
        TextView view=new TextView(getParentActivity());view.setText(label);view.setTextSize(17);
        int pad=AndroidUtilities.dp(20);view.setPadding(pad,pad,pad,pad);
        view.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        if(action!=null)view.setOnClickListener(v->{if(ownsRestrictedSession())action.run();});rows.addView(view);
    }
    private void rebuild(){
        if(rows==null)return;rows.removeAllViews();if(!ownsRestrictedSession())return;
        row(LocaleController.getString(R.string.NiagramRestrictedScope),null);
        for(long dialog:policy.dialogs()){
            if(!NiagramRestrictedAccess.ordinaryDialog(currentAccount,dialog))continue;
            String title;
            if(dialog>0){TLRPC.User user=getMessagesController().getUser(dialog);title=user==null?Long.toString(dialog):UserObject.getUserName(user);}
            else {TLRPC.Chat chat=getMessagesController().getChat(-dialog);title=chat==null?Long.toString(dialog):chat.title;}
            row(title,()->presentFragment(new NiagramRestrictedChatActivity(currentAccount,dialog)));
        }
        if(!policy.savedIds().isEmpty())row(LocaleController.getString(R.string.SavedMessages),()->presentFragment(new NiagramRestrictedSavedActivity(currentAccount)));
        row(LocaleController.getString(R.string.NiagramRestrictedUnlockFull),()->{
            if(getParentActivity() instanceof LaunchActivity)((LaunchActivity)getParentActivity()).showPasscodeActivity(true,false,-1,-1,null,null);
        });
    }
    @Override public void onResume(){super.onResume();rebuild();if(watch!=null)watch.stop();watch=new NiagramRestrictedUi.Watch(this,()->{if(rows!=null)rows.removeAllViews();});}
    @Override public void onPause(){if(watch!=null)watch.stop();super.onPause();}
    @Override public void onFragmentDestroy(){if(watch!=null)watch.stop();if(rows!=null)rows.removeAllViews();super.onFragmentDestroy();}
}
