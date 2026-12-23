package org.telegram.ui;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NiagramPrivacy;
import org.telegram.messenger.NiagramRestrictedAccess;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;

/** Ghost Mode uses the same settings cells and theme as the rest of Niagram. */
public final class NiagramGhostSettingsActivity extends BaseFragment {
    private static final int[] CONTROLS = {NiagramPrivacy.READ, NiagramPrivacy.STORIES,
            NiagramPrivacy.ONLINE, NiagramPrivacy.TYPING, NiagramPrivacy.AUTO_OFFLINE};
    private static final int[] LABELS = {R.string.NiagramGhostRead, R.string.NiagramGhostStoryRead,
            R.string.NiagramGhostOnline, R.string.NiagramGhostTyping, R.string.NiagramGhostOffline};
    private static final int[] SILENT_LABELS = {R.string.NiagramGhostSilentNever,
            R.string.NiagramGhostSilentWhenActive, R.string.NiagramGhostSilentAlways};

    private long owner;
    private int loginTime;
    private TextCheckCell master, interact, schedule, storyAlert, shared;
    private TextSettingsCell expand, silent, exceptions;
    private TextInfoPrivacyCell scopeInfo;
    private final TextCheckCell[] optionRows = new TextCheckCell[CONTROLS.length];
    private LinearLayout optionGroup;

    @Override
    public boolean onFragmentCreate() {
        owner = getUserConfig().getClientUserId();
        loginTime = getUserConfig().loginTime;
        return owner > 0 && super.onFragmentCreate();
    }

    private boolean isCurrent() {
        return !isFinished && !isPaused() && getParentActivity() != null && NiagramRestrictedAccess.fullUi()
                && !NiagramConfig.accountOff(currentAccount)
                && UserConfig.selectedAccount == currentAccount && getUserConfig().isClientActivated()
                && getUserConfig().getClientUserId() == owner && getUserConfig().loginTime == loginTime;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(LocaleController.getString(R.string.BiftorGhostMod));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        scroll.addView(list);
        fragmentView = scroll;

        master = check(list, () -> NiagramPrivacy.toggleAll(currentAccount));
        expand = setting(list, () -> {
            optionGroup.setVisibility(optionGroup.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        });
        optionGroup = new LinearLayout(context);
        optionGroup.setOrientation(LinearLayout.VERTICAL);
        list.addView(optionGroup);
        for (int i = 0; i < CONTROLS.length; i++) {
            int control = CONTROLS[i];
            optionRows[i] = check(optionGroup, () -> NiagramPrivacy.toggleControl(currentAccount, control));
            optionRows[i].setOnLongClickListener(view -> {
                if (!isCurrent()) return false;
                NiagramPrivacy.toggleLock(currentAccount, control);
                refresh();
                return true;
            });
        }
        shared = check(list, this::chooseGlobalScope);
        exceptions = setting(list, () -> {if(!isCurrent())return;NiagramGhostExceptionsActivity page=new NiagramGhostExceptionsActivity();page.setCurrentAccount(currentAccount);presentFragment(page);});
        scopeInfo=new TextInfoPrivacyCell(context);list.addView(scopeInfo);
        interact = check(list, () -> NiagramPrivacy.setReadOnInteract(currentAccount, !NiagramPrivacy.readOnInteract(currentAccount)));
        schedule = check(list, () -> NiagramPrivacy.setSchedule(currentAccount, !NiagramPrivacy.schedule(currentAccount)));
        silent = setting(list, this::chooseSilent);
        storyAlert = check(list, () -> NiagramPrivacy.setStoryAlert(currentAccount, !NiagramPrivacy.storyAlert(currentAccount)));
        TextSettingsCell reset = setting(list, this::confirmReset);
        reset.setText(LocaleController.getString(R.string.NiagramGhostReset), false);
        refresh();
        return fragmentView;
    }

    private TextCheckCell check(LinearLayout parent, Runnable action) {
        TextCheckCell cell = new TextCheckCell(parent.getContext());
        parent.addView(cell);
        cell.setOnClickListener(view -> apply(action));
        return cell;
    }

    private TextSettingsCell setting(LinearLayout parent, Runnable action) {
        TextSettingsCell cell = new TextSettingsCell(parent.getContext());
        parent.addView(cell);
        cell.setOnClickListener(view -> apply(action));
        return cell;
    }

    private void apply(Runnable action) {
        if (!isCurrent()) return;
        action.run();
        refresh();
    }

    private void refresh() {
        int flags = NiagramPrivacy.active(currentAccount);
        int fixed = NiagramPrivacy.locked(currentAccount);
        master.setTextAndCheck(LocaleController.getString(R.string.BiftorGhostMod), flags != 0, true);
        shared.setTextAndCheck(tr("تنظیمات پایهٔ مشترک همهٔ حساب‌ها","Share base settings across accounts"),NiagramPrivacy.globalOverride(),true);
        int exceptionCount=NiagramPrivacy.exceptionCount(currentAccount);
        exceptions.setTextAndValue(tr("استثناهای خواندن و تایپِ این حساب","This account's read and typing exceptions"),NiagramPrivacy.exceptionsValid(currentAccount)?Integer.toString(exceptionCount):tr("دادهٔ نامعتبر","Invalid data"),true);
        scopeInfo.setText((NiagramPrivacy.globalOverride()?tr("پنج تنظیم پایه مشترک‌اند؛ استثناهای گفتگوها مخصوص همین حساب‌اند.","The five base settings are shared; dialog exceptions belong to this account."):tr("تنظیمات پایه و استثناها مخصوص همین حساب‌اند.","Base settings and exceptions belong to this account."))+(exceptionCount>0?"\n"+tr("استثناها با خاموش‌بودن کلید اصلی هم ممکن است فعال بمانند.","Exceptions may remain active when the master is off."):""));
        expand.setTextAndValue(LocaleController.getString(R.string.NiagramGhostControls),
                String.format(java.util.Locale.ROOT, "%d/5", Integer.bitCount(flags))+(exceptionCount>0?" · "+tr("استثنا ","exceptions ")+exceptionCount:""), true);
        for (int i = 0; i < CONTROLS.length; i++) {
            String label = LocaleController.getString(LABELS[i]);
            if ((fixed & CONTROLS[i]) != 0) label += " · " + LocaleController.getString(R.string.NiagramGhostLocked);
            optionRows[i].setTextAndCheck(label, (flags & CONTROLS[i]) != 0, true);
            optionRows[i].setAlpha(1f);
        }
        interact.setTextAndValueAndCheck(LocaleController.getString(R.string.NiagramGhostInteract),
                LocaleController.getString(R.string.NiagramGhostInteractInfo), NiagramPrivacy.readOnInteract(currentAccount), true, true);
        schedule.setTextAndValueAndCheck(LocaleController.getString(R.string.NiagramGhostSchedule),
                LocaleController.getString(R.string.NiagramGhostScheduleInfo), NiagramPrivacy.schedule(currentAccount), true, true);
        int policy = Math.max(0, Math.min(NiagramPrivacy.silent(currentAccount), SILENT_LABELS.length - 1));
        silent.setTextAndValue(LocaleController.getString(R.string.NiagramGhostSilent), LocaleController.getString(SILENT_LABELS[NiagramPrivacy.silentChoiceIndex(policy)]), true);
        storyAlert.setTextAndCheck(LocaleController.getString(R.string.NiagramGhostStoryAlert), NiagramPrivacy.storyAlert(currentAccount), true);
    }

    private static String tr(String fa,String en){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en;}
    @Override public void onResume(){super.onResume();if(master!=null&&isCurrent())refresh();}
    private void chooseGlobalScope(){
        if(!isCurrent())return;final boolean enable=!NiagramPrivacy.globalOverride();
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("محدودهٔ تنظیمات حالت روح","Ghost settings scope"))
            .setMessage(enable?tr("همهٔ حساب‌های فعال و حساب‌هایی که بعداً اضافه می‌کنی از تنظیمات مشترک استفاده می‌کنند. انتخاب‌های قبلی هر حساب محفوظ می‌مانند و با خاموش‌کردن این گزینه برمی‌گردند. استثناهای گفتگوها همچنان مخصوص هر حساب‌اند.","All active accounts and accounts added later will use the shared settings. Each account's previous choices are preserved and return when this option is off. Dialog exceptions remain per account."):tr("هر حساب به تنظیمات پایهٔ قبلی خودش برمی‌گردد؛ تنظیمات مشترک برای استفادهٔ بعدی محفوظ می‌مانند.","Each account returns to its previous base settings; the shared profile is kept for later use."))
            .setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.OK),(d,w)->{if(isCurrent()){NiagramPrivacy.setGlobalOverride(currentAccount,enable);refresh();}}).create());
    }
    private void chooseSilent() {
        Activity activity = getParentActivity();
        if (activity == null) return;
        CharSequence[] labels = new CharSequence[SILENT_LABELS.length];
        for (int i = 0; i < labels.length; i++) labels[i] = LocaleController.getString(SILENT_LABELS[i]);
        showDialog(new AlertDialog.Builder(activity).setTitle(LocaleController.getString(R.string.NiagramGhostSilent))
                .setItems(labels, (dialog, index) -> apply(() -> NiagramPrivacy.setSilent(currentAccount, NiagramPrivacy.silentFromDonor(index)))).create());
    }

    private void confirmReset() {
        Activity activity = getParentActivity();
        if (activity == null) return;
        showDialog(new AlertDialog.Builder(activity).setTitle(LocaleController.getString(R.string.NiagramGhostReset))
                .setMessage(LocaleController.getString(R.string.NiagramGhostResetInfo)+"\n"+(NiagramPrivacy.globalOverride()?tr("تنظیمات پایهٔ مشترک همهٔ حساب‌ها و استثناهای همین حساب بازنشانی می‌شوند؛ استثناهای حساب‌های دیگر حفظ می‌شوند.","Shared base settings for all accounts and this account's exceptions will reset; other accounts' exceptions remain."):tr("تنظیمات پایه و استثناهای همین حساب بازنشانی می‌شوند.","Only this account's base settings and exceptions will reset.")))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.OK), (dialog, which) -> apply(() -> NiagramPrivacy.reset(currentAccount)))
                .create());
    }
}
