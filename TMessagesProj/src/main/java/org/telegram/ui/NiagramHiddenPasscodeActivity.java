package org.telegram.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Vibrator;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.DigitsKeyListener;
import android.text.method.PasswordTransformationMethod;
import android.view.ActionMode;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.NiagramHiddenPasscode;
import java.util.ArrayList;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.support.fingerprint.FingerprintManagerCompat;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

/* JADX INFO: loaded from: classes.dex */
public class NiagramHiddenPasscodeActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    /* JADX INFO: renamed from: c, reason: collision with root package name */
    private f f1194c;

    /* JADX INFO: renamed from: d, reason: collision with root package name */
    private RecyclerListView f1195d;

    /* JADX INFO: renamed from: f, reason: collision with root package name */
    private TextView f1196f;

    /* JADX INFO: renamed from: g, reason: collision with root package name */
    private EditTextBoldCursor f1197g;

    /* JADX INFO: renamed from: h, reason: collision with root package name */
    private TextView f1198h;

    /* JADX INFO: renamed from: j, reason: collision with root package name */
    private ActionBarMenuItem f1199j;

    /* JADX INFO: renamed from: k, reason: collision with root package name */
    private Drawable f1200k;

    /* JADX INFO: renamed from: l, reason: collision with root package name */
    private int f1201l;

    /* JADX INFO: renamed from: m, reason: collision with root package name */
    private int f1202m = 0;

    /* JADX INFO: renamed from: n, reason: collision with root package name */
    private int f1203n = 0;

    /* JADX INFO: renamed from: o, reason: collision with root package name */
    private String f1204o;

    /* JADX INFO: renamed from: p, reason: collision with root package name */
    private int f1205p;

    /* JADX INFO: renamed from: q, reason: collision with root package name */
    private int f1206q;

    /* JADX INFO: renamed from: r, reason: collision with root package name */
    private int f1207r;

    /* JADX INFO: renamed from: s, reason: collision with root package name */
    private int f1208s;

    /* JADX INFO: renamed from: t, reason: collision with root package name */
    private int f1209t;

    class a extends ActionBar.ActionBarMenuOnItemClick {
        a() {
        }

        @Override // org.telegram.ui.ActionBar.ActionBar.ActionBarMenuOnItemClick
        public void onItemClick(int i3) {
            NiagramHiddenPasscodeActivity w4Var;
            if (i3 == -1) {
                NiagramHiddenPasscodeActivity.this.finishFragment();
                return;
            }
            int i4 = 1;
            if (i3 == 1) {
                if (NiagramHiddenPasscodeActivity.this.f1203n == 0) {
                    NiagramHiddenPasscodeActivity.this.processNext();
                    return;
                } else {
                    if (NiagramHiddenPasscodeActivity.this.f1203n == 1) {
                        NiagramHiddenPasscodeActivity.this.processDone();
                        return;
                    }
                    return;
                }
            }
            if (i3 == 2) {
                w4Var = NiagramHiddenPasscodeActivity.this;
                i4 = 0;
            } else if (i3 != 3) {
                return;
            } else {
                w4Var = NiagramHiddenPasscodeActivity.this;
            }
            w4Var.f1202m = i4;
            NiagramHiddenPasscodeActivity.this.x();
        }
    }

    class b implements TextWatcher {
        b() {
        }

        @Override // android.text.TextWatcher
        public void afterTextChanged(Editable editable) {
            if (NiagramHiddenPasscodeActivity.this.f1197g.length() == 4) {
                if (NiagramHiddenPasscodeActivity.this.f1201l != 2 || NiagramHiddenPasscode.type != 0) {
                    if (NiagramHiddenPasscodeActivity.this.f1201l != 1 || NiagramHiddenPasscodeActivity.this.f1202m != 0) {
                        return;
                    }
                    if (NiagramHiddenPasscodeActivity.this.f1203n == 0) {
                        NiagramHiddenPasscodeActivity.this.processNext();
                        return;
                    } else if (NiagramHiddenPasscodeActivity.this.f1203n != 1) {
                        return;
                    }
                }
                NiagramHiddenPasscodeActivity.this.processDone();
            }
        }

        @Override // android.text.TextWatcher
        public void beforeTextChanged(CharSequence charSequence, int i3, int i4, int i5) {
        }

        @Override // android.text.TextWatcher
        public void onTextChanged(CharSequence charSequence, int i3, int i4, int i5) {
        }
    }

    class c implements ActionMode.Callback {
        c(NiagramHiddenPasscodeActivity w4Var) {
        }

        @Override // android.view.ActionMode.Callback
        public boolean onActionItemClicked(ActionMode actionMode, MenuItem menuItem) {
            return false;
        }

        @Override // android.view.ActionMode.Callback
        public boolean onCreateActionMode(ActionMode actionMode, Menu menu) {
            return false;
        }

        @Override // android.view.ActionMode.Callback
        public void onDestroyActionMode(ActionMode actionMode) {
        }

        @Override // android.view.ActionMode.Callback
        public boolean onPrepareActionMode(ActionMode actionMode, Menu menu) {
            return false;
        }
    }

    class d extends LinearLayoutManager {
        d(NiagramHiddenPasscodeActivity w4Var, Context context, int i3, boolean z2) {
            super(context, i3, z2);
        }

        @Override // androidx.recyclerview.widget.LinearLayoutManager, androidx.recyclerview.widget.RecyclerView.LayoutManager
        public boolean supportsPredictiveItemAnimations() {
            return false;
        }
    }

    class e implements ViewTreeObserver.OnPreDrawListener {
        e() {
        }

        @Override // android.view.ViewTreeObserver.OnPreDrawListener
        public boolean onPreDraw() {
            NiagramHiddenPasscodeActivity.this.f1195d.getViewTreeObserver().removeOnPreDrawListener(this);
            NiagramHiddenPasscodeActivity.this.fixLayoutInternal();
            return true;
        }
    }

    private class f extends RecyclerListView.SelectionAdapter {

        /* JADX INFO: renamed from: a, reason: collision with root package name */
        private Context f1213a;

        public f(Context context) {
            this.f1213a = context;
        }

        @Override // androidx.recyclerview.widget.RecyclerView.Adapter
        public int getItemCount() {
            return NiagramHiddenPasscodeActivity.this.f1209t;
        }

        @Override // androidx.recyclerview.widget.RecyclerView.Adapter
        public int getItemViewType(int i3) {
            if (i3 != NiagramHiddenPasscodeActivity.this.f1205p && i3 != NiagramHiddenPasscodeActivity.this.f1208s) {
                if (i3 == NiagramHiddenPasscodeActivity.this.f1206q) {
                    return 1;
                }
                if (i3 == NiagramHiddenPasscodeActivity.this.f1207r) {
                    return 2;
                }
            }
            return 0;
        }

        @Override // org.telegram.ui.Components.RecyclerListView.SelectionAdapter
        public boolean isEnabled(RecyclerView.ViewHolder viewHolder) {
            int adapterPosition = viewHolder.getAdapterPosition();
            return adapterPosition == NiagramHiddenPasscodeActivity.this.f1205p || adapterPosition == NiagramHiddenPasscodeActivity.this.f1208s || (NiagramHiddenPasscode.hash.length() != 0 && adapterPosition == NiagramHiddenPasscodeActivity.this.f1206q);
        }

        @Override // androidx.recyclerview.widget.RecyclerView.Adapter
        public void onBindViewHolder(RecyclerView.ViewHolder viewHolder, int i3) {
            int itemViewType = viewHolder.getItemViewType();
            if (itemViewType == 0) {
                TextCheckCell textCheckCell = (TextCheckCell) viewHolder.itemView;
                if (i3 == NiagramHiddenPasscodeActivity.this.f1205p) {
                    textCheckCell.setTextAndCheck(LocaleController.getString("BiftorHiddenChatsPass", R.string.BiftorHiddenChatsPass), NiagramHiddenPasscode.hash.length() > 0, true);
                    return;
                } else {
                    if (i3 == NiagramHiddenPasscodeActivity.this.f1208s) {
                        textCheckCell.setTextAndCheck(LocaleController.getString("UnlockFingerprint", R.string.UnlockFingerprint), NiagramHiddenPasscode.fingerprint, true);
                        return;
                    }
                    return;
                }
            }
            if (itemViewType != 1) {
                if (itemViewType != 2) {
                    return;
                }
                TextInfoPrivacyCell textInfoPrivacyCell = (TextInfoPrivacyCell) viewHolder.itemView;
                if (i3 == NiagramHiddenPasscodeActivity.this.f1207r) {
                    textInfoPrivacyCell.setText(LocaleController.getString("BiftorChangePasscodeInfo", R.string.BiftorChangePasscodeInfo));
                    textInfoPrivacyCell.setBackgroundDrawable(Theme.getThemedDrawable(this.f1213a, R.drawable.greydivider_bottom, Theme.key_windowBackgroundGrayShadow));
                    return;
                }
                return;
            }
            TextSettingsCell textSettingsCell = (TextSettingsCell) viewHolder.itemView;
            if (i3 == NiagramHiddenPasscodeActivity.this.f1206q) {
                textSettingsCell.setText(LocaleController.getString("ChangePasscode", R.string.ChangePasscode), false);
                int i4 = NiagramHiddenPasscode.hash.length() == 0 ? Theme.key_windowBackgroundWhiteGrayText7 : Theme.key_windowBackgroundWhiteBlackText;
                textSettingsCell.setTag(Integer.valueOf(i4));
                textSettingsCell.setTextColor(Theme.getColor(i4));
            }
        }

        @Override // androidx.recyclerview.widget.RecyclerView.Adapter
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup viewGroup, int i3) {
            View textCheckCell;
            if (i3 != 0) {
                if (i3 != 1) {
                    textCheckCell = new TextInfoPrivacyCell(this.f1213a);
                } else {
                    textCheckCell = new TextSettingsCell(this.f1213a);
                }
                return new RecyclerListView.Holder(textCheckCell);
            }
            textCheckCell = new TextCheckCell(this.f1213a);
            textCheckCell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            return new RecyclerListView.Holder(textCheckCell);
        }
    }

    public NiagramHiddenPasscodeActivity(int i3) {
        NiagramHiddenPasscode.load();
        this.f1201l = i3;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void fixLayoutInternal() {
        TextView textView;
        float f3;
        if (this.f1199j != null) {
            if (!AndroidUtilities.isTablet()) {
                FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) this.f1199j.getLayoutParams();
                layoutParams.topMargin = Build.VERSION.SDK_INT >= 21 ? AndroidUtilities.statusBarHeight : 0;
                this.f1199j.setLayoutParams(layoutParams);
            }
            if (AndroidUtilities.isTablet() || ApplicationLoader.applicationContext.getResources().getConfiguration().orientation != 2) {
                textView = this.f1198h;
                f3 = 20.0f;
            } else {
                textView = this.f1198h;
                f3 = 18.0f;
            }
            textView.setTextSize(f3);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void onPasscodeTypeClick(View view) {
        this.f1199j.toggleSubMenu();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void onSettingsRowClick(View view, int i3) {
        NiagramHiddenPasscodeActivity w4Var;
        if (view.isEnabled()) {
            if (i3 == this.f1206q) {
                w4Var = new NiagramHiddenPasscodeActivity(1);
            } else {
                if (i3 != this.f1205p) {
                    if (i3 == this.f1208s) {
                        NiagramHiddenPasscode.fingerprint = !NiagramHiddenPasscode.fingerprint;
                        if (!NiagramHiddenPasscode.save()) {
                            NiagramHiddenPasscode.fingerprint = !NiagramHiddenPasscode.fingerprint;
                            return;
                        }
                        ((TextCheckCell) view).setChecked(NiagramHiddenPasscode.fingerprint);
                        return;
                    }
                    return;
                }
                TextCheckCell textCheckCell = (TextCheckCell) view;
                if (NiagramHiddenPasscode.hash.length() != 0) {
                    if (!NiagramHiddenPasscode.clear()) return;
                    getMediaDataController().buildShortcuts();
                    int childCount = this.f1195d.getChildCount();
                    for (int i4 = 0; i4 < childCount; i4++) {
                        View childAt = this.f1195d.getChildAt(i4);
                        if (childAt instanceof TextSettingsCell) {
                            ((TextSettingsCell) childAt).setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText7));
                            break;
                        }
                    }
                    textCheckCell.setChecked(NiagramHiddenPasscode.hash.length() != 0);
                    NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.niagramHiddenPasscodeChanged, new Object[0]);
                    return;
                }
                w4Var = new NiagramHiddenPasscodeActivity(1);
            }
            w4Var.setCurrentAccount(currentAccount);
            presentFragment(w4Var);
        }
    }

    private void onPasscodeError() {
        if (getParentActivity() == null) {
            return;
        }
        Vibrator vibrator = (Vibrator) getParentActivity().getSystemService("vibrator");
        if (vibrator != null) {
            vibrator.vibrate(200L);
        }
        AndroidUtilities.shakeView(this.f1196f);
    }

    /* JADX INFO: Access modifiers changed from: private */
    private boolean niagramSavingHiddenCredential;
    private long niagramCredentialRequest;
    public void processDone() {
        if (niagramSavingHiddenCredential) return;
        if (this.f1197g.getText().length() == 0) {
            onPasscodeError();
            return;
        }
        int i3 = this.f1201l;
        if (i3 != 1) {
            if (i3 == 2) {
                long j3 = NiagramHiddenPasscode.refreshRetry();
                if (j3 > 0) {
                    Toast.makeText(getParentActivity(), LocaleController.formatString("TooManyTries", R.string.TooManyTries, LocaleController.formatPluralString("Seconds", Math.max(1, (int) Math.ceil(j3 / 1000.0d)), new Object[0])), 0).show();
                    this.f1197g.setText("");
                    onPasscodeError();
                    return;
                }
                if (!NiagramHiddenPasscode.check(this.f1197g.getText().toString())) {
                    NiagramHiddenPasscode.failed();
                    this.f1197g.setText("");
                    onPasscodeError();
                    return;
                } else {
                    if (!NiagramHiddenPasscode.succeeded()) {
                        onPasscodeError();
                        return;
                    }
                    this.f1197g.clearFocus();
                    AndroidUtilities.hideKeyboard(this.f1197g);
                    presentFragment((BaseFragment) new NiagramHiddenPasscodeActivity(0), true);
                    return;
                }
            }
            return;
        }
        if (!this.f1204o.equals(this.f1197g.getText().toString())) {
            try {
                Toast.makeText(getParentActivity(), LocaleController.getString("PasscodeDoNotMatch", R.string.PasscodeDoNotMatch), 0).show();
            } catch (Exception e3) {
                FileLog.e(e3);
            }
            AndroidUtilities.shakeView(this.f1196f);
            this.f1197g.setText("");
            return;
        }
        final long request = ++niagramCredentialRequest;
        final int account = currentAccount; final long owner = getUserConfig().getClientUserId(); final int login = getUserConfig().loginTime;
        final long epoch = org.telegram.messenger.NiagramRestrictedAccess.epoch();
        final String binding = org.telegram.messenger.NiagramRestrictedUnlockStore.primaryBinding();
        char[] entered = this.f1204o.toCharArray(); this.f1204o = ""; this.f1197g.setText(""); niagramSavingHiddenCredential = true;
        NiagramHiddenPasscode.configureAsync(entered, this.f1202m, saved -> {
            niagramSavingHiddenCredential = false;
            if (request != niagramCredentialRequest || isFinished || isPaused() || getParentActivity() == null
                    || account != org.telegram.messenger.UserConfig.selectedAccount || owner != getUserConfig().getClientUserId()
                    || login != getUserConfig().loginTime || epoch != org.telegram.messenger.NiagramRestrictedAccess.epoch()
                    || !binding.equals(org.telegram.messenger.NiagramRestrictedUnlockStore.primaryBinding())
                    || !org.telegram.messenger.NiagramRestrictedAccess.fullUi()) return;
            if (!saved) {
                onPasscodeError(); this.f1203n = 0; this.f1204o = "";
                this.f1196f.setText(LocaleController.getString("EnterNewPasscode", R.string.EnterNewPasscode));
                this.f1199j.setVisibility(android.view.View.VISIBLE); return;
            }
            finishFragment();
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.niagramHiddenPasscodeChanged, new Object[0]);
            this.f1197g.clearFocus(); AndroidUtilities.hideKeyboard(this.f1197g);
        });
        java.util.Arrays.fill(entered, '\0');
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void processNext() {
        ActionBar actionBar;
        int i3;
        String str;
        if (this.f1197g.getText().length() == 0 || (this.f1202m == 0 && this.f1197g.getText().length() != 4)) {
            onPasscodeError();
            return;
        }
        if (this.f1202m == 0) {
            actionBar = this.actionBar;
            i3 = R.string.PasscodePIN;
            str = "PasscodePIN";
        } else {
            actionBar = this.actionBar;
            i3 = R.string.PasscodePassword;
            str = "PasscodePassword";
        }
        actionBar.setTitle(LocaleController.getString(str, i3));
        this.f1199j.setVisibility(8);
        this.f1196f.setText(LocaleController.getString("ReEnterYourPasscode", R.string.ReEnterYourPasscode));
        this.f1204o = this.f1197g.getText().toString();
        this.f1197g.setText("");
        this.f1203n = 1;
    }

    private void updateRows() {
        this.f1208s = -1;
        this.f1209t = 0;
        int i3 = 0 + 1;
        this.f1209t = i3;
        this.f1205p = 0;
        int i4 = i3 + 1;
        this.f1209t = i4;
        this.f1206q = i3;
        this.f1209t = i4 + 1;
        this.f1207r = i4;
        if (NiagramHiddenPasscode.hash.length() <= 0) {
            this.f1208s = -1;
            return;
        }
        try {
            if (Build.VERSION.SDK_INT < 23 || !FingerprintManagerCompat.from(ApplicationLoader.applicationContext).isHardwareDetected()) {
                return;
            }
            int i5 = this.f1209t;
            this.f1209t = i5 + 1;
            this.f1208s = i5;
        } catch (Throwable th) {
            FileLog.e(th);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ boolean v(TextView textView, int i3, KeyEvent keyEvent) {
        int i4 = this.f1203n;
        if (i4 == 0) {
            processNext();
            return true;
        }
        if (i4 != 1) {
            return false;
        }
        processDone();
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void w() {
        EditTextBoldCursor editTextBoldCursor = this.f1197g;
        if (editTextBoldCursor != null) {
            editTextBoldCursor.requestFocus();
            AndroidUtilities.showKeyboard(this.f1197g);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void x() {
        int i3 = R.string.PasscodePIN;
        String str = "PasscodePIN";
        TextView textView = this.f1198h;
        if (textView != null) {
            int i4 = this.f1202m;
            if (i4 == 0) {
                i3 = R.string.PasscodePIN;
                str = "PasscodePIN";
            } else if (i4 == 1) {
                i3 = R.string.PasscodePassword;
                str = "PasscodePassword";
            }
            textView.setText(LocaleController.getString(str, i3));
        }
        int i5 = this.f1201l;
        if ((i5 == 1 && this.f1202m == 0) || (i5 == 2 && NiagramHiddenPasscode.type == 0)) {
            this.f1197g.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
            this.f1197g.setInputType(3);
            this.f1197g.setKeyListener(DigitsKeyListener.getInstance("1234567890"));
        } else if ((i5 == 1 && this.f1202m == 1) || (i5 == 2 && NiagramHiddenPasscode.type == 1)) {
            this.f1197g.setFilters(new InputFilter[0]);
            this.f1197g.setKeyListener(null);
            this.f1197g.setInputType(129);
        }
        this.f1197g.setTransformationMethod(PasswordTransformationMethod.getInstance());
    }

    @Override // org.telegram.ui.ActionBar.BaseFragment
    public View createView(Context context) {
        TextView textView;
        int i3;
        String str;
        EditTextBoldCursor editTextBoldCursor;
        int i4;
        if (this.f1201l != 3) {
            this.actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        }
        this.actionBar.setAllowOverlayTitle(false);
        this.actionBar.setActionBarMenuOnItemClick(new a());
        FrameLayout frameLayout = new FrameLayout(context);
        this.fragmentView = frameLayout;
        FrameLayout frameLayout2 = frameLayout;
        if (this.f1201l != 0) {
            ActionBarMenu actionBarMenuCreateMenu = this.actionBar.createMenu();
            actionBarMenuCreateMenu.addItemWithWidth(1, R.drawable.ic_ab_done, AndroidUtilities.dp(56.0f));
            TextView textView2 = new TextView(context);
            this.f1196f = textView2;
            textView2.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText6));
            if (this.f1201l != 1) {
                textView = this.f1196f;
                i3 = R.string.EnterCurrentPasscode;
                str = "EnterCurrentPasscode";
            } else if (NiagramHiddenPasscode.hash.length() != 0) {
                textView = this.f1196f;
                i3 = R.string.EnterNewPasscode;
                str = "EnterNewPasscode";
            } else {
                textView = this.f1196f;
                i3 = R.string.EnterNewFirstPasscode;
                str = "EnterNewFirstPasscode";
            }
            textView.setText(LocaleController.getString(str, i3));
            this.f1196f.setTextSize(1, 18.0f);
            this.f1196f.setGravity(1);
            frameLayout2.addView(this.f1196f, LayoutHelper.createFrame(-2, -2.0f, 1, 0.0f, 38.0f, 0.0f, 0.0f));
            EditTextBoldCursor editTextBoldCursor2 = new EditTextBoldCursor(context);
            this.f1197g = editTextBoldCursor2;
            editTextBoldCursor2.setTextSize(1, 20.0f);
            EditTextBoldCursor editTextBoldCursor3 = this.f1197g;
            int i5 = Theme.key_windowBackgroundWhiteBlackText;
            editTextBoldCursor3.setTextColor(Theme.getColor(i5));
            this.f1197g.setBackgroundDrawable(Theme.createEditTextDrawable(context, false));
            this.f1197g.setMaxLines(1);
            this.f1197g.setLines(1);
            this.f1197g.setGravity(1);
            this.f1197g.setSingleLine(true);
            if (this.f1201l == 1) {
                this.f1203n = 0;
                editTextBoldCursor = this.f1197g;
                i4 = 5;
            } else {
                this.f1203n = 1;
                editTextBoldCursor = this.f1197g;
                i4 = 6;
            }
            editTextBoldCursor.setImeOptions(i4);
            this.f1197g.setTransformationMethod(PasswordTransformationMethod.getInstance());
            this.f1197g.setTypeface(Typeface.DEFAULT);
            this.f1197g.setCursorColor(Theme.getColor(i5));
            this.f1197g.setCursorSize(AndroidUtilities.dp(20.0f));
            this.f1197g.setCursorWidth(1.5f);
            frameLayout2.addView(this.f1197g, LayoutHelper.createFrame(-1, 36.0f, 51, 40.0f, 90.0f, 40.0f, 0.0f));
            this.f1197g.setOnEditorActionListener(new TextView.OnEditorActionListener() { // from class: com.bgram.components.t4
                @Override // android.widget.TextView.OnEditorActionListener
                public final boolean onEditorAction(TextView textView3, int i6, KeyEvent keyEvent) {
                    return NiagramHiddenPasscodeActivity.this.v(textView3, i6, keyEvent);
                }
            });
            this.f1197g.addTextChangedListener(new b());
            this.f1197g.setCustomSelectionActionModeCallback(new c(this));
            if (this.f1201l == 1) {
                frameLayout2.setTag(Integer.valueOf(Theme.key_windowBackgroundWhite));
                ActionBarMenuItem actionBarMenuItem = new ActionBarMenuItem(context, actionBarMenuCreateMenu, 0, 0);
                this.f1199j = actionBarMenuItem;
                actionBarMenuItem.setSubMenuOpenSide(1);
                this.f1199j.addSubItem(2, LocaleController.getString("PasscodePIN", R.string.PasscodePIN));
                this.f1199j.addSubItem(3, LocaleController.getString("PasscodePassword", R.string.PasscodePassword));
                this.actionBar.addView(this.f1199j, LayoutHelper.createFrame(-2, -1.0f, 51, AndroidUtilities.isTablet() ? 64.0f : 56.0f, 0.0f, 40.0f, 0.0f));
                this.f1199j.setOnClickListener(new View.OnClickListener() { // from class: com.bgram.components.s4
                    @Override // android.view.View.OnClickListener
                    public final void onClick(View view) {
                        NiagramHiddenPasscodeActivity.this.onPasscodeTypeClick(view);
                    }
                });
                TextView textView3 = new TextView(context);
                this.f1198h = textView3;
                textView3.setGravity(3);
                this.f1198h.setSingleLine(true);
                this.f1198h.setLines(1);
                this.f1198h.setMaxLines(1);
                this.f1198h.setEllipsize(TextUtils.TruncateAt.END);
                TextView textView4 = this.f1198h;
                int i6 = Theme.key_actionBarDefaultTitle;
                textView4.setTextColor(Theme.getColor(i6));
                this.f1198h.setTypeface(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM));
                Drawable drawableMutate = context.getResources().getDrawable(R.drawable.ic_arrow_drop_down).mutate();
                this.f1200k = drawableMutate;
                drawableMutate.setColorFilter(new PorterDuffColorFilter(Theme.getColor(i6), PorterDuff.Mode.MULTIPLY));
                this.f1198h.setCompoundDrawablesWithIntrinsicBounds((Drawable) null, (Drawable) null, this.f1200k, (Drawable) null);
                this.f1198h.setCompoundDrawablePadding(AndroidUtilities.dp(4.0f));
                this.f1198h.setPadding(0, 0, AndroidUtilities.dp(10.0f), 0);
                this.f1199j.addView(this.f1198h, LayoutHelper.createFrame(-2, -2.0f, 16, 16.0f, 0.0f, 0.0f, 1.0f));
            } else {
                this.actionBar.setTitle(LocaleController.getString("Passcode", R.string.Passcode));
            }
            x();
        } else {
            this.actionBar.setTitle(LocaleController.getString("Passcode", R.string.Passcode));
            int i7 = Theme.key_windowBackgroundGray;
            frameLayout2.setTag(Integer.valueOf(i7));
            frameLayout2.setBackgroundColor(Theme.getColor(i7));
            RecyclerListView recyclerListView = new RecyclerListView(context);
            this.f1195d = recyclerListView;
            recyclerListView.setLayoutManager(new d(this, context, 1, false));
            this.f1195d.setVerticalScrollBarEnabled(false);
            this.f1195d.setItemAnimator(null);
            this.f1195d.setLayoutAnimation(null);
            frameLayout2.addView(this.f1195d, LayoutHelper.createFrame(-1, -1.0f));
            RecyclerListView recyclerListView2 = this.f1195d;
            f fVar = new f(context);
            this.f1194c = fVar;
            recyclerListView2.setAdapter(fVar);
            this.f1195d.setOnItemClickListener(new RecyclerListView.OnItemClickListener() { // from class: com.bgram.components.v4
                @Override // org.telegram.ui.Components.RecyclerListView.OnItemClickListener
                public final void onItemClick(View view, int i8) {
                    NiagramHiddenPasscodeActivity.this.onSettingsRowClick(view, i8);
                }
            });
        }
        return this.fragmentView;
    }

    @Override // org.telegram.messenger.NotificationCenter.NotificationCenterDelegate
    public void didReceivedNotification(int i3, int i4, Object... objArr) {
        if (i3 == NotificationCenter.niagramHiddenPasscodeChanged && this.f1201l == 0) {
            updateRows();
            f fVar = this.f1194c;
            if (fVar != null) {
                fVar.notifyDataSetChanged();
            }
        }
    }

    @Override // org.telegram.ui.ActionBar.BaseFragment
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        ArrayList<ThemeDescription> arrayList = new ArrayList<>();
        int i3 = Theme.key_windowBackgroundWhite;
        arrayList.add(new ThemeDescription(this.f1195d, ThemeDescription.FLAG_CELLBACKGROUNDCOLOR, new Class[]{TextCheckCell.class, TextSettingsCell.class}, null, null, null, i3));
        arrayList.add(new ThemeDescription(this.fragmentView, ThemeDescription.FLAG_BACKGROUND | ThemeDescription.FLAG_CHECKTAG, null, null, null, null, i3));
        arrayList.add(new ThemeDescription(this.fragmentView, ThemeDescription.FLAG_CHECKTAG | ThemeDescription.FLAG_BACKGROUND, null, null, null, null, Theme.key_windowBackgroundGray));
        ActionBar actionBar = this.actionBar;
        int i4 = ThemeDescription.FLAG_BACKGROUND;
        int i5 = Theme.key_actionBarDefault;
        arrayList.add(new ThemeDescription(actionBar, i4, null, null, null, null, i5));
        arrayList.add(new ThemeDescription(this.f1195d, ThemeDescription.FLAG_LISTGLOWCOLOR, null, null, null, null, i5));
        arrayList.add(new ThemeDescription(this.actionBar, ThemeDescription.FLAG_AB_ITEMSCOLOR, null, null, null, null, Theme.key_actionBarDefaultIcon));
        ActionBar actionBar2 = this.actionBar;
        int i6 = ThemeDescription.FLAG_AB_TITLECOLOR;
        int i7 = Theme.key_actionBarDefaultTitle;
        arrayList.add(new ThemeDescription(actionBar2, i6, null, null, null, null, i7));
        arrayList.add(new ThemeDescription(this.actionBar, ThemeDescription.FLAG_AB_SELECTORCOLOR, null, null, null, null, Theme.key_actionBarDefaultSelector));
        arrayList.add(new ThemeDescription(this.actionBar, ThemeDescription.FLAG_AB_SUBMENUBACKGROUND, null, null, null, null, Theme.key_actionBarDefaultSubmenuBackground));
        arrayList.add(new ThemeDescription(this.actionBar, ThemeDescription.FLAG_AB_SUBMENUITEM, null, null, null, null, Theme.key_actionBarDefaultSubmenuItem));
        arrayList.add(new ThemeDescription(this.actionBar, ThemeDescription.FLAG_IMAGECOLOR | ThemeDescription.FLAG_AB_SUBMENUITEM, null, null, null, null, Theme.key_actionBarDefaultSubmenuItemIcon));
        arrayList.add(new ThemeDescription(this.f1195d, ThemeDescription.FLAG_SELECTOR, null, null, null, null, Theme.key_listSelector));
        arrayList.add(new ThemeDescription(this.f1195d, 0, new Class[]{View.class}, Theme.dividerPaint, null, null, Theme.key_divider));
        arrayList.add(new ThemeDescription(this.f1196f, ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_windowBackgroundWhiteGrayText6));
        EditTextBoldCursor editTextBoldCursor = this.f1197g;
        int i8 = ThemeDescription.FLAG_TEXTCOLOR;
        int i9 = Theme.key_windowBackgroundWhiteBlackText;
        arrayList.add(new ThemeDescription(editTextBoldCursor, i8, null, null, null, null, i9));
        arrayList.add(new ThemeDescription(this.f1197g, ThemeDescription.FLAG_BACKGROUNDFILTER, null, null, null, null, Theme.key_windowBackgroundWhiteInputField));
        arrayList.add(new ThemeDescription(this.f1197g, ThemeDescription.FLAG_DRAWABLESELECTEDSTATE | ThemeDescription.FLAG_BACKGROUNDFILTER, null, null, null, null, Theme.key_windowBackgroundWhiteInputFieldActivated));
        arrayList.add(new ThemeDescription(this.f1198h, ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, i7));
        arrayList.add(new ThemeDescription(this.f1198h, 0, null, null, new Drawable[]{this.f1200k}, null, i7));
        arrayList.add(new ThemeDescription(this.f1195d, 0, new Class[]{TextCheckCell.class}, new String[]{"textView"}, (Paint[]) null, (Drawable[]) null, (ThemeDescription.ThemeDescriptionDelegate) null, i9));
        arrayList.add(new ThemeDescription(this.f1195d, 0, new Class[]{TextCheckCell.class}, new String[]{"checkBox"}, (Paint[]) null, (Drawable[]) null, (ThemeDescription.ThemeDescriptionDelegate) null, Theme.key_switchTrack));
        arrayList.add(new ThemeDescription(this.f1195d, 0, new Class[]{TextCheckCell.class}, new String[]{"checkBox"}, (Paint[]) null, (Drawable[]) null, (ThemeDescription.ThemeDescriptionDelegate) null, Theme.key_switchTrackChecked));
        arrayList.add(new ThemeDescription(this.f1195d, ThemeDescription.FLAG_CHECKTAG, new Class[]{TextSettingsCell.class}, new String[]{"textView"}, (Paint[]) null, (Drawable[]) null, (ThemeDescription.ThemeDescriptionDelegate) null, i9));
        arrayList.add(new ThemeDescription(this.f1195d, ThemeDescription.FLAG_CHECKTAG, new Class[]{TextSettingsCell.class}, new String[]{"textView"}, (Paint[]) null, (Drawable[]) null, (ThemeDescription.ThemeDescriptionDelegate) null, Theme.key_windowBackgroundWhiteGrayText7));
        arrayList.add(new ThemeDescription(this.f1195d, 0, new Class[]{TextSettingsCell.class}, new String[]{"valueTextView"}, (Paint[]) null, (Drawable[]) null, (ThemeDescription.ThemeDescriptionDelegate) null, Theme.key_windowBackgroundWhiteValueText));
        arrayList.add(new ThemeDescription(this.f1195d, ThemeDescription.FLAG_BACKGROUNDFILTER, new Class[]{TextInfoPrivacyCell.class}, null, null, null, Theme.key_windowBackgroundGrayShadow));
        arrayList.add(new ThemeDescription(this.f1195d, 0, new Class[]{TextInfoPrivacyCell.class}, new String[]{"textView"}, (Paint[]) null, (Drawable[]) null, (ThemeDescription.ThemeDescriptionDelegate) null, Theme.key_windowBackgroundWhiteGrayText4));
        return arrayList;
    }

    @Override // org.telegram.ui.ActionBar.BaseFragment
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        RecyclerListView recyclerListView = this.f1195d;
        if (recyclerListView != null) {
            recyclerListView.getViewTreeObserver().addOnPreDrawListener(new e());
        }
    }

    @Override // org.telegram.ui.ActionBar.BaseFragment
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        updateRows();
        if (this.f1201l != 0) {
            return true;
        }
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.niagramHiddenPasscodeChanged);
        return true;
    }

    @Override // org.telegram.ui.ActionBar.BaseFragment
    public void onFragmentDestroy() {
        niagramCredentialRequest++; f1204o = ""; if (f1197g != null) f1197g.setText("");
        super.onFragmentDestroy();
        if (this.f1201l == 0) {
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.niagramHiddenPasscodeChanged);
        }
    }

    @Override // org.telegram.ui.ActionBar.BaseFragment
    public void onResume() {
        super.onResume();
        NiagramHiddenPasscode.refreshRetry();
        f fVar = this.f1194c;
        if (fVar != null) {
            fVar.notifyDataSetChanged();
        }
        if (this.f1201l != 0) {
            AndroidUtilities.runOnUIThread(new Runnable() { // from class: com.bgram.components.u4
                @Override // java.lang.Runnable
                public final void run() {
                    NiagramHiddenPasscodeActivity.this.w();
                }
            }, 200L);
        }
        fixLayoutInternal();
    }

    @Override // org.telegram.ui.ActionBar.BaseFragment
    public void onTransitionAnimationEnd(boolean z2, boolean z3) {
        if (!z2 || this.f1201l == 0) {
            return;
        }
        AndroidUtilities.showKeyboard(this.f1197g);
    }
}
