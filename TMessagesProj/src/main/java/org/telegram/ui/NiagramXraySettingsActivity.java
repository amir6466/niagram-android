package org.telegram.ui;

import android.content.Context;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NiagramProxyVpn;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.niagram.NiagramXrayController;
import org.telegram.messenger.niagram.NiagramXrayProfile;
import org.telegram.messenger.niagram.NiagramXrayProtocol;
import org.telegram.messenger.niagram.NiagramXrayStore;
import org.telegram.messenger.niagram.NiagramTorController;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

/** Native settings for an explicitly imported, account-bound Xray connection. */
public final class NiagramXraySettingsActivity extends BaseFragment {
    private final Runnable update=this::updateRows;
    private long owner;
    private int login;
    private org.telegram.messenger.NiagramRestrictedAccess.Token origin;
    private LinearLayout content;
    private TextCheckCell enabled,stopOnClose,runAsService;
    private TextSettingsCell profile,status,testRoute;
    private CharSequence profileName;
    public NiagramXraySettingsActivity(int account){setCurrentAccount(account);}
    @Override public boolean onFragmentCreate(){
        owner=getUserConfig().getClientUserId();login=getUserConfig().loginTime;
        origin=org.telegram.messenger.NiagramRestrictedAccess.capture(currentAccount);
        return ownsScreen()&&super.onFragmentCreate();
    }
    private boolean ownsScreen(){
        return org.telegram.messenger.NiagramRestrictedAccess.current(origin)&&NiagramXrayController.canEdit(currentAccount)&&currentAccount==UserConfig.selectedAccount&&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter&&!NiagramConfig.accountOff(currentAccount)
                &&getUserConfig().isClientActivated()&&getUserConfig().getClientUserId()==owner&&getUserConfig().loginTime==login;
    }
    private void withOrigin(Runnable action){
        synchronized(org.telegram.messenger.NiagramRestrictedAccess.class){
            if(!isPaused&&!isFinished&&ownsScreen())action.run();
        }
    }
    @Override public View createView(Context context){
        NiagramXrayController.initialize();actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(LocaleController.getString(R.string.NiagramXray));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){if(id==-1)finishFragment();}});
        FrameLayout root=new FrameLayout(context);fragmentView=root;root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        ScrollView scroll=new ScrollView(context);root.addView(scroll,LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,LayoutHelper.MATCH_PARENT));
        content=new LinearLayout(context);content.setOrientation(LinearLayout.VERTICAL);scroll.addView(content);
        TextSettingsCell importRow=new TextSettingsCell(context);importRow.setText(LocaleController.getString(R.string.NiagramXrayImport),true);
        importRow.setOnClickListener(view->{if(!isPaused&&!isFinished&&ownsScreen())importProfile(context);});add(importRow);
        profile=new TextSettingsCell(context);add(profile);
        TextSettingsCell remove=new TextSettingsCell(context);remove.setText(LocaleController.getString(R.string.NiagramXrayDelete),true);
        remove.setOnClickListener(view->{
            if(isPaused||isFinished||!ownsScreen())return;
            if(NiagramXrayController.hasLease()){showError(R.string.NiagramXrayStopBeforeImport);return;}
            showDialog(new AlertDialog.Builder(context).setTitle(LocaleController.getString(R.string.NiagramXrayDelete))
                    .setMessage(LocaleController.getString(R.string.NiagramXrayDeleteConfirm))
                    .setPositiveButton(LocaleController.getString(R.string.Delete),(dialog,which)->{
                        if(isPaused||isFinished||!ownsScreen())return;
                        try{NiagramXrayStore.delete(currentAccount,origin);refreshProfileName();updateRows();}catch(Exception unavailable){showError(R.string.NiagramXrayStoreFailed);}
                    }).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create());
        });add(remove);
        enabled=new TextCheckCell(context);enabled.setOnClickListener(view->withOrigin(()->{
            if(isPaused||isFinished||!ownsScreen())return;
            if(NiagramXrayController.hasLease())NiagramXrayController.stop();
            else if(NiagramTorController.hasLease()||org.telegram.messenger.niagram.NiagramShadowsocksController.hasLease())showError(R.string.NiagramXrayOtherTransport);
            else {
                try {
                    NiagramXrayStore.load(currentAccount);
                    NiagramXrayController.start(currentAccount);
                } catch (java.io.FileNotFoundException missing) {
                    showError(R.string.NiagramXrayImportFirst);
                } catch (Exception unavailable) {
                    showError(R.string.NiagramXrayProfileUnavailable);
                }
            }
            updateRows();
        }));add(enabled);
        status=new TextSettingsCell(context);add(status);
        testRoute = new TextSettingsCell(context);
        testRoute.setText(LocaleController.getString(R.string.NiagramXrayTestRoute), true);
        add(testRoute);
        testRoute.setBackground(Theme.getSelectorDrawable(true));
        testRoute.setOnClickListener(view -> withOrigin(() -> {
            if (NiagramXrayController.canRetry(currentAccount)) NiagramXrayController.start(currentAccount);
            else NiagramXrayController.checkRoute(currentAccount);
        }));
        runAsService=new TextCheckCell(context);runAsService.setOnClickListener(view->withOrigin(()->{
            NiagramXrayController.setRunAsService(!NiagramXrayController.runAsService());updateRows();
        }));add(runAsService);
        stopOnClose=new TextCheckCell(context);stopOnClose.setOnClickListener(view->withOrigin(()->{
            NiagramXrayController.setStopOnClose(!NiagramXrayController.stopOnClose());updateRows();
        }));add(stopOnClose);
        TextView info=new TextView(context);info.setTextSize(13);info.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        info.setGravity(LocaleController.isRTL?Gravity.RIGHT:Gravity.LEFT);info.setPadding(AndroidUtilities.dp(21),AndroidUtilities.dp(12),AndroidUtilities.dp(21),AndroidUtilities.dp(12));
        info.setText(LocaleController.getString(R.string.NiagramXrayInfo));content.addView(info,LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,LayoutHelper.WRAP_CONTENT));
        refreshProfileName();
        updateRows();return root;
    }
    private void add(View view){view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));content.addView(view,LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,LayoutHelper.WRAP_CONTENT));}
    private void importProfile(Context context){
        if(NiagramXrayController.hasLease()){showError(R.string.NiagramXrayStopBeforeImport);return;}
        EditTextBoldCursor input=new EditTextBoldCursor(context);input.setTextSize(16);input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHint("vmess:// · vless:// · trojan://");input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(NiagramXrayProfile.MAX_SOURCE)});
        input.setPadding(AndroidUtilities.dp(20),AndroidUtilities.dp(12),AndroidUtilities.dp(20),AndroidUtilities.dp(12));input.setMaxLines(5);
        AlertDialog dialog=new AlertDialog.Builder(context).setTitle(LocaleController.getString(R.string.NiagramXrayImport)).setView(input)
                .setPositiveButton(LocaleController.getString(R.string.Save),(ignored,which)->{
                    if(isPaused||isFinished||!ownsScreen())return;
                    try{NiagramXrayStore.save(currentAccount,input.getText().toString().trim(),origin);input.setText("");refreshProfileName();updateRows();}
                    catch(NiagramXrayProfile.Invalid invalid){showError(invalid.unsupported?R.string.NiagramXrayUnsupported:R.string.NiagramXrayInvalid);}
                    catch(Exception unavailable){showError(R.string.NiagramXrayStoreFailed);}
                }).setNegativeButton(LocaleController.getString(R.string.Cancel),(ignored,which)->input.setText("")).create();
        dialog.setOnDismissListener(ignored->input.setText(""));
        showDialog(dialog);
    }
    private void showError(int label){
        if(getParentActivity()!=null)showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(R.string.NiagramXray))
                .setMessage(LocaleController.getString(label)).setPositiveButton(LocaleController.getString(R.string.OK),null).create());
    }
    private void refreshProfileName() {
        profileName = LocaleController.getString(R.string.NiagramXrayNoProfile);
        try {
            profileName = NiagramXrayStore.load(currentAccount).name;
        } catch (java.io.FileNotFoundException missing) {
            // No shared profile has been saved.
        } catch (Exception unavailable) {
            profileName = LocaleController.getString(R.string.NiagramXrayProfileUnavailable);
        }
    }

    private void updateRows(){
        if(enabled==null||!ownsScreen())return;int state=NiagramXrayController.state();
        profile.setTextAndValue(LocaleController.getString(R.string.NiagramXrayProfile),profileName,true);
        enabled.setTextAndCheck(LocaleController.getString(R.string.NiagramXrayEnable),NiagramXrayController.requested(),true);
        enabled.setEnabled(ownsScreen()&&NiagramXrayController.supported()&&!NiagramProxyVpn.blocksProxy()&&state!=NiagramXrayProtocol.STOPPING);
        int label=state==NiagramXrayProtocol.ON?R.string.NiagramXrayConnected:state==NiagramXrayProtocol.STARTING?R.string.NiagramXrayStarting:
                state==NiagramXrayProtocol.STOPPING?R.string.NiagramXrayStopping:state==NiagramXrayProtocol.FAILED?R.string.NiagramXrayFailed:R.string.NiagramXrayOff;
        NiagramXrayController.RouteCheck route = NiagramXrayController.routeCheck(currentAccount);
        if (route == NiagramXrayController.RouteCheck.CHECKING) label = R.string.NiagramXrayTestingRoute;
        else if (route == NiagramXrayController.RouteCheck.REACHABLE) label = R.string.NiagramXrayRouteReachable;
        else if (route == NiagramXrayController.RouteCheck.UNREACHABLE) label = R.string.NiagramXrayRouteUnreachable;
        boolean canRetry = NiagramXrayController.canRetry(currentAccount);
        testRoute.setText(LocaleController.getString(canRetry ? R.string.Retry : R.string.NiagramXrayTestRoute), true);
        testRoute.setVisibility(canRetry || NiagramXrayController.canCheckRoute(currentAccount)
                ? View.VISIBLE : View.GONE);
        testRoute.setEnabled(route != NiagramXrayController.RouteCheck.CHECKING);
        if(NiagramTorController.hasLease()||org.telegram.messenger.niagram.NiagramShadowsocksController.hasLease())label=R.string.NiagramXrayOtherTransport;
        if(NiagramProxyVpn.blocksProxy())label=R.string.NiagramXrayBlockedByVpn;
        status.setTextAndValue(LocaleController.getString(R.string.NiagramXrayStatus),LocaleController.getString(label),true);
        stopOnClose.setTextAndCheck(LocaleController.getString(R.string.NiagramXrayStopOnClose),NiagramXrayController.stopOnClose(),false);
        runAsService.setTextAndCheck(LocaleController.getString(R.string.NiagramXrayRunAsService),NiagramXrayController.runAsService(),true);
    }
    @Override public void onResume(){super.onResume();if(!ownsScreen()){finishFragment();return;}NiagramXrayController.addListener(update);NiagramTorController.addListener(update);org.telegram.messenger.niagram.NiagramShadowsocksController.addListener(update);refreshProfileName();updateRows();}
    @Override public void onPause(){NiagramXrayController.removeListener(update);NiagramTorController.removeListener(update);org.telegram.messenger.niagram.NiagramShadowsocksController.removeListener(update);super.onPause();}
}
