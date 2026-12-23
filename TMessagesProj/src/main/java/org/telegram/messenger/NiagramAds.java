package org.telegram.messenger;

import android.app.Activity;
import android.content.SharedPreferences;
import android.util.Base64;
import com.google.android.gms.ads.*;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;
import java.util.HashMap;
import org.json.JSONObject;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;

/** BGram's existing optional promotional row and user-triggered AdMob placements.
 * No synthetic dialog is inserted in the current protocol or account database.
 */
public final class NiagramAds {
    private static final HashMap<Integer, Slot> slots = new HashMap<>();
    private static boolean initialized;
    private NiagramAds() {}

    public static boolean eligible(int account) {
        return UserConfig.getInstance(account).isClientActivated()
                && !NiagramConfig.accountOff(account)
                && !NiagramConfig.account(account).getBoolean("BnVcKQ", false);
    }
    public static int dialogType() { return NiagramConfig.global().getInt("LLPwWXc", 0); }
    public static int drawerType() { return NiagramConfig.global().getInt("MKlsqs", 0); }
    public static long duration() { return NiagramConfig.global().getLong("IopWax", 86400000L); }
    public static boolean temporarilyHidden(int account) {
        return NiagramConfig.account(account).getLong("PlKQsOskw", -1) > System.currentTimeMillis();
    }

    public static JSONObject promotion() {
        String value = NiagramConfig.global().getString("QlkMCPl", "");
        if (value.isEmpty()) return null;
        SerializedData data = null;
        try {
            data = new SerializedData(Base64.decode(value, Base64.DEFAULT));
            return new JSONObject(data.readString(false));
        } catch (Exception e) { return null; }
        finally { if (data != null) data.cleanup(); }
    }

    public static boolean dialogVisible(int account) {
        if (!eligible(account) || temporarilyHidden(account)) return false;
        int type = dialogType();
        if (type == 0) {
            Slot slot = slot(account, false);
            return slot != null && slot.dialogReward != null;
        }
        if (type != 1) return false;
        JSONObject promotion = promotion();
        if (promotion == null || promotion.optString("d").isEmpty()) return false;
        try {
            TLRPC.Chat chat = MessagesController.getInstance(account).getChat(Long.parseLong(promotion.getString("e")));
            return chat == null || chat.left;
        } catch (Exception e) { return false; }
    }

    public static boolean drawerReady(int account) {
        if (!eligible(account) || drawerType() == 100) return false;
        Slot slot = slot(account, false);
        return slot != null && (drawerType() == 0 ? slot.interstitial != null : drawerType() == 1 && slot.drawerReward != null);
    }

    public static void prepare(int account) {
        if (UserConfig.getInstance(account).isClientActivated() && !NiagramConfig.accountOff(account)) {
            NiagramOriginalRemoteConfig.ensureLoaded();
        }
        if (!eligible(account)) return;
        if (!initialized) {
            try {
                MobileAds.initialize(ApplicationLoader.applicationContext);
                MobileAds.setRequestConfiguration(new RequestConfiguration.Builder()
                        .setTestDeviceIds(java.util.Collections.singletonList(NiagramAdsIds.ORIGINAL_TEST_DEVICE)).build());
                initialized = true;
            } catch (Exception e) { FileLog.e(e); return; }
        }
        Slot slot = slot(account, true);
        if (dialogType() == 0 && !temporarilyHidden(account) && slot.dialogReward == null && !slot.dialogLoading && slot.dialogAttempts <= 1) slot.load(true);
        if (drawerType() == 0 && slot.interstitial == null && !slot.drawerLoading && slot.drawerAttempts <= 1) slot.loadInterstitial();
        else if (drawerType() == 1 && slot.drawerReward == null && !slot.drawerLoading && slot.drawerAttempts <= 1) slot.load(false);
    }

    static void originalConfigurationChanged() {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (!UserConfig.getInstance(account).isClientActivated() || NiagramConfig.accountOff(account)) continue;
            notifyChanged(account);
            prepare(account);
        }
    }

    private static Slot slot(int account, boolean create) {
        Slot slot = slots.get(account);
        if (slot != null && !slot.valid()) { slots.remove(account); slot = null; }
        if (slot == null && create && eligible(account)) { slot = new Slot(account); slots.put(account, slot); }
        return slot;
    }

    public static void resetTemporaryHide(int account) {
        if (!eligible(account)) return;
        NiagramConfig.account(account).edit().putLong("PlKQsOskw", -1).apply();
        Slot slot = slot(account, true); slot.dialogAttempts = slot.drawerAttempts = 0;
        notifyChanged(account); prepare(account);
    }

    public static void reward(int account) {
        if (!eligible(account)) return;
        long interval = Math.max(0, duration());
        int active = UserConfig.getActivatedAccountsCount();
        long extension = Math.round((interval / ((active + 9d) * .001d)) / 100d);
        NiagramConfig.account(account).edit().putLong("PlKQsOskw", System.currentTimeMillis() + extension).apply();
        notifyChanged(account);
    }

    public static void show(int account, boolean dialog, Activity activity) {
        Slot slot = slot(account, false);
        if (activity == null || activity.isFinishing() || SharedConfig.appLocked || slot == null || !slot.valid()) return;
        if (dialog && !dialogVisible(account) || !dialog && !drawerReady(account)) return;
        FullScreenContentCallback closed = new FullScreenContentCallback() {
            private boolean completed;
            private void finish() {
                if (completed) return; completed = true;
                if (!slot.valid()) return;
                if (dialog) slot.dialogAttempts = 0; else slot.drawerAttempts = 0;
                notifyChanged(account); prepare(account);
            }
            @Override public void onAdDismissedFullScreenContent() { finish(); }
            @Override public void onAdFailedToShowFullScreenContent(AdError error) { finish(); }
        };
        try {
            if (!dialog && drawerType() == 0) {
                InterstitialAd ready = slot.interstitial; slot.interstitial = null;
                ready.setFullScreenContentCallback(closed); notifyChanged(account); ready.show(activity);
            } else {
                RewardedAd ready = dialog ? slot.dialogReward : slot.drawerReward;
                if (ready == null) return;
                if (dialog) slot.dialogReward = null; else slot.drawerReward = null;
                ready.setFullScreenContentCallback(closed); notifyChanged(account);
                ready.show(activity, item -> { if (slot.valid()) reward(account); });
            }
        } catch (Exception e) { FileLog.e(e); closed.onAdDismissedFullScreenContent(); }
    }

    private static void notifyChanged(int account) {
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogFiltersUpdated);
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload);
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.mainUserInfoChanged);
    }

    private static final class Slot {
        final int account, login;
        final long owner;
        RewardedAd dialogReward, drawerReward;
        InterstitialAd interstitial;
        boolean dialogLoading, drawerLoading;
        int dialogAttempts, drawerAttempts;
        Slot(int account) { this.account = account; UserConfig user = UserConfig.getInstance(account); owner = user.getClientUserId(); login = user.loginTime; }
        boolean valid() {
            UserConfig user = UserConfig.getInstance(account);
            return eligible(account) && owner > 0 && owner == user.getClientUserId() && login == user.loginTime;
        }
        void load(boolean dialog) {
            if (!valid()) return;
            if (dialog) { dialogLoading = true; dialogAttempts++; } else { drawerLoading = true; drawerAttempts++; }
            try {
                RewardedAd.load(ApplicationLoader.applicationContext, NiagramAdsIds.REWARDED, new AdRequest.Builder().build(), new RewardedAdLoadCallback() {
                    @Override public void onAdLoaded(RewardedAd ad) {
                        if (!valid()) return;
                        if (dialog) { dialogLoading = false; dialogReward = ad; } else { drawerLoading = false; drawerReward = ad; }
                        notifyChanged(account);
                    }
                    @Override public void onAdFailedToLoad(LoadAdError error) {
                        if (!valid()) return;
                        if (dialog) dialogLoading = false; else drawerLoading = false;
                        notifyChanged(account);
                    }
                });
            } catch (Exception e) { if (dialog) dialogLoading = false; else drawerLoading = false; FileLog.e(e); }
        }
        void loadInterstitial() {
            if (!valid()) return;
            drawerLoading = true; drawerAttempts++;
            try {
                InterstitialAd.load(ApplicationLoader.applicationContext, NiagramAdsIds.INTERSTITIAL, new AdRequest.Builder().build(), new InterstitialAdLoadCallback() {
                    @Override public void onAdLoaded(InterstitialAd ad) {
                        if (!valid()) return;
                        drawerLoading = false; interstitial = ad; notifyChanged(account);
                    }
                    @Override public void onAdFailedToLoad(LoadAdError error) {
                        if (!valid()) return;
                        drawerLoading = false; notifyChanged(account);
                    }
                });
            } catch (Exception e) { drawerLoading = false; FileLog.e(e); }
        }
    }
}
