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
import org.telegram.messenger.niagram.NiagramShadowsocksController;
import org.telegram.messenger.niagram.NiagramShadowsocksProfile;
import org.telegram.messenger.niagram.NiagramShadowsocksProtocol;
import org.telegram.messenger.niagram.NiagramShadowsocksStore;
import org.telegram.messenger.niagram.NiagramTorController;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

/** Native settings for an explicitly imported, account-bound Shadowsocks connection. */
public final class NiagramShadowsocksSettingsActivity extends BaseFragment {
    private final Runnable update=this::updateRows;
    private long owner;
    private int login;
    private LinearLayout content;
    private TextCheckCell enabled,stopOnClose,runAsService;
    private TextSettingsCell profile,status;
    public NiagramShadowsocksSettingsActivity(int account){setCurrentAccount(account);}
    @Override public boolean onFragmentCreate(){
        owner=getUserConfig().getClientUserId();login=getUserConfig().loginTime;
        return ownsScreen()&&super.onFragmentCreate();
    }
    private boolean ownsScreen(){
        return currentAccount==UserConfig.selectedAccount&&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter&&!NiagramConfig.accountOff(currentAccount)
                &&getUserConfig().isClientActivated()&&getUserConfig().getClientUserId()==owner&&getUserConfig().loginTime==login;
    }
    @Override public View createView(Context context){
        NiagramShadowsocksController.initialize();actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(LocaleController.getString(R.string.NiagramShadowsocks));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){if(id==-1)finishFragment();}});
        FrameLayout root=new FrameLayout(context);fragmentView=root;root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        ScrollView scroll=new ScrollView(context);root.addView(scroll,LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,LayoutHelper.MATCH_PARENT));
        content=new LinearLayout(context);content.setOrientation(LinearLayout.VERTICAL);scroll.addView(content);
        TextSettingsCell importRow=new TextSettingsCell(context);importRow.setText(LocaleController.getString(R.string.NiagramShadowsocksImport),true);
        importRow.setOnClickListener(view->{if(ownsScreen())importProfile(context);});add(importRow);
        profile=new TextSettingsCell(context);add(profile);
        TextSettingsCell remove=new TextSettingsCell(context);remove.setText(LocaleController.getString(R.string.NiagramShadowsocksDelete),true);
        remove.setOnClickListener(view->{
            if(!ownsScreen())return;
            if(NiagramShadowsocksController.hasLease()){showError(R.string.NiagramShadowsocksStopBeforeImport);return;}
            showDialog(new AlertDialog.Builder(context).setTitle(LocaleController.getString(R.string.NiagramShadowsocksDelete))
                    .setMessage(LocaleController.getString(R.string.NiagramShadowsocksDeleteConfirm))
                    .setPositiveButton(LocaleController.getString(R.string.Delete),(dialog,which)->{
                        if(!ownsScreen())return;
                        try{NiagramShadowsocksStore.delete(currentAccount);updateRows();}catch(Exception unavailable){showError(R.string.NiagramShadowsocksStoreFailed);}
                    }).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create());
        });add(remove);
        enabled=new TextCheckCell(context);enabled.setOnClickListener(view->{
            if(!ownsScreen())return;
            if(NiagramShadowsocksController.hasLease())NiagramShadowsocksController.stop();
            else if(org.telegram.messenger.niagram.NiagramXrayController.hasLease())showError(R.string.NiagramXrayActive);
            else if(NiagramTorController.hasLease())showError(R.string.NiagramShadowsocksOtherTransport);
            else {try{NiagramShadowsocksStore.load(currentAccount);NiagramShadowsocksController.start(currentAccount);}catch(Exception missing){showError(R.string.NiagramShadowsocksImportFirst);}}
            updateRows();
        });add(enabled);
        status=new TextSettingsCell(context);add(status);
        runAsService=new TextCheckCell(context);runAsService.setOnClickListener(view->{
            if(ownsScreen()){NiagramShadowsocksController.setRunAsService(!NiagramShadowsocksController.runAsService());updateRows();}
        });add(runAsService);
        stopOnClose=new TextCheckCell(context);stopOnClose.setOnClickListener(view->{
            if(ownsScreen()){NiagramShadowsocksController.setStopOnClose(!NiagramShadowsocksController.stopOnClose());updateRows();}
        });add(stopOnClose);
        TextView info=new TextView(context);info.setTextSize(13);info.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        info.setGravity(LocaleController.isRTL?Gravity.RIGHT:Gravity.LEFT);info.setPadding(AndroidUtilities.dp(21),AndroidUtilities.dp(12),AndroidUtilities.dp(21),AndroidUtilities.dp(12));
        info.setText(LocaleController.getString(R.string.NiagramShadowsocksInfo));content.addView(info,LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,LayoutHelper.WRAP_CONTENT));
        updateRows();return root;
    }
    private void add(View view){view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));content.addView(view,LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,LayoutHelper.WRAP_CONTENT));}
    private void importProfile(Context context){
        if(NiagramShadowsocksController.hasLease()){showError(R.string.NiagramShadowsocksStopBeforeImport);return;}
        EditTextBoldCursor input=new EditTextBoldCursor(context);input.setTextSize(16);input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHint("ss://");input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setPadding(AndroidUtilities.dp(20),AndroidUtilities.dp(12),AndroidUtilities.dp(20),AndroidUtilities.dp(12));input.setMaxLines(5);
        AlertDialog dialog=new AlertDialog.Builder(context).setTitle(LocaleController.getString(R.string.NiagramShadowsocksImport)).setView(input)
                .setPositiveButton(LocaleController.getString(R.string.Save),(ignored,which)->{
                    if(!ownsScreen())return;
                    try{NiagramShadowsocksStore.save(currentAccount,input.getText().toString().trim());input.setText("");updateRows();}
                    catch(NiagramShadowsocksProfile.Invalid invalid){showError(invalid.unsupported?R.string.NiagramShadowsocksUnsupported:R.string.NiagramShadowsocksInvalid);}
                    catch(Exception unavailable){showError(R.string.NiagramShadowsocksStoreFailed);}
                }).setNegativeButton(LocaleController.getString(R.string.Cancel),(ignored,which)->input.setText("")).create();
        showDialog(dialog);
    }
    private void showError(int label){
        if(getParentActivity()!=null)showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(R.string.NiagramShadowsocks))
                .setMessage(LocaleController.getString(label)).setPositiveButton(LocaleController.getString(R.string.OK),null).create());
    }
    private void updateRows(){
        if(enabled==null)return;int state=NiagramShadowsocksController.state();boolean active=NiagramShadowsocksController.hasLease();
        String name=LocaleController.getString(R.string.NiagramShadowsocksNoProfile);
        try{name=NiagramShadowsocksStore.load(currentAccount).name;}catch(Exception unavailable){}
        profile.setTextAndValue(LocaleController.getString(R.string.NiagramShadowsocksProfile),name,true);
        enabled.setTextAndCheck(LocaleController.getString(R.string.NiagramShadowsocksEnable),NiagramShadowsocksController.requested(),true);
        enabled.setEnabled(!org.telegram.messenger.niagram.NiagramXrayController.hasLease()&&NiagramShadowsocksController.supported()&&!NiagramProxyVpn.blocksProxy()&&state!=NiagramShadowsocksProtocol.STOPPING);
        int label=state==NiagramShadowsocksProtocol.ON?R.string.NiagramShadowsocksConnected:state==NiagramShadowsocksProtocol.STARTING?R.string.NiagramShadowsocksStarting:
                state==NiagramShadowsocksProtocol.STOPPING?R.string.NiagramShadowsocksStopping:state==NiagramShadowsocksProtocol.FAILED?R.string.NiagramShadowsocksFailed:R.string.NiagramShadowsocksOff;
        if(org.telegram.messenger.niagram.NiagramXrayController.hasLease())label=R.string.NiagramXrayActive;
        if(NiagramProxyVpn.blocksProxy())label=R.string.NiagramShadowsocksBlockedByVpn;
        status.setTextAndValue(LocaleController.getString(R.string.NiagramShadowsocksStatus),LocaleController.getString(label),true);
        stopOnClose.setTextAndCheck(LocaleController.getString(R.string.NiagramShadowsocksStopOnClose),NiagramShadowsocksController.stopOnClose(),false);
        runAsService.setTextAndCheck(LocaleController.getString(R.string.NiagramShadowsocksRunAsService),NiagramShadowsocksController.runAsService(),true);
    }
    @Override public void onResume(){super.onResume();if(!ownsScreen()){finishFragment();return;}org.telegram.messenger.niagram.NiagramXrayController.addListener(update);NiagramShadowsocksController.addListener(update);updateRows();}
    @Override public void onPause(){org.telegram.messenger.niagram.NiagramXrayController.removeListener(update);NiagramShadowsocksController.removeListener(update);super.onPause();}
}
