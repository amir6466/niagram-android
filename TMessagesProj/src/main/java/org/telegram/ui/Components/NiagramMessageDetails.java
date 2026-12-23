package org.telegram.ui.Components;

import android.content.Context;
import android.text.SpannedString;
import android.text.TextUtils;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextDetailSettingsCell;
import org.telegram.ui.ChatActivity;

/** BGram's local message details. Display only; no export, network or mutable selection callbacks. */
public final class NiagramMessageDetails {
    private NiagramMessageDetails() {}

    static final class Detail {
        final int label, icon;
        final CharSequence value;
        final boolean multiline;

        Detail(int label, int icon, CharSequence value, boolean multiline) {
            this.label = label;
            this.icon = icon;
            this.value = new SpannedString(value);
            this.multiline = multiline;
        }
    }

    private static CharSequence preview(CharSequence value) {
        if (value.length() <= 200) return new SpannedString(value);
        int end = 200;
        if (Character.isHighSurrogate(value.charAt(end - 1)) && Character.isLowSurrogate(value.charAt(end))) end--;
        return new SpannedString(TextUtils.concat(value.subSequence(0, end), "..."));
    }

    static ArrayList<Detail> rows(MessageObject message, CharSequence caption,
                                  TLRPC.Chat chat, boolean thread, int mode) {
        ArrayList<Detail> result = new ArrayList<>();
        if (message == null || message.messageOwner == null) return result;
        if (!TextUtils.isEmpty(caption)) result.add(new Detail(R.string.BiftorMessageDetailsText,
                R.drawable.msg_seltext, preview(caption), true));
        if (message.getId() > 0) result.add(new Detail(R.string.BiftorMessageDetailsId,
                R.drawable.msg_mention, Integer.toString(message.getId()), false));
        result.add(new Detail(R.string.BiftorMessageDetailsTime, R.drawable.calendar_date,
                LocaleController.formatDate(message.messageOwner.date), false));
        if ((message.messageOwner.flags & 32768) != 0) result.add(new Detail(R.string.BiftorMessageDetailsEditTime,
                R.drawable.msg_edit, LocaleController.formatDate(message.messageOwner.edit_date), false));
        if (message.getDocument() != null && !TextUtils.isEmpty(message.getDocumentName())) {
            result.add(new Detail(R.string.BiftorMessageDetailsDocumentName, R.drawable.msg_media,
                    message.getDocumentName(), true));
        }
        MessageObject reply = message.replyMessageObject;
        if (reply != null && reply.messageOwner != null && reply.currentAccount == message.currentAccount
                && reply.getDialogId() == MessageObject.getReplyToDialogId(message.messageOwner)) {
            CharSequence replyCaption = ChatActivity.getMessageCaption(reply, null, null);
            if (replyCaption == null) replyCaption = ChatActivity.getMessageContent(reply, 0L, false);
            if (!TextUtils.isEmpty(replyCaption)) result.add(new Detail(R.string.BiftorMessageDetailsReplyMessage,
                    R.drawable.msg_reply, preview(replyCaption), true));
        }
        if (chat != null && !thread && mode != ChatActivity.MODE_SCHEDULED
                && message.hasReplies() && message.canViewThread()) {
            result.add(new Detail(chat.megagroup ? R.string.BiftorMessageDetailsReplyCount
                    : R.string.BiftorMessageDetailsCommentCount, R.drawable.msg_viewreplies,
                    Integer.toString(message.getRepliesCount()), false));
        }
        if ((message.messageOwner.flags & 1024) != 0) result.add(new Detail(R.string.BiftorMessageDetailsViewsCount,
                R.drawable.msg_message, Integer.toString(message.messageOwner.views), false));
        return result;
    }

    public static void show(BaseFragment host, MessageObject message, CharSequence caption,
                            BooleanSupplier scope, Theme.ResourcesProvider theme) {
        if (host == null || message == null || message.messageOwner == null || message.deleted || scope == null
                || !scope.getAsBoolean() || host.isFinished || host.isPaused() || host.getParentActivity() == null
                || message.currentAccount != host.getCurrentAccount()) return;
        ChatActivity chatHost = host instanceof ChatActivity ? (ChatActivity) host : null;
        ArrayList<Detail> details = rows(message, caption, chatHost == null ? null : chatHost.getCurrentChat(),
                chatHost != null && chatHost.isThreadChat(), chatHost == null ? ChatActivity.MODE_DEFAULT : chatHost.getChatMode());
        if (details.isEmpty()) return;
        Context context = host.getParentActivity();
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setMinimumWidth(AndroidUtilities.dp(200));
        for (int i = 0; i < details.size(); i++) {
            Detail detail = details.get(i);
            TextDetailSettingsCell cell = new TextDetailSettingsCell(context);
            if (detail.multiline) cell.setMultilineDetail(true);
            cell.getTextView().setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, theme));
            cell.getValueTextView().setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, theme));
            cell.setTextAndValueAndIcon(LocaleController.getString(detail.label),
                    Emoji.replaceEmoji(detail.value, cell.getValueTextView().getPaint().getFontMetricsInt(), false),
                    detail.icon, i + 1 < details.size());
            content.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        ScrollView scroll = new ScrollView(context);
        scroll.setClipToPadding(false);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(context, theme)
                .setTitle(LocaleController.getString(R.string.BiftorMessageDetailsTitle))
                .setView(scroll)
                .setNegativeButton(LocaleController.getString(R.string.Close), null)
                .create();
        if (scope.getAsBoolean() && !host.isFinished && !host.isPaused()
                && message.currentAccount == host.getCurrentAccount() && host.getParentActivity() == context) {
            host.showDialog(dialog);
        }
    }
}
