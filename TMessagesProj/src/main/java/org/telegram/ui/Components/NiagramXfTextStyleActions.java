package org.telegram.ui.Components;
import android.text.*;
import android.text.style.CharacterStyle;
import android.text.style.URLSpan;
import android.view.View;
import java.util.function.BooleanSupplier;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.ActionBar.*;
import org.telegram.utils.code.highlight.CodeHighlighting;

/** One bound ordinary composer. All asynchronous insertion is fenced by owner, page, revision and exact text. */
final class NiagramXfTextStyleActions {
    private final EditTextCaption editor;private final ChatActivity host;private final int account,login;private final long uid,dialog;private final BooleanSupplier nativeScope;private final Theme.ResourcesProvider theme;
    private int generation;private AlertDialog input;private NiagramTranslationDialog translation;
    NiagramXfTextStyleActions(EditTextCaption editor,int account,ChatActivity host,BooleanSupplier nativeScope,Theme.ResourcesProvider theme){this.editor=editor;this.account=account;this.host=host;this.nativeScope=nativeScope;this.theme=theme;UserConfig user=UserConfig.getInstance(account);uid=user.getClientUserId();login=user.loginTime;dialog=host==null?0:host.getDialogId();}
    private boolean owner(){UserConfig user=UserConfig.getInstance(account);return host!=null&&!host.isFinished&&!host.isPaused()&&host.isLastFragment()&&host.getParentActivity()!=null&&!host.getParentActivity().isFinishing()&&editor.isAttachedToWindow()&&editor.isEnabled()&&editor.isShown()&&account==UserConfig.selectedAccount&&uid>0&&user.getClientUserId()==uid&&user.loginTime==login&&host.getDialogId()==dialog&&NiagramRestrictedAccess.fullUi();}
    boolean available(){return owner()&&!host.isSecretChat()&&host.getChatMode()==ChatActivity.MODE_DEFAULT&&nativeScope.getAsBoolean();}
    void retire(){generation++;AlertDialog old=input;input=null;if(old!=null)old.dismiss();NiagramTranslationDialog sheet=translation;translation=null;if(sheet!=null)sheet.dismiss();}
    private final class Ticket {
        final Editable text=editor.getText();final String baseline=text==null?null:text.toString();final long revision=editor.xfTextStylesRevision();final int epoch=++generation;final NiagramRestrictedAccess.Token token=NiagramRestrictedAccess.capture(account);final int start,end;final boolean extra;
        Ticket(boolean extra){this.extra=extra;int[] range=editor.xfTextStylesSelection();start=Math.min(range[0],range[1]);end=Math.max(range[0],range[1]);}
        boolean valid(){return owner()&&!host.isSecretChat()&&(!extra||available())&&epoch==generation&&editor.getText()==text&&NiagramRestrictedAccess.current(token)&&NiagramXfTextStylePolicy.current(baseline,text==null?null:text.toString(),revision,editor.xfTextStylesRevision(),start,end);}
    }
    private void error(String fa,String en){if(available())android.widget.Toast.makeText(editor.getContext(),"fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en,android.widget.Toast.LENGTH_SHORT).show();}
    boolean perform(int id){if(!NiagramXfTextStyleMenu.enabled(id))return true;retire();Ticket ticket=new Ticket(id!=R.id.menu_date);if(!ticket.valid())return true;if(id==NiagramXfTextStyleMenu.CODE)code(ticket);else if(id==NiagramXfTextStyleMenu.MENTION)mention(ticket);else if(id==R.id.menu_date)date(ticket);else if(id==R.id.menu_translate)translate(ticket);else return false;return true;}
    private void code(Ticket t){
        EditTextBoldCursor language=new EditTextBoldCursor(editor.getContext());language.setTextSize(18);language.setSingleLine(true);language.setPadding(AndroidUtilities.dp(20),AndroidUtilities.dp(12),AndroidUtilities.dp(20),AndroidUtilities.dp(12));language.setTextColor(Theme.getColor(Theme.key_dialogTextBlack,theme));language.setHintText("fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?"زبان اختیاری، مانند java":"Optional language, e.g. java");
        for(CodeHighlighting.Span span:t.text.getSpans(t.start,t.end,CodeHighlighting.Span.class))if(span.lng!=null){language.setText(span.lng);break;}
        input=new AlertDialog.Builder(host.getParentActivity(),theme).setTitle(NiagramXfTextStyleMenu.label("code")).setView(language).setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.OK),(d,w)->{
            if(!t.valid())return;String selected=language.getText().toString().trim();if(!NiagramXfTextStylePolicy.language(selected)){error("زبان کد معتبر نیست.","Invalid code language.");return;}
            if(t.text.getSpans(t.start,t.end,AnimatedEmojiSpan.class).length>0||t.text.getSpans(t.start,t.end,URLSpan.class).length>0){error("برای کد، متن بدون منشن، پیوند یا ایموجی متحرک انتخاب کنید.","Select text without a mention, link or animated emoji for code.");return;}
            for(TextStyleSpan span:t.text.getSpans(t.start,t.end,TextStyleSpan.class)){int a=t.text.getSpanStart(span),b=t.text.getSpanEnd(span);t.text.removeSpan(span);if(a<t.start)t.text.setSpan(new TextStyleSpan(copyRun(span.getTextStyleRun())),a,t.start,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);if(b>t.end)t.text.setSpan(new TextStyleSpan(copyRun(span.getTextStyleRun())),t.end,b,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}
            for(CodeHighlighting.Span span:t.text.getSpans(t.start,t.end,CodeHighlighting.Span.class)){int a=t.text.getSpanStart(span),b=t.text.getSpanEnd(span);t.text.removeSpan(span);if(a<t.start)t.text.setSpan(new CodeHighlighting.Span(span.smallerSize,span.currentType,span.style,span.lng,t.text.subSequence(a,t.start).toString()),a,t.start,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);if(b>t.end)t.text.setSpan(new CodeHighlighting.Span(span.smallerSize,span.currentType,span.style,span.lng,t.text.subSequence(t.end,b).toString()),t.end,b,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}
            t.text.setSpan(new CodeHighlighting.Span(true,0,null,selected,t.text.subSequence(t.start,t.end).toString()),t.start,t.end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);editor.notifySpansChanged();
        }).create();host.showDialog(input);
    }
    private static TextStyleSpan.TextStyleRun copyRun(TextStyleSpan.TextStyleRun source){TextStyleSpan.TextStyleRun copy=new TextStyleSpan.TextStyleRun(source);copy.lng=source.lng;return copy;}
    private boolean canLink(Ticket t){
        for(URLSpan span:t.text.getSpans(t.start,t.end,URLSpan.class))if(t.text.getSpanStart(span)<t.start||t.text.getSpanEnd(span)>t.end)return false;
        if(t.text.getSpans(t.start,t.end,CodeHighlighting.Span.class).length>0)return false;
        for(TextStyleSpan span:t.text.getSpans(t.start,t.end,TextStyleSpan.class))if((span.getStyleFlags()&(TextStyleSpan.FLAG_STYLE_MONO|TextStyleSpan.FLAG_STYLE_CODE))!=0)return false;
        return true;
    }
    private void link(Ticket t,CharacterStyle span){if(!t.valid())return;if(!canLink(t)){error("ابتدا یک محدودهٔ کامل بدون کد انتخاب کنید.","Select a complete range outside code first.");return;}for(URLSpan old:t.text.getSpans(t.start,t.end,URLSpan.class))t.text.removeSpan(old);t.text.setSpan(span,t.start,t.end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);editor.notifySpansChanged();}
    private void mention(Ticket t){
        EditTextBoldCursor field=new EditTextBoldCursor(editor.getContext());field.setTextSize(18);field.setSingleLine(true);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);field.setPadding(AndroidUtilities.dp(20),AndroidUtilities.dp(12),AndroidUtilities.dp(20),AndroidUtilities.dp(12));field.setTextColor(Theme.getColor(Theme.key_dialogTextBlack,theme));field.setHintText("ID");
        input=new AlertDialog.Builder(host.getParentActivity(),theme).setTitle(NiagramXfTextStyleMenu.label("mention")).setView(field).setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.OK),(d,w)->{
            if(!t.valid())return;long id;try{id=Long.parseLong(field.getText().toString().trim());if(id<=0)throw new NumberFormatException();}catch(NumberFormatException invalid){error("شناسهٔ کاربر معتبر نیست.","Invalid user ID.");return;}
            TLRPC.User user=MessagesController.getInstance(account).getUser(id);if(user==null||user instanceof TLRPC.TL_userEmpty||UserObject.isDeleted(user)){error("کاربر در حافظهٔ این حساب پیدا نشد.","User is not cached in this account.");return;}link(t,new URLSpanUserMention(Long.toString(user.id),3));
        }).create();host.showDialog(input);
    }
    private void date(Ticket t){AlertsCreator.createFormattedDatePickerDialog(editor.getContext(),(date,flags)->{if(!t.valid())return;TextStyleSpan.TextStyleRun run=new TextStyleSpan.TextStyleRun();run.flags=TextStyleSpan.FLAG_STYLE_URL;run.start=t.start;run.end=t.end;TLRPC.TL_messageEntityFormattedDate entity=new TLRPC.TL_messageEntityFormattedDate();entity.date=date;entity.flags=flags;entity.applyFlags();link(t,new FormattedDateSpan(t.text.subSequence(t.start,t.end).toString(),run,entity));},()->{},theme);}
    private void translate(Ticket t){
        CharSequence source=new SpannedString(t.text.subSequence(t.start,t.end));
        java.util.function.Consumer<CharSequence> insert=value->{if(t.valid()&&value!=null){t.text.replace(t.start,t.end,value);editor.setSelection(t.start,t.start+value.length());editor.notifySpansChanged();}};
        translation=new NiagramTranslationDialog(editor.getContext(),account,source,t::valid,value->insert.accept(value),host,theme,true).draftForChat(dialog).translationContext(host.niagramXfTranslationContext(null)).useFormatted(insert);
        host.showDialog(translation);
    }
}
