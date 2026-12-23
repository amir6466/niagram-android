package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.*;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import java.util.ArrayList;

/** Original BGram k4 drawer grid: four columns, 56dp avatars and unread rings. */
public final class NiagramDirectChatsView extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {
    public interface Delegate { void open(int account, long owner, int login, long dialog); }
    private final Delegate delegate;
    private final RecyclerListView list;
    private final GridAdapter adapter = new GridAdapter();
    private final ArrayList<TLRPC.Dialog> dialogs = new ArrayList<>();
    private int account = -1, login;
    private long owner;
    private boolean observing;

    public NiagramDirectChatsView(Context context, Delegate delegate) {
        super(context); this.delegate = delegate;
        list = new RecyclerListView(context);
        list.setItemAnimator(null); list.setLayoutAnimation(null);
        list.setNestedScrollingEnabled(false);
        list.setLayoutManager(new GridLayoutManager(context, 4));
        list.setAdapter(adapter);
        list.setOnItemClickListener((view, position) -> {
            if (!(view instanceof Cell) || !owns() || position < 0 || position >= dialogs.size()) return;
            Cell cell = (Cell) view;
            if (cell.did != dialogs.get(position).id || cell.owner != owner || cell.login != login || cell.account != account) return;
            MessagesController.DialogFilter filter = selectedFilter(account);
            if (filter == null || !filter.includesDialog(AccountInstance.getInstance(account), cell.did)
                    || NiagramDialogFlags.isHidden(account, cell.did)) return;
            delegate.open(account, owner, login, cell.did);
        });
        // The original consumes long presses without opening a different destination.
        list.setOnItemLongClickListener((view, position) -> owns());
        addView(list, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
    }

    public static MessagesController.DialogFilter selectedFilter(int account) {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT || !UserConfig.getInstance(account).isClientActivated()) return null;
        String name = NiagramConfig.account(account).getString("BIFTOR_DIRECT_CHAT_TAB_ID", "");
        if (name == null || name.isEmpty()) return null;
        for (MessagesController.DialogFilter filter : MessagesController.getInstance(account).getDialogFilters()) {
            if (!filter.isDefault() && !filter.locked && name.equals(filter.name)) return filter;
        }
        return null;
    }

    public static boolean isSelected(int account, MessagesController.DialogFilter filter) {
        return filter != null && !filter.isDefault()
                && filter.name.equals(NiagramConfig.account(account).getString("BIFTOR_DIRECT_CHAT_TAB_ID", ""));
    }

    public static boolean showInDrawer(int account) {
        return NiagramConfig.account(account).getInt("BIFTOR_DIRECT_CHAT_SHOW_TYPE", 2) != 1 && selectedFilter(account) != null;
    }

    public static boolean hideTab(int account, MessagesController.DialogFilter filter) {
        return NiagramConfig.account(account).getInt("BIFTOR_DIRECT_CHAT_SHOW_TYPE", 2) == 0 && isSelected(account, filter) && !filter.locked;
    }

    public static void toggleFolder(int account, MessagesController.DialogFilter filter) {
        if (filter == null || filter.isDefault() || filter.locked || !UserConfig.getInstance(account).isClientActivated()) return;
        NiagramConfig.account(account).edit().putString("BIFTOR_DIRECT_CHAT_TAB_ID", isSelected(account, filter) ? "" : filter.name).apply();
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.mainUserInfoChanged);
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogFiltersUpdated);
    }

    public void bind(int account) {
        observe(false);
        this.account = account;
        UserConfig config = UserConfig.getInstance(account);
        owner = config.getClientUserId(); login = config.loginTime;
        observe(isAttachedToWindow()); refresh();
    }

    private boolean owns() {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT || account != UserConfig.selectedAccount || owner == 0 || SharedConfig.appLocked) return false;
        UserConfig config = UserConfig.getInstance(account);
        return config.isClientActivated() && config.getClientUserId() == owner && config.loginTime == login && !NiagramConfig.accountOff(account);
    }

    private void refresh() {
        dialogs.clear();
        MessagesController.DialogFilter filter = owns() && showInDrawer(account) ? selectedFilter(account) : null;
        if (filter != null) {
            AccountInstance instance = AccountInstance.getInstance(account);
            for (TLRPC.Dialog dialog : new ArrayList<>(instance.getMessagesController().getAllDialogs())) {
                if (dialog != null && dialog.id != 0 && !NiagramDialogFlags.isHidden(account, dialog.id)
                        && filter.includesDialog(instance, dialog.id, dialog)) dialogs.add(dialog);
            }
            // Preserve the native filter's pin ordering without changing its shared dialog list.
            dialogs.sort((a,b) -> {
                int ai = filter.pinnedDialogs.indexOfKey(a.id), bi = filter.pinnedDialogs.indexOfKey(b.id);
                if (ai < 0 && bi < 0) return 0;
                if (ai < 0) return 1; if (bi < 0) return -1;
                return Integer.compare(filter.pinnedDialogs.valueAt(ai), filter.pinnedDialogs.valueAt(bi));
            });
        }
        adapter.notifyDataSetChanged(); requestLayout();
    }

    private void observe(boolean enable) {
        if (observing == enable || account < 0) return;
        NotificationCenter center = NotificationCenter.getInstance(account);
        int[] ids = {NotificationCenter.dialogsNeedReload, NotificationCenter.updateInterfaces, NotificationCenter.dialogFiltersUpdated, NotificationCenter.mainUserInfoChanged};
        for (int id : ids) { if (enable) center.addObserver(this,id); else center.removeObserver(this,id); }
        observing = enable;
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); observe(true); refresh(); }
    @Override protected void onDetachedFromWindow() { observe(false); super.onDetachedFromWindow(); }
    @Override public void didReceivedNotification(int id, int account, Object... args) { if (account == this.account) refresh(); }
    @Override protected void onMeasure(int width, int height) {
        super.onMeasure(width, MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(76) * ((dialogs.size()+3)/4), MeasureSpec.EXACTLY));
    }

    private final class GridAdapter extends RecyclerListView.SelectionAdapter {
        @Override public int getItemCount() { return dialogs.size(); }
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder) { return owns(); }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            Cell cell = new Cell(getContext()); cell.setLayoutParams(new RecyclerView.LayoutParams(-1, AndroidUtilities.dp(76)));
            return new RecyclerListView.Holder(cell);
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) { ((Cell)holder.itemView).bind(dialogs.get(position)); }
    }

    private final class Cell extends FrameLayout {
        final BackupImageView image; final AvatarDrawable avatar = new AvatarDrawable(); final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int account, login; long did, owner, lastFrame; float online;
        TLRPC.Dialog dialog; TLRPC.User user;
        Cell(Context context) {
            super(context); setWillNotDraw(false);
            image = new BackupImageView(context); image.setRoundRadius(AndroidUtilities.dp(28));
            addView(image, LayoutHelper.createFrame(56,56,Gravity.CENTER,0,10,0,10));
        }
        void bind(TLRPC.Dialog dialog) {
            account=NiagramDirectChatsView.this.account; owner=NiagramDirectChatsView.this.owner; login=NiagramDirectChatsView.this.login;
            if (did != dialog.id) { online=0; lastFrame=0; }
            did=dialog.id; this.dialog=dialog; user=null;
            MessagesController controller=MessagesController.getInstance(account);
            if (DialogObject.isChatDialog(did)) {
                TLRPC.Chat chat=controller.getChat(-did); avatar.setInfo(account,chat);
                image.setImage(ImageLocation.getForChat(chat,ImageLocation.TYPE_SMALL),"50_50",avatar,chat);
                setContentDescription(chat==null?"":chat.title);
            } else {
                long uid=did;
                if (DialogObject.isEncryptedDialog(did)) { TLRPC.EncryptedChat chat=controller.getEncryptedChat(DialogObject.getEncryptedChatId(did)); uid=chat==null?0:chat.user_id; }
                user=controller.getUser(uid); avatar.setInfo(account,user);
                if (uid==owner) { avatar.setAvatarType(AvatarDrawable.AVATAR_TYPE_SAVED); image.setImage((ImageLocation)null,(String)null,avatar,user); setContentDescription(LocaleController.getString(R.string.SavedMessages)); }
                else { image.setImage(ImageLocation.getForUser(user,ImageLocation.TYPE_SMALL),"50_50",avatar,user); setContentDescription(UserObject.getUserName(user)); }
            }
            invalidate();
        }
        @Override protected boolean drawChild(Canvas canvas, View child, long time) {
            boolean result=super.drawChild(canvas,child,time);
            if (child!=image || dialog==null || !owns()) return result;
            if (dialog.unread_count>0 || dialog.unread_mark || dialog.unread_mentions_count>0) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(AndroidUtilities.dp(3)); paint.setColor(Theme.getColor(Theme.key_chats_unreadCounter));
                canvas.drawCircle(image.getLeft()+image.getWidth()/2f,image.getTop()+image.getHeight()/2f,AndroidUtilities.dp(29),paint);
            }
            boolean active=user!=null && user.id!=owner && !user.bot && !MessagesController.isSupportUser(user)
                    && ((user.status!=null && user.status.expires>ConnectionsManager.getInstance(account).getCurrentTime()) || MessagesController.getInstance(account).onlinePrivacy.containsKey(user.id));
            long now=SystemClock.elapsedRealtime(); float delta=Math.min(17,Math.max(0,now-lastFrame))/150f; lastFrame=now;
            online=active?Math.min(1,online+delta):Math.max(0,online-delta);
            if (online>0) {
                paint.setStyle(Paint.Style.FILL); paint.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                canvas.drawCircle(image.getRight()-AndroidUtilities.dp(10),image.getBottom()-AndroidUtilities.dp(6),AndroidUtilities.dp(7)*online,paint);
                paint.setColor(Theme.getColor(Theme.key_chats_onlineCircle));
                canvas.drawCircle(image.getRight()-AndroidUtilities.dp(10),image.getBottom()-AndroidUtilities.dp(6),AndroidUtilities.dp(5)*online,paint);
            }
            if ((active && online<1) || (!active && online>0)) invalidate();
            return result;
        }
    }
}
