package org.telegram.ui.Components;

import android.content.*;
import android.graphics.PorterDuff;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import java.util.*;
import java.util.function.*;

/** Original BGram translation panel: G/Y, language pair, editable source and result bubbles. */
public final class NiagramTranslationDialog extends BottomSheet {
    private final int account,login;
    private final long uid;
    private final BooleanSupplier scope;
    private final Theme.ResourcesProvider theme;
    private final Consumer<String> onUse;
    private final BaseFragment host;
    private final boolean draftPreview;
    private final SharedPreferences prefs=NiagramConfig.global();
    private final String initial;
    private final CharSequence initialFormatted;
    private Consumer<CharSequence> formattedUse;
    public NiagramTranslationDialog useFormatted(Consumer<CharSequence> use){formattedUse=use;return this;}
    private final TextView fromButton,toButton,google,yandex;
    private final EditTextBoldCursor input;
    private final TextView output;
    private final TextView replaceButton;
    private NiagramTranslationClient request;
    private NiagramXfTranslator.Session xfRequest;
    private int xfProvider;
    private int xfForcedProvider=-1;
    /** Per-panel override; opening AI translation never rewrites the global translator. */
    public NiagramTranslationDialog forceProvider(int provider){cancelRequest();xfForcedProvider=NiagramXfTranslator.validProvider(provider);xfProvider=xfForcedProvider;updateLabels();return this;}
    private boolean xfArticle;
    private List<String> xfContext;
    private long xfDraftChat;
    public NiagramTranslationDialog draftForChat(long dialog){if(draftPreview&&dialog!=0&&!DialogObject.isEncryptedDialog(dialog)){xfDraftChat=dialog;String language=NiagramXfTranslator.preferences().getString("translateInputLang_"+dialog,null);if(language!=null)to=NiagramTranslationClient.language(language,false);if(isPersianLanguage(to))to="en";updateLabels();}return this;}
    public NiagramTranslationDialog translationContext(List<String> ordinaryContext) { xfContext=ordinaryContext==null?null:new ArrayList<>(ordinaryContext);return this; }
    public NiagramTranslationDialog article(String sourceLanguage,String targetLanguage) { xfArticle=true;if(NiagramXfTranslator.preferences().getBoolean("EnableSeparateArticleTranslator",false))xfProvider=NiagramXfTranslator.validProvider(NiagramXfTranslator.preferences().getInt("ArticleTranslationProvider",1));if(sourceLanguage!=null)from=NiagramTranslationClient.language(sourceLanguage,true);if(targetLanguage!=null)to=NiagramTranslationClient.language(targetLanguage,false);updateLabels();return this; }
    private AlertDialog options;
    private String from,to;
    private int provider;
    private volatile int epoch;
    private volatile boolean retired;
    private boolean ready;
    public NiagramTranslationDialog(Context context,int account,CharSequence text,BooleanSupplier scope,
            Consumer<String> onUse,BaseFragment host,Theme.ResourcesProvider theme) {
        this(context, account, text, scope, onUse, host, theme, false);
    }

    public NiagramTranslationDialog(Context context,int account,CharSequence text,BooleanSupplier scope,
            Consumer<String> onUse,BaseFragment host,Theme.ResourcesProvider theme,boolean draftPreview) {
        super(context,true,theme);this.account=NiagramAccounts.requireSlot(account);this.scope=scope;this.theme=theme;this.onUse=onUse;this.host=host;
        this.draftPreview = draftPreview;
        UserConfig user=UserConfig.getInstance(account);uid=user.getClientUserId();login=user.loginTime;
        initialFormatted=text==null?"":new SpannedString(text);initial=initialFormatted.toString();provider=prefs.getInt("BIFTOR_TRANSLATE_SOURCE",0)==1?1:0;
        from=draftPreview?"auto":NiagramTranslationClient.language(prefs.getString("BIFTOR_TRANSLATE_FROM","auto"),true);
        to=NiagramTranslationClient.language(prefs.getString("BIFTOR_TRANSLATE_TO","en"),false);
        xfProvider = NiagramXfTranslator.provider();
        String xfLanguageKey = draftPreview ? "TransInputToLang" : "TransToLang";
        if (NiagramXfTranslator.preferences().contains(xfLanguageKey)) {
            String selectedLanguage = NiagramXfTranslator.preferences().getString(xfLanguageKey, "");
            to = NiagramTranslationClient.language(selectedLanguage.isEmpty() ? LocaleController.getInstance().getCurrentLocale().getLanguage() : selectedLanguage, false);
        }
        if (draftPreview && isPersianLanguage(to)) {
            to = "en";
        }
        LinearLayout root=new LinearLayout(context);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(color(Theme.key_windowBackgroundGray));
        LinearLayout title=new LinearLayout(context);title.setGravity(Gravity.CENTER_VERTICAL);title.setBackgroundColor(color(Theme.key_actionBarDefault));
        TextView caption=button(LocaleController.getString(draftPreview ? R.string.niagram_draft_translation_preview : R.string.BiftorTranslate),true);title.addView(caption,new LinearLayout.LayoutParams(0,dp(50),1));
        yandex=button("Y",true);google=button("G",true);title.addView(yandex,new LinearLayout.LayoutParams(dp(44),dp(50)));title.addView(google,new LinearLayout.LayoutParams(dp(44),dp(50)));
        yandex.setOnClickListener(v->provider(1));google.setOnClickListener(v->provider(0));
        TextView providers = button("⋯", true); providers.setContentDescription(org.telegram.ui.NiagramTranslatorSettingsActivity.tr("سرویس ترجمه", "Translation provider"));
        title.addView(providers, new LinearLayout.LayoutParams(dp(44), dp(50))); providers.setOnClickListener(v -> chooseProvider());
        if (draftPreview) {
            google.setContentDescription(LocaleController.getString(R.string.BiftorTranslateSourceGoogle));
            yandex.setContentDescription(LocaleController.getString(R.string.BiftorTranslateSourceYandex));
        } else {
            addIcon(title,R.drawable.msg_settings,R.string.BiftorTranslateSettings,()->settings());
            addIcon(title,R.drawable.checkbig,R.string.Done,this::useOrDismiss);
        }
        root.addView(title,new LinearLayout.LayoutParams(-1,dp(50)));
        LinearLayout languages=new LinearLayout(context);languages.setBackgroundColor(color(Theme.key_actionBarDefault));
        toButton=button("",true);
        fromButton=draftPreview?null:button("",true);
        if (fromButton != null) {
            TextView swap=button("⇄",true);swap.setContentDescription(LocaleController.getString(R.string.niagram_translation_swap));
            languages.addView(fromButton,new LinearLayout.LayoutParams(0,dp(50),1));languages.addView(swap,new LinearLayout.LayoutParams(dp(48),dp(50)));
            fromButton.setOnClickListener(v->chooseLanguage(true));swap.setOnClickListener(v->{if(!owns()||from.equals("auto"))return;String value=from;from=to;to=value;saveLanguages();translate();});
        }
        languages.addView(toButton,new LinearLayout.LayoutParams(0,dp(50),1));root.addView(languages);
        toButton.setOnClickListener(v->chooseLanguage(false));
        if (draftPreview) {
            input = null;
        } else {
            input=new EditTextBoldCursor(context);input.setTextSize(18);input.setTextColor(color(Theme.key_chat_messageTextOut));input.setHintTextColor(color(Theme.key_windowBackgroundWhiteGrayText));
            input.setHint(LocaleController.getString(R.string.BiftorTranslateEnterText));input.setSingleLine(false);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            input.setBackground(null);input.setPadding(dp(10),dp(8),dp(10),dp(8));input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32768)});input.setText(initialFormatted);
            ScrollView inputScroll=new ScrollView(context);inputScroll.setFillViewport(true);inputScroll.setBackground(Theme.createRoundRectDrawable(dp(8),color(Theme.key_chat_outBubble)));inputScroll.addView(input);LinearLayout.LayoutParams pane=new LinearLayout.LayoutParams(-1,0,1);pane.setMargins(dp(4),dp(8),dp(4),dp(4));root.addView(inputScroll,pane);
        }
        output=new TextView(context);output.setTextSize(18);output.setTextColor(color(Theme.key_chat_messageTextIn));output.setPadding(dp(10),dp(8),dp(10),dp(8));
        if (!draftPreview) {
            output.setTextIsSelectable(true);
            output.setCustomSelectionActionModeCallback(new android.view.ActionMode.Callback(){public boolean onCreateActionMode(android.view.ActionMode m,android.view.Menu menu){return owns();}public boolean onPrepareActionMode(android.view.ActionMode m,android.view.Menu menu){if(!owns())m.finish();return owns();}public boolean onActionItemClicked(android.view.ActionMode m,android.view.MenuItem item){if(!owns()){m.finish();return true;}return false;}public void onDestroyActionMode(android.view.ActionMode m){}});
        }
        ScrollView outputScroll=new ScrollView(context);outputScroll.setFillViewport(true);outputScroll.setBackground(Theme.createRoundRectDrawable(dp(8),color(Theme.key_chat_inBubble)));outputScroll.addView(output);LinearLayout.LayoutParams resultPane=new LinearLayout.LayoutParams(-1,0,1);resultPane.setMargins(dp(4),dp(4),dp(4),dp(8));root.addView(outputScroll,resultPane);
        LinearLayout tools=new LinearLayout(context);tools.setGravity(Gravity.CENTER);tools.setBackgroundColor(color(Theme.key_actionBarDefault));
        if (draftPreview) {
            TextView cancel = button(LocaleController.getString(R.string.Cancel), true);
            cancel.setOnClickListener(v -> dismiss());
            tools.addView(cancel, new LinearLayout.LayoutParams(0, dp(50), 1));
            replaceButton = button(LocaleController.getString(R.string.niagram_draft_translation_replace), true);
            replaceButton.setOnClickListener(v -> useOrDismiss());
            tools.addView(replaceButton, new LinearLayout.LayoutParams(0, dp(50), 1));
            setReady(false);
        } else {
            replaceButton = null;
            TextView ai = button("AI", true); ai.setContentDescription(org.telegram.ui.NiagramTranslatorSettingsActivity.tr("گفتگو با هوش مصنوعی", "AI chat")); tools.addView(ai, new LinearLayout.LayoutParams(dp(44), dp(50)));
            ai.setOnClickListener(v -> { if (owns() && host != null) { String source = input.getText().toString(); dismiss(); org.telegram.ui.NiagramXfAiChatActivity fragment = new org.telegram.ui.NiagramXfAiChatActivity(source, this::identity, onUse); fragment.setCurrentAccount(account); host.presentFragment(fragment); } });
            addIcon(tools,R.drawable.chats_undo,R.string.Undo,()->{if(owns()){input.setText(initialFormatted);translate();}});
            addIcon(tools,R.drawable.msg_copy,R.string.Copy,()->{if(owns()&&ready)AndroidUtilities.addToClipboard(output.getText());});
            if(host!=null)addIcon(tools,R.drawable.msg_forward,R.string.Forward,()->{if(owns()&&ready){String answer=output.getText().toString();dismiss();host.showDialog(ShareAlert.forNiagramText(context,host,answer,this::identity,theme));}});
            TextView translate=button(LocaleController.getString(R.string.BiftorTranslate),true);tools.addView(translate,new LinearLayout.LayoutParams(0,dp(50),1));translate.setOnClickListener(v->translate());
            if(onUse!=null)addIcon(tools,R.drawable.ic_ab_reply,R.string.niagram_translation_use,this::applyFormattedUseAndDismiss);
        }
        root.addView(tools,new LinearLayout.LayoutParams(-1,dp(50)));
        setCustomView(root);root.setLayoutParams(new FrameLayout.LayoutParams(-1,Math.max(dp(340),Math.min(dp(620),(int)(AndroidUtilities.displaySize.y*.8f)))));
        updateLabels();
        if (input != null) {
            input.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int c){cancelRequest();lastTranslatedEntities=null;ready=false;}public void afterTextChanged(Editable e){}});
        }
    }
    private int dp(float v){return AndroidUtilities.dp(v);}private int color(int key){return Theme.getColor(key,theme);}
    private boolean accountIdentity(){UserConfig u=UserConfig.getInstance(account);return uid>0&&u.isClientActivated()&&u.getClientUserId()==uid&&u.loginTime==login&&UserConfig.selectedAccount==account&&!NiagramConfig.accountOff(account)&&!SharedConfig.appLocked;}
    private boolean identity(){return accountIdentity()&&scope.getAsBoolean();}
    private boolean owns(){return !retired&&identity();}
    private TextView button(String label,boolean bar){TextView v=new TextView(getContext());v.setText(label);v.setTextSize(16);v.setGravity(Gravity.CENTER);v.setPadding(dp(8),0,dp(8),0);v.setTextColor(color(bar?Theme.key_actionBarDefaultIcon:Theme.key_windowBackgroundWhiteBlackText));v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);v.setBackground(Theme.createSelectorDrawable(color(bar?Theme.key_actionBarDefaultSelector:Theme.key_listSelector)));return v;}
    private void addIcon(LinearLayout row,int icon,int description,Runnable click){ImageView view=new ImageView(getContext());view.setImageResource(icon);view.setScaleType(ImageView.ScaleType.CENTER);view.setColorFilter(color(Theme.key_actionBarDefaultIcon),PorterDuff.Mode.SRC_IN);view.setContentDescription(LocaleController.getString(description));view.setBackground(Theme.createSelectorDrawable(color(Theme.key_actionBarDefaultSelector)));row.addView(view,new LinearLayout.LayoutParams(dp(44),dp(50)));view.setOnClickListener(v->{if(owns())click.run();else dismiss();});}
    private static boolean isPersianLanguage(String code) {
        return code != null && (code.equalsIgnoreCase("fa") || code.toLowerCase(Locale.ROOT).startsWith("fa-"));
    }
    private void updateLabels(){
        if (fromButton != null) {
            fromButton.setText(from.equals("auto")?LocaleController.getString(R.string.niagram_translation_auto):TranslateAlert2.languageName(from));
        }
        String targetName = TranslateAlert2.languageName(to);
        if (draftPreview) {
            if (TextUtils.isEmpty(targetName)) {
                targetName = to;
            }
            toButton.setText(targetName + " ▾");
            toButton.setContentDescription(LocaleController.getString(R.string.niagram_translation_to) + " " + targetName);
        } else {
            toButton.setText(targetName);
        }
        google.setAlpha(xfProvider==1?1:.4f);yandex.setAlpha(xfProvider==3?1:.4f);
    }
    private void saveLanguages(){
        if(!owns())return;
        SharedPreferences.Editor editor = prefs.edit();
        if(draftPreview&&xfDraftChat!=0)NiagramXfTranslator.preferences().edit().putString("translateInputLang_"+xfDraftChat,to).apply();else editor.putString("BIFTOR_TRANSLATE_TO", to);
        if (!draftPreview) {
            editor.putString("BIFTOR_TRANSLATE_FROM", from);
        }
        editor.apply();
        updateLabels();
    }
    private void provider(int choice){if(!owns())return;xfForcedProvider=-1;provider=choice;xfProvider=choice==1?3:1;if(xfArticle&&NiagramXfTranslator.preferences().getBoolean("EnableSeparateArticleTranslator",false))NiagramXfTranslator.preferences().edit().putInt("ArticleTranslationProvider",xfProvider).apply();else{prefs.edit().putInt("BIFTOR_TRANSLATE_SOURCE",choice).apply();if(NiagramXfTranslator.preferences().contains("translationProvider"))NiagramXfTranslator.setProvider(xfProvider);}updateLabels();translate();}
    private void chooseProvider(){if(!owns())return;CharSequence[] names=new CharSequence[NiagramXfTranslator.PROVIDER_NAMES.length+1];System.arraycopy(NiagramXfTranslator.PROVIDER_NAMES,0,names,0,NiagramXfTranslator.PROVIDER_NAMES.length);names[names.length-1]=org.telegram.ui.NiagramTranslatorSettingsActivity.tr("تنظیمات مترجم", "Translator settings");options=new AlertDialog.Builder(getContext(),theme).setTitle(org.telegram.ui.NiagramTranslatorSettingsActivity.tr("سرویس ترجمه", "Translation provider")).setItems(names,(d,index)->{if(!owns())return;if(index==names.length-1){if(host!=null){dismiss();org.telegram.ui.NiagramTranslatorSettingsActivity fragment=new org.telegram.ui.NiagramTranslatorSettingsActivity();fragment.setCurrentAccount(account);host.presentFragment(fragment);}return;}xfForcedProvider=-1;xfProvider=NiagramXfTranslator.PROVIDERS[index];if(xfArticle&&NiagramXfTranslator.preferences().getBoolean("EnableSeparateArticleTranslator",false))NiagramXfTranslator.preferences().edit().putInt("ArticleTranslationProvider",xfProvider).apply();else NiagramXfTranslator.setProvider(xfProvider);provider=xfProvider==3?1:0;updateLabels();translate();}).create();options.show();}
    private void chooseLanguage(boolean source){if(!owns()||draftPreview&&source)return;ArrayList<TranslateController.Language> languages=TranslateController.getLanguages();ArrayList<String> codes=new ArrayList<>();ArrayList<CharSequence> labels=new ArrayList<>();if(source){codes.add("auto");labels.add(LocaleController.getString(R.string.niagram_translation_auto));}for(TranslateController.Language language:languages){if(draftPreview&&isPersianLanguage(language.code))continue;codes.add(language.code);labels.add(language.displayName);}options=new AlertDialog.Builder(getContext(),theme).setTitle(LocaleController.getString(source?R.string.niagram_translation_from:R.string.niagram_translation_to)).setItems(labels.toArray(new CharSequence[0]),(d,index)->{if(!owns())return;if(source)from=codes.get(index);else to=codes.get(index);saveLanguages();translate();}).create();options.show();}
    private void settings(){if(!owns())return;EditTextBoldCursor key=new EditTextBoldCursor(getContext());key.setTextSize(16);key.setSingleLine(true);key.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);key.setText(prefs.getString("BIFTOR_YANDEX_API_KEY",""));key.setHint(LocaleController.getString(R.string.BiftorTranslateYandexKey));key.setTextColor(color(Theme.key_dialogTextBlack));FrameLayout panel=new FrameLayout(getContext());panel.addView(key,LayoutHelper.createFrame(-1,64,Gravity.CENTER,20,0,20,0));options=new AlertDialog.Builder(getContext(),theme).setTitle(LocaleController.getString(R.string.BiftorTranslateSettings)).setView(panel).setPositiveButton(LocaleController.getString(R.string.Save),(d,w)->{if(owns())prefs.edit().putString("BIFTOR_YANDEX_API_KEY",key.getText().toString().trim()).apply();}).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create();options.show();}
    private org.telegram.tgnet.TLRPC.TL_textWithEntities lastTranslatedEntities;
    private CharSequence buildEditableFormattedResult(){
        if(lastTranslatedEntities!=null&&lastTranslatedEntities.text!=null){
            if(lastTranslatedEntities.entities!=null&&!lastTranslatedEntities.entities.isEmpty()){
                CharSequence applied=ChatActivityEnterView.applyMessageEntities(new ArrayList<>(lastTranslatedEntities.entities),lastTranslatedEntities.text,output.getPaint().getFontMetricsInt());
                if(applied!=null)return new SpannedString(applied);
            }
            return new SpannedString(lastTranslatedEntities.text);
        }
        return new SpannedString(output.getText());
    }
    private void applyFormattedUseAndDismiss(){if(owns()&&ready&&onUse!=null){CharSequence formatted=buildEditableFormattedResult();String value=formatted.toString();dismiss();if(formattedUse!=null)formattedUse.accept(formatted);else onUse.accept(value);}}
    private void useOrDismiss(){if(owns()&&ready&&onUse!=null)applyFormattedUseAndDismiss();else dismiss();}
    private void cancelRequest(){++epoch;if(request!=null){request.close();request=null;}if(xfRequest!=null){xfRequest.close();xfRequest=null;}}
    private void setReady(boolean value) {
        ready = value;
        if (replaceButton != null) {
            boolean enabled = value && onUse != null;
            replaceButton.setEnabled(enabled);
            replaceButton.setAlpha(enabled ? 1f : .4f);
        }
    }
    private void translatedAnswer(org.telegram.tgnet.TLRPC.TL_textWithEntities answer){lastTranslatedEntities=answer;output.setText(answer==null?LocaleController.getString(R.string.TranslationFailedAlert2):MessageObject.formatTextWithEntities(answer));setReady(answer!=null);}
    private void translate(){
        if(!owns())return;cancelRequest();lastTranslatedEntities=null;setReady(false);
        CharSequence source=draftPreview?initialFormatted:new SpannedString(input.getText());
        if(source.length()==0){output.setText("");return;}
        if(source.length()>32768){output.setText(LocaleController.getString(R.string.TranslationFailedAlert2));return;}
        boolean explicit=xfForcedProvider>=0||NiagramXfTranslator.preferences().contains("translationProvider")||xfArticle&&NiagramXfTranslator.preferences().getBoolean("EnableSeparateArticleTranslator",false);
        if(!explicit&&provider==1&&TextUtils.isEmpty(prefs.getString("BIFTOR_YANDEX_API_KEY",""))){output.setText(LocaleController.getString(R.string.BiftorTranslateYouNeedYandexAPIKey));return;}
        final org.telegram.tgnet.TLRPC.TL_textWithEntities value=NiagramXfChatText.source(account,source,NiagramXfTranslator.preferences().getBoolean("TranslatorKeepMarkdown",true));
        output.setText(LocaleController.getString(R.string.Loading));final int generation=epoch;
        final int selectedProvider=xfForcedProvider>=0?xfForcedProvider:explicit?xfProvider:provider==1?3:1;
        NiagramXfTranslator.EntityResult result=(answer,error)->{if(!owns()||generation!=epoch)return;if(answer!=null)translatedAnswer(answer);else{lastTranslatedEntities=null;output.setText(error!=null?error:LocaleController.getString(R.string.TranslationFailedAlert2));setReady(false);}};
        if(draftPreview&&selectedProvider!=8){boolean keep=NiagramXfTranslator.preferences().getBoolean("TranslatorKeepMarkdown",true)&&!value.entities.isEmpty();String encoded=keep?NiagramXfEntities.encode(value):value.text;
            xfRequest=NiagramXfTranslator.translate(account,selectedProvider,from,to,encoded,xfContext,false,()->owns()&&generation==epoch,(answer,error)->{if(answer==null){result.complete(null,error);return;}org.telegram.tgnet.TLRPC.TL_textWithEntities translated;if(keep)translated=NiagramXfEntities.decode(answer,value);else{translated=new org.telegram.tgnet.TLRPC.TL_textWithEntities();translated.text=answer;}result.complete(translated,null);});
        }else xfRequest=NiagramXfTranslator.translateEntities(account,selectedProvider,from,to,value,xfContext,draftPreview,()->owns()&&generation==epoch,result);
    }
    @Override public void show(){if(!owns())return;super.show();translate();}
    @Override public boolean dispatchTouchEvent(MotionEvent event){if(!owns()){dismiss();return true;}return super.dispatchTouchEvent(event);}
    @Override public void dismiss(){cancelRequest();retired=true;if(options!=null){options.dismiss();options=null;}super.dismiss();}
}
