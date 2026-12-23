package org.telegram.messenger;
import android.content.Context;import android.view.View;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.NotificationsCheckCell;
import org.telegram.ui.Components.*;
public final class NiagramPluginItems {
 public static UItem check(int id,CharSequence text,int icon){return icon(check(id,text,(CharSequence)null),icon);}
 public static UItem check(int id,CharSequence text,CharSequence subtext){UItem item=UItem.ofFactory(Factory.class);item.id=id;item.text=text;item.subtext=subtext;return item;}
 public static UItem check(int id,CharSequence text,CharSequence subtext,boolean multiline){UItem item=check(id,text,subtext);item.include=multiline;return item;}
 public static UItem icon(UItem item,int icon){item.iconResId=icon;return item;}
 public static UItem transparent(UItem item,boolean transparent){item.transparent=transparent;return item;}
 public static final class Factory extends UItem.UItemFactory<NotificationsCheckCell>{static{setup(new Factory());}@Override public NotificationsCheckCell createView(Context c,RecyclerListView list,int account,int guid,Theme.ResourcesProvider rp){return new NotificationsCheckCell(c,21,64,true,rp);}@Override public void bindView(View view,UItem item,boolean divider,UniversalAdapter adapter,UniversalRecyclerView list){NotificationsCheckCell cell=(NotificationsCheckCell)view;cell.setTextAndValueAndIconAndCheck(item.text,item.subtext,item.iconResId,item.checked,0,item.include||item.subtext!=null&&item.subtext.toString().contains("\n"),divider);cell.setEnabled(item.enabled);}}
 private NiagramPluginItems(){}
}
