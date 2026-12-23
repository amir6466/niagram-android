package org.telegram.ui;

import android.content.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.*;
import org.telegram.ui.Components.EditTextBoldCursor;
import java.util.*;

/** XF Translator page, using native settings cells and explicit provider configuration. */
public final class NiagramTranslatorSettingsActivity extends BaseFragment {
    private final boolean chatOnly;
    public NiagramTranslatorSettingsActivity() { this(false); }
    public NiagramTranslatorSettingsActivity(boolean chatOnly) { this.chatOnly = chatOnly; }
    private long uid; private int login; private LinearLayout list; private NiagramXfApi.Job request;
    private NiagramRestrictedAccess.Token token;
    private final SharedPreferences prefs = NiagramXfTranslator.preferences();
    @Override public boolean onFragmentCreate() { uid = getUserConfig().getClientUserId(); login = getUserConfig().loginTime;token=NiagramRestrictedAccess.capture(currentAccount);return uid > 0 && NiagramRestrictedAccess.current(token) && super.onFragmentCreate(); }
    private boolean live() { return !isFinished && !isPaused() && getParentActivity() != null && uid == getUserConfig().getClientUserId() && login == getUserConfig().loginTime && currentAccount == UserConfig.selectedAccount && getUserConfig().isClientActivated() && NiagramRestrictedAccess.current(token) && NiagramRestrictedAccess.fullUi() && !NiagramConfig.accountOff(currentAccount) && !SharedConfig.appLocked; }
    public static String tr(String fa, String en) { String language = LocaleController.getInstance().getCurrentLocale().getLanguage(); return "fa".equals(language) ? fa : en; }
    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back); actionBar.setTitle(chatOnly ? tr("استیکر، هوش مصنوعی و گفتار", "Stickers, AI and speech") : tr("مترجم", "Translator"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() { public void onItemClick(int id) { if (id == -1) finishFragment(); } });
        ScrollView scroll = new ScrollView(context); list = new LinearLayout(context); list.setOrientation(LinearLayout.VERTICAL); list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite)); scroll.addView(list); fragmentView = scroll; refresh(); return scroll;
    }
    @Override public void onResume() { super.onResume(); if (list != null) refresh(); }
    @Override public void onPause() { cancel(); super.onPause(); }
    @Override public void onFragmentDestroy() { cancel(); super.onFragmentDestroy(); }
    private void cancel() { if (request != null) request.close(); request = null; }
    private void run(Runnable task) { if (live()) { cancel(); getMessagesController().getTranslateController().cancelAllTranslations(); task.run(); if(!chatOnly&&!prefs.contains("translationProvider"))NiagramXfTranslator.setProvider(NiagramXfTranslator.provider());TranslateController.invalidateSuggestedLanguageCodes();refresh(); } }
    private void section(String text) { HeaderCell cell = new HeaderCell(list.getContext()); cell.setText(text); list.addView(cell); }
    private void row(String label, String value, Runnable click) { TextSettingsCell cell = new TextSettingsCell(list.getContext()); cell.setTextAndValue(label, value, true); list.addView(cell); cell.setOnClickListener(v -> { if (live()) click.run(); }); }
    private void bool(String key, String label, boolean fallback) { TextCheckCell cell = new TextCheckCell(list.getContext()); cell.setTextAndCheck(label, prefs.getBoolean(key, fallback), true); list.addView(cell); cell.setOnClickListener(v -> run(() -> prefs.edit().putBoolean(key, !prefs.getBoolean(key, fallback)).apply())); }
    private void edit(String key, String label, String fallback, boolean secret) {
        String value = prefs.getString(key, fallback); row(label, secret ? value.isEmpty() ? tr("تنظیم نشده", "Not configured") : "••••••" : value, () -> {
            EditTextBoldCursor input = new EditTextBoldCursor(getParentActivity()); input.setTextSize(16); input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack)); input.setInputType(InputType.TYPE_CLASS_TEXT | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_FLAG_MULTI_LINE)); input.setText(prefs.getString(key, fallback)); input.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(12), AndroidUtilities.dp(20), AndroidUtilities.dp(12));
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(label).setView(input).setPositiveButton(LocaleController.getString(R.string.Save), (d,w) -> run(() -> { String text = input.getText().toString(); if (text.length() <= 32768) prefs.edit().putString(key, text.trim()).apply(); })).setNegativeButton(LocaleController.getString(R.string.Cancel), null).create());
        });
    }
    private void choice(String key, String label, int fallback, String[] labels, int[] values) {
        int current = prefs.getInt(key, fallback), selected = 0; for (int i = 0; i < values.length; i++) if (values[i] == current) selected = i;
        row(label, labels[selected], () -> showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(label).setItems(labels, (d,index) -> run(() -> { if (key.equals("translationProvider")) NiagramXfTranslator.setProvider(values[index]); else prefs.edit().putInt(key, values[index]).apply(); })).create()));
    }
    private void language(String key, String label, String fallback) {
        String value = prefs.getString(key, fallback); row(label, value.isEmpty() ? tr("زبان برنامه", "App language") : value, () -> {
            ArrayList<TranslateController.Language> languages = TranslateController.getLanguages(); CharSequence[] labels = new CharSequence[languages.size() + 1]; labels[0] = tr("زبان برنامه", "App language"); for (int i = 0; i < languages.size(); i++) labels[i + 1] = languages.get(i).displayName;
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(label).setItems(labels, (d,index) -> run(() -> prefs.edit().putString(key, index == 0 ? "" : languages.get(index - 1).code).apply())).create());
        });
    }
    private void refresh() {
        list.removeAllViews();
        if (chatOnly) {
            section(tr("استیکرها", "Stickers"));
            row(tr("اندازهٔ استیکر", "Sticker size"), Float.toString(prefs.getFloat("stickerSize",14f)), () -> { CharSequence[] labels=new CharSequence[19];for(int i=0;i<labels.length;i++)labels[i]=Integer.toString(i+2);showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("اندازهٔ استیکر", "Sticker size")).setItems(labels,(d,i)->run(()->prefs.edit().putFloat("stickerSize",i+2f).apply())).create()); });
            bool("HideTimeForSticker",tr("پنهان‌کردن زمان استیکر", "Hide sticker time"),false);
            bool("DontSendGreetingSticker",tr("پنهان‌کردن استیکر خوشامدگویی", "Hide greeting sticker"),false);
            bool("hideGroupSticker",tr("پنهان‌کردن بستهٔ استیکر گروه", "Hide group sticker pack"),false);
            row(tr("تعداد استیکرهای اخیر", "Recent sticker count"), prefs.contains("maxRecentStickerCount")?Integer.toString(prefs.getInt("maxRecentStickerCount",20)):tr("پیش‌فرض بومی", "Native default"), () -> {
                int[] all={20,30,40,50,80,100,120,150,180,200};ArrayList<Integer> values=new ArrayList<>();ArrayList<CharSequence> labels=new ArrayList<>();labels.add(tr("پیش‌فرض بومی", "Native default"));for(int v:all)if(v<=getMessagesController().maxRecentStickersCount){values.add(v);labels.add(Integer.toString(v));}showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("استیکرهای اخیر", "Recent stickers")).setItems(labels.toArray(new CharSequence[0]),(d,i)->run(()->{if(i==0)prefs.edit().remove("maxRecentStickerCount").apply();else prefs.edit().putInt("maxRecentStickerCount",values.get(i-1)).apply();})).create());
            });
            choice("StickerShape",tr("شکل استیکر", "Sticker shape"),0,new String[]{tr("بومی", "Native"),tr("گوشهٔ گرد", "Rounded"),tr("شکل پیام", "Message shape")},new int[]{0,1,2});
        } else {
        section(tr("ترجمه", "Translation"));
        bool("showTranslate",tr("نمایش دکمهٔ ترجمه", "Show translation button"),true);
        bool("TelegramUIAutoTranslate",tr("ترجمهٔ کل گفتگو با سرویس انتخابی", "Translate entire chat with selected provider"),false);
        bool("TranslatorKeepMarkdown",tr("حفظ قالب متن در ترجمه", "Preserve text formatting"),true);
        choice("TranslatorMode",tr("نمایش متن اصلی", "Show original text"),0,new String[]{tr("خاموش", "Off"),tr("فقط ترجمهٔ دستی", "Manual only"),tr("همیشه", "Always")},new int[]{0,1,2});
        choice("translationProvider", tr("سرویس ترجمه", "Translation provider"), NiagramXfTranslator.provider(), NiagramXfTranslator.PROVIDER_NAMES, NiagramXfTranslator.PROVIDERS);
        language("TransToLang", tr("زبان ترجمه", "Translation language"), ""); language("TransInputToLang", tr("زبان ترجمهٔ پیش‌نویس", "Draft translation language"), "en");
        row(tr("ترجمه نشود", "Do not translate"),"",()->presentFragment(new RestrictedLanguagesSelectActivity()));
        edit("PreferredTranslateTargetLang",tr("زبان‌های دلخواه؛ کدها با ویرگول", "Preferred languages; comma-separated codes"),"",false);
        bool("KeepTranslatorPreferences",tr("حفظ ترجیحات مترجم با تغییر زبان برنامه", "Keep translator preferences when app language changes"),false);
        bool("EnableSeparateArticleTranslator",tr("سرویس جداگانه برای مقاله", "Separate article provider"),false);
        if(prefs.getBoolean("EnableSeparateArticleTranslator",false))choice("ArticleTranslationProvider",tr("سرویس ترجمهٔ مقاله", "Article provider"),1,NiagramXfTranslator.PROVIDER_NAMES,NiagramXfTranslator.PROVIDERS);
        edit("DeepLTranslateKey", "DeepL API key", "", true); edit("LingoTranslateKey", "LingoCloud API key", "", true);
        bool("GoogleTranslateExp",tr("استفاده از رابط جدید Google با کلید شما", "Use new Google endpoint with your key"),false);
        edit("GoogleTranslateNewKey",tr("کلید رابط جدید Google", "New Google endpoint API key"),"",true);edit("GoogleCloudTransKey","Google Cloud Translation API key","",true);
        section(tr("مترجم هوش مصنوعی", "AI translator"));
        choice("LlmProviderPreset", tr("سرویس", "Service"), 0, NiagramXfTranslator.PRESET_NAMES, new int[]{0,1,2,3,4,5,6,7,8,9});
        if (NiagramXfTranslator.preset() == 0) edit("LlmApiUrl", "API URL", "", false);
        edit(NiagramXfTranslator.modelKey(), tr("مدل", "Model"), "", false); edit(NiagramXfTranslator.apiKeyKey(), tr("کلید API؛ چند کلید با ویرگول", "API key; comma-separated keys"), "", true);
        row(tr("دریافت فهرست مدل‌ها", "Fetch models"), "", this::models);
        row(tr("آزمون اتصال؛ ارسال پیام آزمایشی به سرویس", "Test connection; sends a test prompt to service"),"",this::testConnection);
        edit("LlmSystemPrompt", tr("دستور سیستم", "System prompt"), "", false); edit("LlmUserPrompt", tr("دستور کاربر؛ ‎@text و ‎@toLang", "User prompt; @text and @toLang"), "", false);
        row(tr("دما", "Temperature"), Float.toString(prefs.getFloat("LlmTemperature", .7f)), () -> showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("دما", "Temperature")).setItems(new CharSequence[]{"0", "0.3", "0.7", "1", "1.5", "2"}, (d,i) -> run(() -> prefs.edit().putFloat("LlmTemperature", new float[]{0,.3f,.7f,1,1.5f,2}[i]).apply())).create()));
        bool("LlmUseContext", tr("استفاده از متن گفتگو برای ترجمه", "Use conversation context"), false);
        choice("LlmContextSize", tr("تعداد پیام‌های زمینه", "Context messages"), 2, new String[]{"1","3","5","7","10"}, new int[]{0,1,2,3,4});
        bool("LlmUseContextInAutoTranslate", tr("زمینه در ترجمهٔ خودکار", "Context in automatic translation"), false);
        }
        section(tr("گفتگو با هوش مصنوعی", "AI chat"));
        row(tr("باز کردن گفتگو و مدیریت سرویس‌ها و نقش‌ها", "Open chat, services and roles"), "", () -> presentFragment(new NiagramXfAiChatActivity()));
        bool("aiChat_useLlmProvider", tr("استفاده از تنظیمات مترجم هوش مصنوعی", "Use AI translator service"), false);
        bool("aiChat_saveHistory", tr("ذخیرهٔ سابقهٔ گفتگو روی دستگاه", "Save conversation on this device"), true);
        bool("aiChat_responseStreaming", tr("نمایش تدریجی پاسخ", "Stream response"), true);
        bool("aiChat_showResponseOnly", tr("نمایش تنها پاسخ", "Show response only"), false);
        bool("aiChat_insertAsQuote", tr("درج پاسخ به شکل نقل‌قول", "Insert response as quote"), true);
        choice("aiChat_temperature", tr("دمای گفتگو", "Chat temperature"), 10, new String[]{"0","0.3","0.7","1","1.5","2"}, new int[]{0,3,7,10,15,20});
        section(tr("تبدیل گفتار به متن", "Speech to text"));
        row(tr("مدل‌ها و تنظیمات زیرنویس آفلاین", "Offline speech models & settings"), NiagramRustBridge.engineTagOrFallback(), () -> presentFragment(new org.telegram.ui.Dictation.SpeechSettingsActivity()));
        choice("TranscribeProvider", tr("سرویس", "Provider"), 0, new String[]{tr("خودکار بومی", "Native automatic"), "Telegram Premium", "Cloudflare Workers", "Gemini", "OpenAI compatible"}, new int[]{0,1,2,3,4});
        bool("TranscribeExternalAuto", tr("انتخاب خودکار سرویس خارجی برای حساب غیرپریمیوم", "Auto-select external service for non-Premium"), false);
        edit("TranscribeProviderCfAccountID", "Cloudflare account ID", "", false); edit("TranscribeProviderCfApiToken", "Cloudflare API token", "", true);
        edit("TranscribeProviderGeminiApiKey", "Gemini API key", "", true); edit("TranscribeProviderGeminiModel", "Gemini model", NiagramXfTranscribe.DEFAULT_GEMINI_MODEL, false); edit("TranscribeProviderGeminiPrompt", tr("دستور تبدیل گفتار Gemini", "Gemini transcription prompt"), "", false);
        edit("TranscribeProviderOpenAiApiBase", "OpenAI-compatible API URL", "", false); edit("TranscribeProviderOpenAiModel", tr("مدل گفتار", "Audio model"), "", false); edit("TranscribeProviderOpenAiApiKey", "STT API key", "", true); edit("TranscribeProviderOpenAiPrompt", tr("دستور تبدیل گفتار", "Transcription prompt"), "", false);
        choice("TranscribeProviderOpenAiProtocol", tr("پروتکل فایل صوتی", "Audio protocol"), 0, new String[]{"Chat input_audio (PCM WAV)", "Audio transcriptions (multipart WAV)"}, new int[]{0,1});
        row(tr("محدودیت ارسال صوت", "Audio upload limit"), tr("فقط صوت معمولیِ دریافت‌شده؛ حداکثر ۱۶ مگابایت و ۱۲۰ ثانیه", "Downloaded ordinary audio; max 16 MiB and 120 seconds"), () -> {});
    }
    private void models() {
        try {
            final NiagramXfApi.Profile profile = NiagramXfTranslator.profile(); final int fingerprint = prefs.getAll().hashCode();
            cancel(); request = NiagramXfApi.execute(NiagramXfApi.models(profile), () -> live() && fingerprint == prefs.getAll().hashCode(), new NiagramXfApi.Callback() { public void complete(String raw, String error) {
                AndroidUtilities.runOnUIThread(() -> { if (!live() || fingerprint != prefs.getAll().hashCode()) return;
                    if (error != null) { message(error); return; }
                    try { List<String> models = NiagramXfApi.parseModels(raw, profile.protocol); if (models.isEmpty()) { message(tr("مدلی برنگشت", "No models returned")); return; } showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("مدل", "Model")).setItems(models.toArray(new CharSequence[0]), (d,i) -> run(() -> prefs.edit().putString(NiagramXfTranslator.modelKey(), models.get(i)).apply())).create()); } catch (RuntimeException e) { message(tr("پاسخ سرویس معتبر نیست", "Invalid service response")); }
                });
            }});
        } catch (IllegalArgumentException e) { message(e.getMessage()); }
    }
    private void message(String text) { if (live()) showDialog(new AlertDialog.Builder(getParentActivity()).setMessage(text).setPositiveButton(LocaleController.getString(R.string.OK), null).create()); }
    private void testConnection(){
        try{final NiagramXfApi.Profile profile=NiagramXfTranslator.profile();final int fingerprint=prefs.getAll().hashCode();final long started=System.nanoTime();cancel();request=NiagramXfApi.execute(NiagramXfApi.chat(profile,Collections.singletonList(new NiagramXfApi.Message("user","Reply with OK.")),false),()->live()&&fingerprint==prefs.getAll().hashCode(),new NiagramXfApi.Callback(){public void complete(String raw,String error){AndroidUtilities.runOnUIThread(()->{if(!live()||fingerprint!=prefs.getAll().hashCode())return;if(error!=null){message(error);return;}try{String text=NiagramXfApi.parseText(raw,profile.protocol,false);message(text.isEmpty()?tr("پاسخ خالی بود","Empty response"):tr("اتصال برقرار شد؛ ","Connected; ")+(System.nanoTime()-started)/1000000+" ms");}catch(RuntimeException invalid){message(tr("پاسخ سرویس معتبر نیست","Invalid service response"));}});}});}catch(IllegalArgumentException e){message(e.getMessage());}
    }
}
