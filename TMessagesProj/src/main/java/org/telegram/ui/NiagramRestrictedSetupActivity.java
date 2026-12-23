package org.telegram.ui;

import android.content.Context;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.EditTextBoldCursor;

/** Explicit owner-bound configuration, entered only after fresh native PRIMARY_CONFIRM. */
public final class NiagramRestrictedSetupActivity extends BaseFragment {
    private final NiagramAppUnlockVerifier.Grant primary;
    private final Set<Long> dialogs=new HashSet<>();
    private final Set<Integer> saved=new HashSet<>();
    private EditTextBoldCursor credential,again;
    private TextView scope;
    private boolean saving,enable;
    NiagramRestrictedSetupActivity(int account,NiagramAppUnlockVerifier.Grant primary){super();setCurrentAccount(account);this.primary=primary;}
    private boolean owns(){return !isFinished&&getParentActivity()!=null&&currentAccount==primary.account
            &&NiagramRestrictedAccess.validConfirmation(primary)&&NiagramRestrictedAccess.mode(currentAccount)==NiagramRestrictedAccess.Mode.FULL;}
    private boolean sameOwner(){UserConfig user=getUserConfig();return !isFinished&&currentAccount==UserConfig.selectedAccount
            &&user.isClientActivated()&&user.getClientUserId()==primary.owner&&user.loginTime==primary.login
            &&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter&&!NiagramConfig.accountOff(currentAccount);}
    private boolean sameIdentity(){UserConfig user=getUserConfig();return !isFinished&&currentAccount==UserConfig.selectedAccount
            &&user.isClientActivated()&&user.getClientUserId()==primary.owner&&user.loginTime==primary.login
            &&!NiagramConfig.accountOff(currentAccount);}
    private void retire(){if(credential!=null)credential.setText("");if(again!=null)again.setText("");
        if(parentLayout!=null&&parentLayout.getLastFragment()==this)finishFragment();else removeSelfFromStack();}
    @Override public boolean onFragmentCreate(){
        if(!NiagramRestrictedCoverage.ready()||!NiagramRestrictedAccess.validConfirmation(primary))return false;
        try{NiagramRestrictedUnlockStore.Profile profile=NiagramRestrictedUnlockStore.load();
            if(profile!=null&&profile.policy.owns(primary.account,primary.owner,primary.login)){
                dialogs.addAll(profile.policy.dialogs());saved.addAll(profile.policy.savedIds());enable=NiagramRestrictedUnlockStore.enabledRecord();
            }
        }catch(Exception ignored){/* Primary-confirmed replacement can repair a corrupt secondary record. */}
        return super.onFragmentCreate();
    }
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(LocaleController.getString(R.string.NiagramRestrictedTitle));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){if(id==-1)finishFragment();}});
        ScrollView scroll=new ScrollView(context);scroll.setFillViewport(true);scroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        LinearLayout content=new LinearLayout(context);content.setOrientation(LinearLayout.VERTICAL);int pad=AndroidUtilities.dp(20);content.setPadding(pad,pad,pad,pad);scroll.addView(content);
        text(content,R.string.NiagramRestrictedInfo);
        credential=password(context,R.string.NiagramRestrictedCredential);content.addView(credential,new LinearLayout.LayoutParams(-1,AndroidUtilities.dp(56)));
        again=password(context,R.string.NiagramRestrictedRepeatCredential);content.addView(again,new LinearLayout.LayoutParams(-1,AndroidUtilities.dp(56)));
        TextCheckCell enabled=new TextCheckCell(context);enabled.setTextAndCheck(LocaleController.getString(R.string.NiagramRestrictedEnable),enable,true);
        enabled.setOnClickListener(v->{if(owns()&&!saving){enable=!enable;enabled.setChecked(enable);}});content.addView(enabled);
        scope=text(content,R.string.NiagramRestrictedScope);refreshScope();
        button(content,R.string.NiagramRestrictedChooseChats,()->chooseDialogs(context));
        button(content,R.string.NiagramRestrictedChooseSaved,()->{
            if(owns()&&!saving)presentFragment(new NiagramRestrictedSavedPickerActivity(currentAccount,primary,saved,selection->{
                if(owns()){saved.clear();saved.addAll(selection);refreshScope();}
            }));
        });
        button(content,R.string.Save,()->save());
        button(content,R.string.Disable,()->{
            if(!owns()||saving)return;
            saving=true;if(fragmentView!=null)fragmentView.setVisibility(View.INVISIBLE);
            long mutationEpoch=NiagramRestrictedAccess.epoch()+1;
            niagramAfterSave(NiagramRestrictedUnlockStore.disable(primary),mutationEpoch);
        });
        fragmentView=scroll;return fragmentView;
    }
    private EditTextBoldCursor password(Context context,int hint){
        EditTextBoldCursor field=new EditTextBoldCursor(context);field.setSingleLine(true);field.setTextSize(16);
        field.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));field.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        field.setHint(LocaleController.getString(hint));field.setTransformationMethod(PasswordTransformationMethod.getInstance());
        field.setInputType(SharedConfig.passcodeType==SharedConfig.PASSCODE_TYPE_PIN
                ?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD
                :InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(SharedConfig.passcodeType==SharedConfig.PASSCODE_TYPE_PIN?4:128)});
        return field;
    }
    private TextView text(LinearLayout parent,int resource){
        TextView text=new TextView(parent.getContext());text.setText(LocaleController.getString(resource));text.setTextSize(15);
        text.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));text.setPadding(0,AndroidUtilities.dp(12),0,AndroidUtilities.dp(12));parent.addView(text);return text;
    }
    private void button(LinearLayout parent,int resource,Runnable action){TextView view=text(parent,resource);view.setMinHeight(AndroidUtilities.dp(48));view.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));view.setOnClickListener(v->action.run());}
    private void refreshScope(){if(scope!=null)scope.setText(LocaleController.getString(R.string.NiagramRestrictedScope)+": "+dialogs.size()+" / "+saved.size());}
    private void chooseDialogs(Context context){
        if(!owns()||saving)return;
        LinearLayout rows=new LinearLayout(context);rows.setOrientation(LinearLayout.VERTICAL);
        ArrayList<TLRPC.Dialog> available=new ArrayList<>(getMessagesController().getAllDialogs());
        for(TLRPC.Dialog dialog:available){
            if(dialog==null||dialog.id==0||dialog.id==primary.owner||NiagramDialogFlags.isHidden(currentAccount,dialog.id))continue;
            String title;
            if(dialog.id>0){TLRPC.User user=getMessagesController().getUser(dialog.id);if(user==null)continue;title=UserObject.getUserName(user);}
            else {TLRPC.Chat chat=getMessagesController().getChat(-dialog.id);if(chat==null)continue;title=chat.title;}
            TextCheckCell row=new TextCheckCell(context);row.setTextAndCheck(title,dialogs.contains(dialog.id),true);
            row.setOnClickListener(v->{if(owns()&&!saving){if(!dialogs.remove(dialog.id)&&dialogs.size()<NiagramRestrictedPolicy.MAX_IDS)dialogs.add(dialog.id);row.setChecked(dialogs.contains(dialog.id));refreshScope();}});rows.addView(row);
        }
        ScrollView scroll=new ScrollView(context);scroll.addView(rows);
        showDialog(new AlertDialog.Builder(context).setTitle(LocaleController.getString(R.string.NiagramRestrictedChooseChats))
                .setView(scroll).setPositiveButton(LocaleController.getString(R.string.Done),null).create());
    }
    private void save(){
        if(!owns()||saving)return;
        char[] first=credential.getText().toString().toCharArray(),second=again.getText().toString().toCharArray();
        if(!Arrays.equals(first,second)||first.length<4){Arrays.fill(first,'\0');Arrays.fill(second,'\0');error();return;}
        Arrays.fill(second,'\0');saving=true;
        if(fragmentView!=null)fragmentView.setVisibility(View.INVISIBLE);
        final long niagramMutationEpoch=NiagramRestrictedAccess.epoch()+1;
        NiagramRestrictedUnlockStore.save(primary,first,dialogs,saved,enable,success->{
            niagramAfterSave(success,niagramMutationEpoch);
        });
        Arrays.fill(first,'\0');credential.setText("");again.setText("");
    }
    /** Enabling/updating retires the old FULL view through the native lock, without relying on native stack restoration. */
    private void niagramAfterSave(boolean success,long mutationEpoch){
        saving=false;if(isFinished)return;
        if(credential!=null)credential.setText("");if(again!=null)again.setText("");
        boolean handoff;
        synchronized(NiagramRestrictedAccess.class){
            handoff=sameIdentity()&&NiagramRestrictedAccess.epoch()==mutationEpoch
                    &&(success||NiagramRestrictedAccess.featureActive()&&NiagramRestrictedAccess.mode(currentAccount)==NiagramRestrictedAccess.Mode.LOCKED);
        }
        if(handoff){
            if(fragmentView!=null)fragmentView.setVisibility(View.INVISIBLE);
            dialogs.clear();saved.clear();if(scope!=null)scope.setText("");
            if(getParentActivity() instanceof LaunchActivity){
                LaunchActivity host=(LaunchActivity)getParentActivity();
                host.niagramLockAfterRestrictedSetup();
            }else{
                // A detached/non-launch host has no authority to reveal the prior FULL setup again.
                NiagramRestrictedAccess.revoke();SharedConfig.appLocked=true;SharedConfig.isWaitingForPasscodeEnter=true;SharedConfig.saveConfig();
            }
        }else if(!sameOwner()||success){retire();}else if(owns()){
            if(fragmentView!=null)fragmentView.setVisibility(View.VISIBLE);error();
        }else{
            if(fragmentView!=null)fragmentView.setVisibility(View.INVISIBLE);retire();
        }
    }
    private void error(){if(getParentActivity()!=null)showDialog(new AlertDialog.Builder(getParentActivity())
            .setTitle(LocaleController.getString(R.string.NiagramRestrictedTitle)).setMessage(LocaleController.getString(R.string.NiagramRestrictedError))
            .setPositiveButton(LocaleController.getString(R.string.OK),null).create());}
    @Override public void onResume(){super.onResume();if(!sameOwner())retire();}
    @Override public void onFragmentDestroy(){if(credential!=null)credential.setText("");if(again!=null)again.setText("");super.onFragmentDestroy();}
}
