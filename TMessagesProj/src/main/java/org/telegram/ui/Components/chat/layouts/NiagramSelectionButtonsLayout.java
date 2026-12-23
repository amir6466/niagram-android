package org.telegram.ui.Components.chat.layouts;

import android.content.Context;
import android.graphics.PorterDuff;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

/** Original BGram icon actions, scoped to the native selected-message container. */
public final class NiagramSelectionButtonsLayout extends LinearLayout {
    private final Theme.ResourcesProvider resources;
    private final ImageView reply,forward,withoutName,repost,save;
    private final java.util.IdentityHashMap<ImageView,View> spaces=new java.util.IdentityHashMap<>();
    private boolean replyVisible=true,forwardVisible=true,forwardEnabled=true,repostEnabled=true;
    private float factor;
    private int leftAction=1;
    private boolean nativeReplyEnabled=true;
    public NiagramSelectionButtonsLayout(Context context,Theme.ResourcesProvider resources) {
        super(context);this.resources=resources;setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);
        reply=icon(R.drawable.input_reply,R.string.Reply);
        forward=icon(R.drawable.input_forward,R.string.Forward);
        withoutName=icon(R.drawable.msg_noqforward,R.string.BiftorSaveWithOutQuot);
        repost=icon(R.drawable.msg_editandrepost,R.string.BiftorProForward);
        save=icon(R.drawable.biftor_save_to_cloud_big,R.string.SaveToCloud);
        addView(new View(context),new LinearLayout.LayoutParams(0,LayoutParams.MATCH_PARENT,1f));
        updateColors();apply();
    }
    private ImageView icon(int resource,int description) {
        ImageView view=new ImageView(getContext());view.setImageResource(resource);view.setScaleType(ImageView.ScaleType.CENTER);
        view.setPadding(AndroidUtilities.dp(10),0,AndroidUtilities.dp(10),0);
        view.setContentDescription(LocaleController.getString(description));
        View space=new View(getContext());spaces.put(view,space);addView(space,new LinearLayout.LayoutParams(0,LayoutParams.MATCH_PARENT,1f));
        addView(view,new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.MATCH_PARENT));return view;
    }
    private void listen(ImageView button,View.OnClickListener listener){
        button.setOnClickListener(v->{if(factor>0f && getAlpha()>0f && getVisibility()==VISIBLE && button.getVisibility()==VISIBLE && button.isEnabled()&&(button!=reply||org.telegram.messenger.NiagramXfConfig.globalBool("Reply",true)))listener.onClick(v);});
    }
    public void setReplyButtonOnClickListener(View.OnClickListener listener){listen(reply,listener);}
    public void setReplyButtonOnLongClickListener(View.OnLongClickListener listener){if(listener==null){reply.setOnLongClickListener(null);return;}reply.setOnLongClickListener(v->factor>0f&&getAlpha()>0f&&getVisibility()==VISIBLE&&reply.getVisibility()==VISIBLE&&reply.isEnabled()&&org.telegram.messenger.NiagramXfConfig.globalBool("Reply",true)&&listener.onLongClick(v));}
    public int getLeftButtonAction(){return leftAction;}
    public void setLeftButtonAction(int action){action=org.telegram.messenger.NiagramXfBottomAction.valid(action);if(leftAction!=action){leftAction=action;reply.setImageResource(action==0?R.drawable.msg_noqforward:action==2?R.drawable.biftor_save_to_cloud_big:action==3?R.drawable.input_forward:R.drawable.input_reply);reply.setContentDescription(org.telegram.messenger.NiagramXfBottomAction.label("fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()),action));}apply();}
    public void setForwardButtonOnClickListener(View.OnClickListener listener){listen(forward,listener);}
    public void setWithoutNameOnClickListener(View.OnClickListener listener){listen(withoutName,listener);}
    public void setRepostOnClickListener(View.OnClickListener listener){listen(repost,listener);}
    public void setSaveOnClickListener(View.OnClickListener listener){listen(save,listener);}
    public View getForwardButton(){return forward;}
    public void showReplyButton(boolean show,boolean animated){replyVisible=show;apply();}
    public void showForwardButton(boolean show,boolean animated){forwardVisible=show;apply();}
    public void setReplyButtonEnabled(boolean enabled,boolean animated){nativeReplyEnabled=enabled;apply();}
    public void setForwardButtonEnabled(boolean enabled,boolean animated){forwardEnabled=enabled;apply();}
    public void setRepostEnabled(boolean enabled){repostEnabled=enabled;apply();}
    public void setTotalVisibilityFactor(float value){factor=Math.max(0,Math.min(1,value));apply();}
    public void refreshXfVisibility(){apply();}
    private void apply(){
        boolean showReply=leftAction==1?(replyVisible&&org.telegram.messenger.NiagramXfConfig.globalBool("Reply",true)):forwardVisible;
        boolean showing=factor>0f && getAlpha()>0f && (showReply||forwardVisible);setVisibility(showing?VISIBLE:GONE);setEnabled(showing);
        reply.setVisibility(showReply?VISIBLE:GONE);
        spaces.get(reply).setVisibility(showReply?VISIBLE:GONE);
        for(ImageView view:new ImageView[]{forward,withoutName,repost,save}){boolean duplicate=showReply&&(leftAction==0&&view==withoutName||leftAction==2&&view==save||leftAction==3&&view==forward);boolean show=forwardVisible&&!duplicate;view.setVisibility(show?VISIBLE:GONE);spaces.get(view).setVisibility(show?VISIBLE:GONE);}
        for(ImageView view:new ImageView[]{forward,withoutName,save}){view.setEnabled(forwardEnabled);view.setAlpha(factor*(forwardEnabled?1f:.5f));}
        repost.setEnabled(repostEnabled);repost.setAlpha(factor*(repostEnabled?1f:.5f));reply.setEnabled(leftAction==1?nativeReplyEnabled:forwardEnabled);reply.setAlpha(factor*(leftAction!=1&&!forwardEnabled?.5f:1f));
    }
    public void updateColors(){
        setBackgroundColor(Theme.getColor(Theme.key_actionBarActionModeDefault,resources));
        for(ImageView view:new ImageView[]{reply,forward,withoutName,repost,save}){
            view.setColorFilter(Theme.getColor(Theme.key_actionBarActionModeDefaultIcon,resources),PorterDuff.Mode.MULTIPLY);
            view.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_actionBarActionModeDefaultSelector,resources)));
        }
    }
}
