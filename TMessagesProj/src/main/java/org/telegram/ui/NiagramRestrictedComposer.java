package org.telegram.ui;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;

/** Memory-only plain-text composer, scoped to the current top fragment. */
public final class NiagramRestrictedComposer extends LinearLayout {
    private final BaseFragment fragment;
    private final BooleanSupplier session;
    private final Consumer<String> accepted;
    private final EditText input;
    private final TextView send,status;
    private final long dialog;
    private NiagramRestrictedTextSender sender;
    private boolean retired;
    public NiagramRestrictedComposer(Context context,BaseFragment fragment,long dialog,BooleanSupplier session,Consumer<String> accepted){
        super(context);this.fragment=fragment;this.dialog=dialog;this.session=session;this.accepted=accepted;setOrientation(VERTICAL);
        setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        input=new EditText(context);input.setTextSize(16);input.setHint(LocaleController.getString(R.string.TypeMessage));
        input.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));input.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setMinLines(1);input.setMaxLines(4);input.setSaveEnabled(false);input.setPrivateImeOptions("nm");
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MessagesController.getInstance(fragment.getCurrentAccount()).getMaxMessageLength())});
        int pad=AndroidUtilities.dp(12);input.setPadding(pad,pad,pad,pad);addView(input,new LayoutParams(-1,-2));
        LinearLayout controls=new LinearLayout(context);controls.setOrientation(HORIZONTAL);
        status=new TextView(context);status.setTextSize(13);status.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));status.setPadding(pad,pad,pad,pad);
        controls.addView(status,new LayoutParams(0,-2,1));send=new TextView(context);send.setText(LocaleController.getString(R.string.Send));send.setTextSize(16);
        send.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));send.setPadding(pad,pad,pad,pad);controls.addView(send,new LayoutParams(-2,-2));addView(controls);
        send.setOnClickListener(v->send());
    }
    private boolean live(){return !retired&&!fragment.isFinished&&!fragment.isPaused()&&isAttachedToWindow()
            &&fragment.getParentLayout()!=null&&fragment.getParentLayout().getLastFragment()==fragment&&session.getAsBoolean();}
    private void send(){
        if(sender!=null||!live())return;
        final String text=input.getText().toString();if(text.trim().isEmpty())return;
        send.setEnabled(false);input.setEnabled(false);status.setText(LocaleController.getString(R.string.NiagramRestrictedSending));
        sender=new NiagramRestrictedTextSender(fragment.getCurrentAccount(),dialog,text,this::live,(result,id)->{
            if(!live())return;sender=null;send.setEnabled(true);input.setEnabled(true);
            if(result==NiagramRestrictedTextSender.Result.ACCEPTED){input.setText("");status.setText(LocaleController.getString(R.string.NiagramRestrictedSent));accepted.accept(text);}
            else status.setText(LocaleController.getString(result==NiagramRestrictedTextSender.Result.WAIT?R.string.NiagramRestrictedWait:
                    result==NiagramRestrictedTextSender.Result.UNKNOWN?R.string.NiagramRestrictedUnknown:R.string.NiagramRestrictedSendUnavailable));
        });sender.start();
    }
    /** Retires the attempt capability. Accepted server messages are never recalled. */
    public void retire(){retired=true;if(sender!=null)sender.cancel();sender=null;input.setText("");status.setText("");input.setEnabled(false);send.setEnabled(false);}
}
