package org.telegram.ui;

import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;

import java.util.ArrayList;
import java.util.IdentityHashMap;

/** Opaque, temporary authentication navigation. The ordinary phone/tablet stacks are retained underneath. */
final class NiagramXfAccountGate {
    private final android.app.Activity activity;
    private final FrameLayout parent, cover;
    private final INavigationLayout navigation;
    private final NiagramXfPasscodes.Target target;
    private final NiagramXfPasscodes.PresentationLease lease;
    private final int source, login;
    private final long owner, epoch;
    private final boolean active;
    private final String binding;
    private final Runnable ready, cancelled, stale;
    private final IdentityHashMap<View, int[]> hidden = new IdentityHashMap<>();
    private boolean closed, resumed;
    private final ViewTreeObserver.OnPreDrawListener beforeDraw = () -> { conceal(); return true; };
    private final Runnable watch = new Runnable() { @Override public void run() {
        if (closed) return;
        if (!current()) { stale.run(); return; }
        if (!NiagramXfPasscodes.needsCode(target.account)) { admit(); return; }
        conceal(); AndroidUtilities.runOnUIThread(this, 100);
    }};

    private NiagramXfAccountGate(android.app.Activity activity, FrameLayout parent, NiagramXfPasscodes.Target target,
            NiagramXfPasscodes.PresentationLease lease, Runnable ready, Runnable cancelled, Runnable stale) {
        this.activity = activity; this.parent = parent; this.target = target; this.lease = lease;
        this.ready = ready; this.cancelled = cancelled; this.stale = stale;
        source = UserConfig.selectedAccount; UserConfig user = UserConfig.getInstance(source);
        owner = user.getClientUserId(); login = user.loginTime; active = user.isClientActivated();
        epoch = NiagramRestrictedAccess.epoch(); binding = NiagramRestrictedUnlockStore.primaryBinding();
        cover = new FrameLayout(activity);
        cover.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray) | 0xff000000);
        cover.setClickable(true); cover.setFocusable(true); cover.setFocusableInTouchMode(true);
        cover.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        navigation = INavigationLayout.newLayout(activity, false);
        navigation.setWindow(activity.getWindow()); navigation.setFragmentStack(new ArrayList<>());
        navigation.setDelegate(new INavigationLayout.INavigationLayoutDelegate() {
            private boolean allowed(BaseFragment fragment) {
                return current() && (fragment instanceof NiagramXfAccountUnlockActivity
                        || fragment instanceof NiagramXfPasscodeSettingsActivity) && NiagramRestrictedUi.admit(fragment);
            }
            @Override public boolean needPresentFragment(INavigationLayout layout, INavigationLayout.NavigationParams params) { return allowed(params.fragment); }
            @Override public boolean needAddFragmentToStack(BaseFragment fragment, INavigationLayout layout) { return allowed(fragment); }
            @Override public boolean needCloseLastFragment(INavigationLayout layout) {
                if (layout.getFragmentStack().size() > 1) return true;
                cancel(); return false;
            }
        });
        cover.addView(navigation.getView(), new FrameLayout.LayoutParams(-1, -1));
        parent.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        parent.getViewTreeObserver().addOnPreDrawListener(beforeDraw); conceal();
        navigation.addFragmentToStack(new NiagramXfAccountUnlockActivity(target, this::admit, this::cancel));
        navigation.rebuildFragments(INavigationLayout.REBUILD_FLAG_REBUILD_LAST);
        AndroidUtilities.runOnUIThread(watch, 100);
    }
    static NiagramXfAccountGate open(android.app.Activity activity, FrameLayout parent, int account, Runnable ready, Runnable cancelled, Runnable stale) {
        NiagramXfPasscodes.Target target = NiagramXfPasscodes.Target.capture(account);
        NiagramXfPasscodes.PresentationLease lease = NiagramXfPasscodes.holdPresentation(target);
        if (lease == null || parent == null || activity.isFinishing()) { if (lease != null) lease.close(); return null; }
        try { return new NiagramXfAccountGate(activity, parent, target, lease, ready, cancelled, stale); }
        catch (RuntimeException error) { lease.close(); FileLog.e(error); activity.moveTaskToBack(true); return null; }
    }
    boolean current() {
        if (closed || source != UserConfig.selectedAccount || activity.isFinishing()
                || epoch != NiagramRestrictedAccess.epoch() || !binding.equals(NiagramRestrictedUnlockStore.primaryBinding())
                || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter || !NiagramRestrictedAccess.nativeFullUiRole()) return false;
        UserConfig user = UserConfig.getInstance(source);
        NiagramXfPasscodes.Target now = NiagramXfPasscodes.Target.capture(target.account);
        return user.isClientActivated() == active && user.getClientUserId() == owner && user.loginTime == login
                && now != null && now.owner == target.owner && now.login == target.login;
    }
    private void conceal() {
        if (closed) return;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i); if (child == cover) continue;
            if (!hidden.containsKey(child)) hidden.put(child, new int[]{child.getVisibility(), child.getImportantForAccessibility()});
            child.setVisibility(View.INVISIBLE); child.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        cover.bringToFront(); cover.setVisibility(View.VISIBLE);
    }
    private void admit() {
        NiagramXfPasscodes.Continuation publication;
        synchronized (NiagramRestrictedAccess.class) {
            if (!current() || !NiagramXfPasscodes.accountAuthenticationForeground() || NiagramXfPasscodes.needsCode(target.account)) return;
            publication = NiagramXfPasscodes.captureAccountContinuation(target, true);
            if (publication == null || !closeLocked(true, false)) return;
        }
        if (!publication.publish(ready)) stale.run();
    }
    private void cancel() {
        NiagramXfPasscodes.Continuation publication;
        synchronized (NiagramRestrictedAccess.class) {
            NiagramXfPasscodes.cancelAccountAdmission(target);
            if (!current() || NiagramXfPasscodes.needsCode(source)) { activity.moveTaskToBack(true); return; }
            publication = NiagramXfPasscodes.captureAccountContinuation(target, false);
            if (publication == null || !closeLocked(true, false)) return;
        }
        if (!publication.publish(cancelled)) stale.run();
    }
    void back(boolean invoked) {
        if (!invoked || closed) return;
        if (navigation.getFragmentStack().size() > 1) navigation.onBackPressed(); else cancel();
    }
    void resume() { if (!closed) { resumed = true; lease.setResumed(true); navigation.onResume(); conceal(); AndroidUtilities.cancelRunOnUIThread(watch); AndroidUtilities.runOnUIThread(watch, 100); } }
    void pause() { if (!closed) { resumed = false; lease.setResumed(false); navigation.onPause(); } }
    boolean close(boolean restore) { synchronized (NiagramRestrictedAccess.class) { return closeLocked(restore, true); } }
    private boolean closeLocked(boolean restore, boolean cancelPending) {
        if (closed) return false;
        boolean restoreOwner = restore && current(); closed = true;
        if (cancelPending) NiagramXfPasscodes.cancelAccountAdmission(target);
        AndroidUtilities.cancelRunOnUIThread(watch);
        if (parent.getViewTreeObserver().isAlive()) parent.getViewTreeObserver().removeOnPreDrawListener(beforeDraw);
        if (resumed) navigation.onPause(); navigation.removeAllFragments(); lease.close();
        parent.removeView(cover);
        if (restoreOwner || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter) for (java.util.Map.Entry<View, int[]> entry : hidden.entrySet()) {
            View view = entry.getKey(); if (view.getParent() != parent) continue;
            view.setVisibility(entry.getValue()[0]); view.setImportantForAccessibility(entry.getValue()[1]);
        }
        hidden.clear();
        return restoreOwner;
    }
}
