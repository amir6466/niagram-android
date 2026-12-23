package org.telegram.messenger;

import java.util.ArrayList;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import android.os.SystemClock;
import android.os.Looper;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

/** Explicit, sequential file import. Construction and preview never send an RPC. */
public final class NiagramContactFileImport {
    // Same maximum as ContactsController's native phone-contact import, without
    // its parallel dispatch, Android phonebook scan, or automatic retry path.
    public static final int CHUNK_SIZE = 500;
    public enum Stop { READY, RUNNING, COMPLETE, CANCELLED, STALE, CONTACTS_NOT_READY, ERROR, RETRY_UNKNOWN, MALFORMED }
    public interface Listener { void changed(Summary summary); }
    interface Reply { void done(TLObject response, TLRPC.TL_error error); }
    interface Host {
        boolean valid();
        ContactsSnapshot existing(); // null means canonical contact data is not ready
        int send(TLRPC.TL_contacts_importContacts request, BooleanSupplier guard, Reply reply);
        int resolve(TLRPC.TL_contacts_resolvePhone request,BooleanSupplier guard,Reply reply);
        long resolveDelayMillis();
        void later(Runnable task,long delayMillis);
        void cancel(int requestId);
        default void retire(TLObject request) {}
        void accept(ArrayList<TLRPC.TL_contact> contacts, ArrayList<TLRPC.User> users);
        void post(Runnable task);
        default void read(Runnable task) { task.run(); }
    }
    static final class ContactsSnapshot {
        final Set<String> phones;final Set<Long> ids;final boolean unknownPhones;
        ContactsSnapshot(Set<String> phones,Set<Long> ids,boolean unknownPhones){this.phones=phones;this.ids=ids;this.unknownPhones=unknownPhones;}
    }
    /** One original account/login/primary-unlock lease, shared with parse/preview. */
    public static final class Scope {
        public final int account;
        private final NiagramRestrictedAccess.Token token;
        private Scope(int account, NiagramRestrictedAccess.Token token) { this.account=account;this.token=token; }
        public boolean current() {
            synchronized (NiagramRestrictedAccess.class) {
                return canOpen(account) && NiagramRestrictedAccess.current(token);
            }
        }
    }
    public static boolean canOpen(int account) {
        if (account<0 || account>=UserConfig.MAX_ACCOUNT_COUNT || UserConfig.selectedAccount!=account
                || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter || NiagramConfig.accountOff(account)
                || NiagramRestrictedAccess.mode(account)!=NiagramRestrictedAccess.Mode.FULL) return false;
        UserConfig user=UserConfig.getInstance(account);
        return user.isClientActivated() && user.getClientUserId()>0;
    }
    public static Scope capture(int account) {
        synchronized (NiagramRestrictedAccess.class) {
            return canOpen(account) ? new Scope(account,NiagramRestrictedAccess.capture(account)) : null;
        }
    }
    public static final class Summary {
        public final int valid, invalid, duplicates, existing, checked, submitted, imported, unavailable, retryUnknown, remaining;
        public final Stop stop;
        public final String errorText;
        private Summary(NiagramContactFileImport run) {
            valid=run.entries.size();invalid=run.invalid;duplicates=run.duplicates;existing=run.existing;
            checked=run.checked;submitted=run.submitted;imported=run.imported;unavailable=run.unavailable;retryUnknown=run.unknown;
            remaining=Math.max(0,valid-existing-imported-unavailable-retryUnknown);stop=run.stop;
            errorText=run.lastError;
        }
    }
    private static final class Batch {
        final HashMap<Long,NiagramContactFileParser.Entry> ids=new HashMap<>();
        final TLRPC.TL_contacts_importContacts request=new TLRPC.TL_contacts_importContacts();
        final HashMap<Long,Long> resolved=new HashMap<>();
        volatile TLObject activeRequest;
        int requestId;
    }
    private final Host host;
    private final Listener listener;
    private final List<NiagramContactFileParser.Entry> entries;
    private final int invalid,duplicates;
    private int cursor,existing,checked,submitted,imported,unavailable,unknown;
    private long nextId=1;
    private boolean started;
    private volatile boolean active=true;
    private volatile Batch inFlight;
    private Stop stop=Stop.READY;
    private String lastError="";
    private boolean directBatchImport=true;
    public void setDirectBatchImport(boolean directBatch) { this.directBatchImport = directBatch; }

    public NiagramContactFileImport(Scope scope,NiagramContactFileParser.Result parsed,Listener listener) {
        this(new NativeHost(scope),parsed,listener);
    }
    NiagramContactFileImport(Host host,NiagramContactFileParser.Result parsed,Listener listener) {
        // Validated single-file ZIP archives are unpacked safely by NiagramContactFileParser.
        this.host=host;this.listener=listener;entries=parsed.entries;
        invalid=parsed.issues.size();duplicates=parsed.duplicateCount;
    }
    public Summary summary() { return new Summary(this); }
    public int previewExisting() {
        ContactsSnapshot snapshot=host.existing();if(snapshot==null)return -1;
        int count=0;for(NiagramContactFileParser.Entry entry:entries)if(snapshot.phones.contains(entry.phone))count++;return count;
    }
    public boolean previewNeedsResolve() { ContactsSnapshot snapshot=host.existing();return snapshot!=null && snapshot.unknownPhones; }
    public boolean contactsReady() { return host.existing()!=null; }
    public interface PreviewCallback { void ready(int knownExisting,boolean needsResolve); default void progress(int scanned,int total,int known){} }
    /** Capture native contacts on UI, scan staged input off UI, publish only in the original scope. */
    public void previewAsync(BooleanSupplier cancelled,PreviewCallback callback) {
        if(cancelled==null||callback==null)throw new IllegalArgumentException();
        final ContactsSnapshot snapshot=host.existing();
        if(snapshot==null){callback.ready(-1,false);return;}
        new PreviewScan(snapshot,cancelled,callback).run();
    }
    private final class PreviewScan {
        final ContactsSnapshot snapshot;final BooleanSupplier cancelled;final PreviewCallback callback;
        PreviewScan(ContactsSnapshot snapshot,BooleanSupplier cancelled,PreviewCallback callback){this.snapshot=snapshot;this.cancelled=cancelled;this.callback=callback;}
        boolean valid(){try{return !cancelled.getAsBoolean()&&host.valid();}catch(RuntimeException stale){return false;}}
        void run(){
            if(!valid())return;
            host.read(()->{
                int known=0;int total=entries.size();boolean failed=false;
                try{
                    for(int i=0;i<total;i++){
                        if(!valid())return;
                        if(snapshot.phones.contains(entries.get(i).phone))known++;
                        if((i+1)%10000==0){final int scanned=i+1,found=known;host.post(()->{if(valid())callback.progress(scanned,total,found);});}
                    }
                }catch(RuntimeException unavailable){failed=true;}
                final int finalKnown=known;final boolean error=failed;
                host.post(()->{if(!valid())return;if(error)callback.ready(-1,false);else callback.ready(finalKnown,snapshot.unknownPhones);});
            });
        }
    }

    public boolean running() { return stop==Stop.RUNNING; }
    public boolean usable() { return active && host.valid(); }
    private void emit() { if(listener!=null)listener.changed(summary()); }
    /** Must be called by the explicit preview Import action, on the UI thread. */
    public void start() {
        if(started || !active)return;
        started=true;
        if(!host.valid()){stop=Stop.STALE;active=false;emit();return;}
        stop=Stop.RUNNING;emit();next();
    }
    /** Cancels this run only. A submitted request may already have changed the server. */
    public void cancel() {
        // The final native send holds this monitor through allow+JNI. A cancel
        // that returns before that boundary wins must make its permit terminal.
        synchronized(NiagramRestrictedAccess.class) {
            if(!active)return;
            active=false;
            Batch batch=inFlight;inFlight=null;
            if(batch!=null){if(batch.activeRequest==batch.request)unknown+=batch.ids.size();if(batch.activeRequest!=null)host.retire(batch.activeRequest);if(batch.requestId!=0)host.cancel(batch.requestId);}
            if(stop==Stop.READY || stop==Stop.RUNNING)stop=Stop.CANCELLED;
        }
        emit();
    }
    private void halt(Stop reason) { stop=reason;emit(); }
    private void next() {
        if(!active || stop!=Stop.RUNNING)return;
        if(!host.valid()){active=false;halt(Stop.STALE);return;}
        final ContactsSnapshot snapshot=host.existing();
        if(snapshot==null){halt(Stop.CONTACTS_NOT_READY);return;}
        final Batch batch=new Batch();final int start=cursor;final long firstId=nextId;
        inFlight=batch;
        // The input can contain a million entries, including a million already
        // known contacts. Neither disk reads nor that scan run on the UI thread.
        host.read(()->{
            int at=start,skipped=0;long id=firstId;boolean stale=false,failed=false;
            try {
                while(at<entries.size() && batch.ids.size()<CHUNK_SIZE) {
                    if(!active || inFlight!=batch)return;
                    if(!host.valid()){stale=true;break;}
                    NiagramContactFileParser.Entry entry=entries.get(at++);
                    if(snapshot.phones.contains(entry.phone)){skipped++;continue;}
                    TLRPC.TL_inputPhoneContact contact=new TLRPC.TL_inputPhoneContact();
                    contact.client_id=id++;contact.phone=entry.phone;contact.first_name=NiagramContactFileNames.firstName(entry);contact.last_name=entry.lastName;
                    batch.ids.put(contact.client_id,entry);batch.request.contacts.add(contact);
                }
            } catch(RuntimeException unavailable) { failed=true; }
            final int consumed=at,known=skipped;final long afterId=id;final boolean invalid=stale,error=failed;
            host.post(()->{
                if(!active || inFlight!=batch || stop!=Stop.RUNNING)return;
                if(invalid || !host.valid()){inFlight=null;active=false;halt(Stop.STALE);return;}
                if(error){inFlight=null;active=false;halt(Stop.ERROR);return;}
                cursor=consumed;nextId=afterId;existing+=known;
                if(batch.ids.isEmpty()){inFlight=null;halt(Stop.COMPLETE);return;}
                prepare(batch);
            });
        });
    }
    private void prepare(Batch batch) {
        if(!active || inFlight!=batch || stop!=Stop.RUNNING)return;
        if(!host.valid()){inFlight=null;active=false;halt(Stop.STALE);return;}
        ContactsSnapshot snapshot=host.existing();
        if(snapshot==null){inFlight=null;halt(Stop.CONTACTS_NOT_READY);return;}
        for(int i=batch.request.contacts.size()-1;i>=0;i--) {
            TLRPC.TL_inputPhoneContact contact=batch.request.contacts.get(i);
            Long resolved=batch.resolved.get(contact.client_id);
            if(snapshot.phones.contains(contact.phone) || resolved!=null && snapshot.ids.contains(resolved)) {
                batch.request.contacts.remove(i);batch.ids.remove(contact.client_id);existing++;
            }
        }
        if(batch.ids.isEmpty()){inFlight=null;emit();next();return;}
        if(snapshot.unknownPhones && !directBatchImport) {
            for(TLRPC.TL_inputPhoneContact contact:batch.request.contacts)if(!batch.resolved.containsKey(contact.client_id)) {
                long clientId=contact.client_id;
                TLRPC.TL_contacts_resolvePhone request=new TLRPC.TL_contacts_resolvePhone();request.phone=contact.phone;
                batch.activeRequest=request;batch.requestId=0;emit();
                host.later(()->resolve(batch,request,clientId),host.resolveDelayMillis());return;
            }
        }
        submitted+=batch.ids.size();batch.activeRequest=batch.request;batch.requestId=0;
        if(!active || !host.valid()){inFlight=null;submitted-=batch.ids.size();active=false;halt(Stop.STALE);return;}
        int id;
        try { id=host.send(batch.request,()->active && inFlight==batch && batch.activeRequest==batch.request && host.valid() && safeBatch(batch,snapshot),
                (response,error)->host.post(()->received(batch,response,error))); }
        catch(RuntimeException failure){host.retire(batch.request);if(inFlight==batch){inFlight=null;unknown+=batch.ids.size();halt(Stop.ERROR);}return;}
        // Native callbacks are asynchronous; keeping this conditional also makes
        // a synchronous controlled transport unable to resurrect a retired batch.
        if(inFlight==batch)batch.requestId=id;
        if(id==0 && inFlight==batch){host.retire(batch.request);inFlight=null;submitted-=batch.ids.size();active=false;halt(Stop.STALE);}
        else if(inFlight==batch)emit();
    }
    private boolean safeBatch(Batch batch,ContactsSnapshot cachedSnapshot) {
        ContactsSnapshot snapshot=cachedSnapshot!=null?cachedSnapshot:host.existing();if(snapshot==null)return false;
        for(TLRPC.TL_inputPhoneContact contact:batch.request.contacts) {
            Long id=batch.resolved.get(contact.client_id);
            if(snapshot.phones.contains(contact.phone) || (!directBatchImport && snapshot.unknownPhones && id==null) || id!=null&&snapshot.ids.contains(id))return false;
        }
        return true;
    }
    private void resolve(Batch batch,TLRPC.TL_contacts_resolvePhone request,long clientId) {
        if(!active || inFlight!=batch || batch.activeRequest!=request || stop!=Stop.RUNNING)return;
        if(!host.valid()){inFlight=null;active=false;halt(Stop.STALE);return;}
        long delay=host.resolveDelayMillis();if(delay>0){host.later(()->resolve(batch,request,clientId),delay);return;}
        int id;
        try { id=host.resolve(request,()->active && inFlight==batch && batch.activeRequest==request && host.valid(),
                (response,error)->host.post(()->resolved(batch,request,clientId,response,error))); }
        catch(RuntimeException failure){host.retire(request);if(inFlight==batch){inFlight=null;halt(Stop.ERROR);}return;}
        if(inFlight==batch && batch.activeRequest==request)batch.requestId=id;
        if(id==0 && inFlight==batch){host.retire(request);inFlight=null;active=false;halt(Stop.STALE);}
    }
    private void resolved(Batch batch,TLRPC.TL_contacts_resolvePhone request,long clientId,TLObject response,TLRPC.TL_error error) {
        host.retire(request);
        if(!active || inFlight!=batch || batch.activeRequest!=request || stop!=Stop.RUNNING)return;
        batch.activeRequest=null;batch.requestId=0;
        if(!host.valid()){inFlight=null;active=false;halt(Stop.STALE);return;}
        checked++;
        if(error!=null) {
            if("PHONE_NOT_OCCUPIED".equals(error.text) || "PHONE_NUMBER_UNOCCUPIED".equals(error.text)) {
                for(int i=batch.request.contacts.size()-1;i>=0;i--)if(batch.request.contacts.get(i).client_id==clientId)batch.request.contacts.remove(i);
                batch.ids.remove(clientId);unavailable++;emit();prepare(batch);return;
            }
            inFlight=null;lastError=error.text==null?"":error.text;halt(Stop.ERROR);return;
        }
        if(!(response instanceof TLRPC.TL_contacts_resolvedPeer) || !(((TLRPC.TL_contacts_resolvedPeer)response).peer instanceof TLRPC.TL_peerUser)) {
            inFlight=null;halt(Stop.MALFORMED);return;
        }
        long userId=((TLRPC.TL_contacts_resolvedPeer)response).peer.user_id;
        if(userId<=0){inFlight=null;halt(Stop.MALFORMED);return;}
        batch.resolved.put(clientId,userId);emit();prepare(batch);
    }
    private void received(Batch batch,TLObject response,TLRPC.TL_error error) {
        host.retire(batch.request);
        if(!active || inFlight!=batch || stop!=Stop.RUNNING)return;
        inFlight=null;
        if(!host.valid()){unknown+=batch.ids.size();active=false;halt(Stop.STALE);return;}
        if(error!=null){unknown+=batch.ids.size();lastError=error.text==null?"":error.text;halt(Stop.ERROR);return;}
        if(!(response instanceof TLRPC.TL_contacts_importedContacts)){unknown+=batch.ids.size();halt(Stop.MALFORMED);return;}
        TLRPC.TL_contacts_importedContacts result=(TLRPC.TL_contacts_importedContacts)response;
        ContactsSnapshot snapshot=host.existing();
        if(snapshot==null){unknown+=batch.ids.size();halt(Stop.CONTACTS_NOT_READY);return;}
        HashMap<Long,TLRPC.User> users=new HashMap<>();
        for(TLRPC.User user:result.users)if(user!=null && user.id>0 && !user.deleted)users.put(user.id,user);
        HashSet<Long> seen=new HashSet<>();
        HashSet<Long> importedUsers=new HashSet<>();
        ArrayList<TLRPC.TL_contact> contacts=new ArrayList<>();
        ArrayList<TLRPC.User> acceptedUsers=new ArrayList<>();
        boolean malformed=false;int already=0;
        int skippedBad=0;
        for(TLRPC.TL_importedContact item:result.imported) {
            if(item==null || !batch.ids.containsKey(item.client_id) || !seen.add(item.client_id)){skippedBad++;continue;}
            if(item.user_id<=0 || !users.containsKey(item.user_id)){skippedBad++;continue;}
            if(snapshot.ids.contains(item.user_id) || !importedUsers.add(item.user_id)){already++;continue;}
            TLRPC.TL_contact contact=new TLRPC.TL_contact();contact.user_id=item.user_id;
            contacts.add(contact);acceptedUsers.add(users.get(item.user_id));
        }
        int retryCount=0;
        for(Long id:result.retry_contacts){
            if(id!=null && batch.ids.containsKey(id) && seen.add(id))retryCount++;
        }
        imported+=contacts.size();existing+=already;unknown+=retryCount;
        // Missing/deleted/unmapped rows do not prove a number is unregistered.
        int accounted=contacts.size()+already+retryCount;
        unavailable+=Math.max(0,batch.ids.size()-accounted);
        if(!contacts.isEmpty())host.accept(contacts,acceptedUsers);
        emit();
        if(!active)return;
        if(retryCount>0){lastError="retry_contacts="+retryCount;halt(Stop.RETRY_UNKNOWN);return;}
        if(skippedBad>0 && contacts.isEmpty() && already==0){lastError="unexpected_imported_rows="+skippedBad;halt(Stop.MALFORMED);return;}
        next();
    }
    private static final class NativeHost implements Host {
        private static final ExecutorService READ=Executors.newSingleThreadExecutor(task->{Thread thread=new Thread(task,"NiagramContactStageRead");thread.setDaemon(true);return thread;});
        public void read(Runnable task){READ.execute(task);}
        private static final long[] nextResolveAt=new long[UserConfig.MAX_ACCOUNT_COUNT];
        final Scope scope;
        NativeHost(Scope scope){this.scope=scope;}
        public boolean valid(){return scope!=null && scope.current();}
        public ContactsSnapshot existing() {
            if(!valid())return null;
            final ContactsController controller=ContactsController.getInstance(scope.account);
            if(!controller.contactsLoaded)return null;
            final MessagesController messages=MessagesController.getInstance(scope.account);
            // Immutable phone snapshot built on UI thread so background READ threads skip existing contacts cleanly.
            final HashSet<String> knownPhones=new HashSet<>();
            TLRPC.User self=UserConfig.getInstance(scope.account).getCurrentUser();
            if(self==null||self.id!=scope.token.owner)self=messages.getUser(scope.token.owner);
            if(self!=null){String sp=canonicalPhone(self.phone);if(!sp.isEmpty())knownPhones.add(sp);}
            if(Looper.myLooper()==Looper.getMainLooper()){
                for(TLRPC.TL_contact c:controller.contacts){
                    if(c==null||c.user_id<=0)continue;
                    TLRPC.User u=messages.getUser(c.user_id);
                    if(u!=null){String cp=canonicalPhone(u.phone);if(!cp.isEmpty())knownPhones.add(cp);}
                }
            }
            Set<String> phones=new AbstractSet<String>() {
                public boolean contains(Object value){return value instanceof String && knownPhones.contains(value);}
                public int size(){return knownPhones.size();}
                public Iterator<String> iterator(){throw new UnsupportedOperationException("Lookup view");}
            };
            Set<Long> ids=new AbstractSet<Long>() {
                public boolean contains(Object id){return id instanceof Long&&((Long)id==scope.token.owner||controller.contactsDict.containsKey((Long)id));}
                public int size(){return controller.contactsDict.size()+1;}
                public Iterator<Long> iterator(){throw new UnsupportedOperationException("Lookup view");}
            };
            return new ContactsSnapshot(phones,ids,!controller.contactsDict.isEmpty());
        }
        public int send(TLRPC.TL_contacts_importContacts request,BooleanSupplier guard,Reply reply) {
            synchronized(NiagramRestrictedAccess.class) {
                if(!guard.getAsBoolean())return 0;
                if(!NiagramRestrictedTransport.issueContactImport(request,scope.account,scope.token,guard))return 0;
                return ConnectionsManager.getInstance(scope.account).sendRequest(request,(response,error)->{retire(request);reply.done(response,error);},ConnectionsManager.RequestFlagFailOnServerErrors);
            }
        }
        public int resolve(TLRPC.TL_contacts_resolvePhone request,BooleanSupplier guard,Reply reply) {
            synchronized(NiagramRestrictedAccess.class) {
                if(!guard.getAsBoolean() || resolveDelayMillis()>0 || !NiagramRestrictedTransport.issueContactResolve(request,scope.account,scope.token,guard))return 0;
                nextResolveAt[scope.account]=SystemClock.elapsedRealtime()+3000;
                return ConnectionsManager.getInstance(scope.account).sendRequest(request,(response,error)->{retire(request);reply.done(response,error);},ConnectionsManager.RequestFlagFailOnServerErrors);
            }
        }
        public long resolveDelayMillis(){synchronized(NiagramRestrictedAccess.class){return Math.max(0,nextResolveAt[scope.account]-SystemClock.elapsedRealtime());}}
        public void later(Runnable task,long delay){AndroidUtilities.runOnUIThread(task,delay);}
        public void cancel(int id){ConnectionsManager.getInstance(scope.account).cancelRequest(id,true);}
        public void retire(TLObject request){NiagramRestrictedTransport.retireContactRequest(request);}
        public void accept(ArrayList<TLRPC.TL_contact> contacts,ArrayList<TLRPC.User> users) {
            ContactsController.getInstance(scope.account).processNiagramFileImportedContacts(contacts,users,scope::current);
        }
        public void post(Runnable task){AndroidUtilities.runOnUIThread(task);}
    }
    /** Full phone comparison only; never the native ambiguous last-seven-digit index. */
    static String canonicalPhone(String value) {
        if(value==null)return "";StringBuilder digits=new StringBuilder();
        for(int i=0;i<value.length();i++){char c=value.charAt(i);if(c>='0'&&c<='9')digits.append(c);else if(c!='+'&&c!=' '&&c!='-'&&c!='('&&c!=')')return "";}
        return digits.length()>=2&&digits.length()<=15&&digits.charAt(0)!='0'?"+"+digits:"";
    }
}
