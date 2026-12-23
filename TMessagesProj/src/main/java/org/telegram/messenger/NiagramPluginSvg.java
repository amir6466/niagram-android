package org.telegram.messenger;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import org.telegram.ui.ActionBar.Theme;
/** Real adapters for signatures published by the original elyxcore.assets facade. */
public final class NiagramPluginSvg {
 private static int size(Integer value,int fallback){int n=value==null?fallback:value;if(n<1||n>4096)throw new IllegalArgumentException("SVG size must be 1..4096");return n;}
 public static Drawable getDrawable(String xml,Integer width,Integer height){
  SvgHelper.SvgDrawable vector=SvgHelper.getDrawable(xml);if(vector==null)throw new IllegalArgumentException("Invalid SVG");
  if(width==null&&height==null)return vector;
  int w=size(width,Math.max(1,vector.getIntrinsicWidth())),h=size(height,Math.max(1,vector.getIntrinsicHeight()));
  Bitmap bitmap=SvgHelper.getBitmap(xml,w,h,false);if(bitmap==null)throw new IllegalArgumentException("Invalid SVG");return new BitmapDrawable(ApplicationLoader.applicationContext.getResources(),bitmap);
 }
 public static Bitmap getBitmap(String xml,boolean white,int width,int height){Bitmap result=SvgHelper.getBitmap(xml,size(width,32),size(height,32),white);if(result==null)throw new IllegalArgumentException("Invalid SVG");return result;}
 public static SvgHelper.SvgDrawable getThumb(String xml,int colorKey,float alpha){if(Float.isNaN(alpha)||alpha<0||alpha>1)throw new IllegalArgumentException("SVG alpha must be 0..1");SvgHelper.SvgDrawable vector=SvgHelper.getDrawable(xml);if(vector==null)throw new IllegalArgumentException("Invalid SVG");vector.setColor(Theme.getColor(colorKey));vector.setAlpha(Math.round(255*alpha));return vector;}
 private NiagramPluginSvg(){}
}
