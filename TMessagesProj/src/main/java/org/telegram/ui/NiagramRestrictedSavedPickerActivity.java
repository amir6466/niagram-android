package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.TextCheckCell;

/** Primary-confirmed, text-only selection of canonical Saved IDs. No read receipt or media playback. */
final class NiagramRestrictedSavedPickerActivity extends BaseFragment {
    private final NiagramAppUnlockVerifier.Grant primary;
    private final Set<Integer> selected,seen=new HashSet<>();
    private final Consumer<Set<Integer>> result;
    private LinearLayout rows;
    private TextView more;
    private int offset,request;
    private boolean loading,end;
    NiagramRestrictedSavedPickerActivity(int account,NiagramAppUnlockVerifier.Grant primary,Set<Integer> selected,Consumer<Set<Integer>> result){
        super();setCurrentAccount(account);this.primary=primary;this.selected=new HashSet<>(selected);this.result=result;
    }
    private boolean owns(){return !isFinished&&NiagramRestrictedAccess.validConfirmation(primary)
            &&getParentActivity()!=null&&currentAccount==primary.account&&NiagramRestrictedAccess.mode(currentAccount)==NiagramRestrictedAccess.Mode.FULL;}
    @Override public boolean onFragmentCreate(){return NiagramRestrictedCoverage.ready()&&NiagramRestrictedAccess.validConfirmation(primary)&&super.onFragmentCreate();}
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(LocaleController.getString(R.string.NiagramRestrictedChooseSaved));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){if(id==-1)finishFragment();else if(id==1&&owns()){result.accept(new HashSet<>(selected));finishFragment();}}});
        actionBar.createMenu().addItem(1,R.drawable.ic_ab_done);
        ScrollView scroll=new ScrollView(context);rows=new LinearLayout(context);rows.setOrientation(LinearLayout.VERTICAL);scroll.addView(rows);
        more=new TextView(context);more.setText(LocaleController.getString(R.string.ShowMore));more.setPadding(AndroidUtilities.dp(20),AndroidUtilities.dp(20),0,AndroidUtilities.dp(20));
        more.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));more.setOnClickListener(v->load());rows.addView(more);
        fragmentView=scroll;load();return fragmentView;
    }
    private void load(){
        if(!owns()||loading||end)return;loading=true;
        TLRPC.TL_messages_getHistory req=new TLRPC.TL_messages_getHistory();req.peer=getMessagesController().getInputPeer(primary.owner);req.offset_id=offset;req.limit=50;
        request=getConnectionsManager().sendRequest(req,(response,error)->AndroidUtilities.runOnUIThread(()->{
            loading=false;request=0;if(!owns())return;
            if(!(response instanceof TLRPC.messages_Messages)||error!=null)return;
            TLRPC.messages_Messages history=(TLRPC.messages_Messages)response;
            getMessagesController().putUsers(history.users,false);getMessagesController().putChats(history.chats,false);
            int next=offset;for(TLRPC.Message message:history.messages){
                if(message.id>0&&(next==0||message.id<next))next=message.id;
                if(!ordinary(message)||!seen.add(message.id))continue;
                String label=message.message==null||message.message.isEmpty()?LocaleController.getString(R.string.NiagramRestrictedMedia):message.message;
                if(label.length()>400)label=label.substring(0,400);
                TextCheckCell row=new TextCheckCell(getParentActivity());row.setTextAndCheck(label,selected.contains(message.id),true);
                row.setOnClickListener(v->{if(owns()){if(!selected.remove(message.id)&&selected.size()<NiagramRestrictedPolicy.MAX_IDS)selected.add(message.id);row.setChecked(selected.contains(message.id));}});
                rows.addView(row,rows.indexOfChild(more));
            }
            end=history.messages.size()<50||next==offset;offset=next;more.setVisibility(end?View.GONE:View.VISIBLE);
        }));getConnectionsManager().bindRequestToGuid(request,classGuid);
    }
    private boolean ordinary(TLRPC.Message message){
        return message!=null&&message.id>0&&MessageObject.getDialogId(message)==primary.owner
                &&!(message instanceof TLRPC.TL_message_secret)&&!(message instanceof TLRPC.TL_message_secret_layer72)
                &&!message.noforwards&&!message.niagramMarkedOncePhoto&&!message.niagramMarkedEncryptedCache
                &&message.ttl==0&&message.ttl_period==0&&message.destroyTime==0&&(message.media==null||message.media.ttl_seconds==0);
    }
    @Override public void onResume(){super.onResume();if(!owns()){
        if(rows!=null)rows.removeAllViews();if(parentLayout!=null&&parentLayout.getLastFragment()==this)finishFragment();else removeSelfFromStack();}}
    @Override public void onFragmentDestroy(){if(request!=0)getConnectionsManager().cancelRequest(request,true);super.onFragmentDestroy();}
}
