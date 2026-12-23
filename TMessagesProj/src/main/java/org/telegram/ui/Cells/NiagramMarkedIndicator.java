package org.telegram.ui.Cells;

import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NiagramMarkedStore;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;
import java.util.WeakHashMap;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;

/** BGram's marked bubble shadow, including ordinary chats, with no drawing-time storage work. */
public final class NiagramMarkedIndicator {
    // Accessed only on the Android UI thread; detached cells never stay registered.
    private static final WeakHashMap<NiagramMarkedIndicator, Boolean> live = new WeakHashMap<>();

    private final ChatMessageCell cell;
    private final int account;
    private final Supplier<MessageObject> current;
    private final int shadowInId;
    private final int shadowOutId;
    private final IntUnaryOperator color;
    private Drawable shadowIn;
    private Drawable shadowOut;
    private MessageObject bound;
    private long boundDialog;
    private int boundMid;
    private NiagramMarkedStore store;
    private long owner;
    private int login;
    private long generation;
    private long stateRevision = -1;
    private boolean attached;
    private boolean marked;

    public NiagramMarkedIndicator(ChatMessageCell cell, int account, Supplier<MessageObject> current,
            int shadowInId, int shadowOutId, IntUnaryOperator color) {
        this.cell = cell;
        this.account = account;
        this.current = current;
        this.shadowInId = shadowInId;
        this.shadowOutId = shadowOutId;
        this.color = color;
    }

    private boolean owns() {
        if (!attached || bound == null || current.get() != bound || bound.messageOwner == null
                || bound.currentAccount != account || bound.getDialogId() != boundDialog
                || bound.getId() != boundMid || UserConfig.selectedAccount != account) return false;
        UserConfig config = UserConfig.getInstance(account);
        return config.isClientActivated() && owner > 0 && config.getClientUserId() == owner
                && config.loginTime == login && store != null && store.ownsCurrentAccount();
    }

    /** Called when the native Cell commits/rebinds message content, never from draw(). */
    public void bind(MessageObject message) {
        bind(message, false);
    }

    private void bind(MessageObject message, boolean force) {
        UserConfig config = UserConfig.getInstance(account);
        long nextOwner = config.getClientUserId();
        int nextLogin = config.loginTime;
        if (message == null || message.messageOwner == null || message.currentAccount != account
                || !config.isClientActivated() || nextOwner <= 0 || UserConfig.selectedAccount != account) {
            reset();
            return;
        }
        NiagramMarkedStore nextStore = NiagramMarkedStore.getInstance(account);
        long revision = nextStore.getRevision();
        if (!force && bound == message && owner == nextOwner && login == nextLogin
                && boundDialog == message.getDialogId() && boundMid == message.getId()
                && store == nextStore && stateRevision == revision) return;
        generation++;
        bound = message;
        boundDialog = message.getDialogId();
        boundMid = message.getId();
        owner = nextOwner;
        login = nextLogin;
        store = nextStore;
        stateRevision = revision;
        Boolean cached = store.cachedMarked(message.getDialogId(), message.getId());
        marked = cached != null ? cached : message.niagramMarkedSnapshot;
        if (!attached) return;
        cell.invalidate();
        if (cached != null) return;
        final long request = generation;
        final long requestedRevision = revision;
        final NiagramMarkedStore requestedStore = store;
        final long dialog = message.getDialogId();
        final int mid = message.getId();
        store.checkMarked(dialog, mid, (value, error) -> {
            if (request != generation || bound != message || requestedStore != store || !owns()
                    || bound.getDialogId() != dialog || bound.getId() != mid) return;
            if (store.getRevision() != requestedRevision) {
                bind(message, true);
                return;
            }
            if (error == null) {
                marked = Boolean.TRUE.equals(value);
                cell.invalidate();
            }
        });
    }

    public void onAttachedToWindow() {
        attached = true;
        live.put(this, Boolean.TRUE);
        bind(current.get(), true);
    }

    public void onDetachedFromWindow() {
        attached = false;
        live.remove(this);
        reset();
    }

    private void reset() {
        generation++;
        bound = null;
        boundDialog = 0;
        boundMid = 0;
        store = null;
        owner = 0;
        login = 0;
        marked = false;
        stateRevision = -1;
    }

    /** Invoke only from Store.changed() after a successful local marked commit. */
    public static void onStoreChanged(int account, long owner, int login) {
        AndroidUtilities.runOnUIThread(() -> {
            for (NiagramMarkedIndicator indicator : new ArrayList<>(live.keySet())) {
                if (indicator != null && indicator.account == account && indicator.owner == owner
                        && indicator.login == login && indicator.owns()) {
                    indicator.bind(indicator.bound, true);
                }
            }
        });
    }

    /** Original f8-era Cell draw: outgoing left, incoming right minus intrinsic width, y=0. */
    public void draw(Canvas canvas, MessageObject message, int backgroundLeft, int backgroundRight) {
        if (!marked || message != bound || !owns()) return;
        final boolean out = message.isOutOwner();
        Drawable drawable;
        if (out) {
            if (shadowOut == null) shadowOut = cell.getResources().getDrawable(shadowOutId).mutate();
            drawable = shadowOut;
        } else {
            if (shadowIn == null) shadowIn = cell.getResources().getDrawable(shadowInId).mutate();
            drawable = shadowIn;
        }
        drawable.setColorFilter(color.applyAsInt(out
                ? Theme.key_chat_outForwardedNameText : Theme.key_chat_inForwardedNameText), PorterDuff.Mode.MULTIPLY);
        int x = out ? backgroundLeft : backgroundRight - drawable.getIntrinsicWidth();
        drawable.setBounds(x, 0, x + drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight());
        drawable.draw(canvas);
    }
}
