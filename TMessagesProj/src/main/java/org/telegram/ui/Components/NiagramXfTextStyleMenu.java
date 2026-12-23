package org.telegram.ui.Components;
import android.graphics.Typeface;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.Menu;
import android.view.MenuItem;
import java.util.*;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;

/** Preserve native eligibility and compose in the chosen order before Menu adapters consume each item. */
public final class NiagramXfTextStyleMenu {
    public static final int CODE=0x6e780601,MENTION=0x6e780602;
    private NiagramXfTextStyleMenu(){}
    public static int id(String key){switch(key){case "quote":return R.id.menu_quote;case "spoiler":return R.id.menu_spoiler;case "bold":return R.id.menu_bold;case "italic":return R.id.menu_italic;case "mono":return R.id.menu_mono;case "strike":return R.id.menu_strike;case "underline":return R.id.menu_underline;case "link":return R.id.menu_link;case "date":return R.id.menu_date;case "regular":return R.id.menu_regular;case "translate":return R.id.menu_translate;case "code":return CODE;case "mention":return MENTION;default:return 0;}}
    public static String key(int id){for(String key:NiagramXfTextStylePolicy.NATIVE_ORDER)if(id(key)==id)return key;return null;}
    public static String preference(String key){switch(key){case "quote":return "TextQuote";case "spoiler":return "TextSpoiler";case "bold":return "TextBold";case "italic":return "TextItalic";case "mono":return "TextMonospace";case "strike":return "TextStrikethrough";case "underline":return "TextUnderline";case "link":return "TextLink";case "date":return "TextCreateDate";case "regular":return "TextRegular";case "translate":return "TextTranslate";case "code":return "TextMonoCode";case "mention":return "TextCreateMention";default:return null;}}
    public static boolean extra(String key){return "translate".equals(key)||"code".equals(key)||"mention".equals(key);}
    public static boolean enabled(int id){String key=key(id);return key==null||NiagramXfConfig.globalBool(preference(key),!extra(key));}
    public static String label(String key){boolean fa="fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());switch(key){case "code":return fa?"بلوک کد":"Code block";case "mention":return fa?"ساخت منشن کاربر":"Create user mention";case "translate":return LocaleController.getString(R.string.TranslateMessage);case "bold":return LocaleController.getString(R.string.Bold);case "italic":return LocaleController.getString(R.string.Italic);case "mono":return LocaleController.getString(R.string.Mono);case "strike":return LocaleController.getString(R.string.Strike);case "underline":return LocaleController.getString(R.string.Underline);case "quote":return LocaleController.getString(R.string.Quote);case "spoiler":return LocaleController.getString(R.string.Spoiler);case "link":return LocaleController.getString(R.string.CreateLink);case "date":return LocaleController.getString(R.string.FormattedDate);case "regular":return LocaleController.getString(R.string.Regular);default:return key;}}
    public static void fill(Menu menu,TLRPC.EncryptedChat encrypted,boolean chat,boolean links,boolean mono,boolean spoilers,EditTextCaption editor){
        for(String key:NiagramXfTextStylePolicy.NATIVE_ORDER)if(menu.findItem(id(key))!=null){filter(menu,editor);return;}
        if(Build.VERSION.SDK_INT>=23)menu.removeItem(android.R.id.shareText);
        boolean bound=editor!=null&&editor.xfTextStylesAvailable();int order=6;
        String csv=NiagramXfConfig.globalString("TextStyleOrder",null);
        for(String key:NiagramXfTextStylePolicy.order(csv)){
            if(!enabled(id(key))||extra(key)&&(!bound||!chat||encrypted!=null))continue;
            if("quote".equals(key)&&!chat||"spoiler".equals(key)&&!spoilers||"mono".equals(key)&&!mono||"code".equals(key)&&!mono||"link".equals(key)&&!links||"date".equals(key)&&(!chat||encrypted!=null))continue;
            if(("strike".equals(key)||"underline".equals(key))&&encrypted!=null&&AndroidUtilities.getPeerLayerVersion(encrypted.layer)<101)continue;
            CharSequence title=label(key);SpannableStringBuilder styled=new SpannableStringBuilder(title);
            if("bold".equals(key))styled.setSpan(new TypefaceSpan(AndroidUtilities.bold()),0,styled.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else if("italic".equals(key))styled.setSpan(new TypefaceSpan(AndroidUtilities.getTypeface("fonts/ritalic.ttf")),0,styled.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else if("mono".equals(key)||"code".equals(key))styled.setSpan(new TypefaceSpan(Typeface.MONOSPACE),0,styled.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else if("strike".equals(key)||"underline".equals(key)){TextStyleSpan.TextStyleRun run=new TextStyleSpan.TextStyleRun();run.flags="strike".equals(key)?TextStyleSpan.FLAG_STYLE_STRIKE:TextStyleSpan.FLAG_STYLE_UNDERLINE;styled.setSpan(new TextStyleSpan(run),0,styled.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}
            menu.add(R.id.menu_groupbolditalic,id(key),order++,styled);
        }
    }
    public static void filter(Menu menu,EditTextCaption editor){for(int i=0;i<menu.size();i++){MenuItem item=menu.getItem(i);String key=key(item.getItemId());if(key!=null&&(!enabled(item.getItemId())||extra(key)&&(editor==null||!editor.xfTextStylesAvailable())))item.setVisible(false);if(item.hasSubMenu())filter(item.getSubMenu(),editor);}}
}
