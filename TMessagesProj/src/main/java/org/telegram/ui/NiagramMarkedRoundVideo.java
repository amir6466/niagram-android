package org.telegram.ui;

import android.graphics.Outline;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.RecyclerListView;

import java.util.function.BooleanSupplier;

/** f8's inline round surface, using the current native player and cell geometry. */
public final class NiagramMarkedRoundVideo {
    private final BaseFragment host;
    private final int account;
    private final long owner;
    private final int login;
    private final FrameLayout root;
    private final RecyclerListView list;
    private final BooleanSupplier owns;
    private FrameLayout container;
    private AspectRatioFrameLayout aspect;
    private TextureView texture;
    private boolean resumed;
    private boolean destroyed;
    private boolean requestedSurface;
    private MessageObject surfacePlaying;

    public NiagramMarkedRoundVideo(BaseFragment host, int account, long owner, int login,
            FrameLayout root, RecyclerListView list, BooleanSupplier owns) {
        this.host = host;
        this.account = account;
        this.owner = owner;
        this.login = login;
        this.root = root;
        this.list = list;
        this.owns = owns;
    }

    private boolean allowed() {
        if (destroyed || !resumed || owner <= 0 || host.getParentActivity() == null
                || host.getCurrentAccount() != account || UserConfig.selectedAccount != account
                || !owns.getAsBoolean()) return false;
        UserConfig config = UserConfig.getInstance(account);
        return config.getClientUserId() == owner && config.loginTime == login;
    }

    private boolean markedRound(MessageObject message) {
        return message != null && message.messageOwner != null && message.currentAccount == account
                && message.niagramMarkedSnapshot && message.isRoundVideo();
    }

    // Native MediaController's identity check omits currentAccount and snapshot ownership.
    private boolean same(MessageObject first, MessageObject second) {
        return markedRound(first) && markedRound(second) && first.getDialogId() == second.getDialogId()
                && first.getId() == second.getId() && first.eventId == second.eventId;
    }

    public boolean playIfRound(MessageObject message) {
        return playIfRound(message, false);
    }

    public boolean playIfRound(MessageObject message, boolean muted) {
        if (!allowed() || !markedRound(message)) return false;
        MediaController controller = MediaController.getInstance();
        boolean played = controller.playMessage(message, muted);
        controller.setVoiceMessagesPlaylist(null, false);
        if (played) updatePosition();
        return played;
    }

    private void createSurface() {
        if (container != null) return;
        container = new FrameLayout(host.getParentActivity()) {
            @Override
            public void setTranslationY(float value) {
                super.setTranslationY(value);
                root.invalidate();
            }
        };
        container.setWillNotDraw(false);
        container.setVisibility(View.INVISIBLE);
        container.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int size = AndroidUtilities.roundPlayingMessageSize(false, false);
                outline.setOval(0, 0, size, size);
            }
        });
        container.setClipToOutline(true);
        aspect = new AspectRatioFrameLayout(host.getParentActivity());
        aspect.setBackgroundColor(0);
        aspect.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
        aspect.setDrawingReady(false);
        texture = new TextureView(host.getParentActivity());
        texture.setOpaque(false);
        aspect.addView(texture, new FrameLayout.LayoutParams(-1, -1));
        container.addView(aspect, new FrameLayout.LayoutParams(-1, -1));
        int size = AndroidUtilities.roundPlayingMessageSize(false, false);
        root.addView(container, Math.min(1, root.getChildCount()), new FrameLayout.LayoutParams(size, size));
    }

    public void updatePosition() {
        if (!allowed()) {
            detach();
            return;
        }
        MediaController controller = MediaController.getInstance();
        MessageObject playing = controller.getPlayingMessageObject();
        if (!markedRound(playing) || !controller.isPlayingMessage(playing)) {
            detach();
            return;
        }
        ChatMessageCell target = null;
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof ChatMessageCell
                    && same(((ChatMessageCell) child).getMessageObject(), playing)) {
                target = (ChatMessageCell) child;
                break;
            }
        }
        if (target == null) {
            if (surfacePlaying != playing) {
                detach();
                return;
            }
            if (container != null) {
                container.setVisibility(View.INVISIBLE);
                container.setTranslationY(-AndroidUtilities.roundPlayingMessageSize(false, false) - 100);
                // f8 allows the native PiP handoff while scrolling or when PiP already exists.
                if (requestedSurface && (list.getScrollState() == RecyclerView.SCROLL_STATE_DRAGGING
                        || controller.isPiPShown())) controller.setCurrentVideoVisible(false);
            }
            return;
        }
        createSurface();
        if (surfacePlaying != playing) {
            detach();
            aspect.setDrawingReady(false);
        }
        int size = AndroidUtilities.roundPlayingMessageSize(false, false);
        FrameLayout.LayoutParams layout = (FrameLayout.LayoutParams) container.getLayoutParams();
        if (layout.width != size || layout.height != size) {
            layout.width = layout.height = size;
            container.setLayoutParams(layout);
            container.invalidateOutline();
        }
        ImageReceiver image = target.getPhotoImage();
        container.setTranslationX(list.getX() + target.getX() + image.getImageX() - container.getLeft());
        container.setTranslationY(list.getY() + target.getY() + target.getPaddingTop()
                + image.getImageY() - container.getTop());
        container.setPivotX(0);
        container.setPivotY(0);
        float scale = image.getImageWidth() / size;
        container.setScaleX(scale);
        container.setScaleY(scale);
        float insetScale = (size + AndroidUtilities.roundMessageInset * 2) / (float) size;
        texture.setScaleX(insetScale);
        texture.setScaleY(insetScale);
        // A download may not have created videoPlayer on the first call; retry at playback events.
        controller.setTextureView(texture, aspect, container, true);
        requestedSurface = true;
        surfacePlaying = playing;
        controller.setCurrentVideoVisible(true);
        container.setVisibility(View.VISIBLE);
        container.invalidate();
        root.invalidate();
    }

    public void onPlayback(int event) {
        updatePosition();
    }

    public void onResume() {
        if (destroyed) return;
        resumed = true;
        updatePosition();
    }

    public void onPause() {
        resumed = false;
        detach();
    }

    private void detach() {
        if (texture != null && requestedSurface) {
            // Native set=false checks texture identity; it cannot detach a successor/foreign host.
            MediaController.getInstance().setTextureView(texture, null, null, false);
        }
        requestedSurface = false;
        surfacePlaying = null;
        if (container != null) container.setVisibility(View.INVISIBLE);
    }

    public void onDestroy() {
        if (destroyed) return;
        destroyed = true;
        resumed = false;
        detach();
        if (container != null && container.getParent() == root) root.removeView(container);
    }
}
