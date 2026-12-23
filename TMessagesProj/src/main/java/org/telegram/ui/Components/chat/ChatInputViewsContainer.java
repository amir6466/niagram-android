package org.telegram.ui.Components.chat;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Paint;
import org.telegram.ui.ActionBar.Theme;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.RoundedCorner;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.BlurredBackgroundWithFadeDrawable;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.inset.InAppKeyboardInsetView;
import org.telegram.ui.Components.inset.WindowInsetsProvider;

public class ChatInputViewsContainer extends FrameLayout implements Theme.Colorable {
    public static final int INPUT_BUBBLE_RADIUS = 22;
    public static final int INPUT_KEYBOARD_RADIUS = 29;

    public static final int INPUT_BUBBLE_BOTTOM = 9;

    private WindowInsetsProvider windowInsetsProvider;
    private boolean niagramClassic;
    private Theme.ResourcesProvider niagramResources;
    private final Paint niagramPanelPaint = new Paint();
    private int niagramPanelAlpha = 255;
    private float niagramInputBackgroundVisibility = 1f;

    /** The hidden channel label leaves independently drawn side buttons intact. */
    public void setNiagramInputBackgroundVisibility(float visibility) {
        float next = Math.max(0f, Math.min(1f, visibility));
        if (niagramInputBackgroundVisibility == next) return;
        niagramInputBackgroundVisibility = next;
        updateNiagramInputBackgroundAlpha();
        invalidate();
    }

    private void updateNiagramInputBackgroundAlpha() {
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.setAlpha(Math.round(niagramPanelAlpha * niagramInputBackgroundVisibility));
        }
    }

    /** Flat full-width panel; current animated keyboard/inset ownership stays intact. */
    public void setNiagramClassicAppearance(Theme.ResourcesProvider resourcesProvider) {
        niagramClassic = true;
        niagramResources = resourcesProvider;
        checkViewsPositions();
        invalidate();
    }

    public int getInputBottomGap() {
        return niagramClassic ? 0 : dp(INPUT_BUBBLE_BOTTOM);
    }


    private final View fadeView;
    private final FrameLayout inputIslandBubbleContainer;
    private final FrameLayout inAppKeyboardBubbleContainer;

    public ChatInputViewsContainer(@NonNull Context context) {
        super(context);

        inputIslandBubbleContainer = new FrameLayout(context);
        addView(inputIslandBubbleContainer,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        inAppKeyboardBubbleContainer = new FrameLayout(context) {
            @Override
            public void addView(View child, int width, int height) {
                super.addView(child, width, height);
                checkViewsPositions();
            }
        };
        addView(inAppKeyboardBubbleContainer,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        fadeView = new View(context) {
            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                if (!niagramClassic && backgroundWithFadeDrawable != null) {
                    backgroundWithFadeDrawable.draw(canvas);
                }
                super.dispatchDraw(canvas);
            }
        };
    }

    public View getFadeView() {
        return fadeView;
    }

    public void setWindowInsetsProvider(WindowInsetsProvider windowInsetsProvider) {
        this.windowInsetsProvider = windowInsetsProvider;
    }



    public boolean drawInputBackground = true;
    /** [DICTATION] draws the listening / enhancing glow right above the input island's glass. */
    public interface IslandDrawer {
        void draw(Canvas canvas, Rect island);
    }
    public IslandDrawer dictationDrawer; // [DICTATION]
    public BlurredBackgroundDrawable blurredBackgroundDrawable;
    private BlurredBackgroundDrawable underKeyboardBackgroundDrawable;
    public static final int INPUT_SIDE_BUBBLE_SIZE=44;
    private BlurredBackgroundDrawable leftBubbleDrawable,rightBubbleDrawable;
    private boolean leftBubbleVisible,rightBubbleVisible;
    private int leftBubbleLeft,leftBubbleRight,rightBubbleLeft,rightBubbleRight,sideBubblesAlpha=255;
    private float targetSideBubblesAlpha = 1f;
    private final AnimatedFloat animSideBubblesAlpha = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
    public void setLeftBubbleDrawable(BlurredBackgroundDrawable drawable){leftBubbleDrawable=drawable;if(drawable!=null)drawable.setRadius(dp(INPUT_BUBBLE_RADIUS));}
    public void setRightBubbleDrawable(BlurredBackgroundDrawable drawable){rightBubbleDrawable=drawable;if(drawable!=null)drawable.setRadius(dp(INPUT_BUBBLE_RADIUS));}
    public void setLeftBubbleBounds(int left,int right){if(leftBubbleVisible&&leftBubbleLeft==left&&leftBubbleRight==right)return;leftBubbleVisible=true;leftBubbleLeft=left;leftBubbleRight=right;invalidate();}
    public void setRightBubbleBounds(int left,int right){if(rightBubbleVisible&&rightBubbleLeft==left&&rightBubbleRight==right)return;rightBubbleVisible=true;rightBubbleLeft=left;rightBubbleRight=right;invalidate();}
    public void setSideBubblesAlpha(int alpha){setSideBubblesAlpha(alpha, true);}
    public void setSideBubblesAlpha(int alpha, boolean animated){
        alpha=Math.max(0,Math.min(255,alpha));
        float target = alpha / 255f;
        if(sideBubblesAlpha!=alpha || targetSideBubblesAlpha!=target){
            sideBubblesAlpha=alpha;
            targetSideBubblesAlpha=target;
            if(!animated){animSideBubblesAlpha.force(target);}
            invalidate();
        }
    }
    public void setInputIslandBubbleDrawable(BlurredBackgroundDrawable drawable) {
        blurredBackgroundDrawable = drawable;
        blurredBackgroundDrawable.setPadding(dp(7));
        blurredBackgroundDrawable.setRadius(dp(INPUT_BUBBLE_RADIUS));
    }

    public void setUnderKeyboardBackgroundDrawable(BlurredBackgroundDrawable drawable) {
        underKeyboardBackgroundDrawable = drawable;
        underKeyboardBackgroundDrawable.enableInAppKeyboardOptimization();
        underKeyboardBackgroundDrawable.setRadius(dp(INPUT_KEYBOARD_RADIUS), dp(INPUT_KEYBOARD_RADIUS), 0, 0);
        underKeyboardBackgroundDrawable.setThickness(dp(32));
        underKeyboardBackgroundDrawable.setIntensity(0.4f);
    }

    /** also called on every theme update (Theme.Colorable) */
    @Override
    public void updateColors() {
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.updateColors();
        }
        if (underKeyboardBackgroundDrawable != null) {
            underKeyboardBackgroundDrawable.updateColors();
        }
        if(leftBubbleDrawable!=null)leftBubbleDrawable.updateColors();if(rightBubbleDrawable!=null)rightBubbleDrawable.updateColors();
        invalidate();
    }


    @NonNull
    public FrameLayout getInputIslandBubbleContainer() {
        return inputIslandBubbleContainer;
    }

    @NonNull
    public FrameLayout getInAppKeyboardBubbleContainer() {
        return inAppKeyboardBubbleContainer;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        checkViewsPositions();
        checkInAppKeyboardChild();
    }



    private void checkInAppKeyboardViewHeight() {
        LayoutParams lp = (LayoutParams) inAppKeyboardBubbleContainer.getLayoutParams();

        final int oldHeight = lp.height;
        final int newHeight = windowInsetsProvider.getInAppKeyboardRecommendedViewHeight();

        if (oldHeight != newHeight) {
            lp.height = newHeight;
            requestLayout();
        }
    }

    private final Path underKeyboardPath = new Path();

    private int currentBlurredHeight;
    private void checkBlurredHeight(boolean force) {
        checkViewsPositions();

        final int blurredHeight = inputBubbleHeightRound + getInputBottomGap() + Math.round(maxBottomInset);
        if (currentBlurredHeight != blurredHeight || force) {
            currentBlurredHeight = blurredHeight;

            final int r = niagramClassic ? 0 : dp(INPUT_KEYBOARD_RADIUS);
            tmpRectF.set(0, getMeasuredHeight() - imeBottomInset, getMeasuredWidth(), getMeasuredHeight());
            underKeyboardPath.rewind();
            underKeyboardPath.addRoundRect(tmpRectF, new float[] {r, r, r, r, 0, 0, 0, 0}, Path.Direction.CW);
            underKeyboardPath.close();
            invalidate();
        }
    }

    private float maxBottomInset;
    private float imeBottomInset;
    private boolean needDrawInAppKeyboard;

    public void checkInsets() {
        maxBottomInset = windowInsetsProvider.getAnimatedMaxBottomInset();
        imeBottomInset = windowInsetsProvider.getAnimatedImeBottomInset();

        needDrawInAppKeyboard = windowInsetsProvider.inAppViewIsVisible();

        if ((inAppKeyboardBubbleContainer.getVisibility() == VISIBLE) != needDrawInAppKeyboard) {
            inAppKeyboardBubbleContainer.setVisibility(needDrawInAppKeyboard ? VISIBLE : GONE);
        }

        checkInAppKeyboardViewHeight();
        checkBlurredHeight(false);
        checkInAppKeyboardChild();

        if (underKeyboardBackgroundDrawable != null) {
            int leftBottomRadius = 0;
            int rightBottomRadius = 0;
            if (Build.VERSION.SDK_INT >= 31) {
                final WindowInsets insets = getRootWindowInsets();
                if (insets != null) {
                    final RoundedCorner bottomLeft = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT);
                    final RoundedCorner bottomRight = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT);
                    leftBottomRadius = bottomLeft == null ? 0 : bottomLeft.getRadius();
                    rightBottomRadius = bottomRight == null ? 0 : bottomRight.getRadius();
                }
            }
            underKeyboardBackgroundDrawable.setRadius(niagramClassic ? 0 : dp(INPUT_KEYBOARD_RADIUS), niagramClassic ? 0 : dp(INPUT_KEYBOARD_RADIUS), rightBottomRadius, leftBottomRadius, true);
        }
    }

    private void checkViewsPositions() {
        inputIslandBubbleContainer.setTranslationY(-maxBottomInset - getInputBottomGap());
        inAppKeyboardBubbleContainer.setTranslationY(inAppKeyboardBubbleContainer.getMeasuredHeight() - imeBottomInset);
    }


    private void checkInAppKeyboardChild() {
        final int navbarHeight = windowInsetsProvider.getCurrentNavigationBarInset();
        final float keyboardHeight = windowInsetsProvider.getAnimatedImeBottomInset();

        for (int a = 0, N = inAppKeyboardBubbleContainer.getChildCount(); a < N; a++) {
            final View child = inAppKeyboardBubbleContainer.getChildAt(a);
            if (child instanceof InAppKeyboardInsetView) {
                InAppKeyboardInsetView insetView = (InAppKeyboardInsetView) child;
                insetView.applyNavigationBarHeight(navbarHeight);
                insetView.applyInAppKeyboardAnimatedHeight(keyboardHeight);
            }
        }
    }



    /* */

    private float inputBubbleOffsetLeft;
    private float inputBubbleOffsetRight;
    private final AnimatedFloat animBubbleOffsetLeft = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final AnimatedFloat animBubbleOffsetRight = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);

    private float inputBubbleHeight;
    private int inputBubbleHeightRound;
    public void setInputBubbleHeight(float height) {
        inputBubbleHeight = height;
        inputBubbleHeightRound = Math.round(inputBubbleHeight);
        checkBlurredHeight(false);
    }

    public void setInputBubbleOffsets(float left, float right) {
        setInputBubbleOffsets(left, right, true);
    }

    public void setInputBubbleOffsets(float left, float right, boolean animated) {
        if (inputBubbleOffsetLeft != left || inputBubbleOffsetRight != right || !animated) {
            inputBubbleOffsetLeft = left;
            inputBubbleOffsetRight = right;
            if (!animated) {
                animBubbleOffsetLeft.force(left);
                animBubbleOffsetRight.force(right);
            }
            invalidate();
        }
    }

    public float getInputBubbleHeight() {
        return inputBubbleHeight;
    }

    public float getInputBubbleTop() {
        return getInputBubbleBottom() - getInputBubbleHeight();
    }

    public float getInputBubbleBottom() {
        return getMeasuredHeight() - maxBottomInset - getInputBottomGap();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        checkBlurredHeight(true);
        checkDrawableBounds();
        checkViewsPositions();
        checkInAppKeyboardChild();
    }

    /* Render */

    private final Rect tmpRect = new Rect();
    private final RectF tmpRectF = new RectF();

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (niagramClassic) {
            int color = Theme.getColor(Theme.key_chat_messagePanelBackground, niagramResources);
            niagramPanelPaint.setColor(color);
            niagramPanelPaint.setAlpha(android.graphics.Color.alpha(color) * niagramPanelAlpha / 255);
            if (drawInputBackground && inputBubbleHeightRound > 0 && niagramPanelAlpha > 0) {
                float top = getInputBubbleTop() + bubbleInputTranlationY;
                canvas.drawRect(0, top, getMeasuredWidth(), getMeasuredHeight(), niagramPanelPaint);
                // Original compose shadow belongs to the top edge, never to an island.
                android.graphics.drawable.Drawable shadow = Theme.chat_composeShadowDrawable;
                if (shadow != null) {
                    int h = shadow.getIntrinsicHeight();
                    int oldAlpha = shadow.getAlpha();
                    shadow.setAlpha(niagramPanelAlpha);
                    shadow.setBounds(0, (int) top - h, getMeasuredWidth(), (int) top);
                    shadow.draw(canvas);
                    shadow.setAlpha(oldAlpha);
                }
            }
            if (needDrawInAppKeyboard) {
                niagramPanelPaint.setAlpha(android.graphics.Color.alpha(color));
                canvas.drawRect(0, getMeasuredHeight() - imeBottomInset, getMeasuredWidth(), getMeasuredHeight(), niagramPanelPaint);
            }
            super.dispatchDraw(canvas);
            return;
        }
        underKeyboardBackgroundDrawable.setBounds(
            0,
            getMeasuredHeight() - (int) imeBottomInset,
            getMeasuredWidth(),
            Math.max(getMeasuredHeight(), getMeasuredHeight() - (int) imeBottomInset + dp(INPUT_KEYBOARD_RADIUS * 2))
        );

        final int blurTop = getMeasuredHeight() - currentBlurredHeight;
        final float curOffsetLeft = animBubbleOffsetLeft.set(inputBubbleOffsetLeft);
        final float curOffsetRight = animBubbleOffsetRight.set(inputBubbleOffsetRight);
        final float curSideAlphaFloat = animSideBubblesAlpha.set(targetSideBubblesAlpha);
        final int curSideAlpha = Math.round(curSideAlphaFloat * 255f);

        tmpRect.set(
            Math.round(curOffsetLeft),
            0,
            getMeasuredWidth() - Math.round(curOffsetRight),
            inputBubbleHeightRound
        );
        tmpRect.inset(0, -dp(7));
        tmpRect.offset(0, blurTop + (int) bubbleInputTranlationY);

        blurredBackgroundDrawable.setBounds(tmpRect);
        if (drawInputBackground && niagramInputBackgroundVisibility > 0f) {
            blurredBackgroundDrawable.draw(canvas);
            if (dictationDrawer != null) { // [DICTATION] glow above the island's glass, under its content
                dictationDrawer.draw(canvas, blurredBackgroundDrawable.getPaddedBounds());
            }
        }

        final int sideBubbleBottom=blurTop+(int)bubbleInputTranlationY+inputBubbleHeightRound;
        if(leftBubbleDrawable!=null&&leftBubbleVisible&&curSideAlpha>0){tmpRect.set(leftBubbleLeft,sideBubbleBottom-dp(INPUT_SIDE_BUBBLE_SIZE),leftBubbleRight,sideBubbleBottom);leftBubbleDrawable.setBounds(tmpRect);leftBubbleDrawable.setAlpha(curSideAlpha*niagramPanelAlpha/255);leftBubbleDrawable.draw(canvas);}
        if(rightBubbleDrawable!=null&&rightBubbleVisible&&curSideAlpha>0){tmpRect.set(rightBubbleLeft,sideBubbleBottom-dp(INPUT_SIDE_BUBBLE_SIZE),rightBubbleRight,sideBubbleBottom);rightBubbleDrawable.setBounds(tmpRect);rightBubbleDrawable.setAlpha(curSideAlpha*niagramPanelAlpha/255);rightBubbleDrawable.draw(canvas);}
        if (needDrawInAppKeyboard) {
            underKeyboardBackgroundDrawable.draw(canvas);
        }

        super.dispatchDraw(canvas);
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        final boolean needClip = !niagramClassic && child == inAppKeyboardBubbleContainer;
        if (needClip) {
            canvas.save();
            canvas.clipPath(underKeyboardBackgroundDrawable.getPath());
        }

        final boolean result = super.drawChild(canvas, child, drawingTime);
        if (needClip) {
            canvas.restore();
        }

        return result;
    }





    private BlurredBackgroundWithFadeDrawable backgroundWithFadeDrawable;

    public void setBackgroundWithFadeDrawable(BlurredBackgroundWithFadeDrawable backgroundWithFadeDrawable) {
        this.backgroundWithFadeDrawable = backgroundWithFadeDrawable;
    }

    private float blurredBottomHeight;
    public void setBlurredBottomHeight(float height) {
        if (blurredBottomHeight != height) {
            blurredBottomHeight = height;
            checkDrawableBounds();
        }
    }

    private float bubbleInputTranlationY;
    public void setInputBubbleTranslationY(float translationY) {
        this.bubbleInputTranlationY = translationY;
        invalidate();
    }

    public void setInputBubbleAlpha(int alpha) {
        niagramPanelAlpha = Math.max(0, Math.min(255, alpha));
        invalidate();
        if (blurredBackgroundDrawable != null) {
            updateNiagramInputBackgroundAlpha();
        }

    }

    private void checkDrawableBounds() {
        if (backgroundWithFadeDrawable == null) {
            return;
        }

        final int oldBound = backgroundWithFadeDrawable.getBounds().top;
        final int newBound = getMeasuredHeight() - Math.round(blurredBottomHeight);

        if (oldBound != newBound) {
            backgroundWithFadeDrawable.setBounds(0, newBound, getMeasuredWidth(), getMeasuredHeight());
            fadeView.invalidate(0, Math.max(0, Math.min(oldBound, newBound)), getMeasuredWidth(), getMeasuredHeight());
            invalidate(0, Math.max(0, Math.min(oldBound, newBound)), getMeasuredWidth(), getMeasuredHeight());
        }
    }


    private boolean captured;

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        final int action = event.getAction();

        if (action == MotionEvent.ACTION_DOWN) {
            final int x = (int) event.getX();
            final int y = (int) event.getY();

            if (niagramClassic) {
                captured = drawInputBackground && niagramPanelAlpha == 255
                        && x >= 0 && x < getWidth() && y >= 0 && y < getHeight() && y >= getInputBubbleTop() + bubbleInputTranlationY
                        || needDrawInAppKeyboard && x >= 0 && x < getWidth() && y >= 0 && y < getHeight() && y >= getHeight() - imeBottomInset;
                return captured;
            }
            boolean xfSideHit=sideBubblesAlpha==255&&niagramPanelAlpha==255&&((leftBubbleDrawable!=null&&leftBubbleVisible&&leftBubbleDrawable.getBounds().contains(x,y))||(rightBubbleDrawable!=null&&rightBubbleVisible&&rightBubbleDrawable.getBounds().contains(x,y)));
            captured = xfSideHit || niagramInputBackgroundVisibility > 0f && blurredBackgroundDrawable != null && blurredBackgroundDrawable.getAlpha() == 255 && blurredBackgroundDrawable.getBounds().contains(x, y)
                || underKeyboardBackgroundDrawable != null && underKeyboardBackgroundDrawable.getBounds().contains(x, y);

        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            captured = false;
        }

        return captured;
    }
}
