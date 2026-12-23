package org.telegram.ui;

import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.*;

/** Explicit current-chat controls. Leaving this foreground screen stops its original job. */
public final class NiagramReactionsActivity extends BaseFragment {
    private final long dialog;private final int topic;private final String title;private final boolean readOnly;
    private NiagramReactionScope scope;private NiagramReactionJob job;
    private volatile boolean foreground=true,destroyed;private TextView status,start,stop,older,quickLabel;
    private EditText from,to;private RadioButton entire,range;private LinearLayout results;private AlertDialog confirmation;
    private final Runnable heartbeat=new Runnable(){public void run(){if(destroyed)return;if(foreground&&scope!=null&&!scope.current()){retire();if(results!=null)results.removeAllViews();if(older!=null)older.setVisibility(View.GONE);if(status!=null)status.setText(t(R.string.NiagramReactionsStale));updateButtons();}else updateButtons();AndroidUtilities.runOnUIThread(this,250);}};
    public NiagramReactionsActivity(int account,long dialog,int topic,String title,boolean readOnly){setCurrentAccount(account);this.dialog=dialog;this.topic=topic;this.title=title==null?"":title;this.readOnly=readOnly;}
    private static String t(int id){return LocaleController.getString(id);}
    private boolean current(){return !destroyed&&!isFinished&&foreground&&scope!=null&&scope.current();}
    @Override public boolean onFragmentCreate(){
        if(!super.onFragmentCreate()||!NiagramReactionScope.available(currentAccount,dialog,topic))return false;
        scope=new NiagramReactionScope(currentAccount,dialog,topic,()->!destroyed&&!isFinished&&foreground&&getParentActivity()!=null&&parentLayout!=null&&parentLayout.getLastFragment()==this);
        AndroidUtilities.runOnUIThread(heartbeat,250);return true;
    }
    private TextView text(Context context,int size){TextView v=new TextView(context);v.setTextSize(size);v.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));int p=AndroidUtilities.dp(10);v.setPadding(0,p,0,p);return v;}
    private TextView button(LinearLayout parent,int label,Runnable click){TextView v=text(parent.getContext(),16);v.setText(t(label));v.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlueText));v.setGravity(android.view.Gravity.CENTER);v.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector),2));v.setOnClickListener(w->click.run());parent.addView(v,-1,AndroidUtilities.dp(52));return v;}
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(t(readOnly?R.string.NiagramReactionsMine:R.string.NiagramReactionsBulk));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1){retire();finishFragment();}}});
        ScrollView scroll=new ScrollView(context);scroll.setFillViewport(true);scroll.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        LinearLayout body=new LinearLayout(context);body.setOrientation(LinearLayout.VERTICAL);int p=AndroidUtilities.dp(16);body.setPadding(p,p,p,p);scroll.addView(body);
        TextView help=text(context,14);help.setText(t(readOnly?R.string.NiagramReactionsMineHelp:R.string.NiagramReactionsHelp));body.addView(help,-1,-2);
        TextView peer=text(context,16);peer.setText(LocaleController.formatString("NiagramReactionsOrigin",R.string.NiagramReactionsOrigin,UserObject.getUserName(getUserConfig().getCurrentUser()),title,topic));body.addView(peer,-1,-2);
        quickLabel=text(context,16);body.addView(quickLabel,-1,-2);showQuick();
        RadioGroup modes=new RadioGroup(context);entire=new RadioButton(context);range=new RadioButton(context);entire.setId(View.generateViewId());range.setId(View.generateViewId());entire.setText(t(R.string.NiagramReactionsEntire));range.setText(t(R.string.NiagramReactionsRange));entire.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));range.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));modes.addView(entire);modes.addView(range);entire.setChecked(true);body.addView(modes,-1,-2);
        from=new EditText(context);to=new EditText(context);
        for(EditText v:new EditText[]{from,to}){v.setInputType(InputType.TYPE_CLASS_NUMBER);v.setSingleLine(true);v.setTextDirection(View.TEXT_DIRECTION_LTR);v.setSaveEnabled(false);v.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));v.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteHintText));body.addView(v,-1,AndroidUtilities.dp(52));}
        from.setHint(t(R.string.NiagramReactionsFrom));to.setHint(t(R.string.NiagramReactionsTo));
        modes.setOnCheckedChangeListener((g,id)->{from.setEnabled(range.isChecked());to.setEnabled(range.isChecked());});from.setEnabled(false);to.setEnabled(false);
        start=button(body,readOnly?R.string.NiagramReactionsScan:R.string.NiagramReactionsStart,this::begin);
        stop=button(body,R.string.NiagramReactionsStop,()->{if(job!=null)job.cancel();});
        status=text(context,15);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);status.setText(t(R.string.NiagramReactionsReady));body.addView(status,-1,-2);
        results=new LinearLayout(context);results.setOrientation(LinearLayout.VERTICAL);body.addView(results,-1,-2);
        older=button(body,R.string.NiagramReactionsOlder,()->{if(current()&&job!=null)job.older();});older.setVisibility(View.GONE);
        fragmentView=scroll;updateButtons();return fragmentView;
    }
    private void showQuick(){if(quickLabel==null)return;String q=MediaDataController.getInstance(currentAccount).getDoubleTapReaction();quickLabel.setVisibility(readOnly?View.GONE:View.VISIBLE);quickLabel.setText(LocaleController.formatString("NiagramReactionsQuick",R.string.NiagramReactionsQuick,q==null?t(R.string.NiagramReactionsUnavailable):q));}
    private void updateButtons(){if(start==null)return;boolean busy=job!=null&&job.running();start.setEnabled(current()&&!busy);start.setAlpha(start.isEnabled()?1f:.45f);stop.setEnabled(busy);entire.setEnabled(!busy);range.setEnabled(!busy);from.setEnabled(!busy&&range.isChecked());to.setEnabled(!busy&&range.isChecked());}
    private void begin(){
        if(!current()||job!=null&&job.running())return;showQuick();final int lower,upper;
        try{lower=range.isChecked()?Integer.parseInt(from.getText().toString().trim()):1;upper=range.isChecked()?Integer.parseInt(to.getText().toString().trim()):Integer.MAX_VALUE;if(lower<=0||upper<lower)throw new NumberFormatException();}
        catch(NumberFormatException invalid){status.setText(t(R.string.NiagramReactionsBadRange));return;}
        NiagramReactionJob.NativeHost host=new NiagramReactionJob.NativeHost(scope);
        if(!readOnly&&!host.canSend()){status.setText(t(R.string.NiagramReactionsUnavailable));return;}
        final String selected=host.quick();
        Runnable run=()->{
            if(!current()||job!=null&&job.running()||!readOnly&&(!java.util.Objects.equals(selected,host.quick())||!host.canSend()))return;
            if(job!=null)job.cancel();results.removeAllViews();older.setVisibility(View.GONE);
            job=new NiagramReactionJob(host,readOnly,lower,upper,this::progress);job.start();updateButtons();
        };
        if(readOnly){run.run();return;}
        AlertDialog.Builder b=new AlertDialog.Builder(getParentActivity());b.setTitle(t(R.string.NiagramReactionsBulk));
        b.setMessage(LocaleController.formatString("NiagramReactionsConfirm",R.string.NiagramReactionsConfirm,title,selected,range.isChecked()?lower+" … "+upper:t(R.string.NiagramReactionsEntire)));
        b.setNegativeButton(t(R.string.Cancel),(d,w)->{});b.setPositiveButton(t(R.string.NiagramReactionsStart),(d,w)->run.run());confirmation=b.create();showDialog(confirmation);
    }
    private void progress(NiagramReactionJob.Progress value){
        if(destroyed||status==null)return;
        if(!current()){status.setText(t(foreground?R.string.NiagramReactionsStale:R.string.NiagramReactionsStopped));updateButtons();return;}
        int state="DONE".equals(value.state)?R.string.NiagramReactionsDone:"RUNNING".equals(value.state)?R.string.NiagramReactionsRunning:"PAGE".equals(value.state)?R.string.NiagramReactionsPage:R.string.NiagramReactionsStopped;
        status.setText(t(state)+"\n"+LocaleController.formatString("NiagramReactionsProgress",R.string.NiagramReactionsProgress,value.scanned,value.added,value.already,value.skipped,value.unknown,value.oldest,value.newest)
                +(value.reason.isEmpty()?"":"\n"+reason(value.reason)));
        older.setVisibility(value.older?View.VISIBLE:View.GONE);
        if(readOnly){results.removeAllViews();for(NiagramReactionJob.Row row:value.rows){TextView v=text(results.getContext(),15);v.setText(LocaleController.formatString("NiagramReactionsRow",R.string.NiagramReactionsRow,row.id,java.util.Arrays.toString(row.reactions.toArray()),LocaleController.formatDateChat(row.date),LocaleController.formatDateChat(row.verifiedAt)));v.setOnClickListener(w->open(row.id));results.addView(v,-1,-2);}}
        updateButtons();
    }
    private String reason(String value){if("flood_wait".equals(value))return t(R.string.NiagramReactionsFlood);if("cancelled".equals(value))return t(R.string.NiagramReactionsCancelled);if("scope_or_quick_changed".equals(value))return t(R.string.NiagramReactionsStale);return t(R.string.NiagramReactionsError);}
    private void open(int mid){
        if(!current()||mid<=0)return;retire();Bundle args=new Bundle();if(dialog>0)args.putLong("user_id",dialog);else args.putLong("chat_id",-dialog);args.putInt("message_id",mid);if(topic>0)args.putLong("topic_id",topic);presentFragment(new ChatActivity(args));
    }
    private void retire(){if(job!=null)job.cancel();if(confirmation!=null){confirmation.dismiss();confirmation=null;}}
    @Override public void onPause(){foreground=false;retire();super.onPause();}
    @Override public void onResume(){super.onResume();foreground=true;showQuick();updateButtons();}
    @Override public boolean onBackPressed(boolean invoked){if(invoked)retire();return true;}
    @Override public void onFragmentDestroy(){foreground=false;destroyed=true;retire();AndroidUtilities.cancelRunOnUIThread(heartbeat);super.onFragmentDestroy();}
}
