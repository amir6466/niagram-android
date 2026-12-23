package org.telegram.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.Editable;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NiagramRestrictedAccess;
import org.telegram.messenger.NiagramXfAi;
import org.telegram.messenger.NiagramXfApi;
import org.telegram.messenger.NiagramXfTranslator;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Explicit AI chat, service/role editor and local history controls. Never sends a Telegram message. */
public final class NiagramXfAiChatActivity extends BaseFragment {
    private static final int IMAGE_REQUEST = 18707;
    private static final int IMAGE_LIMIT = 4 * 1024 * 1024;
    private final String initial;
    private final BooleanSupplier scene;
    private final Consumer<String> onUse;
    private NiagramRestrictedAccess.Token token;
    private long uid;
    private int login, generation, imageGeneration;
    private boolean resumed, destroyed, rendering;
    private NiagramXfAi.Turn turn;
    private NiagramXfApi.Job modelJob;
    private TextView output, status, serviceLabel, imageLabel;
    private EditText input;
    private Button sendButton, cancelButton, retryButton, useButton, copyButton, undoButton;
    private ScrollView outputScroll;
    private String answer = "", lastPrompt = "", lastAnswer = "", ownedHistoryContext = "";
    private byte[] image;
    private String imageMime;
    private byte[] lastImage;
    private String lastImageMime;
    private boolean lastSucceeded;
    private boolean lastSaved;
    private CheckBox useHistory;
    private final ArrayList<String[]> turns = new ArrayList<>();

    public NiagramXfAiChatActivity() { this("", () -> true, null); }
    public NiagramXfAiChatActivity(String initial, BooleanSupplier scene, Consumer<String> onUse) {
        this.initial = initial == null ? "" : initial;
        this.scene = scene == null ? () -> true : scene;
        this.onUse = onUse;
    }
    private static String tr(String fa, String en) { return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()) ? fa : en; }

    @Override public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) return false;
        uid = getUserConfig().getClientUserId(); login = getUserConfig().loginTime;
        token = NiagramRestrictedAccess.capture(currentAccount);
        return uid > 0 && NiagramRestrictedAccess.current(token) && NiagramRestrictedAccess.fullUi();
    }
    private boolean owned(boolean requireResume) {
        try {
            return !destroyed && !isFinished && (!requireResume || resumed) && getParentActivity() != null
                    && currentAccount == UserConfig.selectedAccount && getUserConfig().isClientActivated()
                    && getUserConfig().getClientUserId() == uid && getUserConfig().loginTime == login
                    && NiagramRestrictedAccess.current(token) && NiagramRestrictedAccess.fullUi()
                    && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                    && !NiagramConfig.accountOff(currentAccount) && scene.getAsBoolean();
        } catch (RuntimeException stale) { return false; }
    }

    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(tr("گفتگوی هوش مصنوعی", "AI chat"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() { @Override public void onItemClick(int id) { if (id == -1) finishFragment(); } });
        LinearLayout root = column(context); root.setPadding(dp(12), dp(8), dp(12), dp(8));
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite)); fragmentView = root;
        serviceLabel = label(context, 14); root.addView(serviceLabel);
        LinearLayout configure = row(context); root.addView(configure);
        button(configure, tr("سرویس‌ها", "Services"), () -> manage(false));
        button(configure, tr("نقش‌ها", "Roles"), () -> manage(true));
        undoButton = button(configure, tr("برگشت سابقه", "Undo turn"), this::undo);
        button(configure, tr("پاک‌کردن سابقه", "Clear history"), this::clear);
        outputScroll = new ScrollView(context); output = label(context, 16); output.setTextIsSelectable(true); output.setPadding(dp(4), dp(8), dp(4), dp(8));
        outputScroll.addView(output); root.addView(outputScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        status = label(context, 13); root.addView(status);
        useHistory=new CheckBox(context);useHistory.setText(tr("استفاده از سابقه برای این درخواست", "Use history for this request"));useHistory.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));useHistory.setChecked(true);root.addView(useHistory);
        imageLabel = label(context, 13); root.addView(imageLabel);
        input = field(context, tr("پیام؛ متن و تصویر به سرویس انتخابی ارسال می‌شوند", "Message; text and image go to the selected service"), initial, false, true, NiagramXfApi.MAX_TEXT);
        input.setMinLines(2); input.setMaxLines(6); root.addView(input, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout actions = row(context); root.addView(actions);
        sendButton = button(actions, tr("ارسال", "Send"), () -> send(false));
        cancelButton = button(actions, tr("لغو", "Cancel"), () -> { cancelTurn(); setStatus(tr("لغو شد", "Cancelled")); });
        retryButton = button(actions, tr("دوباره", "Retry"), () -> send(true));
        button(actions, tr("تصویر", "Image"), this::chooseImage);
        button(actions, tr("حذف تصویر", "Remove image"), () -> { imageGeneration++; image = null; imageMime = null; refreshImage(); });
        LinearLayout resultActions = row(context); root.addView(resultActions);
        copyButton = button(resultActions, tr("کپی پاسخ", "Copy answer"), () -> {
            if (!answer.isEmpty()) ((ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("AI response", answer));
        });
        useButton = button(resultActions, tr("درج پاسخ", "Use answer"), () -> {
            if (onUse != null && !answer.isEmpty()) {
                String value = Content.use(answer, NiagramXfTranslator.preferences().getBoolean("aiChat_insertAsQuote", true));
                onUse.accept(value); finishFragment();
            }
        });
        useButton.setVisibility(onUse == null ? View.GONE : View.VISIBLE);
        setStatus(tr("برای شروع، سرویس خود را تنظیم کنید. ارسال فقط با دکمهٔ ارسال انجام می‌شود.", "Configure your service. Requests run only when you press Send."));
        refreshService(); refreshImage(); render(); controls(); return root;
    }

    @Override public void onResume() { super.onResume(); resumed = true; if (serviceLabel != null) { restoreHistory(); refreshService(); controls(); render(); } }
    @Override public void onPause() {
        resumed = false; cancelTurn(); cancelModels(); imageGeneration++; image = lastImage = null; imageMime = lastImageMime = null;
        refreshImage(); super.onPause();
    }
    @Override public void onFragmentDestroy() { destroyed = true; cancelTurn(); cancelModels(); imageGeneration++; image = lastImage = null; super.onFragmentDestroy(); }
    @Override protected void onDialogDismiss(android.app.Dialog dialog) { cancelModels(); super.onDialogDismiss(dialog); }
    private void cancelTurn() { generation++; if (turn != null) turn.close(); turn = null; rendering = false; controls(); }
    private void cancelModels() { if (modelJob != null) modelJob.close(); modelJob = null; }
    private void controls() {
        if (sendButton == null) return;
        boolean live = owned(true), busy = turn != null;
        sendButton.setEnabled(live && !busy); cancelButton.setEnabled(live && busy);
        retryButton.setEnabled(live && !busy && !lastPrompt.isEmpty());
        useButton.setEnabled(live && !busy && !answer.isEmpty()); copyButton.setEnabled(live && !answer.isEmpty());
        undoButton.setEnabled(live && !busy && !turns.isEmpty());
    }
    private void send(boolean retry) {
        if (!owned(true)) return;
        String prompt = retry ? lastPrompt : input.getText().toString().trim();
        if (prompt.isEmpty()) { message(tr("پیام را بنویسید.", "Enter a message.")); return; }
        if (retry && lastSucceeded && !turns.isEmpty()) {
            if (!lastSaved || ownedHistoryContext.equals(NiagramXfAi.store().getString("conversationHistoryContext", ""))&&NiagramXfAi.undo()) turns.remove(turns.size()-1);
        }
        if (!retry) { lastImage = image == null ? null : image.clone(); lastImageMime = imageMime; }
        lastSucceeded = false;
        cancelTurn(); lastPrompt = prompt; answer = ""; render();
        final int request = generation;
        final boolean historyForTurn=useHistory.isChecked();
        setStatus(tr("در حال دریافت پاسخ… برای توقف لغو را بزنید.", "Receiving response… press Cancel to stop."));
        try {
            turn = NiagramXfAi.send(currentAccount, prompt, retry ? lastImage : image, retry ? lastImageMime : imageMime, historyForTurn, () -> owned(true) && generation == request, new NiagramXfAi.Result() {
                @Override public void chunk(String text) {
                    if (!owned(true) || generation != request) return;
                    answer = text; scheduleRender(request);
                }
                @Override public void complete(String text, String error) {
                    if (!owned(true) || generation != request) return;
                    turn = null; rendering = false;
                    if (error != null) { setStatus(error); render(); controls(); return; }
                    answer = text == null ? "" : text; lastAnswer = answer; lastSucceeded = true;
                    lastSaved=historyForTurn&&hasSavedTurn(lastPrompt,answer);
                    turns.add(new String[]{lastPrompt, answer}); Content.bound(turns);
                    ownedHistoryContext = NiagramXfAi.store().getString("conversationHistoryContext", "");
                    image = null; imageMime = null; refreshImage(); input.setText("");
                    setStatus(tr("پاسخ آماده است. کپی یا درج فقط با انتخاب شما انجام می‌شود.", "Answer ready. Copy or use it explicitly."));
                    render(); controls();
                }
            });
            if (!turn.live()) { turn.close(); turn = null; setStatus(tr("درخواست برای این حساب یا تنظیم معتبر نیست.", "Request owner or configuration is no longer valid.")); }
            render(); controls();
        } catch (RuntimeException invalid) { turn = null; setStatus(invalid.getMessage() == null ? tr("تنظیم سرویس معتبر نیست.", "Invalid service configuration.") : invalid.getMessage()); controls(); }
    }
    private void scheduleRender(int request) {
        if (rendering) return; rendering = true;
        output.postDelayed(() -> { rendering = false; if (owned(true) && generation == request) render(); }, 60);
    }
    private void render() {
        if (output == null) return;
        boolean only = NiagramXfTranslator.preferences().getBoolean("aiChat_showResponseOnly", false);
        boolean pending = !answer.isEmpty() && (turns.isEmpty() || !answer.equals(turns.get(turns.size()-1)[1]) || !lastPrompt.equals(turns.get(turns.size()-1)[0]));
        output.setText(Content.display(turns, pending ? lastPrompt : "", pending ? answer : "", only,tr("شما","You"),tr("دستیار","Assistant")));
        outputScroll.post(() -> { if (!destroyed) outputScroll.fullScroll(View.FOCUS_DOWN); });
    }
    private void refreshService() {
        boolean translator = NiagramXfTranslator.preferences().getBoolean("aiChat_useLlmProvider", false);
        String name = translator ? tr("تنظیمات مترجم هوش مصنوعی", "AI translator settings") : serviceName(NiagramXfAi.service());
        serviceLabel.setText(tr("سرویس: ", "Service: ") + name + "  •  " + tr("نقش: ", "Role: ") + NiagramXfApi.string(NiagramXfAi.role(), "name"));
    }
    private void resetConversation() { cancelTurn(); turns.clear(); answer = lastAnswer = ""; lastImage = null; lastImageMime = null; lastSucceeded = lastSaved = false; ownedHistoryContext = ""; render(); refreshService(); controls(); }
    private boolean hasSavedTurn(String prompt,String response){JsonArray saved=NiagramXfAi.historyFor(currentAccount);return saved.size()>=2&&prompt.equals(NiagramXfApi.string(saved.get(saved.size()-2).getAsJsonObject(),"content"))&&response.equals(NiagramXfApi.string(saved.get(saved.size()-1).getAsJsonObject(),"content"));}
    private void restoreHistory() {
        if (!owned(true) || !turns.isEmpty() || !answer.isEmpty()) return;
        JsonArray history = NiagramXfAi.historyFor(currentAccount); String prompt = null;
        for (JsonElement element : history) {
            if (!element.isJsonObject()) continue; JsonObject entry = element.getAsJsonObject();
            String kind = NiagramXfApi.string(entry,"role"), text = NiagramXfApi.string(entry,"content");
            if (kind.equals("user")) prompt = text;
            else if (kind.equals("assistant") && prompt != null) { turns.add(new String[]{prompt,text}); prompt = null; }
        }
        Content.bound(turns);
        if (!turns.isEmpty()) { String[] latest=turns.get(turns.size()-1); lastPrompt=latest[0]; answer=lastAnswer=latest[1]; lastSucceeded=true;lastSaved=true; ownedHistoryContext=NiagramXfAi.store().getString("conversationHistoryContext",""); }
    }
    private void undo() {
        if (!owned(true) || turns.isEmpty() || lastSaved&&!ownedHistoryContext.equals(NiagramXfAi.store().getString("conversationHistoryContext", ""))) return;
        if (!lastSaved||NiagramXfAi.undo()) {
            turns.remove(turns.size()-1); answer = turns.isEmpty() ? "" : turns.get(turns.size()-1)[1];
            lastAnswer = answer; lastPrompt = turns.isEmpty() ? "" : turns.get(turns.size()-1)[0]; render(); controls();
            lastSaved=!turns.isEmpty()&&hasSavedTurn(lastPrompt,answer);
        } else message(tr("نوبتی برای برگشت در سابقهٔ ذخیره‌شده نیست.", "No saved turn can be undone."));
    }
    private void clear() {
        if (!owned(true)) return;
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("پاک‌کردن سابقه", "Clear history"))
                .setMessage(tr("سابقهٔ گفتگوی هوش مصنوعی روی این دستگاه پاک شود؟", "Clear the AI conversation history on this device?"))
                .setPositiveButton(tr("پاک‌کردن", "Clear"), (dialog, which) -> { if (owned(true)) { NiagramXfAi.clearHistory(); resetConversation(); } })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null).create());
    }

    private void manage(boolean roles) {
        if (!owned(true)) return;
        String title = roles ? tr("نقش‌ها", "Roles") : tr("سرویس‌ها", "Services");
        CharSequence[] options = {tr("انتخاب", "Select"), tr("افزودن", "Add"), tr("ویرایش", "Edit"), tr("حذف", "Delete")};
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(title).setItems(options, (dialog, action) -> {
            if (!owned(true)) return;
            if (action == 1) { if (roles) editRole(-1); else editService(-1); return; }
            JsonArray items = NiagramXfAi.list(roles ? "roles" : "services");
            if(roles&&action==0)for(JsonElement preset:NiagramXfAi.suggestedRoles())items.add(preset);
            if (items.size() == 0) { message(tr("هنوز موردی ذخیره نشده است.", "No entries saved yet.")); return; }
            CharSequence[] labels = new CharSequence[items.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = roles ? NiagramXfApi.string(items.get(i).getAsJsonObject(), "name") : serviceName(items.get(i).getAsJsonObject());
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(title).setItems(labels, (picker, index) -> {
                if (!owned(true)) return;
                JsonObject item = items.get(index).getAsJsonObject();
                if (action == 0) { if (roles) NiagramXfAi.selectRole(item); else NiagramXfAi.selectService(item); resetConversation(); }
                else if (action == 2) { if (roles) editRole(index); else editService(index); }
                else showDialog(new AlertDialog.Builder(getParentActivity()).setMessage(tr("این مورد حذف شود؟", "Delete this entry?"))
                        .setPositiveButton(tr("حذف", "Delete"), (confirm, ignored) -> {
                            if (!owned(true)) return; items.remove(index); NiagramXfAi.setList(roles ? "roles" : "services", items);
                            if (roles) NiagramXfAi.selectRole(NiagramXfAi.role());
                            else if (items.size() > 0) NiagramXfAi.selectService(items.get(0).getAsJsonObject());
                            else NiagramXfAi.store().edit().remove("selectedService").apply();
                            resetConversation();
                        }).setNegativeButton(LocaleController.getString(R.string.Cancel), null).create());
            }).create());
        }).create());
    }
    private void editRole(int index) {
        JsonArray items = NiagramXfAi.list("roles"); JsonObject existing = index < 0 ? new JsonObject() : items.get(index).getAsJsonObject();
        LinearLayout form = column(getParentActivity()); form.setPadding(dp(16), dp(8), dp(16), dp(8));
        EditText name = field(form.getContext(), tr("نام نقش", "Role name"), NiagramXfApi.string(existing,"name"), false, false, Content.ROLE_NAME_LIMIT);
        EditText prompt = field(form.getContext(), tr("دستور سیستم", "System prompt"), NiagramXfApi.string(existing,"prompt"), false, true, Content.ROLE_PROMPT_LIMIT);
        form.addView(name); form.addView(prompt);
        AlertDialog dialog = editor(tr("نقش", "Role"), form);
        if (dialog == null) return;
        dialog.getButton(-1).setOnClickListener(view -> {
            if (!owned(true)) return;
            try {
                String roleName = name.getText().toString().trim(), rolePrompt = prompt.getText().toString();
                if (roleName.isEmpty()) throw new IllegalArgumentException(tr("نام لازم است.", "Name is required."));
                for (int i=0;i<items.size();i++) if (i!=index && roleName.equals(NiagramXfApi.string(items.get(i).getAsJsonObject(),"name"))) throw new IllegalArgumentException(tr("این نام وجود دارد.", "This name already exists."));
                JsonObject value = new JsonObject(); value.addProperty("name",roleName); value.addProperty("prompt",rolePrompt);
                if(index<0) items.add(value); else items.set(index,value);
                NiagramXfAi.setList("roles",items); NiagramXfAi.selectRole(value); dialog.dismiss(); resetConversation();
            } catch (RuntimeException invalid) { formError(invalid.getMessage()); }
        });
    }
    private void editService(int index) {
        if (!owned(true)) return;
        JsonArray items = NiagramXfAi.list("services"); JsonObject existing = index < 0 ? new JsonObject() : items.get(index).getAsJsonObject();
        LinearLayout form = column(getParentActivity()); form.setPadding(dp(16), dp(8), dp(16), dp(8));
        Spinner preset = spinner(form, Content.PRESET_NAMES); EditText name = field(form.getContext(), tr("نام", "Name"), NiagramXfApi.string(existing,"name"), false,false,128); form.addView(name);
        EditText url = field(form.getContext(), "API URL", NiagramXfApi.string(existing,"url"), false,false,4096); form.addView(url);
        EditText model = field(form.getContext(), tr("مدل", "Model"), NiagramXfApi.string(existing,"model"), false,false,256); form.addView(model);
        EditText key = field(form.getContext(), "API key", NiagramXfApi.string(existing,"key"), true,false,4096); form.addView(key);
        Spinner protocol = spinner(form, new String[]{"OpenAI compatible", "Claude native", "Gemini native"}); protocol.setSelection(existing.has("protocol") ? existing.get("protocol").getAsInt() : 0);
        CheckBox reasoning = new CheckBox(form.getContext()); reasoning.setText(tr("استدلال مدل در درخواست", "Enable model reasoning")); reasoning.setTextColor(Theme.getColor(Theme.key_dialogTextBlack)); reasoning.setChecked(existing.has("reasoningEnabled") && existing.get("reasoningEnabled").getAsBoolean()); form.addView(reasoning);
        AtomicInteger formVersion = new AtomicInteger();
        TextWatcher watcher = new TextWatcher() { public void beforeTextChanged(CharSequence s,int start,int count,int after) {} public void onTextChanged(CharSequence s,int start,int before,int count) { formVersion.incrementAndGet(); } public void afterTextChanged(Editable e) {} };
        for (EditText edit : new EditText[]{url,model,key}) edit.addTextChangedListener(watcher);
        final boolean[] first = {true};
        preset.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(android.widget.AdapterView<?> parent) {}
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if(first[0]) { first[0]=false; return; }
                name.setText(Content.PRESET_NAMES[position]); url.setText(Content.PRESET_URLS[position]); model.setText(Content.PRESET_MODELS[position]); protocol.setSelection(position==2?2:position==3?1:0); formVersion.incrementAndGet();
            }
        });
        protocol.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() { public void onNothingSelected(android.widget.AdapterView<?> p) {} public void onItemSelected(android.widget.AdapterView<?> p,View v,int i,long id) { formVersion.incrementAndGet(); } });
        AlertDialog dialog = editor(tr("سرویس", "Service"), form);
        button(form,tr("آزمون اتصال؛ ارسال پیام آزمایشی", "Test connection; sends a test prompt"),()->{
            try{NiagramXfApi.Profile profile=new NiagramXfApi.Profile(protocol.getSelectedItemPosition(),url.getText().toString(),model.getText().toString(),key.getText().toString(),Float.NaN,reasoning.isChecked());final int version=formVersion.get();cancelModels();modelJob=NiagramXfApi.execute(NiagramXfApi.chat(profile,java.util.Collections.singletonList(new NiagramXfApi.Message("user","Reply with OK.")),false),()->owned(true)&&formVersion.get()==version,new NiagramXfApi.Callback(){public void complete(String raw,String error){AndroidUtilities.runOnUIThread(()->{if(!owned(true)||formVersion.get()!=version||!dialog.isShowing())return;if(error!=null){formError(error);return;}try{formError(NiagramXfApi.parseText(raw,profile.protocol,false).isEmpty()?tr("پاسخ خالی بود","Empty response"):tr("اتصال برقرار شد","Connected"));}catch(RuntimeException invalid){formError(tr("پاسخ سرویس معتبر نیست","Invalid service response"));}});}});}catch(RuntimeException invalid){formError(invalid.getMessage());}
        });
        if (dialog == null) return;
        button(form, tr("دریافت مدل‌های سرویس", "Fetch service models"), () -> {
            try {
                NiagramXfApi.Profile profile = new NiagramXfApi.Profile(protocol.getSelectedItemPosition(), url.getText().toString(), model.getText().toString(), key.getText().toString(), Float.NaN, reasoning.isChecked());
                final int version = formVersion.get(); cancelModels();
                modelJob = NiagramXfApi.execute(NiagramXfApi.models(profile), () -> owned(true) && formVersion.get()==version, new NiagramXfApi.Callback() {
                    public void complete(String raw, String error) { AndroidUtilities.runOnUIThread(() -> {
                        if (!owned(true) || formVersion.get()!=version || !dialog.isShowing()) return;
                        if(error!=null) { formError(error); return; }
                        try { List<String> models = NiagramXfApi.parseModels(raw,profile.protocol); if(models.isEmpty()) throw new IllegalArgumentException(tr("مدلی برنگشت.", "No models returned."));
                            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("مدل", "Model")).setItems(models.toArray(new CharSequence[0]), (picker,choice) -> { if(owned(true)) { model.setText(models.get(choice)); showDialog(dialog); } }).create());
                        } catch(RuntimeException invalid) { formError(tr("پاسخ فهرست مدل‌ها معتبر نیست.", "Invalid model-list response.")); }
                    }); }
                });
            } catch(RuntimeException invalid) { formError(invalid.getMessage()); }
        });
        dialog.getButton(-1).setOnClickListener(view -> {
            if(!owned(true)) return;
            try {
                NiagramXfApi.Profile profile = new NiagramXfApi.Profile(protocol.getSelectedItemPosition(),url.getText().toString(),model.getText().toString(),key.getText().toString(),Float.NaN,reasoning.isChecked()); profile.requireCredentials();
                String serviceName = name.getText().toString().trim(); if(serviceName.isEmpty()) throw new IllegalArgumentException(tr("نام لازم است.", "Name is required."));
                JsonObject value = new JsonObject(); value.addProperty("name",serviceName); value.addProperty("url",profile.base); value.addProperty("model",profile.model); value.addProperty("key",profile.key); value.addProperty("protocol",profile.protocol); value.addProperty("reasoningEnabled",profile.reasoning);
                if(index<0) items.add(value); else items.set(index,value);
                cancelTurn(); NiagramXfAi.setList("services",items); NiagramXfAi.selectService(value); dialog.dismiss(); resetConversation();
            } catch(RuntimeException invalid) { formError(invalid.getMessage()); }
        });
    }

    private void chooseImage() {
        if(!owned(true)) return;
        cancelTurn(); Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT); intent.setType("image/*"); intent.addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(intent, IMAGE_REQUEST); } catch(RuntimeException missingPicker) { message(tr("انتخابگر فایل موجود نیست.", "File picker is unavailable.")); }
    }
    @Override public void onActivityResultFragment(int requestCode,int resultCode,Intent data) {
        super.onActivityResultFragment(requestCode,resultCode,data);
        if(requestCode!=IMAGE_REQUEST || resultCode!=Activity.RESULT_OK || data==null || data.getData()==null || !owned(false)) return;
        final android.net.Uri uri=data.getData(); final int request=++imageGeneration; final Context context=getParentActivity();
        Utilities.globalQueue.postRunnable(() -> {
            byte[] selected=null; String mime=null, issue=null;
            try(InputStream source=context.getContentResolver().openInputStream(uri)) {
                if(source==null) throw new IllegalArgumentException("Unreadable image");
                ByteArrayOutputStream bytes=new ByteArrayOutputStream(); byte[] buffer=new byte[8192]; int count;
                while((count=source.read(buffer))!=-1) { if(!owned(false)||request!=imageGeneration) return; if(bytes.size()+count>IMAGE_LIMIT) throw new IllegalArgumentException(tr("تصویر باید حداکثر ۴ مگابایت باشد.", "Image must be at most 4 MiB.")); bytes.write(buffer,0,count); }
                selected=bytes.toByteArray(); mime=Content.imageMime(selected); if(mime==null) throw new IllegalArgumentException(tr("تصویر باید PNG، JPEG یا WebP باشد.", "Choose PNG, JPEG or WebP."));
                android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options(); bounds.inJustDecodeBounds=true;
                android.graphics.BitmapFactory.decodeByteArray(selected,0,selected.length,bounds);
                if(bounds.outWidth<=0||bounds.outHeight<=0||(long)bounds.outWidth*bounds.outHeight>40000000L) throw new IllegalArgumentException(tr("ابعاد تصویر معتبر یا پشتیبانی‌شده نیست.", "Unsupported or invalid image dimensions."));
            } catch(Exception failure) { issue=failure.getMessage(); }
            final byte[] picture=selected; final String type=mime,error=issue;
            AndroidUtilities.runOnUIThread(() -> { if(!owned(false)||request!=imageGeneration) return; if(error!=null) { setStatus(error); return; } image=picture; imageMime=type; refreshImage(); });
        });
    }
    private void refreshImage() { if(imageLabel!=null) imageLabel.setText(image==null?"":tr("تصویر آمادهٔ ارسال: ", "Image ready to send: ")+imageMime+" • "+image.length+" B"); }
    private String serviceName(JsonObject service) { String name=NiagramXfApi.string(service,"name"); if(name.isEmpty())name=NiagramXfApi.string(service,"model"); return name.isEmpty()?tr("تنظیم نشده", "Not configured"):name; }
    private void setStatus(String text) { if(status!=null) status.setText(text==null?"":text); }
    private void message(String text) { if(owned(true)) showDialog(new AlertDialog.Builder(getParentActivity()).setMessage(text==null?tr("عملیات انجام نشد.", "Action failed."):text).setPositiveButton(LocaleController.getString(R.string.OK),null).create()); }
    private void formError(String text) { if(owned(true)) android.widget.Toast.makeText(getParentActivity(),text==null?tr("تنظیم معتبر نیست.", "Invalid configuration."):text,android.widget.Toast.LENGTH_LONG).show(); }
    private AlertDialog editor(String title,LinearLayout form) { ScrollView scroll=new ScrollView(form.getContext()); scroll.addView(form); AlertDialog dialog=new AlertDialog.Builder(getParentActivity()).setTitle(title).setView(scroll).setPositiveButton(LocaleController.getString(R.string.Save),null).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create(); return showDialog(dialog)==null?null:dialog; }
    private static int dp(float value) { return AndroidUtilities.dp(value); }
    private static LinearLayout column(Context c) { LinearLayout v=new LinearLayout(c); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private static LinearLayout row(Context c) { LinearLayout v=new LinearLayout(c); v.setOrientation(LinearLayout.HORIZONTAL); v.setGravity(Gravity.CENTER_VERTICAL); return v; }
    private static TextView label(Context c,int size) { TextView v=new TextView(c); v.setTextSize(size); v.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText)); return v; }
    private Button button(LinearLayout parent,String text,Runnable action) { Button view=new Button(parent.getContext()); view.setText(text); view.setTextSize(12); parent.addView(view,parent.getOrientation()==LinearLayout.HORIZONTAL?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2)); view.setOnClickListener(ignored -> { if(owned(true))action.run(); }); return view; }
    private static EditText field(Context c,String hint,String value,boolean secret,boolean multiline,int limit) { EditText e=new EditText(c); e.setTextSize(16); e.setTextColor(Theme.getColor(Theme.key_dialogTextBlack)); e.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint)); e.setHint(hint); e.setInputType(InputType.TYPE_CLASS_TEXT|(secret?InputType.TYPE_TEXT_VARIATION_PASSWORD:multiline?InputType.TYPE_TEXT_FLAG_MULTI_LINE:0)); e.setSingleLine(!multiline); e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)}); e.setText(value); return e; }
    private static Spinner spinner(LinearLayout form,String[] values) { Spinner s=new Spinner(form.getContext()); ArrayAdapter<String> adapter=new ArrayAdapter<>(form.getContext(),android.R.layout.simple_spinner_item,values); adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); s.setAdapter(adapter); form.addView(s); return s; }

    /** Pure formatting and file-type rules exercised by host tests without Android UI execution. */
    public static final class Content {
        public static final int ROLE_NAME_LIMIT=64,ROLE_PROMPT_LIMIT=1024;
        public static final String[] PRESET_NAMES={"Custom","OpenAI","Gemini","Claude","DeepSeek","Groq","xAI","OpenRouter"};
        public static final String[] PRESET_URLS={"","https://api.openai.com/v1","https://generativelanguage.googleapis.com/v1beta/openai","https://api.anthropic.com/v1","https://api.deepseek.com/v1","https://api.groq.com/openai/v1","https://api.x.ai/v1","https://openrouter.ai/api/v1"};
        public static final String[] PRESET_MODELS={"","gpt-4o","gemini-2.5-flash","claude-sonnet-4-20250514","deepseek-chat","llama-3.3-70b-versatile","grok-3-mini","openai/gpt-4o"};
        private Content() {}
        public static String use(String answer,boolean quote) { if(!quote)return answer; return "> "+answer.replace("\r\n","\n").replace('\r','\n').replace("\n","\n> "); }
        public static void bound(ArrayList<String[]> turns) { int total=0; for(String[] turn:turns)total+=turn[0].length()+turn[1].length(); while(turns.size()>16||total>524288&&turns.size()>1) { String[] first=turns.remove(0); total-=first[0].length()+first[1].length(); } }
        public static String display(List<String[]> turns,String prompt,String answer,boolean only) {
            return display(turns,prompt,answer,only,"You","Assistant");
        }
        public static String display(List<String[]> turns,String prompt,String answer,boolean only,String user,String assistant) {
            if(only)return answer.isEmpty()?turns.isEmpty()?"":turns.get(turns.size()-1)[1]:answer;
            StringBuilder text=new StringBuilder(); for(String[] turn:turns)text.append(user).append(":\n").append(turn[0]).append("\n\n").append(assistant).append(":\n").append(turn[1]).append("\n\n");
            if(!answer.isEmpty())text.append(user).append(":\n").append(prompt).append("\n\n").append(assistant).append(":\n").append(answer);
            return text.toString();
        }
        public static String imageMime(byte[] bytes) {
            if(bytes==null||bytes.length==0||bytes.length>IMAGE_LIMIT)return null;
            if(bytes.length>=8&&Arrays.equals(Arrays.copyOf(bytes,8),new byte[]{(byte)137,80,78,71,13,10,26,10}))return "image/png";
            if(bytes.length>=3&&(bytes[0]&255)==255&&(bytes[1]&255)==216&&(bytes[2]&255)==255)return "image/jpeg";
            if(bytes.length>=12&&new String(bytes,0,4,StandardCharsets.US_ASCII).equals("RIFF")&&new String(bytes,8,4,StandardCharsets.US_ASCII).equals("WEBP"))return "image/webp";
            return null;
        }
    }
}
