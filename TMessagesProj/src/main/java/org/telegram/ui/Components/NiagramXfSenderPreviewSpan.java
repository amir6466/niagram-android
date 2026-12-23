package org.telegram.ui.Components;
import android.graphics.Canvas;import android.graphics.Paint;import android.text.style.ReplacementSpan;import android.view.View;
import org.telegram.messenger.*;import org.telegram.tgnet.TLObject;
/** One native ImageReceiver per dialog cell; spans use the native text layout's bidi/baseline coordinates. */
public final class NiagramXfSenderPreviewSpan extends ReplacementSpan {
    private final ImageReceiver image;private final AvatarDrawable placeholder=new AvatarDrawable();private final int account;private final View parent;private boolean bound;
    public NiagramXfSenderPreviewSpan(View parent,int account){
        this.account=account;this.parent=parent;image=new ImageReceiver(parent);image.setCurrentAccount(account);image.setInvalidateAll(true);
        parent.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){if(bound)image.onAttachedToWindow();}public void onViewDetachedFromWindow(View v){image.onDetachedFromWindow();}});
    }
    public void bind(TLObject peer){placeholder.setInfo(account,peer);image.setForUserOrChat(peer,placeholder);bound=true;if(parent.isAttachedToWindow()&&!image.isAttachedToWindow())image.onAttachedToWindow();}
    public void clear(){if(bound){bound=false;image.onDetachedFromWindow();image.clearImage();}}
    @Override public int getSize(Paint paint,CharSequence text,int start,int end,Paint.FontMetricsInt fm){return AndroidUtilities.dp(16);}
    @Override public void draw(Canvas canvas,CharSequence text,int start,int end,float x,int top,int y,int bottom,Paint paint){
        int size=AndroidUtilities.dp(16);image.setRoundRadius(NiagramXfAvatarCorners.radius(size/2,size,false));
        image.setImageCoords(x,(top+bottom-size)/2f,size,size);image.setAlpha(paint.getAlpha()/255f);image.draw(canvas);
    }
}
