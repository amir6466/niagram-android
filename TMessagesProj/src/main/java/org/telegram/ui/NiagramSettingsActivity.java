package org.telegram.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.widget.EditText;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager.widget.PagerAdapter;
import androidx.viewpager.widget.ViewPager;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramSettingsSearch;
import org.telegram.messenger.NiagramLoginCodeGuard;
import org.telegram.messenger.NiagramPrivacy;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.SettingsSearchCell;
import org.telegram.ui.Components.EmptyTextProgressView;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.PagerSlidingTabStrip;
import org.telegram.ui.Components.RecyclerListView;
import java.util.ArrayList;
import org.json.JSONArray;

/** Original four BGram categories retain order and owners; five XF pages use explicit real consumers. */
public class NiagramSettingsActivity extends BaseFragment {
    private final boolean revealPasscodePage;
    private int[] pageOrder = {0,1,2,3,4,5,6,7,8};
    public NiagramSettingsActivity(){this(false);}
    public NiagramSettingsActivity(boolean revealPasscodePage){this.revealPasscodePage=revealPasscodePage;}
    private int pagePosition(int page){for(int i=0;i<pageOrder.length;i++)if(pageOrder[i]==page)return i;return -1;}

    private final ArrayList<Row>[] pages = new ArrayList[]{new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()};
    private final int[] titles = {R.string.BiftorMain, R.string.BiftorAppearance, R.string.BiftorChatting, R.string.BiftorAbout, xfStringId("niagram_xf_tab_moments"), xfStringId("niagram_xf_tab_translator"), xfStringId("niagram_xf_tab_plugins"), xfStringId("niagram_xf_tab_passcode"), xfStringId("niagram_xf_tab_experimental")};

    private long settingsOwner;
    private int settingsLogin;

    private boolean ownsSettings() {
        org.telegram.messenger.UserConfig user = getUserConfig();
        return !searchDestroyed && !isFinished && !isPaused() && getParentActivity() != null
                && settingsOwner > 0 && user.isClientActivated() && user.getClientUserId() == settingsOwner
                && user.loginTime == settingsLogin && org.telegram.messenger.UserConfig.selectedAccount == currentAccount
                && !org.telegram.messenger.SharedConfig.appLocked && !org.telegram.messenger.SharedConfig.isWaitingForPasscodeEnter
                && org.telegram.messenger.NiagramRestrictedAccess.fullUi() && !NiagramConfig.accountOff(currentAccount);
    }

    private org.telegram.ui.Components.NiagramAboutSupport aboutSupport;
    private org.telegram.ui.Components.NiagramAboutSupport support() {
        if (aboutSupport == null) aboutSupport = new org.telegram.ui.Components.NiagramAboutSupport(this, this::ownsSettings);
        return aboutSupport;
    }
    private void aboutRow(int label, int subtitle, Runnable action) {
        Row row = new Row(subtitle == 0 ? 3 : 4, label); row.subtitle = subtitle; row.action = action; pages[3].add(row);
    }
    private org.telegram.ui.Components.NiagramSettingsBackup settingsBackup;
    private org.telegram.ui.Components.NiagramSettingsBackup backups() {
        if(settingsBackup==null)settingsBackup=new org.telegram.ui.Components.NiagramSettingsBackup(this,()->{if(ownsSettings()){refreshRows();changed();fonts().restartHint();}});
        return settingsBackup;
    }
    private org.telegram.ui.Components.NiagramFontPicker fontPicker;
    private org.telegram.ui.Components.NiagramFontPicker fonts() {
        if (fontPicker == null) fontPicker = new org.telegram.ui.Components.NiagramFontPicker(this, this::refreshRows);
        return fontPicker;
    }
    private void refreshRows() {
        for (RecyclerListView list : pageLists) if (list != null && list.getAdapter() != null) list.getAdapter().notifyDataSetChanged();
    }
    @Override public void onActivityResultFragment(int request, int result, android.content.Intent data) {
        if(settingsBackup!=null && settingsBackup.result(request,result,data))return;
        if (fontPicker == null || !fontPicker.result(request, result, data)) super.onActivityResultFragment(request, result, data);
    }

    private ViewPager pager;
    private NiagramClassicSettingsTabs tabs;
    private final RecyclerListView[] pageLists = new RecyclerListView[titles.length];
    private RecyclerListView searchList;
    private EmptyTextProgressView searchEmpty;
    private SearchAdapter searchAdapter;
    private final ArrayList<Row> searchResults = new ArrayList<>(), recentRows = new ArrayList<>();
    private final ArrayList<CharSequence> searchTitles = new ArrayList<>();
    private Runnable searchRunnable;
    private int searchGeneration;
    private String searchQuery = "";
    private boolean searching, searchDestroyed;
    private Row pendingSearchRow;
    private static final String RECENTS = "NIAGRAM_SETTINGS_SEARCH_RECENTS_V1";

    private static final class Row {
        int kind, label, subtitle, defaultInt;
        String key;
        boolean global, xf, defaultBoolean;
        java.util.function.Supplier<SharedPreferences> preferenceOwner;
        int[] options, optionValues;
        Runnable action, longAction;
        java.util.function.BooleanSupplier enabled;
        java.util.function.Supplier<String> value;
        Row(int kind, int label) { this.kind = kind; this.label = label; }
    }

    private void header(int page, int title) { pages[page].add(new Row(5, title)); pages[page].add(new Row(0, title)); }
    private void check(int page, int title, int subtitle, boolean global, String key, boolean fallback) {
        Row row = new Row(1, title);
        row.subtitle = subtitle; row.global = global; row.key = key; row.defaultBoolean = fallback;
        pages[page].add(row);
    }
    private void choice(int page, int title, boolean global, String key, int fallback, int... options) {
        Row row = new Row(2, title);
        row.global = global; row.key = key; row.defaultInt = fallback; row.options = options;
        pages[page].add(row);
    }
    private void reactionPositionRow() {
        Row row=new Row(3,R.string.BiftorReactionsPosition);row.key="BIFTOR_CHAT_REACTION_POSITION";
        row.subtitle=R.string.BiftorReactionsPositionSub;
        int[] labels={R.string.BiftorReactionsPositionTop,R.string.BiftorReactionsPositionBottom,R.string.BiftorReactionsPositionHide};
        int[] values={0,1,-1};
        row.value=()->{int value=preferences(row).getInt(row.key,0);return LocaleController.getString(labels[value==0?0:value==1?1:2]);};
        row.action=()->{
            if(getParentActivity()==null)return;
            final long owner=getUserConfig().getClientUserId();final int login=getUserConfig().loginTime;
            CharSequence[] items=new CharSequence[labels.length];for(int i=0;i<items.length;i++)items[i]=LocaleController.getString(labels[i]);
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(row.label)).setItems(items,(d,which)->{
                if(!ownsSettings()||!getUserConfig().isClientActivated()||getUserConfig().getClientUserId()!=owner||getUserConfig().loginTime!=login)return;
                preferences(row).edit().putInt(row.key,values[which]).apply();refreshRows();changed();
            }).create());
        };pages[1].add(row);
    }
    private void quickBarAction(boolean longPress, boolean members) {
        Row row = new Row(3, members ? R.string.BiftorQuickBarLongClickActionOnMembersList : longPress ? R.string.BiftorQuickBarLongClickAction : R.string.BiftorQuickBarClickAction);
        row.key = members ? "BIFTOR_QUICK_BAR_MEMBERS_DEF_LONG_CLICK_ACTION" : longPress ? "BIFTOR_QUICK_BAR_DEF_LONG_CLICK_ACTION" : "BIFTOR_QUICK_BAR_DEF_CLICK_ACTION";
        int[] labels = !longPress ? new int[]{R.string.BiftorOpenOrChat,R.string.BiftorMention}
                : members ? new int[]{R.string.NiagramChooseAction,R.string.BiftorMention,R.string.ShowProfile,R.string.BiftorOpenOrChat,R.string.ShowUserMessages,R.string.ShowUserMedia,R.string.BiftorCopyUsername,R.string.CopyLink,R.string.ShareLink}
                : new int[]{R.string.NiagramChooseAction,R.string.BiftorMention,R.string.ShowProfile,R.string.BiftorOpenOrChat,R.string.BiftorCopyUsername,R.string.CopyLink,R.string.ShareLink};
        row.value = () -> { int value = preferences(row).getInt(row.key,longPress ? -1 : 0) + (longPress ? 1 : 0); return LocaleController.getString(labels[value >= 0 && value < labels.length ? value : 0]); };
        row.action = () -> {
            if (!ownsSettings() || !rowEnabled(row) || getParentActivity() == null) return;
            final long owner = getUserConfig().getClientUserId(); final int login = getUserConfig().loginTime;
            CharSequence[] items = new CharSequence[labels.length]; for (int i=0;i<labels.length;i++) items[i]=LocaleController.getString(labels[i]);
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(row.label)).setItems(items,(dialog,which) -> {
                if (!ownsSettings() || !rowEnabled(row) || !getUserConfig().isClientActivated() || getUserConfig().getClientUserId() != owner || getUserConfig().loginTime != login) return;
                preferences(row).edit().putInt(row.key,which-(longPress?1:0)).apply(); refreshRows(); changed();
            }).create());
        }; pages[2].add(row);
    }

    private void avatarChoice(boolean longClick) {
        Row row = new Row(3, longClick ? R.string.BiftorDialogsAvatarDefLongClickAction : R.string.BiftorDialogsAvatarDefClickAction);
        row.key = longClick ? "BIFTOR_AVATAR_LONG_CLICK_OPTION" : "BIFTOR_AVATAR_CLICK_OPTION";
        int[] labels = {R.string.ShowProfile, R.string.BiftorChatPreViewCat, R.string.BiftorOpenAvatar,
                R.string.BiftorOpenOrChat, R.string.BiftorCopyUsername, R.string.CopyLink};
        row.value = () -> {
            int value = preferences(row).getInt(row.key, longClick ? 1 : -1);
            return LocaleController.getString(labels[value >= 0 && value <= 5 ? value : longClick ? 1 : 3]);
        };
        row.action = () -> {
            if (!ownsSettings() || getParentActivity() == null) return;
            final long owner = getUserConfig().getClientUserId(); final int login = getUserConfig().loginTime;
            CharSequence[] items = new CharSequence[labels.length]; for (int i=0;i<labels.length;i++) items[i]=LocaleController.getString(labels[i]);
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(row.label)).setItems(items, (dialog, which) -> {
                if (!ownsSettings() || getUserConfig().getClientUserId() != owner || getUserConfig().loginTime != login) return;
                int value = which == (longClick ? 1 : 3) ? -1 : which;
                preferences(row).edit().putInt(row.key, value).apply(); refreshRows(); changed();
            }).create());
        }; pages[1].add(row);
    }

    private void percentRow(int page, int title, String key, float fallback, int minimum, int maximum, float scale, float reset) {
        Row row = new Row(3, title); row.key = key;
        row.value = () -> Math.round(preferences(row).getFloat(key, fallback) / scale) + "%";
        row.action = () -> {
            if (getParentActivity() == null) return;
            android.widget.LinearLayout panel = new android.widget.LinearLayout(getParentActivity());
            panel.setOrientation(android.widget.LinearLayout.VERTICAL); panel.setPadding(AndroidUtilities.dp(16), 0, AndroidUtilities.dp(16), 0);
            android.widget.TextView label = new android.widget.TextView(getParentActivity());
            label.setTextColor(Theme.getColor(Theme.key_dialogTextBlack)); label.setGravity(Gravity.CENTER); label.setTextSize(16);
            int start = Math.max(minimum, Math.min(maximum, Math.round(preferences(row).getFloat(key, fallback) / scale)));
            label.setText(start + "%"); panel.addView(label);
            android.widget.SeekBar slider = new android.widget.SeekBar(getParentActivity()); slider.setMax(maximum - minimum); slider.setProgress(start - minimum);
            slider.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(android.widget.SeekBar bar, int value, boolean user) {
                    label.setText((value + minimum) + "%");
                    if (user && ownsSettings()) { preferences(row).edit().putFloat(key, (value + minimum) * scale).apply(); refreshRows(); changed(); }
                }
                public void onStartTrackingTouch(android.widget.SeekBar bar) {}
                public void onStopTrackingTouch(android.widget.SeekBar bar) {}
            });
            panel.addView(slider);
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(title)).setView(panel)
                    .setPositiveButton(LocaleController.getString(R.string.OK), null)
                    .setNeutralButton(LocaleController.getString(R.string.Reset), (dialog, which) -> {
                        if (!ownsSettings()) return;
                        preferences(row).edit().putFloat(key, reset).apply(); refreshRows(); changed();
                    }).create());
        };
        pages[page].add(row);
    }

    private void numberRow(int page, int title, boolean global, String key, int fallback, int minimum, int maximum) {
        Row row = new Row(3, title); row.global = global; row.key = key; row.defaultInt = fallback;
        row.value = () -> String.valueOf(preferences(row).getInt(key, fallback));
        row.action = () -> {
            if (getParentActivity() == null) return;
            android.widget.LinearLayout panel = new android.widget.LinearLayout(getParentActivity());
            panel.setOrientation(android.widget.LinearLayout.VERTICAL); panel.setPadding(AndroidUtilities.dp(16), 0, AndroidUtilities.dp(16), 0);
            android.widget.TextView label = new android.widget.TextView(getParentActivity());
            label.setTextColor(Theme.getColor(Theme.key_dialogTextBlack)); label.setGravity(Gravity.CENTER); label.setTextSize(16);
            int start = Math.max(minimum, Math.min(maximum, preferences(row).getInt(key, fallback)));
            label.setText(String.valueOf(start)); panel.addView(label);
            android.widget.SeekBar slider = new android.widget.SeekBar(getParentActivity()); slider.setMax(maximum - minimum); slider.setProgress(start - minimum);
            slider.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(android.widget.SeekBar bar, int value, boolean user) {
                    label.setText(String.valueOf(value + minimum));
                    if (user && ownsSettings()) { preferences(row).edit().putInt(key, value + minimum).apply(); refreshRows(); changed(); }
                }
                public void onStartTrackingTouch(android.widget.SeekBar bar) {}
                public void onStopTrackingTouch(android.widget.SeekBar bar) {}
            });
            panel.addView(slider);
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(title)).setView(panel)
                    .setPositiveButton(LocaleController.getString(R.string.OK), null)
                    .setNeutralButton(LocaleController.getString(R.string.Reset), (dialog, which) -> {
                        if (!ownsSettings()) return;
                        preferences(row).edit().putInt(key, fallback).apply(); refreshRows(); changed();
                    }).create());
        };
        pages[page].add(row);
    }

    private boolean rowEnabled(Row row) {
        return (row.enabled == null || row.enabled.getAsBoolean()) && appearanceTabRowEnabled(row) && quickBarRowEnabled(row);
    }

    /** Original BGram dependent-action conditions; stored choices stay intact while unavailable. */
    private boolean quickBarRowEnabled(Row row) {
        if (row.key == null) return true;
        switch (row.key) {
            case "BIFTOR_VERTICAL_QUICK_BAR":
            case "BIFTOR_CENRER_QUICK_BAR_BTN":
            case "BIFTOR_DONOT_CLOSE_QUICK_BAR":
            case "BIFTOR_QUICK_BAR_ALWAYS_BACK_TO_MAIN":
            case "BIFTOR_HIDE_QUICK_BAR_ON_SCROLL":
            case "BIFTOR_QUICK_BAR_SHOW_MEMBERS":
            case "BIFTOR_QUICK_BAR_DEF_CLICK_ACTION":
            case "BIFTOR_QUICK_BAR_DEF_LONG_CLICK_ACTION":
                return NiagramConfig.account(currentAccount).getBoolean("BIFTOR_SHOW_QUICK_BAR", false);
            case "BIFTOR_QUICK_BAR_MEMBERS_DEF_LONG_CLICK_ACTION":
                return NiagramConfig.account(currentAccount).getBoolean("BIFTOR_SHOW_QUICK_BAR", false)
                        && NiagramConfig.account(currentAccount).getBoolean("BIFTOR_QUICK_BAR_SHOW_MEMBERS", false);
            default: return true;
        }
    }

    private boolean appearanceTabRowEnabled(Row row) {
        if (row.key == null) return true;
        switch (row.key) {
            case "BIFTOR_TABS_STYLE":
            case "BIFTOR_RIGHTSIDE_TABS_ROUND_SIZE":
            case "BIFTOR_RIGHTSIDE_TABS_ALWAYS_OPEN":
            case "BIFTOR_RIGHTSIDE_TABS_HIDE_WHEN_SCROLL":
            case "BIFTOR_CENTER_EACH_TAB_SIZE":
            case "BIFTOR_HIDE_TAB_ALL":
            case "BIFTOR_TABS_COUNTERS_COUNT_CHATS":
            case "BIFTOR_TABS_COUNTERS_NOT_MUTED":
            case "BIFTOR_SHOW_TAB_NAME_IN_HEADER":
            case "BIFTOR_HIDE_TABS_COUNTERS":
            case "BIFTOR_DISABLE_TABS_SWIPE":
            case "BIFTOR_CHATE_HEADER_TAB_COUNTER_SIZE":
                if (getMessagesController().dialogFilters == null || getMessagesController().dialogFilters.isEmpty()) return false;
                break;
            default: return true;
        }
        SharedPreferences preferences = NiagramConfig.account(currentAccount);
        int style = preferences.getInt("BIFTOR_TABS_STYLE", 0);
        switch (row.key) {
            case "BIFTOR_RIGHTSIDE_TABS_ROUND_SIZE": return style == 2;
            case "BIFTOR_RIGHTSIDE_TABS_ALWAYS_OPEN": return style != 0;
            case "BIFTOR_RIGHTSIDE_TABS_HIDE_WHEN_SCROLL":
                return style == 2 && !preferences.getBoolean("BIFTOR_RIGHTSIDE_TABS_ALWAYS_OPEN", true);
            case "BIFTOR_CENTER_EACH_TAB_SIZE": return style != 2;
            case "BIFTOR_TABS_COUNTERS_COUNT_CHATS":
            case "BIFTOR_TABS_COUNTERS_NOT_MUTED":
            case "BIFTOR_CHATE_HEADER_TAB_COUNTER_SIZE": return !preferences.getBoolean("BIFTOR_HIDE_TABS_COUNTERS", false);
            default: return true;
        }
    }
    private void fontRow(int title, String key, boolean system, boolean light) {
        Row row = new Row(3, title); row.key = key; row.global = true;
        row.enabled = () -> org.telegram.messenger.NiagramFonts.enabled()
                && NiagramConfig.global().getBoolean("BIFTOR_ENABLE_SYSTEM_CUSTOM_FONT", false) == system;
        row.value = () -> NiagramConfig.global().getString(key, system ? light ? "sans-serif" : "sans-serif-medium" : "");
        row.action = () -> { if (rowEnabled(row)) { if (system) fonts().system(light); else fonts().pick(key); } };
        row.longAction = () -> resetNiagramFontRole(key);
        pages[0].add(row);
    }

    private void resetNiagramFontRole(String key) {
        if (!ownsSettings()) return;
        fonts().close();
        NiagramConfig.global().edit().remove(key).apply();
        org.telegram.messenger.NiagramFonts.invalidate();
        refreshRows(); fonts().restartHint();
    }

    private void resetNiagramFonts() {
        if (!ownsSettings()) return;
        fonts().close();
        NiagramConfig.global().edit().remove("BIFTOR_LIGHT_FONT").remove("BIFTOR_BOLD_FONT")
                .remove("BIFTOR_ITALIC_FONT").remove("BIFTOR_MONO_FONT")
                .remove("BIFTOR_SYSTEM_LIGHT_FONT").remove("BIFTOR_SYSTEM_BOLD_FONT").apply();
        org.telegram.messenger.NiagramFonts.invalidate();
        refreshRows(); fonts().restartHint();
    }

    private void resetNiagramAccountOrder() {
        if (!ownsSettings()) return;
        for (int slot = 0; slot < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; slot++) {
            if (org.telegram.messenger.UserConfig.getInstance(slot).isClientActivated()) {
                NiagramConfig.setAccountOrder(slot, -1);
            }
        }
        changed(); refreshRows();
        android.widget.Toast.makeText(getParentActivity(), LocaleController.getString(R.string.BiftorRestoredToDef), android.widget.Toast.LENGTH_SHORT).show();
    }

    private boolean onNiagramSettingLongClick(int page, int index) {
        if (!ownsSettings() || page < 0 || page >= pages.length || index < 0 || index >= pages[page].size()) return false;
        Row row = pages[page].get(index);
        if (row.longAction == null || !rowEnabled(row)) return false;
        row.longAction.run();
        return true;
    }

    private SharedPreferences preferences(Row row) {
        return row.preferenceOwner != null ? row.preferenceOwner.get() : row.xf ? org.telegram.messenger.NiagramXfConfig.global() : row.global ? NiagramConfig.global() : NiagramConfig.account(currentAccount);
    }


    /** Real IDs from the merged app resource table; no invented compile-only constants. */
    private static int xfStringId(String name) {
        android.content.Context context = org.telegram.messenger.ApplicationLoader.applicationContext;
        int id = context.getResources().getIdentifier(name, "string", context.getPackageName());
        if (id == 0) throw new android.content.res.Resources.NotFoundException(name);
        return id;
    }
    private void xfNavigation(int page, int label, String key, java.util.function.Supplier<BaseFragment> destination) {
        Row row = new Row(3, label); row.key = key;
        row.action = () -> { if (!ownsSettings()) return; BaseFragment screen = destination.get(); screen.setCurrentAccount(currentAccount); presentFragment(screen); };
        pages[page].add(row);
    }
    private void xfPasscodeAction(boolean panic) {
        Row row = new Row(4, xfStringId(panic ? "NiagramXfPanicCodeTitle" : "NiagramXfAccountCodeTitle"));
        row.key = panic ? "xf_nav_panic_code" : "xf_nav_account_code";
        row.subtitle = xfStringId("niagram_xf_separate_passcodes_availability");
        row.enabled = () -> org.telegram.messenger.NiagramXfPasscodes.supported()
                && !org.telegram.messenger.SharedConfig.passcodeHash.isEmpty();
        row.action = () -> {
            if (!ownsSettings() || !rowEnabled(row)) return;
            presentFragment(new NiagramXfPasscodeSettingsActivity(currentAccount,
                    panic ? -1 : currentAccount, this::refreshRows));
        };
        pages[7].add(row);
    }
    private void xfCheck(int page, int label, String key, boolean fallback) {
        Row row = new Row(1, label); row.xf = true; row.key = key; row.defaultBoolean = fallback;
        if (key.equals("forceFontWeightFallback")) {
            row.subtitle = xfStringId("niagram_xf_forceFontWeightFallback_info");
            row.enabled = () -> org.telegram.messenger.NiagramXfConfig.globalBool("TypefaceUseDefault", false);
        }
        pages[page].add(row);
    }
    private void xfChoice(int page, int label, String key, int fallback, int[] values, int... labels) {
        Row row = new Row(2, label); row.xf = true; row.key = key; row.defaultInt = fallback;
        row.optionValues = values; row.options = labels; pages[page].add(row);
    }
    private int choiceIndex(Row row) {
        int stored = "BackAnimationStyle".equals(row.key) ? org.telegram.messenger.NiagramNavigationAnimations.storedStyle() : preferences(row).getInt(row.key, row.defaultInt);
        if (row.optionValues != null) { for (int i = 0; i < row.optionValues.length; i++) if (row.optionValues[i] == stored) return i; return -1; }
        return stored;
    }
    private void xfSettingChanged(Row row) {
        if (row.key == null) return;
        if (row.key.equals("forceTryIpV6")) org.telegram.tgnet.ConnectionsManager.getInstance(currentAccount).setForceTryIpV6(preferences(row).getBoolean(row.key, false));
        if (!row.xf) return;
        if (row.key.equals("SortByUnread")) {
            getMessagesController().sortDialogs(null);
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogsNeedReload);
        }
        if (row.key.equals("HideArchive") || row.key.equals("DisableBotOpenButton")
                || row.key.equals("MediaPreview") || row.key.equals("UserAvatarsInMessagePreview")) {
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.updateInterfaces, org.telegram.messenger.MessagesController.UPDATE_MASK_ALL);
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogsNeedReload);
        }
        if (row.key.equals("IconReplacements")) fonts().restartHint();
        if (row.key.equals("BackAnimationStyle") || row.key.equals("SpringAnimationCrossfade")) { refreshRows(); fonts().restartHint(); }
        if(row.key.equals("DisableStories")||row.key.equals("HideStoriesFromHeader")) fonts().restartHint();
        if (row.key.equals("NameOrder")) {
            LocaleController.getInstance().recreateFormatters();
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
        }
        if (row.key.equals("TypefaceUseDefault") || row.key.equals("forceFontWeightFallback")) {
            AndroidUtilities.clearNiagramTypefaceCache(); fonts().restartHint();
        }
        if (row.key.equals("DisableSystemAccount")) {
            final int account = currentAccount; final long owner = settingsOwner; final int login = settingsLogin;
            Utilities.globalQueue.postRunnable(() -> {
                UserConfig user = UserConfig.getInstance(account);
                if (user.getClientUserId() != owner || user.loginTime != login || UserConfig.selectedAccount != account
                        || !org.telegram.messenger.NiagramRestrictedAccess.fullUi() || org.telegram.messenger.SharedConfig.appLocked) return;
                for (int slot = 0; slot < UserConfig.MAX_ACCOUNT_COUNT; slot++) if (UserConfig.getInstance(slot).isClientActivated()) {
                    org.telegram.messenger.ContactsController contacts = org.telegram.messenger.ContactsController.getInstance(slot);
                    contacts.deleteUnknownAppAccounts(); contacts.checkAppAccount();
                }
            });
        }
        refreshRows();
    }
    private void xfFolderRow() {
        Row row = new Row(3, xfStringId("niagram_xf_customSavePath")); row.xf = true; row.key = "customSavePath";
        row.value = () -> !preferences(row).contains(row.key) ? LocaleController.getString(R.string.Default)
                : preferences(row).getString(row.key, "").isEmpty() ? LocaleController.getString(xfStringId("niagram_xf_folder_empty")) : preferences(row).getString(row.key, "");
        row.action = () -> {
            if (!ownsSettings()) return;
            org.telegram.ui.Components.EditTextBoldCursor input = new org.telegram.ui.Components.EditTextBoldCursor(getParentActivity());
            input.setSingleLine(true); input.setTextSize(16); input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
            input.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText)); input.setHint(LocaleController.getString(xfStringId("niagram_xf_folder_hint")));
            input.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(8), AndroidUtilities.dp(16), AndroidUtilities.dp(8));
            input.setText(preferences(row).getString(row.key, "")); input.setSelection(input.length());
            AlertDialog dialog = new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(row.label)).setView(input)
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .setNeutralButton(LocaleController.getString(R.string.Reset), (d,w) -> { if (ownsSettings()) { preferences(row).edit().remove(row.key).apply(); refreshRows(); changed(); } })
                    .setPositiveButton(LocaleController.getString(R.string.Done), null).create();
            dialog.setOnShowListener(d -> dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (!ownsSettings()) return; String value = input.getText().toString().trim();
                if (value.length() > 255 || value.equals(".") || value.equals("..") || !value.matches("[A-Za-z0-9._ -]*")) { input.setError(LocaleController.getString(xfStringId("niagram_xf_folder_invalid"))); return; }
                preferences(row).edit().putString(row.key, value).apply(); refreshRows(); changed(); dialog.dismiss();
            }));
            showDialog(dialog);
        }; pages[0].add(row);
    }
    private void xfNativeIpv6Row() {
        Row row = new Row(1, xfStringId("niagram_xf_forceTryIpV6")); row.key = "forceTryIpV6";
        row.subtitle = xfStringId("niagram_xf_forceTryIpV6_info");
        row.preferenceOwner = () -> org.telegram.messenger.MessagesController.getMainSettings(currentAccount);
        pages[0].add(row);
    }

    private void xfPerformanceRow() {
        Row row = new Row(3, xfStringId("niagram_xf_DevicePerformanceClass")); row.key = "xf_native_performance_class";
        int[] labels = {R.string.Default, xfStringId("niagram_xf_performance_high"), xfStringId("niagram_xf_performance_average"), xfStringId("niagram_xf_performance_low")};
        row.value = () -> LocaleController.getString(labels[org.telegram.messenger.NiagramXfNativeControls.performanceChoice()]);
        row.action = () -> {
            if (!ownsSettings()) return;
            CharSequence[] choices = new CharSequence[labels.length]; for (int i=0;i<labels.length;i++) choices[i]=LocaleController.getString(labels[i]);
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(row.label)).setItems(choices,(d,which)->{
                if (!ownsSettings()) return;
                org.telegram.messenger.NiagramXfNativeControls.setPerformanceChoice(which); refreshRows(); changed(); fonts().restartHint();
            }).create());
        }; pages[8].add(row);
    }

    private static String xfLabel(String fa, String en) { return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()) ? fa : en; }
    private void xfAvatarChanged() {
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.updateInterfaces, org.telegram.messenger.MessagesController.UPDATE_MASK_ALL);
        changed();
    }
    private void xfAvatarCard(FrameLayout outer) {
        Context context=outer.getContext();outer.removeAllViews();outer.setPadding(AndroidUtilities.dp(12),AndroidUtilities.dp(16),AndroidUtilities.dp(12),AndroidUtilities.dp(16));outer.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        android.widget.LinearLayout column=new android.widget.LinearLayout(context);column.setOrientation(1);outer.addView(column,new FrameLayout.LayoutParams(-1,-2));
        android.widget.LinearLayout card=new android.widget.LinearLayout(context);card.setOrientation(1);card.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(16),Theme.getColor(Theme.key_windowBackgroundWhite)));column.addView(card,new android.widget.LinearLayout.LayoutParams(-1,-2));
        org.telegram.ui.Cells.NiagramXfAvatarCornersPreviewCell preview=new org.telegram.ui.Cells.NiagramXfAvatarCornersPreviewCell(context,this::ownsSettings,this::xfAvatarChanged);card.addView(preview,new android.widget.LinearLayout.LayoutParams(-1,AndroidUtilities.dp(222)));
        TextCheckCell unified=new TextCheckCell(context);unified.setTextAndCheck(xfLabel("گردی یکسان برای آواتارها","Unified corner radius"),org.telegram.messenger.NiagramXfAvatarCorners.unified(),false);card.addView(unified);
        unified.setOnClickListener(v->{if(!ownsSettings())return;boolean value=!org.telegram.messenger.NiagramXfAvatarCorners.unified();org.telegram.messenger.NiagramXfConfig.global().edit().putBoolean("singleCornerRadius",value).apply();unified.setChecked(value);preview.invalidate();xfAvatarChanged();});
        org.telegram.ui.Cells.TextInfoPrivacyCell info=new org.telegram.ui.Cells.TextInfoPrivacyCell(context);info.setText(xfLabel("گروه‌های موضوع‌دار از همان شکل آواتار پیام‌های گفتگو استفاده می‌کنند.","Topic groups will use the same avatar shape as chat messages."));column.addView(info);
        TextSettingsCell reset=new TextSettingsCell(context);reset.setText(xfLabel("بازگشت به گردی پیش‌فرض نیاگرام","Restore Niagram avatar defaults"),false);reset.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(16),Theme.getColor(Theme.key_windowBackgroundWhite)));column.addView(reset);
        reset.setOnClickListener(v->{if(!ownsSettings())return;org.telegram.messenger.NiagramXfAvatarCorners.reset();xfAvatarChanged();xfAvatarCard(outer);});
    }

    private void xfPasscodeVisibilityRows() {
        Row show=new Row(3,xfStringId("niagram_xf_showPasscodeSettings"));show.key="xf_passcode_visibility";
        show.enabled=()->!org.telegram.messenger.SharedConfig.passcodeHash.isEmpty();
        show.value=()->org.telegram.messenger.NiagramXfSettingsVisibility.hidden()?xfLabel("خاموش","Off"):xfLabel("روشن","On");
        show.action=()->{
            if(!ownsSettings()||!rowEnabled(show))return;
            if(org.telegram.messenger.NiagramXfSettingsVisibility.hidden()){org.telegram.messenger.NiagramXfSettingsVisibility.setHidden(false);finishFragment();return;}
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(show.label)).setMessage(xfLabel("تب رمز عبور و نتیجه‌های جستجوی آن مخفی می‌شوند. پیوند بازکردن این بخش روی همین دستگاه در حافظه کپی می‌شود؛ آن را نگه دارید. این پیوند جای رمز اصلی برنامه را نمی‌گیرد.","The passcode tab and its search results will be hidden. A link to reopen it on this device will be copied; keep it. The link does not replace the main app passcode."))
                .setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(xfLabel("کپی پیوند و مخفی‌کردن","Copy link and hide"),(d,w)->{if(!ownsSettings()||!rowEnabled(show))return;String link=org.telegram.messenger.NiagramXfSettingsVisibility.link();if(link==null)return;AndroidUtilities.addToClipboard(link);org.telegram.messenger.NiagramXfSettingsVisibility.setHidden(true);finishFragment();}).create());
        };pages[7].add(show);
        Row copy=new Row(3,xfStringId("niagram_xf_copyPasscodeSettingsLink"));copy.key="xf_passcode_settings_link";copy.enabled=show.enabled;
        copy.action=()->{if(!ownsSettings()||!rowEnabled(copy))return;String link=org.telegram.messenger.NiagramXfSettingsVisibility.link();if(link!=null)AndroidUtilities.addToClipboard(link);};pages[7].add(copy);
    }
    private void addXfSettingsRows() {
        header(0, xfStringId("niagram_xf_section_general")); header(1, xfStringId("niagram_xf_section_appearance"));
        header(4, xfStringId("niagram_xf_tab_moments")); header(5, xfStringId("niagram_xf_tab_translator"));
        header(6, xfStringId("niagram_xf_tab_plugins")); header(7, xfStringId("niagram_xf_tab_passcode")); header(8, xfStringId("niagram_xf_tab_experimental"));
        Row avatar = new Row(9, xfStringId("niagram_xf_avatarCorners")); avatar.key="xf_nav_avatar_corners";
        avatar.action=()->{if(!ownsSettings())return;NiagramXfAvatarSettingsActivity screen=new NiagramXfAvatarSettingsActivity();screen.setCurrentAccount(currentAccount);presentFragment(screen);};pages[1].add(avatar);
        xfCheck(1, xfStringId("niagram_xf_CenterActionBarTitle"), "CenterActionBarTitle", false);
        xfCheck(1, xfStringId("niagram_xf_CustomTitleUserName"), "CustomTitleUserName", false);
        xfCheck(1, xfStringId("niagram_xf_SortByUnread"), "SortByUnread", false);
        xfCheck(1, xfStringId("niagram_xf_DisableDialogsFloatingButton"), "DisableDialogsFloatingButton", false);
        xfCheck(1, xfStringId("niagram_xf_HideHomeSearchField"), "HideHomeSearchField", false);
        xfCheck(1, xfStringId("niagram_xf_SquareFloatingButton"), "SquareFloatingButton", false);
        xfCheck(1, xfStringId("niagram_xf_DisableBotOpenButton"), "DisableBotOpenButton", false);
        xfCheck(1, xfStringId("niagram_xf_MediaPreview"), "MediaPreview", true);
        xfCheck(1, xfStringId("niagram_xf_TabStyleStroke"), "TabStyleStroke", false);
        xfCheck(1, xfStringId("niagram_xf_UserAvatarsInMessagePreview"), "UserAvatarsInMessagePreview", false);
        xfCheck(1, xfStringId("niagram_xf_DoNotUnarchiveBySwipe"), "DoNotUnarchiveBySwipe", false);
        xfCheck(1, xfStringId("niagram_xf_OpenArchiveOnPull"), "OpenArchiveOnPull", false);
        pages[1].get(pages[1].size()-1).enabled=()->!org.telegram.messenger.NiagramXfConfig.globalBool("HideArchive",false);
        xfCheck(1, xfStringId("niagram_xf_HideArchive"), "HideArchive", false);
        xfCheck(1, xfStringId("niagram_xf_StrokeOnViews"), "StrokeOnViews", true);
        xfChoice(1, xfStringId("niagram_xf_IconReplacements"), "IconReplacements", 0, new int[]{0,1,2}, xfStringId("niagram_xf_IconReplacements_v_0"), xfStringId("niagram_xf_IconReplacements_v_1"), xfStringId("niagram_xf_IconReplacements_v_2"));
        xfNavigation(1, xfStringId("niagram_xf_open_tab_content"), "xf_nav_tab_content", NiagramXfFolderTabsSettingsActivity::new);
        xfNavigation(1, xfStringId("niagram_xf_open_drawer_controls"), "xf_nav_drawer_controls", NiagramXfDrawerSettingsActivity::new);
        xfNavigation(1, xfStringId("niagram_xf_open_main_tabs"), "xf_nav_main_tabs", NiagramXfMainTabsSettingsActivity::new);
        xfNavigation(1, xfStringId("niagram_xf_open_pill_stack"), "xf_nav_pill_stack", NiagramXfPillStackSettingsActivity::new);
        xfNavigation(0, xfStringId("niagram_xf_open_general_display"), "xf_nav_general_display", NiagramXfGeneralDisplaySettingsActivity::new);
        xfNavigation(0, xfStringId("niagram_xf_open_map_provider"), "xf_nav_map_provider", NiagramXfMapProviderSettingsActivity::new);
        xfNavigation(0, xfStringId("niagram_xf_open_dns"), "xf_nav_dns", NiagramXfDnsSettingsActivity::new);
        xfNavigation(0, xfStringId("niagram_xf_open_push"), "xf_nav_push", NiagramXfPushSettingsActivity::new);
        xfCheck(0, xfStringId("niagram_xf_PreferCommonGroupsTab"), "PreferCommonGroupsTab", false);
        xfChoice(0, xfStringId("niagram_xf_IdDcType"), "IdDcType", 1, new int[]{0,1,2}, xfStringId("niagram_xf_IdDcType_v_0"), xfStringId("niagram_xf_IdDcType_v_1"), xfStringId("niagram_xf_IdDcType_v_2"));
        xfChoice(0, xfStringId("niagram_xf_NameOrder"), "NameOrder", 0, new int[]{0,1,2}, xfStringId("niagram_xf_NameOrder_v_0"), xfStringId("niagram_xf_NameOrder_v_1"), xfStringId("niagram_xf_NameOrder_v_2"));
        xfCheck(1, xfStringId("niagram_xf_TypefaceUseDefault"), "TypefaceUseDefault", false);
        xfCheck(1, xfStringId("niagram_xf_HidePremiumSection"), "HidePremiumSection", false);
        xfCheck(1, xfStringId("niagram_xf_HideHelpSection"), "HideHelpSection", false);
        xfCheck(1, xfStringId("niagram_xf_DisableAvatarBlur"), "DisableAvatarBlur", false);
        xfCheck(8, xfStringId("niagram_xf_uploadBoost"), "uploadBoost", false);
        xfCheck(8, xfStringId("niagram_xf_enhancedFileLoader"), "enhancedFileLoader", false);
        xfCheck(8, xfStringId("niagram_xf_forceFontWeightFallback"), "forceFontWeightFallback", false);
        xfCheck(1, xfStringId("niagram_xf_ShowStickersRowToplevel"), "ShowStickersRowToplevel", false);
        xfCheck(0, xfStringId("niagram_xf_DisplayPersianCalendarByLatin"), "DisplayPersianCalendarByLatin", false);
        xfCheck(0, xfStringId("niagram_xf_DisableSystemAccount"), "DisableSystemAccount", false);
        xfCheck(0, xfStringId("niagram_xf_NoPreloadTrackIfRepeatOne"), "NoPreloadTrackIfRepeatOne", false);
        xfCheck(8, xfStringId("niagram_xf_EnhancedVideoBitrate"), "EnhancedVideoBitrate", false);
        xfCheck(0, xfStringId("niagram_xf_disableNotificationBubbles"), "disableNotificationBubbles", false);
        xfCheck(8, xfStringId("niagram_xf_ShowRPCError"), "ShowRPCError", false);
        xfCheck(1, xfStringId("niagram_xf_HideDividers"), "HideDividers", false);
        xfCheck(0, xfStringId("niagram_xf_SaveToChatSubfolder"), "SaveToChatSubfolder", false);
        xfFolderRow();
        xfCheck(7, xfStringId("niagram_xf_ShowNotificationPreviewWhenLocked"), "ShowNotificationPreviewWhenLocked", false);
        xfChoice(1, xfStringId("niagram_xf_NotificationIcon"), "NotificationIcon", 0, new int[]{0,1,2,3}, xfStringId("niagram_xf_NotificationIcon_v_0"), xfStringId("niagram_xf_NotificationIcon_v_1"), xfStringId("niagram_xf_NotificationIcon_v_2"), xfStringId("niagram_xf_NotificationIcon_v_3"));
        xfChoice(0, xfStringId("niagram_xf_DefaultHlsVideoQuality"), "DefaultHlsVideoQuality", 0, new int[]{0,1,2,3,4,5}, xfStringId("niagram_xf_DefaultHlsVideoQuality_v_0"), xfStringId("niagram_xf_DefaultHlsVideoQuality_v_1"), xfStringId("niagram_xf_DefaultHlsVideoQuality_v_2"), xfStringId("niagram_xf_DefaultHlsVideoQuality_v_3"), xfStringId("niagram_xf_DefaultHlsVideoQuality_v_4"), xfStringId("niagram_xf_DefaultHlsVideoQuality_v_5"));
        xfChoice(8, xfStringId("niagram_xf_VideoPlayerDecoder"), "VideoPlayerDecoder", -1, new int[]{-1,0,1,2}, xfStringId("niagram_xf_VideoPlayerDecoder_v_n1"), xfStringId("niagram_xf_VideoPlayerDecoder_v_0"), xfStringId("niagram_xf_VideoPlayerDecoder_v_1"), xfStringId("niagram_xf_VideoPlayerDecoder_v_2"));
        xfChoice(1, xfStringId("niagram_xf_SwitchStyle"), "SwitchStyle", 0, new int[]{0,1,2}, xfStringId("niagram_xf_SwitchStyle_v_0"), xfStringId("niagram_xf_SwitchStyle_v_1"), xfStringId("niagram_xf_SwitchStyle_v_2"));
        xfChoice(1, xfStringId("niagram_xf_SliderStyle"), "SliderStyle", 0, new int[]{0,1,2}, xfStringId("niagram_xf_SliderStyle_v_0"), xfStringId("niagram_xf_SliderStyle_v_1"), xfStringId("niagram_xf_SliderStyle_v_2"));
        xfCheck(8, xfStringId("niagram_xf_UseSystemAiService"), "UseSystemAiService", false);
        pages[8].get(pages[8].size()-1).subtitle = xfStringId("niagram_xf_UseSystemAiService_info");
        xfCheck(8, xfStringId("niagram_xf_local_extra_favorites"), "UnlimitedFavoredStickers", false);
        pages[8].get(pages[8].size()-1).subtitle = xfStringId("niagram_xf_local_extra_favorites_info");
        xfCheck(8, xfStringId("niagram_xf_SendLockedCustomEmojiAsSticker"), "SendLockedCustomEmojiAsSticker", false);
        pages[8].get(pages[8].size()-1).subtitle = xfStringId("niagram_xf_SendLockedCustomEmojiAsSticker_info");
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            xfChoice(8, xfStringId("niagram_xf_navigation_animation"), "BackAnimationStyle", -1, new int[]{-1,0,1,2}, xfStringId("niagram_xf_navigation_native"), xfStringId("niagram_xf_navigation_classic"), xfStringId("niagram_xf_navigation_spring"), xfStringId("niagram_xf_navigation_predictive"));
        } else {
            xfChoice(8, xfStringId("niagram_xf_navigation_animation"), "BackAnimationStyle", -1, new int[]{-1,0,1}, xfStringId("niagram_xf_navigation_native"), xfStringId("niagram_xf_navigation_classic"), xfStringId("niagram_xf_navigation_spring"));
        }
        pages[8].get(pages[8].size()-1).subtitle = xfStringId("niagram_xf_navigation_animation_info");
        xfCheck(8, xfStringId("niagram_xf_navigation_crossfade"), "SpringAnimationCrossfade", true);
        pages[8].get(pages[8].size()-1).enabled = () -> org.telegram.messenger.NiagramNavigationAnimations.storedStyle() == 1;
        pages[8].get(pages[8].size()-1).subtitle = xfStringId("niagram_xf_navigation_crossfade_info");
        xfCheck(8, xfStringId("niagram_xf_EnablePanguOnSending"), "EnablePanguOnSending", false);
        xfCheck(0, xfStringId("niagram_xf_Win32ExecutableFiles"), "Win32ExecutableFiles", false);
        xfCheck(0, xfStringId("niagram_xf_ArchiveFiles"), "ArchiveFiles", false);
        xfCheck(1, xfStringId("niagram_xf_sectionsSeparatedHeaders"), "sectionsSeparatedHeaders", false);
        xfCheck(1, xfStringId("niagram_xf_ForceSnowfall"), "ForceSnowfall", false);
        xfCheck(1, xfStringId("niagram_xf_AlwaysShowDownloadIcon"), "AlwaysShowDownloadIcon", false);
        xfPerformanceRow();
        xfCheck(8, xfStringId("niagram_xf_DisableStories"), "DisableStories", false);
        pages[8].get(pages[8].size()-1).subtitle=xfStringId("niagram_xf_story_visibility_info");
        xfCheck(8, xfStringId("niagram_xf_HideStoriesFromHeader"), "HideStoriesFromHeader", false);
        pages[8].get(pages[8].size()-1).subtitle=xfStringId("niagram_xf_story_visibility_info");

        xfChoice(8, xfStringId("niagram_xf_customAudioBitrate"), "customAudioBitrate", 32, new int[]{32,64,128,192,256,320}, xfStringId("niagram_xf_bitrate_32"), xfStringId("niagram_xf_bitrate_64"), xfStringId("niagram_xf_bitrate_128"), xfStringId("niagram_xf_bitrate_192"), xfStringId("niagram_xf_bitrate_256"), xfStringId("niagram_xf_bitrate_320"));
        pages[8].get(pages[8].size()-1).enabled = org.telegram.messenger.voip.NativeInstance::customGroupAudioBitrateSupported;
        pages[8].get(pages[8].size()-1).subtitle = xfStringId("niagram_xf_customAudioBitrate_info");
        xfNavigation(8, xfStringId("niagram_xf_sensitiveContent"), "xf_nav_sensitive_content", NiagramXfContentSettingsActivity::new);

        xfCheck(8, xfStringId("niagram_xf_SendMp4DocumentAsVideo"), "SendMp4DocumentAsVideo", false);
        pages[8].get(pages[8].size()-1).subtitle = xfStringId("niagram_xf_SendMp4DocumentAsVideo_info");
        xfCheck(8, xfStringId("niagram_xf_disableChoosingSticker"), "disableChoosingSticker", false);
        pages[8].get(pages[8].size()-1).subtitle = xfStringId("niagram_xf_disableChoosingSticker_info");
        xfNativeIpv6Row();
        xfNavigation(4,xfStringId("niagram_xf_open_moments"),"xf_nav_moments",NiagramXfMomentsActivity::new);
        xfNavigation(5,xfStringId("niagram_xf_open_translator"),"xf_nav_translator",NiagramTranslatorSettingsActivity::new);
        xfNavigation(6,xfStringId("niagram_xf_open_plugins"),"xf_nav_plugins",com.exteragram.messenger.plugins.ui.PluginsActivity::new);
        xfNavigation(7,xfStringId("niagram_xf_open_passcode"),"xf_nav_passcode",PasscodeActivity::determineOpenFragment);
        xfPasscodeAction(false);
        xfPasscodeAction(true);
        xfPasscodeVisibilityRows();
        xfNavigation(2,xfStringId("niagram_xf_open_chat_tools"),"xf_nav_chat_tools",()->new NiagramTranslatorSettingsActivity(true));
        xfNavigation(2,xfStringId("niagram_xf_open_chat_behavior"),"xf_nav_chat_behavior",NiagramXfChatSettingsActivity::new);
        header(3,xfStringId("niagram_xf_about_extra"));
        xfNavigation(3,xfStringId("niagram_xf_open_cloud"),"xf_nav_cloud",NiagramXfCloudSettingsActivity::new);
        xfNavigation(3,xfStringId("niagram_xf_open_about"),"xf_nav_about",NiagramXfAboutActivity::new);
    }

    private void toggleLoginCodeGuard() {
        if (!ownsSettings()) return;
        final int account = currentAccount;
        final long owner = NiagramLoginCodeGuard.getOwner(account);
        final UserConfig config = getUserConfig();
        final int loginTime = config.loginTime;
        if (owner <= 0 || config.getCurrentUser() == null) return;
        if (NiagramLoginCodeGuard.isEnabled(account)) {
            NiagramLoginCodeGuard.setEnabled(account, owner, false);
            refreshRows();
            return;
        }
        showDialog(new AlertDialog.Builder(getParentActivity())
                .setTitle(LocaleController.getString(R.string.NiagramLoginCodeGuard))
                .setMessage(LocaleController.getString(R.string.NiagramLoginCodeGuardConfirm))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.Enable), (dialog, which) -> {
                    if (!ownsSettings() || currentAccount != account || getUserConfig() != config
                            || config.loginTime != loginTime || NiagramLoginCodeGuard.getOwner(account) != owner) return;
                    NiagramLoginCodeGuard.setEnabled(account, owner, true);
                    refreshRows();
                }).create());
    }

    private String loginCodeGuardValue() {
        int label;
        switch (NiagramLoginCodeGuard.getOutcome(currentAccount)) {
            case WAITING: label = R.string.NiagramLoginCodeWaiting; break;
            case PENDING: label = R.string.NiagramLoginCodePending; break;
            case CONFIRMED: label = R.string.NiagramLoginCodeConfirmed; break;
            case REJECTED: label = R.string.NiagramLoginCodeRejected; break;
            case NETWORK_ERROR: label = R.string.NiagramLoginCodeNetworkError; break;
            case RATE_LIMITED: label = R.string.NiagramLoginCodeRateLimited; break;
            case SERVER_ERROR: label = R.string.NiagramLoginCodeServerError; break;
            default: label = R.string.NiagramLoginCodeGuardOff;
        }
        return LocaleController.getString(label);
    }

    @Override
    public boolean onFragmentCreate() {
        settingsOwner = getUserConfig().getClientUserId();
        settingsLogin = getUserConfig().loginTime;
        header(0, R.string.BiftorPrivacyCat);
        Row ghost = new Row(3, R.string.BiftorGhostMod);
        ghost.value = () -> Integer.bitCount(NiagramPrivacy.active(currentAccount)) + "/5";
        ghost.action = () -> { if (ownsSettings()) presentFragment(new NiagramGhostSettingsActivity()); };
        pages[0].add(ghost);
        check(0, R.string.NiagramHideOwnPhone, R.string.NiagramHideOwnPhoneInfo, true, org.telegram.messenger.NiagramOwnPhonePrivacy.KEY, false);
        Row guard = new Row(3, R.string.NiagramLoginCodeGuard);
        guard.value = this::loginCodeGuardValue;
        guard.enabled = () -> NiagramLoginCodeGuard.getOwner(currentAccount) > 0;
        guard.action = this::toggleLoginCodeGuard;
        pages[0].add(guard);
        check(0, R.string.NiagramKeepDeleted, R.string.NiagramKeepDeletedInfo, false,
                org.telegram.messenger.NiagramDeletedMessages.preferenceKey(settingsOwner), false);
        Row deletedArchive = new Row(3, R.string.NiagramDeletedArchive);
        deletedArchive.action = () -> {
            if (ownsSettings() && org.telegram.messenger.NiagramRestrictedAccess.fullUi()) {
                NiagramDeletedMessagesActivity archive = new NiagramDeletedMessagesActivity();
                archive.setCurrentAccount(currentAccount);
                presentFragment(archive);
            }
        };
        pages[0].add(deletedArchive);
        if (!NiagramConfig.global().getBoolean("abcde", true)) {
            check(0, R.string.BiftorGhostModHeaderLongClick, R.string.BiftorGhostModHeaderLongClickSub, false, "mVsQL", true);
            check(0, R.string.BiftorGhostModIndicator, 0, false, "bV4yo", true);
        }
        org.telegram.messenger.NiagramRestrictedAccess.Token storySettings =
                org.telegram.messenger.NiagramRestrictedAccess.capture(currentAccount);
        check(0, R.string.NiagramConfirmStoryFeed, R.string.NiagramConfirmStoryFeedInfo, false,
                org.telegram.messenger.NiagramPrivacy.storyFeedConfirmationKey(settingsOwner), false);
        pages[0].get(pages[0].size() - 1).enabled = () ->
                org.telegram.messenger.NiagramRestrictedAccess.fullUi()
                        && org.telegram.messenger.NiagramRestrictedAccess.current(storySettings);
        header(0, R.string.BiftorSidebarCat);
        Row sortAccounts = new Row(8, R.string.BiftorSortAccounts);
        sortAccounts.subtitle = R.string.BiftorLongClickSetDefault;
        sortAccounts.longAction = this::resetNiagramAccountOrder;
        pages[0].add(sortAccounts);
        check(0, R.string.BiftorHideOffAccounts, R.string.BiftorHideOffAccountsSub, true, "BIFTOR_HIDE_OFF_ACCOUNT", false);
        choice(0, R.string.BiftorDrawerShowNameType, true, "BIFTOR_DRAWER_NAME_TYPE", 0,
                R.string.BiftorName, R.string.BiftorPhone, R.string.BiftorUserName, R.string.BiftorUserId, R.string.BiftorHide);
        choice(0, R.string.BiftorDrawerShowPhoneType, true, "BIFTOR_DRAWER_PHONE_TYPE", 1,
                R.string.BiftorName, R.string.BiftorPhone, R.string.BiftorUserName, R.string.BiftorUserId, R.string.BiftorHide);
        check(0, R.string.BiftorChangeDrawerMenuToAvatar, R.string.BiftorChangeDrawerMenuToAvatarSub, true, "BIFTOR_CHANGE_DRAWER_BUTTON_TOAVATAR", false);
        check(0, R.string.BiftorUserPhotoAsProfileCellBG, 0, true, "BIFTOR_ENABLE_DRAWER_USER_PHOTO_BG", true);
        choice(0, R.string.BiftorDisplayDirectChats, false, "BIFTOR_DIRECT_CHAT_SHOW_TYPE", 2,
                R.string.BiftorDisplayDirectChatsSide, R.string.BiftorDisplayDirectChatsTab, R.string.BiftorDisplayDirectChatsSideTab);
        check(0, R.string.NiagramTorReplaceDrawer, R.string.NiagramTorReplaceDrawerInfo,
                true, org.telegram.messenger.niagram.NiagramTorController.DRAWER_KEY, false);
        pages[0].get(pages[0].size() - 1).enabled = org.telegram.messenger.niagram.NiagramTorController::supported;
        Row tor = new Row(3, R.string.NiagramTor);
        tor.action = () -> presentFragment(new NiagramTorSettingsActivity(currentAccount, false));
        pages[0].add(tor);
        Row shadowsocks = new Row(3, R.string.NiagramShadowsocks);
        shadowsocks.action = () -> presentFragment(new NiagramShadowsocksSettingsActivity(currentAccount));
        pages[0].add(shadowsocks);
        header(0, R.string.BiftorFontsPickerCat);
        check(0, R.string.BiftorEnableCustomFont, 0, true, "BIFTOR_ENABLE_CUSTOM_FONT", false);
        check(0, R.string.BiftorEnableSystemCustomFont, 0, true, "BIFTOR_ENABLE_SYSTEM_CUSTOM_FONT", false);
        pages[0].get(pages[0].size() - 1).enabled = org.telegram.messenger.NiagramFonts::enabled;
        fontRow(R.string.BiftorSystemFontBold, "BIFTOR_SYSTEM_BOLD_FONT", true, false);
        fontRow(R.string.BiftorSystemFontLight, "BIFTOR_SYSTEM_LIGHT_FONT", true, true);
        fontRow(R.string.BiftorFontsPickerLight, "BIFTOR_LIGHT_FONT", false, true);
        fontRow(R.string.BiftorFontsPickerBold, "BIFTOR_BOLD_FONT", false, false);
        fontRow(R.string.BiftorFontsPickerItalic, "BIFTOR_ITALIC_FONT", false, false);
        fontRow(R.string.BiftorFontsPickerMono, "BIFTOR_MONO_FONT", false, false);
        Row emoji = new Row(3, R.string.BiftorEmojiSize);
        emoji.key = "BIFTOR_EMOJI_SIZE"; emoji.global = true;
        emoji.enabled = org.telegram.messenger.NiagramFonts::enabled;
        emoji.value = () -> String.valueOf(NiagramConfig.global().getInt(emoji.key, 20));
        emoji.action = () -> showNiagramEmojiSize();
        emoji.longAction = () -> {
            if (!ownsSettings()) return;
            NiagramConfig.global().edit().putInt("BIFTOR_EMOJI_SIZE", 20).putBoolean("BIFTOR_EMOJI_VERTICAL_ALIGNMENT_BOTTOM", true).apply();
            refreshRows(); changed();
        };
        pages[0].add(emoji);
        Row fontHelp = new Row(6, R.string.BiftorLongClickOnEachOneToReset);
        fontHelp.longAction = this::resetNiagramFonts;
        pages[0].add(fontHelp);
        header(0, R.string.BiftorOthersCat);
        choice(0, R.string.BiftorSetTabletMode, true, "BIFTOR_SET_TABLET_MODE", 0,
                R.string.BiftorSetTabletModeAuto, R.string.BiftorSetTabletModeAlwaysTablet, R.string.BiftorSetTabletModeAlwaysPhone);
        check(0, R.string.BiftorDisablePerformanceDetection, R.string.BiftorDisablePerformanceDetectionSub,
                true, "BIFTOR_DISABLE_DEVICE_PERFORMANCE_DETECT", false);
        choice(0, R.string.BiftorOpenVideoBy, true, "BIFTOR_PLAY_VIDEO_CONFIG", 0,
                R.string.BiftorVideoPlayerAlwaysInternal, R.string.BiftorVideoPlayerAlwaysExternal, R.string.BiftorVideoPlayerAlwaysAsk);
        Row rate = new Row(3, R.string.BiftorAudioBitrate);
        rate.key = "BIFTOR_AUDIO_BITRATE"; rate.global = true;
        rate.value = () -> LocaleController.formatString("BiftorBitrateKbps", R.string.BiftorBitrateKbps,
                org.telegram.messenger.NiagramRecording.sampleRate() / 1000);
        rate.action = () -> {
            CharSequence[] labels = new CharSequence[3]; int[] rates = {16000, 32000, 48000};
            for (int i = 0; i < rates.length; i++) labels[i] = LocaleController.formatString(
                    "BiftorBitrateKbps", R.string.BiftorBitrateKbps, rates[i] / 1000);
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(rate.label))
                    .setItems(labels, (dialog, which) -> {
                        if (!ownsSettings()) return;
                        NiagramConfig.global().edit().putInt(rate.key, rates[which]).apply(); refreshRows();
                    }).create());
        };
        pages[0].add(rate);
        if (org.telegram.messenger.NiagramRecording.effectsAvailable())
            check(0, R.string.BiftorVoiceEnhancements, R.string.BiftorVoiceEnhancementsSub, true, "BIFTOR_AUDIO_ENHANCE", false);
        check(0, R.string.BiftorKeepScreenOn, R.string.BiftorKeepScreenOnSub, true, "BIFTOR_KEEP_SCREEN_ON", false);
        check(0, R.string.BiftorAlwaysUsePersianCalendar, 0, true, "BIFTOR_AlWAYS_USE_PERSIAN_CALENDAR", false);

        check(0, R.string.BiftorShowExactNumberOfMembers, R.string.BiftorShowExactNumberOfMembersSub,
                false, NiagramConfig.SHOW_EXACT_COUNTS, false);

        check(0, R.string.niagram_hide_language_suggestion, 0, true, "NIAGRAM_HIDE_LANGUAGE_SUGGESTION", false);
        check(0, R.string.niagram_hide_optional_update_prompts, R.string.niagram_hide_optional_update_prompts_info,
                true, "NIAGRAM_HIDE_OPTIONAL_UPDATE_PROMPTS", false);
        Row releasePage = new Row(3, R.string.niagram_open_release_page);
        releasePage.subtitle = R.string.niagram_open_release_page_info;
        releasePage.action = () -> {
            if (ownsSettings() && getParentActivity() != null) {
                org.telegram.messenger.browser.Browser.openUrl(getParentActivity(), "https://github.com/amir6466/Niagram/releases");
            }
        };
        pages[0].add(releasePage);

        Row contactTools = new Row(3, R.string.NiagramContactTools);
        contactTools.action = () -> {
            if (ownsSettings()) presentFragment(new NiagramContactToolsActivity(currentAccount));
        };
        pages[0].add(contactTools);

        if (org.telegram.messenger.NiagramRestrictedCoverage.ready()
                && org.telegram.messenger.NiagramRestrictedUnlockStore.supported()
                && !org.telegram.messenger.SharedConfig.passcodeHash.isEmpty()) {
            Row restricted = new Row(3, R.string.NiagramRestrictedTitle);
            restricted.action = () -> { if (ownsSettings()) presentFragment(new NiagramRestrictedPrimaryActivity(currentAccount)); };
            pages[0].add(restricted);
        }
        header(0, R.string.BiftorHiddenChats);
        Row passcode = new Row(3, R.string.BiftorSetPassCodeForHiddenChats);
        passcode.action = () -> {
            org.telegram.messenger.NiagramHiddenPasscode.load();
            NiagramHiddenPasscodeActivity screen = new NiagramHiddenPasscodeActivity(
                    org.telegram.messenger.NiagramHiddenPasscode.hash.isEmpty() ? 0 : 2);
            screen.setCurrentAccount(currentAccount);
            presentFragment(screen);
        };
        pages[0].add(passcode);
        choice(0, R.string.BiftorHiddenChatsButton, true, "BIFTOR_HIDDEN_CHATS_BUTTON", 0,
                R.string.BiftorHiddenChatsButtonNewMessages, R.string.BiftorHiddenChatsButtonOpenDrawer);
        check(0, R.string.BiftorRemoveHiddenChatsFromSearch, 0, true, "BIFTOR_REMOVE_HIDDEN_CHATS_FROM_SEARCH", false);
        header(0,R.string.BiftorBackUpAndRestoreCat);
        Row backup=new Row(3,R.string.BiftorBackUp);backup.action=()->backups().backup();pages[0].add(backup);
        Row restore=new Row(3,R.string.BiftorRestore);restore.action=()->backups().restore();pages[0].add(restore);
        Row reset=new Row(3,R.string.BiftorRestoreToDef);reset.action=()->backups().reset();pages[0].add(reset);
        header(1, R.string.BiftorChatListCat);
        avatarChoice(false); avatarChoice(true);
        check(1, R.string.BiftorOpenAvatarPhoto, R.string.BiftorOpenAvatarPhotoSub, false, "BIFTOR_OPEN_AVATAR_PHOTO", true);
        check(1, R.string.BiftorShowViewCount, R.string.BiftorShowViewCountSub, false, "BIFTOR_SHOW_CHANNEL_VIEW_COUNT", false);
        check(1, R.string.BiftorChangeToSaveMsg, R.string.BiftorChangeToSaveMsgSub, false, "BIFTOR_CHANGE_FLOATING_NEWMSG", false);
        check(1, R.string.BiftorHideSponsorProxy, R.string.BiftorHideSponsorProxySub,
                true, NiagramConfig.HIDE_PROXY_SPONSOR, false);
        header(1, R.string.Tabs);
        choice(1, R.string.BiftorTabsStyle, false, "BIFTOR_TABS_STYLE", 0,
                R.string.BiftorShowTabsAtTop, R.string.BiftorShowTabsAtBottom, R.string.BiftorVerticalRightSideBar);
        check(1,R.string.BiftorRightSideAlwaysOpen,0,false,"BIFTOR_RIGHTSIDE_TABS_ALWAYS_OPEN",true);
        check(1,R.string.BiftorRightSideHideWhenScroll,0,false,"BIFTOR_RIGHTSIDE_TABS_HIDE_WHEN_SCROLL",true);
        numberRow(1,R.string.BiftorVerticalRightSideRoundSize,false,"BIFTOR_RIGHTSIDE_TABS_ROUND_SIZE",60,35,60);
        numberRow(1,R.string.BiftorTabsCenterEachTabs,false,"BIFTOR_CENTER_EACH_TAB_SIZE",60,20,200);
        check(1,R.string.NiagramHideAllTab,0,false,"BIFTOR_HIDE_TAB_ALL",false);
        check(1,R.string.HeaderTabCounterCountChats,0,false,"BIFTOR_TABS_COUNTERS_COUNT_CHATS",false);
        check(1,R.string.HeaderTabCounterCountNotMuted,0,false,"BIFTOR_TABS_COUNTERS_NOT_MUTED",false);

        check(1, R.string.BiftorShowFolderNameInHeader, 0, false, "BIFTOR_SHOW_TAB_NAME_IN_HEADER", true);
        check(1, R.string.HideTabsCounters, 0, false, "BIFTOR_HIDE_TABS_COUNTERS", false);
        check(1, R.string.BiftorDisableChangeTabSwipe, 0, false, "BIFTOR_DISABLE_TABS_SWIPE", false);
        check(1, R.string.BiftorShowCloudIconInHeader, 0, false, "BIFTOR_SHOW_CLOUD_ICON_IN_HEADER", true);
        check(1, R.string.BiftorRemoveCallButtonInProfile, 0, false, "BIFTOR_REMOVE_CALL_BUTTON_IN_PROFILE", false);

        numberRow(1, R.string.TabsUnreadTextSize, false, "BIFTOR_CHATE_HEADER_TAB_COUNTER_SIZE", 13, 8, 20);
        header(1, R.string.BiftorButtonsCat);
        check(1, R.string.BiftorShowDirectSaveToCloud, 0, false, "BIFTOR_SHOW_DIRECT_SAVE", false);
        check(1, R.string.BiftorShowDirectEdit, 0, false, "BIFTOR_SHOW_DIRECT_EDIT", false);
        check(1, R.string.BiftorShowDirectShare, 0, false, "BIFTOR_SHOW_DIRECT_SHARE", false);
        check(1, R.string.BiftorShowPaintBtn, 0, false, "BIFTOR_SHOW_PAINT_BUTTON", false);
        check(1, R.string.BiftorHideWriteAsChannel, R.string.BiftorHideWriteAsChannelSub, false, "BIFTOR_HIDE_WRITE_CHANNLE_BUTTON", false);
        check(1, R.string.BiftorHideChannelMuteButton, 0, false, "BIFTOR_HIDE_CHANNEL_MUTE_BUTTON", false);
        header(1, R.string.BiftorContextMenuCat);
        Row messageMenu=new Row(3,R.string.BiftorMsgContextMenu);messageMenu.subtitle=R.string.BiftorMsgContextMenuSub;
        messageMenu.action=()->presentFragment(new NiagramMenuSettingsActivity(currentAccount,false));pages[1].add(messageMenu);
        check(1, R.string.BiftorHideChatPreViewClearButton, R.string.BiftorHideChatPreViewClearButtonSub, false, "BIFTOR_HIDE_CHAT_CLEAR_BUTTON", true);
        check(1, R.string.BiftorHideChatPreViewDeleteButton, R.string.BiftorHideChatPreViewDeleteButtonSub, false, "BIFTOR_HIDE_CHAT_DELETE_BUTTON", true);

        header(2, R.string.BiftorChatting);
        check(2, R.string.EnableSwipeLeftReply, 0, false, "BIFTOR_ENABLE_SWIPE_LEFT_REPLY", true);
        check(2, R.string.EnableSwipeRightForward, 0, false, "BIFTOR_ENABLE_SWIPE_RIGHT_FORWARD", true);
        check(2, R.string.DisableSwipeBack, R.string.DisableSwipeBackSub, false, "BIFTOR_DISABLE_SWIPE_RIGHT_BACK", false);
        pages[2].get(pages[2].size() - 1).enabled = () -> NiagramConfig.account(currentAccount).getBoolean("BIFTOR_ENABLE_SWIPE_RIGHT_FORWARD", true);
        check(2, R.string.BiftorVibrationSwipeReply, 0, false, "BIFTOR_ENABLE_VIBRATIOM_SWIPE_REPLY", true);
        pages[2].get(pages[2].size() - 1).enabled = () -> NiagramConfig.account(currentAccount).getBoolean("BIFTOR_ENABLE_SWIPE_LEFT_REPLY", true)
                || NiagramConfig.account(currentAccount).getBoolean("BIFTOR_ENABLE_SWIPE_RIGHT_FORWARD", true);
        check(2,R.string.EnableCustomMarkDown,R.string.EnableCustomMarkDownSub,false,"BIFTOR_ENABLE_CUSTOM_MARKDOWN_PANEL",false);
        check(2, R.string.BiftorFullWidthMsgs, 0, false, "BIFTOR_FULL_WIDTH_PHOTO", true);
        percentRow(2, R.string.BiftorFullWidthThreshold, "BIFTOR_FULL_WIDTH_PHOTO_THRESHOLD", .84f, 46, 96, .01f, .90f);
        pages[2].get(pages[2].size() - 1).enabled = () -> NiagramConfig.account(currentAccount).getBoolean("BIFTOR_FULL_WIDTH_PHOTO", true);
        percentRow(2, R.string.BiftorSendingPhotoQuality, "BIFTOR_SENDING_PHOTO_QUALITY", 87f, 20, 100, 1f, 87f);
        choice(2,R.string.BiftorCopyMsgOwnerName,false,"BIFTOR_COPY_MSG_AUTHOR_NAME",3,
                R.string.BiftorCopyMsgWithOwnerName,R.string.BiftorCopyMsgWithOutOwnerName,R.string.BiftorCopyMsgAlwaysAsk,R.string.Default);
        choice(2, R.string.BiftorSaveToCloudDefaultAction, false, "BIFTOR_SAVE_TO_CLOUD_DEF_ACTION", 0,
                new int[]{R.string.BiftorSaveToCloudAskAlways, R.string.BiftorSaveWithQuot, R.string.BiftorSaveWithOutQuot});
        header(2, R.string.QuickBarCat);
        check(2,R.string.ShowQuickBar,0,false,"BIFTOR_SHOW_QUICK_BAR",false);
        check(2,R.string.VerticalQuickBar,0,false,"BIFTOR_VERTICAL_QUICK_BAR",false);
        check(2,R.string.CenterQuickBarButton,0,false,"BIFTOR_CENRER_QUICK_BAR_BTN",false);
        check(2,R.string.DoNotCloseQuickBar,0,false,"BIFTOR_DONOT_CLOSE_QUICK_BAR",false);
        check(2,R.string.AlwaysBackToMain,0,false,"BIFTOR_QUICK_BAR_ALWAYS_BACK_TO_MAIN",false);
        check(2,R.string.HideQuickBarOnScroll,0,false,"BIFTOR_HIDE_QUICK_BAR_ON_SCROLL",true);
        check(2,R.string.ShowMembersOnQuickBar,0,false,"BIFTOR_QUICK_BAR_SHOW_MEMBERS",false);
        quickBarAction(false,false); quickBarAction(true,false); quickBarAction(true,true);
        header(2,R.string.niagram_forward_tabs);
        choice(2,R.string.BiftorForwardTabStyle,false,"BIFTOR_FORWARD_TAB_STYLE",0,R.string.BiftorForwardTabStyleNormal,R.string.BiftorForwardTabStyleFolders,R.string.BiftorForwardTabStyleHide);
        check(2,R.string.BiftorTabsFitToScreen,R.string.BiftorTabsFitToScreenSub,false,"BIFTOR_SHAREMENU_FIT_TABS_TO_SCREEN",false);
        numberRow(2,R.string.BiftorNumberOfVisibleTabs,false,"BIFTOR_SHAREMENU_EACH_TAB_SIZE",3,2,10);
        Row forwardTabs=new Row(3,R.string.niagram_forward_tabs);forwardTabs.action=()->presentFragment(new NiagramMenuSettingsActivity(currentAccount,false,true));pages[2].add(forwardTabs);
        header(2, R.string.BiftorSendConfirmCat);
        check(2, R.string.BiftorConfirmToSendVoice, 0, false, "BIFTOR_CONFIRM_VOICE", true);
        check(2, R.string.BiftorConfirmToSendRoundVideo, 0, false, "BIFTOR_CONFIRM_ROUND_VIDEO", true);
        check(2, R.string.BiftorConfirmToSendSticker, 0, false, "BIFTOR_CONFIRM_STICKER", false);
        check(2, R.string.BiftorConfirmToSendGIF, 0, false, "BIFTOR_CONFIRM_GIF", false);
        header(2, R.string.SharedMedia);
        check(2, R.string.BiftorEnableCameraAttachMenu, 0, false, "BIFTOR_SHOW_CAMERA_ATTACHMENU", true);
        check(2, R.string.BiftorEnableAutoDownloadNextMedia, 0, false, "BIFTOR_AUTODOWNLOAD_NEXT_MEDIA", true);
        check(2,R.string.BiftorMergeMsgsIntoOne,R.string.BiftorMergeMsgsIntoOneSub,false,"BIFTOR_MERGE_MSG",false);
        numberRow(2,R.string.BiftorMergeMsgsTime,false,"BIFTOR_MERGE_MSG_TIME",20,10,60);
        numberRow(2,R.string.BiftorMergeMsgsChars,false,"BIFTOR_MERGE_MSG_CHARS",30,20,80);
        check(2, R.string.NiagramCopyPublicSource, R.string.NiagramCopyPublicSourceHelp,
                false, NiagramConfig.COPY_PUBLIC_SOURCE, false);
        check(2, R.string.NiagramQuietAttachedStickerErrors, R.string.NiagramQuietAttachedStickerErrorsHelp,
                false, NiagramConfig.QUIET_ATTACHED_STICKER_ERRORS, false);
        check(2, R.string.BiftorShowForwardConfirm, R.string.BiftorShowForwardConfirmsSub, false, "BIFTOR_SHOW_FORWARD_CONFIRM_PANEL", false);
        check(2, R.string.BiftorKeepSelectionAfterForward, R.string.BiftorKeepSelectionAfterForwardSub, false, "BIFTOR_KEEP_SELECTION_AFTER_FORWARD", false);
        check(2, R.string.BiftorDisableVoiceProximitySensor, R.string.BiftorDisableVoiceProximitySensorSub,
                true, "BIFTOR_DISBLE_VOICE_PROXIMITY", false);

        choice(1,R.string.BiftorChatBotButton,false,"BIFTOR_BOT_BUTTON_CONFIG",0,R.string.BiftorChatBotShow,R.string.BiftorReplaceBotWithMentionBtn,R.string.BiftorChatBotHide);
        choice(2,R.string.BiftorUserMentionListLongTap,false,"BIFTOR_MENTION_LIST_LONGTAP",0,R.string.BiftorUserMentionInsertName,R.string.BiftorUserMentionInsertCustomName);
        reactionPositionRow();
        check(2, R.string.BiftorSyncChatTheme, R.string.BiftorSyncChatThemeSub, false, "BIFTOR_SYNC_CHAT_THEME", true);
        check(2, R.string.BiftorGoToNextChannel, R.string.BiftorGoToNextChannelSub, false, "BIFTOR_GO_TO_NEXT_CHANNEL", true);

        Row version = new Row(3, R.string.niagram_support_version);
        version.value = () -> org.telegram.messenger.BuildVars.BUILD_VERSION_STRING;
        version.action = () -> { if (ownsSettings()) AndroidUtilities.addToClipboard("Niagram " + org.telegram.messenger.BuildVars.BUILD_VERSION_STRING); };
        pages[3].add(version);
        aboutRow(R.string.BGramChangeLog, 0, () -> support().changelog());
        header(3, R.string.BiftorSupport);
        aboutRow(R.string.BiftorAppHints, R.string.BiftorAppHintsSub, () -> support().guide());
        aboutRow(R.string.BGramOfficialChannel, R.string.BGramOfficialChannelSub, () -> support().channel());
        aboutRow(R.string.BGramOfficialGroups, R.string.BGramOfficialGroupsSub, () -> support().groups());
        aboutRow(R.string.BGramRateApp, R.string.BGramRateAppSub, () -> support().rate());
        aboutRow(R.string.BiftorAppCredits, R.string.BiftorAppCreditsSub, () -> support().credits());
        addXfSettingsRows();
        return super.onFragmentCreate();
    }

    private void showNiagramEmojiSize() {
        if (getParentActivity() == null) return;
        android.widget.LinearLayout panel = new android.widget.LinearLayout(getParentActivity());
        panel.setOrientation(android.widget.LinearLayout.VERTICAL); panel.setPadding(AndroidUtilities.dp(16), 0, AndroidUtilities.dp(16), 0);
        android.widget.TextView value = new android.widget.TextView(getParentActivity());
        value.setGravity(Gravity.CENTER); value.setTextColor(Theme.getColor(Theme.key_dialogTextBlack)); value.setTextSize(16);
        android.widget.TextView preview = new android.widget.TextView(getParentActivity());
        preview.setGravity(Gravity.CENTER); preview.setTextColor(Theme.getColor(Theme.key_dialogTextBlack)); preview.setTextSize(org.telegram.messenger.SharedConfig.fontSize);
        Runnable render = () -> {
            value.setText(String.valueOf(NiagramConfig.global().getInt("BIFTOR_EMOJI_SIZE", 20)));
            preview.setText(org.telegram.messenger.Emoji.replaceEmojiNiagramPreview(
                    LocaleController.formatString("BiftorEmojiPreview", R.string.BiftorEmojiPreview, "😊"), Theme.chat_msgTextPaint.getFontMetricsInt()));
            refreshRows();
        };
        panel.addView(preview); panel.addView(value);
        android.widget.SeekBar slider = new android.widget.SeekBar(getParentActivity()); slider.setMax(18);
        slider.setProgress(Math.max(0, Math.min(18, NiagramConfig.global().getInt("BIFTOR_EMOJI_SIZE", 20) - 8)));
        slider.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar bar, int progress, boolean user) {
                if (user && ownsSettings()) { NiagramConfig.global().edit().putInt("BIFTOR_EMOJI_SIZE", progress + 8).apply(); render.run(); }
            }
            public void onStartTrackingTouch(android.widget.SeekBar bar) {}
            public void onStopTrackingTouch(android.widget.SeekBar bar) {}
        });
        panel.addView(slider);
        org.telegram.ui.Cells.CheckBoxCell alignment = new org.telegram.ui.Cells.CheckBoxCell(getParentActivity(), 1);
        alignment.setText(LocaleController.getString(R.string.BiftorVerticalAlignmentBottom), "",
                NiagramConfig.global().getBoolean("BIFTOR_EMOJI_VERTICAL_ALIGNMENT_BOTTOM", true), false);
        alignment.setOnClickListener(view -> {
            if (!ownsSettings()) return;
            boolean checked = !alignment.isChecked(); alignment.setChecked(checked, true);
            NiagramConfig.global().edit().putBoolean("BIFTOR_EMOJI_VERTICAL_ALIGNMENT_BOTTOM", checked).apply(); render.run();
        });
        panel.addView(alignment); render.run();
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(R.string.BiftorEmojiSize))
                .setView(panel).setPositiveButton(LocaleController.getString(R.string.OK), null)
                .setNeutralButton(LocaleController.getString(R.string.Reset), (dialog, which) -> {
                    if (!ownsSettings()) return;
                    NiagramConfig.global().edit().putInt("BIFTOR_EMOJI_SIZE", 20).putBoolean("BIFTOR_EMOJI_VERTICAL_ALIGNMENT_BOTTOM", true).apply(); refreshRows();
                }).create());
    }

    @Override
    public View createView(Context context) {
        actionBar.setTitle(LocaleController.getString(R.string.BGramSettings));
        actionBar.setAllowOverlayTitle(true);
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setCastShadows(false);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        FrameLayout root = new FrameLayout(context);
        fragmentView = root;
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        pageOrder=org.telegram.messenger.NiagramXfSettingsVisibility.pages(revealPasscodePage);
        pager = new ViewPager(context) {
            @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                final int action = event.getActionMasked();
                if (action == android.view.MotionEvent.ACTION_DOWN && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                try { return super.dispatchTouchEvent(event); }
                finally {
                    if (getParent() != null) {
                        if (action == android.view.MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
                        else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) getParent().requestDisallowInterceptTouchEvent(false);
                    }
                }
            }
        };
        pager.setAdapter(new PagerAdapter() {
            @Override public int getCount() { return pageOrder.length; }
            @Override public CharSequence getPageTitle(int position) { return LocaleController.getString(titles[pageOrder[position]]); }
            @Override public boolean isViewFromObject(View view, Object object) { return view == object; }
            @Override public Object instantiateItem(ViewGroup container, int position) {
                final int page = pageOrder[position];
                RecyclerListView list = new RecyclerListView(context);
                list.setLayoutManager(new LinearLayoutManager(context));
                list.setVerticalScrollBarEnabled(false);
                list.setItemAnimator(null);
                PageAdapter adapter = new PageAdapter(context, pages[page]);
                list.setAdapter(adapter);
                list.setOnItemClickListener((view, index) -> {
                    if (!ownsSettings() || index < 0 || index >= pages[page].size()) return;
                    Row row = pages[page].get(index);
                    if (!rowEnabled(row)) return;
                    if (row.kind == 1) {
                        SharedPreferences preferences = preferences(row);
                        boolean value = !preferences.getBoolean(row.key, row.defaultBoolean);
                        if (row.key.equals(org.telegram.messenger.NiagramDeletedMessages.preferenceKey(settingsOwner))) {
                            org.telegram.messenger.NiagramDeletedMessages.setEnabled(currentAccount, value);
                            value = org.telegram.messenger.NiagramDeletedMessages.isEnabled(currentAccount);
                        } else {
                            preferences.edit().putBoolean(row.key, value).apply();
                        }
                        if (row.key.equals(org.telegram.messenger.NiagramOwnPhonePrivacy.KEY)) org.telegram.messenger.NiagramOwnPhonePrivacy.refreshVisibleAccounts();
                        if (row.key.equals("BIFTOR_HIDE_TABS_COUNTERS")
                                || row.key.equals("BIFTOR_RIGHTSIDE_TABS_ALWAYS_OPEN")
                                || row.key.equals("BIFTOR_ENABLE_SWIPE_LEFT_REPLY")
                                || row.key.equals("BIFTOR_ENABLE_SWIPE_RIGHT_FORWARD")
                                || row.key.equals("BIFTOR_FULL_WIDTH_PHOTO")
                                || row.key.equals("BIFTOR_SHOW_QUICK_BAR")
                                || row.key.equals("BIFTOR_QUICK_BAR_SHOW_MEMBERS")) refreshRows();
                        ((TextCheckCell) view).setChecked(value);
                        if (row.key.equals("BIFTOR_ENABLE_CUSTOM_FONT") || row.key.equals("BIFTOR_ENABLE_SYSTEM_CUSTOM_FONT")) {
                            org.telegram.messenger.NiagramFonts.invalidate(); refreshRows(); fonts().restartHint();
                        }
                        if (row.key.equals("BIFTOR_DISABLE_DEVICE_PERFORMANCE_DETECT")) fonts().restartHint();
                        xfSettingChanged(row);
                        changed();
                    } else if (row.kind == 2) {
                        CharSequence[] choices = new CharSequence[row.options.length];
                        for (int i = 0; i < choices.length; i++) choices[i] = LocaleController.getString(row.options[i]);
                        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                        builder.setTitle(LocaleController.getString(row.label));
                        builder.setItems(choices, (dialog, which) -> {
                            if (!ownsSettings()) return;
                            preferences(row).edit().putInt(row.key, row.optionValues == null ? which : row.optionValues[which]).apply();
                            xfSettingChanged(row);
                            adapter.notifyItemChanged(index);
                            if (row.key.equals("BIFTOR_TABS_STYLE")) refreshRows();
                            if (row.key.equals("BIFTOR_SET_TABLET_MODE")) fonts().restartHint();
                            changed();
                        });
                        showDialog(builder.create());
                    } else if (row.action != null) row.action.run();
                });
                list.setOnItemLongClickListener((view, index) -> onNiagramSettingLongClick(page, index));
                pageLists[page] = list;
                container.addView(list);
                list.post(() -> revealPendingRow(page));
                return list;
            }
            @Override public void destroyItem(ViewGroup container, int position, Object object) {
                final int page = pageOrder[position];
                if (pageLists[page] == object) pageLists[page] = null;
                container.removeView((View) object);
            }
        });
        tabs = new NiagramClassicSettingsTabs(context);
        tabs.setBackgroundColor(Theme.getColor(Theme.key_actionBarDefault));
        root.addView(pager, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP, 0, 40, 0, 0));
        root.addView(tabs, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 40, Gravity.TOP));
        tabs.bindPager();
        createSearch(context, root);
        if(revealPasscodePage&&pagePosition(7)>=0)pager.setCurrentItem(pagePosition(7),false);
        return fragmentView;
    }

    private String rowId(Row row) {
        return row.key != null ? row.key : "action:" + getContext().getResources().getResourceEntryName(row.label);
    }

    private void createSearch(Context context, FrameLayout root) {
        searchList = new RecyclerListView(context);
        searchList.setLayoutManager(new LinearLayoutManager(context));
        searchList.setItemAnimator(null);
        searchList.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        searchAdapter = new SearchAdapter(context);
        searchList.setAdapter(searchAdapter);
        searchEmpty = new EmptyTextProgressView(context);
        searchEmpty.setText(LocaleController.getString(R.string.SettingsNoRecent));
        searchEmpty.showTextView();
        root.addView(searchList, LayoutHelper.createFrame(-1, -1));
        root.addView(searchEmpty, LayoutHelper.createFrame(-1, -1));
        searchList.setOnItemClickListener((view, position) -> {
            if (!ownsSettings()) return;
            if (position < 0 || position >= searchResults.size()) return;
            Row row = searchResults.get(position);
            recentRows.remove(row); recentRows.add(0, row);
            if (recentRows.size() > 20) recentRows.remove(recentRows.size() - 1);
            JSONArray recent = new JSONArray();
            for (Row item : recentRows) recent.put(rowId(item));
            NiagramConfig.global().edit().putString(RECENTS, recent.toString()).apply();
            pendingSearchRow = row;
            actionBar.closeSearchField();
            for (int page = 0; page < pages.length; page++) {
                if (pages[page].contains(row)) {
                    int displayed=pagePosition(page);if(displayed<0)break;pager.setCurrentItem(displayed, false);
                    final int target = page;
                    pager.post(() -> revealPendingRow(target));
                    break;
                }
            }
        });
        searchList.setOnItemLongClickListener((view, position) -> {
            if (!ownsSettings()) return false;
            if (!searchQuery.isEmpty() || recentRows.isEmpty()) return false;
            showDialog(new AlertDialog.Builder(getParentActivity())
                    .setTitle(LocaleController.getString(R.string.ClearRecentHistory))
                    .setMessage(LocaleController.getString(R.string.ClearSearchAlert))
                    .setPositiveButton(LocaleController.getString(R.string.ClearButton), (dialog, which) -> {
                        if (!ownsSettings()) return;
                        recentRows.clear();
                        NiagramConfig.global().edit().remove(RECENTS).apply();
                        searchSettings("");
                    }).setNegativeButton(LocaleController.getString(R.string.Cancel), null).create());
            return true;
        });
        try {
            JSONArray recent = new JSONArray(NiagramConfig.global().getString(RECENTS, "[]"));
            for (int i = 0; i < recent.length() && recentRows.size() < 20; i++) {
                String id = recent.optString(i);
                for (int p=0;p<pages.length;p++) if(pagePosition(p)>=0) for (Row row : pages[p]) {
                    if (row.kind != 0 && row.kind != 5 && rowId(row).equals(id) && !recentRows.contains(row)) recentRows.add(row);
                }
            }
        } catch (Exception e) { org.telegram.messenger.FileLog.e(e); }
        setSearching(false);
        actionBar.createMenu().addItem(0, R.drawable.ic_ab_search).setIsSearchField(true)
                .setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                    @Override public void onSearchExpand() { setSearching(true); searchSettings(""); }
                    @Override public void onSearchCollapse() { setSearching(false); cancelSearch(); }
                    @Override public void onTextChanged(EditText field) { searchSettings(field.getText().toString()); }
                }).setSearchFieldHint(LocaleController.getString(R.string.Search));
    }

    private void revealPendingRow(int page) {
        if (searchDestroyed || pendingSearchRow == null || pager.getCurrentItem() != pagePosition(page) || pageLists[page] == null) return;
        final int index = pages[page].indexOf(pendingSearchRow);
        if (index < 0) return;
        pendingSearchRow = null;
        RecyclerListView list = pageLists[page];
        ((LinearLayoutManager) list.getLayoutManager()).scrollToPositionWithOffset(index, AndroidUtilities.dp(8));
        list.highlightRow(() -> index);
    }

    private void setSearching(boolean value) {
        searching = value;
        tabs.setVisibility(value ? View.GONE : View.VISIBLE);
        pager.setVisibility(value ? View.GONE : View.VISIBLE);
        searchList.setVisibility(value ? View.VISIBLE : View.GONE);
        searchEmpty.setVisibility(value && searchResults.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void cancelSearch() {
        searchGeneration++;
        if (searchRunnable != null) Utilities.searchQueue.cancelRunnable(searchRunnable);
        searchRunnable = null;
    }

    private void searchSettings(String query) {
        cancelSearch();
        final int generation = searchGeneration;
        searchQuery = query.trim();
        final String normalizedQuery = searchQuery;
        if (searchQuery.isEmpty()) {
            searchResults.clear(); searchTitles.clear();
            searchResults.addAll(recentRows);
            for (Row row : recentRows) searchTitles.add(LocaleController.getString(row.label));
            searchEmpty.setText(LocaleController.getString(R.string.SettingsNoRecent));
            searchAdapter.notifyDataSetChanged(); setSearching(searching);
            return;
        }
        final ArrayList<Row> candidates = new ArrayList<>();
        final ArrayList<String> labels = new ArrayList<>();
        for (int p=0;p<pages.length;p++) if(pagePosition(p)>=0) for (Row row : pages[p]) {
            if (row.kind == 0 || row.kind == 5) continue;
            candidates.add(row); labels.add(LocaleController.getString(row.label));
        }
        final int color = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4);
        searchRunnable = () -> {
            ArrayList<Row> found = new ArrayList<>();
            ArrayList<CharSequence> highlighted = new ArrayList<>();
            for (int i = 0; i < candidates.size(); i++) {
                int[] ranges = NiagramSettingsSearch.matchRanges(labels.get(i), normalizedQuery,
                        text -> LocaleController.getInstance().getTranslitString(text));
                if (ranges == null) continue;
                SpannableStringBuilder title = new SpannableStringBuilder(labels.get(i));
                for (int j = 0; j < ranges.length; j += 2) {
                    title.setSpan(new ForegroundColorSpan(color), ranges[j], ranges[j + 1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                found.add(candidates.get(i)); highlighted.add(title);
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (!ownsSettings() || !searching || generation != searchGeneration) return;
                searchResults.clear(); searchResults.addAll(found);
                searchTitles.clear(); searchTitles.addAll(highlighted);
                searchEmpty.setText(LocaleController.getString(R.string.SettingsNoResults));
                searchAdapter.notifyDataSetChanged(); setSearching(true);
                searchRunnable = null;
            });
        };
        Utilities.searchQueue.postRunnable(searchRunnable, 300);
    }

    @Override public void onResume() {
        super.onResume();
        if(pager!=null&&!java.util.Arrays.equals(pageOrder,org.telegram.messenger.NiagramXfSettingsVisibility.pages(revealPasscodePage))){finishFragment();return;}
        if (ownsSettings()) {
            refreshRows();
            if (searching && searchAdapter != null) searchSettings(searchQuery);
        }
    }
    @Override public void onPause() {
        cancelSearch();
        if (aboutSupport != null) aboutSupport.pause();
        super.onPause();
    }
    @Override public void onFragmentDestroy() {
        if (aboutSupport != null) aboutSupport.close();
        if(settingsBackup!=null)settingsBackup.close();
        if (fontPicker != null) fontPicker.close();
        searchDestroyed = true;
        cancelSearch();
        super.onFragmentDestroy();
    }

    private final class SearchAdapter extends RecyclerListView.SelectionAdapter {
        final Context context;
        SearchAdapter(Context context) { this.context = context; }
        @Override public int getItemCount() { return searchResults.size(); }
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder) { return true; }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            return new RecyclerListView.Holder(new SettingsSearchCell(context));
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            Row row = searchResults.get(position);
            String section = "";
            for (int i = 0; i < pages.length; i++) if (pages[i].contains(row)) { section = LocaleController.getString(titles[i]); break; }
            ((SettingsSearchCell) holder.itemView).setTextAndValue(searchTitles.get(position),
                    new String[]{LocaleController.getString(R.string.BGramSettings), section}, false, position + 1 < searchResults.size());
        }
    }

    private void changed() {
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.mainUserInfoChanged);
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogFiltersUpdated);
        if (getParentActivity() instanceof LaunchActivity) ((LaunchActivity) getParentActivity()).applyNiagramWindowPreferences();
    }

    /** Original BGram settings-only 40dp centered tab presentation. */
    private final class NiagramClassicSettingsTabs extends FrameLayout implements ViewPager.OnPageChangeListener {
        private final android.widget.HorizontalScrollView scroll;
        private final android.widget.LinearLayout content;
        private final android.graphics.Paint indicator = new android.graphics.Paint();
        private int current;
        private int pagerState = ViewPager.SCROLL_STATE_IDLE;
        private float offset;
        NiagramClassicSettingsTabs(Context context) {
            super(context);
            indicator.setColor(Theme.getColor(Theme.key_actionBarDefaultTitle));
            scroll = new android.widget.HorizontalScrollView(context);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.setFillViewport(false);
            content = new android.widget.LinearLayout(context) {
                @Override protected void dispatchDraw(android.graphics.Canvas canvas) {
                    super.dispatchDraw(canvas);
                    View selected = getChildAt(current);
                    if (selected == null) return;
                    float left = selected.getLeft(), right = selected.getRight();
                    View next = getChildAt(current + 1);
                    if (next != null) {
                        left += (next.getLeft() - left) * offset;
                        right += (next.getRight() - right) * offset;
                    }
                    // The original tab adapter stores the indicator as 5 raw pixels.
                    canvas.drawRect(left, getHeight() - 5, right, getHeight(), indicator);
                }
            };
            content.setWillNotDraw(false);
            content.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            for (int index = 0; index < pageOrder.length; index++) {
                final int page = index;
                android.widget.TextView label = new android.widget.TextView(context);
                label.setText(LocaleController.getString(titles[pageOrder[index]]).toUpperCase(java.util.Locale.getDefault()));
                label.setTextSize(16);
                label.setTypeface(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM));
                label.setGravity(Gravity.CENTER);
                label.setMaxLines(2);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                // Preserve raw-pixel padding from the original z.a adapter.
                label.setPadding(22, 10, 22, 10);
                label.setFocusable(true);
                android.graphics.drawable.GradientDrawable pressed = new android.graphics.drawable.GradientDrawable();
                pressed.setColor(Theme.getColor(Theme.key_avatar_actionBarSelectorBlue));
                pressed.setCornerRadius(10f);
                android.graphics.drawable.StateListDrawable background = new android.graphics.drawable.StateListDrawable();
                background.addState(new int[]{android.R.attr.state_pressed}, pressed);
                background.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(Theme.getColor(Theme.key_actionBarDefault)));
                label.setBackground(background);
                label.setOnClickListener(view -> pager.setCurrentItem(page, true));
                content.addView(label, new android.widget.LinearLayout.LayoutParams(-2, -1));
            }
            scroll.addView(content, new android.widget.HorizontalScrollView.LayoutParams(-2, -1));
            addView(scroll, LayoutHelper.createFrame(-2, -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        }
        void bindPager() {
            pager.addOnPageChangeListener(this);
            onPageSelected(pager.getCurrentItem());
        }
        @Override public void onPageScrolled(int position, float progress, int pixels) {
            current = position; offset = progress; content.invalidate();
        }
        @Override public void onPageSelected(int position) {
            final int color = Theme.getColor(Theme.key_actionBarDefaultTitle);
            final int unselected = (color & 0x00ffffff) | (Math.round(android.graphics.Color.alpha(color) * .6f) << 24);
            for (int index = 0; index < content.getChildCount(); index++) {
                android.widget.TextView label = (android.widget.TextView) content.getChildAt(index);
                label.setSelected(index == position);
                label.setTextColor(index == position ? color : unselected);
            }
            if (pagerState == ViewPager.SCROLL_STATE_IDLE) snapToPage(position);
        }
        private void snapToPage(int position) {
            current = position; offset = 0; content.invalidate();
            content.post(() -> {
                if (pagerState != ViewPager.SCROLL_STATE_IDLE || pager.getCurrentItem() != position) return;
                View selected = content.getChildAt(position);
                if (selected != null) scroll.smoothScrollTo(Math.max(0, selected.getLeft() - (scroll.getWidth() - selected.getWidth()) / 2), 0);
            });
        }
        @Override public void onPageScrollStateChanged(int state) {
            pagerState = state;
            if (state == ViewPager.SCROLL_STATE_IDLE) snapToPage(pager.getCurrentItem());
        }
    }

    /** Geometry of BGram's y.d1/y.g1 instruction cells, scoped to these settings. */
    private static final class NiagramClassicInfoCell extends FrameLayout {
        private final android.widget.TextView title, hint;
        private final boolean withTitle;
        private boolean divider;
        NiagramClassicInfoCell(Context context, boolean withTitle) {
            super(context);
            this.withTitle = withTitle;
            final int gravity = (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP;
            title = new android.widget.TextView(context);
            title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            title.setTextSize(16); title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            FrameLayout.LayoutParams titleParams = LayoutHelper.createFrame(-2, -2, gravity, 21, 10, 21, 0);
            // The original sorting cell binds this margin as raw pixels.
            if (withTitle) titleParams.topMargin = 10;
            addView(title, titleParams);
            title.setVisibility(withTitle ? View.VISIBLE : View.GONE);
            hint = new android.widget.TextView(context);
            hint.setTextSize(14); hint.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            hint.setPadding(AndroidUtilities.dp(5), AndroidUtilities.dp(7), AndroidUtilities.dp(5), AndroidUtilities.dp(10));
            hint.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText4));
            hint.setLinkTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteLinkText));
            hint.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
            addView(hint, LayoutHelper.createFrame(-1, -2, gravity, 21, withTitle ? 35 : 0, 21, 10));
        }
        void bind(CharSequence label, CharSequence detail, boolean divider) {
            title.setText(label);
            hint.setText(withTitle ? detail : label);
            android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
            background.setColor(Theme.getColor(Theme.key_windowBackgroundGray));
            background.setCornerRadius(10f);
            hint.setBackground(background);
            this.divider = divider;
            setWillNotDraw(!divider);
        }
        @Override protected void onMeasure(int width, int height) {
            super.onMeasure(View.MeasureSpec.makeMeasureSpec(View.MeasureSpec.getSize(width), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        }
        @Override protected void onDraw(android.graphics.Canvas canvas) {
            if (divider) canvas.drawLine(LocaleController.isRTL ? 0 : AndroidUtilities.dp(20), getMeasuredHeight() - 1,
                    getMeasuredWidth() - (LocaleController.isRTL ? AndroidUtilities.dp(20) : 0), getMeasuredHeight() - 1, Theme.dividerPaint);
        }
    }

    private final class PageAdapter extends RecyclerListView.SelectionAdapter {
        final Context context;
        final ArrayList<Row> rows;
        PageAdapter(Context context, ArrayList<Row> rows) { this.context = context; this.rows = rows; }
        @Override public int getItemCount() { return rows.size(); }
        @Override public int getItemViewType(int position) { Row row = rows.get(position); return row.kind == 3 && row.value != null ? 7 : row.kind; }
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int position = holder.getAdapterPosition();
            if (position < 0 || position >= rows.size()) return false;
            Row row = rows.get(position);
            return row.kind != 0 && row.kind != 5 && rowEnabled(row);
        }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            View view = type == 0 ? new HeaderCell(context) : type == 1 ? new TextCheckCell(context)
                    : type == 9 ? new FrameLayout(context)
                    : type == 5 ? new org.telegram.ui.Cells.ShadowSectionCell(context)
                    : type == 6 || type == 8 ? new NiagramClassicInfoCell(context, type == 8)
                    : type == 2 || type == 4 || type == 7 ? new org.telegram.ui.Cells.TextDetailSettingsCell(context)
                    : new TextSettingsCell(context);
            if (type != 5) view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            return new RecyclerListView.Holder(view);
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            Row row = rows.get(position);
            String title = LocaleController.getString(row.label);
            holder.itemView.setAlpha(rowEnabled(row) ? 1f : .5f);
            boolean divider = position + 1 < rows.size() && rows.get(position + 1).kind != 0 && rows.get(position + 1).kind != 5;
            if (row.kind == 9) xfAvatarCard((FrameLayout) holder.itemView);
            else if (row.kind == 0) ((HeaderCell) holder.itemView).setText(title);
            else if (row.kind == 1) {
                boolean checked = preferences(row).getBoolean(row.key, row.defaultBoolean);
                if (row.subtitle == 0) ((TextCheckCell) holder.itemView).setTextAndCheck(title, checked, divider);
                else ((TextCheckCell) holder.itemView).setTextAndValueAndCheck(title, LocaleController.getString(row.subtitle), checked, true, divider);
            } else if (row.kind == 2) {
                int selected = choiceIndex(row);
                String value = selected >= 0 && selected < row.options.length ? LocaleController.getString(row.options[selected]) : "";
                org.telegram.ui.Cells.TextDetailSettingsCell cell = (org.telegram.ui.Cells.TextDetailSettingsCell) holder.itemView;
                cell.setMultilineDetail(false); cell.setTextAndValue(title, value, divider);
            } else if (row.kind == 5) {
                // The section cell reveals the parent gray background.
            } else if (row.kind == 6 || row.kind == 8) {
                ((NiagramClassicInfoCell) holder.itemView).bind(title, row.subtitle == 0 ? null : LocaleController.getString(row.subtitle), divider);
            } else if (row.kind == 4) {
                org.telegram.ui.Cells.TextDetailSettingsCell cell = (org.telegram.ui.Cells.TextDetailSettingsCell) holder.itemView;
                cell.setMultilineDetail(true); cell.setTextAndValue(title, LocaleController.getString(row.subtitle), divider);
            } else if (row.value != null) {
                org.telegram.ui.Cells.TextDetailSettingsCell cell = (org.telegram.ui.Cells.TextDetailSettingsCell) holder.itemView;
                cell.setMultilineDetail(false); cell.setTextAndValue(title, row.value.get(), divider);
            }
            else ((TextSettingsCell) holder.itemView).setText(title, divider);
        }
    }
}
