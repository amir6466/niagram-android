package org.telegram.ui;
import android.content.*;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.*;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;
import org.telegram.ui.Components.*;

/** Same visibility keys as the native style menu, with real drag order stored in TextStyleOrder. */
public final class NiagramXfTextStyleSettingsActivity extends BaseFragment {
    private NiagramRestrictedAccess.Token token;private long uid;private int login;private final ArrayList<String> keys=new ArrayList<>();private Adapter adapter;
    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public boolean onFragmentCreate(){uid=getUserConfig().getClientUserId();login=getUserConfig().loginTime;token=NiagramRestrictedAccess.capture(currentAccount);return uid>0&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi()&&super.onFragmentCreate();}
    private boolean live(){return !isFinished&&!isPaused()&&getParentActivity()!=null&&currentAccount==UserConfig.selectedAccount&&getUserConfig().getClientUserId()==uid&&getUserConfig().loginTime==login&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi();}
    private void load(){keys.clear();keys.addAll(NiagramXfTextStylePolicy.order(NiagramXfConfig.globalString("TextStyleOrder",null)));if(adapter!=null)adapter.notifyDataSetChanged();}
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(tr("قالب‌بندی متن","Text formatting"));actionBar.createMenu().addItem(1,R.drawable.msg_resetmark).setContentDescription(LocaleController.getString(R.string.Reset));actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)finishFragment();else if(id==1&&live()){NiagramXfConfig.global().edit().remove("TextStyleOrder").apply();load();}}});
        LinearLayout root=new LinearLayout(context);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));fragmentView=root;
        TextInfoPrivacyCell hint=new TextInfoPrivacyCell(context);hint.setText(tr("برای جابه‌جایی، گزینه را نگه دارید و بکشید. بازنشانی فقط ترتیب را به حالت بومی برمی‌گرداند. کد، منشن و ترجمه پس از فعال‌کردن، در نوشتن پیام معمولی در دسترس‌اند.","Hold and drag an item to reorder it. Reset restores only native order. Enable code, mention and translation to use them in the ordinary chat composer."));root.addView(hint);
        RecyclerListView list=new RecyclerListView(context);list.setLayoutManager(new LinearLayoutManager(context));adapter=new Adapter(context);list.setAdapter(adapter);root.addView(list,new LinearLayout.LayoutParams(-1,0,1));load();
        list.setOnItemClickListener((view,position)->{if(!live()||position<0||position>=keys.size())return;String key=keys.get(position),pref=NiagramXfTextStyleMenu.preference(key);NiagramXfConfig.global().edit().putBoolean(pref,!NiagramXfTextStyleMenu.enabled(NiagramXfTextStyleMenu.id(key))).apply();adapter.notifyItemChanged(position);});
        ItemTouchHelper touch=new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP|ItemTouchHelper.DOWN,0){
            @Override public boolean onMove(RecyclerView view,RecyclerView.ViewHolder from,RecyclerView.ViewHolder to){if(!live())return false;int a=from.getAdapterPosition(),b=to.getAdapterPosition();if(a<0||b<0||a>=keys.size()||b>=keys.size())return false;String moved=keys.remove(a);keys.add(b,moved);adapter.notifyItemMoved(a,b);return true;}
            @Override public void onSwiped(RecyclerView.ViewHolder item,int direction){}
            @Override public void clearView(RecyclerView view,RecyclerView.ViewHolder item){super.clearView(view,item);if(live())NiagramXfConfig.global().edit().putString("TextStyleOrder",NiagramXfTextStylePolicy.encode(keys)).apply();}
        });touch.attachToRecyclerView(list);return root;
    }
    private final class Adapter extends RecyclerListView.SelectionAdapter {
        private final Context context;Adapter(Context context){this.context=context;}
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder){return true;}
        @Override public int getItemCount(){return keys.size();}
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent,int type){return new RecyclerListView.Holder(new TextCheckCell(context));}
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder,int position){String key=keys.get(position);((TextCheckCell)holder.itemView).setTextAndCheck(NiagramXfTextStyleMenu.label(key),NiagramXfTextStyleMenu.enabled(NiagramXfTextStyleMenu.id(key)),position+1<keys.size());}
    }
}
