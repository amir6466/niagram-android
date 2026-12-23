package org.telegram.ui;

import android.os.Build;
import android.text.TextUtils;
import android.text.style.CharacterStyle;
import android.text.style.URLSpan;
import android.widget.Toast;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.URLSpanMono;
import org.telegram.ui.Components.URLSpanNoUnderline;
import org.telegram.ui.Components.URLSpanReplacement;
import org.telegram.ui.Components.URLSpanUserMention;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Original f8 URL/span routes. Delayed actions remain bound to the selected login. */
public final class NiagramMarkedLinks {
    private final BaseFragment host;
    private final int account, login;
    private final long owner;
    private final BooleanSupplier owns;
    private Resolution pending;
    private boolean destroyed;

    public NiagramMarkedLinks(BaseFragment host, int account, long owner, int login, BooleanSupplier owns) {
        this.host = host; this.account = account; this.owner = owner; this.login = login; this.owns = owns;
    }

    private boolean allowed(MessageObject message) {
        if (destroyed || message == null || message.messageOwner == null || !message.niagramMarkedSnapshot
                || message.currentAccount != account || host.getCurrentAccount() != account
                || host.getParentActivity() == null || UserConfig.selectedAccount != account || !owns.getAsBoolean()) return false;
        UserConfig config = UserConfig.getInstance(account);
        return owner > 0 && config.getClientUserId() == owner && config.loginTime == login && config.isClientActivated();
    }

    public void press(MessageObject message, CharacterStyle span, boolean longPress) {
        if (span == null || !allowed(message)) return;
        if (span instanceof URLSpanMono) {
            ((URLSpanMono) span).copyToClipboard();
            if (Build.VERSION.SDK_INT < 31) Toast.makeText(host.getParentActivity(), LocaleController.getString(R.string.TextCopied), Toast.LENGTH_SHORT).show();
            return;
        }
        MessagesController controller = MessagesController.getInstance(account);
        if (span instanceof URLSpanUserMention) {
            long id = Utilities.parseLong(((URLSpanUserMention) span).getURL());
            if (id > 0) {
                TLRPC.User user = controller.getUser(id);
                if (user != null && allowed(message)) controller.openChatOrProfileWith(user, null, host, 0, false);
            } else if (id < 0) {
                TLRPC.Chat chat = controller.getChat(-id);
                if (chat != null && allowed(message)) controller.openChatOrProfileWith(null, chat, host, 0, false);
            }
            return;
        }
        if (span instanceof URLSpanNoUnderline) {
            String url = ((URLSpanNoUnderline) span).getURL();
            if (url == null) return;
            if (url.startsWith("@")) openUsername(message, url.substring(1));
            else if (url.startsWith("#")) {
                DialogsActivity dialogs = new DialogsActivity(null);
                dialogs.setCurrentAccount(account); dialogs.setSearchString(url);
                if (allowed(message)) host.presentFragment(dialogs);
            }
            return;
        }
        if (!(span instanceof URLSpan)) return;
        final String url = ((URLSpan) span).getURL();
        if (TextUtils.isEmpty(url)) return;
        if (longPress) {
            host.showDialog(new BottomSheet.Builder(host.getParentActivity(), false, host.getResourceProvider())
                    .setTitle(url).setItems(new CharSequence[]{LocaleController.getString(R.string.Open), LocaleController.getString(R.string.Copy)}, (dialog, which) -> {
                        if (!allowed(message)) return;
                        if (which == 0) Browser.openUrl(host.getParentActivity(), url, true);
                        else if (which == 1) AndroidUtilities.addToClipboard(url);
                    }).create());
            return;
        }
        if (span instanceof URLSpanReplacement) {
            if (Browser.isInternalUrl(url, null)) Browser.openUrl(host.getParentActivity(), url, true);
            else host.showDialog(new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                    .setTitle(LocaleController.getString(R.string.OpenUrlTitle))
                    .setMessage(LocaleController.formatString(R.string.OpenUrlAlert2, url))
                    .setPositiveButton(LocaleController.getString(R.string.Open), (dialog, which) -> {
                        if (allowed(message)) Browser.openUrl(host.getParentActivity(), url, true);
                    }).setNegativeButton(LocaleController.getString(R.string.Cancel), null).create());
            return;
        }
        TLRPC.MessageMedia media = message.messageOwner.media;
        TLRPC.WebPage page = media instanceof TLRPC.TL_messageMediaWebPage ? media.webpage : null;
        if (page != null && page.cached_page != null && !TextUtils.isEmpty(page.url)) {
            String target = url.toLowerCase(Locale.ROOT), cached = page.url.toLowerCase(Locale.ROOT);
            if ((Browser.isTelegraphUrl(target, false) || target.contains("t.me/iv"))
                    && (target.contains(cached) || cached.contains(target)) && allowed(message)) {
                ArticleViewer viewer = ArticleViewer.getInstance();
                viewer.setParentActivity(host.getParentActivity(), host); viewer.open(message); return;
            }
        }
        if (allowed(message)) Browser.openUrl(host.getParentActivity(), url, true);
    }

    private static final class Resolution {
        final MessageObject message;
        AlertDialog spinner;
        boolean canceled, complete;
        Resolution(MessageObject message) { this.message = message; }
    }

    private void finish(Resolution request) {
        request.complete = true;
        if (request.spinner != null) {
            try { request.spinner.dismiss(); } catch (Exception error) { FileLog.e(error); }
            request.spinner = null;
        }
        if (pending == request) pending = null;
    }

    private void openUsername(MessageObject message, String username) {
        if (TextUtils.isEmpty(username) || !allowed(message)) return;
        cancelPending();
        MessagesController controller = MessagesController.getInstance(account);
        TLObject cached = controller.getUserOrChat(username);
        if (cached instanceof TLRPC.User && !((TLRPC.User) cached).min) {
            controller.openChatOrProfileWith((TLRPC.User) cached, null, host, 0, false); return;
        }
        if (cached instanceof TLRPC.Chat && !((TLRPC.Chat) cached).min) {
            controller.openChatOrProfileWith(null, (TLRPC.Chat) cached, host, 1, false); return;
        }
        final Resolution request = new Resolution(message);
        pending = request;
        request.spinner = new AlertDialog(host.getParentActivity(), AlertDialog.ALERT_TYPE_SPINNER);
        request.spinner.setOnCancelListener(dialog -> {
            request.canceled = true;
            finish(request);
        });
        // Native resolver cancellation owns the entire coalesced username request.
        // Retire only this consumer; do not cancel another native consumer's lookup.
        controller.getUserNameResolver().resolve(username, peerId -> AndroidUtilities.runOnUIThread(() -> {
            boolean live = pending == request && !request.canceled && allowed(message);
            finish(request);
            if (!live) return;
            if (peerId != null) {
                if (peerId < 0) controller.openChatOrProfileWith(null, controller.getChat(-peerId), host, 1, false);
                else controller.openChatOrProfileWith(controller.getUser(peerId), null, host, 0, false);
            } else BulletinFactory.of(host).createErrorBulletin(LocaleController.getString(R.string.NoUsernameFound)).show();
        }));
        AndroidUtilities.runOnUIThread(() -> {
            if (pending == request && !request.complete && !request.canceled && allowed(message)) host.showDialog(request.spinner);
        }, 500);
    }

    public void cancelPending() {
        Resolution request = pending;
        if (request == null) return;
        request.canceled = true;
        finish(request);
    }
    public void onDestroy() { destroyed = true; cancelPending(); }
}
