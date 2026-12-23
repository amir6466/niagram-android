package org.telegram.messenger;

import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AtomicFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/** Separate local account admission and panic credentials; never a native app-unlock verifier. */
public final class NiagramXfPasscodes {
    private static final int MAGIC = 0x4e585031, VERSION = 1, ACCOUNT = 1, PANIC = 2, MAX_RECORD_BYTES = 8192;
    private static final long GRANT_LIFETIME = 60000;
    private static final HashMap<Integer, Unlocked> unlocked = new HashMap<>();
    private static final HashMap<Integer, Presentation> presentation = new HashMap<>();
    private static final java.util.Set<PresentationLease> presentationLeases = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<PresentationLease, Boolean>());
    public static final class PresentationLease implements AutoCloseable {
        private boolean resumed;
        private PresentationLease() {}
        public void setResumed(boolean value) { synchronized (NiagramRestrictedAccess.class) { if (presentationLeases.contains(this)) resumed = value; } }
        @Override public void close() { synchronized (NiagramRestrictedAccess.class) { presentationLeases.remove(this); } }
    }
    public static boolean accountAuthenticationForeground() {
        synchronized (NiagramRestrictedAccess.class) {
            if (!ApplicationLoader.mainInterfacePaused) return true;
            for (PresentationLease lease : presentationLeases) if (lease.resumed) return true;
            return false;
        }
    }
    public static boolean accountAdmissionPresentation() {
        synchronized (NiagramRestrictedAccess.class) { return !presentationLeases.isEmpty(); }
    }
    private static boolean resumedAccountPresentation() {
        synchronized (NiagramRestrictedAccess.class) {
            for (PresentationLease lease : presentationLeases) if (lease.resumed) return true;
            return false;
        }
    }
    public static PresentationLease holdPresentation(Target target) {
        synchronized (NiagramRestrictedAccess.class) {
            if (target == null || !target.fresh() || !needsCode(target.account)
                    || ApplicationLoader.applicationContext == null || !validSlot(UserConfig.selectedAccount)
                    || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter
                    || !NiagramRestrictedAccess.nativeFullUiRole()) return null;
            PresentationLease lease = new PresentationLease(); presentationLeases.add(lease); return lease;
        }
    }
    public static boolean fullPresentationAllowed() {
        synchronized (NiagramRestrictedAccess.class) { return continuationCurrent() && presentationLeases.isEmpty() && !needsCode(UserConfig.selectedAccount); }
    }
    private static final ThreadLocal<Continuation> continuation = new ThreadLocal<>();
    /** A one-shot identity fence, not a native unlock/primary proof. Arbitrary plugin callbacks run outside the access monitor. */
    public static final class Continuation {
        private final int source, login;
        private final long owner, epoch, generation, admission;
        private final boolean active, allowTarget;
        private final Target[] admittedAccounts;
        private final String binding;
        private final Target target;
        private final AtomicBoolean consumed = new AtomicBoolean();
        private Continuation(Target target, boolean allowTarget) {
            source = UserConfig.selectedAccount; UserConfig user = UserConfig.getInstance(source);
            owner = user.getClientUserId(); login = user.loginTime; active = user.isClientActivated();
            epoch = NiagramRestrictedAccess.epoch(); generation = lockGeneration; binding = NiagramRestrictedUnlockStore.primaryBinding();
            this.target = target; this.allowTarget = allowTarget; admission = admissionGeneration(target.account);
            admittedAccounts = new Target[UserConfig.MAX_ACCOUNT_COUNT];
            if (allowTarget) for (int account = 0; account < admittedAccounts.length; account++) {
                Target candidate = Target.capture(account); if (candidate != null && !needsCode(account)) admittedAccounts[account] = candidate;
            }
        }
        private boolean current() {
            int selected = UserConfig.selectedAccount; UserConfig user = UserConfig.getInstance(source);
            Target destination = selected >= 0 && selected < admittedAccounts.length ? admittedAccounts[selected] : null;
            return (selected == source || allowTarget && destination != null && destination.fresh() && !needsCode(selected))
                    && owner == user.getClientUserId() && login == user.loginTime && active == user.isClientActivated()
                    && epoch == NiagramRestrictedAccess.epoch() && generation == lockGeneration
                    && admission == admissionGeneration(target.account) && binding.equals(NiagramRestrictedUnlockStore.primaryBinding())
                    && target.fresh() && !needsCode(source) && (!allowTarget || !needsCode(target.account))
                    && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter && NiagramRestrictedAccess.nativeFullUiRole();
        }
        public boolean publish(Runnable action) {
            if (action == null || Looper.myLooper() != Looper.getMainLooper() || !consumed.compareAndSet(false, true)) return false;
            Continuation old = continuation.get();
            synchronized (NiagramRestrictedAccess.class) { if (!current() || old != null && !old.current()) return false; }
            continuation.set(this);
            try { if (!continuationCurrent()) return false; action.run(); return continuationCurrent(); }
            finally { if (old == null) continuation.remove(); else continuation.set(old); }
        }
    }
    public static Continuation captureAccountContinuation(Target target, boolean admitted) {
        synchronized (NiagramRestrictedAccess.class) {
            if (target == null || !target.fresh() || needsCode(UserConfig.selectedAccount) || admitted && needsCode(target.account)
                    || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter || !NiagramRestrictedAccess.nativeFullUiRole()) return null;
            return new Continuation(target, admitted);
        }
    }
    public static boolean continuationCurrent() {
        synchronized (NiagramRestrictedAccess.class) { Continuation value = continuation.get(); return value == null || value.current(); }
    }
    private static final class Presentation {
        final Target target; final String binding; final byte[] signature; final boolean configured;
        Presentation(Target target, String binding, byte[] signature, boolean configured) {
            this.target = target; this.binding = binding; this.signature = signature; this.configured = configured;
        }
        boolean same(Target now, String primary) {
            return target.owner == now.owner && target.login == now.login && binding.equals(primary);
        }
    }
    private static final HashMap<Integer, Long> admissionGeneration = new HashMap<>();
    private static long admissionGeneration(int account) { synchronized (NiagramRestrictedAccess.class) { Long value = admissionGeneration.get(account); return value == null ? 0 : value; } }
    /** Cancel only this target's pending proof; an admitted source account remains admitted. */
    public static void cancelAccountAdmission(Target target) {
        synchronized (NiagramRestrictedAccess.class) {
            if (target == null || !target.fresh()) return;
            admissionGeneration.put(target.account, admissionGeneration(target.account) + 1); unlocked.remove(target.account);
        }
    }
    private static long lockGeneration;
    private static final AtomicBoolean panicRunning = new AtomicBoolean();

    public enum Status { OK, WRONG, RETRY, DENIED, NOT_CONFIGURED, UNSUPPORTED, FAILED, COLLISION }
    public interface Callback { void done(Status status); }
    public interface AccountCallback { void done(Status status, AccountGrant grant, long retryMillis); }
    public interface PanicCallback { void done(PanicPlan plan); }

    public static final class Target {
        public final int account, login;
        public final long owner;
        Target(int account, long owner, int login) {
            if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT || owner <= 0 || login < 0) throw new IllegalArgumentException("Account identity");
            this.account = account; this.owner = owner; this.login = login;
        }
        public static Target capture(int account) {
            synchronized (NiagramRestrictedAccess.class) {
                if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) return null;
                UserConfig user = UserConfig.getInstance(account);
                return user.isClientActivated() && user.getClientUserId() > 0
                        ? new Target(account, user.getClientUserId(), user.loginTime) : null;
            }
        }
        boolean fresh() {
            UserConfig user = UserConfig.getInstance(account);
            return user.isClientActivated() && user.getClientUserId() == owner && user.loginTime == login;
        }
    }

    private static final class Actor {
        final int account, login;
        final long owner, epoch;
        final boolean active;
        final String binding;
        Actor() {
            account = UserConfig.selectedAccount;
            UserConfig user = UserConfig.getInstance(account);
            owner = user.getClientUserId(); login = user.loginTime; active = user.isClientActivated();
            epoch = NiagramRestrictedAccess.epoch(); binding = NiagramRestrictedUnlockStore.primaryBinding();
        }
        boolean sameIdentity() {
            if (account != UserConfig.selectedAccount || epoch != NiagramRestrictedAccess.epoch()
                    || !binding.equals(NiagramRestrictedUnlockStore.primaryBinding())) return false;
            UserConfig user = UserConfig.getInstance(account);
            return owner == user.getClientUserId() && login == user.loginTime && active == user.isClientActivated();
        }
    }

    public static final class AccountGrant {
        public final Target target;
        private final Actor actor;
        private final byte[] signature;
        private final long admission, generation, issued = SystemClock.elapsedRealtime();
        private final AtomicBoolean consumed = new AtomicBoolean();
        private AccountGrant(Target target, Actor actor, byte[] signature, long generation) {
            this.target = target; this.actor = actor; this.signature = signature.clone(); this.generation = generation; this.admission = admissionGeneration(target.account);
        }
    }

    public static final class PanicPlan {
        private final Actor actor;
        private final List<Target> targets;
        private final byte[] signature;
        private final long generation, issued = SystemClock.elapsedRealtime();
        private final AtomicBoolean consumed = new AtomicBoolean();
        private PanicPlan(Actor actor, Record record, long generation) throws Exception {
            this.actor = actor; targets = record.targets; signature = signature(record); this.generation = generation;
        }
    }

    private static final class Unlocked {
        final Target target; final String binding; final long generation; final byte[] signature;
        Unlocked(Target target, String binding, long generation, byte[] signature) {
            this.target = target; this.binding = binding; this.generation = generation; this.signature = signature.clone();
        }
    }

    static final class Record {
        final int kind, tries;
        final String binding;
        final NiagramRestrictedKdf.Record verifier;
        final List<Target> targets;
        final boolean hidden;
        final long retryMillis, uptime;
        Record(int kind, String binding, NiagramRestrictedKdf.Record verifier, List<Target> targets,
               boolean hidden, int tries, long retryMillis, long uptime) {
            if ((kind != ACCOUNT && kind != PANIC) || binding == null || binding.length() < 1 || binding.length() > 256
                    || verifier == null || targets == null || targets.isEmpty() || targets.size() > UserConfig.MAX_ACCOUNT_COUNT
                    || kind == ACCOUNT && targets.size() != 1 || tries < 0 || tries > 20 || retryMillis < 0 || retryMillis > 30000 || uptime < 0)
                throw new IllegalArgumentException("Passcode record");
            Set<Integer> slots = new HashSet<>();
            for (Target target : targets) if (target == null || !slots.add(target.account)) throw new IllegalArgumentException("Duplicate account");
            this.kind = kind; this.binding = binding; this.verifier = verifier;
            this.targets = Collections.unmodifiableList(new ArrayList<>(targets)); this.hidden = hidden;
            this.tries = tries; this.retryMillis = retryMillis; this.uptime = uptime;
        }
        Record retry(int attempts, long millis, long now) {
            return new Record(kind, binding, verifier, targets, hidden, attempts, millis, now);
        }
    }

    private NiagramXfPasscodes() {}

    public static boolean supported() { return Build.VERSION.SDK_INT >= 26; }

    private static boolean validSlot(int account) { return account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT; }
    private static boolean appUi() {
        return ApplicationLoader.applicationContext != null && validSlot(UserConfig.selectedAccount)
                && accountAuthenticationForeground() && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && !SharedConfig.passcodeHash.isEmpty() && NiagramRestrictedAccess.nativeFullUiRole()
                && !NiagramConfig.accountOff(UserConfig.selectedAccount);
    }
    /** Account Off disables transport; a resumed opaque account-PIN surface may still admit that local account. */
    private static boolean admissionUi() {
        return appUi() || ApplicationLoader.applicationContext != null && validSlot(UserConfig.selectedAccount)
                && resumedAccountPresentation() && accountAuthenticationForeground() && !SharedConfig.appLocked
                && !SharedConfig.isWaitingForPasscodeEnter && !SharedConfig.passcodeHash.isEmpty()
                && NiagramRestrictedAccess.nativeFullUiRole();
    }
    private static boolean configAllowed(NiagramAppUnlockVerifier.Grant primary) {
        return appUi() && NiagramRestrictedAccess.validConfirmation(primary);
    }
    private static boolean primaryMatches(Record record) {
        return !SharedConfig.passcodeHash.isEmpty() && record.binding.equals(NiagramRestrictedUnlockStore.primaryBinding());
    }
    private static boolean applies(Record record, Target target) {
        return record != null && target != null && record.kind == ACCOUNT && primaryMatches(record) && record.targets.get(0).account == target.account
                && record.targets.get(0).owner == target.owner && record.targets.get(0).login == target.login;
    }
    private static AtomicFile file(int account) {
        if (account != -1 && !validSlot(account)) throw new IllegalArgumentException("Account slot");
        File directory = new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(), "niagram-xf-passcodes107");
        return new AtomicFile(new File(directory, account == -1 ? "panic.bin" : "account-" + account + ".bin"));
    }
    private static boolean exists(AtomicFile file) {
        return file.getBaseFile().exists() || new File(file.getBaseFile().getPath() + ".bak").exists();
    }
    static byte[] encode(Record record) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(MAGIC); out.writeInt(VERSION); out.writeInt(record.kind); out.writeUTF(record.binding);
        out.writeInt(record.verifier.version); out.writeInt(record.verifier.iterations);
        out.write(record.verifier.salt()); out.write(record.verifier.hash()); out.writeBoolean(record.hidden);
        out.writeInt(record.tries); out.writeLong(record.retryMillis); out.writeLong(record.uptime); out.writeInt(record.targets.size());
        for (Target target : record.targets) { out.writeInt(target.account); out.writeLong(target.owner); out.writeInt(target.login); }
        out.flush(); byte[] result = bytes.toByteArray();
        if (result.length > MAX_RECORD_BYTES) throw new IOException("Passcode record size");
        return result;
    }
    static Record decode(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_RECORD_BYTES) throw new IOException("Passcode record size");
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
        if (in.readInt() != MAGIC || in.readInt() != VERSION) throw new IOException("Passcode record version");
        int kind = in.readInt(); String binding = in.readUTF(); int kdfVersion = in.readInt(), iterations = in.readInt();
        byte[] salt = new byte[32], hash = new byte[32]; in.readFully(salt); in.readFully(hash);
        boolean hidden = in.readBoolean(); int tries = in.readInt(); long retry = in.readLong(), uptime = in.readLong();
        int count = in.readInt(); if (count < 1 || count > UserConfig.MAX_ACCOUNT_COUNT) throw new IOException("Passcode target count");
        ArrayList<Target> targets = new ArrayList<>();
        try {
            for (int i = 0; i < count; i++) targets.add(new Target(in.readInt(), in.readLong(), in.readInt()));
            if (in.available() != 0) throw new IOException("Trailing passcode record");
            return new Record(kind, binding, new NiagramRestrictedKdf.Record(kdfVersion, iterations, salt, hash), targets, hidden, tries, retry, uptime);
        } catch (IllegalArgumentException invalid) { throw new IOException("Invalid passcode record", invalid); }
    }
    private static byte[] raw(AtomicFile file) throws IOException {
        try (FileInputStream in = file.openRead(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[1024]; int count;
            while ((count = in.read(chunk)) >= 0) {
                if (count == 0) continue;
                if (out.size() + count > MAX_RECORD_BYTES) throw new IOException("Passcode record size");
                out.write(chunk, 0, count);
            }
            return out.toByteArray();
        }
    }
    private static Record read(int account) throws IOException {
        AtomicFile f = file(account); return exists(f) ? decode(raw(f)) : null;
    }
    private static void write(int account, Record record) throws IOException {
        AtomicFile f = file(account); File directory = f.getBaseFile().getParentFile();
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Passcode storage unavailable");
        byte[] data = encode(record); FileOutputStream out = null;
        try { out = f.startWrite(); out.write(data); f.finishWrite(out); out = null; }
        finally { if (out != null) f.failWrite(out); }
        if (!MessageDigest.isEqual(data, raw(f))) throw new IOException("Passcode storage verification");
        presentation.remove(account);
    }
    private static byte[] signature(Record record) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(encode(record.retry(0, 0, 0)));
    }
    private static boolean freshAge(long issued) {
        long age = SystemClock.elapsedRealtime() - issued; return age >= 0 && age <= GRANT_LIFETIME;
    }
    private static boolean pinShape(char[] code) {
        if (code == null || code.length < 4 || code.length > 128) return false;
        if (SharedConfig.passcodeType == SharedConfig.PASSCODE_TYPE_PIN) {
            if (code.length != 4) return false;
            for (char ch : code) if (ch < '0' || ch > '9') return false;
        }
        return true;
    }
    private static void complete(Actor actor, Callback callback, Status status) {
        AndroidUtilities.runOnUIThread(() -> callback.done(actor.sameIdentity() && appUi() ? status : Status.DENIED));
    }

    private static boolean presentationProcessStarted;
    /** First UI entry in a process; Activity recreation does not discard an already-admitted account. */
    public static void beginPresentationProcess() {
        synchronized (NiagramRestrictedAccess.class) {
            if (presentationProcessStarted) return;
            presentationProcessStarted = true; lockAll();
        }
    }
    /** Call at actual app-lock presentation and cold start, not at a primary-confirmation dialog. */
    public static void lockAll() {
        synchronized (NiagramRestrictedAccess.class) { lockGeneration++; unlocked.clear(); presentation.clear(); }
    }

    /** Cached per owner/login/primary binding; native FULL presentation checks never perform repeated disk I/O. */
    public static boolean needsCode(int account) {
        synchronized (NiagramRestrictedAccess.class) {
            if (ApplicationLoader.applicationContext == null || SharedConfig.passcodeHash.isEmpty()) return false;
            Target target = Target.capture(account); if (target == null) return false;
            String binding = NiagramRestrictedUnlockStore.primaryBinding();
            Presentation state = presentation.get(account);
            if (state == null || !state.same(target, binding)) {
                try {
                    Record record = read(account); boolean configured = applies(record, target);
                    state = new Presentation(target, binding, configured ? signature(record) : null, configured);
                } catch (Exception invalid) { state = new Presentation(target, binding, null, true); }
                presentation.put(account, state);
            }
            if (!state.configured) return false;
            Unlocked accepted = unlocked.get(account);
            return state.signature == null || accepted == null || accepted.generation != lockGeneration
                    || !accepted.target.fresh() || !accepted.binding.equals(binding)
                    || !MessageDigest.isEqual(accepted.signature, state.signature);
        }
    }
    public static boolean hiddenFromSelector(int account) {
        if (account == UserConfig.selectedAccount || !needsCode(account)) return false;
        synchronized (NiagramRestrictedAccess.class) {
            try { Record record = read(account); return applies(record, Target.capture(account)) && record.hidden; }
            catch (Exception invalid) { return false; }
        }
    }
    public static boolean accountHidden(NiagramAppUnlockVerifier.Grant primary, Target target) {
        synchronized (NiagramRestrictedAccess.class) {
            if (!configAllowed(primary) || target == null || !target.fresh()) return false;
            try { Record record = read(target.account); return applies(record, target) && record.hidden; }
            catch (Exception invalid) { return false; }
        }
    }

    public static void configureAccount(NiagramAppUnlockVerifier.Grant primary, Target target, char[] credential, boolean hidden, Callback callback) {
        if (credential == null || callback == null) throw new IllegalArgumentException();
        final char[] copy = credential.clone(); final Actor actor;
        synchronized (NiagramRestrictedAccess.class) {
            if (!supported() || !configAllowed(primary) || target == null || !target.fresh()) {
                Arrays.fill(copy, '\0'); AndroidUtilities.runOnUIThread(() -> callback.done(supported() ? Status.DENIED : Status.UNSUPPORTED)); return;
            }
            actor = new Actor();
        }
        NiagramRestrictedUnlockStore.execute(() -> {
            Status status = Status.FAILED;
            try {
                if (!pinShape(copy)) throw new IllegalArgumentException("Credential shape");
                if (SharedConfig.checkPasscode(new String(copy)) || matchesPanicForConfiguration(copy)) status = Status.COLLISION;
                else {
                    NiagramRestrictedKdf.Record verifier = NiagramRestrictedKdf.create(copy);
                    synchronized (NiagramRestrictedAccess.class) {
                        if (!actor.sameIdentity() || !configAllowed(primary) || !target.fresh()
                                || !NiagramRestrictedAccess.consumeConfirmation(primary)) status = Status.DENIED;
                        else {
                            write(target.account, new Record(ACCOUNT, actor.binding, verifier, Collections.singletonList(target), hidden, 0, 0, 0));
                            lockGeneration++; unlocked.clear(); status = Status.OK;
                        }
                    }
                }
            } catch (Exception invalid) { status = Status.FAILED; }
            finally { Arrays.fill(copy, '\0'); }
            complete(actor, callback, status);
        });
    }
    public static void clearAccount(NiagramAppUnlockVerifier.Grant primary, Target target, Callback callback) {
        if (callback == null) throw new IllegalArgumentException();
        final Actor actor;
        synchronized (NiagramRestrictedAccess.class) {
            if (!configAllowed(primary) || target == null || !target.fresh()) { AndroidUtilities.runOnUIThread(() -> callback.done(Status.DENIED)); return; }
            actor = new Actor();
        }
        NiagramRestrictedUnlockStore.execute(() -> {
            Status status = Status.FAILED;
            try { synchronized (NiagramRestrictedAccess.class) {
                if (!actor.sameIdentity() || !configAllowed(primary) || !target.fresh() || !NiagramRestrictedAccess.consumeConfirmation(primary)) status = Status.DENIED;
                else { AtomicFile f = file(target.account); f.delete(); presentation.remove(target.account); lockGeneration++; unlocked.clear(); status = exists(f) ? Status.FAILED : Status.OK; }
            } } catch (Exception invalid) { /* Storage failure must not change other account credentials. */ }
            complete(actor, callback, status);
        });
    }

    public static void verifyAccount(Target target, char[] credential, AccountCallback callback) {
        if (credential == null || callback == null) throw new IllegalArgumentException();
        final char[] copy = credential.clone(); final Actor actor; final long generation, admission;
        synchronized (NiagramRestrictedAccess.class) {
            if (!supported() || !admissionUi() || target == null || !target.fresh()) {
                Arrays.fill(copy, '\0'); AndroidUtilities.runOnUIThread(() -> callback.done(supported() ? Status.DENIED : Status.UNSUPPORTED, null, 0)); return;
            }
            actor = new Actor(); generation = lockGeneration; admission = admissionGeneration(target.account);
        }
        NiagramRestrictedUnlockStore.execute(() -> {
            Status status = Status.FAILED; AccountGrant grant = null; long delay = 0;
            try {
                Record record;
                synchronized (NiagramRestrictedAccess.class) { record = read(target.account); }
                if (!applies(record, target)) status = Status.NOT_CONFIGURED;
                else {
                    delay = NiagramPasscodeCodec.remaining(record.retryMillis, record.uptime, SystemClock.elapsedRealtime());
                    if (delay > 0) status = Status.RETRY;
                    else {
                        boolean correct = NiagramRestrictedKdf.verify(copy, record.verifier);
                        synchronized (NiagramRestrictedAccess.class) {
                            Record current = read(target.account);
                            if (!actor.sameIdentity() || !admissionUi() || generation != lockGeneration || admission != admissionGeneration(target.account) || !target.fresh()
                                    || !applies(current, target) || !MessageDigest.isEqual(signature(record), signature(current))) status = Status.DENIED;
                            else if (correct) {
                                write(target.account, current.retry(0, 0, 0));
                                grant = new AccountGrant(target, actor, signature(current), generation); status = Status.OK;
                            } else {
                                int tries = Math.min(20, current.tries + 1); delay = NiagramPasscodeCodec.retryDelay(tries);
                                write(target.account, current.retry(tries, delay, SystemClock.elapsedRealtime())); status = Status.WRONG;
                            }
                        }
                    }
                }
            } catch (Exception invalid) { status = Status.FAILED; }
            finally { Arrays.fill(copy, '\0'); }
            final Status outcome = status; final AccountGrant verified = grant; final long remaining = delay;
            AndroidUtilities.runOnUIThread(() -> {
                boolean fresh = actor.sameIdentity() && admissionUi() && generation == lockGeneration && admission == admissionGeneration(target.account) && target.fresh();
                callback.done(fresh ? outcome : Status.DENIED, fresh ? verified : null, fresh ? remaining : 0);
            });
        });
    }
    public static boolean consumeAccountGrant(AccountGrant grant) {
        synchronized (NiagramRestrictedAccess.class) {
            if (grant == null || grant.consumed.get() || !freshAge(grant.issued) || grant.generation != lockGeneration
                    || grant.admission != admissionGeneration(grant.target.account) || !grant.actor.sameIdentity() || !admissionUi() || !grant.target.fresh()) return false;
            try {
                Record record = read(grant.target.account);
                if (!applies(record, grant.target) || !MessageDigest.isEqual(grant.signature, signature(record))
                        || !grant.consumed.compareAndSet(false, true)) return false;
                unlocked.put(grant.target.account, new Unlocked(grant.target, record.binding, lockGeneration, grant.signature));
                return true;
            } catch (Exception invalid) { return false; }
        }
    }

    public static boolean hasPanicCodeForConfiguration() {
        if (!supported() || ApplicationLoader.applicationContext == null) return false;
        synchronized (NiagramRestrictedAccess.class) {
            try { Record record = read(-1); return record != null && record.kind == PANIC && primaryMatches(record); }
            catch (Exception invalid) { return true; }
        }
    }
    /** Worker-only collision check for existing secondary/hidden credential editors. */
    public static boolean matchesPanicForConfiguration(char[] code) {
        if (!supported() || code == null) return false;
        try { Record record; synchronized (NiagramRestrictedAccess.class) { record = read(-1); }
            return record != null && record.kind == PANIC && primaryMatches(record) && NiagramRestrictedKdf.verify(code, record.verifier);
        } catch (Exception invalid) { return false; }
    }

    public static void configurePanic(NiagramAppUnlockVerifier.Grant primary, List<Target> selected, char[] credential, boolean dangerousConfigurationConfirmed, Callback callback) {
        if (credential == null || selected == null || callback == null) throw new IllegalArgumentException();
        final char[] copy = credential.clone(); final ArrayList<Target> targets = new ArrayList<>(selected); final Actor actor;
        synchronized (NiagramRestrictedAccess.class) {
            Set<Integer> slots = new HashSet<>(); boolean fresh = true;
            for (Target target : targets) fresh &= target != null && target.fresh() && slots.add(target.account);
            if (!supported() || !dangerousConfigurationConfirmed || !configAllowed(primary) || targets.isEmpty() || targets.size() > UserConfig.MAX_ACCOUNT_COUNT || !fresh) {
                Arrays.fill(copy, '\0'); AndroidUtilities.runOnUIThread(() -> callback.done(supported() ? Status.DENIED : Status.UNSUPPORTED)); return;
            }
            actor = new Actor();
        }
        NiagramRestrictedUnlockStore.execute(() -> {
            Status status = Status.FAILED;
            try {
                if (!pinShape(copy)) throw new IllegalArgumentException("Credential shape");
                boolean collision = SharedConfig.checkPasscode(new String(copy));
                NiagramHiddenPasscode.load();
                collision |= NiagramPasscodeCodec.matches(new String(copy), NiagramHiddenPasscode.salt, NiagramHiddenPasscode.hash);
                NiagramRestrictedUnlockStore.Profile secondary = NiagramRestrictedUnlockStore.load();
                if (secondary != null && secondary.primaryBinding.equals(actor.binding)) collision |= NiagramRestrictedKdf.verify(copy, secondary.verifier);
                for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT && !collision; account++) {
                    Target target = Target.capture(account); Record record; synchronized (NiagramRestrictedAccess.class) { record = read(account); }
                    if (target != null && applies(record, target)) collision = NiagramRestrictedKdf.verify(copy, record.verifier);
                }
                if (collision) status = Status.COLLISION;
                else {
                    NiagramRestrictedKdf.Record verifier = NiagramRestrictedKdf.create(copy);
                    synchronized (NiagramRestrictedAccess.class) {
                        boolean fresh = actor.sameIdentity() && configAllowed(primary);
                        for (Target target : targets) fresh &= target != null && target.fresh();
                        if (!fresh || !NiagramRestrictedAccess.consumeConfirmation(primary)) status = Status.DENIED;
                        else { write(-1, new Record(PANIC, actor.binding, verifier, targets, false, 0, 0, 0)); panicRunning.set(false); status = Status.OK; }
                    }
                }
            } catch (Exception invalid) { status = Status.FAILED; }
            finally { Arrays.fill(copy, '\0'); }
            complete(actor, callback, status);
        });
    }
    public static void clearPanic(NiagramAppUnlockVerifier.Grant primary, boolean dangerousConfigurationConfirmed, Callback callback) {
        if (callback == null) throw new IllegalArgumentException();
        final Actor actor;
        synchronized (NiagramRestrictedAccess.class) {
            if (!dangerousConfigurationConfirmed || !configAllowed(primary)) { AndroidUtilities.runOnUIThread(() -> callback.done(Status.DENIED)); return; }
            actor = new Actor();
        }
        NiagramRestrictedUnlockStore.execute(() -> {
            Status status = Status.FAILED;
            try { synchronized (NiagramRestrictedAccess.class) {
                if (!actor.sameIdentity() || !configAllowed(primary) || !NiagramRestrictedAccess.consumeConfirmation(primary)) status = Status.DENIED;
                else { AtomicFile f = file(-1); f.delete(); status = exists(f) ? Status.FAILED : Status.OK; }
            } } catch (Exception invalid) { /* Keep the UI fail-closed if local credential deletion fails. */ }
            complete(actor, callback, status);
        });
    }
    public static List<Target> panicTargets(NiagramAppUnlockVerifier.Grant primary) {
        synchronized (NiagramRestrictedAccess.class) {
            if (!configAllowed(primary)) return Collections.emptyList();
            try { Record r = read(-1); return r != null && r.kind == PANIC && primaryMatches(r) ? r.targets : Collections.emptyList(); }
            catch (Exception invalid) { return Collections.emptyList(); }
        }
    }
    private static boolean appLockSurface() {
        return ApplicationLoader.applicationContext != null && !ApplicationLoader.mainInterfacePaused && validSlot(UserConfig.selectedAccount)
                && !SharedConfig.passcodeHash.isEmpty() && (SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter);
    }
    /** Fallback only after a native app-lock verifier rejects; never called for hidden/primary-confirm views. */
    public static void verifyPanic(char[] credential, PanicCallback callback) {
        if (credential == null || callback == null) throw new IllegalArgumentException();
        final char[] copy = credential.clone(); final Actor actor; final long generation;
        synchronized (NiagramRestrictedAccess.class) {
            if (!supported() || !appLockSurface() || panicRunning.get()) { Arrays.fill(copy, '\0'); AndroidUtilities.runOnUIThread(() -> callback.done(null)); return; }
            actor = new Actor(); generation = lockGeneration;
        }
        NiagramRestrictedUnlockStore.execute(() -> {
            PanicPlan plan = null;
            try {
                Record record; synchronized (NiagramRestrictedAccess.class) { record = read(-1); }
                if (record != null && record.kind == PANIC && primaryMatches(record) && NiagramRestrictedKdf.verify(copy, record.verifier)) {
                    synchronized (NiagramRestrictedAccess.class) {
                        Record current = read(-1);
                        if (actor.sameIdentity() && appLockSurface() && generation == lockGeneration && current != null
                                && MessageDigest.isEqual(signature(record), signature(current))) plan = new PanicPlan(actor, record, generation);
                    }
                }
            } catch (Exception invalid) { /* Invalid emergency configuration never triggers account mutation. */ }
            finally { Arrays.fill(copy, '\0'); }
            final PanicPlan verified = plan;
            AndroidUtilities.runOnUIThread(() -> callback.done(actor.sameIdentity() && appLockSurface() && generation == lockGeneration ? verified : null));
        });
    }
    interface Logout { void logout(int account); }
    public static boolean executePanic(PanicPlan plan) {
        return executePanic(plan, account -> MessagesController.getInstance(account).performLogout(1));
    }
    static boolean executePanic(PanicPlan plan, Logout dispatcher) {
        if (Looper.myLooper() != Looper.getMainLooper() || dispatcher == null) return false;
        final List<Target> targets;
        synchronized (NiagramRestrictedAccess.class) {
            if (plan == null || !freshAge(plan.issued) || plan.generation != lockGeneration || !plan.actor.sameIdentity()
                    || !appLockSurface() || plan.consumed.get() || panicRunning.get()) return false;
            try { Record current = read(-1); if (current == null || !primaryMatches(current)
                    || !MessageDigest.isEqual(plan.signature, signature(current))) return false;
            } catch (Exception invalid) { return false; }
            if (!plan.consumed.compareAndSet(false, true) || !panicRunning.compareAndSet(false, true)) return false;
            targets = plan.targets; lockGeneration++; unlocked.clear();
        }
        // Native logout changes selection/epoch itself; recheck each target's owner, not the consumed source session.
        for (Target target : targets) {
            try { if (target.fresh()) dispatcher.logout(target.account); }
            catch (Exception ignored) { /* A failed native dispatch must not prevent the other selected accounts. */ }
        }
        return true;
    }
}
