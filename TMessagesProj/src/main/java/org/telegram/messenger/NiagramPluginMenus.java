package org.telegram.messenger;
import android.view.ViewGroup;
import com.exteragram.messenger.plugins.PluginsController;
import com.exteragram.messenger.plugins.PluginsConstants;
import com.exteragram.messenger.plugins.hooks.MenuItemRecord;
import com.exteragram.messenger.plugins.ui.components.PluginsMenuWrapper;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BaseFragment;
import java.util.*;
/** Real SDK menu callbacks. A native owner retains and disposes one Popup per menu. */
public final class NiagramPluginMenus {
 public static Popup popup(BaseFragment fragment,ActionBarMenuItem item,String type,Map<String,Object> context){return new Popup(fragment,item,type,context);}
 public static Options message(BaseFragment fragment,MessageObject message,MessageObject.GroupedMessages group){
  if(!PluginsController.isPluginEngineAvailable()||message==null||message.messageOwner==null||message.currentAccount!=UserConfig.selectedAccount||message.isNiagramDeleted()||!message.canForwardMessage()||message.isSecretMedia()||DialogObject.isEncryptedDialog(message.getDialogId())||message.messageOwner.ttl>0||message.messageOwner.ttl_period>0||MessagesController.getInstance(message.currentAccount).isPeerNoForwards(message.getDialogId()))return null;
  return new Options(com.exteragram.messenger.plugins.utils.MenuContextBuilder.from(fragment).withDialogId(message.getDialogId()).withMessage(message).withGroupedMessage(group).build());
 }
 public static final class Popup implements AutoCloseable {
  private final NiagramPluginScope.Lease lease=new NiagramPluginScope.Lease();
  private final BaseFragment fragment;private final ActionBarMenuItem parent;private final String type;
  private Map<String,Object> currentContext;
  private final PluginsMenuWrapper wrapper;private final ActionBarMenuItem.Item gap,entry;
  private Popup(BaseFragment fragment,ActionBarMenuItem parent,String type,Map<String,Object> context){
   this.fragment=fragment;this.parent=parent;this.type=type;
   wrapper=new PluginsMenuWrapper(fragment,parent.getPopupLayout().getSwipeBack(),Collections.emptyList(),type,context,fragment.getResourceProvider()){@Override protected void closeMenu(){if(parent.isSubMenuShowing())parent.closeSubMenu();}};
   gap=parent.lazilyAddColoredGap();entry=parent.lazilyAddSwipeBackItem(com.exteragram.messenger.plugins.PluginResources.drawable.msg_plugins,null,LocaleController.isRTL?"افزونه‌ها":"Plugins",wrapper.getSwipeBackView());refresh(context);
  }
  public void refresh(){refresh(currentContext);}
  public void refresh(Map<String,Object> context){currentContext=context;List<MenuItemRecord> records=lease.live()?PluginsController.getInstance().getMenuItemsForLocation(type,context):Collections.emptyList();wrapper.setContextData(context);wrapper.rebuildMenu(records);int visibility=records.isEmpty()?android.view.View.GONE:android.view.View.VISIBLE;gap.setVisibility(visibility);entry.setVisibility(visibility);}
  @Override public void close(){lease.close();gap.setVisibility(android.view.View.GONE);entry.setVisibility(android.view.View.GONE);if(wrapper.getSwipeBackView().getParent() instanceof ViewGroup group)group.removeView(wrapper.getSwipeBackView());}
 }
 public static final class Options {
  private final NiagramPluginScope.Lease lease=new NiagramPluginScope.Lease();private final Map<Integer,MenuItemRecord> records=new HashMap<>();private final Map<String,Object> context;
  public Options(Map<String,Object> context){this.context=context;}
  public void append(ArrayList<CharSequence> labels,ArrayList<Integer> icons,ArrayList<Integer> ids){
   if(!lease.live())return;int id=0x6e7000;
   for(MenuItemRecord record:PluginsController.getInstance().getMenuItemsForLocation(PluginsConstants.MenuItemTypes.MESSAGE_CONTEXT_MENU,context)){while(ids.contains(id))id++;labels.add(record.text);icons.add(record.iconResId!=0?record.iconResId:com.exteragram.messenger.plugins.PluginResources.drawable.msg_plugins);ids.add(id);records.put(id++,record);}
  }
  public boolean click(int id){MenuItemRecord record=records.get(id);if(record==null)return false;if(lease.live())record.executeClick(context);return true;}
  public void close(){lease.close();records.clear();}
 }
 private NiagramPluginMenus(){}
}
