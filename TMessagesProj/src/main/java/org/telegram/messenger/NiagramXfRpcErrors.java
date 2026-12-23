package org.telegram.messenger;

import android.widget.Toast;

import org.telegram.tgnet.TLObject;

/** Opt-in debug UI; native login redaction and owner/lock boundaries remain authoritative. */
public final class NiagramXfRpcErrors {
    private NiagramXfRpcErrors() {}

    private static boolean allowed(int account) {
        return BuildVars.LOGS_ENABLED && NiagramXfConfig.globalBool("ShowRPCError", false)
                && ApplicationLoader.applicationContext != null && !ApplicationLoader.mainInterfacePaused
                && account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT && account == UserConfig.selectedAccount
                && UserConfig.getInstance(account).isClientActivated() && NiagramRestrictedAccess.fullUi()
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter && !NiagramConfig.accountOff(account);
    }

    public static void show(int account, TLObject method, int code, String text) {
        if (method == null || text == null || code == -2000 || "FILE_REFERENCE_EXPIRED".equals(text) || !allowed(account)) return;
        final long owner = UserConfig.getInstance(account).getClientUserId();
        final long epoch = NiagramRestrictedAccess.epoch();
        final String message = method.getClass().getSimpleName().replaceFirst("^TL_", "") + ": " + code + " " + text;
        AndroidUtilities.runOnUIThread(() -> {
            if (!allowed(account) || epoch != NiagramRestrictedAccess.epoch()
                    || owner != UserConfig.getInstance(account).getClientUserId()) return;
            Toast.makeText(ApplicationLoader.applicationContext, message, Toast.LENGTH_SHORT).show();
        });
    }
}
