package org.telegram.ui;

import android.content.Context;
import java.io.File;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.ui.Components.ChatAvatarContainer;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarMenu;
import android.graphics.drawable.Drawable;
import android.graphics.PorterDuff;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.style.CharacterStyle;
import android.text.style.URLSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NiagramMarkedStore;
import org.telegram.messenger.NiagramMarkedPeerLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatActionCell;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SizeNotifierFrameLayout;

import java.util.ArrayList;

/** BGram's local native-chat presentation, independent of the source chat's history. */
public class NiagramMarkedMessagesActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
    private final ArrayList<MessageObject> messages = new ArrayList<>();
    private final ArrayList<Row> rows = new ArrayList<>();
    private NiagramMarkedStore store;
    private RecyclerListView list;
    private Adapter adapter;
    private NiagramMarkedTypeActions typeActions;
    private NiagramMarkedRoundVideo roundVideo;
    private NiagramMarkedLinks markedLinks;
    private android.widget.FrameLayout loadingView;
    private TextView emptyView;
    private ChatAvatarContainer avatarContainer;
    private ActionBarMenuItem orderItem;
    private final java.util.LinkedHashMap<String, MessageObject> selection = new java.util.LinkedHashMap<>();
    private org.telegram.ui.Components.NumberTextView selectedCount;
    private ActionBarMenuItem rangeItem;
    private NiagramMarkedStore.PageCursor nextPage;
    private long displayedRevision = -1;
    private int totalCount, displayedOrder = -1;
    private boolean pageLoading, needsReload;
    private long generation;
    private boolean destroyed;
    private final long ordinaryDialog;
    private long owner;
    private int login;

    public NiagramMarkedMessagesActivity(int account) {
        this(account, 0);
    }

    public NiagramMarkedMessagesActivity(int account, long ordinaryDialog) {
        super();
        if (ordinaryDialog != 0 && DialogObject.isEncryptedDialog(ordinaryDialog)) throw new IllegalArgumentException("Ordinary dialog required");
        this.ordinaryDialog = ordinaryDialog;
        setCurrentAccount(account);
    }

    @Override
    public boolean onFragmentCreate() {
        if (!getUserConfig().isClientActivated() || !ordinaryDialogPolicyAllowed()) return false;
        owner = getUserConfig().getClientUserId();
        login = getUserConfig().loginTime;
        store = NiagramMarkedStore.getInstance(currentAccount);
        for (int event : playbackEvents) getNotificationCenter().addObserver(this, event);
        if (ordinaryDialog != 0) for (int event : ordinaryPolicyEvents) getNotificationCenter().addObserver(this, event);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewWallpapper);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.emojiLoaded);
        return super.onFragmentCreate();
    }

    private boolean ordinaryDialogPolicyAllowed() {
        if (ordinaryDialog == 0) return true;
        if (org.telegram.messenger.SharedConfig.isWaitingForPasscodeEnter
                || getMessagesController().isPeerNoForwards(ordinaryDialog)) return false;
        if (store != null) for (MessageObject message : messages)
            if (!store.isOrdinaryDialogMessageAllowed(message.messageOwner, ordinaryDialog)) return false;
        return true;
    }

    private boolean retireProtectedOrdinaryDialog() {
        if (ordinaryDialog == 0 || ordinaryDialogPolicyAllowed()) return false;
        // Retire only this new scoped viewer; global Marked behavior is intact.
        for (MessageObject message : messages) {
            if (PhotoViewer.isShowingImage(message) && PhotoViewer.getInstance().getCurrentMessageObject() == message) {
                PhotoViewer.getInstance().closePhoto(false, false); break;
            }
        }
        generation++;
        pageLoading = false;
        messages.clear(); rows.clear(); selection.clear();
        if (list != null) list.setVisibility(View.INVISIBLE);
        if (adapter != null) adapter.notifyDataSetChanged();
        if (roundVideo != null) roundVideo.onPause();
        if (parentLayout != null && parentLayout.getLastFragment() == this) finishFragment();
        else removeSelfFromStack();
        return true;
    }

    private boolean owns() {
        UserConfig user = getUserConfig();
        return !destroyed && !isPaused && store != null && store.ownsCurrentAccount()
                && owner > 0 && user.getClientUserId() == owner && user.loginTime == login
                && UserConfig.selectedAccount == currentAccount
                && !org.telegram.messenger.NiagramConfig.accountOff(currentAccount)
                && !org.telegram.messenger.SharedConfig.appLocked && ordinaryDialogPolicyAllowed();
    }

    @Override
    public View createView(Context context) {
        hasOwnBackground = true;
        Theme.createChatResources(context, false);
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(LocaleController.getString(R.string.BiftorMarkedMsg));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id != -1 && !owns()) return;
                if (id == -1) { if (!selection.isEmpty()) clearSelection(); else finishFragment(); }
                else if (id == 64) saveSelection();
                else if (id == 65) selectRange();
                else if (id == 66) {
                    if (!selection.isEmpty() && owns()) {
                        showDialog(org.telegram.ui.Components.ShareAlert.forNiagramSnapshots(getParentActivity(), NiagramMarkedMessagesActivity.this, selectedMessages(), getResourceProvider()));
                    }
                } else if (id == 67) removeSelection();
                else if (id == 1) refreshFromCache();
                else if (id == 22) {
                    int order = org.telegram.messenger.NiagramConfig.account(currentAccount).getInt("BIFTOR_MARKED_MESSAGES_ORDER", 0);
                    org.telegram.messenger.NiagramConfig.account(currentAccount).edit().putInt("BIFTOR_MARKED_MESSAGES_ORDER", order == 0 ? 1 : 0).apply();
                    updateOrderIcon();
                    reload();
                }
            }
        });
        actionBar.setTitle(null);
        avatarContainer = new ChatAvatarContainer(context, this, false, getResourceProvider());
        avatarContainer.setOccupyStatusBar(!AndroidUtilities.isTablet());
        avatarContainer.setTitle(LocaleController.getString(ordinaryDialog == 0 ? R.string.BiftorMarkedMsg : R.string.NiagramDialogBookmarks));
        avatarContainer.setSubtitle(LocaleController.getString(R.string.Loading));
        avatarContainer.setEnabled(false);
        AvatarDrawable avatar = new AvatarDrawable(getUserConfig().getCurrentUser());
        avatar.setAvatarType(AvatarDrawable.AVATAR_TYPE_SAVED);
        avatar.setScaleSize(1.5f);
        Drawable icon = context.getResources().getDrawable(R.drawable.menu_msg_mark).mutate();
        icon.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        avatar.setCustomIcon(icon);
        avatarContainer.getAvatarImageView().setImageDrawable(avatar);
        actionBar.addView(avatarContainer, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.LEFT | Gravity.TOP, 56, 0, 80, 0));
        ActionBarMenu menu = actionBar.createMenu();
        orderItem = menu.addItemWithWidth(22, R.drawable.msg_contacts_time, AndroidUtilities.dp(38));
        updateOrderIcon();
        ActionBarMenuItem more = menu.addItemWithWidth(0, R.drawable.ic_ab_other, AndroidUtilities.dp(38));
        more.addSubItem(1, R.drawable.msg_retry, LocaleController.getString(R.string.BiftorUpdateMarkMessages));
        ActionBarMenu mode = actionBar.createActionMode();
        selectedCount = new org.telegram.ui.Components.NumberTextView(context);
        selectedCount.setTextSize(18);
        selectedCount.setTypeface(AndroidUtilities.bold());
        selectedCount.setTextColor(Theme.getColor(Theme.key_actionBarActionModeDefaultIcon));
        mode.addView(selectedCount, LayoutHelper.createLinear(0, -1, 1f, 65, 0, 0, 0));
        mode.addItemWithWidth(64, R.drawable.biftor_save_to_cloud_big, AndroidUtilities.dp(50));
        rangeItem = mode.addItemWithWidth(65, R.drawable.biftor_batch_selection, AndroidUtilities.dp(50));
        rangeItem.setVisibility(View.GONE);
        mode.addItemWithWidth(66, R.drawable.msg_forward, AndroidUtilities.dp(50));
        mode.addItemWithWidth(67, R.drawable.msg_resetmark, AndroidUtilities.dp(50));
        SizeNotifierFrameLayout background = new MarkedBackground(context);
        background.setBackgroundImage(Theme.getCachedWallpaper(), Theme.isWallpaperMotion());
        fragmentView = background;
        list = new RecyclerListView(context);
        LinearLayoutManager manager = new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false);
        manager.setStackFromEnd(true);
        list.setLayoutManager(manager);
        list.setClipToPadding(false);
        list.setPadding(0, AndroidUtilities.dp(4), 0, AndroidUtilities.dp(3));
        list.setItemAnimator(null);
        list.setAdapter(adapter = new Adapter());
        list.setOnItemClickListener((view, position) -> {
            position -= loadingOffset();
            if (position < 0 || position >= rows.size()) return;
            MessageObject message = rows.get(position).message;
            if (message == null) return;
            if (!selection.isEmpty()) selectMessage(message); else menu(message);
        });
        list.setOnItemLongClickListener((view, position) -> {
            position -= loadingOffset();
            if (position < 0 || position >= rows.size() || rows.get(position).message == null) return false;
            selectMessage(rows.get(position).message); return true;
        });
        background.addView(list, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        if (markedLinks != null) markedLinks.onDestroy();
        markedLinks = new NiagramMarkedLinks(this, currentAccount, owner, login, this::owns);
        typeActions = new NiagramMarkedTypeActions(this, currentAccount, owner, login, this::owns, this::mediaFile);
        if (roundVideo != null) roundVideo.onDestroy();
        roundVideo = new NiagramMarkedRoundVideo(this, currentAccount, owner, login, background, list, this::owns);
        list.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (roundVideo != null) roundVideo.updatePosition();
        });
        emptyView = new TextView(context);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setTextColor(Theme.getColor(Theme.key_chat_serviceText));
        emptyView.setTextSize(14);
        emptyView.setText(LocaleController.getString("BiftorNoMsgs"));
        emptyView.setBackground(Theme.createServiceDrawable(AndroidUtilities.dp(6), emptyView, background));
        emptyView.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(16), AndroidUtilities.dp(16), AndroidUtilities.dp(16));
        background.addView(emptyView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 24, 0, 24, 0));
        loadingView = new android.widget.FrameLayout(context);
        loadingView.setVisibility(View.INVISIBLE);
        background.addView(loadingView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        View service = new View(context);
        service.setBackground(Theme.createServiceDrawable(AndroidUtilities.dp(18), service, background));
        loadingView.addView(service, LayoutHelper.createFrame(36, 36, Gravity.CENTER));
        org.telegram.ui.Components.RadialProgressView progress = new org.telegram.ui.Components.RadialProgressView(context);
        progress.setSize(AndroidUtilities.dp(28)); progress.setProgressColor(Theme.getColor(Theme.key_chat_serviceText));
        loadingView.addView(progress, LayoutHelper.createFrame(32, 32, Gravity.CENTER));
        emptyView.setOnClickListener(view -> reload());
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                updateVisibleCells();
                if (dy < 0 && ((LinearLayoutManager) list.getLayoutManager()).findFirstVisibleItemPosition() <= 5) loadOlder();
            }
            @Override
            public void onScrollStateChanged(RecyclerView recyclerView, int state) {
                if (roundVideo != null) roundVideo.updatePosition();
            }
        });
        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (retireProtectedOrdinaryDialog()) return;
        if (fragmentView instanceof SizeNotifierFrameLayout) {
            SizeNotifierFrameLayout background = (SizeNotifierFrameLayout) fragmentView;
            background.setBackgroundImage(Theme.getCachedWallpaper(), Theme.isWallpaperMotion());
            background.onResume();
        }
        if (roundVideo != null) roundVideo.onResume();
        int order = org.telegram.messenger.NiagramConfig.account(currentAccount).getInt("BIFTOR_MARKED_MESSAGES_ORDER", 0);
        if (needsReload || messages.isEmpty() || displayedRevision != store.getRevision() || displayedOrder != order) reload();
        else updateVisibleCells();
    }

    @Override
    public void onPause() {
        generation++;
        pageLoading = false;
        if (roundVideo != null) roundVideo.onPause();
        if (markedLinks != null) markedLinks.cancelPending();
        if (fragmentView instanceof SizeNotifierFrameLayout) ((SizeNotifierFrameLayout) fragmentView).onPause();
        super.onPause();
    }

    @Override
    public void onRemoveFromParent() {
        if (roundVideo != null) roundVideo.onPause();
        if (markedLinks != null) markedLinks.cancelPending();
        super.onRemoveFromParent();
    }

    @Override
    public void onFragmentDestroy() {
        if (roundVideo != null) roundVideo.onDestroy();
        roundVideo = null;
        if (markedLinks != null) markedLinks.onDestroy();
        markedLinks = null;
        for (int event : playbackEvents) getNotificationCenter().removeObserver(this, event);
        if (ordinaryDialog != 0) for (int event : ordinaryPolicyEvents) getNotificationCenter().removeObserver(this, event);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewWallpapper);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.emojiLoaded);
        destroyed = true;
        generation++;
        super.onFragmentDestroy();
    }

    private static final class ScrollAnchor {
        final long uid; final int mid, offset;
        ScrollAnchor(long uid, int mid, int offset) { this.uid = uid; this.mid = mid; this.offset = offset; }
    }

    private ScrollAnchor captureAnchor() {
        if (list == null || rows.isEmpty()) return null;
        LinearLayoutManager manager = (LinearLayoutManager) list.getLayoutManager();
        int first = manager.findFirstVisibleItemPosition();
        if (first < 0) return null;
        int position = Math.max(loadingOffset(), first);
        if (position - loadingOffset() >= rows.size()) return null;
        View view = manager.findViewByPosition(position);
        MessageObject message = rows.get(position - loadingOffset()).message;
        return view == null ? null : new ScrollAnchor(message.getDialogId(), message.getId(), view.getTop() - list.getPaddingTop());
    }

    private int anchorPosition(ArrayList<MessageObject> items, ScrollAnchor anchor) {
        if (anchor == null) return -1;
        for (int i = 0; i < items.size(); i++) {
            MessageObject message = items.get(i);
            if (message.getDialogId() == anchor.uid && message.getId() == anchor.mid) return i;
        }
        return -1;
    }

    private void updateHeader() {
        String loaded = formatMarkedCount(messages.size());
        avatarContainer.setSubtitle(messages.size() == totalCount ? loaded : loaded + ", " + formatMarkedCount(totalCount));
        orderItem.setVisibility(messages.isEmpty() ? View.GONE : View.VISIBLE);
        emptyView.setText(LocaleController.getString("BiftorNoMsgs"));
        emptyView.setVisibility(messages.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void bindLoaded(ArrayList<MessageObject> loaded, NiagramMarkedStore.Page page, ScrollAnchor anchor, long request) {
        NiagramMarkedPeerLoader.load(currentAccount, owner, login, loaded, (hydrated, error) -> {
            if (destroyed || request != generation || list == null || !owns()) return;
            pageLoading = false;
            if (error != null) { showLoadError(); return; }
            needsReload = false;
            messages.clear(); messages.addAll(hydrated);
            rows.clear();
            // Actual local message/service rows, without artificial date rows or source-history navigation.
            for (MessageObject message : messages) rows.add(new Row(message));
            nextPage = page.next; totalCount = page.total;
            displayedRevision = page.revision; displayedOrder = page.order;
            selection.keySet().retainAll(new java.util.HashSet<>(selectionKeys(messages)));
            for (MessageObject message : messages) if (selection.containsKey(selectionKey(message))) selection.put(selectionKey(message), message);
            setInitialLoading(false);
            adapter.notifyDataSetChanged();
            if (!selection.isEmpty()) refreshSelection(); else if (actionBar.isActionModeShowed()) clearSelection();
            updateHeader();
            int position = anchorPosition(messages, anchor);
            if (position >= 0) ((LinearLayoutManager) list.getLayoutManager()).scrollToPositionWithOffset(position + loadingOffset(), anchor.offset);
            else if (!rows.isEmpty()) list.scrollToPosition(adapter.getItemCount() - 1);
            AndroidUtilities.runOnUIThread(this::updateVisibleCells);
        });
    }

    private ArrayList<String> selectionKeys(ArrayList<MessageObject> items) {
        ArrayList<String> keys = new ArrayList<>();
        for (MessageObject message : items) keys.add(selectionKey(message));
        return keys;
    }

    private void loadMarkedPage(NiagramMarkedStore.PageCursor cursor, NiagramMarkedStore.Callback<NiagramMarkedStore.Page> callback) {
        if (ordinaryDialog == 0) store.loadPage(cursor, callback);
        else store.loadOrdinaryDialogPage(ordinaryDialog, cursor, callback);
    }

    private void loadToAnchor(NiagramMarkedStore.PageCursor cursor, ArrayList<MessageObject> pending, ScrollAnchor anchor, long request) {
        loadMarkedPage(cursor, (page, error) -> {
            if (destroyed || request != generation || list == null || !owns()) return;
            if (error != null) { pageLoading = false; showLoadError(); return; }
            pending.addAll(0, page.messages);
            if (anchor != null && page.contains(anchor.uid, anchor.mid) && anchorPosition(pending, anchor) < 0 && page.next != null) {
                loadToAnchor(page.next, pending, anchor, request);
            } else bindLoaded(pending, page, anchor, request);
        });
    }

    private void reload() {
        if (store == null || list == null || destroyed || !owns()) return;
        final ScrollAnchor anchor = captureAnchor();
        final long request = ++generation;
        pageLoading = true;
        needsReload = true;
        setInitialLoading(messages.isEmpty());
        loadToAnchor(null, new ArrayList<>(), anchor, request);
    }

    private void loadOlder() {
        if (!owns() || pageLoading || nextPage == null) return;
        final long request = generation;
        final ScrollAnchor anchor = captureAnchor();
        pageLoading = true;
        loadMarkedPage(nextPage, (page, error) -> {
            if (destroyed || request != generation || list == null || !owns()) return;
            if (error != null) { pageLoading = false; reload(); return; }
            NiagramMarkedPeerLoader.load(currentAccount, owner, login, page.messages, (hydrated, peerError) -> {
                if (destroyed || request != generation || list == null || !owns()) return;
                pageLoading = false;
                if (peerError != null) { showLoadError(); return; }
                messages.addAll(0, hydrated);
                for (int i = 0; i < hydrated.size(); i++) rows.add(i, new Row(hydrated.get(i)));
                nextPage = page.next; totalCount = page.total;
                adapter.notifyDataSetChanged(); // The original leading loading row disappears at the final page.
                updateHeader();
                int position = anchorPosition(messages, anchor);
                if (position >= 0) ((LinearLayoutManager) list.getLayoutManager()).scrollToPositionWithOffset(position + loadingOffset(), anchor.offset);
                AndroidUtilities.runOnUIThread(this::updateVisibleCells);
            });
        });
    }

    private void refreshFromCache() {
        if (!owns() || pageLoading) return;
        if (ordinaryDialog != 0) { reload(); return; }
        final long request = ++generation;
        pageLoading = true;
        needsReload = true;
        store.refreshFromCache((updated, error) -> {
            if (destroyed || request != generation || !owns()) return;
            pageLoading = false;
            if (error != null) showLoadError(); else reload();
        });
    }

    private int loadingOffset() { return !messages.isEmpty() && nextPage != null ? 1 : 0; }

    private void setInitialLoading(boolean loading) {
        if (loadingView != null) loadingView.setVisibility(loading ? View.VISIBLE : View.INVISIBLE);
        if (loading && emptyView != null) emptyView.setVisibility(View.GONE);
    }

    private void showLoadError() {
        setInitialLoading(false);
        emptyView.setText(LocaleController.getString(R.string.ErrorOccurred));
        emptyView.setVisibility(messages.isEmpty() ? View.VISIBLE : View.GONE);
        BulletinFactory.of(this).createErrorBulletin(LocaleController.getString(R.string.ErrorOccurred)).show();
    }

    private static boolean isServiceMessage(MessageObject message) {
        return message != null && (message.contentType == 1 || message.messageOwner.action != null);
    }

    private final class MarkedBackground extends SizeNotifierFrameLayout {
        MarkedBackground(Context context) {
            super(context);
            // The classic navigation host already excludes its action/status
            // bars from this fragment's viewport. Do not clip them a second time.
            setOccupyStatusBar(false);
        }
        @Override protected boolean isActionBarVisible() { return false; }
        @Override protected boolean useRootView() { return false; }
    }

    private void updateVisibleCells() {
        if (list == null) return;
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof ChatMessageCell) {
                ChatMessageCell cell = (ChatMessageCell) child;
                int clipped = Math.max(0, -child.getTop());
                int visible = Math.min(child.getMeasuredHeight() - clipped, list.getHeight());
                cell.setVisiblePart(clipped, Math.max(0, visible), list.getHeight(), 0,
                        child.getY(), list.getWidth(), list.getHeight(), 0, 0, 0);
                cell.invalidate();
            } else if (child instanceof ChatActionCell) {
                ((ChatActionCell) child).setVisiblePart(child.getY(), list.getHeight());
                child.invalidate();
            } else if (child instanceof org.telegram.ui.Cells.ChatLoadingCell) {
                ((org.telegram.ui.Cells.ChatLoadingCell) child).setVisiblePart(child.getY(), list.getHeight());
            }
        }
        if (roundVideo != null) roundVideo.updatePosition();
    }

    private boolean matches(MessageObject a, MessageObject b) {
        return a != null && b != null && a.currentAccount == b.currentAccount
                && a.getDialogId() == b.getDialogId() && a.getId() == b.getId();
    }

    private static boolean hidesOncePhoto(MessageObject message) {
        return message != null && message.niagramMarkedSnapshot && message.messageOwner != null
                && message.messageOwner.niagramMarkedOncePhoto;
    }

    private final PhotoViewer.PhotoViewerProvider photoProvider = new PhotoViewer.EmptyPhotoViewerProvider() {
        @Override
        public PhotoViewer.PlaceProviderObject getPlaceForPhoto(MessageObject message, TLRPC.FileLocation location,
                                                                int index, boolean needPreview, boolean closing) {
            if (list == null) return null;
            for (int i = 0; i < list.getChildCount(); i++) {
                View child = list.getChildAt(i);
                MessageObject shown;
                ImageReceiver receiver;
                if (child instanceof ChatMessageCell) {
                    ChatMessageCell cell = (ChatMessageCell) child;
                    shown = cell.getMessageObject(); receiver = cell.getPhotoImage();
                } else if (child instanceof ChatActionCell) {
                    ChatActionCell cell = (ChatActionCell) child;
                    shown = cell.getMessageObject(); receiver = cell.getPhotoImage();
                } else continue;
                if (message != null ? !matches(shown, message) : !matchesLocation(shown, location)) continue;
                // A closing animation must not briefly paint the opened photo over its cover.
                if (closing && hidesOncePhoto(shown)) return null;
                int[] coordinates = new int[2];
                child.getLocationInWindow(coordinates);
                PhotoViewer.PlaceProviderObject place = new PhotoViewer.PlaceProviderObject();
                place.viewX = coordinates[0];
                place.viewY = coordinates[1];
                place.parentView = list;
                place.imageReceiver = receiver;
                place.thumb = place.imageReceiver.getBitmapSafe();
                place.radius = place.imageReceiver.getRoundRadius();
                return place;
            }
            return null;
        }

        @Override
        public void willHidePhotoViewer() {
            if (list == null) return;
            for (int i = 0; i < list.getChildCount(); i++) {
                View child = list.getChildAt(i);
                if (child instanceof ChatMessageCell) ((ChatMessageCell) child).getPhotoImage().setVisible(true, true);
                else if (child instanceof ChatActionCell) ((ChatActionCell) child).getPhotoImage().setVisible(true, true);
            }
        }
    };

    private void openMedia(MessageObject message) {
        if (destroyed || !owns() || !message.niagramMarkedSnapshot) return;
        if (typeActions != null && typeActions.openSpecial(message)) return;
        if (message.isPhoto() || message.isVideo() || message.isGif()) {
            PhotoViewer.getInstance().setParentActivity(this, getResourceProvider());
            // Zero history IDs are BGram's local-view path, independent of the source chat.
            PhotoViewer.getInstance().openPhoto(message, (ChatActivity) null, 0L, 0L, 0L, photoProvider);
        } else if (message.isVoice() || message.isMusic() || message.isRoundVideo()) {
            playMarkedAudio(message, false);
        } else {
            File file = mediaFile(message);
            if (file != null) AndroidUtilities.openForView(file, message.getFileName(), message.getMimeType(), getParentActivity(), getResourceProvider(), false);
        }
    }

    private boolean playMarkedAudio(MessageObject message, boolean muted) {
        if (!owns() || message == null || message.currentAccount != currentAccount || !message.niagramMarkedSnapshot) return false;
        if (!NiagramMarkedPlayback.prepare(currentAccount, owner, login, message, this::owns)) return false;
        if (message.isRoundVideo()) return roundVideo != null && roundVideo.playIfRound(message, muted);
        if (message.isVoice()) {
            boolean played = MediaController.getInstance().playMessage(message, muted);
            MediaController.getInstance().setVoiceMessagesPlaylist(null, false);
            return played;
        }
        if (message.isMusic()) return MediaController.getInstance().setPlaylist(messages, message, 0L);
        return false;
    }

    private void openSource(MessageObject message) {
        if (destroyed || !owns()) return;
        Bundle args = new Bundle();
        long dialog = message.getDialogId();
        if (DialogObject.isEncryptedDialog(dialog)) args.putInt("enc_id", DialogObject.getEncryptedChatId(dialog));
        else if (dialog > 0) args.putLong("user_id", dialog);
        else args.putLong("chat_id", -dialog);
        args.putInt("message_id", message.getId());
        openExplicitChat(args, dialog);
    }

    private void openExplicitChat(Bundle args, long dialog) {
        Runnable open = () -> {
            if (destroyed || !owns() || !getMessagesController().checkCanOpenChat(args, this)) return;
            ChatActivity chat = new ChatActivity(args);
            chat.setCurrentAccount(currentAccount);
            presentFragment(chat);
        };
        if (org.telegram.messenger.NiagramDialogFlags.isHidden(currentAccount, dialog)) {
            org.telegram.messenger.NiagramHiddenChats.open(this, currentAccount, session -> {
                if (session.validFor(currentAccount)) open.run();
            });
        } else open.run();
    }

    private void menu(MessageObject message) {
        if (getParentActivity() == null || destroyed || !owns()) return;
        ArrayList<CharSequence> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        CharSequence text = message.caption != null ? message.caption : message.messageText;
        if ((message.type == 0 || message.caption != null) && !TextUtils.isEmpty(text)) addMenuAction(labels, actions, R.string.Copy, () -> AndroidUtilities.addToClipboard(copyText(message, text)));
        addMenuAction(labels, actions, R.string.BiftorRemoveMarkedMsg, () -> store.remove(message.getDialogId(), message.getId(), (removed, error) -> {
            if (destroyed || !owns()) return;
            if (error == null) reload();
            else BulletinFactory.of(this).createErrorBulletin(LocaleController.getString(R.string.ErrorOccurred)).show();
        }));
        addMenuAction(labels, actions, R.string.BiftorShowInChat, () -> openSource(message));
        if (typeActions != null) typeActions.appendMenu(message, labels, actions);
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(R.string.Message)).setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> {
            if (!destroyed && owns() && which >= 0 && which < actions.size()) actions.get(which).run();
        }).create());
    }

    private CharSequence copyText(MessageObject message, CharSequence text) {
        long author = message.getFromChatId();
        String name = "";
        if (author > 0) {
            TLRPC.User user = getMessagesController().getUser(author);
            if (user != null) name = org.telegram.messenger.ContactsController.formatName(user.first_name, user.last_name);
        } else if (author < 0) {
            TLRPC.Chat chat = getMessagesController().getChat(-author);
            if (chat != null && chat.title != null) name = chat.title;
        }
        return TextUtils.isEmpty(name) ? text : name + ":\n" + text;
    }

    private void addMenuAction(ArrayList<CharSequence> labels, ArrayList<Runnable> actions, int title, Runnable action) {
        labels.add(LocaleController.getString(title)); actions.add(action);
    }

    private File mediaFile(MessageObject message) {
        if (message == null || !message.niagramMarkedSnapshot || message.currentAccount != currentAccount) return null;
        if (!TextUtils.isEmpty(message.messageOwner.attachPath)) {
            File file = new File(message.messageOwner.attachPath);
            if (file.isFile()) return file;
        }
        FileLoader loader = FileLoader.getInstance(currentAccount);
        File file = loader.getPathToMessage(message.messageOwner);
        if (file.isFile()) return file;
        file = loader.getPathToMessage(message.messageOwner, true, true);
        return file.isFile() ? file : null;
    }

    private final ChatMessageCell.ChatMessageCellDelegate cellDelegate = new ChatMessageCell.ChatMessageCellDelegate() {
        @Override
        public boolean canPerformActions() { return owns() && selection.isEmpty(); }
        @Override public boolean hasSelectedMessages() { return !selection.isEmpty(); }
        @Override
        public void didPressImage(ChatMessageCell cell, float x, float y, boolean fullPreview) { openMedia(cell.getMessageObject()); }
        @Override
        public void didLongPress(ChatMessageCell cell, float x, float y) { selectMessage(cell.getMessageObject()); }
        @Override
        public void didPressOther(ChatMessageCell cell, float x, float y) { menu(cell.getMessageObject()); }
        @Override
        public void needOpenWebView(MessageObject message, String url, String title, String description, String originalUrl, int w, int h) {
            if (!destroyed && owns()) org.telegram.ui.Components.EmbedBottomSheet.show(
                    NiagramMarkedMessagesActivity.this, message, photoProvider, title, description, originalUrl, url, w, h, false);
        }
        @Override
        public boolean needPlayMessage(ChatMessageCell cell, MessageObject message, boolean muted) {
            return playMarkedAudio(message, muted);
        }
        @Override
        public void didPressUrl(ChatMessageCell cell, CharacterStyle span, boolean longPress) {
            if (markedLinks != null) markedLinks.press(cell.getMessageObject(), span, longPress);
        }
        @Override
        public void didPressUserAvatar(ChatMessageCell cell, TLRPC.User user, float x, float y, boolean asForward) {
            if (user == null || user.id == owner) return;
            Bundle args = new Bundle();
            args.putLong("user_id", user.id);
            if (destroyed || !owns()) return;
            ProfileActivity profile = new ProfileActivity(args);
            profile.setCurrentAccount(currentAccount);
            presentFragment(profile);
        }
        @Override
        public void didPressChannelAvatar(ChatMessageCell cell, TLRPC.Chat chat, int postId, float x, float y, boolean asForward) {
            if (chat == null || !owns()) return;
            Bundle args = new Bundle(); args.putLong("chat_id", chat.id);
            if (postId != 0) args.putInt("message_id", postId);
            openExplicitChat(args, -chat.id);
        }
        @Override
        public void didPressInstantButton(ChatMessageCell cell, int type) {
            if (!owns()) return;
            MessageObject message = cell.getMessageObject();
            if (typeActions != null && typeActions.pressInstant(message, type)) return;
            if (message == null || message.messageOwner.media == null) return;
            TLRPC.WebPage page = message.messageOwner.media.webpage;
            if (page == null) return;
            if (type == 0 && page.cached_page != null) {
                ArticleViewer viewer = ArticleViewer.getInstance();
                viewer.setParentActivity(getParentActivity(), NiagramMarkedMessagesActivity.this);
                viewer.open(message);
            } else if (!TextUtils.isEmpty(page.url)) Browser.openUrl(getParentActivity(), page.url);
        }
        @Override
        public void didPressReplyMessage(ChatMessageCell cell, int id, float x, float y, boolean longpress) {
            if (!owns()) return;
            MessageObject message = cell.getMessageObject();
            if (message != null && message.messageOwner.replyMessage != null) {
                MessageObject reply = new MessageObject(currentAccount, message.messageOwner.replyMessage, false, false);
                openSource(reply);
            }
        }

    };

    private boolean matchesLocation(MessageObject message, TLRPC.FileLocation location) {
        if (message == null || location == null || message.photoThumbs == null) return false;
        for (TLRPC.PhotoSize size : message.photoThumbs) {
            if (size.location != null && size.location.volume_id == location.volume_id && size.location.local_id == location.local_id) return true;
        }
        return false;
    }

    private final ChatActionCell.ChatActionCellDelegate actionDelegate = new ChatActionCell.ChatActionCellDelegate() {
        @Override public BaseFragment getBaseFragment() { return NiagramMarkedMessagesActivity.this; }
        @Override public void didClickImage(ChatActionCell cell) {
            if (!owns()) return;
            MessageObject message = cell.getMessageObject();
            if (message == null || !message.niagramMarkedSnapshot) return;
            PhotoViewer viewer = PhotoViewer.getInstance();
            viewer.setParentActivity(NiagramMarkedMessagesActivity.this, getResourceProvider());
            TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(message.photoThumbs, 640);
            if (size != null && message.messageOwner.action != null && message.messageOwner.action.photo != null) {
                viewer.openPhoto(size.location, ImageLocation.getForPhoto(size, message.messageOwner.action.photo), photoProvider);
            } else viewer.openPhoto(message, (ChatActivity) null, 0L, 0L, 0L, photoProvider);
        }
    };

    private final class Adapter extends RecyclerListView.SelectionAdapter {
        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) { return holder.itemView instanceof ChatMessageCell || holder.itemView instanceof ChatActionCell; }
        @Override
        public int getItemCount() { return rows.size() + loadingOffset(); }
        @Override
        public int getItemViewType(int position) { return position < loadingOffset() ? 4 : isServiceMessage(rows.get(position - loadingOffset()).message) ? 1 : 0; }
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            View view;
            if (type == 4) {
                view = new org.telegram.ui.Cells.ChatLoadingCell(parent.getContext(), fragmentView, getResourceProvider());
            } else if (type == 1) {
                ChatActionCell cell = new ChatActionCell(parent.getContext(), false, getResourceProvider());
                cell.setDelegate(actionDelegate);
                view = cell;
            }
            else {
                ChatMessageCell cell = new ChatMessageCell(parent.getContext(), currentAccount) {
                    @Override protected boolean checkNeedDrawShareButton(MessageObject message) { return false; }

                    private final Paint coverPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    private Drawable onceIcon;

                    private boolean drawOncePhotoCover(Canvas canvas) {
                        if (!hidesOncePhoto(getMessageObject())) return false;
                        ImageReceiver image = getPhotoImage();
                        float x = image.getImageX();
                        float y = image.getImageY();
                        float width = image.getImageWidth();
                        float height = image.getImageHeight();
                        if (width <= 0 || height <= 0) return true;
                        float radius = AndroidUtilities.dp(12);
                        coverPaint.setColor(0xff43494f);
                        canvas.drawRoundRect(x, y, x + width, y + height, radius, radius, coverPaint);

                        if (onceIcon == null) {
                            Drawable icon = getContext().getDrawable(R.drawable.mini_viewonce);
                            if (icon != null) {
                                onceIcon = icon.mutate();
                                onceIcon.setTint(Color.WHITE);
                            }
                        }
                        if (onceIcon != null) {
                            int size = AndroidUtilities.dp(22);
                            int left = Math.round(x + (width - size) / 2);
                            int top = Math.round(y + (height - size) / 2);
                            onceIcon.setBounds(left, top, left + size, top + size);
                            onceIcon.draw(canvas);
                        }
                        return true;
                    }

                    @Override protected boolean drawPhotoImage(Canvas canvas) {
                        return drawOncePhotoCover(canvas) || super.drawPhotoImage(canvas);
                    }

                    @Override public void drawBlurredPhoto(Canvas canvas) {
                        if (!drawOncePhotoCover(canvas)) super.drawBlurredPhoto(canvas);
                    }
                };
                cell.setDelegate(cellDelegate);
                cell.isChat = true;
                cell.setResourcesProvider(getResourceProvider());
                view = cell;
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }
        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            if (holder.itemView instanceof org.telegram.ui.Cells.ChatLoadingCell) {
                // Original f8 Q is never assigned; its top44dp loading cell keeps progress hidden.
                ((org.telegram.ui.Cells.ChatLoadingCell) holder.itemView).setProgressVisible(false);
                return;
            }
            Row row = rows.get(position - loadingOffset());
            if (holder.itemView instanceof ChatActionCell) {
                ChatActionCell cell = (ChatActionCell) holder.itemView;
                cell.setMessageObject(row.message);
                cell.setAlpha(1f);
            }
            else {
                ChatMessageCell cell = (ChatMessageCell) holder.itemView;
                cell.setMessageObject(row.message, null, false, false, true);
                updateSelection(cell);
            }
        }
    }

    private static final class Row {
        final MessageObject message;
        Row(MessageObject message) { this.message = message; }
    }

    private String selectionKey(MessageObject message) { return message.getDialogId() + ":" + message.getId(); }

    private void selectMessage(MessageObject message) {
        if (message == null || isServiceMessage(message) || destroyed || !owns()) return;
        String key = selectionKey(message);
        if (selection.containsKey(key)) selection.remove(key);
        else if (selection.size() < 500) selection.put(key, message);
        refreshSelection();
    }

    private void refreshSelection() {
        if (selection.isEmpty()) actionBar.hideActionMode(); else actionBar.showActionMode();
        selectedCount.setNumber(selection.size(), true);
        rangeItem.setVisibility(selection.size() > 1 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof ChatMessageCell) updateSelection((ChatMessageCell) child);
        }
    }

    private void updateSelection(ChatMessageCell cell) {
        MessageObject message = cell.getMessageObject();
        boolean selected = message != null && selection.containsKey(selectionKey(message));
        cell.setCheckPressed(!selection.isEmpty(), selected);
        cell.setHighlighted(selected);
        cell.setBackgroundColor(selected ? Theme.getColor(Theme.key_chat_selectedBackground) : Color.TRANSPARENT);
    }

    private void clearSelection() { selection.clear(); refreshSelection(); }

    private ArrayList<MessageObject> selectedMessages() {
        ArrayList<MessageObject> result = new ArrayList<>();
        for (MessageObject message : messages) if (selection.containsKey(selectionKey(message))) result.add(message);
        return result;
    }

    private void selectRange() {
        if (destroyed || !owns()) return;
        int first = -1, last = -1;
        for (int i = 0; i < messages.size(); i++) if (selection.containsKey(selectionKey(messages.get(i)))) {
            if (first < 0) first = i; last = i;
        }
        if (first < 0 || last <= first) return;
        for (int i = first; i <= last && selection.size() < 500; i++) {
            MessageObject message = messages.get(i); if (!isServiceMessage(message)) selection.put(selectionKey(message), message);
        }
        refreshSelection();
    }

    private void saveSelection() {
        if (destroyed || selection.isEmpty() || !owns()) return;
        ArrayList<MessageObject> selected = selectedMessages();
        selected.removeIf(message -> message.getId() <= 0);
        if (selected.isEmpty()) return;
        getSendMessagesHelper().sendMessage(selected, getUserConfig().getClientUserId(), true, true, true, 0, 0);
        // The native sender owns enqueue/failure reporting; do not claim server delivery here.
    }

    private void removeSelection() {
        if (destroyed || selection.isEmpty() || !owns()) return;
        final ArrayList<MessageObject> selected = selectedMessages();
        // Original BGram unmarks the selection immediately; no additional confirmation flow.
        store.removeBatch(selected, (removed, error) -> {
            if (destroyed || !owns()) return;
            if (error == null) { clearSelection(); reload(); }
            else BulletinFactory.of(this).createErrorBulletin(LocaleController.getString(R.string.ErrorOccurred)).show();
        });
    }

    @Override public boolean onBackPressed(boolean invoked) {
        if (!selection.isEmpty()) { clearSelection(); return false; }
        return super.onBackPressed(invoked);
    }

    private static final int[] ordinaryPolicyEvents = {NotificationCenter.updateInterfaces, NotificationCenter.chatInfoDidLoad, NotificationCenter.userInfoDidLoad};

    private static final int[] playbackEvents = {
            NotificationCenter.messagePlayingDidStart, NotificationCenter.messagePlayingPlayStateChanged,
            NotificationCenter.messagePlayingDidReset, NotificationCenter.messagePlayingProgressDidChanged};

    @Override
    public void didReceivedNotification(int event, int account, Object... args) {
        if (!destroyed && retireProtectedOrdinaryDialog()) return;
        if (destroyed || list == null || !owns()) return;
        if (event == NotificationCenter.didSetNewWallpapper && fragmentView instanceof SizeNotifierFrameLayout) {
            ((SizeNotifierFrameLayout) fragmentView).setBackgroundImage(Theme.getCachedWallpaper(), Theme.isWallpaperMotion());
        }
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        for (int i = 0; i < list.getChildCount(); i++) {
            View view = list.getChildAt(i);
            if (!(view instanceof ChatMessageCell)) { view.invalidate(); continue; }
            ChatMessageCell cell = (ChatMessageCell) view;
            MessageObject message = cell.getMessageObject();
            if (event == NotificationCenter.messagePlayingProgressDidChanged && matches(message, playing)) {
                message.audioProgress = playing.audioProgress;
                message.audioProgressSec = playing.audioProgressSec;
                message.audioPlayerDuration = playing.audioPlayerDuration;
                cell.updatePlayingMessageProgress();
            } else {
                cell.updateButtonState(false, true, false);
                cell.invalidate();
            }
        }
        if (roundVideo != null) roundVideo.onPlayback(event);
    }

    private String formatMarkedCount(int count) {
        boolean exact = org.telegram.messenger.NiagramConfig.account(currentAccount)
                .getBoolean("BIFTOR_SHOW_THE_REAL_NUMBER_MEMBERS", false);
        if (exact) {
            java.util.Locale locale = LocaleController.getInstance().getCurrentLocale();
            return java.text.NumberFormat.getNumberInstance(locale == null ? java.util.Locale.US : locale).format(count);
        }
        return LocaleController.formatShortNumber(count, new int[1]);
    }

    private void updateOrderIcon() {
        if (orderItem == null) return;
        int order = org.telegram.messenger.NiagramConfig.account(currentAccount).getInt("BIFTOR_MARKED_MESSAGES_ORDER", 0);
        orderItem.setIcon(order == 0 ? R.drawable.msg_contacts_time : R.drawable.msg_contacts_name);
    }

}
