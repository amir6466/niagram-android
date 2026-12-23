package org.telegram.ui;

import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NiagramDialogFlags;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextSettingsCell;

import java.util.List;

public final class NiagramContactToolsActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
    private enum Page {
        TOOLS(R.string.NiagramContactTools),
        PHONE(R.string.NiagramContactPhoneLookup),
        ID(R.string.NiagramContactIdLookup),
        CHANGES(R.string.NiagramContactChanges);

        final int title;

        Page(int title) {
            this.title = title;
        }
    }

    private final Page page;
    private long owner;
    private int loginTime;
    private int generation;
    private int requestId;
    private long resultPeerId;
    private EditText input;
    private TextView search;
    private TextView status;
    private TextView openProfile;
    private NiagramContactChanges changes;
    private TextView changesToggle;
    private LinearLayout changesContent;
    private final Runnable refreshChanges = this::showChanges;

    public NiagramContactToolsActivity(int account) {
        this(account, Page.TOOLS);
    }

    private NiagramContactToolsActivity(int account, Page page) {
        setCurrentAccount(account);
        this.page = page;
    }

    @Override
    public boolean onFragmentCreate() {
        UserConfig config = getUserConfig();
        owner = config.getClientUserId();
        loginTime = config.loginTime;
        if (!ownsAccount() || !super.onFragmentCreate()) {
            return false;
        }
        if (page == Page.CHANGES) {
            changes = new NiagramContactChanges(currentAccount, owner, loginTime);
            getNotificationCenter().addObserver(this, NotificationCenter.contactsDidLoad);
            getNotificationCenter().addObserver(this, NotificationCenter.updateInterfaces);
        }
        return true;
    }

    private boolean ownsAccount() {
        UserConfig config = getUserConfig();
        return !isFinished && owner > 0 && config.isClientActivated()
                && config.getClientUserId() == owner && config.loginTime == loginTime
                && UserConfig.selectedAccount == currentAccount && !SharedConfig.appLocked
                && !NiagramConfig.accountOff(currentAccount);
    }

    private boolean canUse() {
        return ownsAccount() && !isPaused() && getParentActivity() != null;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(LocaleController.getString(page.title));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setFocusableInTouchMode(true);
        scroll.addView(content);
        if (page == Page.TOOLS) {
            addPage(content, Page.PHONE, true);
            addPage(content, Page.ID, true);
            addPage(content, Page.CHANGES, false);
        } else if (page == Page.CHANGES) {
            addChanges(content);
        } else {
            addSearch(content);
        }
        fragmentView = scroll;
        return fragmentView;
    }

    private void addPage(LinearLayout content, Page target, boolean divider) {
        TextSettingsCell row = new TextSettingsCell(content.getContext(), getResourceProvider());
        row.setText(LocaleController.getString(target.title), divider);
        row.setBackground(Theme.getSelectorDrawable(false, getResourceProvider()));
        row.setOnClickListener(view -> {
            if (canUse()) {
                presentFragment(new NiagramContactToolsActivity(currentAccount, target));
            }
        });
        content.addView(row, -1, AndroidUtilities.dp(50));
    }

    private void addSearch(LinearLayout content) {
        Context context = content.getContext();
        boolean phone = page == Page.PHONE;
        int padding = AndroidUtilities.dp(16);
        content.setPadding(padding, padding, padding, padding);
        TextView hint = text(context, 14, Theme.key_windowBackgroundWhiteGrayText);
        hint.setText(LocaleController.getString(phone ? R.string.NiagramContactPhoneHelp : R.string.NiagramContactIdHelp));
        content.addView(hint, -1, -2);

        input = new EditText(context);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});
        input.setInputType(phone ? InputType.TYPE_CLASS_PHONE
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        input.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        input.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        input.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteHintText));
        input.setHint(LocaleController.getString(phone ? R.string.PhoneNumber : R.string.NiagramContactIdHint));
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setSaveEnabled(false);
        input.setOnEditorActionListener((view, id, event) -> {
            if (id == EditorInfo.IME_ACTION_SEARCH) {
                find();
                return true;
            }
            return false;
        });
        content.addView(input, -1, AndroidUtilities.dp(52));
        search = button(content, R.string.Search, this::find);
        status = text(context, 16, Theme.key_windowBackgroundWhiteBlackText);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setPadding(0, padding, 0, 0);
        content.addView(status, -1, -2);
        openProfile = button(content, R.string.OpenProfile, this::openResult);
        openProfile.setVisibility(View.GONE);
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                resetSearch();
            }

            @Override
            public void afterTextChanged(Editable text) {}
        });
        content.requestFocus();
    }

    private void addChanges(LinearLayout content) {
        Context context = content.getContext();
        int padding = AndroidUtilities.dp(16);
        content.setPadding(padding, padding, padding, padding);
        TextView explanation = text(context, 14, Theme.key_windowBackgroundWhiteGrayText);
        explanation.setText(LocaleController.getString(R.string.NiagramContactChangesHelp));
        content.addView(explanation, -1, -2);
        changesToggle = button(content, R.string.NiagramContactChangesStart, () -> {
            if (canUse()) {
                changes.setEnabled(!changes.isEnabled());
                showChanges();
            }
        });
        changesContent = new LinearLayout(context);
        changesContent.setOrientation(LinearLayout.VERTICAL);
        content.addView(changesContent, -1, -2);
    }

    private void showChanges() {
        if (!canUse() || changesContent == null) {
            return;
        }
        boolean enabled = changes.isEnabled();
        changesToggle.setText(LocaleController.getString(enabled
                ? R.string.NiagramContactChangesStop : R.string.NiagramContactChangesStart));
        changesContent.removeAllViews();
        if (!enabled) {
            return;
        }
        if (!ContactsController.getInstance(currentAccount).contactsLoaded) {
            addChangeText(LocaleController.getString(R.string.Loading));
            return;
        }
        List<NiagramContactChanges.Event> events = changes.refresh();
        if (events.isEmpty()) {
            addChangeText(LocaleController.getString(R.string.NiagramContactChangesEmpty));
            return;
        }
        for (NiagramContactChanges.Event event : events) {
            String summary = LocaleController.formatString(R.string.NiagramContactChangesEntry,
                    identityLabel(event.before), identityLabel(event.after));
            addChangeText(summary + "\n" + LocaleController.formatDateTime(event.time, true));
        }
    }

    private void addChangeText(String value) {
        TextView row = text(changesContent.getContext(), 15, Theme.key_windowBackgroundWhiteBlackText);
        int inset = AndroidUtilities.dp(8);
        row.setPadding(0, inset, 0, inset);
        row.setText(value);
        changesContent.addView(row, -1, -2);
    }

    private static String identityLabel(JSONArray identity) {
        String name = ContactsController.formatName(identity.optString(0), identity.optString(1));
        String username = identity.optString(2);
        if (!TextUtils.isEmpty(username)) {
            String handle = "\u2066@" + username + "\u2069";
            return TextUtils.isEmpty(name) ? handle : name + " " + handle;
        }
        return TextUtils.isEmpty(name) ? LocaleController.getString(R.string.HiddenName) : name;
    }

    @Override
    public void didReceivedNotification(int event, int account, Object... args) {
        if (page != Page.CHANGES || account != currentAccount || !canUse() || !changes.isEnabled()) {
            return;
        }
        if (event == NotificationCenter.contactsDidLoad || event == NotificationCenter.updateInterfaces
                && args.length > 0 && args[0] instanceof Integer
                && ((int) args[0] & MessagesController.UPDATE_MASK_NAME) != 0) {
            AndroidUtilities.cancelRunOnUIThread(refreshChanges);
            AndroidUtilities.runOnUIThread(refreshChanges, 250);
        }
    }

    private TextView text(Context context, int size, int colorKey) {
        TextView view = new TextView(context);
        view.setTextSize(size);
        view.setTextColor(getThemedColor(colorKey));
        view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return view;
    }

    private TextView button(LinearLayout content, int label, Runnable click) {
        TextView button = text(content.getContext(), 16, Theme.key_windowBackgroundWhiteBlueText);
        button.setGravity(Gravity.CENTER);
        button.setText(LocaleController.getString(label));
        button.setBackground(Theme.getSelectorDrawable(false, getResourceProvider()));
        button.setOnClickListener(view -> click.run());
        content.addView(button, -1, AndroidUtilities.dp(48));
        return button;
    }

    private void resetSearch() {
        generation++;
        if (requestId != 0) {
            getConnectionsManager().cancelRequest(requestId, true);
            requestId = 0;
        }
        resultPeerId = 0;
        if (status != null) {
            status.setText(null);
            openProfile.setVisibility(View.GONE);
            search.setEnabled(true);
        }
    }

    private void find() {
        if (!canUse() || !search.isEnabled()) {
            return;
        }
        resetSearch();
        String value = input.getText().toString();
        int token = generation;
        if (page == Page.PHONE) {
            String digits = NiagramContactLookupInput.phoneDigits(value);
            if (digits == null) {
                showStatus(R.string.NiagramContactInvalidPhone);
                return;
            }
            TLRPC.TL_contacts_resolvePhone request = new TLRPC.TL_contacts_resolvePhone();
            request.phone = digits;
            lookup(request, token);
        } else if (NiagramContactLookupInput.isNumericId(value)) {
            long id = NiagramContactLookupInput.numericId(value);
            if (id <= 0) {
                showStatus(R.string.NiagramContactInvalidId);
                return;
            }
            startSearch();
            findLocalUser(id, token);
        } else {
            String username = NiagramContactLookupInput.username(value);
            if (username == null) {
                showStatus(R.string.NiagramContactInvalidId);
                return;
            }
            TLRPC.TL_contacts_resolveUsername request = new TLRPC.TL_contacts_resolveUsername();
            request.username = username;
            lookup(request, token);
        }
    }

    private void startSearch() {
        AndroidUtilities.hideKeyboard(input);
        search.setEnabled(false);
        showStatus(R.string.Loading);
    }

    private boolean accepts(int token) {
        return token == generation && canUse();
    }

    private void lookup(TLObject request, int token) {
        startSearch();
        requestId = getConnectionsManager().sendRequest(request, (response, error) ->
                AndroidUtilities.runOnUIThread(() -> finishLookup(token, response, error)),
                ConnectionsManager.RequestFlagFailOnServerErrors);
        getConnectionsManager().bindRequestToGuid(requestId, getClassGuid());
    }

    private void finishLookup(int token, TLObject response, TLRPC.TL_error error) {
        if (!accepts(token)) {
            return;
        }
        requestId = 0;
        search.setEnabled(true);
        if (error != null) {
            String errorText = error.text == null ? "" : error.text;
            if (errorText.startsWith("FLOOD_WAIT")) {
                showStatus(R.string.FloodWait);
            } else if (errorText.equals("PHONE_NOT_OCCUPIED") || errorText.equals("PHONE_NUMBER_INVALID")
                    || errorText.equals("USERNAME_NOT_OCCUPIED") || errorText.equals("USERNAME_INVALID")
                    || errorText.equals("USER_PRIVACY_RESTRICTED")) {
                showStatus(R.string.NiagramContactNoVisibleResult);
            } else {
                showStatus(R.string.NiagramContactLookupFailed);
            }
            return;
        }
        if (response instanceof TLRPC.TL_contacts_resolvedPeer) {
            TLRPC.TL_contacts_resolvedPeer resolved = (TLRPC.TL_contacts_resolvedPeer) response;
            long peerId = DialogObject.getPeerDialogId(resolved.peer);
            if (peerId > 0 && !NiagramDialogFlags.isHidden(currentAccount, peerId)) {
                for (TLRPC.User user : resolved.users) {
                    if (user.id == peerId && isAvailableUser(user)) {
                        showUser(user, false);
                        return;
                    }
                }
            } else if (peerId < 0 && page == Page.ID && !NiagramDialogFlags.isHidden(currentAccount, peerId)) {
                for (TLRPC.Chat chat : resolved.chats) {
                    if (chat.id == -peerId && !chat.min && !ChatObject.isKickedFromChat(chat)
                            && !TextUtils.isEmpty(ChatObject.getPublicUsername(chat))) {
                        getMessagesController().putChat(chat, false);
                        showResult(peerId, chat.title);
                        return;
                    }
                }
            }
        }
        showStatus(R.string.NiagramContactNoVisibleResult);
    }

    private void findLocalUser(long id, int token) {
        if (NiagramDialogFlags.isHidden(currentAccount, id)) {
            finishLocalLookup(token, null);
            return;
        }
        TLRPC.User cached = getMessagesController().getUser(id);
        if (cached != null) {
            finishLocalLookup(token, cached);
            return;
        }
        getMessagesStorage().getStorageQueue().postRunnable(() -> {
            TLRPC.User stored = getMessagesStorage().getUser(id);
            AndroidUtilities.runOnUIThread(() -> finishLocalLookup(token, stored));
        });
    }

    private void finishLocalLookup(int token, TLRPC.User user) {
        if (!accepts(token)) {
            return;
        }
        search.setEnabled(true);
        if (isAvailableUser(user) && !NiagramDialogFlags.isHidden(currentAccount, user.id)) {
            showUser(user, true);
        } else {
            showStatus(R.string.NiagramContactNoKnownId);
        }
    }

    private static boolean isAvailableUser(TLRPC.User user) {
        return user != null && !user.min && !UserObject.isDeleted(user);
    }

    private void showUser(TLRPC.User user, boolean fromCache) {
        getMessagesController().putUser(user, fromCache);
        String name = ContactsController.formatName(user.first_name, user.last_name);
        if (TextUtils.isEmpty(name)) {
            String username = UserObject.getPublicUsername(user);
            name = TextUtils.isEmpty(username) ? LocaleController.getString(R.string.HiddenName) : "@" + username;
        }
        showResult(user.id, name);
    }

    private void showResult(long peerId, String title) {
        resultPeerId = peerId;
        status.setText(title);
        openProfile.setVisibility(View.VISIBLE);
    }

    private void showStatus(int message) {
        status.setText(LocaleController.getString(message));
    }

    private void openResult() {
        long peerId = resultPeerId;
        if (!canUse() || peerId == 0 || NiagramDialogFlags.isHidden(currentAccount, peerId)) {
            return;
        }
        Bundle args = new Bundle();
        args.putLong(peerId > 0 ? "user_id" : "chat_id", Math.abs(peerId));
        ProfileActivity profile = new ProfileActivity(args);
        profile.setCurrentAccount(currentAccount);
        presentFragment(profile);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (page == Page.CHANGES) {
            showChanges();
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        AndroidUtilities.cancelRunOnUIThread(refreshChanges);
        resetSearch();
        if (input != null) {
            input.setText(null);
        }
        if (changesContent != null) {
            changesContent.removeAllViews();
        }
    }

    @Override
    public void onFragmentDestroy() {
        if (page == Page.CHANGES) {
            getNotificationCenter().removeObserver(this, NotificationCenter.contactsDidLoad);
            getNotificationCenter().removeObserver(this, NotificationCenter.updateInterfaces);
            AndroidUtilities.cancelRunOnUIThread(refreshChanges);
        }
        resetSearch();
        super.onFragmentDestroy();
    }
}
