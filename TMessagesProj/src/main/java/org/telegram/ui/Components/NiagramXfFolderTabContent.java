package org.telegram.ui.Components;
import android.content.Context;import android.graphics.*;import android.graphics.drawable.Drawable;import android.text.*;import android.text.style.ReplacementSpan;
import org.telegram.messenger.*;
/** Local display adapter. The canonical folder title/entities and server folder are never rewritten. */
public final class NiagramXfFolderTabContent {
 private NiagramXfFolderTabContent(){}
 public static int mode(){return NiagramXfTabContentPolicy.mode(NiagramXfConfig.globalInt("TabsTitleType",-1));}
 public static CharSequence title(Context context,CharSequence title,Drawable custom,boolean all,int flags,int mode){
  if(mode<0||mode==0)return title;
  Drawable icon=custom;
  if(icon==null)icon=NiagramFolderIcons.load(context,NiagramXfTabContentPolicy.icon(all,flags,MessagesController.DIALOG_FILTER_FLAG_ALL_CHATS,MessagesController.DIALOG_FILTER_FLAG_CONTACTS,MessagesController.DIALOG_FILTER_FLAG_NON_CONTACTS,MessagesController.DIALOG_FILTER_FLAG_GROUPS,MessagesController.DIALOG_FILTER_FLAG_BOTS,MessagesController.DIALOG_FILTER_FLAG_CHANNELS,MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_READ,MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_MUTED));
  if(icon==null)return title;
  SpannableStringBuilder result=new SpannableStringBuilder("\ufffc");
  result.setSpan(new Icon(icon,AndroidUtilities.dp(28)),0,1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  if(mode==2)result.append(" ").append(title);
  return result;
 }
 private static final class Icon extends ReplacementSpan {
  private final Drawable icon;private final int size;
  Icon(Drawable drawable,int size){this.icon=drawable;this.size=size;}
  @Override public int getSize(Paint paint,CharSequence text,int start,int end,Paint.FontMetricsInt fm){if(fm!=null){paint.getFontMetricsInt(fm);int center=(fm.ascent+fm.descent)/2;fm.ascent=Math.min(fm.ascent,center-size/2);fm.descent=Math.max(fm.descent,center+(size+1)/2);fm.top=Math.min(fm.top,fm.ascent);fm.bottom=Math.max(fm.bottom,fm.descent);}return size;}
  @Override public void draw(Canvas canvas,CharSequence text,int start,int end,float x,int top,int y,int bottom,Paint paint){int save=canvas.save();canvas.translate(x,(top+bottom-size)/2f);icon.setColorFilter(new PorterDuffColorFilter(paint.getColor(),PorterDuff.Mode.SRC_IN));icon.setAlpha(paint.getAlpha());icon.setBounds(0,0,size,size);icon.draw(canvas);icon.setAlpha(255);canvas.restoreToCount(save);}
 }
}
