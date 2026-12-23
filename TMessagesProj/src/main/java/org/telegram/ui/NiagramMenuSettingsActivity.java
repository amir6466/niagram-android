package org.telegram.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.NiagramMessageMenu;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.Switch;
import java.util.ArrayList;
import java.util.Collections;

/** BGram's switch list, select-all / long reset, and separate drag-order screen. */
public final class NiagramMenuSettingsActivity extends BaseFragment {
    private final boolean sorting;
    private final boolean shareTabs;
    private String pref(){return shareTabs?org.telegram.ui.Components.NiagramShareRecipients.PREF:NiagramMessageMenu.PREF;}
    private String fallback(){return shareTabs?org.telegram.ui.Components.NiagramShareRecipients.DEFAULT:"";}
    private NiagramMessageMenu.Entry[] entries(){return shareTabs?org.telegram.ui.Components.NiagramShareRecipients.TABS:NiagramMessageMenu.ENTRIES;}
    private ArrayList<String> selected;
    private ArrayList<NiagramMessageMenu.Entry> rows;
    private Adapter adapter;
    private RecyclerListView list;
    private long owner;
    private int login;
    public NiagramMenuSettingsActivity(int account,boolean sorting){this(account,sorting,false);}
    public NiagramMenuSettingsActivity(int account,boolean sorting,boolean shareTabs){super();setCurrentAccount(account);this.sorting=sorting;this.shareTabs=shareTabs;}
    private boolean owns(){return !isFinished&&!SharedConfig.appLocked&&getUserConfig().isClientActivated()
        &&getUserConfig().getClientUserId()==owner&&getUserConfig().loginTime==login&&!NiagramConfig.accountOff(currentAccount);}
    private void reload(){
        String encoded=NiagramConfig.account(currentAccount).getString(pref(),fallback());
        selected=shareTabs?NiagramMessageMenu.decode(encoded):NiagramMessageMenu.effectiveOrder(encoded);
        if(selected==null)selected=new ArrayList<>();rows=new ArrayList<>();
        if(sorting){for(String key:selected)for(NiagramMessageMenu.Entry e:entries())if(e.key.equals(key)){rows.add(e);break;}}
        else Collections.addAll(rows,entries());
        if(adapter!=null)adapter.notifyDataSetChanged();
    }
    private void save(){if(owns())NiagramConfig.account(currentAccount).edit().putString(pref(),NiagramMessageMenu.encode(selected)).apply();}
    @Override public boolean onFragmentCreate(){owner=getUserConfig().getClientUserId();login=getUserConfig().loginTime;reload();return super.onFragmentCreate();}
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(LocaleController.getString(shareTabs?R.string.niagram_forward_tabs:sorting?R.string.BiftorSortMsgContextMenu:R.string.BiftorMsgContextMenu));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){if(id==-1)finishFragment();}});
        FrameLayout root=new FrameLayout(context);root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));fragmentView=root;
        list=new RecyclerListView(context);list.setLayoutManager(new LinearLayoutManager(context));list.setItemAnimator(null);list.setAdapter(adapter=new Adapter());
        root.addView(list,LayoutHelper.createFrame(-1,-1));
        if(!sorting){
            ActionBarMenuItem all=actionBar.createMenu().addItem(1,R.drawable.msg_select);all.setContentDescription(LocaleController.getString(R.string.BiftorSelectAll));
            all.setOnClickListener(v->{if(!owns())return;selected.clear();for(NiagramMessageMenu.Entry e:entries())selected.add(e.key);save();reload();});
            all.setOnLongClickListener(v->{
                if(!owns())return true;
                android.content.SharedPreferences.Editor editor=NiagramConfig.account(currentAccount).edit();
                if(shareTabs)editor.putString(pref(),org.telegram.ui.Components.NiagramShareRecipients.DEFAULT)
                        .putString("BIFTOR_SHAREMENU_DEF_TABS","");
                else editor.remove(pref());
                editor.apply();reload();return true;
            });
            actionBar.createMenu().addItem(2,R.drawable.music_reverse).setOnClickListener(v->{if(owns())presentFragment(new NiagramMenuSettingsActivity(currentAccount,true,shareTabs));});
            list.setOnItemClickListener((v,i)->{if(!owns()||i<0||i>=rows.size())return;String key=rows.get(i).key;if(selected.contains(key))selected.remove(key);else if(shareTabs)selected.add(Math.min(i,selected.size()),key);else selected.add(key);save();adapter.notifyItemChanged(i);});
        }else new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP|ItemTouchHelper.DOWN,0){
            @Override public boolean onMove(RecyclerView r,RecyclerView.ViewHolder a,RecyclerView.ViewHolder b){
                int from=a.getAdapterPosition(),to=b.getAdapterPosition();if(!owns()||from<0||to<0||from>=rows.size()||to>=rows.size())return false;
                NiagramMessageMenu.Entry moving=rows.remove(from);rows.add(to,moving);
                ArrayList<String> legacyUnknown=new ArrayList<>(selected);for(NiagramMessageMenu.Entry e:rows)legacyUnknown.remove(e.key);
                selected.clear();for(NiagramMessageMenu.Entry e:rows)selected.add(e.key);selected.addAll(legacyUnknown);save();adapter.notifyItemMoved(from,to);return true;
            }
            @Override public void onSwiped(RecyclerView.ViewHolder h,int d){}
        }).attachToRecyclerView(list);
        return fragmentView;
    }
    @Override public void onResume(){super.onResume();if(!owns()){finishFragment();return;}reload();}
    private final class Adapter extends RecyclerListView.SelectionAdapter {
        public boolean isEnabled(RecyclerView.ViewHolder h){return true;}
        public int getItemCount(){return rows.size();}
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup p,int type){return new RecyclerListView.Holder(new Row(p.getContext()));}
        public void onBindViewHolder(RecyclerView.ViewHolder h,int i){((Row)h.itemView).bind(rows.get(i),selected.contains(rows.get(i).key),i<rows.size()-1);}
    }
    private final class Row extends FrameLayout {
        final TextView text;final ImageView icon,reorder;final Switch toggle;boolean divider;
        Row(Context context){super(context);boolean rtl=LocaleController.isRTL;
            icon=new ImageView(context);icon.setScaleType(ImageView.ScaleType.CENTER);icon.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon),PorterDuff.Mode.MULTIPLY));
            addView(icon,LayoutHelper.createFrame(52,52,(rtl?Gravity.RIGHT:Gravity.LEFT)|Gravity.TOP,rtl?70:10,0,rtl?10:70,0));
            text=new TextView(context);text.setTextSize(16);text.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));text.setSingleLine();text.setEllipsize(android.text.TextUtils.TruncateAt.END);text.setGravity((rtl?Gravity.RIGHT:Gravity.LEFT)|Gravity.CENTER_VERTICAL);
            addView(text,LayoutHelper.createFrame(-1,-1,Gravity.TOP,(rtl?70:10)+52,0,(rtl?10:70)+52,0));
            toggle=new Switch(context);toggle.setColors(Theme.key_switchTrack,Theme.key_switchTrackChecked,Theme.key_windowBackgroundWhite,Theme.key_windowBackgroundWhite);
            addView(toggle,LayoutHelper.createFrame(37,20,(rtl?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL,22,0,22,0));
            reorder=new ImageView(context);reorder.setImageResource(R.drawable.list_reorder);reorder.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon),PorterDuff.Mode.MULTIPLY));
            addView(reorder,LayoutHelper.createFrame(24,24,(rtl?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL,22,0,22,0));
            setLayoutParams(new RecyclerView.LayoutParams(-1,AndroidUtilities.dp(50)));
        }
        void bind(NiagramMessageMenu.Entry e,boolean checked,boolean divider){this.divider=divider;icon.setImageResource(e.icon);text.setText(e.label());toggle.setChecked(checked,false);toggle.setVisibility(sorting?GONE:VISIBLE);reorder.setVisibility(sorting?VISIBLE:GONE);setWillNotDraw(!divider);}
        @Override protected void onDraw(Canvas canvas){if(divider)canvas.drawLine(LocaleController.isRTL?0:AndroidUtilities.dp(62),getHeight()-1,LocaleController.isRTL?getWidth()-AndroidUtilities.dp(62):getWidth(),getHeight()-1,Theme.dividerPaint);}
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setText(text.getText());info.setCheckable(!sorting);info.setChecked(toggle.isChecked());}
    }
}
