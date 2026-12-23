package org.telegram.ui.Components;

import android.view.Gravity;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NiagramSupportClient;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;

/** Original About rows: public text sheets, supporting channel/groups and guide. */
public final class NiagramAboutSupport implements AutoCloseable {
    private final BaseFragment host;
    private final BooleanSupplier scope;
    private final int account, login;
    private final long uid;
    private volatile int generation;
    private volatile boolean retired;
    private NiagramSupportClient request;
    private AlertDialog progress;
    private android.app.Dialog content;

    public NiagramAboutSupport(BaseFragment host, BooleanSupplier scope) {
        this.host = host; this.scope = scope; account = host.getCurrentAccount();
        UserConfig user = UserConfig.getInstance(account);
        uid = user.getClientUserId(); login = user.loginTime;
    }
    private boolean owns() {
        UserConfig user = UserConfig.getInstance(account);
        return !retired && uid > 0 && user.isClientActivated() && user.getClientUserId() == uid && user.loginTime == login
                && UserConfig.selectedAccount == account && !NiagramConfig.accountOff(account) && !SharedConfig.appLocked
                && host.getParentActivity() != null && scope.getAsBoolean();
    }
    public void guide() { if (owns()) Browser.openUrl(host.getParentActivity(), NiagramSupportClient.GUIDE); }
    public void rate() {
        if (!owns()) return;
        // Niagram has no Play listing; retain the original support destination and name it truthfully.
        host.showDialog(new AlertDialog.Builder(host.getParentActivity()).setTitle(LocaleController.getString(R.string.BGramRateApp))
                .setMessage(LocaleController.getString(R.string.niagram_support_original_store))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.Open), (dialog, which) -> {
                    if (owns()) Browser.openUrl(host.getParentActivity(), NiagramSupportClient.ORIGINAL_STORE);
                }).create());
    }
    public void changelog() { fetch(NiagramSupportClient.Page.CHANGELOG, text -> textSheet(R.string.BGramChangeLog, text)); }
    public void credits() { fetch(NiagramSupportClient.Page.CREDITS, text -> textSheet(R.string.BiftorAppCredits, text)); }
    public void channel() {
        fetch(NiagramSupportClient.Page.GROUPS, text -> {
            try { if (owns()) host.getMessagesController().openByUserName(NiagramSupportClient.channel(text), host, 2); }
            catch (Exception ignored) { failed(); }
        });
    }
    public void groups() {
        fetch(NiagramSupportClient.Page.GROUPS, text -> {
            try {
                List<NiagramSupportClient.Group> groups = NiagramSupportClient.groups(text);
                if (!owns()) return;
                if (groups.isEmpty()) { failed(); return; }
                CharSequence[] labels = new CharSequence[groups.size()];
                for (int i = 0; i < labels.length; i++) labels[i] = groupLabel(groups.get(i).language);
                BottomSheet sheet = new BottomSheet.Builder(host.getParentActivity(), false)
                        .setTitle(LocaleController.getString(R.string.BGramOfficialGroups)).setItems(labels, (dialog, which) -> {
                            if (!owns() || which < 0 || which >= groups.size()) return;
                            String target = groups.get(which).target;
                            if (target.startsWith("@")) host.getMessagesController().openByUserName(target.substring(1), host, 2);
                            else Browser.openUrl(host.getParentActivity(), "https://t.me/+" + target);
                        }).create();
                content = sheet; host.showDialog(sheet);
            } catch (Exception ignored) { failed(); }
        });
    }
    private String groupLabel(String language) {
        int id = language.equals("EN") ? R.string.BGramOfficialGroupsEN : language.equals("RU") ? R.string.BGramOfficialGroupsRU
                : language.equals("UZ") ? R.string.BGramOfficialGroupsUZ : language.equals("FA") ? R.string.BGramOfficialGroupsFA
                : language.equals("AR") ? R.string.BGramOfficialGroupsAR : language.equals("ES") ? R.string.BGramOfficialGroupsES : R.string.BGramOfficialGroupsIT;
        return LocaleController.getString(id);
    }
    private void fetch(NiagramSupportClient.Page page, Consumer<String> callback) {
        cancelRequest();
        if (!owns()) return;
        final int token = generation;
        final NiagramSupportClient client = new NiagramSupportClient();
        request = client;
        progress = new AlertDialog(host.getParentActivity(), AlertDialog.ALERT_TYPE_SPINNER);
        progress.setCanCancel(true);
        progress.setOnCancelListener(dialog -> { if (token == generation) cancelRequest(); });
        host.showDialog(progress);
        String language = LocaleController.getInstance().getCurrentLocaleInfo().shortName;
        android.os.AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
            String result;
            try { result = client.read(page, language, () -> !retired && token == generation); }
            catch (Exception ignored) { result = null; }
            finally { client.close(); }
            final String answer = result;
            AndroidUtilities.runOnUIThread(() -> {
                if (token != generation) return;
                request = null;
                if (progress != null) { progress.dismiss(); progress = null; }
                if (!owns()) return;
                if (answer == null) failed(); else callback.accept(answer);
            });
        });
    }
    private void failed() {
        if (owns()) host.showDialog(new AlertDialog.Builder(host.getParentActivity()).setTitle(LocaleController.getString(R.string.BiftorSupport))
                .setMessage(LocaleController.getString(R.string.niagram_support_unavailable))
                .setPositiveButton(LocaleController.getString(R.string.OK), null).create());
    }
    private void textSheet(int label, String text) {
        if (!owns()) return;
        TextView view = new TextView(host.getParentActivity());
        view.setTextColor(Theme.getColor(Theme.key_dialogTextBlack)); view.setLinkTextColor(Theme.getColor(Theme.key_dialogTextLink));
        view.setTextSize(16); view.setTextIsSelectable(true); view.setPadding(AndroidUtilities.dp(10), 0, AndroidUtilities.dp(10), AndroidUtilities.dp(10));
        view.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP);
        view.setText(AndroidUtilities.replaceTags(text));
        android.text.util.Linkify.addLinks(view, android.text.util.Linkify.WEB_URLS);
        view.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        ScrollView scroll = new ScrollView(host.getParentActivity()); scroll.addView(view);
        scroll.setLayoutParams(new android.view.ViewGroup.LayoutParams(-1, Math.max(AndroidUtilities.dp(180), AndroidUtilities.displaySize.y * 3 / 4)));
        BottomSheet sheet = new BottomSheet.Builder(host.getParentActivity(), false)
                .setTitle(LocaleController.getString(label)).setCustomView(scroll).create();
        sheet.setCanDismissWithSwipe(false); content = sheet; host.showDialog(sheet);
    }
    private void cancelRequest() {
        ++generation;
        if (request != null) { request.close(); request = null; }
        if (progress != null) { progress.dismiss(); progress = null; }
    }
    public void pause() {
        cancelRequest();
        if (content != null) { content.dismiss(); content = null; }
    }
    @Override public void close() { retired = true; pause(); }
}
