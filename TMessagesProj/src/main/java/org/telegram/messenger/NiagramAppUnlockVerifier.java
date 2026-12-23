package org.telegram.messenger;

import android.os.SystemClock;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/** Purpose-specific proof. SharedConfig.checkPasscode remains the primary-only native verifier. */
public final class NiagramAppUnlockVerifier {
    public enum Purpose { APP_UNLOCK, PRIMARY_CONFIRM }
    public static final class Grant {
        public final int account, login;
        public final long owner;
        public final Purpose purpose;
        final boolean primary;
        final long epoch, issued;
        final String primaryBinding;
        final NiagramRestrictedPolicy policy;
        final AtomicBoolean consumed=new AtomicBoolean();
        private Grant(Purpose purpose,boolean primary,int account,long owner,int login,long epoch,
                String binding,NiagramRestrictedPolicy policy){
            this.purpose=purpose;this.primary=primary;this.account=account;this.owner=owner;this.login=login;
            this.epoch=epoch;primaryBinding=binding;this.policy=policy;issued=SystemClock.elapsedRealtime();
        }
    }
    public interface Callback { void done(Grant grant); }
    private NiagramAppUnlockVerifier() {}

    /** Call only after the native primary verifier/biometric app-unlock flow accepted. */
    public static Grant nativePrimaryAccepted(Purpose purpose) {
        int account=UserConfig.selectedAccount;
        if(account<0||account>=UserConfig.MAX_ACCOUNT_COUNT)return null;
        UserConfig user=UserConfig.getInstance(account);
        return new Grant(purpose,true,account,user.getClientUserId(),user.loginTime,
                NiagramRestrictedAccess.epoch(),NiagramRestrictedUnlockStore.primaryBinding(),null);
    }
    public static void verify(char[] credential,Purpose purpose,Callback callback) {
        if(credential==null||purpose==null||callback==null)throw new IllegalArgumentException();
        final char[] copy=credential.clone();
        final int account=UserConfig.selectedAccount;
        if(account<0||account>=UserConfig.MAX_ACCOUNT_COUNT){Arrays.fill(copy,'\0');AndroidUtilities.runOnUIThread(()->callback.done(null));return;}
        final int login=UserConfig.getInstance(account).loginTime;
        final long owner=UserConfig.getInstance(account).getClientUserId(),epoch=NiagramRestrictedAccess.epoch();
        NiagramRestrictedUnlockStore.execute(()->{
            Grant grant=null;
            try {
                if(SharedConfig.checkPasscode(new String(copy))){
                    grant=new Grant(purpose,true,account,owner,login,epoch,NiagramRestrictedUnlockStore.primaryBinding(),null);
                } else if(purpose==Purpose.APP_UNLOCK&&NiagramRestrictedCoverage.ready()
                        &&NiagramRestrictedUnlockStore.supported()&&NiagramRestrictedUnlockStore.enabledRecord()){
                    NiagramRestrictedUnlockStore.Profile profile=NiagramRestrictedUnlockStore.load();
                    if(profile!=null&&profile.policy.owns(account,owner,login)
                            &&profile.primaryBinding.equals(NiagramRestrictedUnlockStore.primaryBinding())
                            &&NiagramRestrictedKdf.verify(copy,profile.verifier)){
                        grant=new Grant(purpose,false,account,owner,login,epoch,profile.primaryBinding,profile.policy);
                    }
                }
            }catch(Exception failure){/* A malformed/unsupported record never falls back to a weak verifier. */}
            finally{Arrays.fill(copy,'\0');}
            final Grant verified=grant;
            AndroidUtilities.runOnUIThread(()->callback.done(NiagramRestrictedAccess.fresh(verified)?verified:null));
        });
    }
}
