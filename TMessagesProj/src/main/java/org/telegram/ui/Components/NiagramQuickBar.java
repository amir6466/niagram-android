package org.telegram.ui.Components;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.*;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/** Original y.p quick bar: 60x75 cells, top/right rail and its original preferences.
 * It never selects or mutates the main dialog-list filter. All callbacks own this host/account/login. */
public final class NiagramQuickBar extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {
    public static final int ALL = 98999999, FAVORITES = 97979797, MEMBERS = 98989898;
    public interface Delegate {
        boolean ownsHost();
        void onPeer(long dialog, boolean member, boolean longPress);
    }
    private final ChatActivity host;
    private final Delegate delegate;
    private final int account, login;
    private final long owner, dialog;
    private final boolean vertical, center, showMembers;
    private final Theme.ResourcesProvider resources;
    private final RecyclerListView list;
    private final LinearLayoutManager manager;
    private final Adapter adapter = new Adapter();
    private final ImageView handle;
    private final TextView category;
    private final ArrayList<Long> peers = new ArrayList<>(), members = new ArrayList<>();
    private final Set<Long> memberIds = new HashSet<>();
    private int selected, request, offset, requestGeneration;
    private boolean opened, disposed, attached, memberLoading, memberEnd, membersInitialized;
    private ActionBarPopupWindow popup;
    private final Runnable refresh = this::refreshRows;
    private final Runnable hideCategory;
    private final int[] notifications = {NotificationCenter.dialogsNeedReload, NotificationCenter.updateInterfaces,
            NotificationCenter.dialogFiltersUpdated, NotificationCenter.chatInfoDidLoad};

    public NiagramQuickBar(Context context, ChatActivity host, Delegate delegate, Theme.ResourcesProvider resources) {
        super(context);
        this.host = host; this.delegate = delegate; this.resources = resources;
        account = host.getCurrentAccount(); owner = UserConfig.getInstance(account).getClientUserId();
        login = UserConfig.getInstance(account).loginTime; dialog = host.getDialogId();
        SharedPreferences prefs = NiagramConfig.account(account);
        vertical = prefs.getBoolean("BIFTOR_VERTICAL_QUICK_BAR", false);
        center = prefs.getBoolean("BIFTOR_CENRER_QUICK_BAR_BTN", false);
        showMembers = prefs.getBoolean("BIFTOR_QUICK_BAR_SHOW_MEMBERS", false);
        selected = prefs.getInt("BIFTOR_QUICK_BAR_DIALOG_TYPE", 0);
        if (canShowMembers()) selected = MEMBERS;
        else if (selected == MEMBERS) selected = ALL;
        setClipChildren(false);
        list = new RecyclerListView(context);
        list.setItemAnimator(null); list.setLayoutAnimation(null);
        manager = new LinearLayoutManager(context, vertical ? RecyclerView.VERTICAL : RecyclerView.HORIZONTAL, false);
        list.setLayoutManager(manager); list.setAdapter(adapter);
        list.setOnItemClickListener((view, position) -> {
            if (!(view instanceof Cell) || !opened || !owns()) return;
            Cell cell = (Cell)view;
            if (!validCell(cell, position)) return;
            final long peer = cell.peer; final boolean member = selected == MEMBERS;
            afterPeer();
            delegate.onPeer(peer, member, false);
        });
        list.setOnItemLongClickListener((view, position) -> {
            if (!(view instanceof Cell) || !opened || !owns() || !validCell((Cell)view, position)) return false;
            delegate.onPeer(((Cell)view).peer, selected == MEMBERS, true);
            return true;
        });
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView view, int dx, int dy) {
                if (selected == MEMBERS && manager.findLastVisibleItemPosition() >= peers.size() - 5) loadMembers();
            }
        });
        addView(list, vertical ? LayoutHelper.createFrame(60, LayoutHelper.MATCH_PARENT, Gravity.RIGHT | Gravity.TOP)
                : LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 75, Gravity.TOP));
        handle = new ImageView(context);
        handle.setScaleType(ImageView.ScaleType.CENTER);
        handle.setContentDescription(LocaleController.getString(R.string.QuickBarCat));
        addView(handle, vertical
                ? LayoutHelper.createFrame(26, 57, Gravity.LEFT | (center ? Gravity.CENTER_VERTICAL : Gravity.BOTTOM), 0, 0, 0, center ? 0 : 60)
                : LayoutHelper.createFrame(57, 26, Gravity.TOP | (center ? Gravity.CENTER_HORIZONTAL : Gravity.RIGHT), 0, 75, 0, 0));
        handle.setOnClickListener(view -> setOpen(!opened, true));
        handle.setOnLongClickListener(view -> { if (opened && owns()) { showCategories(); return true; } return false; });
        category = new TextView(context);
        hideCategory = () -> category.animate().alpha(0).setDuration(500).start();
        category.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        category.setGravity(Gravity.CENTER); category.setAlpha(0);
        addView(category, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        refreshColors();
        setTranslationX(vertical ? AndroidUtilities.dp(60) : 0);
        setTranslationY(vertical ? 0 : -AndroidUtilities.dp(75));
        refreshRows();
    }

    public boolean matchesPreferences() {
        SharedPreferences p = NiagramConfig.account(account);
        return vertical == p.getBoolean("BIFTOR_VERTICAL_QUICK_BAR", false)
                && center == p.getBoolean("BIFTOR_CENRER_QUICK_BAR_BTN", false)
                && showMembers == p.getBoolean("BIFTOR_QUICK_BAR_SHOW_MEMBERS", false);
    }
    public boolean owns() {
        return !disposed && NiagramAccounts.isValidSlot(account) && host.getCurrentAccount() == account
                && UserConfig.getInstance(account).isClientActivated() && UserConfig.getInstance(account).getClientUserId() == owner
                && owner > 0 && UserConfig.getInstance(account).loginTime == login && !NiagramConfig.accountOff(account)
                && !SharedConfig.appLocked && delegate.ownsHost();
    }
    private boolean validCell(Cell cell, int position) {
        return position >= 0 && position < peers.size() && peers.get(position) == cell.peer && cell.peer != 0 && visiblePeer(cell.peer);
    }
    private boolean visiblePeer(long peer) {
        try { return !NiagramDialogFlags.isHidden(account, peer); }
        catch (IllegalStateException unavailable) { return false; }
    }
    public boolean isOpen() { return opened; }
    public boolean isVertical() { return vertical; }
    public int dateOffset() { return !vertical && opened ? AndroidUtilities.dp(75) : 0; }
    public void closeOnScroll() {
        if (opened && NiagramConfig.account(account).getBoolean("BIFTOR_HIDE_QUICK_BAR_ON_SCROLL", true)) setOpen(false, true);
    }
    public void setOpen(boolean open, boolean animate) {
        if (disposed || open && !owns()) return;
        opened = open;
        if (!opened && popup != null) popup.dismiss();
        float x = vertical && !open ? AndroidUtilities.dp(60) : 0;
        float y = !vertical && !open ? -AndroidUtilities.dp(75) : 0;
        animate().cancel();
        if (animate) animate().translationX(x).translationY(y).setDuration(200).start();
        else { setTranslationX(x); setTranslationY(y); }
        handle.setImageResource(vertical ? (open ? R.drawable.niagram_bar_close : R.drawable.niagram_bar_open)
                : (open ? R.drawable.niagram_bar_up : R.drawable.niagram_bar_down));
        if (open) { refreshRows(); if (selected == MEMBERS) loadMembers(); }
    }
    private void afterPeer() {
        if (!owns()) return;
        SharedPreferences prefs = NiagramConfig.account(account);
        if (!prefs.getBoolean("BIFTOR_DONOT_CLOSE_QUICK_BAR", false)) setOpen(false, true);
        if (prefs.getBoolean("BIFTOR_QUICK_BAR_ALWAYS_BACK_TO_MAIN", false)) select(ALL, false);
    }
    private int color(int key) { return Theme.getColor(key, resources); }
    public void refreshColors() {
        list.setBackgroundColor(color(Theme.key_actionBarDefault));
        handle.setColorFilter(color(Theme.key_actionBarDefaultIcon), PorterDuff.Mode.SRC_IN);
        android.graphics.drawable.Drawable background = getResources().getDrawable(vertical ? R.drawable.niagram_bar_bg_v : R.drawable.niagram_bar_bg).mutate();
        background.setColorFilter(color(Theme.key_actionBarDefault), PorterDuff.Mode.MULTIPLY);
        handle.setBackground(background);
        handle.setImageResource(vertical ? (opened ? R.drawable.niagram_bar_close : R.drawable.niagram_bar_open)
                : (opened ? R.drawable.niagram_bar_up : R.drawable.niagram_bar_down));
        category.setTextColor(color(Theme.key_actionBarDefaultIcon)); category.setBackgroundColor(color(Theme.key_actionBarDefault));
        adapter.notifyDataSetChanged();
    }
    private boolean canShowMembers() {
        TLRPC.Chat chat = host.getCurrentChat();
        return dialog < 0 && chat != null && (!ChatObject.isChannel(chat) || chat.megagroup)
                && NiagramConfig.account(account).getBoolean("BIFTOR_QUICK_BAR_SHOW_MEMBERS", false);
    }
    private MessagesController.DialogFilter filter(int id) {
        for (MessagesController.DialogFilter f : MessagesController.getInstance(account).getDialogFilters()) if (f.id == id) return f;
        return null;
    }
    private void refreshRows() {
        if (!owns()) { peers.clear(); adapter.notifyDataSetChanged(); return; }
        peers.clear();
        if (selected == MEMBERS && !canShowMembers()) selected = ALL;
        if (selected == MEMBERS) {
            TLRPC.ChatFull info = host.getCurrentChatInfo();
            if (info != null && info.participants != null) {
                for (TLRPC.ChatParticipant part : info.participants.participants) if (part.user_id > 0 && memberIds.add(part.user_id)) members.add(part.user_id);
            }
            for (Long member : members) if (visiblePeer(member) && MessagesController.getInstance(account).getUser(member) != null) peers.add(member);
            final int now = ConnectionsManager.getInstance(account).getCurrentTime();
            peers.sort((a, b) -> Integer.compare(status(b, now), status(a, now)));
        } else {
            MessagesController.DialogFilter f = selected == ALL || selected == FAVORITES ? null : filter(selected);
            if (f == null && selected != FAVORITES && selected != ALL) selected = ALL;
            Set<String> favorites;
            try { favorites = selected == FAVORITES ? NiagramDialogFlags.snapshot(account, false) : null; }
            catch (IllegalStateException unavailable) { adapter.notifyDataSetChanged(); return; }
            for (TLRPC.Dialog d : MessagesController.getInstance(account).getDialogs(host.getQuickBarFolderId())) {
                if (d == null || d.id == 0 || d.id == dialog || DialogObject.isFolderDialogId(d.id) || !visiblePeer(d.id)) continue;
                if (selected == FAVORITES && !favorites.contains(Long.toString(d.id))) continue;
                if (f != null && !f.includesDialog(AccountInstance.getInstance(account), d.id, d)) continue;
                peers.add(d.id);
            }
        }
        adapter.notifyDataSetChanged();
    }
    private int status(long uid, int now) {
        if (uid == owner) return Integer.MAX_VALUE;
        TLRPC.User user = MessagesController.getInstance(account).getUser(uid);
        return user == null || user.status == null ? 0 : user.status.expires;
    }
    private void loadMembers() {
        if (!owns() || !opened || selected != MEMBERS || !canShowMembers() || memberLoading || memberEnd) return;
        TLRPC.Chat chat = host.getCurrentChat();
        if (chat == null || !chat.megagroup) return;
        final TLRPC.TL_channels_getParticipants req = new TLRPC.TL_channels_getParticipants();
        req.channel = MessagesController.getInstance(account).getInputChannel(chat.id);
        req.filter = new TLRPC.TL_channelParticipantsRecent(); req.offset = offset; req.limit = 200;
        final int generation = ++requestGeneration; memberLoading = true;
        request = ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!owns() || generation != requestGeneration) return;
            request = 0; memberLoading = false;
            if (error != null || !(response instanceof TLRPC.TL_channels_channelParticipants)) return;
            TLRPC.TL_channels_channelParticipants result = (TLRPC.TL_channels_channelParticipants) response;
            MessagesController.getInstance(account).putUsers(result.users, false);
            MessagesController.getInstance(account).putChats(result.chats, false);
            int count = result.participants.size();
            for (TLRPC.ChannelParticipant participant : result.participants) {
                long uid = MessageObject.getPeerId(participant.peer);
                if (uid > 0 && memberIds.add(uid)) members.add(uid);
            }
            offset = req.offset + count; memberEnd = count < req.limit || offset >= result.count;
            membersInitialized = true; refreshRows();
        }));
        ConnectionsManager.getInstance(account).bindRequestToGuid(request, host.getClassGuid());
    }
    private void select(int id, boolean announce) {
        if (!owns()) return;
        selected = id;
        NiagramConfig.account(account).edit().putInt("BIFTOR_QUICK_BAR_DIALOG_TYPE", id).apply();
        refreshRows(); list.scrollToPosition(0);
        if (selected == MEMBERS) loadMembers();
        if (announce) {
            MessagesController.DialogFilter f = filter(selected);
            category.setText(LocaleController.getString(selected == MEMBERS ? R.string.GroupMembers : selected == FAVORITES ? R.string.Favorites : R.string.FilterAllChats));
            if (f != null && selected != ALL && selected != FAVORITES && selected != MEMBERS) category.setText(f.name);
            category.animate().cancel(); category.setAlpha(1); AndroidUtilities.cancelRunOnUIThread(hideCategory);
            AndroidUtilities.runOnUIThread(hideCategory, 1000);
        }
    }
    private void categoryItem(ActionBarPopupWindow.ActionBarPopupWindowLayout layout, int id, CharSequence text) {
        ActionBarMenuSubItem item = new ActionBarMenuSubItem(getContext(), true, true, resources);
        item.setText(text); item.setMinimumWidth(AndroidUtilities.dp(196));
        item.setTextColor(color(selected == id ? Theme.key_actionBarTabActiveText : Theme.key_actionBarDefaultSubmenuItem));
        layout.addView(item, LayoutHelper.createLinear(196, 48));
        item.setOnClickListener(view -> { if (popup != null) popup.dismiss(); select(id, true); });
    }
    private void showCategories() {
        if (!owns() || !opened || getWindowToken() == null) return;
        if (popup != null) popup.dismiss();
        ActionBarPopupWindow.ActionBarPopupWindowLayout layout = new ActionBarPopupWindow.ActionBarPopupWindowLayout(getContext(), resources);
        if (canShowMembers()) categoryItem(layout, MEMBERS, LocaleController.getString(R.string.GroupMembers));
        categoryItem(layout, ALL, LocaleController.getString(R.string.FilterAllChats));
        try { if (!NiagramDialogFlags.snapshot(account, false).isEmpty()) categoryItem(layout, FAVORITES, LocaleController.getString(R.string.Favorites)); }
        catch (IllegalStateException ignored) { return; }
        for (MessagesController.DialogFilter f : MessagesController.getInstance(account).getDialogFilters()) if (f.id != 0) categoryItem(layout, f.id, f.name);
        popup = new ActionBarPopupWindow(layout, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        popup.setOutsideTouchable(true); popup.setClippingEnabled(true); popup.setFocusable(true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.showAsDropDown(handle, -AndroidUtilities.dp(center ? 70 : 140), 0);
    }
    public void dispose() {
        disposed = true; ++requestGeneration;
        if (request != 0) ConnectionsManager.getInstance(account).cancelRequest(request, true);
        request = 0; memberLoading = false;
        animate().cancel(); category.animate().cancel();
        AndroidUtilities.cancelRunOnUIThread(refresh); AndroidUtilities.cancelRunOnUIThread(hideCategory);
        if (popup != null) { popup.dismiss(); popup = null; }
        unregister();
    }
    private void unregister() {
        if (!attached) return;
        attached = false;
        for (int id : notifications) NotificationCenter.getInstance(account).removeObserver(this, id);
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow(); if (disposed) return;
        attached = true;
        for (int id : notifications) NotificationCenter.getInstance(account).addObserver(this, id);
        refreshRows();
    }
    @Override protected void onDetachedFromWindow() {
        unregister();
        AndroidUtilities.cancelRunOnUIThread(refresh); AndroidUtilities.cancelRunOnUIThread(hideCategory);
        if (popup != null) popup.dismiss();
        super.onDetachedFromWindow();
    }
    @Override public void didReceivedNotification(int id, int notificationAccount, Object... args) {
        if (notificationAccount != account || !owns()) return;
        AndroidUtilities.cancelRunOnUIThread(refresh); AndroidUtilities.runOnUIThread(refresh, 100);
    }
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(vertical ? MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(86), MeasureSpec.EXACTLY) : widthSpec,
                vertical ? heightSpec : MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(101), MeasureSpec.EXACTLY));
    }
    private final class Adapter extends RecyclerListView.SelectionAdapter {
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder) { return true; }
        @Override public int getItemCount() { return peers.size(); }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) { return new RecyclerListView.Holder(new Cell(getContext())); }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) { ((Cell)holder.itemView).bind(peers.get(position)); }
    }
    private final class Cell extends FrameLayout {
        final BackupImageView image;
        final TextView name, counter;
        final View online;
        long peer;
        Cell(Context context) {
            super(context); setLayoutParams(new RecyclerView.LayoutParams(AndroidUtilities.dp(60), AndroidUtilities.dp(75)));
            image = new BackupImageView(context); image.setRoundRadius(AndroidUtilities.dp(54));
            addView(image, LayoutHelper.createFrame(40,40,Gravity.TOP | Gravity.CENTER_HORIZONTAL,0,5,0,0));
            name = new TextView(context); name.setTextSize(TypedValue.COMPLEX_UNIT_SP,10); name.setLines(2);
            name.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL); name.setEllipsize(TextUtils.TruncateAt.END);
            addView(name, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,LayoutHelper.WRAP_CONTENT,Gravity.TOP,6,45,6,0));
            counter = new TextView(context); counter.setTextSize(TypedValue.COMPLEX_UNIT_SP,11); counter.setGravity(Gravity.CENTER);
            counter.setPadding(AndroidUtilities.dp(4),0,AndroidUtilities.dp(4),0);
            addView(counter, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT,16,Gravity.TOP | Gravity.RIGHT));
            online = new View(context); addView(online,LayoutHelper.createFrame(12,12,Gravity.TOP | Gravity.RIGHT,0,34,9,0));
        }
        void bind(long did) {
            peer = did;
            MessagesController mc = MessagesController.getInstance(account);
            AvatarDrawable avatar = new AvatarDrawable(); TLRPC.User user = null; TLRPC.Chat chat = null;
            if (DialogObject.isEncryptedDialog(did)) { TLRPC.EncryptedChat encrypted = mc.getEncryptedChat(DialogObject.getEncryptedChatId(did)); if (encrypted != null) user = mc.getUser(encrypted.user_id); }
            else if (did > 0) user = mc.getUser(did); else chat = mc.getChat(-did);
            if (user != null) {
                avatar.setInfo(account,user); name.setText(UserObject.getUserName(user));
                image.setImage(ImageLocation.getForUser(user,1),"50_50",avatar,user);
            } else if (chat != null) {
                avatar.setInfo(account,chat); name.setText(chat.title);
                image.setImage(ImageLocation.getForChat(chat,1),"50_50",avatar,chat);
            } else { image.setImageDrawable(null); name.setText(""); }
            name.setTextColor(color(Theme.key_actionBarDefaultIcon));
            TLRPC.Dialog d = mc.dialogs_dict.get(did); int unread = d == null ? 0 : d.unread_count;
            counter.setVisibility(unread > 0 ? VISIBLE : GONE); counter.setText(unread > 99 ? "+99" : Integer.toString(unread));
            GradientDrawable background = new GradientDrawable(); background.setCornerRadius(AndroidUtilities.dp(8));
            background.setColor(color(mc.isDialogMuted(did,0) ? Theme.key_chats_unreadCounterMuted : Theme.key_chats_unreadCounter));
            counter.setBackground(background); counter.setTextColor(color(Theme.key_chats_unreadCounterText));
            boolean show = user != null && !user.bot && user.id != owner;
            online.setVisibility(show ? VISIBLE : GONE);
            if (show) {
                GradientDrawable status = new GradientDrawable(); status.setCornerRadius(AndroidUtilities.dp(16));
                int now = ConnectionsManager.getInstance(account).getCurrentTime();
                status.setColor(user.status != null && user.status.expires > now ? 0xff00e676 : user.status != null && user.status.expires == -1 ? Color.BLACK : 0xffcccccc);
                status.setStroke(AndroidUtilities.dp(2),Color.WHITE); online.setBackground(status);
            }
            setContentDescription(name.getText());
        }
    }
}
