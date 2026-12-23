package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Independent namespace. Existing app/hidden-chat passcodes and canonical history are never rewritten. */
public final class NiagramRestrictedUnlockStore {
    private static final String PREFS = "niagram_restricted_unlock_v1";
    private static final Object WRITE_LOCK = new Object();
    private static volatile boolean storageFailed;
    private static String cachedPrimaryHash,cachedBinding;
    private static byte[] cachedPrimarySalt;
    private static int cachedPrimaryType;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> new Thread(r,"NiagramSecondaryVerifier"));
    public interface Callback { void done(boolean success); }
    public static final class Profile {
        public final NiagramRestrictedPolicy policy;
        public final NiagramRestrictedKdf.Record verifier;
        public final String primaryBinding;
        Profile(NiagramRestrictedPolicy policy, NiagramRestrictedKdf.Record verifier, String primaryBinding) {
            this.policy=policy;this.verifier=verifier;this.primaryBinding=primaryBinding;
        }
    }
    private NiagramRestrictedUnlockStore() {}
    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
    public static boolean supported() { return Build.VERSION.SDK_INT >= 26; }
    public static boolean enabledRecord() {
        synchronized(NiagramRestrictedAccess.class){
            if(storageFailed)return true;
            try{return prefs().getBoolean("enabled",false);}catch(RuntimeException malformed){storageFailed=true;return true;}
        }
    }
    public static boolean hasRecord() { synchronized(NiagramRestrictedAccess.class){try{return prefs().contains("profile");}catch(RuntimeException failure){storageFailed=true;return true;}} }
    public static Profile load() throws Exception {
        if(storageFailed)throw new IllegalStateException("Secondary storage unavailable");
        String encoded = prefs().getString("profile", null);
        if(encoded==null)return null;
        if(encoded.length()>200000)throw new IllegalStateException("Oversize secondary configuration");
        JSONObject value=new JSONObject(encoded);
        if(integer(value.get("schema"))!=1)throw new IllegalStateException("Unknown secondary configuration");
        JSONArray ds=value.getJSONArray("dialogs"),ms=value.getJSONArray("saved");
        if(ds.length()>NiagramRestrictedPolicy.MAX_IDS||ms.length()>NiagramRestrictedPolicy.MAX_IDS)throw new IllegalStateException("Oversize allowlist");
        ArrayList<Long> dialogs=new ArrayList<>();ArrayList<Integer> saved=new ArrayList<>();
        for(int i=0;i<ds.length();i++)dialogs.add(integer(ds.get(i)));
        for(int i=0;i<ms.length();i++){long mid=integer(ms.get(i));if(mid<=0||mid>Integer.MAX_VALUE)throw new IllegalStateException("Saved ID range");saved.add((int)mid);}
        long account=integer(value.get("account")),login=integer(value.get("login"));
        if(account<0||account>=UserConfig.MAX_ACCOUNT_COUNT||login<0||login>Integer.MAX_VALUE)throw new IllegalStateException("Account identity range");
        NiagramRestrictedPolicy policy=new NiagramRestrictedPolicy((int)account,integer(value.get("owner")),(int)login,integer(value.get("revision")),dialogs,saved);
        long kdf=integer(value.get("kdf")),iterations=integer(value.get("iterations"));
        if(kdf<0||iterations<0||kdf>Integer.MAX_VALUE||iterations>Integer.MAX_VALUE)throw new IllegalStateException("Verifier range");
        NiagramRestrictedKdf.Record verifier=new NiagramRestrictedKdf.Record((int)kdf,(int)iterations,
                Base64.decode(value.getString("salt"),Base64.NO_WRAP),Base64.decode(value.getString("hash"),Base64.NO_WRAP));
        return new Profile(policy,verifier,value.getString("primaryBinding"));
    }
    private static long integer(Object value){
        if(!(value instanceof Integer)&&!(value instanceof Long))throw new IllegalArgumentException("Integral configuration value required");
        return ((Number)value).longValue();
    }
    public static synchronized String primaryBinding() {
        final String primaryHash=SharedConfig.passcodeHash;
        final byte[] currentSalt=SharedConfig.passcodeSalt;
        final int primaryType=SharedConfig.passcodeType;
        if(cachedBinding!=null&&primaryHash.equals(cachedPrimaryHash)&&primaryType==cachedPrimaryType
                &&Arrays.equals(currentSalt,cachedPrimarySalt))return cachedBinding;
        final byte[] primarySalt=currentSalt.clone();
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            digest.update(primaryHash.getBytes(StandardCharsets.UTF_8));
            digest.update(primarySalt);
            digest.update((byte)(primaryType>>>24));digest.update((byte)(primaryType>>>16));
            digest.update((byte)(primaryType>>>8));digest.update((byte)primaryType);
            cachedPrimaryHash=primaryHash;cachedPrimarySalt=primarySalt;cachedPrimaryType=primaryType;
            return cachedBinding=Base64.encodeToString(digest.digest(),Base64.NO_WRAP);
        } catch(Exception error){throw new IllegalStateException("Primary verifier unavailable");}
    }
    static void execute(Runnable job) { WORK.execute(job); }
    public static void save(NiagramAppUnlockVerifier.Grant primary, char[] credential,
            Collection<Long> dialogs, Collection<Integer> saved, boolean enable, Callback callback) {
        if(credential==null||dialogs==null||saved==null||callback==null)throw new IllegalArgumentException();
        final char[] copy=credential.clone();
        final ArrayList<Long> dialogCopy=new ArrayList<>(dialogs);final ArrayList<Integer> savedCopy=new ArrayList<>(saved);
        execute(()->{
            boolean success=false,changed=false;
            try {
                if(!supported()||!NiagramRestrictedAccess.validConfirmation(primary)||NiagramRestrictedAccess.mode(primary.account)!=NiagramRestrictedAccess.Mode.FULL||SharedConfig.passcodeHash.isEmpty()
                        || enable&&!NiagramRestrictedCoverage.ready())throw new IllegalStateException("Secondary setup unavailable");
                if(SharedConfig.passcodeType==SharedConfig.PASSCODE_TYPE_PIN){
                    if(copy.length!=4)throw new IllegalArgumentException("Secondary PIN must match native PIN length");
                    for(char digit:copy)if(digit<'0'||digit>'9')throw new IllegalArgumentException("PIN digits");
                } else if(copy.length<4||copy.length>128)throw new IllegalArgumentException("Secondary password length");
                if(SharedConfig.checkPasscode(new String(copy)) || NiagramXfPasscodes.matchesPanicForConfiguration(copy))throw new IllegalArgumentException("Credentials must differ");
                NiagramRestrictedKdf.Record verifier=NiagramRestrictedKdf.create(copy);
                long revision=prefs().getLong("revision",0)+1;
                if(revision<=0)throw new IllegalStateException("Policy revision exhausted");
                NiagramRestrictedPolicy policy=new NiagramRestrictedPolicy(primary.account,primary.owner,primary.login,revision,dialogCopy,savedCopy);
                JSONObject value=new JSONObject();value.put("schema",1);value.put("account",policy.account);value.put("owner",policy.owner);
                value.put("login",policy.login);value.put("revision",revision);value.put("primaryBinding",primaryBinding());
                value.put("kdf",verifier.version);value.put("iterations",verifier.iterations);
                value.put("salt",Base64.encodeToString(verifier.salt(),Base64.NO_WRAP));value.put("hash",Base64.encodeToString(verifier.hash(),Base64.NO_WRAP));
                value.put("dialogs",new JSONArray(policy.dialogs()));value.put("saved",new JSONArray(policy.savedIds()));
                synchronized(NiagramRestrictedAccess.class){synchronized(WRITE_LOCK){
                    if(NiagramRestrictedAccess.mode(primary.account)!=NiagramRestrictedAccess.Mode.FULL
                            ||!NiagramRestrictedAccess.consumeConfirmation(primary)||SharedConfig.passcodeHash.isEmpty())throw new IllegalStateException("Expired primary confirmation");
                    try{success=prefs().edit().putString("profile",value.toString()).putBoolean("enabled",enable).putLong("revision",revision).commit();}
                    finally{storageFailed=!success;NiagramRestrictedAccess.invalidateStateLocked();changed=true;}
                }}
            }catch(Exception failure){/* No credential, hash, path or user identifier is logged. */}
            finally{Arrays.fill(copy,'\0');}
            if(changed)notifyModeChanged();
            final boolean result=success;AndroidUtilities.runOnUIThread(()->callback.done(result));
        });
    }
    public static boolean disable(NiagramAppUnlockVerifier.Grant primary) {
        boolean result=false;
        synchronized(NiagramRestrictedAccess.class){synchronized(WRITE_LOCK){
            if(primary==null||NiagramRestrictedAccess.mode(primary.account)!=NiagramRestrictedAccess.Mode.FULL||!NiagramRestrictedAccess.consumeConfirmation(primary))return false;
            try{result=prefs().edit().clear().commit();}catch(RuntimeException failure){/* Fail closed below. */}
            storageFailed=!result;NiagramRestrictedAccess.invalidateStateLocked();
        }}
        notifyModeChanged();return result;
    }

    /** Frozen identity and primary binding of the native authenticated settings surface. */
    public static final class PrimaryChange {
        private final NiagramRestrictedAccess.Token token;
        private final String binding;
        private boolean consumed;
        private PrimaryChange(NiagramRestrictedAccess.Token token){this.token=token;binding=primaryBinding();}
    }
    public static PrimaryChange preparePrimaryChange(int account){
        synchronized(NiagramRestrictedAccess.class){
            if(account<0||account>=UserConfig.MAX_ACCOUNT_COUNT||account!=UserConfig.selectedAccount
                    ||SharedConfig.appLocked||SharedConfig.isWaitingForPasscodeEnter||NiagramConfig.accountOff(account)
                    ||NiagramRestrictedAccess.mode(account)!=NiagramRestrictedAccess.Mode.FULL)return null;
            NiagramRestrictedAccess.Token token=NiagramRestrictedAccess.capture(account);
            return token==null?null:new PrimaryChange(token);
        }
    }
    private static boolean validPrimaryChange(PrimaryChange change){
        if(change==null||change.consumed)return false;NiagramRestrictedAccess.Token token=change.token;
        if(token.account<0||token.account>=UserConfig.MAX_ACCOUNT_COUNT||token.account!=UserConfig.selectedAccount
                ||token.epoch!=NiagramRestrictedAccess.epoch()||token.mode!=NiagramRestrictedAccess.Mode.FULL
                ||NiagramRestrictedAccess.mode(token.account)!=NiagramRestrictedAccess.Mode.FULL
                ||SharedConfig.appLocked||SharedConfig.isWaitingForPasscodeEnter||NiagramConfig.accountOff(token.account)
                ||!change.binding.equals(primaryBinding()))return false;
        UserConfig user=UserConfig.getInstance(token.account);
        // Native primary settings also work for an unchanged empty selected slot after native unlock.
        return user.getClientUserId()==token.owner&&user.loginTime==token.login
                &&(user.isClientActivated()&&token.owner>0||!user.isClientActivated()&&token.owner==0);
    }
    private static boolean retireLocked(){
        if(!Thread.holdsLock(NiagramRestrictedAccess.class)||!Thread.holdsLock(WRITE_LOCK))throw new IllegalStateException("Primary lock order");
        boolean result=true;
        try{if(storageFailed||hasRecord()||enabledRecord())result=prefs().edit().clear().commit();}
        catch(RuntimeException failure){result=false;}
        storageFailed=!result;return result;
    }
    public static boolean changePrimary(PrimaryChange change,String hash,byte[] salt,int type){
        if(hash==null||!hash.matches("[0-9a-fA-F]{64}")||salt==null||salt.length!=16
                ||type!=SharedConfig.PASSCODE_TYPE_PIN&&type!=SharedConfig.PASSCODE_TYPE_PASSWORD)return false;
        final byte[] copy=salt.clone();return commitPrimary(change,()->{
            SharedConfig.passcodeSalt=copy;SharedConfig.passcodeHash=hash;SharedConfig.passcodeType=type;SharedConfig.allowScreenCapture=true;
        });
    }
    public static boolean disablePrimary(PrimaryChange change){
        return commitPrimary(change,()->{SharedConfig.passcodeHash="";SharedConfig.appLocked=false;});
    }
    private static boolean commitPrimary(PrimaryChange change,Runnable mutation){
        boolean result;
        synchronized(NiagramRestrictedAccess.class){synchronized(WRITE_LOCK){
            if(!validPrimaryChange(change))return false;
            change.consumed=true;result=retireLocked();
            // Clear durable secondary state and retire all pending grants before any native primary field changes.
            NiagramRestrictedAccess.invalidateStateLocked();
            if(result)mutation.run();
        }}
        notifyModeChanged();return result;
    }
    private static void notifyModeChanged(){
        // AndroidUtilities always posts: callers may themselves be inside an outer native Access transaction.
        AndroidUtilities.runOnUIThread(()->NiagramRestrictedBackground.onModeChanged());
    }
    /** Ordinary persistence while primary is absent is not a new security transition. */
    public static void onPrimaryMissingSave() {
        if(ApplicationLoader.applicationContext==null)return;
        synchronized(NiagramRestrictedAccess.class){synchronized(WRITE_LOCK){
            // Real primary changes/reset use the force-retirement paths below.
            // Read/storage failure and any surviving secondary state still fail closed.
            if(!SharedConfig.passcodeHash.isEmpty()
                    ||!storageFailed&&!hasRecord()&&!enabledRecord())return;
            retireLocked();NiagramRestrictedAccess.invalidateStateLocked();
        }}
        notifyModeChanged();
    }
    /** Called only when native primary app-lock is being disabled/cleared. */
    public static void onPrimaryDisabled() {
        if(ApplicationLoader.applicationContext==null)return;
        synchronized(NiagramRestrictedAccess.class){synchronized(WRITE_LOCK){
            retireLocked();NiagramRestrictedAccess.invalidateStateLocked();
        }}
        notifyModeChanged();
    }
}
