package org.telegram.ui;

import android.content.Context;
import android.graphics.PorterDuff;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.*;
import java.util.ArrayList;

/** BGram v7: native message previews, local text/caption edit, link removal and recipient sheet. */
public final class NiagramRepostActivity extends BaseFragment {
    private final NiagramRepostDraft draft;
    private RecyclerListView list;
    private Adapter adapter;
    private EditTextEmoji editor;
    private int selected;
    public NiagramRepostActivity(int account,ArrayList<MessageObject> messages){setCurrentAccount(account);draft=new NiagramRepostDraft(account,messages);}
    private boolean owns(){return !isFinished&&getParentActivity()!=null&&draft.owns();}
    private boolean saveEditor(){if(editor==null||!draft.editable(selected))return true;CharSequence[] text={editor.getEditText().getText()};
        ArrayList<TLRPC.MessageEntity> entities=getMediaDataController().getEntities(text,true);return draft.replace(selected,text[0].toString(),entities);}
    private void select(int index){if(!owns()||index<0||index>=draft.size()||!saveEditor())return;selected=index;bindEditor();adapter.notifyDataSetChanged();}
    private void bindEditor(){MessageObject message=draft.get(selected);editor.setVisibility(draft.editable(selected)?View.VISIBLE:View.INVISIBLE);
        // Apply native entities to a separate TL copy: native span preparation may normalize mention lengths.
        CharSequence text=ChatActivityEnterView.applyMessageEntities(message.messageOwner.entities,message.messageOwner.message,editor.getEditText().getPaint().getFontMetricsInt());
        editor.getEditText().setText(text);editor.getEditText().setSelection(editor.getEditText().length());}
    private void send(){if(!owns()||!saveEditor())return;
        editor.hidePopup(false);AndroidUtilities.hideKeyboard(editor.getEditText());
        ShareAlert alert=ShareAlert.forNiagramRepost(getParentActivity(),this,draft.messages(),draft::owns,getResourceProvider());
        showDialog(alert);
    }
    private void removeLinks(){if(!owns())return;android.text.Editable text=editor.getEditText().getText();
        for(android.text.style.URLSpan span:text.getSpans(0,text.length(),android.text.style.URLSpan.class))text.removeSpan(span);
        java.util.regex.Matcher links=android.util.Patterns.WEB_URL.matcher(text.toString());ArrayList<int[]> ranges=new ArrayList<>();while(links.find())ranges.add(new int[]{links.start(),links.end()});
        java.util.regex.Matcher mentions=java.util.regex.Pattern.compile("(?<![\\p{L}\\p{N}_])@[A-Za-z0-9_]+").matcher(text.toString());while(mentions.find())ranges.add(new int[]{mentions.start(),mentions.end()});
        ranges.sort((a,b)->Integer.compare(b[0],a[0]));int previous=text.length();for(int[] range:ranges)if(range[1]<=previous){text.delete(range[0],range[1]);previous=range[0];}}
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(LocaleController.getString(R.string.BiftorProForward));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){if(id==-1)finishFragment();else if(id==1)removeLinks();else if(id==2&&owns()&&draft.remove(selected)){selected=Math.min(selected,draft.size()-1);bindEditor();adapter.notifyDataSetChanged();}}});
        actionBar.createMenu().addItem(1,R.drawable.msg_link).setContentDescription(LocaleController.getString(R.string.BiftorProForwardDeleteUrl));
        if(draft.size()>1)actionBar.createMenu().addItem(2,R.drawable.msg_delete);
        SizeNotifierFrameLayout root=new SizeNotifierFrameLayout(context,parentLayout){
            int bottom,inputHeight;
            @Override protected void onMeasure(int ws,int hs){
                int w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);setMeasuredDimension(w,h);
                bottom=editor!=null&&measureKeyboardHeight()<=AndroidUtilities.dp(20)&&!AndroidUtilities.isInMultiwindow&&!AndroidUtilities.isTablet()?editor.getEmojiPadding():0;
                if(editor!=null){editor.measure(MeasureSpec.makeMeasureSpec(Math.max(1,w-AndroidUtilities.dp(56)),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.max(AndroidUtilities.dp(48),h/2),MeasureSpec.AT_MOST));inputHeight=Math.max(AndroidUtilities.dp(56),editor.getMeasuredHeight());}
                for(int i=0;i<getChildCount();i++){View child=getChildAt(i);if(child==editor||child.getVisibility()==GONE)continue;
                    if(child==list)child.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.max(1,h-bottom-inputHeight),MeasureSpec.EXACTLY));
                    else if(editor!=null&&editor.isPopupView(child))child.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.max(1,child.getLayoutParams().height),MeasureSpec.EXACTLY));
                    else child.measure(MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(56),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(56),MeasureSpec.EXACTLY));
                }
            }
            @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
                int w=r-l,h=b-t;setBottomClip(bottom);
                for(int i=0;i<getChildCount();i++){View child=getChildAt(i);if(child.getVisibility()==GONE)continue;
                    int x=0,y=0;if(child==editor)y=h-bottom-inputHeight;
                    else if(child!=list){if(editor.isPopupView(child))y=h+measureKeyboardHeight()-child.getMeasuredHeight();else{x=w-child.getMeasuredWidth();y=h-bottom-child.getMeasuredHeight();}}
                    child.layout(x,y,x+child.getMeasuredWidth(),y+child.getMeasuredHeight());
                }notifyHeightChanged();
            }
        };
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));fragmentView=root;
        list=new RecyclerListView(context);list.setLayoutManager(new LinearLayoutManager(context));list.setAdapter(adapter=new Adapter());list.setPadding(0,AndroidUtilities.dp(6),0,AndroidUtilities.dp(6));root.addView(list);
        list.setOnItemClickListener((v,index)->select(index));list.setOnItemLongClickListener((v,index)->{select(index);return true;});
        editor=new EditTextEmoji(context,root,this,EditTextEmoji.STYLE_DIALOG,true,getResourceProvider());editor.setBackgroundColor(Theme.getColor(Theme.key_chat_messagePanelBackground));editor.getEditText().setTextSize(SharedConfig.fontSize);root.addView(editor);
        ImageView send=new ImageView(context);send.setImageResource(R.drawable.attach_send);send.setScaleType(ImageView.ScaleType.CENTER);send.setColorFilter(Theme.getColor(Theme.key_dialogFloatingIcon),PorterDuff.Mode.SRC_IN);
        send.setBackground(Theme.createSimpleSelectorCircleDrawable(AndroidUtilities.dp(46),Theme.getColor(Theme.key_dialogFloatingButton),Theme.getColor(Theme.key_dialogFloatingButtonPressed)));send.setPadding(4,4,4,4);send.setContentDescription(LocaleController.getString(R.string.Send));send.setOnClickListener(v->send());root.addView(send);
        bindEditor();return fragmentView;
    }
    @Override public void onResume(){super.onResume();if(editor!=null)editor.onResume();AndroidUtilities.requestAdjustResize(getParentActivity(),classGuid);}
    @Override public void onPause(){if(editor!=null)editor.onPause();super.onPause();}
    @Override public boolean onBackPressed(boolean invoked){if(editor!=null&&editor.isPopupShowing()){if(invoked)editor.hidePopup(true);return false;}return super.onBackPressed(invoked);}
    @Override public void onFragmentDestroy(){draft.retire();if(editor!=null)editor.onDestroy();AndroidUtilities.removeAdjustResize(getParentActivity(),classGuid);super.onFragmentDestroy();}
    private final class Adapter extends RecyclerListView.SelectionAdapter{
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder){return true;}
        @Override public int getItemCount(){return draft.size();}
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent,int type){ChatMessageCell cell=new ChatMessageCell(parent.getContext(),currentAccount);cell.setDelegate(new ChatMessageCell.ChatMessageCellDelegate(){@Override public boolean canPerformActions(){return false;}});return new RecyclerListView.Holder(cell);}
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder,int index){ChatMessageCell cell=(ChatMessageCell)holder.itemView;cell.setMessageObject(draft.get(index),null,false,false,true);cell.setAlpha(index==selected?1f:.65f);}
    }
}
