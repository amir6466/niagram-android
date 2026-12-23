package org.telegram.messenger;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
/** Copies visual spans at identical UTF16 offsets. Never edits the TL message or its entities. */
public final class NiagramXfZalgoDisplay {
    private NiagramXfZalgoDisplay() {}
    public static CharSequence mask(CharSequence text) {
        if(text==null||!NiagramXfConfig.globalBool("ZalgoFilter",false))return text;
        String raw=text.toString(),masked=NiagramXfZalgoText.mask(raw,true);
        if(masked==raw)return text;
        if(!(text instanceof Spanned))return masked;
        SpannableString display=new SpannableString(masked);
        TextUtils.copySpansFrom((Spanned)text,0,text.length(),Object.class,display,0);
        return display;
    }
    public static String name(String text) { return NiagramXfZalgoText.mask(text,NiagramXfConfig.globalBool("ZalgoFilter",false)); }
}
