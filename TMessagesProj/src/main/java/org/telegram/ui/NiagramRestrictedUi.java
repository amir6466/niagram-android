package org.telegram.ui;

import org.telegram.messenger.NiagramRestrictedAccess;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;

/** One fragment admission boundary; FULL has the original native behavior. */
public final class NiagramRestrictedUi {
    private static final java.util.WeakHashMap<android.app.Dialog,Boolean> modals=new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<android.app.Dialog, java.lang.ref.WeakReference<NiagramXfPasscodeSettingsActivity>> accountModals = new java.util.WeakHashMap<>();
    private static boolean accountAuthentication(BaseFragment fragment) {
        return fragment instanceof NiagramXfAccountUnlockActivity && ((NiagramXfAccountUnlockActivity) fragment).ownsAccountAuthentication()
                || fragment instanceof NiagramXfPasscodeSettingsActivity && ((NiagramXfPasscodeSettingsActivity) fragment).ownsAccountAuthentication();
    }
    public static boolean authorizeAccountModal(NiagramXfPasscodeSettingsActivity source, android.app.Dialog dialog) {
        if (source == null || dialog == null || !source.ownsAccountAuthenticationModal()) return false;
        synchronized(accountModals){accountModals.put(dialog,new java.lang.ref.WeakReference<>(source));} return true;
    }
    public static boolean authorizedAccountModal(BaseFragment source, android.app.Dialog dialog) {
        if (!(source instanceof NiagramXfPasscodeSettingsActivity) || dialog == null) return false;
        java.lang.ref.WeakReference<NiagramXfPasscodeSettingsActivity> reference;
        synchronized(accountModals){reference=accountModals.get(dialog);}
        return reference != null && reference.get() == source && ((NiagramXfPasscodeSettingsActivity) source).ownsAccountAuthenticationModal();
    }
    private NiagramRestrictedUi() {}
    public static boolean admit(BaseFragment fragment) {
        if (fragment == null) return false;
        if (NiagramRestrictedAccess.fullUi() && !org.telegram.messenger.NiagramXfPasscodes.needsCode(fragment.getCurrentAccount())) return true;
        if (accountAuthentication(fragment)) return true;
        return fragment.getCurrentAccount() == UserConfig.selectedAccount
                && NiagramRestrictedAccess.restricted(fragment.getCurrentAccount())
                && fragment instanceof NiagramRestrictedSurface
                && ((NiagramRestrictedSurface) fragment).ownsRestrictedSession();
    }
    public static void beforeUnlock() {
        if (NiagramRestrictedAccess.preparedRestricted() && LaunchActivity.instance != null) {
            retireModals();
            LaunchActivity.instance.niagramRetireRestrictedStack();
        }
    }
    /** Direct native builders also reach this boundary; restricted lock UI uses PasscodeViewDialog separately. */
    public static boolean admitModal(android.app.Dialog dialog){
        if(!NiagramRestrictedAccess.fullUi()) {
            java.lang.ref.WeakReference<NiagramXfPasscodeSettingsActivity> reference;
            synchronized(accountModals){reference=accountModals.remove(dialog);}
            NiagramXfPasscodeSettingsActivity source=reference==null?null:reference.get();
            if(source==null||!source.ownsAccountAuthenticationModal())return false;
        }
        synchronized(modals){modals.put(dialog,Boolean.TRUE);}return true;
    }
    public static void retireModals(){
        java.util.ArrayList<android.app.Dialog> old;
        synchronized(modals){old=new java.util.ArrayList<>(modals.keySet());modals.clear();}
        synchronized(accountModals){accountModals.clear();}
        for(android.app.Dialog dialog:old)if(dialog!=null)try{dialog.dismiss();}catch(RuntimeException ignored){}
    }
    /** Retire already-rendered text when an owner/login/epoch or policy changes without navigation. */
    public static final class Watch {
        private final BaseFragment fragment;
        private final Runnable clear;
        private boolean stopped;
        private final Runnable check = new Runnable(){public void run(){
            if(stopped)return;
            if(!admit(fragment)){stop();clear.run();return;}
            org.telegram.messenger.AndroidUtilities.runOnUIThread(this,100);
        }};
        public Watch(BaseFragment fragment,Runnable clear){this.fragment=fragment;this.clear=clear;check.run();}
        public void stop(){stopped=true;org.telegram.messenger.AndroidUtilities.cancelRunOnUIThread(check);}
    }
}
