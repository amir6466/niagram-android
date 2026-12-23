package org.telegram.messenger;

public class SendMessageChatArguments {
    public static final SendMessageChatArguments EMPTY = new SendMessageChatArguments.Builder().build();

    public final long welcomeMessageChatId;
    public final String quickReplyShortcut;
    public final int quickReplyShortcutId;
    public final int niagramManualSound;

    private SendMessageChatArguments(Builder builder) {
        this.welcomeMessageChatId = builder.welcomeMessageChatId;
        this.quickReplyShortcut = builder.quickReplyShortcut;
        this.quickReplyShortcutId = builder.quickReplyShortcutId;
        this.niagramManualSound = builder.niagramManualSound;
    }

    public SendMessageChatArguments withNiagramManualSound(int manualSound) {
        if (this.niagramManualSound == manualSound) {
            return this;
        }
        Builder builder = new Builder();
        builder.welcomeMessageChatId = this.welcomeMessageChatId;
        builder.quickReplyShortcut = this.quickReplyShortcut;
        builder.quickReplyShortcutId = this.quickReplyShortcutId;
        builder.niagramManualSound = manualSound;
        return builder.build();
    }

    public static class Builder {
        private long welcomeMessageChatId;
        private String quickReplyShortcut;
        private int quickReplyShortcutId;
        private int niagramManualSound;

        public void setWelcomeMessageChatId(long welcomeMessageChatId) {
            this.welcomeMessageChatId = welcomeMessageChatId;
        }

        public void setQuickReplyShortcut(String quickReplyShortcut, int quickReplyShortcutId) {
            this.quickReplyShortcut = quickReplyShortcut;
            this.quickReplyShortcutId = quickReplyShortcutId;
        }

        public void setNiagramManualSound(int niagramManualSound) {
            this.niagramManualSound = niagramManualSound;
        }

        public SendMessageChatArguments build() {
            return new SendMessageChatArguments(this);
        }
    }
}
