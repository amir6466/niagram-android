package org.telegram.ui.Components;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.CharacterStyle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.R;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import java.util.function.BooleanSupplier;

/** BGram's optional movable eleven-button selection panel, contained in the owning Activity. */
public final class NiagramMarkdownPanel {
    private final Activity activity;
    private final EditTextCaption editor;
    private final int account;
    private final BooleanSupplier owner;
    private final Theme.ResourcesProvider resources;
    private final SharedPreferences position;
    private PopupWindow window;
    private AlertDialog inputDialog;
    private NiagramTranslationDialog translation;
    private int x, y, width, height, request, requestEpoch;
    private boolean retired;
    private Runnable update;
    public NiagramMarkdownPanel(Activity activity, EditTextCaption editor, int account,
            BooleanSupplier owner, Theme.ResourcesProvider resources) {
        this.activity=activity;this.editor=editor;this.account=account;this.owner=owner;this.resources=resources;
        position=ApplicationLoader.applicationContext.getSharedPreferences("markdownconfig",Context.MODE_PRIVATE);
    }
    private boolean owns() {
        return !retired&&!activity.isFinishing()&&owner.getAsBoolean()&&editor.isAttachedToWindow();
    }
    public void selectionChanged() {
        if(retired)return;
        if(update!=null)AndroidUtilities.cancelRunOnUIThread(update);
        AndroidUtilities.runOnUIThread(update=()->{
            update=null;
            int a=editor.getSelectionStart(),b=editor.getSelectionEnd();
            if(!owns()||!NiagramConfig.account(account).getBoolean("BIFTOR_ENABLE_CUSTOM_MARKDOWN_PANEL",false)
                    ||!editor.hasFocus()||a<0||b<0||a==b||inputDialog!=null||translation!=null){hide();return;}
            show();
        });
    }
    private TextView button(String text,String description) {
        TextView v=new TextView(activity);v.setText(text);v.setTextSize(16);v.setGravity(Gravity.CENTER);
        v.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText,resources));
        v.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector,resources)));
        v.setContentDescription(description);return v;
    }
    private void show() {
        if(!owns())return;
        if(window!=null&&window.isShowing())return;
        width=Math.min(AndroidUtilities.dp(350),Math.max(AndroidUtilities.dp(140),activity.getWindow().getDecorView().getWidth()-AndroidUtilities.dp(20)));
        height=AndroidUtilities.dp(70);
        LinearLayout root=new LinearLayout(activity);root.setOrientation(LinearLayout.HORIZONTAL);root.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg=new GradientDrawable();bg.setColor(Theme.getColor(Theme.key_windowBackgroundWhite,resources));bg.setCornerRadius(AndroidUtilities.dp(6));root.setBackground(bg);
        TextView drag=button("⋮",LocaleController.getString(R.string.niagram_move_format_panel));root.addView(drag,new LinearLayout.LayoutParams(AndroidUtilities.dp(24),height));
        HorizontalScrollView scroll=new HorizontalScrollView(activity);scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout buttons=new LinearLayout(activity);buttons.setGravity(Gravity.CENTER_VERTICAL);scroll.addView(buttons);
        String[] labels={"B","I","S","U","M","\"Q\"","▒","T","URL","@","N"};
        int[] names={R.string.Bold,R.string.Italic,R.string.Strike,R.string.Underline,R.string.Mono,R.string.Quote,R.string.Spoiler,R.string.TranslateMessage,R.string.CreateLink,R.string.BiftorCustomUserMention,R.string.Regular};
        for(int i=0;i<labels.length;i++){
            final int action=i;TextView b=button(labels[i],LocaleController.getString(names[i]));
            buttons.addView(b,new LinearLayout.LayoutParams(AndroidUtilities.dp(35),height));b.setOnClickListener(v->apply(action));
        }
        root.addView(scroll,new LinearLayout.LayoutParams(0,height,1));
        window=new PopupWindow(root,width,height,false);window.setElevation(AndroidUtilities.dp(5));
        window.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);window.setClippingEnabled(true);
        Rect bounds=bounds();int maxX=Math.max(bounds.left,bounds.right-width),maxY=Math.max(bounds.top,bounds.bottom-height);
        x=coordinate(position.getInt("sidex",1),position.getFloat("px",0),bounds.left+AndroidUtilities.dp(10),maxX-AndroidUtilities.dp(10));
        y=coordinate(position.getInt("sidey",0),position.getFloat("py",0),bounds.top+AndroidUtilities.dp(10),maxY-AndroidUtilities.dp(10));
        clamp();
        drag.setOnTouchListener(new View.OnTouchListener(){float lastX,lastY;
            public boolean onTouch(View v,MotionEvent e){
                if(!owns()){hide();return true;}
                if(e.getActionMasked()==MotionEvent.ACTION_DOWN){lastX=e.getRawX();lastY=e.getRawY();return true;}
                if(e.getActionMasked()==MotionEvent.ACTION_MOVE){x+=Math.round(e.getRawX()-lastX);y+=Math.round(e.getRawY()-lastY);lastX=e.getRawX();lastY=e.getRawY();clamp();if(window!=null)window.update(x,y,-1,-1);return true;}
                if(e.getActionMasked()==MotionEvent.ACTION_UP){Rect b=bounds();position.edit().putInt("sidex",2).putInt("sidey",2)
                    .putFloat("px",ratio(x,b.left+AndroidUtilities.dp(10),b.right-width-AndroidUtilities.dp(10)))
                    .putFloat("py",ratio(y,b.top+AndroidUtilities.dp(10),b.bottom-height-AndroidUtilities.dp(10))).apply();return true;}
                return true;
            }});
        try{window.showAtLocation(activity.getWindow().getDecorView(),Gravity.TOP|Gravity.LEFT,x,y);root.setAlpha(0);root.animate().alpha(1).setDuration(150).start();}
        catch(Exception e){FileLog.e(e);hide();}
    }
    private Rect bounds(){Rect b=new Rect();activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(b);return b;}
    private void clamp(){Rect b=bounds();x=Math.max(b.left,Math.min(Math.max(b.left,b.right-width),x));y=Math.max(b.top,Math.min(Math.max(b.top,b.bottom-height),y));}
    private static int coordinate(int side,float value,int start,int end){end=Math.max(start,end);return side==0?start:side==1?end:start+Math.round((end-start)*Math.max(0,Math.min(1,Float.isNaN(value)||Float.isInfinite(value)?0:value)));}
    private static float ratio(int value,int start,int end){return end<=start?0:Math.max(0,Math.min(1,(value-start)/(float)(end-start)));}
    private final class Ticket {
        final Editable text=editor.getText();final String baseline=text==null?"":text.toString();
        final int start=Math.min(editor.getSelectionStart(),editor.getSelectionEnd()),end=Math.max(editor.getSelectionStart(),editor.getSelectionEnd());
        boolean valid(){return owns()&&text!=null&&editor.getText()==text&&start>=0&&end>start&&end<=text.length()&&TextUtils.equals(text,baseline);}
    }
    private void apply(int action){
        Ticket t=new Ticket();if(!t.valid()){hide();return;}
        editor.setSelection(t.start,t.end);
        switch(action){
            case 0:editor.makeSelectedBold();break;case 1:editor.makeSelectedItalic();break;
            case 2:editor.makeSelectedStrike();break;case 3:editor.makeSelectedUnderline();break;
            case 4:editor.makeSelectedMono();break;case 5:editor.makeSelectedQuote();break;
            case 6:editor.makeSelectedSpoiler();break;
            case 7:{hide();final int panelAccount=account;
                translation=new NiagramTranslationDialog(activity,panelAccount,t.text.subSequence(t.start,t.end).toString(),t::valid,value->{
                    if(t.valid()&&value!=null){t.text.replace(t.start,t.end,value);editor.setSelection(t.start,t.start+value.length());editor.notifySpansChanged();}
                },null,resources);
                translation.setOnDismissListener(d->{translation=null;selectionChanged();});translation.show();return;}
            case 8:input(t,false);return;case 9:input(t,true);return;
            case 10:editor.makeSelectedRegular();break;
        }
        selectionChanged();
    }
    private void input(Ticket t,boolean mention){
        hide();EditTextBoldCursor field=new EditTextBoldCursor(activity);field.setTextSize(18);
        field.setSingleLine(true);field.setTextColor(Theme.getColor(Theme.key_dialogTextBlack,resources));
        field.setHint(LocaleController.getString(mention?R.string.BiftorCustomUserMentionId:R.string.URL));
        field.setInputType(mention?android.text.InputType.TYPE_CLASS_NUMBER:android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        if(!mention)field.setText("http://");
        FrameLayout content=new FrameLayout(activity);content.addView(field,LayoutHelper.createFrame(-1,64,Gravity.CENTER,24,0,24,0));
        inputDialog=new AlertDialog.Builder(activity,resources).setTitle(LocaleController.getString(mention?R.string.BiftorCustomUserMention:R.string.CreateLink))
            .setView(content).setPositiveButton(LocaleController.getString(R.string.OK),null).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create();
        inputDialog.setOnDismissListener(d->{inputDialog=null;++requestEpoch;if(request!=0){ConnectionsManager.getInstance(account).cancelRequest(request,true);request=0;}selectionChanged();});
        inputDialog.setOnShowListener(d->{field.requestFocus();field.selectAll();AndroidUtilities.showKeyboard(field);
            inputDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                if(!t.valid()){inputDialog.dismiss();return;}
                String value=field.getText().toString().trim();if(TextUtils.isEmpty(value)){AndroidUtilities.shakeView(field);return;}
                if(!mention){setLink(t,new URLSpanReplacement(value));inputDialog.dismiss();return;}
                long id;try{id=Long.parseLong(value);if(id<=0)throw new NumberFormatException();}catch(Exception e){AndroidUtilities.shakeView(field);return;}
                TLRPC.User user=MessagesController.getInstance(account).getUser(id);
                if(user!=null){setLink(t,new URLSpanUserMention(Long.toString(id),1));inputDialog.dismiss();return;}
                if(request!=0)return;
                TLRPC.TL_users_getUsers req=new TLRPC.TL_users_getUsers();TLRPC.TL_inputUser peer=new TLRPC.TL_inputUser();peer.user_id=id;req.id.add(peer);
                final AlertDialog dialog=inputDialog;
                final int epoch=++requestEpoch;
                request=ConnectionsManager.getInstance(account).sendRequest(req,(response,error)->AndroidUtilities.runOnUIThread(()->{
                    if(epoch!=requestEpoch)return;
                    request=0;if(!t.valid()||inputDialog!=dialog)return;
                    if(error==null&&response instanceof org.telegram.tgnet.Vector){
                        org.telegram.tgnet.Vector<?> vector=(org.telegram.tgnet.Vector<?>)response;
                        if(vector.objects.size()==1&&vector.objects.get(0) instanceof TLRPC.User&&((TLRPC.User)vector.objects.get(0)).id==id){
                            TLRPC.User found=(TLRPC.User)vector.objects.get(0);
                            if(!(found instanceof TLRPC.TL_userEmpty)){MessagesController.getInstance(account).putUser(found,false);setLink(t,new URLSpanUserMention(Long.toString(id),1));dialog.dismiss();return;}
                        }
                    }
                    AndroidUtilities.shakeView(field);
                }));
            });
        });inputDialog.show();
    }
    private void setLink(Ticket t,CharacterStyle span){
        if(!t.valid())return;
        for(CharacterStyle old:t.text.getSpans(t.start,t.end,CharacterStyle.class)){
            if(old instanceof AnimatedEmojiSpan||old instanceof QuoteSpan.QuoteStyleSpan)continue;
            int a=t.text.getSpanStart(old),b=t.text.getSpanEnd(old);t.text.removeSpan(old);
            if(a<t.start)t.text.setSpan(old,a,t.start,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if(b>t.end)t.text.setSpan(old,t.end,b,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        t.text.setSpan(span,t.start,t.end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);editor.notifySpansChanged();
    }
    public void hide(){if(window!=null){window.dismiss();window=null;}}
    public void destroy(){
        retired=true;if(update!=null){AndroidUtilities.cancelRunOnUIThread(update);update=null;}
        hide();if(request!=0){ConnectionsManager.getInstance(account).cancelRequest(request,true);request=0;}
        if(inputDialog!=null)inputDialog.dismiss();if(translation!=null)translation.dismiss();
    }
}
