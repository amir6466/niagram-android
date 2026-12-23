package org.telegram.ui;

import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Adapters.FiltersView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ShareAlert;
import java.util.ArrayList;
import java.util.LinkedHashMap;

/** Original member-media action using native current search/grid/player widgets and a real from_id request. */
public final class NiagramMemberMediaActivity extends BaseFragment {
    private final long dialog, author, owner;
    private final int login;
    private FilteredSearchView media;
    private String query = "";
    private int tab;
    private boolean retired;
    private final ArrayList<TextView> tabs = new ArrayList<>();
    private final LinkedHashMap<String,MessageObject> selected = new LinkedHashMap<>();
    public NiagramMemberMediaActivity(int account,long dialog,long author) {
        setCurrentAccount(account); this.dialog=dialog; this.author=author;
        owner=getUserConfig().getClientUserId(); login=getUserConfig().loginTime;
    }
    private boolean owns() { return !retired && owner>0 && getUserConfig().isClientActivated() && getUserConfig().getClientUserId()==owner
            && getUserConfig().loginTime==login && !SharedConfig.appLocked && !NiagramConfig.accountOff(currentAccount); }
    @Override public boolean onFragmentCreate() { return owns() && dialog<0 && author>0 && getMessagesController().getUser(author)!=null && super.onFragmentCreate(); }
    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        TLRPC.User user=getMessagesController().getUser(author);
        actionBar.setTitle(UserObject.getUserName(user)); actionBar.setSubtitle(LocaleController.getString(R.string.ShowUserMedia));
        actionBar.setAllowOverlayTitle(false);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if(id==-1) { if(!selected.isEmpty()){selected.clear();actionBar.hideActionMode();media.update();}else finishFragment(); }
                else if(id==1 && owns()) {
                    ArrayList<MessageObject> messages=new ArrayList<>(selected.values());
                    for(MessageObject m:messages) if(!m.canForwardMessage() || m.currentAccount!=currentAccount || m.isEphemeral())return;
                    if(!messages.isEmpty()) showDialog(ShareAlert.forNiagramMedia(context,NiagramMemberMediaActivity.this,messages,null));
                } else if(id==2 && owns() && !selected.isEmpty()) openSource(selected.values().iterator().next());
            }
        });
        actionBar.createActionMode().addItemWithWidth(1,R.drawable.msg_forward,AndroidUtilities.dp(54));
        actionBar.createActionMode().addItemWithWidth(2,R.drawable.msg_message,AndroidUtilities.dp(54));
        actionBar.createMenu().addItem(10,R.drawable.ic_ab_search).setIsSearchField(true).setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener(){
            @Override public void onTextChanged(android.widget.EditText field){query=field.getText().toString();reload();}
        }).setSearchFieldHint(LocaleController.getString(R.string.Search));
        FrameLayout root=new FrameLayout(context); root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite)); fragmentView=root;
        HorizontalScrollView scroll=new HorizontalScrollView(context);scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout strip=new LinearLayout(context);strip.setOrientation(LinearLayout.HORIZONTAL);scroll.addView(strip);
        for(int i=0;i<FiltersView.filters.length;i++) {
            final int index=i;TextView title=new TextView(context);title.setGravity(Gravity.CENTER);title.setTextSize(14);
            title.setText(FiltersView.filters[i].getTitle());title.setPadding(AndroidUtilities.dp(16),0,AndroidUtilities.dp(16),0);
            strip.addView(title,LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT,44));tabs.add(title);
            title.setOnClickListener(v->{if(!owns())return;tab=index;selected.clear();actionBar.hideActionMode();reload();});
        }
        root.addView(scroll,LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,44,Gravity.TOP));
        media=new FilteredSearchView(this);media.setNiagramAuthor(author);
        media.setUiCallback(new FilteredSearchView.UiCallback(){
            @Override public void goToMessage(MessageObject message){openSource(message);}
            @Override public boolean actionModeShowing(){return actionBar.isActionModeShowed();}
            @Override public void toggleItemSelection(MessageObject item,View view,int a){
                if(!owns()||item.currentAccount!=currentAccount||item.getDialogId()!=dialog)return;
                String key=item.getDialogId()+":"+item.getId();
                if(selected.containsKey(key))selected.remove(key);else if(selected.size()<100)selected.put(key,item);
                if(selected.isEmpty())actionBar.hideActionMode();else actionBar.showActionMode();media.update();
            }
            @Override public boolean isSelected(FilteredSearchView.MessageHashId key){return selected.containsKey(key.dialogId+":"+key.messageId);}
            @Override public void showActionMode(){if(owns())actionBar.showActionMode();}
            @Override public int getFolderId(){return 0;}
        });
        root.addView(media,LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,LayoutHelper.MATCH_PARENT,Gravity.TOP,0,44,0,0));
        reload();return root;
    }
    private void reload(){
        if(media==null||!owns())return;
        for(int i=0;i<tabs.size();i++){tabs.get(i).setTextColor(Theme.getColor(i==tab?Theme.key_actionBarTabActiveText:Theme.key_windowBackgroundWhiteGrayText));tabs.get(i).setSelected(i==tab);}
        media.search(dialog,0,0,0,FiltersView.filters[tab],false,query,true);
    }
    private void openSource(MessageObject message){
        if(!owns()||message==null||message.currentAccount!=currentAccount||message.getDialogId()!=dialog)return;
        Bundle args=new Bundle();args.putLong("chat_id",-dialog);args.putInt("message_id",message.getId());
        if(!getMessagesController().checkCanOpenChat(args,this))return;
        ChatActivity chat=new ChatActivity(args);chat.setCurrentAccount(currentAccount);presentFragment(chat);
    }
    @Override public void onResume(){super.onResume();if(!owns())finishFragment();}
    @Override public void onFragmentDestroy(){retired=true;if(media!=null)media.retireNiagramAuthor();super.onFragmentDestroy();}
}
