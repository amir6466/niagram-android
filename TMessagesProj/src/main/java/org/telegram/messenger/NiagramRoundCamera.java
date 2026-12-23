package org.telegram.messenger;

/** Original account preference, captured by one recording host; no camera/device access. */
public final class NiagramRoundCamera {
    private final int account, login;
    private final long owner;
    public NiagramRoundCamera(int account) {
        this.account = NiagramAccounts.requireSlot(account);
        UserConfig user = UserConfig.getInstance(account);
        owner = user.getClientUserId(); login = user.loginTime;
    }
    public boolean valid() {
        UserConfig user = UserConfig.getInstance(account);
        return owner > 0 && user.isClientActivated() && user.getClientUserId() == owner
                && user.loginTime == login && UserConfig.selectedAccount == account
                && !NiagramConfig.accountOff(account) && !SharedConfig.appLocked;
    }
    public boolean front() {
        if (!valid()) return true;
        return NiagramXfMedia.roundFront(NiagramConfig.account(account).getBoolean("BIFTOR_IS_FRONT_ROUND_CAMERA", true));
    }
    public boolean remember(boolean front) {
        if (!valid()) return false;
        NiagramConfig.account(account).edit().putBoolean("BIFTOR_IS_FRONT_ROUND_CAMERA", front).apply();
        return true;
    }
}
