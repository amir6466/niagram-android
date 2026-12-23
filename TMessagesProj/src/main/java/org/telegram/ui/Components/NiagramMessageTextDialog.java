package org.telegram.ui.Components;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannedString;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import java.util.function.BooleanSupplier;
import java.util.function.BiConsumer;

/** Original selectable bubble, quotation and reply-to-selection; no mutable global selected message. */
public final class NiagramMessageTextDialog {
    public static void show(BaseFragment host,CharSequence body,boolean outgoing,BooleanSupplier owner,
            BiConsumer<String,Boolean> insert){
        if(body==null||body.length()==0||owner==null||!owner.getAsBoolean()||host.getParentActivity()==null)return;
        final CharSequence captured=new SpannedString(body);
        LinearLayout content=new LinearLayout(host.getParentActivity());content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout tools=new LinearLayout(host.getParentActivity());tools.setGravity(Gravity.CENTER);
        final TextView[] buttons=new TextView[2];
        for(int i=0;i<2;i++){
            TextView button=new TextView(host.getParentActivity());buttons[i]=button;
            button.setText(LocaleController.getString(i==0?R.string.BiftorQuotation:R.string.BiftorReply));
            button.setTextSize(14);button.setGravity(Gravity.CENTER);button.setTypeface(AndroidUtilities.bold());
            button.setTextColor(Theme.getColor(Theme.key_dialogButton));button.setEnabled(false);button.setAlpha(.5f);
            button.setBackground(Theme.getRoundRectSelectorDrawable(Theme.getColor(Theme.key_dialogButton)));
            tools.addView(button,LayoutHelper.createLinear(100,48));
        }
        content.addView(tools,LayoutHelper.createLinear(-1,48));
        TextView text=new TextView(host.getParentActivity()){
            @Override protected void onSelectionChanged(int start,int end){super.onSelectionChanged(start,end);
                for(TextView b:buttons)if(b!=null){boolean selected=start>=0&&end>start;b.setEnabled(selected);b.setAlpha(selected?1f:.5f);}}
        };
        text.setCustomSelectionActionModeCallback(new android.view.ActionMode.Callback(){
            @Override public boolean onCreateActionMode(android.view.ActionMode mode,android.view.Menu menu){return owner.getAsBoolean();}
            @Override public boolean onPrepareActionMode(android.view.ActionMode mode,android.view.Menu menu){if(!owner.getAsBoolean()){mode.finish();return false;}return true;}
            @Override public boolean onActionItemClicked(android.view.ActionMode mode,android.view.MenuItem item){if(!owner.getAsBoolean()){mode.finish();return true;}return false;}
            @Override public void onDestroyActionMode(android.view.ActionMode mode){}
        });
        text.setTextIsSelectable(true);text.setFocusableInTouchMode(true);text.setTextSize(SharedConfig.fontSize);
        text.setTypeface(AndroidUtilities.bold());text.setPadding(AndroidUtilities.dp(10),AndroidUtilities.dp(10),AndroidUtilities.dp(10),AndroidUtilities.dp(10));
        text.setTextColor(Theme.getColor(outgoing?Theme.key_chat_messageTextOut:Theme.key_chat_messageTextIn));
        GradientDrawable bubble=new GradientDrawable();float a=AndroidUtilities.dp(15),b=AndroidUtilities.dp(5);
        bubble.setCornerRadii(outgoing?new float[]{a,a,b,b,b,b,a,a}:new float[]{b,b,a,a,a,a,b,b});
        bubble.setColor(Theme.getColor(outgoing?Theme.key_chat_outBubble:Theme.key_chat_inBubble));text.setBackground(bubble);text.setText(captured);
        ScrollView scroll=new ScrollView(host.getParentActivity());scroll.setFillViewport(false);scroll.addView(text);content.addView(scroll,LayoutHelper.createLinear(-1,-2,10,2,10,10));
        AlertDialog dialog=new AlertDialog.Builder(host.getParentActivity(),host.getResourceProvider()).setView(content)
                .setNegativeButton(LocaleController.getString(R.string.Close),null)
                .setPositiveButton(LocaleController.getString(R.string.Copy),(d,w)->{
                    if(!owner.getAsBoolean())return;int start=text.getSelectionStart(),end=text.getSelectionEnd();
                    AndroidUtilities.addToClipboard(start>=0&&end>start?captured.subSequence(start,end):captured);
                }).create();
        for(int i=0;i<2;i++){final boolean reply=i==1;buttons[i].setOnClickListener(v->{
            if(!owner.getAsBoolean())return;int start=text.getSelectionStart(),end=text.getSelectionEnd();
            if(start<0||end<=start||end>captured.length())return;insert.accept(captured.subSequence(start,end).toString(),reply);dialog.dismiss();
        });}
        host.showDialog(dialog);
    }
}
