package org.telegram.ui.Components;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.os.Vibrator;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.util.Property;
import android.view.ActionMode;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import androidx.annotation.IdRes;
import androidx.core.os.CancellationSignal;



import java.util.ArrayList;
import java.util.Locale;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.support.fingerprint.FingerprintManagerCompat;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackgroundGradientDrawable;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.Easings;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.MotionBackgroundDrawable;
import org.telegram.ui.Components.RLottieImageView;
import org.telegram.messenger.NiagramHiddenPasscode;

/* JADX INFO: loaded from: classes.dex */
public class NiagramHiddenPasscodeView extends FrameLayout {

    @IdRes
    private static final int[] H = {R.id.passcode_btn_0, R.id.passcode_btn_1, R.id.passcode_btn_2, R.id.passcode_btn_3, R.id.passcode_btn_4, R.id.passcode_btn_5, R.id.passcode_btn_6, R.id.passcode_btn_7, R.id.passcode_btn_8, R.id.passcode_btn_9, R.id.passcode_btn_backspace, R.id.passcode_btn_fingerprint};
    private RLottieImageView A;
    private Rect B;
    private l C;
    private ArrayList<k> D;
    private Runnable E;
    private int F;
    private int[] G;

    /* JADX INFO: renamed from: c, reason: collision with root package name */
    private Drawable f23682c;

    /* JADX INFO: renamed from: d, reason: collision with root package name */
    private FrameLayout f23683d;

    /* JADX INFO: renamed from: f, reason: collision with root package name */
    private ArrayList<TextView> f23684f;

    /* JADX INFO: renamed from: g, reason: collision with root package name */
    private ArrayList<TextView> f23685g;

    /* JADX INFO: renamed from: h, reason: collision with root package name */
    private ArrayList<FrameLayout> f23686h;

    /* JADX INFO: renamed from: j, reason: collision with root package name */
    private FrameLayout f23687j;

    /* JADX INFO: renamed from: k, reason: collision with root package name */
    private ImageView f23688k;

    /* JADX INFO: renamed from: l, reason: collision with root package name */
    private ImageView f23689l;

    /* JADX INFO: renamed from: m, reason: collision with root package name */
    private EditTextBoldCursor f23690m;

    /* JADX INFO: renamed from: n, reason: collision with root package name */
    private j f23691n;

    /* JADX INFO: renamed from: o, reason: collision with root package name */
    private FrameLayout f23692o;

    /* JADX INFO: renamed from: p, reason: collision with root package name */
    private TextView f23693p;

    /* JADX INFO: renamed from: q, reason: collision with root package name */
    private TextView f23694q;

    /* JADX INFO: renamed from: r, reason: collision with root package name */
    private ImageView f23695r;

    /* JADX INFO: renamed from: s, reason: collision with root package name */
    private ImageView f23696s;

    /* JADX INFO: renamed from: t, reason: collision with root package name */
    private int f23697t;

    /* JADX INFO: renamed from: u, reason: collision with root package name */
    private CancellationSignal f23698u;

    /* JADX INFO: renamed from: v, reason: collision with root package name */
    private ImageView f23699v;

    /* JADX INFO: renamed from: w, reason: collision with root package name */
    private TextView f23700w;

    /* JADX INFO: renamed from: x, reason: collision with root package name */
    private boolean f23701x;

    /* JADX INFO: renamed from: y, reason: collision with root package name */
    private AlertDialog f23702y;

    /* JADX INFO: renamed from: z, reason: collision with root package name */
    private int f23703z;

    class a extends FrameLayout {

        /* JADX INFO: renamed from: c, reason: collision with root package name */
        private Paint f23704c;

        a(Context context) {
            super(context);
            this.f23704c = new Paint();
        }

        @Override // android.view.View
        protected void onDraw(Canvas canvas) {
            if (NiagramHiddenPasscodeView.this.f23682c != null) {
                if ((NiagramHiddenPasscodeView.this.f23682c instanceof MotionBackgroundDrawable) || (NiagramHiddenPasscodeView.this.f23682c instanceof ColorDrawable) || (NiagramHiddenPasscodeView.this.f23682c instanceof GradientDrawable)) {
                    NiagramHiddenPasscodeView.this.f23682c.setBounds(0, 0, getMeasuredWidth(), getMeasuredHeight());
                } else {
                    float fMax = Math.max(getMeasuredWidth() / NiagramHiddenPasscodeView.this.f23682c.getIntrinsicWidth(), (getMeasuredHeight() + NiagramHiddenPasscodeView.this.f23697t) / NiagramHiddenPasscodeView.this.f23682c.getIntrinsicHeight());
                    int iCeil = (int) Math.ceil(NiagramHiddenPasscodeView.this.f23682c.getIntrinsicWidth() * fMax);
                    int iCeil2 = (int) Math.ceil(NiagramHiddenPasscodeView.this.f23682c.getIntrinsicHeight() * fMax);
                    int measuredWidth = (getMeasuredWidth() - iCeil) / 2;
                    int measuredHeight = ((getMeasuredHeight() - iCeil2) + NiagramHiddenPasscodeView.this.f23697t) / 2;
                    NiagramHiddenPasscodeView.this.f23682c.setBounds(measuredWidth, measuredHeight, iCeil + measuredWidth, iCeil2 + measuredHeight);
                }
                NiagramHiddenPasscodeView.this.f23682c.draw(canvas);
            } else {
                super.onDraw(canvas);
            }
            canvas.drawRect(0.0f, 0.0f, getMeasuredWidth(), getMeasuredHeight(), this.f23704c);
        }

        @Override // android.view.View
        public void setBackgroundColor(int i3) {
            this.f23704c.setColor(i3);
        }
    }

    class b implements TextWatcher {
        b() {
        }

        @Override // android.text.TextWatcher
        public void afterTextChanged(Editable editable) {
            if (NiagramHiddenPasscodeView.this.f23690m.length() == 4 && NiagramHiddenPasscode.type == 0) {
                NiagramHiddenPasscodeView.this.P(false);
            }
        }

        @Override // android.text.TextWatcher
        public void beforeTextChanged(CharSequence charSequence, int i3, int i4, int i5) {
            if (NiagramHiddenPasscodeView.this.f23682c instanceof MotionBackgroundDrawable) {
                if (i4 == 0 && i5 == 1) {
                    ((MotionBackgroundDrawable) NiagramHiddenPasscodeView.this.f23682c).switchToNextPosition(true);
                } else if (i4 == 1 && i5 == 0) {
                    ((MotionBackgroundDrawable) NiagramHiddenPasscodeView.this.f23682c).switchToPrevPosition(true);
                }
            }
        }

        @Override // android.text.TextWatcher
        public void onTextChanged(CharSequence charSequence, int i3, int i4, int i5) {
        }
    }

    class c implements ActionMode.Callback {
        c(NiagramHiddenPasscodeView n0Var) {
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

    class d extends FrameLayout {
        d(NiagramHiddenPasscodeView n0Var, Context context) {
            super(context);
        }

        @Override // android.view.View
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo accessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(accessibilityNodeInfo);
            accessibilityNodeInfo.setClassName("android.widget.Button");
        }
    }

    class e extends AnimatorListenerAdapter {
        e() {
        }

        @Override // android.animation.AnimatorListenerAdapter, android.animation.Animator.AnimatorListener
        public void onAnimationEnd(Animator animator) {
            NiagramHiddenPasscodeView.this.setVisibility(8);
        }
    }

    class f extends AnimatorListenerAdapter {

        /* JADX INFO: renamed from: c, reason: collision with root package name */
        final /* synthetic */ int f23708c;

        /* JADX INFO: renamed from: d, reason: collision with root package name */
        final /* synthetic */ float f23709d;

        f(int i3, float f3) {
            this.f23708c = i3;
            this.f23709d = f3;
        }

        @Override // android.animation.AnimatorListenerAdapter, android.animation.Animator.AnimatorListener
        public void onAnimationEnd(Animator animator) {
            NiagramHiddenPasscodeView n0Var = NiagramHiddenPasscodeView.this;
            int i3 = this.f23708c;
            n0Var.R(i3 == 5 ? 0.0f : -this.f23709d, i3 + 1);
        }
    }

    class g implements Runnable {
        g() {
        }

        @Override // java.lang.Runnable
        public void run() {
            if (niagramDisposed || !isAttachedToWindow()) return;
            NiagramHiddenPasscodeView.this.D();
            if (NiagramHiddenPasscode.retryMillis > 0) AndroidUtilities.runOnUIThread(NiagramHiddenPasscodeView.this.E, 100L);
        }
    }

    class h extends FingerprintManagerCompat.AuthenticationCallback {
        h() {
        }

        @Override // org.telegram.messenger.support.fingerprint.FingerprintManagerCompat.AuthenticationCallback
        public void onAuthenticationError(int i3, CharSequence charSequence) {
            if (i3 != 10) {
                if (NiagramHiddenPasscodeView.this.f23701x || i3 == 5) {
                    return;
                }
                NiagramHiddenPasscodeView.this.S(charSequence);
                return;
            }
            try {
                if (NiagramHiddenPasscodeView.this.f23702y.isShowing()) {
                    NiagramHiddenPasscodeView.this.f23702y.dismiss();
                }
            } catch (Exception e3) {
                FileLog.e(e3);
            }
            NiagramHiddenPasscodeView.this.f23702y = null;
        }

        @Override // org.telegram.messenger.support.fingerprint.FingerprintManagerCompat.AuthenticationCallback
        public void onAuthenticationFailed() {
            NiagramHiddenPasscodeView.this.S(LocaleController.getString("FingerprintNotRecognized", R.string.FingerprintNotRecognized));
        }

        @Override // org.telegram.messenger.support.fingerprint.FingerprintManagerCompat.AuthenticationCallback
        public void onAuthenticationHelp(int i3, CharSequence charSequence) {
            NiagramHiddenPasscodeView.this.S(charSequence);
        }

        @Override // org.telegram.messenger.support.fingerprint.FingerprintManagerCompat.AuthenticationCallback
        public void onAuthenticationSucceeded(FingerprintManagerCompat.AuthenticationResult authenticationResult) {
            try {
                if (NiagramHiddenPasscodeView.this.f23702y.isShowing()) {
                    NiagramHiddenPasscodeView.this.f23702y.dismiss();
                }
            } catch (Exception e3) {
                FileLog.e(e3);
            }
            NiagramHiddenPasscodeView.this.f23702y = null;
            NiagramHiddenPasscodeView.this.P(true);
        }
    }

    class i implements ViewTreeObserver.OnGlobalLayoutListener {

        /* JADX INFO: renamed from: c, reason: collision with root package name */
        final /* synthetic */ int f23713c;

        /* JADX INFO: renamed from: d, reason: collision with root package name */
        final /* synthetic */ int f23714d;

        /* JADX INFO: renamed from: f, reason: collision with root package name */
        final /* synthetic */ Runnable f23715f;

        class a extends AnimatorListenerAdapter {

            /* JADX INFO: renamed from: c, reason: collision with root package name */
            final /* synthetic */ AnimatorSet f23717c;

            a(i iVar, AnimatorSet animatorSet) {
                this.f23717c = animatorSet;
            }

            @Override // android.animation.AnimatorListenerAdapter, android.animation.Animator.AnimatorListener
            public void onAnimationEnd(Animator animator) {
                AnimatorSet animatorSet = this.f23717c;
                if (animatorSet != null) {
                    animatorSet.start();
                }
            }
        }

        class b extends AnimatorListenerAdapter {
            b() {
            }

            @Override // android.animation.AnimatorListenerAdapter, android.animation.Animator.AnimatorListener
            public void onAnimationEnd(Animator animator) {
                Runnable runnable = i.this.f23715f;
                if (runnable != null) {
                    runnable.run();
                }
                if (NiagramHiddenPasscode.type != 1 || NiagramHiddenPasscodeView.this.f23694q.getVisibility() == 0 || NiagramHiddenPasscodeView.this.f23690m == null) {
                    return;
                }
                NiagramHiddenPasscodeView.this.f23690m.requestFocus();
                AndroidUtilities.showKeyboard(NiagramHiddenPasscodeView.this.f23690m);
            }
        }

        i(int i3, int i4, Runnable runnable) {
            this.f23713c = i3;
            this.f23714d = i4;
            this.f23715f = runnable;
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void c() {
            NiagramHiddenPasscodeView.this.A.performHapticFeedback(3, 2);
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void d(double d3, ValueAnimator valueAnimator) {
            double animatedFraction = d3 * ((double) valueAnimator.getAnimatedFraction());
            int i3 = 0;
            while (i3 < NiagramHiddenPasscodeView.this.D.size()) {
                k kVar = (k) NiagramHiddenPasscodeView.this.D.get(i3);
                if (kVar.f23731b <= animatedFraction) {
                    kVar.f23730a.start();
                    NiagramHiddenPasscodeView.this.D.remove(i3);
                    i3--;
                }
                i3++;
            }
        }

        @Override // android.view.ViewTreeObserver.OnGlobalLayoutListener
        public void onGlobalLayout() {
            int i3;
            int i4;
            int iDp;
            AnimatorSet animatorSet;
            char c3;
            int i5;
            float f3 = 1.0f;
            NiagramHiddenPasscodeView.this.setAlpha(1.0f);
            NiagramHiddenPasscodeView.this.getViewTreeObserver().removeOnGlobalLayoutListener(this);
            float f4 = 0.0f;
            NiagramHiddenPasscodeView.this.A.setProgress(0.0f);
            NiagramHiddenPasscodeView.this.A.playAnimation();
            AndroidUtilities.runOnUIThread(new Runnable() { // from class: y.p0
                @Override // java.lang.Runnable
                public final void run() {
                    i.this.c();
                }
            }, 350L);
            AnimatorSet animatorSet2 = new AnimatorSet();
            ArrayList arrayList = new ArrayList();
            Point point = AndroidUtilities.displaySize;
            int i6 = point.x;
            int i7 = point.y;
            int i8 = Build.VERSION.SDK_INT;
            char c4 = 0;
            int i9 = i7 + (i8 >= 21 ? AndroidUtilities.statusBarHeight : 0);
            if (i8 >= 21) {
                int i10 = this.f23713c;
                int i11 = (i6 - i10) * (i6 - i10);
                int i12 = this.f23714d;
                double dSqrt = Math.sqrt(i11 + ((i9 - i12) * (i9 - i12)));
                int i13 = this.f23713c;
                int i14 = this.f23714d;
                double dSqrt2 = Math.sqrt((i13 * i13) + ((i9 - i14) * (i9 - i14)));
                int i15 = this.f23713c;
                int i16 = this.f23714d;
                double dSqrt3 = Math.sqrt((i15 * i15) + (i16 * i16));
                int i17 = this.f23713c;
                int i18 = (i6 - i17) * (i6 - i17);
                int i19 = this.f23714d;
                final double dMax = Math.max(Math.max(Math.max(dSqrt, dSqrt2), dSqrt3), Math.sqrt(i18 + (i19 * i19)));
                NiagramHiddenPasscodeView.this.D.clear();
                int childCount = NiagramHiddenPasscodeView.this.f23683d.getChildCount();
                int i20 = -1;
                int i21 = -1;
                while (i21 < childCount) {
                    NiagramHiddenPasscodeView n0Var = NiagramHiddenPasscodeView.this;
                    View childAt = i21 == i20 ? n0Var.f23693p : n0Var.f23683d.getChildAt(i21);
                    if ((childAt instanceof TextView) || (childAt instanceof ImageView)) {
                        childAt.setScaleX(0.7f);
                        childAt.setScaleY(0.7f);
                        childAt.setAlpha(f4);
                        k kVar = new k(null);
                        childAt.getLocationInWindow(NiagramHiddenPasscodeView.this.G);
                        int measuredWidth = NiagramHiddenPasscodeView.this.G[c4] + (childAt.getMeasuredWidth() / 2);
                        int measuredHeight = NiagramHiddenPasscodeView.this.G[1] + (childAt.getMeasuredHeight() / 2);
                        int i22 = this.f23713c;
                        int i23 = (i22 - measuredWidth) * (i22 - measuredWidth);
                        int i24 = this.f23714d;
                        kVar.f23731b = ((float) Math.sqrt(i23 + ((i24 - measuredHeight) * (i24 - measuredHeight)))) - AndroidUtilities.dp(40.0f);
                        if (i21 != i20) {
                            animatorSet = new AnimatorSet();
                            Animator[] animatorArr = new Animator[2];
                            Property property = View.SCALE_X;
                            float[] fArr = new float[1];
                            fArr[c4] = f3;
                            animatorArr[c4] = ObjectAnimator.ofFloat(childAt, property, fArr);
                            Property property2 = View.SCALE_Y;
                            float[] fArr2 = new float[1];
                            fArr2[c4] = f3;
                            animatorArr[1] = ObjectAnimator.ofFloat(childAt, property2, fArr2);
                            animatorSet.playTogether(animatorArr);
                            animatorSet.setDuration(140L);
                            animatorSet.setInterpolator(new DecelerateInterpolator());
                        } else {
                            animatorSet = null;
                        }
                        kVar.f23730a = new AnimatorSet();
                        AnimatorSet animatorSet3 = kVar.f23730a;
                        Animator[] animatorArr2 = new Animator[3];
                        Property property3 = View.SCALE_X;
                        float[] fArr3 = new float[2];
                        fArr3[c4] = i21 == -1 ? 0.9f : 0.6f;
                        float f5 = 1.04f;
                        fArr3[1] = i21 == -1 ? 1.0f : 1.04f;
                        animatorArr2[c4] = ObjectAnimator.ofFloat(childAt, property3, fArr3);
                        Property property4 = View.SCALE_Y;
                        float[] fArr4 = new float[2];
                        fArr4[0] = i21 == -1 ? 0.9f : 0.6f;
                        if (i21 == -1) {
                            c3 = 1;
                            f5 = 1.0f;
                        } else {
                            c3 = 1;
                        }
                        fArr4[c3] = f5;
                        animatorArr2[c3] = ObjectAnimator.ofFloat(childAt, property4, fArr4);
                        animatorArr2[2] = ObjectAnimator.ofFloat(childAt, View.ALPHA, 0.0f, 1.0f);
                        animatorSet3.playTogether(animatorArr2);
                        kVar.f23730a.addListener(new a(this, animatorSet));
                        i5 = -1;
                        kVar.f23730a.setDuration(i21 == -1 ? 232L : 200L);
                        kVar.f23730a.setInterpolator(new DecelerateInterpolator());
                        NiagramHiddenPasscodeView.this.D.add(kVar);
                    } else {
                        childCount = childCount;
                        i5 = i20;
                    }
                    i21++;
                    i20 = i5;
                    childCount = childCount;
                    f3 = 1.0f;
                    f4 = 0.0f;
                    c4 = 0;
                }
                arrayList.add(ViewAnimationUtils.createCircularReveal(NiagramHiddenPasscodeView.this.f23692o, this.f23713c, this.f23714d, 0.0f, (float) dMax));
                ValueAnimator valueAnimatorOfFloat = ValueAnimator.ofFloat(0.0f, 1.0f);
                arrayList.add(valueAnimatorOfFloat);
                valueAnimatorOfFloat.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { // from class: y.o0
                    @Override // android.animation.ValueAnimator.AnimatorUpdateListener
                    public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                        i.this.d(dMax, valueAnimator);
                    }
                });
                animatorSet2.setInterpolator(Easings.easeInOutQuad);
                animatorSet2.setDuration(498L);
            } else {
                arrayList.add(ObjectAnimator.ofFloat(NiagramHiddenPasscodeView.this.f23692o, View.ALPHA, 0.0f, 1.0f));
                animatorSet2.setDuration(350L);
            }
            animatorSet2.playTogether(arrayList);
            animatorSet2.addListener(new b());
            animatorSet2.start();
            AnimatorSet animatorSet4 = new AnimatorSet();
            animatorSet4.setDuration(332L);
            int width = i6;
            int endX;
            if (!AndroidUtilities.isTablet() && NiagramHiddenPasscodeView.this.getContext().getResources().getConfiguration().orientation == 2) {
                if (NiagramHiddenPasscode.type == 0) width /= 2;
                endX = width / 2 - AndroidUtilities.dp(30.0f);
            } else {
                endX = width / 2 - AndroidUtilities.dp(29.0f);
            }
            animatorSet4.playTogether(
                    ObjectAnimator.ofFloat(NiagramHiddenPasscodeView.this.A, View.TRANSLATION_X, this.f23713c - AndroidUtilities.dp(29.0f), endX),
                    ObjectAnimator.ofFloat(NiagramHiddenPasscodeView.this.A, View.TRANSLATION_Y, this.f23714d - AndroidUtilities.dp(29.0f), NiagramHiddenPasscodeView.this.f23703z),
                    ObjectAnimator.ofFloat(NiagramHiddenPasscodeView.this.A, View.SCALE_X, 0.5f, 1.0f),
                    ObjectAnimator.ofFloat(NiagramHiddenPasscodeView.this.A, View.SCALE_Y, 0.5f, 1.0f));
            animatorSet4.setInterpolator(CubicBezierInterpolator.EASE_OUT);
            animatorSet4.start();
        }
    }

    private static class j extends FrameLayout {

        /* JADX INFO: renamed from: c, reason: collision with root package name */
        private ArrayList<TextView> f23719c;

        /* JADX INFO: renamed from: d, reason: collision with root package name */
        private ArrayList<TextView> f23720d;

        /* JADX INFO: renamed from: f, reason: collision with root package name */
        private StringBuilder f23721f;

        /* JADX INFO: renamed from: g, reason: collision with root package name */
        private AnimatorSet f23722g;

        /* JADX INFO: renamed from: h, reason: collision with root package name */
        private Runnable f23723h;

        class a implements Runnable {

            /* JADX INFO: renamed from: c, reason: collision with root package name */
            final /* synthetic */ int f23724c;

            /* JADX INFO: renamed from: y.NiagramHiddenPasscodeView$j$a$a, reason: collision with other inner class name */
            class C0158a extends AnimatorListenerAdapter {
                C0158a() {
                }

                @Override // android.animation.AnimatorListenerAdapter, android.animation.Animator.AnimatorListener
                public void onAnimationEnd(Animator animator) {
                    if (j.this.f23722g == null || !j.this.f23722g.equals(animator)) {
                        return;
                    }
                    j.this.f23722g = null;
                }
            }

            a(int i3) {
                this.f23724c = i3;
            }

            @Override // java.lang.Runnable
            public void run() {
                if (j.this.f23723h != this) {
                    return;
                }
                ArrayList arrayList = new ArrayList();
                TextView textView = (TextView) j.this.f23719c.get(this.f23724c);
                arrayList.add(ObjectAnimator.ofFloat(textView, View.SCALE_X, 0.0f));
                arrayList.add(ObjectAnimator.ofFloat(textView, View.SCALE_Y, 0.0f));
                arrayList.add(ObjectAnimator.ofFloat(textView, View.ALPHA, 0.0f));
                TextView textView2 = (TextView) j.this.f23720d.get(this.f23724c);
                arrayList.add(ObjectAnimator.ofFloat(textView2, View.SCALE_X, 1.0f));
                arrayList.add(ObjectAnimator.ofFloat(textView2, View.SCALE_Y, 1.0f));
                arrayList.add(ObjectAnimator.ofFloat(textView2, View.ALPHA, 1.0f));
                j.this.f23722g = new AnimatorSet();
                j.this.f23722g.setDuration(150L);
                j.this.f23722g.playTogether(arrayList);
                j.this.f23722g.addListener(new C0158a());
                j.this.f23722g.start();
            }
        }

        class b extends AnimatorListenerAdapter {
            b() {
            }

            @Override // android.animation.AnimatorListenerAdapter, android.animation.Animator.AnimatorListener
            public void onAnimationEnd(Animator animator) {
                if (j.this.f23722g == null || !j.this.f23722g.equals(animator)) {
                    return;
                }
                j.this.f23722g = null;
            }
        }

        class c extends AnimatorListenerAdapter {
            c() {
            }

            @Override // android.animation.AnimatorListenerAdapter, android.animation.Animator.AnimatorListener
            public void onAnimationEnd(Animator animator) {
                if (j.this.f23722g == null || !j.this.f23722g.equals(animator)) {
                    return;
                }
                j.this.f23722g = null;
            }
        }

        class d extends AnimatorListenerAdapter {
            d() {
            }

            @Override // android.animation.AnimatorListenerAdapter, android.animation.Animator.AnimatorListener
            public void onAnimationEnd(Animator animator) {
                if (j.this.f23722g == null || !j.this.f23722g.equals(animator)) {
                    return;
                }
                j.this.f23722g = null;
            }
        }

        public j(Context context) {
            super(context);
            this.f23719c = new ArrayList<>(4);
            this.f23720d = new ArrayList<>(4);
            this.f23721f = new StringBuilder(4);
            for (int i3 = 0; i3 < 4; i3++) {
                TextView textView = new TextView(context);
                textView.setTextColor(-1);
                textView.setTextSize(1, 36.0f);
                textView.setGravity(17);
                textView.setAlpha(0.0f);
                textView.setPivotX(AndroidUtilities.dp(25.0f));
                textView.setPivotY(AndroidUtilities.dp(25.0f));
                addView(textView, LayoutHelper.createFrame(50, 50, 51));
                this.f23719c.add(textView);
                TextView textView2 = new TextView(context);
                textView2.setTextColor(-1);
                textView2.setTextSize(1, 36.0f);
                textView2.setGravity(17);
                textView2.setAlpha(0.0f);
                textView2.setText("•");
                textView2.setPivotX(AndroidUtilities.dp(25.0f));
                textView2.setPivotY(AndroidUtilities.dp(25.0f));
                addView(textView2, LayoutHelper.createFrame(50, 50, 51));
                this.f23720d.add(textView2);
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public void h(boolean z2) {
            if (this.f23721f.length() == 0) {
                return;
            }
            Runnable runnable = this.f23723h;
            if (runnable != null) {
                AndroidUtilities.cancelRunOnUIThread(runnable);
                this.f23723h = null;
            }
            AnimatorSet animatorSet = this.f23722g;
            if (animatorSet != null) {
                animatorSet.cancel();
                this.f23722g = null;
            }
            StringBuilder sb = this.f23721f;
            sb.delete(0, sb.length());
            if (!z2) {
                for (int i3 = 0; i3 < 4; i3++) {
                    this.f23719c.get(i3).setAlpha(0.0f);
                    this.f23720d.get(i3).setAlpha(0.0f);
                }
                return;
            }
            ArrayList arrayList = new ArrayList();
            for (int i4 = 0; i4 < 4; i4++) {
                TextView textView = this.f23719c.get(i4);
                if (textView.getAlpha() != 0.0f) {
                    arrayList.add(ObjectAnimator.ofFloat(textView, View.SCALE_X, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView, View.SCALE_Y, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView, View.ALPHA, 0.0f));
                }
                TextView textView2 = this.f23720d.get(i4);
                if (textView2.getAlpha() != 0.0f) {
                    arrayList.add(ObjectAnimator.ofFloat(textView2, View.SCALE_X, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView2, View.SCALE_Y, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView2, View.ALPHA, 0.0f));
                }
            }
            AnimatorSet animatorSet2 = new AnimatorSet();
            this.f23722g = animatorSet2;
            animatorSet2.setDuration(150L);
            this.f23722g.playTogether(arrayList);
            this.f23722g.addListener(new d());
            this.f23722g.start();
        }

        private int k(int i3) {
            return (((getMeasuredWidth() - (this.f23721f.length() * AndroidUtilities.dp(30.0f))) / 2) + (i3 * AndroidUtilities.dp(30.0f))) - AndroidUtilities.dp(10.0f);
        }

        public void g(String str) {
            if (this.f23721f.length() == 4) {
                return;
            }
            try {
                performHapticFeedback(3);
            } catch (Exception e3) {
                FileLog.e(e3);
            }
            ArrayList arrayList = new ArrayList();
            int length = this.f23721f.length();
            this.f23721f.append(str);
            TextView textView = this.f23719c.get(length);
            textView.setText(str);
            textView.setTranslationX(k(length));
            arrayList.add(ObjectAnimator.ofFloat(textView, View.SCALE_X, 0.0f, 1.0f));
            arrayList.add(ObjectAnimator.ofFloat(textView, View.SCALE_Y, 0.0f, 1.0f));
            arrayList.add(ObjectAnimator.ofFloat(textView, View.ALPHA, 0.0f, 1.0f));
            arrayList.add(ObjectAnimator.ofFloat(textView, View.TRANSLATION_Y, AndroidUtilities.dp(20.0f), 0.0f));
            TextView textView2 = this.f23720d.get(length);
            textView2.setTranslationX(k(length));
            textView2.setAlpha(0.0f);
            arrayList.add(ObjectAnimator.ofFloat(textView2, View.SCALE_X, 0.0f, 1.0f));
            arrayList.add(ObjectAnimator.ofFloat(textView2, View.SCALE_Y, 0.0f, 1.0f));
            arrayList.add(ObjectAnimator.ofFloat(textView2, View.TRANSLATION_Y, AndroidUtilities.dp(20.0f), 0.0f));
            for (int i3 = length + 1; i3 < 4; i3++) {
                TextView textView3 = this.f23719c.get(i3);
                if (textView3.getAlpha() != 0.0f) {
                    arrayList.add(ObjectAnimator.ofFloat(textView3, View.SCALE_X, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView3, View.SCALE_Y, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView3, View.ALPHA, 0.0f));
                }
                TextView textView4 = this.f23720d.get(i3);
                if (textView4.getAlpha() != 0.0f) {
                    arrayList.add(ObjectAnimator.ofFloat(textView4, View.SCALE_X, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView4, View.SCALE_Y, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView4, View.ALPHA, 0.0f));
                }
            }
            Runnable runnable = this.f23723h;
            if (runnable != null) {
                AndroidUtilities.cancelRunOnUIThread(runnable);
            }
            a aVar = new a(length);
            this.f23723h = aVar;
            AndroidUtilities.runOnUIThread(aVar, 1500L);
            for (int i4 = 0; i4 < length; i4++) {
                TextView textView5 = this.f23719c.get(i4);
                arrayList.add(ObjectAnimator.ofFloat(textView5, View.TRANSLATION_X, k(i4)));
                arrayList.add(ObjectAnimator.ofFloat(textView5, View.SCALE_X, 0.0f));
                arrayList.add(ObjectAnimator.ofFloat(textView5, View.SCALE_Y, 0.0f));
                arrayList.add(ObjectAnimator.ofFloat(textView5, View.ALPHA, 0.0f));
                arrayList.add(ObjectAnimator.ofFloat(textView5, View.TRANSLATION_Y, 0.0f));
                TextView textView6 = this.f23720d.get(i4);
                arrayList.add(ObjectAnimator.ofFloat(textView6, View.TRANSLATION_X, k(i4)));
                arrayList.add(ObjectAnimator.ofFloat(textView6, View.SCALE_X, 1.0f));
                arrayList.add(ObjectAnimator.ofFloat(textView6, View.SCALE_Y, 1.0f));
                arrayList.add(ObjectAnimator.ofFloat(textView6, View.ALPHA, 1.0f));
                arrayList.add(ObjectAnimator.ofFloat(textView6, View.TRANSLATION_Y, 0.0f));
            }
            AnimatorSet animatorSet = this.f23722g;
            if (animatorSet != null) {
                animatorSet.cancel();
            }
            AnimatorSet animatorSet2 = new AnimatorSet();
            this.f23722g = animatorSet2;
            animatorSet2.setDuration(150L);
            this.f23722g.playTogether(arrayList);
            this.f23722g.addListener(new b());
            this.f23722g.start();
        }

        public boolean i() {
            if (this.f23721f.length() == 0) {
                return false;
            }
            try {
                performHapticFeedback(3);
            } catch (Exception e3) {
                FileLog.e(e3);
            }
            ArrayList arrayList = new ArrayList();
            int length = this.f23721f.length() - 1;
            if (length != 0) {
                this.f23721f.deleteCharAt(length);
            }
            for (int i3 = length; i3 < 4; i3++) {
                TextView textView = this.f23719c.get(i3);
                if (textView.getAlpha() != 0.0f) {
                    arrayList.add(ObjectAnimator.ofFloat(textView, View.SCALE_X, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView, View.SCALE_Y, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView, View.ALPHA, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView, View.TRANSLATION_Y, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView, View.TRANSLATION_X, k(i3)));
                }
                TextView textView2 = this.f23720d.get(i3);
                if (textView2.getAlpha() != 0.0f) {
                    arrayList.add(ObjectAnimator.ofFloat(textView2, View.SCALE_X, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView2, View.SCALE_Y, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView2, View.ALPHA, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView2, View.TRANSLATION_Y, 0.0f));
                    arrayList.add(ObjectAnimator.ofFloat(textView2, View.TRANSLATION_X, k(i3)));
                }
            }
            if (length == 0) {
                this.f23721f.deleteCharAt(length);
            }
            for (int i4 = 0; i4 < length; i4++) {
                arrayList.add(ObjectAnimator.ofFloat(this.f23719c.get(i4), View.TRANSLATION_X, k(i4)));
                arrayList.add(ObjectAnimator.ofFloat(this.f23720d.get(i4), View.TRANSLATION_X, k(i4)));
            }
            Runnable runnable = this.f23723h;
            if (runnable != null) {
                AndroidUtilities.cancelRunOnUIThread(runnable);
                this.f23723h = null;
            }
            AnimatorSet animatorSet = this.f23722g;
            if (animatorSet != null) {
                animatorSet.cancel();
            }
            AnimatorSet animatorSet2 = new AnimatorSet();
            this.f23722g = animatorSet2;
            animatorSet2.setDuration(150L);
            this.f23722g.playTogether(arrayList);
            this.f23722g.addListener(new c());
            this.f23722g.start();
            return true;
        }

        public String j() {
            return this.f23721f.toString();
        }

        public int l() {
            return this.f23721f.length();
        }

        @Override // android.widget.FrameLayout, android.view.ViewGroup, android.view.View
        protected void onLayout(boolean z2, int i3, int i4, int i5, int i6) {
            Runnable runnable = this.f23723h;
            if (runnable != null) {
                AndroidUtilities.cancelRunOnUIThread(runnable);
                this.f23723h = null;
            }
            AnimatorSet animatorSet = this.f23722g;
            if (animatorSet != null) {
                animatorSet.cancel();
                this.f23722g = null;
            }
            for (int i7 = 0; i7 < 4; i7++) {
                if (i7 < this.f23721f.length()) {
                    TextView textView = this.f23719c.get(i7);
                    textView.setAlpha(0.0f);
                    textView.setScaleX(1.0f);
                    textView.setScaleY(1.0f);
                    textView.setTranslationY(0.0f);
                    textView.setTranslationX(k(i7));
                    TextView textView2 = this.f23720d.get(i7);
                    textView2.setAlpha(1.0f);
                    textView2.setScaleX(1.0f);
                    textView2.setScaleY(1.0f);
                    textView2.setTranslationY(0.0f);
                    textView2.setTranslationX(k(i7));
                } else {
                    this.f23719c.get(i7).setAlpha(0.0f);
                    this.f23720d.get(i7).setAlpha(0.0f);
                }
            }
            super.onLayout(z2, i3, i4, i5, i6);
        }
    }

    private static class k {

        /* JADX INFO: renamed from: a, reason: collision with root package name */
        private AnimatorSet f23730a;

        /* JADX INFO: renamed from: b, reason: collision with root package name */
        private float f23731b;

        private k() {
        }

        /* synthetic */ k(a aVar) {
            this();
        }
    }

    public interface l {
        void a();
    }

    public NiagramHiddenPasscodeView(Context context) {
        super(context);
        NiagramHiddenPasscode.load();
        int i3 = R.id.passcode_btn_0;
        String str;
        char c3 = 0;
        this.f23697t = 0;
        this.B = new Rect();
        this.D = new ArrayList<>();
        this.E = new g();
        this.G = new int[2];
        setWillNotDraw(false);
        setVisibility(8);
        a aVar = new a(context);
        this.f23692o = aVar;
        aVar.setWillNotDraw(false);
        int i4 = -1;
        addView(this.f23692o, LayoutHelper.createFrame(-1, -1.0f));
        RLottieImageView rLottieImageView = new RLottieImageView(context);
        this.A = rLottieImageView;
        rLottieImageView.setAnimation(R.raw.passcode_lock_close, 58, 58);
        this.A.setAutoRepeat(false);
        addView(this.A, LayoutHelper.createFrame(58, 58, 51));
        FrameLayout frameLayout = new FrameLayout(context);
        this.f23687j = frameLayout;
        this.f23692o.addView(frameLayout, LayoutHelper.createFrame(-1, -1.0f));
        TextView textView = new TextView(context);
        this.f23693p = textView;
        textView.setTextColor(-1);
        this.f23693p.setTextSize(1, 14.0f);
        this.f23693p.setGravity(1);
        this.f23687j.addView(this.f23693p, LayoutHelper.createFrame(-2, -2.0f, 81, 0.0f, 0.0f, 0.0f, 74.0f));
        TextView textView2 = new TextView(context);
        this.f23694q = textView2;
        textView2.setTextColor(-1);
        this.f23694q.setTextSize(1, 15.0f);
        this.f23694q.setGravity(1);
        this.f23694q.setVisibility(4);
        this.f23692o.addView(this.f23694q, LayoutHelper.createFrame(-2, -2, 17));
        j jVar = new j(context);
        this.f23691n = jVar;
        this.f23687j.addView(jVar, LayoutHelper.createFrame(-1, -2.0f, 81, 70.0f, 0.0f, 70.0f, 6.0f));
        EditTextBoldCursor editTextBoldCursor = new EditTextBoldCursor(context);
        this.f23690m = editTextBoldCursor;
        editTextBoldCursor.setTextSize(1, 36.0f);
        this.f23690m.setTextColor(-1);
        this.f23690m.setMaxLines(1);
        this.f23690m.setLines(1);
        this.f23690m.setGravity(1);
        this.f23690m.setSingleLine(true);
        this.f23690m.setImeOptions(6);
        this.f23690m.setTypeface(Typeface.DEFAULT);
        this.f23690m.setBackgroundDrawable(null);
        this.f23690m.setCursorColor(-1);
        this.f23690m.setCursorSize(AndroidUtilities.dp(32.0f));
        this.f23687j.addView(this.f23690m, LayoutHelper.createFrame(-1, -2.0f, 81, 70.0f, 0.0f, 70.0f, 0.0f));
        this.f23690m.setOnEditorActionListener(new TextView.OnEditorActionListener() { // from class: y.l0
            @Override // android.widget.TextView.OnEditorActionListener
            public final boolean onEditorAction(TextView textView3, int i5, KeyEvent keyEvent) {
                return NiagramHiddenPasscodeView.this.F(textView3, i5, keyEvent);
            }
        });
        this.f23690m.addTextChangedListener(new b());
        this.f23690m.setCustomSelectionActionModeCallback(new c(this));
        ImageView imageView = new ImageView(context);
        this.f23695r = imageView;
        imageView.setImageResource(R.drawable.passcode_check);
        this.f23695r.setScaleType(ImageView.ScaleType.CENTER);
        ImageView imageView2 = this.f23695r;
        int i5 = R.drawable.bar_selector_lock;
        imageView2.setBackgroundResource(i5);
        this.f23687j.addView(this.f23695r, LayoutHelper.createFrame(60, 60.0f, 85, 0.0f, 0.0f, 10.0f, 4.0f));
        this.f23695r.setContentDescription(LocaleController.getString("Done", R.string.Done));
        this.f23695r.setOnClickListener(new View.OnClickListener() { // from class: y.g0
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                NiagramHiddenPasscodeView.this.G(view);
            }
        });
        ImageView imageView3 = new ImageView(context);
        this.f23696s = imageView3;
        imageView3.setImageResource(R.drawable.fingerprint);
        this.f23696s.setScaleType(ImageView.ScaleType.CENTER);
        this.f23696s.setBackgroundResource(i5);
        this.f23687j.addView(this.f23696s, LayoutHelper.createFrame(60, 60.0f, 83, 10.0f, 0.0f, 0.0f, 4.0f));
        this.f23696s.setContentDescription(LocaleController.getString("AccDescrFingerprint", R.string.AccDescrFingerprint));
        this.f23696s.setOnClickListener(new View.OnClickListener() { // from class: y.i0
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                NiagramHiddenPasscodeView.this.H(view);
            }
        });
        FrameLayout frameLayout2 = new FrameLayout(context);
        frameLayout2.setBackgroundColor(654311423);
        this.f23687j.addView(frameLayout2, LayoutHelper.createFrame(-1, 1.0f, 83, 20.0f, 0.0f, 20.0f, 0.0f));
        FrameLayout frameLayout3 = new FrameLayout(context);
        this.f23683d = frameLayout3;
        this.f23692o.addView(frameLayout3, LayoutHelper.createFrame(-1, -1, 51));
        this.f23685g = new ArrayList<>(10);
        this.f23684f = new ArrayList<>(10);
        this.f23686h = new ArrayList<>(10);
        int i6 = 0;
        while (i6 < 10) {
            TextView textView3 = new TextView(context);
            textView3.setTextColor(i4);
            textView3.setTextSize(1, 36.0f);
            textView3.setGravity(17);
            Locale locale = Locale.US;
            Object[] objArr = new Object[1];
            objArr[c3] = Integer.valueOf(i6);
            textView3.setText(String.format(locale, "%d", objArr));
            this.f23683d.addView(textView3, LayoutHelper.createFrame(50, 50, 51));
            textView3.setImportantForAccessibility(2);
            this.f23684f.add(textView3);
            TextView textView4 = new TextView(context);
            textView4.setTextSize(1, 12.0f);
            textView4.setTextColor(Integer.MAX_VALUE);
            textView4.setGravity(17);
            this.f23683d.addView(textView4, LayoutHelper.createFrame(50, 50, 51));
            textView4.setImportantForAccessibility(2);
            if (i6 != 0) {
                switch (i6) {
                    case 2:
                        str = "ABC";
                        break;
                    case 3:
                        str = "DEF";
                        break;
                    case 4:
                        str = "GHI";
                        break;
                    case 5:
                        str = "JKL";
                        break;
                    case 6:
                        str = "MNO";
                        break;
                    case 7:
                        str = "PQRS";
                        break;
                    case 8:
                        str = "TUV";
                        break;
                    case 9:
                        str = "WXYZ";
                        break;
                    default:
                        str = null;
                        break;
                }
            } else {
                str = "+";
            }
            if (str != null) textView4.setText(str);
            this.f23685g.add(textView4);
            i6++;
            c3 = 0;
            i4 = -1;
        }
        ImageView imageView4 = new ImageView(context);
        this.f23688k = imageView4;
        imageView4.setScaleType(ImageView.ScaleType.CENTER);
        this.f23688k.setImageResource(R.drawable.passcode_delete);
        this.f23683d.addView(this.f23688k, LayoutHelper.createFrame(50, 50, 51));
        ImageView imageView5 = new ImageView(context);
        this.f23689l = imageView5;
        imageView5.setScaleType(ImageView.ScaleType.CENTER);
        this.f23689l.setImageResource(R.drawable.fingerprint);
        this.f23689l.setVisibility(8);
        this.f23683d.addView(this.f23689l, LayoutHelper.createFrame(50, 50, 51));
        C();
        int i7 = 0;
        while (true) {
            if (i7 >= 12) {
                for (int i8 = 11; i8 >= 0; i8--) {
                    this.f23683d.addView(this.f23686h.get(i8), LayoutHelper.createFrame(100, 100, 51));
                }
                return;
            }
            d dVar = new d(this, context);
            dVar.setBackgroundResource(R.drawable.bar_selector_lock);
            dVar.setTag(Integer.valueOf(i7));
            if (i7 == 11) {
                dVar.setContentDescription(LocaleController.getString("AccDescrFingerprint", R.string.AccDescrFingerprint));
            } else {
                if (i7 == 10) {
                    dVar.setOnLongClickListener(new View.OnLongClickListener() { // from class: y.j0
                        @Override // android.view.View.OnLongClickListener
                        public final boolean onLongClick(View view) {
                            return NiagramHiddenPasscodeView.this.I(view);
                        }
                    });
                    dVar.setContentDescription(LocaleController.getString("AccDescrBackspace", R.string.AccDescrBackspace));
                    i3 = R.id.passcode_btn_1;
                } else {
                    dVar.setContentDescription(i7 + "");
                    if (i7 == 0) {
                        i3 = R.id.passcode_btn_backspace;
                    } else if (i7 != 9) {
                        i3 = H[i7 + 1];
                    } else if (this.f23689l.getVisibility() == 0) {
                        i3 = R.id.passcode_btn_fingerprint;
                    }
                }
                Q(dVar, i3);
                dVar.setId(H[i7]);
                dVar.setOnClickListener(new View.OnClickListener() { // from class: y.h0
                    @Override // android.view.View.OnClickListener
                    public final void onClick(View view) {
                        NiagramHiddenPasscodeView.this.J(view);
                    }
                });
                this.f23686h.add(dVar);
                i7++;
            }
            i3 = R.id.passcode_btn_0;
            Q(dVar, i3);
            dVar.setId(H[i7]);
            dVar.setOnClickListener(new View.OnClickListener() { // from class: y.h0
                @Override // android.view.View.OnClickListener
                public final void onClick(View view) {
                    NiagramHiddenPasscodeView.this.J(view);
                }
            });
            this.f23686h.add(dVar);
            i7++;
        }
    }

    private void B() {
        if (niagramDisposed || !NiagramHiddenPasscode.fingerprint) return;
        if (Build.VERSION.SDK_INT >= 23 && ((Activity) getContext()) != null && this.f23689l.getVisibility() == 0 && !ApplicationLoader.mainInterfacePaused) {
            try {
                AlertDialog alertDialog = this.f23702y;
                if (alertDialog != null && alertDialog.isShowing()) {
                    return;
                }
            } catch (Exception e3) {
                FileLog.e(e3);
            }
            try {
                FingerprintManagerCompat fingerprintManagerCompatFrom = FingerprintManagerCompat.from(ApplicationLoader.applicationContext);
                if (fingerprintManagerCompatFrom.isHardwareDetected() && fingerprintManagerCompatFrom.hasEnrolledFingerprints()) {
                    RelativeLayout relativeLayout = new RelativeLayout(getContext());
                    relativeLayout.setPadding(AndroidUtilities.dp(24.0f), 0, AndroidUtilities.dp(24.0f), 0);
                    TextView textView = new TextView(getContext());
                    textView.setId(1000);
                    textView.setTextAppearance(android.R.style.TextAppearance_Material_Subhead);
                    int i3 = Theme.key_dialogTextBlack;
                    textView.setTextColor(Theme.getColor(i3));
                    textView.setText(LocaleController.getString("FingerprintInfo", R.string.FingerprintInfo));
                    relativeLayout.addView(textView);
                    RelativeLayout.LayoutParams layoutParamsCreateRelative = LayoutHelper.createRelative(-2, -2);
                    layoutParamsCreateRelative.addRule(10);
                    layoutParamsCreateRelative.addRule(20);
                    textView.setLayoutParams(layoutParamsCreateRelative);
                    ImageView imageView = new ImageView(getContext());
                    this.f23699v = imageView;
                    imageView.setImageResource(R.drawable.ic_fp_40px);
                    this.f23699v.setId(1001);
                    relativeLayout.addView(this.f23699v, LayoutHelper.createRelative(-2.0f, -2.0f, 0, 20, 0, 0, 20, 3, 1000));
                    TextView textView2 = new TextView(getContext());
                    this.f23700w = textView2;
                    textView2.setGravity(16);
                    this.f23700w.setText(LocaleController.getString("FingerprintHelp", R.string.FingerprintHelp));
                    this.f23700w.setTextAppearance(android.R.style.TextAppearance_Material_Body1);
                    this.f23700w.setTextColor(Theme.getColor(i3) & 1124073471);
                    relativeLayout.addView(this.f23700w);
                    RelativeLayout.LayoutParams layoutParamsCreateRelative2 = LayoutHelper.createRelative(-2, -2);
                    layoutParamsCreateRelative2.setMarginStart(AndroidUtilities.dp(16.0f));
                    layoutParamsCreateRelative2.addRule(8, 1001);
                    layoutParamsCreateRelative2.addRule(6, 1001);
                    layoutParamsCreateRelative2.addRule(17, 1001);
                    this.f23700w.setLayoutParams(layoutParamsCreateRelative2);
                    AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
                    builder.setTitle(LocaleController.getString("AppName", R.string.AppName));
                    builder.setView(relativeLayout);
                    builder.setNegativeButton(LocaleController.getString("Cancel", R.string.Cancel), null);
                    builder.setOnDismissListener(new DialogInterface.OnDismissListener() { // from class: y.f0
                        @Override // android.content.DialogInterface.OnDismissListener
                        public final void onDismiss(DialogInterface dialogInterface) {
                            NiagramHiddenPasscodeView.this.E(dialogInterface);
                        }
                    });
                    AlertDialog alertDialog2 = this.f23702y;
                    if (alertDialog2 != null) {
                        try {
                            if (alertDialog2.isShowing()) {
                                this.f23702y.dismiss();
                            }
                        } catch (Exception e4) {
                            FileLog.e(e4);
                        }
                    }
                    this.f23702y = builder.show();
                    CancellationSignal cancellationSignal = new CancellationSignal();
                    this.f23698u = cancellationSignal;
                    this.f23701x = false;
                    fingerprintManagerCompatFrom.authenticate(null, 0, cancellationSignal, new h(), null);
                }
            } catch (Throwable unused) {
            }
        }
    }

    private void C() {
        Activity activity = (Activity) getContext();
        if (Build.VERSION.SDK_INT >= 23 && activity != null && NiagramHiddenPasscode.fingerprint) {
            try {
                AlertDialog alertDialog = this.f23702y;
                if (alertDialog != null && alertDialog.isShowing()) {
                    return;
                }
            } catch (Exception e3) {
                FileLog.e(e3);
            }
            try {
                FingerprintManagerCompat fingerprintManagerCompatFrom = FingerprintManagerCompat.from(ApplicationLoader.applicationContext);
                if (fingerprintManagerCompatFrom.isHardwareDetected() && fingerprintManagerCompatFrom.hasEnrolledFingerprints()) {
                    this.f23689l.setVisibility(0);
                }
            } catch (Throwable th) {
                FileLog.e(th);
            }
        }
        if (NiagramHiddenPasscode.type == 1) {
            this.f23696s.setVisibility(this.f23689l.getVisibility());
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void D() {
        long j4 = NiagramHiddenPasscode.refreshRetry();
        NiagramHiddenPasscode.save();
        if (j4 <= 0) {
            AndroidUtilities.cancelRunOnUIThread(this.E);
            if (this.f23687j.getVisibility() != 0) {
                this.f23694q.setVisibility(4);
                this.f23687j.setVisibility(0);
                int i3 = NiagramHiddenPasscode.type;
                if (i3 == 0) {
                    this.f23683d.setVisibility(0);
                    return;
                } else {
                    if (i3 == 1) {
                        AndroidUtilities.showKeyboard(this.f23690m);
                        return;
                    }
                    return;
                }
            }
            return;
        }
        int iMax = Math.max(1, (int) Math.ceil(j4 / 1000.0d));
        if (iMax != this.F) {
            this.f23694q.setText(LocaleController.formatString("TooManyTries", R.string.TooManyTries, LocaleController.formatPluralString("Seconds", iMax, new Object[0])));
            this.F = iMax;
        }
        if (this.f23694q.getVisibility() != 0) {
            this.f23694q.setVisibility(0);
            this.f23687j.setVisibility(4);
            if (this.f23683d.getVisibility() == 0) {
                this.f23683d.setVisibility(4);
            }
            AndroidUtilities.hideKeyboard(this.f23690m);
            AndroidUtilities.cancelRunOnUIThread(this.E);
            AndroidUtilities.runOnUIThread(this.E, 100L);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void E(DialogInterface dialogInterface) {
        CancellationSignal cancellationSignal = this.f23698u;
        if (cancellationSignal != null) {
            this.f23701x = true;
            try {
                cancellationSignal.cancel();
            } catch (Exception e3) {
                FileLog.e(e3);
            }
            this.f23698u = null;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ boolean F(TextView textView, int i3, KeyEvent keyEvent) {
        if (i3 != 6) {
            return false;
        }
        P(false);
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void G(View view) {
        P(false);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void H(View view) {
        B();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ boolean I(View view) {
        this.f23690m.setText("");
        this.f23691n.h(true);
        Drawable drawable = this.f23682c;
        if (drawable instanceof MotionBackgroundDrawable) {
            ((MotionBackgroundDrawable) drawable).switchToPrevPosition(true);
        }
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void J(View view) {
        boolean zI;
        j jVar;
        String str;
        int iIntValue = ((Integer) view.getTag()).intValue();
        switch (iIntValue) {
            case 0:
                jVar = this.f23691n;
                str = "0";
                jVar.g(str);
                zI = false;
                break;
            case 1:
                jVar = this.f23691n;
                str = "1";
                jVar.g(str);
                zI = false;
                break;
            case 2:
                jVar = this.f23691n;
                str = "2";
                jVar.g(str);
                zI = false;
                break;
            case 3:
                jVar = this.f23691n;
                str = "3";
                jVar.g(str);
                zI = false;
                break;
            case 4:
                jVar = this.f23691n;
                str = "4";
                jVar.g(str);
                zI = false;
                break;
            case 5:
                jVar = this.f23691n;
                str = "5";
                jVar.g(str);
                zI = false;
                break;
            case 6:
                jVar = this.f23691n;
                str = "6";
                jVar.g(str);
                zI = false;
                break;
            case 7:
                jVar = this.f23691n;
                str = "7";
                jVar.g(str);
                zI = false;
                break;
            case 8:
                jVar = this.f23691n;
                str = "8";
                jVar.g(str);
                zI = false;
                break;
            case 9:
                jVar = this.f23691n;
                str = "9";
                jVar.g(str);
                zI = false;
                break;
            case 10:
                zI = this.f23691n.i();
                break;
            case 11:
                B();
            default:
                zI = false;
                break;
        }
        if (this.f23691n.l() == 4) {
            P(false);
        }
        if (iIntValue == 11) {
            return;
        }
        if (iIntValue != 10) {
            Drawable drawable = this.f23682c;
            if (drawable instanceof MotionBackgroundDrawable) {
                ((MotionBackgroundDrawable) drawable).switchToNextPosition(true);
                return;
            }
            return;
        }
        if (zI) {
            Drawable drawable2 = this.f23682c;
            if (drawable2 instanceof MotionBackgroundDrawable) {
                ((MotionBackgroundDrawable) drawable2).switchToPrevPosition(true);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static /* synthetic */ boolean K(View view, MotionEvent motionEvent) {
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void L() {
        AnimatorSet animatorSet = new AnimatorSet();
        animatorSet.setDuration(200L);
        animatorSet.playTogether(ObjectAnimator.ofFloat(this, View.TRANSLATION_Y, AndroidUtilities.dp(20.0f)), ObjectAnimator.ofFloat(this, View.ALPHA, AndroidUtilities.dp(0.0f)));
        animatorSet.addListener(new e());
        animatorSet.start();
    }

    private void M() {
        Vibrator vibrator = (Vibrator) getContext().getSystemService("vibrator");
        if (vibrator != null) {
            vibrator.vibrate(200L);
        }
        R(2.0f, 0);
    }

    /* JADX INFO: Access modifiers changed from: private */
    private void P(boolean z2) {
        if (niagramDisposed || !isAttachedToWindow() || ApplicationLoader.mainInterfacePaused) return;
        NiagramHiddenPasscode.refreshRetry();
        String string;
        if (!z2) {
            if (NiagramHiddenPasscode.retryMillis > 0) {
                return;
            }
            int i3 = NiagramHiddenPasscode.type;
            if (i3 == 0) {
                string = this.f23691n.j();
            } else {
                string = i3 == 1 ? this.f23690m.getText().toString() : "";
            }
            if (string.length() == 0) {
                M();
                return;
            }
            if (!NiagramHiddenPasscode.check(string)) {
                NiagramHiddenPasscode.failed();
                if (NiagramHiddenPasscode.retryMillis > 0) {
                    D();
                }
                this.f23690m.setText("");
                this.f23691n.h(true);
                M();
                Drawable drawable = this.f23682c;
                if (drawable instanceof MotionBackgroundDrawable) {
                    ((MotionBackgroundDrawable) drawable).rotatePreview(true);
                    return;
                }
                return;
            }
        }
        if (!NiagramHiddenPasscode.succeeded()) return;
        this.f23690m.clearFocus();
        AndroidUtilities.hideKeyboard(this.f23690m);
        setOnTouchListener(null);
        l lVar = this.C;
        if (lVar != null) {
            lVar.a();
        }
        AndroidUtilities.runOnUIThread(new Runnable() { // from class: y.m0
            @Override // java.lang.Runnable
            public final void run() {
                NiagramHiddenPasscodeView.this.L();
            }
        });
    }

    private void Q(View view, @IdRes int i3) {
        view.setNextFocusForwardId(i3);
        if (Build.VERSION.SDK_INT >= 22) {
            view.setAccessibilityTraversalBefore(i3);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void R(float f3, int i3) {
        if (i3 == 6) {
            return;
        }
        AnimatorSet animatorSet = new AnimatorSet();
        animatorSet.playTogether(ObjectAnimator.ofFloat(this.f23693p, View.TRANSLATION_X, AndroidUtilities.dp(f3)));
        animatorSet.setDuration(50L);
        animatorSet.addListener(new f(i3, f3));
        animatorSet.start();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void S(CharSequence charSequence) {
        this.f23699v.setImageResource(R.drawable.ic_fingerprint_error);
        this.f23700w.setText(charSequence);
        this.f23700w.setTextColor(-765666);
        Vibrator vibrator = (Vibrator) getContext().getSystemService("vibrator");
        if (vibrator != null) {
            vibrator.vibrate(200L);
        }
        AndroidUtilities.shakeView(this.f23700w);
    }

    public void N(boolean z2, boolean z3) {
        O(z2, z3, -1, -1, null, null);
    }

    /* JADX WARN: Code duplicated, block: B:44:0x00c9  */
    /* JADX WARN: Code duplicated, block: B:50:0x00de  */
    /* JADX WARN: Code duplicated, block: B:55:0x0108  */
    /* JADX WARN: Code duplicated, block: B:59:0x0129  */
    /* JADX WARN: Code duplicated, block: B:61:0x0131  */
    /* JADX WARN: Code duplicated, block: B:63:0x014b A[DONT_INVERT] */
    /* JADX WARN: Code duplicated, block: B:64:0x014d  */
    /* JADX WARN: Code duplicated, block: B:67:0x019e  */
    /* JADX WARN: Code duplicated, block: B:68:0x01b5  */
    /* JADX WARN: Code duplicated, block: B:70:0x01d6  */
    public void O(boolean z2, boolean z3, int i3, int i4, Runnable runnable, Runnable runnable2) {
        View currentFocus;
        Drawable drawable;
        int i5;
        MotionBackgroundDrawable motionBackgroundDrawable;
        FrameLayout frameLayout;
        EditTextBoldCursor editTextBoldCursor;
        C();
        D();
        Activity activity = (Activity) getContext();
        if (NiagramHiddenPasscode.type == 1) {
            if (!z3 && this.f23694q.getVisibility() != 0 && (editTextBoldCursor = this.f23690m) != null) {
                editTextBoldCursor.requestFocus();
                AndroidUtilities.showKeyboard(this.f23690m);
            }
        } else if (activity != null && (currentFocus = activity.getCurrentFocus()) != null) {
            currentFocus.clearFocus();
            AndroidUtilities.hideKeyboard(((Activity) getContext()).getCurrentFocus());
        }
        if (z2 && this.f23694q.getVisibility() != 0) {
            B();
        }
        if (getVisibility() == 0) {
            return;
        }
        setTranslationY(0.0f);
        this.f23682c = null;
        int i6 = 570425344;
        if (!(Theme.getCachedWallpaper() instanceof MotionBackgroundDrawable)) {
            if (!Theme.isCustomTheme() || "CJz3BZ6YGEYBAAAABboWp6SAv04".equals(Theme.getSelectedBackgroundSlug()) || "qeZWES8rGVIEAAAARfWlK1lnfiI".equals(Theme.getSelectedBackgroundSlug())) {
                if (!Theme.DEFAULT_BACKGROUND_SLUG.equals(Theme.getSelectedBackgroundSlug()) && !Theme.isPatternWallpaper()) {
                    Drawable cachedWallpaper = Theme.getCachedWallpaper();
                    this.f23682c = cachedWallpaper;
                    if (cachedWallpaper instanceof BackgroundGradientDrawable) {
                        this.f23692o.setBackgroundColor(570425344);
                    } else if (cachedWallpaper != null) {
                    }
                }
                this.f23692o.setBackgroundColor(-11436898);
            } else {
                BackgroundGradientDrawable currentGradientWallpaper = Theme.getCurrentGradientWallpaper();
                this.f23682c = currentGradientWallpaper;
                if (currentGradientWallpaper == null) {
                    this.f23682c = Theme.getCachedWallpaper();
                }
                if (this.f23682c instanceof BackgroundGradientDrawable) {
                    this.f23692o.setBackgroundColor(570425344);
                }
            }
            drawable = this.f23682c;
            if (drawable instanceof MotionBackgroundDrawable) {
                motionBackgroundDrawable = (MotionBackgroundDrawable) drawable;
                int[] colors = motionBackgroundDrawable.getColors();
                this.f23682c = new MotionBackgroundDrawable(colors[0], colors[1], colors[2], colors[3], false);
                if (motionBackgroundDrawable.hasPattern() || motionBackgroundDrawable.getIntensity() >= 0) {
                    frameLayout = this.f23692o;
                } else {
                    frameLayout = this.f23692o;
                    i6 = Theme.ACTION_BAR_PHOTO_VIEWER_COLOR;
                }
                frameLayout.setBackgroundColor(i6);
                ((MotionBackgroundDrawable) this.f23682c).setParentView(this.f23692o);
            }
            this.f23693p.setText(LocaleController.getString("EnterYourTelegramPasscode", R.string.EnterYourTelegramPasscode));
            i5 = NiagramHiddenPasscode.type;
            if (i5 == 0) {
                if (this.f23694q.getVisibility() != 0) {
                    this.f23683d.setVisibility(0);
                }
                this.f23690m.setVisibility(8);
                this.f23691n.setVisibility(0);
                this.f23695r.setVisibility(8);
                this.f23696s.setVisibility(8);
            } else if (i5 == 1) {
                this.f23690m.setFilters(new InputFilter[0]);
                this.f23690m.setInputType(129);
                this.f23683d.setVisibility(8);
                this.f23690m.setFocusable(true);
                this.f23690m.setFocusableInTouchMode(true);
                this.f23690m.setVisibility(0);
                this.f23691n.setVisibility(8);
                this.f23695r.setVisibility(0);
                this.f23696s.setVisibility(this.f23689l.getVisibility());
            }
            setVisibility(0);
            this.f23690m.setTransformationMethod(PasswordTransformationMethod.getInstance());
            this.f23690m.setText("");
            this.f23691n.h(false);
            if (z3) {
                setAlpha(0.0f);
                getViewTreeObserver().addOnGlobalLayoutListener(new i(i3, i4, runnable));
                requestLayout();
            } else {
                setAlpha(1.0f);
                this.A.setScaleX(1.0f);
                this.A.setScaleY(1.0f);
                this.A.stopAnimation();
                this.A.getAnimatedDrawable().setCurrentFrame(38, false);
                if (runnable != null) {
                    runnable.run();
                }
            }
            setOnTouchListener(new View.OnTouchListener() { // from class: y.k0
                @Override // android.view.View.OnTouchListener
                public final boolean onTouch(View view, MotionEvent motionEvent) {
                    return NiagramHiddenPasscodeView.K(view, motionEvent);
                }
            });
        }
        this.f23682c = Theme.getCachedWallpaper();
        this.f23692o.setBackgroundColor(-1090519040);
        drawable = this.f23682c;
        if (drawable instanceof MotionBackgroundDrawable) {
            motionBackgroundDrawable = (MotionBackgroundDrawable) drawable;
            int[] colors2 = motionBackgroundDrawable.getColors();
            this.f23682c = new MotionBackgroundDrawable(colors2[0], colors2[1], colors2[2], colors2[3], false);
            if (motionBackgroundDrawable.hasPattern()) {
                frameLayout = this.f23692o;
            } else {
                frameLayout = this.f23692o;
            }
            frameLayout.setBackgroundColor(i6);
            ((MotionBackgroundDrawable) this.f23682c).setParentView(this.f23692o);
        }
        this.f23693p.setText(LocaleController.getString("EnterYourTelegramPasscode", R.string.EnterYourTelegramPasscode));
        i5 = NiagramHiddenPasscode.type;
        if (i5 == 0) {
            if (this.f23694q.getVisibility() != 0) {
                this.f23683d.setVisibility(0);
            }
            this.f23690m.setVisibility(8);
            this.f23691n.setVisibility(0);
            this.f23695r.setVisibility(8);
            this.f23696s.setVisibility(8);
        } else if (i5 == 1) {
            this.f23690m.setFilters(new InputFilter[0]);
            this.f23690m.setInputType(129);
            this.f23683d.setVisibility(8);
            this.f23690m.setFocusable(true);
            this.f23690m.setFocusableInTouchMode(true);
            this.f23690m.setVisibility(0);
            this.f23691n.setVisibility(8);
            this.f23695r.setVisibility(0);
            this.f23696s.setVisibility(this.f23689l.getVisibility());
        }
        setVisibility(0);
        this.f23690m.setTransformationMethod(PasswordTransformationMethod.getInstance());
        this.f23690m.setText("");
        this.f23691n.h(false);
        if (z3) {
            setAlpha(0.0f);
            getViewTreeObserver().addOnGlobalLayoutListener(new i(i3, i4, runnable));
            requestLayout();
        } else {
            setAlpha(1.0f);
            this.A.setScaleX(1.0f);
            this.A.setScaleY(1.0f);
            this.A.stopAnimation();
            this.A.getAnimatedDrawable().setCurrentFrame(38, false);
            if (runnable != null) {
                runnable.run();
            }
        }
        setOnTouchListener(new View.OnTouchListener() { // from class: y.k0
            @Override // android.view.View.OnTouchListener
            public final boolean onTouch(View view, MotionEvent motionEvent) {
                return NiagramHiddenPasscodeView.K(view, motionEvent);
            }
        });
    }

    @Override // android.widget.FrameLayout, android.view.ViewGroup, android.view.View
    protected void onLayout(boolean z2, int i3, int i4, int i5, int i6) {
        RLottieImageView rLottieImageView;
        int i7;
        View rootView = getRootView();
        int height = (rootView.getHeight() - AndroidUtilities.statusBarHeight) - AndroidUtilities.getViewInset(rootView);
        getWindowVisibleDisplayFrame(this.B);
        Rect rect = this.B;
        this.f23697t = height - (rect.bottom - rect.top);
        super.onLayout(z2, i3, i4, i5, i6);
        this.f23693p.getLocationInWindow(this.G);
        if (AndroidUtilities.isTablet() || getContext().getResources().getConfiguration().orientation == 2) {
            rLottieImageView = this.A;
            i7 = this.G[1];
        } else {
            rLottieImageView = this.A;
            i7 = this.G[1];
        }
        int iDp = i7 - AndroidUtilities.dp(100.0f);
        this.f23703z = iDp;
        rLottieImageView.setTranslationY(iDp);
    }

    @Override // android.widget.FrameLayout, android.view.View
    protected void onMeasure(int i3, int i4) {
        int iDp;
        int i5;
        int i6;
        FrameLayout.LayoutParams layoutParams;
        int iDp2;
        FrameLayout.LayoutParams layoutParams2;
        int iDp3;
        ImageView imageView;
        int size = View.MeasureSpec.getSize(i3);
        int i7 = 0;
        int iDp4 = AndroidUtilities.displaySize.y - (Build.VERSION.SDK_INT >= 21 ? 0 : AndroidUtilities.statusBarHeight);
        if (AndroidUtilities.isTablet() || getContext().getResources().getConfiguration().orientation != 2) {
            this.A.setTranslationX((size / 2) - AndroidUtilities.dp(29.0f));
            if (AndroidUtilities.isTablet()) {
                if (size > AndroidUtilities.dp(498.0f)) {
                    iDp2 = (size - AndroidUtilities.dp(498.0f)) / 2;
                    size = AndroidUtilities.dp(498.0f);
                } else {
                    iDp2 = 0;
                }
                if (iDp4 > AndroidUtilities.dp(528.0f)) {
                    int i8 = iDp2;
                    iDp = (iDp4 - AndroidUtilities.dp(528.0f)) / 2;
                    iDp4 = AndroidUtilities.dp(528.0f);
                    i5 = i8;
                } else {
                    i5 = iDp2;
                    iDp = 0;
                }
            } else {
                iDp = 0;
                i5 = 0;
            }
            FrameLayout.LayoutParams layoutParams3 = (FrameLayout.LayoutParams) this.f23687j.getLayoutParams();
            int i9 = iDp4 / 3;
            layoutParams3.height = (NiagramHiddenPasscode.type == 0 ? AndroidUtilities.dp(40.0f) : 0) + i9;
            layoutParams3.width = size;
            layoutParams3.topMargin = iDp;
            layoutParams3.leftMargin = i5;
            this.f23687j.setTag(Integer.valueOf(iDp));
            this.f23687j.setLayoutParams(layoutParams3);
            FrameLayout.LayoutParams layoutParams4 = (FrameLayout.LayoutParams) this.f23683d.getLayoutParams();
            layoutParams4.height = (i9 * 2) + AndroidUtilities.dp(20.0f);
            layoutParams4.leftMargin = i5;
            if (AndroidUtilities.isTablet()) {
                i6 = iDp4 - layoutParams4.height;
            } else {
                i6 = (iDp4 - layoutParams4.height) + iDp;
                iDp = NiagramHiddenPasscode.type == 0 ? AndroidUtilities.dp(40.0f) : 0;
            }
            layoutParams4.topMargin = i6 + iDp;
            layoutParams4.width = size;
            this.f23683d.setLayoutParams(layoutParams4);
            layoutParams = layoutParams4;
        } else {
            this.A.setTranslationX(((NiagramHiddenPasscode.type == 0 ? size / 2 : size) / 2) - AndroidUtilities.dp(29.0f));
            FrameLayout.LayoutParams layoutParams5 = (FrameLayout.LayoutParams) this.f23687j.getLayoutParams();
            layoutParams5.width = NiagramHiddenPasscode.type == 0 ? size / 2 : size;
            layoutParams5.height = AndroidUtilities.dp(140.0f);
            layoutParams5.topMargin = ((iDp4 - AndroidUtilities.dp(140.0f)) / 2) + (NiagramHiddenPasscode.type == 0 ? AndroidUtilities.dp(40.0f) : 0);
            this.f23687j.setLayoutParams(layoutParams5);
            layoutParams = (FrameLayout.LayoutParams) this.f23683d.getLayoutParams();
            layoutParams.height = iDp4;
            int i10 = size / 2;
            layoutParams.leftMargin = i10;
            layoutParams.topMargin = iDp4 - iDp4;
            layoutParams.width = i10;
            this.f23683d.setLayoutParams(layoutParams);
        }
        int iDp5 = (layoutParams.width - (AndroidUtilities.dp(50.0f) * 3)) / 4;
        int iDp6 = (layoutParams.height - (AndroidUtilities.dp(50.0f) * 4)) / 5;
        while (i7 < 12) {
            int i11 = 11;
            if (i7 == 0) {
                i11 = 10;
            } else if (i7 != 10) {
                i11 = i7 == 11 ? 9 : i7 - 1;
            }
            int i12 = i11 / 3;
            int i13 = i11 % 3;
            if (i7 < 10) {
                TextView textView = this.f23684f.get(i7);
                TextView textView2 = this.f23685g.get(i7);
                layoutParams2 = (FrameLayout.LayoutParams) textView.getLayoutParams();
                FrameLayout.LayoutParams layoutParams6 = (FrameLayout.LayoutParams) textView2.getLayoutParams();
                iDp3 = ((AndroidUtilities.dp(50.0f) + iDp6) * i12) + iDp6;
                layoutParams2.topMargin = iDp3;
                layoutParams6.topMargin = iDp3;
                int iDp7 = ((AndroidUtilities.dp(50.0f) + iDp5) * i13) + iDp5;
                layoutParams2.leftMargin = iDp7;
                layoutParams6.leftMargin = iDp7;
                layoutParams6.topMargin += AndroidUtilities.dp(40.0f);
                textView.setLayoutParams(layoutParams2);
                textView2.setLayoutParams(layoutParams6);
            } else {
                if (i7 == 10) {
                    layoutParams2 = (FrameLayout.LayoutParams) this.f23688k.getLayoutParams();
                    int iDp8 = ((AndroidUtilities.dp(50.0f) + iDp6) * i12) + iDp6 + AndroidUtilities.dp(8.0f);
                    layoutParams2.topMargin = iDp8;
                    layoutParams2.leftMargin = ((AndroidUtilities.dp(50.0f) + iDp5) * i13) + iDp5;
                    iDp3 = iDp8 - AndroidUtilities.dp(8.0f);
                    imageView = this.f23688k;
                } else {
                    layoutParams2 = (FrameLayout.LayoutParams) this.f23689l.getLayoutParams();
                    int iDp9 = ((AndroidUtilities.dp(50.0f) + iDp6) * i12) + iDp6 + AndroidUtilities.dp(8.0f);
                    layoutParams2.topMargin = iDp9;
                    layoutParams2.leftMargin = ((AndroidUtilities.dp(50.0f) + iDp5) * i13) + iDp5;
                    iDp3 = iDp9 - AndroidUtilities.dp(8.0f);
                    imageView = this.f23689l;
                }
                imageView.setLayoutParams(layoutParams2);
            }
            FrameLayout frameLayout = this.f23686h.get(i7);
            FrameLayout.LayoutParams layoutParams7 = (FrameLayout.LayoutParams) frameLayout.getLayoutParams();
            layoutParams7.topMargin = iDp3 - AndroidUtilities.dp(17.0f);
            layoutParams7.leftMargin = layoutParams2.leftMargin - AndroidUtilities.dp(25.0f);
            frameLayout.setLayoutParams(layoutParams7);
            i7++;
        }
        super.onMeasure(i3, i4);
    }

    public void setDelegate(l lVar) {
        this.C = lVar;
    }

    private boolean niagramDisposed;

    public void dispose() {
        if (niagramDisposed) return;
        niagramDisposed = true;
        C = null;
        AndroidUtilities.cancelRunOnUIThread(E);
        E((DialogInterface) null);
        if (f23702y != null) {
            try { f23702y.dismiss(); } catch (Exception error) { FileLog.e(error); }
            f23702y = null;
        }
        AndroidUtilities.hideKeyboard(f23690m);
    }

    @Override protected void onDetachedFromWindow() {
        dispose();
        super.onDetachedFromWindow();
    }
}
