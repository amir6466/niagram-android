package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.core.graphics.ColorUtils;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.glass.GlassTabView;

/** BGram's 46dp circle/32dp icon/12sp label and 200ms selection, with current native tab actions. */
public final class NiagramAttachTab extends FrameLayout {
    private final Theme.ResourcesProvider resources;
    private final TextView label;
    private final RLottieImageView icon;
    private final BackupImageView avatar;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean bot;
    private boolean botIcon, selected, premium, error;
    private float checked, attachScale = 1;
    private int backgroundKey = Theme.key_chat_attachContactBackground;
    private int textKey = Theme.key_chat_attachContactText;
    private int botBackground, botText;
    private String counter;
    private ValueAnimator animation;
    private RLottieDrawable originalIcon;
    private int originalIndex = -1;

    private NiagramAttachTab(Context context, Theme.ResourcesProvider resources, boolean bot) {
        super(context); this.resources = resources; this.bot = bot; setWillNotDraw(false);
        icon = new RLottieImageView(context); icon.setScaleType(ImageView.ScaleType.CENTER);
        addView(icon, LayoutHelper.createFrame(32,32, Gravity.TOP|Gravity.CENTER_HORIZONTAL,0,18,0,0));
        avatar = new BackupImageView(context); avatar.setRoundRadius(dp(25)); avatar.setVisibility(bot?VISIBLE:GONE);
        addView(avatar,LayoutHelper.createFrame(46,46,Gravity.TOP|Gravity.CENTER_HORIZONTAL,0,9,0,0));
        if(bot)icon.setVisibility(GONE);
        label = new TextView(context);label.setTextSize(TypedValue.COMPLEX_UNIT_SP,12);
        label.setGravity(Gravity.CENTER_HORIZONTAL);label.setMaxLines(bot?1:2);label.setSingleLine(bot);
        label.setEllipsize(TextUtils.TruncateAt.END);label.setLineSpacing(-dp(2),1);
        label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(label,LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,LayoutHelper.WRAP_CONTENT,Gravity.TOP|Gravity.LEFT,bot?6:0,bot?60:62,bot?6:0,0));
        badgePaint.setTextSize(dp(10));badgePaint.setTypeface(AndroidUtilities.bold());badgePaint.setTextAlign(Paint.Align.CENTER);
        updateColors();
    }
    public static NiagramAttachTab createAttachTab(Context c,Theme.ResourcesProvider r){return new NiagramAttachTab(c,r,false);}
    public static NiagramAttachTab createAttachBotTab(Context c,Theme.ResourcesProvider r){return new NiagramAttachTab(c,r,true);}
    public BackupImageView getBackupImageView(){return avatar;}
    public void setText(CharSequence text){label.setText(text);setContentDescription(text);}
    public void onPreBind(){counter=null;premium=false;error=false;}
    public void setCounter(String value,boolean error,boolean animated){counter=value;this.error=error;invalidate();}
    public void setPremiumBadge(boolean value){premium=value;invalidate();}
    public void setAttachScale(float value){attachScale=value;applySelection();}
    public void setSelected(boolean value,boolean animated){
        if(animation!=null){animation.cancel();animation=null;}
        boolean changed=selected!=value;selected=value;
        if(!animated){checked=value?1:0;applySelection();icon.stopAnimation();icon.setProgress(0);return;}
        if(changed&&value){icon.setProgress(0);icon.playAnimation();}
        animation=ValueAnimator.ofFloat(checked,value?1:0);animation.setDuration(200);
        animation.addUpdateListener(a->{checked=(float)a.getAnimatedValue();applySelection();});animation.start();
    }
    private void applySelection(){
        float scale=attachScale*(1-checked*.06f);icon.setScaleX(scale);icon.setScaleY(scale);avatar.setScaleX(scale);avatar.setScaleY(scale);
        label.setScaleX(attachScale);label.setScaleY(attachScale);updateColors();
    }
    public void setTabAnimation(GlassTabView.TabAnimation tab){
        originalIndex = tab==GlassTabView.TabAnimation.GALLERY?0:tab==GlassTabView.TabAnimation.MUSIC?1:
                tab==GlassTabView.TabAnimation.FILES?2:tab==GlassTabView.TabAnimation.CONTACTS?3:
                tab==GlassTabView.TabAnimation.LOCATION?4:tab==GlassTabView.TabAnimation.POLL?5:-1;
        backgroundKey=tab==GlassTabView.TabAnimation.GALLERY?Theme.key_chat_attachGalleryBackground:
                tab==GlassTabView.TabAnimation.MUSIC?Theme.key_chat_attachAudioBackground:
                tab==GlassTabView.TabAnimation.FILES||tab==GlassTabView.TabAnimation.ARTICLE?Theme.key_chat_attachFileBackground:
                tab==GlassTabView.TabAnimation.LOCATION?Theme.key_chat_attachLocationBackground:
                tab==GlassTabView.TabAnimation.POLL||tab==GlassTabView.TabAnimation.CHECKLIST?Theme.key_chat_attachPollBackground:Theme.key_chat_attachContactBackground;
        textKey=tab==GlassTabView.TabAnimation.GALLERY?Theme.key_chat_attachGalleryText:
                tab==GlassTabView.TabAnimation.MUSIC?Theme.key_chat_attachAudioText:
                tab==GlassTabView.TabAnimation.FILES||tab==GlassTabView.TabAnimation.ARTICLE?Theme.key_chat_attachFileText:
                tab==GlassTabView.TabAnimation.LOCATION?Theme.key_chat_attachLocationText:
                tab==GlassTabView.TabAnimation.POLL||tab==GlassTabView.TabAnimation.CHECKLIST?Theme.key_chat_attachPollText:Theme.key_chat_attachContactText;
        icon.clearAnimationDrawable();originalIcon=null;
        if(originalIndex>=0){
            int[] raw={R.raw.niagram_attach_gallery,R.raw.niagram_attach_music,R.raw.niagram_attach_file,R.raw.niagram_attach_contact,R.raw.niagram_attach_location,R.raw.niagram_attach_poll};
            originalIcon=new RLottieDrawable(raw[originalIndex],dp(26),dp(26));icon.setAnimation(originalIcon);icon.setColorFilter(null);
        }else if(tab.iconStatic!=-1){icon.setImageResource(tab.iconStatic);icon.setColorFilter(new PorterDuffColorFilter(color(Theme.key_chat_attachIcon),PorterDuff.Mode.SRC_IN));}
        else{icon.setAnimation(tab.iconToFilled,26,26);icon.setColorFilter(new PorterDuffColorFilter(color(Theme.key_chat_attachIcon),PorterDuff.Mode.SRC_IN));}
        updateColors();
    }
    public void setAttachBotUser(TLRPC.User user,int account){
        if(user==null)return;botIcon=false;avatar.getImageReceiver().setCurrentAccount(account);
        AvatarDrawable placeholder=new AvatarDrawable();placeholder.setInfo(account,user);
        setText(ContactsController.formatName(user.first_name,user.last_name));avatar.setForUserOrChat(user,placeholder);
        avatar.setSize(-1,-1);avatar.setRoundRadius(dp(25));avatar.setColorFilter(null);setBotMargins(false);updateColors();
    }
    public void setAttachBot(TLRPC.User user,TLRPC.TL_attachMenuBot bot,int account){
        if(user==null||bot==null)return;botIcon=true;avatar.getImageReceiver().setCurrentAccount(account);setText(bot.short_name);
        TLRPC.TL_attachMenuBotIcon image=MediaDataController.getAnimatedAttachMenuBotIcon(bot,false);
        boolean animated=image!=null;if(image==null)image=MediaDataController.getStaticAttachMenuBotIcon(bot);
        botBackground=color(Theme.key_chat_attachContactBackground);botText=color(Theme.key_chat_attachContactText);
        avatar.getImageReceiver().setAllowStartLottieAnimation(false);avatar.clearImage();
        if(image!=null){
            for(TLRPC.TL_attachMenuBotIconColor c:image.colors){
                boolean dark=Theme.getCurrentTheme().isDark();
                if(c.name.equals(dark?"dark_icon":"light_icon"))botBackground=c.color;
                if(c.name.equals(dark?"dark_text":"light_text"))botText=c.color;
            }
            botBackground=ColorUtils.setAlphaComponent(botBackground,255);botText=ColorUtils.setAlphaComponent(botText,255);
            avatar.setImage(ImageLocation.getForDocument(image.icon),String.valueOf(bot.bot_id),animated?"tgs":"svg",DocumentObject.getSvgThumb(image.icon,Theme.key_windowBackgroundGray,1f),bot);
        }
        avatar.setSize(dp(28),dp(28));avatar.setRoundRadius(0);
        avatar.setColorFilter(new PorterDuffColorFilter(color(Theme.key_chat_attachIcon),PorterDuff.Mode.SRC_IN));setBotMargins(true);updateColors();
    }
    private void setBotMargins(boolean iconBot){
        ((LayoutParams)avatar.getLayoutParams()).topMargin=dp(iconBot?11:9);
        ((LayoutParams)label.getLayoutParams()).topMargin=dp(iconBot?62:60);requestLayout();
    }
    private int color(int key){return Theme.getColor(key,resources);}
    public void updateColors(){
        label.setTextColor(ColorUtils.blendARGB(color(Theme.key_dialogTextGray2),bot?botIcon?botText:color(Theme.key_dialogTextGray2):color(textKey),checked));
        if(originalIcon!=null){
            originalIcon.beginApplyLayerColors();int bg=color(backgroundKey),fg=color(Theme.key_chat_attachIcon);
            String[][] white={{"White_Photo.**","White_BackPhoto.**"},{"White_Play1.**","White_Play2.**"},{"White_List.**"},{"White_User1.**","White_User2.**"},{"White_Pin.**"},{"White_Column 1.**","White_Column 2.**","White_Column 3.**"}};
            String[][] colored={{"Color_Mount.**","Color_PhotoShadow.**"},{},{"Color_Corner.**"},{},{"Color_Oval.**"},{}};
            for(String layer:white[originalIndex])originalIcon.setLayerColor(layer,fg);
            for(String layer:colored[originalIndex])originalIcon.setLayerColor(layer,bg);
            originalIcon.commitApplyLayerColors();
        }
        invalidate();
    }
    @Override protected void dispatchDraw(Canvas canvas){
        if(!bot||botIcon){
            float scale=attachScale;float cx=getWidth()/2f,cy=dp(bot?34:34);float radius=dp(23)*scale;
            paint.setColor(bot?botBackground:color(backgroundKey));paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(3)*scale);
            paint.setAlpha(Math.round(255*checked));canvas.drawCircle(cx,cy,radius-paint.getStrokeWidth()/2,paint);
            paint.setAlpha(255);paint.setStyle(Paint.Style.FILL);canvas.drawCircle(cx,cy,radius-dp(5)*checked,paint);
        }
        super.dispatchDraw(canvas);
        if(premium||!TextUtils.isEmpty(counter)){
            float cx=getWidth()/2f+dp(16),cy=dp(16),r=dp(8);paint.setColor(color(error?Theme.key_fill_RedNormal:Theme.key_chats_unreadCounter));
            canvas.drawCircle(cx,cy,r,paint);badgePaint.setColor(color(Theme.key_chats_unreadCounterText));
            canvas.drawText(premium?"★":counter,cx,cy-(badgePaint.ascent()+badgePaint.descent())/2,badgePaint);
        }
    }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setText(label.getText());info.setSelected(selected);info.setEnabled(true);}
    @Override protected void onDetachedFromWindow(){if(animation!=null){animation.cancel();animation=null;}super.onDetachedFromWindow();}
}
