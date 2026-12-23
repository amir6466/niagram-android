package org.telegram.messenger;

import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import org.telegram.ui.Components.ColoredImageSpan;

/** Message presentation only. Never rewrites a TL message, date, identifier, entity or lifetime. */
public final class NiagramXfMessageAppearance {
    private NiagramXfMessageAppearance() {}
    private static final class EditedIconSpan extends ColoredImageSpan {
        EditedIconSpan(Drawable drawable) { super(drawable, ALIGN_CENTER); }
    }
    private static Drawable editedDrawable() {
        if (ApplicationLoader.applicationContext == null) return null;
        try {
            int id = ApplicationLoader.applicationContext.getResources().getIdentifier("niagram_xf_msg_edit_12", "drawable", ApplicationLoader.applicationContext.getPackageName());
            return id == 0 ? null : ApplicationLoader.applicationContext.getResources().getDrawable(id).mutate();
        } catch (RuntimeException missing) { return null; }
    }
    public static boolean hasEditedIcon(CharSequence text) {
        return text instanceof Spanned && ((Spanned) text).getSpans(0, text.length(), EditedIconSpan.class).length != 0;
    }
    /** Bound custom label to one safe plain line without changing edit/date metadata. */
    public static String editedLabel(String value){
        if(value==null||value.isEmpty())return "";StringBuilder result=new StringBuilder();
        for(int i=0;i<Math.min(value.length(),1024);){int cp=value.codePointAt(i);i+=Character.charCount(cp);int type=Character.getType(cp);
            if(Character.isISOControl(cp)||type==Character.LINE_SEPARATOR||type==Character.PARAGRAPH_SEPARATOR||cp>=0xD800&&cp<=0xDFFF)continue;
            if(result.length()+Character.charCount(cp)>64)break;result.appendCodePoint(cp);
        }return result.toString().trim();
    }
    public static CharSequence decorateTime(MessageObject current, MessageObject timeSource, CharSequence display, String nativeTime, boolean edited) {
        if (display == null || nativeTime == null || nativeTime.isEmpty() || current == null || timeSource == null || timeSource.messageOwner == null) return display;
        boolean icon = edited && !current.notime && current.realDate == 0 && !current.isRepostPreview
                && NiagramXfConfig.globalBool("UseEditedIcon", false);
        boolean id = NiagramXfConfig.globalBool("ShowMessageID", false);
        String custom=edited&&!icon&&!current.notime&&current.realDate==0&&!current.isRepostPreview?editedLabel(NiagramXfConfig.globalString("CustomEditedMessage","")):"";
        if (!icon && !id && custom.isEmpty()) return display;
        SpannableStringBuilder result = null;
        if(!custom.isEmpty()){
            String nativeLabel=LocaleController.getString(R.string.EditedMessage);int start=display.toString().indexOf(nativeTime),relative=nativeLabel.isEmpty()?-1:nativeTime.indexOf(nativeLabel);
            if(start>=0&&relative>=0){result=new SpannableStringBuilder(display);result.replace(start+relative,start+relative+nativeLabel.length(),custom);}
        }
        if (icon) {
            Drawable drawable = editedDrawable();
            int start = display.toString().indexOf(nativeTime);
            if (drawable != null && start >= 0) {
                result = new SpannableStringBuilder(display);
                String label = LocaleController.getString(R.string.EditedMessage);
                int relative = label.isEmpty() ? -1 : nativeTime.indexOf(label);
                int position = relative < 0 ? start : start + relative;
                if (relative >= 0) result.replace(position, position + label.length(), "\uFFFC");
                else result.insert(position, "\uFFFC ");
                result.setSpan(new EditedIconSpan(drawable), position, position + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        if (id) {
            if (result == null) result = new SpannableStringBuilder(display);
            result.append(" | ").append(Integer.toString(timeSource.messageOwner.id));
        }
        return result == null ? display : result;
    }
    public static String forwardDate(MessageObject message, String original) {
        if (!NiagramXfConfig.globalBool("DateOfForwardedMsg", false) || message == null || message.messageOwner == null
                || message.messageOwner.fwd_from == null || message.messageOwner.fwd_from.date <= 0) return original;
        long date = message.messageOwner.fwd_from.date;
        String day = LocaleController.formatDate(date);
        String time = LocaleController.getInstance().getFormatterDay().format(date * 1000L);
        return original + " · " + day + (day.equals(time) ? "" : " " + time);
    }
}
