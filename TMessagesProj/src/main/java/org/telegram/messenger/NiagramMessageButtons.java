package org.telegram.messenger;

/** Original BGram secondary bubble actions; native message eligibility stays authoritative. */
public final class NiagramMessageButtons {
    private NiagramMessageButtons() {}

    public static int action(int account, MessageObject message, boolean groupLast, boolean ungrouped, boolean editable) {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT || message == null
                || message.currentAccount != account || message.messageOwner == null || message.deleted
                || !message.isSent() || message.isSponsored() || message.isEphemeral() || message.niagramMarkedSnapshot
                || !groupLast || !UserConfig.getInstance(account).isClientActivated()) return -1;
        if (message.isOutOwner() || message.getDialogId() == UserConfig.getInstance(account).getClientUserId()) {
            return ungrouped && editable && !message.isAnimatedEmoji()
                    && NiagramConfig.account(account).getBoolean("BIFTOR_SHOW_DIRECT_EDIT", false) ? 1 : -1;
        }
        return !DialogObject.isEncryptedDialog(message.getDialogId()) && message.canForwardMessage()
                && !message.messageOwner.noforwards && !MessagesController.getInstance(account).isPeerNoForwards(message.getDialogId())
                && NiagramConfig.account(account).getBoolean("BIFTOR_SHOW_DIRECT_SAVE", false) ? 0 : -1;
    }
}
