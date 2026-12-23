package org.telegram.ui;

import android.content.Context;
import android.view.View;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.PasscodeView;

/** The native primary-only confirmation view; never accepts a secondary app-unlock grant. */
public final class NiagramRestrictedPrimaryActivity extends BaseFragment {
    private final long owner;
    private final int login;
    private PasscodeView confirmation;
    public NiagramRestrictedPrimaryActivity(int account){
        super();setCurrentAccount(account);UserConfig user=UserConfig.getInstance(account);
        owner=user.getClientUserId();login=user.loginTime;
    }
    private boolean owns(){
        UserConfig user=getUserConfig();
        return !isFinished&&currentAccount==UserConfig.selectedAccount&&owner>0&&user.isClientActivated()
                &&user.getClientUserId()==owner&&user.loginTime==login&&!SharedConfig.appLocked
                &&!SharedConfig.isWaitingForPasscodeEnter&&!NiagramConfig.accountOff(currentAccount)
                &&NiagramRestrictedAccess.mode(currentAccount)==NiagramRestrictedAccess.Mode.FULL;
    }
    @Override public boolean onFragmentCreate(){return owns()&&NiagramRestrictedCoverage.ready()
            &&NiagramRestrictedUnlockStore.supported()&&!SharedConfig.passcodeHash.isEmpty()&&super.onFragmentCreate();}
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(LocaleController.getString(R.string.NiagramRestrictedTitle));
        actionBar.setActionBarMenuOnItemClick(new org.telegram.ui.ActionBar.ActionBar.ActionBarMenuOnItemClick(){
            @Override public void onItemClick(int id){if(id==-1)finishFragment();}
        });
        confirmation=new PasscodeView(context,LocaleController.getString(R.string.NiagramRestrictedConfirmPrimary),
                LocaleController.getString(R.string.NiagramRestrictedPrimaryInfo)){
            @Override protected boolean isAppLock(){return false;}
        };
        confirmation.setDelegate(view->{
            NiagramAppUnlockVerifier.Grant grant=view.getNiagramVerifiedGrant();
            if(owns()&&NiagramRestrictedAccess.validConfirmation(grant))
                presentFragment(new NiagramRestrictedSetupActivity(currentAccount,grant),true);
        });
        fragmentView=confirmation;confirmation.onShow(false,false);return fragmentView;
    }
    @Override public void onResume(){super.onResume();if(confirmation!=null)confirmation.onResume();}
    @Override public void onPause(){super.onPause();if(confirmation!=null)confirmation.onPause();}
    @Override public void onFragmentDestroy(){if(confirmation!=null)confirmation.dismiss();super.onFragmentDestroy();}
}
