/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Adapters;

import android.content.Context;
import android.content.pm.PackageManager;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.DrawerLayoutContainer;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.DividerCell;
import org.telegram.ui.Cells.DrawerActionCell;
import org.telegram.ui.Cells.DrawerAddCell;
import org.telegram.ui.Cells.DrawerProfileCell;
import org.telegram.ui.Cells.DrawerUserCell;
import org.telegram.ui.Cells.EmptyCell;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SideMenultItemAnimator;

import java.util.ArrayList;
import java.util.Collections;

public class DrawerLayoutAdapter extends RecyclerListView.SelectionAdapter {

    private Context mContext;
    private DrawerLayoutContainer mDrawerLayoutContainer;
    private ArrayList<Item> items = new ArrayList<>(11);
    private final java.util.HashMap<Integer,com.exteragram.messenger.plugins.hooks.MenuItemRecord> niagramPluginRows = new java.util.HashMap<>();
    private java.util.Map<String,Object> niagramPluginContext;
    private final org.telegram.messenger.NotificationCenter.NotificationCenterDelegate niagramPluginObserver = (id,account,args) -> notifyDataSetChanged();
    @Override public void onAttachedToRecyclerView(androidx.recyclerview.widget.RecyclerView recycler) { super.onAttachedToRecyclerView(recycler); org.telegram.messenger.NotificationCenter.getGlobalInstance().addObserver(niagramPluginObserver,org.telegram.messenger.NiagramPluginEvents.pluginMenuItemsUpdated); }
    @Override public void onDetachedFromRecyclerView(androidx.recyclerview.widget.RecyclerView recycler) { org.telegram.messenger.NotificationCenter.getGlobalInstance().removeObserver(niagramPluginObserver,org.telegram.messenger.NiagramPluginEvents.pluginMenuItemsUpdated); super.onDetachedFromRecyclerView(recycler); }
    public boolean clickPluginItem(int position) { com.exteragram.messenger.plugins.hooks.MenuItemRecord row=niagramPluginRows.get(getId(position)); if(row==null)return false; if(niagramPluginContext!=null && java.util.Objects.equals(niagramPluginContext.get("account"),org.telegram.messenger.UserConfig.selectedAccount))row.executeClick(niagramPluginContext);return true; }
    private ArrayList<Integer> accountNumbers = new ArrayList<>();
    private boolean accountsShown;
    public DrawerProfileCell profileCell;
    private SideMenultItemAnimator itemAnimator;
    private boolean hasGps;
    public static final int nkbtnFeed = 1012;
    private org.telegram.ui.Components.NiagramDirectChatsView.Delegate niagramDirectDelegate;
    public void setNiagramDirectDelegate(org.telegram.ui.Components.NiagramDirectChatsView.Delegate delegate) { niagramDirectDelegate = delegate; }


    public DrawerLayoutAdapter(Context context, SideMenultItemAnimator animator, DrawerLayoutContainer drawerLayoutContainer) {
        mContext = context;
        mDrawerLayoutContainer = drawerLayoutContainer;
        itemAnimator = animator;
        accountsShown = UserConfig.getActivatedAccountsCount() > 1 && MessagesController.getGlobalMainSettings().getBoolean("accountsShown", true);
        Theme.createCommonDialogResources(context);
        resetItems();
        try {
            hasGps = ApplicationLoader.applicationContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS);
        } catch (Throwable e) {
            hasGps = false;
        }
    }

    private int getAccountRowsCount() {
        int count = accountNumbers.size() + 1;
        if (accountNumbers.size() < UserConfig.MAX_ACCOUNT_COUNT) {
            count++;
        }
        return count;
    }

    @Override
    public int getItemCount() {
        int count = items.size() + 2;
        if (accountsShown) {
            count += getAccountRowsCount();
        }
        return count;
    }

    public void setAccountsShown(boolean value, boolean animated) {
        if (accountsShown == value || itemAnimator.isRunning()) {
            return;
        }
        accountsShown = value;
        if (profileCell != null) {
            profileCell.setAccountsShown(accountsShown, animated);
        }
        MessagesController.getGlobalMainSettings().edit().putBoolean("accountsShown", accountsShown).apply();
        if (animated) {
            itemAnimator.setShouldClipChildren(false);
            if (accountsShown) {
                notifyItemRangeInserted(2, getAccountRowsCount());
            } else {
                notifyItemRangeRemoved(2, getAccountRowsCount());
            }
        } else {
            notifyDataSetChanged();
        }
    }

    public boolean isAccountsShown() {
        return accountsShown;
    }

    private View.OnClickListener onPremiumDrawableClick;
    public void setOnPremiumDrawableClick(View.OnClickListener listener) {
        onPremiumDrawableClick = listener;
    }

    @Override
    public void notifyDataSetChanged() {
        resetItems();
        super.notifyDataSetChanged();
    }

    @Override
    public boolean isEnabled(RecyclerView.ViewHolder holder) {
        int itemType = holder.getItemViewType();
        return itemType == 3 || itemType == 4 || itemType == 5 || itemType == 6;
    }

    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        View view;
        switch (viewType) {
            case 0:
                view = profileCell = new DrawerProfileCell(mContext, mDrawerLayoutContainer) {
                    @Override
                    protected void onPremiumClick() {
                        if (onPremiumDrawableClick != null) {
                            onPremiumDrawableClick.onClick(this);
                        }
                    }
                };
                break;
            case 2:
                view = new DividerCell(mContext);
                break;
            case 3:
                view = new DrawerActionCell(mContext);
                break;
            case 4:
                view = new DrawerUserCell(mContext);
                break;
            case 7:
                view = new org.telegram.ui.Components.NiagramDirectChatsView(mContext, (account,owner,login,did) -> {
                    if (niagramDirectDelegate != null) niagramDirectDelegate.open(account,owner,login,did);
                });
                break;
            case 5:
                view = new DrawerAddCell(mContext);
                break;
            case 1:
            default:
                view = new EmptyCell(mContext, AndroidUtilities.dp(8));
                break;
        }
        view.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return new RecyclerListView.Holder(view);
    }

    @Override
    public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
        switch (holder.getItemViewType()) {
            case 0: {
                DrawerProfileCell profileCell = (DrawerProfileCell) holder.itemView;
                profileCell.setUser(MessagesController.getInstance(UserConfig.selectedAccount).getUser(UserConfig.getInstance(UserConfig.selectedAccount).getClientUserId()), accountsShown);
                break;
            }
            case 3: {
                DrawerActionCell drawerActionCell = (DrawerActionCell) holder.itemView;
                position -= 2;
                if (accountsShown) {
                    position -= getAccountRowsCount();
                }
                Item item = items.get(position);
                if (item.id == 11) {
                    boolean tor = org.telegram.messenger.niagram.NiagramTorController.replaceDrawerProxy();
                    drawerActionCell.setTextAndIconAndCheckBox(item.id,
                            LocaleController.getString(tor ? R.string.NiagramTorDrawerLabel : R.string.Proxy),
                            item.icon, tor ? org.telegram.messenger.niagram.NiagramTorController.requested()
                                    : MessagesController.getGlobalMainSettings().getBoolean("proxy_enabled", false));
                } else {
                    item.bind(drawerActionCell);
                }
                drawerActionCell.setPadding(0, 0, 0, 0);
                break;
            }
            case 7: {
                ((org.telegram.ui.Components.NiagramDirectChatsView)holder.itemView).bind(UserConfig.selectedAccount);
                break;
            }
            case 4: {
                DrawerUserCell drawerUserCell = (DrawerUserCell) holder.itemView;
                drawerUserCell.setAccount(accountNumbers.get(position - 2));
                break;
            }
        }
    }

    @Override
    public int getItemViewType(int i) {
        if (i == 0) {
            return 0;
        } else if (i == 1) {
            return 1;
        }
        i -= 2;
        if (accountsShown) {
            if (i < accountNumbers.size()) {
                return 4;
            } else {
                if (accountNumbers.size() < UserConfig.MAX_ACCOUNT_COUNT) {
                    if (i == accountNumbers.size()){
                        return 5;
                    } else if (i == accountNumbers.size() + 1) {
                        return 2;
                    }
                } else {
                    if (i == accountNumbers.size()) {
                        return 2;
                    }
                }
            }
            i -= getAccountRowsCount();
        }
        if (i < 0 || i >= items.size() || items.get(i) == null) {
            return 2;
        }
        return items.get(i).id == 99 ? 7 : 3;
    }

    public void swapElements(int fromIndex, int toIndex) {
        int idx1 = fromIndex - 2;
        int idx2 = toIndex - 2;
        if (idx1 < 0 || idx2 < 0 || idx1 >= accountNumbers.size() || idx2 >= accountNumbers.size()) {
            return;
        }
        Collections.swap(accountNumbers, idx1, idx2);
        for (int i = 0; i < accountNumbers.size(); i++) {
            org.telegram.messenger.NiagramConfig.setAccountOrder(accountNumbers.get(i), i);
        }
        notifyItemMoved(fromIndex, toIndex);
    }

    private void resetItems() {
        niagramPluginRows.clear();
        accountNumbers.clear();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (org.telegram.messenger.NiagramConfig.showAccount(a) && !org.telegram.messenger.NiagramXfPasscodes.hiddenFromSelector(a)) {
                accountNumbers.add(a);
            }
        }
        Collections.sort(accountNumbers, (o1, o2) -> Integer.compare(
                org.telegram.messenger.NiagramConfig.accountOrder(o1),
                org.telegram.messenger.NiagramConfig.accountOrder(o2)));

        items.clear();
        if (!UserConfig.getInstance(UserConfig.selectedAccount).isClientActivated()) {
            return;
        }
        int eventType = Theme.getEventType();
        int newGroupIcon;
        int newSecretIcon;
        int newChannelIcon;
        int contactsIcon;
        int callsIcon;
        int savedIcon;
        int settingsIcon;
        int inviteIcon;
        int helpIcon;
        int peopleNearbyIcon;
        if (eventType == 0) {
            newGroupIcon = R.drawable.msg_groups_ny;
            //newSecretIcon = R.drawable.msg_secret_ny;
            //newChannelIcon = R.drawable.msg_channel_ny;
            contactsIcon = R.drawable.msg_contacts_ny;
            callsIcon = R.drawable.msg_calls_ny;
            savedIcon = R.drawable.msg_saved_ny;
            settingsIcon = R.drawable.msg_settings_ny;
            inviteIcon = R.drawable.msg_invite_ny;
            helpIcon = R.drawable.msg_help_ny;
            peopleNearbyIcon = R.drawable.msg_nearby_ny;
        } else if (eventType == 1) {
            newGroupIcon = R.drawable.msg_groups_14;
            //newSecretIcon = R.drawable.msg_secret_14;
            //newChannelIcon = R.drawable.msg_channel_14;
            contactsIcon = R.drawable.msg_contacts_14;
            callsIcon = R.drawable.msg_calls_14;
            savedIcon = R.drawable.msg_saved_14;
            settingsIcon = R.drawable.msg_settings_14;
            inviteIcon = R.drawable.msg_secret_ny;
            helpIcon = R.drawable.msg_help;
            peopleNearbyIcon = R.drawable.msg_secret_14;
        } else if (eventType == 2) {
            newGroupIcon = R.drawable.msg_groups_hw;
            //newSecretIcon = R.drawable.msg_secret_hw;
            //newChannelIcon = R.drawable.msg_channel_hw;
            contactsIcon = R.drawable.msg_contacts_hw;
            callsIcon = R.drawable.msg_calls_hw;
            savedIcon = R.drawable.msg_saved_hw;
            settingsIcon = R.drawable.msg_settings_hw;
            inviteIcon = R.drawable.msg_invite_hw;
            helpIcon = R.drawable.msg_help_hw;
            peopleNearbyIcon = R.drawable.msg_secret_hw;
        } else {
            newGroupIcon = R.drawable.msg_groups;
            //newSecretIcon = R.drawable.msg_secret;
            //newChannelIcon = R.drawable.msg_channel;
            contactsIcon = R.drawable.msg_contacts;
            callsIcon = R.drawable.msg_calls;
            savedIcon = R.drawable.msg_saved;
            settingsIcon = R.drawable.msg_settings_old;
            inviteIcon = R.drawable.msg_invite;
            helpIcon = R.drawable.msg_help;
            peopleNearbyIcon = R.drawable.msg_nearby;
        }
        UserConfig me = UserConfig.getInstance(UserConfig.selectedAccount);
        if (me.isPremium()) {
            items.add(new Item(15, LocaleController.getString(me.getEmojiStatus() == null ? R.string.SetEmojiStatus : R.string.ChangeEmojiStatus),
                    me.getEmojiStatus() == null ? R.drawable.msg_status_set : R.drawable.msg_status_edit));
            items.add(null);
        }
        items.add(new Item(2, LocaleController.getString(R.string.BiftorDrawerContactAndGroup), newGroupIcon));
        items.add(new Item(3, LocaleController.getString(R.string.Calls), callsIcon));
        items.add(null);
        items.add(new Item(5, LocaleController.getString(R.string.SavedMessages), eventType < 0 ? R.drawable.menu_saved : savedIcon));
        items.add(new Item(6, LocaleController.getString(R.string.BiftorMarkedMsg), R.drawable.menu_msg_mark));
        items.add(new Item(nkbtnFeed, LocaleController.getString(R.string.Feed), R.drawable.ic_feed));
        items.add(null);
        items.add(new Item(8, LocaleController.getString(R.string.Settings), settingsIcon));
        items.add(new Item(9, LocaleController.getString(R.string.BGramSettings), R.drawable.menu_bgram_settings));
        items.add(null);
        items.add(new Item(11, "", R.drawable.biftor_menu_proxy));
        items.add(new Item(12, LocaleController.getString(R.string.BiftorAppHints), helpIcon));
        if (org.telegram.ui.Components.NiagramDirectChatsView.showInDrawer(UserConfig.selectedAccount)) {
            items.add(null);
            items.add(new Item(99, "", 0));
        }
        applyNiagramXfDrawerLayout();
        appendNiagramPluginRows();
    }

    private void applyNiagramXfDrawerLayout() {
        android.content.SharedPreferences preferences=org.telegram.messenger.NiagramXfConfig.global();
        if(!preferences.contains("DrawerVisibleV1"))return;
        org.telegram.messenger.NiagramXfDrawerPolicy.State state=org.telegram.messenger.NiagramXfDrawerPolicy.parse(preferences.getString("DrawerVisibleV1",""),preferences.getString("DrawerHiddenV1",""));
        java.util.HashMap<String,Item> available=new java.util.HashMap<>();java.util.ArrayList<String> nativeKeys=new java.util.ArrayList<>();
        for(Item item:items)if(item!=null){String key=org.telegram.messenger.NiagramXfDrawerPolicy.key(item.id);if(key==null)key="unknown_native_"+item.id;available.put(key,item);nativeKeys.add(key);}
        java.util.ArrayList<Item> projected=new java.util.ArrayList<>();
        for(String key:org.telegram.messenger.NiagramXfDrawerPolicy.project(nativeKeys,state))projected.add(org.telegram.messenger.NiagramXfDrawerPolicy.DIVIDER.equals(key)?null:available.get(key));
        items=projected;
    }

    private void appendNiagramPluginRows() {
        int account=org.telegram.messenger.UserConfig.selectedAccount;
        niagramPluginContext=com.exteragram.messenger.plugins.utils.MenuContextBuilder.create().withAccount(account).withUser(org.telegram.messenger.UserConfig.getInstance(account).getCurrentUser()).build();
        java.util.List<com.exteragram.messenger.plugins.hooks.MenuItemRecord> rows=com.exteragram.messenger.plugins.PluginsController.getInstance().getMenuItemsForLocation(com.exteragram.messenger.plugins.PluginsConstants.MenuItemTypes.MAIN_MENU,niagramPluginContext);
        int id=0x6e7100; if(!rows.isEmpty())items.add(null);
        for(com.exteragram.messenger.plugins.hooks.MenuItemRecord row:rows){niagramPluginRows.put(id,row);items.add(new Item(id++,row.text,row.iconResId!=0?row.iconResId:com.exteragram.messenger.plugins.PluginResources.drawable.msg_plugins));}
    }

    public int getId(int position) {
        position -= 2;
        if (accountsShown) {
            position -= getAccountRowsCount();
        }
        if (position < 0 || position >= items.size()) {
            return -1;
        }
        Item item = items.get(position);
        return item != null ? item.id : -1;
    }

    public int getFirstAccountPosition() {
        if (!accountsShown) {
            return RecyclerView.NO_POSITION;
        }
        return 2;
    }

    public int getLastAccountPosition() {
        if (!accountsShown) {
            return RecyclerView.NO_POSITION;
        }
        return 1 + accountNumbers.size();
    }

    private static class Item {
        public int icon;
        public String text;
        public int id;

        public Item(int id, String text, int icon) {
            this.icon = icon;
            this.id = id;
            this.text = text;
        }

        public void bind(DrawerActionCell actionCell) {
            actionCell.setTextAndIcon(id, text, icon);
        }
    }
}
