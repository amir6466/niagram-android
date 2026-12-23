package org.telegram.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramContactFileImport;
import org.telegram.messenger.NiagramContactFileNames;
import org.telegram.messenger.NiagramContactFileParser;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;

/** Read-only SAF selection, bounded local preview, then explicit account-scoped import. */
public final class NiagramContactFileImportActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
    private static final int PICK=60831,PAGE_SIZE=100;
    private NiagramContactFileImport.Scope scope;
    private NiagramContactFileParser.Result parsed;
    private NiagramContactFileImport run;
    private volatile int generation;
    private volatile int pageGeneration;
    private volatile boolean destroyed;
    private final Object inputLock=new Object();
    private CancellationSignal readSignal;
    private InputStream readInput;
    private boolean waiting,parsing,stripZero;
    private int page,knownExisting=-1;
    private boolean needsResolve,pageLoading,counting,previewShown;
    private ScrollView scroller;
    private static final ExecutorService SIGNAL=Executors.newSingleThreadExecutor(task->{Thread thread=new Thread(task,"niagram-contact-cancel");thread.setDaemon(true);return thread;});
    private static final ExecutorService CLEAN=Executors.newSingleThreadExecutor(task->{Thread thread=new Thread(task,"niagram-contact-clean");thread.setDaemon(true);return thread;});
    private String filename="";
    private EditText country;
    private CheckBoxCell strip;
    private TextView choose,importButton,retryContactsButton,cancel,status,previous,next;
    private TextView helpView;
    private int displayedFileTitle;
    private LinearLayout preview;
    private final ExecutorService parser=Executors.newSingleThreadExecutor(task->{Thread thread=new Thread(task,"niagram-contact-file");thread.setDaemon(true);return thread;});
    private final Runnable heartbeat=new Runnable(){public void run(){
        if(destroyed)return;
        if(scope!=null&&!scope.current()){stale();return;}
        AndroidUtilities.runOnUIThread(this,250);
    }};
    private static final String ARG_BATCH_IMPORT = "niagramAllowBatchImport";

    private static Bundle fileArguments(int account, boolean allowBatch) {
        Bundle args = new Bundle();
        args.putInt("account", account);
        args.putBoolean(ARG_BATCH_IMPORT, allowBatch);
        return args;
    }

    public NiagramContactFileImportActivity(int account) {
        this(fileArguments(account, true));
    }

    public NiagramContactFileImportActivity(Bundle args) {
        super(args);
        setCurrentAccount(args.getInt("account"));
    }

    static NiagramContactFileImportActivity forIndividualContact(int account) {
        return new NiagramContactFileImportActivity(fileArguments(account, false));
    }

    private boolean allowsBatchImport() {
        return arguments.getBoolean(ARG_BATCH_IMPORT);
    }
    private static String t(int id){return LocaleController.getString(id);}
    private boolean current(){return !destroyed&&!isFinished&&scope!=null&&scope.current();}
    @Override public boolean onFragmentCreate(){
        scope=NiagramContactFileImport.capture(currentAccount);
        if(scope==null||!super.onFragmentCreate())return false;
        if (arguments.getBoolean(ARG_BATCH_IMPORT)) {
            getNotificationCenter().addObserver(this, NotificationCenter.contactsDidLoad);
        }
        AndroidUtilities.runOnUIThread(heartbeat,250);return true;
    }
    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.contactsDidLoad && account == currentAccount) {
            resumeContactPreview();
        }
    }
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){public void onItemClick(int id){if(id==-1)leave();}});
        ScrollView scroll=new ScrollView(context);scroller=scroll;scroll.setFillViewport(true);scroll.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        LinearLayout content=new LinearLayout(context);content.setOrientation(LinearLayout.VERTICAL);content.setFocusableInTouchMode(true);int padding=AndroidUtilities.dp(16);content.setPadding(padding,padding,padding,padding);scroll.addView(content);
        helpView = text(context, 14, Theme.key_windowBackgroundWhiteGrayText);
        displayedFileTitle = 0;
        content.addView(helpView, -1, -2);
        TextView account=text(context,16,Theme.key_windowBackgroundWhiteBlackText);account.setText(LocaleController.formatString("NiagramContactFileAccount",R.string.NiagramContactFileAccount,UserObject.getUserName(getUserConfig().getCurrentUser())));account.setPadding(0,padding,0,padding);content.addView(account,-1,-2);
        country=new EditText(context);country.setSingleLine(true);country.setInputType(InputType.TYPE_CLASS_PHONE);country.setTextDirection(View.TEXT_DIRECTION_LTR);country.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});country.setHint(t(R.string.NiagramContactFileCountry));country.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));country.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteHintText));country.setSaveEnabled(false);if(android.os.Build.VERSION.SDK_INT>=26)country.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);content.addView(country,-1,AndroidUtilities.dp(52));
        strip=new CheckBoxCell(context,1,getResourceProvider());strip.setText(t(R.string.NiagramContactFileStripZero),"",false,false);strip.setOnClickListener(v->{if(!busy()&&current()){stripZero=!stripZero;strip.setChecked(stripZero,true);invalidatePreview();}});content.addView(strip,-1,AndroidUtilities.dp(56));
        country.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){invalidatePreview();}public void afterTextChanged(Editable e){}});
        choose=button(content,R.string.NiagramContactFileChoose,this::pick);
        status=text(context,15,Theme.key_windowBackgroundWhiteBlackText);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);status.setPadding(0,padding,0,padding);status.setText(t(R.string.NiagramContactFileChooseHelp));content.addView(status,-1,-2);
        LinearLayout pages=new LinearLayout(context);pages.setOrientation(LinearLayout.HORIZONTAL);content.addView(pages,-1,-2);
        previous=button(pages,R.string.NiagramContactFilePrevious,()->{if(!pageLoading&&page>0){page--;showPreview();}});next=button(pages,R.string.Next,()->{if(!pageLoading&&parsed!=null&&(page+1)*PAGE_SIZE<parsed.entries.size()){page++;showPreview();}});
        importButton = arguments.getBoolean(ARG_BATCH_IMPORT) ? button(content, R.string.NiagramContactFileStart, this::confirm) : null;
        if (importButton != null) {
            importButton.setGravity(Gravity.CENTER);
            importButton.setTypeface(AndroidUtilities.bold());
            importButton.setTextColor(getThemedColor(Theme.key_featuredStickers_buttonText));
            importButton.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(8), getThemedColor(Theme.key_featuredStickers_addButton), getThemedColor(Theme.key_featuredStickers_addButtonPressed)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(48));
            lp.topMargin = AndroidUtilities.dp(8);
            lp.bottomMargin = AndroidUtilities.dp(4);
            importButton.setLayoutParams(lp);
        }
        retryContactsButton = importButton == null ? null : button(content, R.string.NiagramContactFileRefreshContacts, this::refreshContacts);
        cancel=button(content,R.string.Cancel,()->{generation++;cancelRead();pageGeneration++;parsing=false;counting=false;pageLoading=false;if(run!=null)run.cancel();discardParsed();preview.removeAllViews();status.setText(t(R.string.NiagramContactFileCancelled));updateButtons();});
        content.requestFocus();fragmentView=scroll;preview = new LinearLayout(context);
        preview.setOrientation(LinearLayout.VERTICAL);
        content.addView(preview, -1, -2);
        updateButtons();return fragmentView;
    }
    private TextView text(Context context,int size,int color){TextView view=new TextView(context);view.setTextSize(size);view.setTextColor(getThemedColor(color));view.setGravity((LocaleController.isRTL?Gravity.RIGHT:Gravity.LEFT)|Gravity.CENTER_VERTICAL);return view;}
    private TextView button(LinearLayout parent,int label,Runnable action){TextView view=text(parent.getContext(),16,Theme.key_windowBackgroundWhiteBlueText);view.setText(t(label));view.setMinHeight(AndroidUtilities.dp(48));view.setPadding(AndroidUtilities.dp(8),AndroidUtilities.dp(10),AndroidUtilities.dp(8),AndroidUtilities.dp(10));view.setBackground(Theme.getSelectorDrawable(false,getResourceProvider()));view.setOnClickListener(v->action.run());if(parent.getOrientation()==LinearLayout.HORIZONTAL)parent.addView(view,new LinearLayout.LayoutParams(0,-2,1));else parent.addView(view,-1,-2);return view;}
    private boolean busy(){return waiting||parsing||run!=null&&run.running();}
    private void updateFileHeader() {
        boolean archive = parsed != null && parsed.fromArchive;
        int title = archive ? R.string.NiagramContactFileArchiveTitle
                : allowsBatchImport() ? R.string.NiagramContactFileImport : R.string.NiagramContactFileBrowse;
        if (displayedFileTitle == title) return;
        displayedFileTitle = title;
        actionBar.setTitle(t(title));
        int help = archive ? R.string.NiagramContactFileArchiveAction
                : allowsBatchImport() ? R.string.NiagramContactFileHelp : R.string.NiagramContactFileIndividualHelp;
        helpView.setText(t(help));
    }
    private void updateButtons(){if(choose==null)return;updateFileHeader();boolean allowed=current();choose.setEnabled(allowed&&!busy());country.setEnabled(allowed&&!busy());strip.setEnabled(allowed&&!busy()&&!country.getText().toString().trim().isEmpty());choose.setAlpha(choose.isEnabled()?1f:.5f);
        if (importButton != null) {
            boolean showImport = allowsBatchImport() && parsed != null && !parsed.entries.isEmpty() && run == null;
            importButton.setVisibility(showImport ? View.VISIBLE : View.GONE);
            boolean canImport = allowsBatchImport() && allowed && !busy() && previewShown && !pageLoading && !counting && knownExisting >= 0;
            importButton.setEnabled(canImport);
            importButton.setAlpha(canImport ? 1f : .5f);
            retryContactsButton.setVisibility(allowed && awaitingContacts() ? View.VISIBLE : View.GONE);
        }
        cancel.setVisibility(parsing||counting||pageLoading||run!=null&&run.running()?View.VISIBLE:View.GONE);previous.setVisibility(parsed!=null&&page>0?View.VISIBLE:View.GONE);next.setVisibility(parsed!=null&&(page+1)*PAGE_SIZE<parsed.entries.size()?View.VISIBLE:View.GONE);previous.setEnabled(allowed&&!pageLoading);next.setEnabled(allowed&&!pageLoading);}
    private static void dispose(NiagramContactFileParser.Result result){if(result!=null)CLEAN.execute(result::close);}
    private void cancelRead(){
        final CancellationSignal signal;final InputStream input;
        synchronized(inputLock){signal=readSignal;readSignal=null;input=readInput;readInput=null;}
        if(input!=null)CLEAN.execute(()->{try{input.close();}catch(IOException ignored){}});
        // A provider cancellation listener must not hold up private-job cleanup.
        if(signal!=null)SIGNAL.execute(()->{try{signal.cancel();}catch(RuntimeException ignored){}});
    }
    private void discardParsed(){previewShown=false;NiagramContactFileParser.Result old=parsed;parsed=null;dispose(old);}
    private void invalidatePreview(){if(choose==null)return;generation++;cancelRead();pageGeneration++;counting=false;pageLoading=false;if(run!=null)run.cancel();run=null;discardParsed();page=0;preview.removeAllViews();status.setText(t(R.string.NiagramContactFileChooseHelp));updateButtons();}
    private void pick(){
        if(!current()||busy())return;waiting=true;updateButtons();
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        // Providers use different MIME aliases for CSV/VCF. The local bounded
        // parser validates the four supported formats after an explicit choice.
        try{startActivityForResult(intent,PICK);}catch(Exception error){waiting=false;status.setText(t(R.string.NiagramContactFileReadError));updateButtons();}
    }
    private static String readDisplayName(Context context, Uri uri, CancellationSignal signal) {
        String name = null;
        try (Cursor cursor = context.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null, signal)) {
            if (cursor != null && cursor.moveToFirst()) {
                name = cursor.getString(0);
            }
        } catch (OperationCanceledException cancelled) {
            throw cancelled;
        } catch (RuntimeException unavailable) {
            // Some providers can open the document but cannot report its display name.
        }
        signal.throwIfCanceled();
        if (name != null && name.length() <= 512 && !name.trim().isEmpty()) {
            return name;
        }

        String segment = uri.getLastPathSegment();
        if (segment == null) {
            return "";
        }
        int separator = Math.max(segment.lastIndexOf('/'), segment.lastIndexOf('\\'));
        String basename = segment.substring(separator + 1);
        return basename.length() <= 512 ? basename : "";
    }

    @Override public void onActivityResultFragment(int request,int result,Intent data){
        if(request!=PICK){super.onActivityResultFragment(request,result,data);return;}
        if(!waiting)return;waiting=false;
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null||!current()){updateButtons();return;}
        Uri uri=data.getData();if(!"content".equalsIgnoreCase(uri.getScheme())){status.setText(t(R.string.NiagramContactFileReadError));updateButtons();return;}
        final int ticket=++generation;cancelRead();final NiagramContactFileImport.Scope origin=scope;
        final CancellationSignal signal=new CancellationSignal();synchronized(inputLock){readSignal=signal;}
        final String callingCode=country.getText().toString().trim();final boolean removeZero=stripZero&&!callingCode.isEmpty();
        final Context app=getParentActivity().getApplicationContext();parsing=true;discardParsed();run=null;pageGeneration++;preview.removeAllViews();status.setText(t(R.string.NiagramContactFileReading));updateButtons();
        parser.execute(()->{
            NiagramContactFileParser.Result value = null;
            String display = "";
            int errorText = 0;
            int errorLine = 0;
            try{
                if(destroyed||generation!=ticket||!origin.current())throw new IOException("Stale selection");
                display = readDisplayName(app, uri, signal);
                if(destroyed||generation!=ticket||!origin.current())throw new IOException("Stale selection");
                try(AssetFileDescriptor descriptor=app.getContentResolver().openAssetFileDescriptor(uri,"r",signal)){
                    if(descriptor==null)throw new IOException("Unavailable file");
                    try(InputStream input=descriptor.createInputStream()){
                    synchronized(inputLock){if(readSignal!=signal||destroyed||generation!=ticket||!origin.current())throw new IOException("Stale selection");readInput=input;}
                    value=NiagramContactFileParser.parseToDisk(input,display,callingCode,removeZero,new File(app.getCacheDir(),"niagram-contact-files"),()->destroyed||generation!=ticket||!origin.current());
                    }finally{synchronized(inputLock){if(readSignal==signal)readInput=null;}}
                }
            } catch (NiagramContactFileParser.ParseFailure failure) {
                errorText = issueTextId(failure.code);
                errorLine = failure.sourceLine;
            } catch (Exception unavailable) {
                errorText = R.string.NiagramContactFileReadError;
            } finally {
                synchronized (inputLock) {
                    if (readSignal == signal) {
                        readSignal = null;
                        readInput = null;
                    }
                }
            }
            final NiagramContactFileParser.Result ready=value;final String name=display;
            final int reason = errorText;
            final int line = errorLine;
            AndroidUtilities.runOnUIThread(()->{
                if(destroyed||ticket!=generation||!current()){dispose(ready);return;}parsing=false;
                if (reason != 0 || ready == null) {
                    dispose(ready);
                    String detail = t(reason == 0 ? R.string.NiagramContactFileReadError : reason);
                    status.setText(line > 0 ? LocaleController.formatString(R.string.NiagramContactFileRowError, line, detail) : detail);
                    updateButtons();
                    return;
                }
                parsed=ready;filename=name;page=0;knownExisting=-1;needsResolve=false;counting=false;showPreview();
                if (awaitingContacts()) {
                    ContactsController controller = ContactsController.getInstance(currentAccount);
                    controller.readContacts();
                    if (!controller.contactsLoaded && !controller.isLoadingContacts()) {
                        controller.loadContacts(false, 0);
                    }
                    resumeContactPreview();
                }
            });
        });
    }

    private boolean awaitingContacts() {
        return parsed != null && allowsBatchImport() && !parsed.entries.isEmpty()
                && run == null && knownExisting < 0 && !counting;
    }

    private void resumeContactPreview() {
        if (current() && awaitingContacts()
                && ContactsController.getInstance(currentAccount).contactsLoaded) {
            countExisting(parsed, generation);
        }
    }

    private void refreshContacts() {
        if (!current() || !awaitingContacts()) return;
        ContactsController controller = ContactsController.getInstance(currentAccount);
        if (controller.contactsLoaded) {
            resumeContactPreview();
        } else {
            if (!controller.isLoadingContacts()) {
                controller.loadContacts(false, 0);
            }
            previewStatus();
            updateButtons();
        }
    }

    private void countExisting(final NiagramContactFileParser.Result original,final int ticket){
        counting=true;
        previewStatus();
        updateButtons();
        new NiagramContactFileImport(scope,original,null).previewAsync(()->destroyed||ticket!=generation||!current(),new NiagramContactFileImport.PreviewCallback(){
            @Override public void ready(int count,boolean resolve){
                if(!current()||generation!=ticket||parsed!=original)return;
                counting=false;knownExisting=count;needsResolve=resolve;if(run==null)previewStatus();updateButtons();
            }
            @Override public void progress(int scanned,int total,int known){
                if(!current()||generation!=ticket||parsed!=original||run!=null||status==null)return;
                status.setText(filename+"\n"+LocaleController.formatString(R.string.NiagramContactFileCountingProgress,scanned,total,known));
            }
        });
    }
    private void previewStatus(){
        if(parsed==null||status==null||run!=null)return;
        if (parsed.entries.isEmpty()) {
            status.setText(parsed.issues.isEmpty() ? t(R.string.NiagramContactFileEmpty)
                    : LocaleController.formatString(R.string.NiagramContactFileNoValidRows, parsed.issues.size()));
            return;
        }
        if (!allowsBatchImport()) {
            status.setText(filename + "\n" + LocaleController.formatString(R.string.NiagramContactFileLocalCounts,
                    parsed.entries.size(), parsed.issues.size(), parsed.duplicateCount));
            return;
        }
        if (counting || knownExisting < 0) {
            status.setText(filename + "\n" + LocaleController.formatString(R.string.NiagramContactFileLocalCounts,
                    parsed.entries.size(), parsed.issues.size(), parsed.duplicateCount)
                    + "\n" + t(counting ? R.string.NiagramContactFileCountingExisting : R.string.NiagramContactFileContactsLoading));
            return;
        }
        status.setText(filename+"\n"+LocaleController.formatString("NiagramContactFilePreview",R.string.NiagramContactFilePreview,parsed.entries.size(),parsed.issues.size(),parsed.duplicateCount,knownExisting)+(needsResolve?"\n"+t(R.string.NiagramContactFileResolveHelp):""));
    }
    private void showPreview(){
        if(parsed==null||!current())return;
        final NiagramContactFileParser.Result original=parsed;final int ticket=++pageGeneration,originGeneration=generation,index=page;
        pageLoading=true;previewShown=false;preview.removeAllViews();previewStatus();updateButtons();
        parser.execute(()->{
            List<NiagramContactFileParser.Entry> rows=null;List<NiagramContactFileParser.Issue> issues=new ArrayList<>();boolean failed=false;
            try{
                if(destroyed||generation!=originGeneration||pageGeneration!=ticket||!scope.current())return;
                rows=original.page(index*PAGE_SIZE,PAGE_SIZE);
                if(index==0)for(int i=0;i<Math.min(20,original.issues.size());i++)issues.add(original.issues.get(i));
            }catch(RuntimeException unavailable){failed=true;}
            final List<NiagramContactFileParser.Entry> ready=rows;final boolean error=failed;
            AndroidUtilities.runOnUIThread(()->{
                if(!current()||generation!=originGeneration||pageGeneration!=ticket||parsed!=original)return;
                pageLoading=false;
                if(error||ready==null){status.setText(t(R.string.NiagramContactFileReadError));updateButtons();return;}
                preview.removeAllViews();int ordinal=index*PAGE_SIZE;
                for(NiagramContactFileParser.Entry entry:ready){TextView row=text(preview.getContext(),16,Theme.key_windowBackgroundWhiteBlackText);
                    if (!allowsBatchImport()) {
                        row.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlueText));
                        row.setMinHeight(AndroidUtilities.dp(48));
                        row.setFocusable(true);
                        row.setBackground(Theme.getSelectorDrawable(false, getResourceProvider()));
                        row.setOnClickListener(v -> openIndividualContact(entry, original, originGeneration, ticket));
                    }
                    row.setText((++ordinal)+". "+NiagramContactFileNames.displayName(entry)+"\n\u2066"+entry.phone+"\u2069");row.setPadding(0,AndroidUtilities.dp(8),0,AndroidUtilities.dp(8));preview.addView(row,-1,-2);
                }
                if(!issues.isEmpty()){
                    TextView view=text(preview.getContext(),14,Theme.key_windowBackgroundWhiteGrayText);StringBuilder lines=new StringBuilder(t(R.string.NiagramContactFileInvalidRows));
                    for(NiagramContactFileParser.Issue issue:issues){lines.append("\n\u2066");if(!issue.sourceSheet.isEmpty())lines.append(issue.sourceSheet).append(':');lines.append(issue.sourceLine).append("\u2069: ").append(t(issueTextId(issue.code)));}
                    if(original.issues.size()>20)lines.append('\n').append(t(R.string.NiagramContactFileMoreIssues));view.setText(lines);preview.addView(view,-1,-2);
                }
                previewShown=true;if(scroller!=null)scroller.scrollTo(0,0);updateButtons();
            });
        });
    }
    private void openIndividualContact(NiagramContactFileParser.Entry entry, NiagramContactFileParser.Result original,
                                       int fileTicket, int pageTicket) {
        if (allowsBatchImport() || !current() || isPaused || !previewShown || pageLoading || parsed != original
                || generation != fileTicket || pageGeneration != pageTicket || getVisibleDialog() != null) return;
        NewContactBottomSheet form = new NewContactBottomSheet(this, getContext(), scope);
        form.setInitialName(NiagramContactFileNames.firstName(entry), entry.lastName);
        form.setInitialPhoneNumber(entry.phone, true);
        showDialog(form);
    }

    private static int issueTextId(NiagramContactFileParser.Code code) {
        switch (code) {
            case MISSING_COUNTRY_CODE:
            case INVALID_COUNTRY_CODE: return R.string.NiagramContactFileCountryIssue;
            case NEEDS_TRUNK_REVIEW: return R.string.NiagramContactFileTrunkIssue;
            case FORMULA_CELL: return R.string.NiagramContactFileFormulaIssue;
            case EMPTY_PHONE: return R.string.NiagramContactFileMissingNumber;
            case INVALID_PHONE: return R.string.NiagramContactFileInvalidNumber;
            case NAME_TOO_LONG: return R.string.NiagramContactFileLongName;
            case MISSING_PHONE_COLUMN: return R.string.NiagramContactFilePhoneColumn;
            case UNSUPPORTED_CELL: return R.string.NiagramContactFileCellType;
            case UNSUPPORTED_ENCODING: return R.string.NiagramContactFileEncoding;
            case UNSUPPORTED_FORMAT: return R.string.NiagramContactFileFormat;
            case MALFORMED_CSV: return R.string.NiagramContactFileCsvStructure;
            case MALFORMED_VCARD: return R.string.NiagramContactFileVcardStructure;
            case INVALID_ARCHIVE: return R.string.NiagramContactFileZipDamaged;
            case ARCHIVE_CONTENTS: return R.string.NiagramContactFileZipContents;
            case ARCHIVE_SIZE: return R.string.NiagramContactFileZipSize;
            case UNSAFE_WORKBOOK: return R.string.NiagramContactFileWorkbookStructure;
            case TOO_MANY_COLUMNS: return R.string.NiagramContactFileColumnLimit;
            case TOO_MANY_RECORDS: return R.string.NiagramContactFileRecordLimit;
            case FILE_TOO_LARGE: return R.string.NiagramContactFileSizeLimit;
            case CANCELLED: return R.string.NiagramContactFilePreviewCancelled;
            default: return R.string.NiagramContactFileInvalidIssue;
        }
    }
    private void confirm(){
        if (!allowsBatchImport()) return;
        if(!current()||busy()||!previewShown||pageLoading||counting||knownExisting<0||parsed==null||parsed.entries.isEmpty()||run!=null)return;
        if(!new NiagramContactFileImport(scope,parsed,null).contactsReady()){status.setText(t(R.string.NiagramContactFileContactsLoading));return;}
        final NiagramContactFileParser.Result original=parsed;final int ticket=generation;
        String confirmMsg = LocaleController.formatString("NiagramContactFileConfirm",R.string.NiagramContactFileConfirm,original.entries.size(),UserObject.getUserName(getUserConfig().getCurrentUser()))
                + "\n\n" + t(R.string.NiagramContactFileBatchNote);
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(t(R.string.NiagramContactFileImport)).setMessage(confirmMsg)
                .setPositiveButton(t(R.string.NiagramContactFileStart),(dialog,which)->{if(current()&&generation==ticket&&!busy()&&previewShown&&!pageLoading&&!counting&&knownExisting>=0&&parsed==original&&run==null){NiagramContactFileImport job=new NiagramContactFileImport(scope,original,summary->{if(generation==ticket&&parsed==original)progress(summary);});job.setDirectBatchImport(true);run=job;run.start();updateButtons();}})
                .setNegativeButton(t(R.string.Cancel),null).create());
    }
    private void progress(NiagramContactFileImport.Summary summary){
        if(destroyed||status==null)return;
        if(!current()){discardParsed();if(preview!=null)preview.removeAllViews();status.setText(t(R.string.NiagramContactFileStale));updateButtons();return;}
        String state;
        if (summary.stop == NiagramContactFileImport.Stop.COMPLETE) {
            state = t(R.string.NiagramContactFileComplete);
        } else if (summary.stop == NiagramContactFileImport.Stop.RUNNING) {
            state = t(R.string.NiagramContactFileRunning) + " (" + summary.submitted + " / " + summary.valid + ")";
        } else if (summary.stop == NiagramContactFileImport.Stop.CANCELLED) {
            state = t(R.string.NiagramContactFileCancelled);
        } else if (summary.stop == NiagramContactFileImport.Stop.CONTACTS_NOT_READY) {
            state = t(R.string.NiagramContactFileContactsLoading);
        } else if (summary.stop == NiagramContactFileImport.Stop.STALE) {
            state = t(R.string.NiagramContactFileStale);
        } else {
            state = t(R.string.NiagramContactFileStopped) + " [" + summary.stop.name() + "]";
        }
        String extraError = (summary.errorText != null && !summary.errorText.isEmpty()) ? ("\n(" + summary.errorText.replace('\n', ' ') + ")") : "";
        status.setText(state+extraError+"\n"+LocaleController.formatString("NiagramContactFileSummary",R.string.NiagramContactFileSummary,summary.imported,summary.existing,summary.unavailable,summary.retryUnknown,summary.remaining,summary.invalid,summary.duplicates,summary.checked));updateButtons();
    }
    private void showRetiredStatus(){if(!destroyed&&status!=null)status.setText(t(R.string.NiagramContactFileCancelled));}
    private void retire(){generation++;cancelRead();pageGeneration++;parsing=false;waiting=false;counting=false;pageLoading=false;if(run!=null)run.cancel();discardParsed();if(preview!=null)preview.removeAllViews();showRetiredStatus();}
    private void stale(){
        if (getVisibleDialog() instanceof NewContactBottomSheet) dismissCurrentDialog();
        retire();run=null;if(preview!=null)preview.removeAllViews();if(status!=null)status.setText(t(R.string.NiagramContactFileStale));updateButtons();}
    private void leave(){if(run!=null&&run.running()){showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(t(R.string.NiagramContactFileLeaveTitle)).setMessage(t(R.string.NiagramContactFileLeaveHelp)).setPositiveButton(t(R.string.NiagramContactFileStopAndLeave),(d,w)->{retire();finishFragment();}).setNegativeButton(t(R.string.Cancel),null).create());}else{retire();finishFragment();}}
    @Override public boolean onBackPressed(boolean invoked){if(run!=null&&run.running()){if(invoked)leave();return false;}if(invoked)retire();return super.onBackPressed(invoked);}
    @Override public void onPause(){super.onPause();if(!waiting&&!current())retire();}
    @Override public void onResume(){super.onResume();if(scope!=null&&!scope.current())stale();updateButtons();}
    @Override public void onFragmentDestroy() {
        destroyed = true;
        if (arguments.getBoolean(ARG_BATCH_IMPORT)) {
            getNotificationCenter().removeObserver(this, NotificationCenter.contactsDidLoad);
        }
        retire();
        parser.shutdownNow();
        AndroidUtilities.cancelRunOnUIThread(heartbeat);
        super.onFragmentDestroy();
    }
}
