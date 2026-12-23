package org.telegram.messenger;

import android.content.SharedPreferences;
import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Account/context-scoped local history and configured AI services; no bundled third-party credential. */
public final class NiagramXfAi {
    private static final Object LOCK = new Object();
    private static long revision;
    private static String active = "";
    private NiagramXfAi() {}
    public static SharedPreferences store() { return ApplicationLoader.applicationContext.getSharedPreferences("niagram_xf_aichatconfig", 0); }
    public static JsonArray list(String key) { try { String raw = store().getString(key, "[]"); return raw.length() <= 1048576 ? JsonParser.parseString(raw).getAsJsonArray() : new JsonArray(); } catch (RuntimeException e) { return new JsonArray(); } }
    public static void setList(String key, JsonArray array) { if ((!key.equals("services") && !key.equals("roles")) || array.size() > 100 || array.toString().length() > 1048576) throw new IllegalArgumentException(); synchronized (LOCK) { store().edit().putString(key, array.toString()).apply(); clearHistory(); } }
    public static JsonObject service() {
        JsonArray services = list("services"); int id = store().getInt("selectedService", 0);
        for (JsonElement e : services) if (e.isJsonObject() && serviceId(e.getAsJsonObject()) == id) return e.getAsJsonObject();
        return services.size() > 0 && services.get(0).isJsonObject() ? services.get(0).getAsJsonObject() : new JsonObject();
    }
    public static int serviceId(JsonObject s) { return (NiagramXfApi.string(s,"url") + "\u0000" + NiagramXfApi.string(s,"model") + "\u0000" + NiagramXfApi.string(s,"key") + "\u0000" + NiagramXfApi.string(s,"protocol") + "\u0000" + NiagramXfApi.string(s,"reasoningEnabled")).hashCode(); }
    public static void selectService(JsonObject s) { synchronized (LOCK) { store().edit().putInt("selectedService", serviceId(s)).apply(); clearHistory(); } }
    public static JsonObject role() {
        String selected = store().getString("selectedRole", "Assistant"); for (JsonElement e : list("roles")) if (e.isJsonObject() && selected.equals(NiagramXfApi.string(e.getAsJsonObject(),"name"))) return e.getAsJsonObject();
        JsonArray defaults=suggestedRoles();for(JsonElement e:defaults)if(selected.equals(NiagramXfApi.string(e.getAsJsonObject(),"name")))return e.getAsJsonObject();return defaults.get(0).getAsJsonObject();
    }
    public static JsonArray suggestedRoles(){
        JsonArray roles=new JsonArray();String[] names={"Assistant","Summarizer","Proofreader"};
        String[] prompts={"You are a helpful personal assistant inside a chat app.\nAdapt to the user's tone, language, and context. Keep answers practical, concise, and easy to act on.\nAsk a clarifying question only when the request is ambiguous enough that answering directly would likely be wrong.","Summarize the provided message or conversation without replying to it.\nPreserve the important facts, decisions, requests, names, dates, and next steps. Omit filler and repeated details.\nKeep the summary under 3 short sentences and under 60 words.","Proofread and improve the user's text while preserving its meaning, language, and intent.\nFix grammar, spelling, punctuation, awkward phrasing, and clarity issues. Keep the original tone unless a cleaner wording is clearly better.\nReturn only the revised text unless the user explicitly asks for explanations."};
        long[] emoji={5372981976804366741L,5188311512791393083L,5334882760735598374L};for(int i=0;i<names.length;i++){JsonObject role=new JsonObject();role.addProperty("name",names[i]);role.addProperty("prompt",prompts[i]);role.addProperty("emojiId",emoji[i]);role.addProperty("isSuggestion",true);roles.add(role);}return roles;
    }
    public static void selectRole(JsonObject role) { synchronized (LOCK) { store().edit().putString("selectedRole", NiagramXfApi.string(role,"name")).apply(); clearHistory(); } }
    public static NiagramXfApi.Profile profile() {
        if (NiagramXfTranslator.preferences().getBoolean("aiChat_useLlmProvider", false)) {NiagramXfApi.Profile p=NiagramXfTranslator.stableProfile();return new NiagramXfApi.Profile(p.protocol,p.base,p.model,p.key,NiagramXfTranslator.preferences().getInt("aiChat_temperature",10)/10f,p.reasoning);}
        JsonObject s = service(); int protocol = s.has("protocol") ? s.get("protocol").getAsInt() : 0;
        return new NiagramXfApi.Profile(protocol, NiagramXfApi.string(s,"url"), NiagramXfApi.string(s,"model"), NiagramXfApi.string(s,"key"), NiagramXfTranslator.preferences().getInt("aiChat_temperature",10) / 10f, s.has("reasoningEnabled") && s.get("reasoningEnabled").getAsBoolean());
    }
    private static String context(int account, NiagramXfApi.Profile p, JsonObject role) {
        try { MessageDigest sha = MessageDigest.getInstance("SHA-256"); UserConfig u = UserConfig.getInstance(account); String value = u.getClientUserId() + "\u0000" + u.loginTime + "\u0000" + p.base + "\u0000" + p.model + "\u0000" + p.key + "\u0000" + p.protocol + "\u0000" + p.reasoning + "\u0000" + role.toString(); byte[] hash = sha.digest(value.getBytes(StandardCharsets.UTF_8)); StringBuilder result = new StringBuilder(); for (byte b : hash) result.append(String.format(Locale.ROOT,"%02x",b & 255)); return result.toString(); } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    public static void clearHistory() { synchronized (LOCK) { revision++; active = ""; store().edit().remove("conversationHistory").remove("conversationHistoryContext").apply(); } }
    public static boolean undo() {
        synchronized (LOCK) { JsonArray a = history(store().getString("conversationHistoryContext", "")); if (a.size() < 2 || !"assistant".equals(NiagramXfApi.string(a.get(a.size()-1).getAsJsonObject(),"role"))) return false; a.remove(a.size()-1); a.remove(a.size()-1); revision++; store().edit().putString("conversationHistory",a.toString()).apply(); return true; }
    }
    private static JsonArray history(String context) {
        try { if (!context.equals(store().getString("conversationHistoryContext", ""))) return new JsonArray(); String raw = store().getString("conversationHistory", "[]"); return raw.length() <= 200000 ? JsonParser.parseString(raw).getAsJsonArray() : new JsonArray(); } catch (RuntimeException e) { return new JsonArray(); }
    }
    public static JsonArray historyFor(int account) { synchronized (LOCK) { if (account != UserConfig.selectedAccount || !UserConfig.getInstance(account).isClientActivated() || !NiagramRestrictedAccess.fullUi() || NiagramConfig.accountOff(account) || SharedConfig.appLocked || !NiagramXfTranslator.preferences().getBoolean("aiChat_saveHistory",true)) return new JsonArray(); try { return history(context(account,profile(),role())).deepCopy(); } catch (RuntimeException e) { return new JsonArray(); } } }
    private static JsonObject record(String role, String content) { JsonObject j = new JsonObject(); j.addProperty("role",role); j.addProperty("content",content); return j; }
    public interface Result { void chunk(String text); void complete(String text,String error); }
    public static final class Turn implements AutoCloseable {
        private final int account,login,config;
        private final long uid, startedRevision;
        private final String context;
        private final BooleanSupplier scene;
        private final NiagramRestrictedAccess.Token token;
        private boolean closed;
        private NiagramXfApi.Job job;
        private Turn(int account, NiagramXfApi.Profile p, JsonObject role, BooleanSupplier scene) {
            this.account = NiagramAccounts.requireSlot(account); this.scene = scene; UserConfig u = UserConfig.getInstance(account); uid=u.getClientUserId(); login=u.loginTime; config = NiagramXfTranslator.preferences().getAll().hashCode(); context = context(account,p,role);
            token=NiagramRestrictedAccess.capture(account);
            synchronized (LOCK) { if (!context.equals(active)) { active=context; revision++; } startedRevision=revision; }
        }
        public boolean live() {
            try { UserConfig u=UserConfig.getInstance(account); synchronized (LOCK) { return !closed && startedRevision==revision && context.equals(active) && uid>0 && uid==u.getClientUserId() && login==u.loginTime && u.isClientActivated() && account==UserConfig.selectedAccount && !NiagramConfig.accountOff(account) && !SharedConfig.appLocked && NiagramRestrictedAccess.current(token) && NiagramRestrictedAccess.fullUi() && config==NiagramXfTranslator.preferences().getAll().hashCode() && scene.getAsBoolean(); } } catch (RuntimeException e) { return false; }
        }
        @Override public void close() { closed=true; if(job!=null)job.close(); }
    }
    public static Turn send(int account, String input, byte[] image, String mime, BooleanSupplier scene, Result result) {
        return send(account,input,image,mime,true,scene,result);
    }
    public static Turn send(int account, String input, byte[] image, String mime, boolean useHistory, BooleanSupplier scene, Result result) {
        NiagramXfApi.Profile p=profile(); JsonObject role=role(); Turn t=new Turn(account,p,role,scene); if(!t.live())return t;
        ArrayList<NiagramXfApi.Message> messages=new ArrayList<>(); String system=NiagramXfApi.string(role,"prompt"); if(!system.isEmpty())messages.add(new NiagramXfApi.Message("system",system));
        JsonArray previous;
        synchronized (LOCK) { previous = useHistory && NiagramXfTranslator.preferences().getBoolean("aiChat_saveHistory",true) ? history(t.context) : new JsonArray(); }
        int total=0; ArrayList<NiagramXfApi.Message> bounded=new ArrayList<>();
        for(int i=previous.size()-1;i>=0&&bounded.size()<30;i--) { JsonObject item=previous.get(i).getAsJsonObject(); String content=NiagramXfApi.string(item,"content"), kind=NiagramXfApi.string(item,"role"); if(total+content.length()>24000)break; if(!kind.equals("user")&&!kind.equals("assistant"))continue; bounded.add(0,new NiagramXfApi.Message(kind,content)); total+=content.length(); }
        if(!bounded.isEmpty()&&bounded.get(0).role.equals("assistant"))bounded.remove(0);
        messages.addAll(bounded); messages.add(new NiagramXfApi.Message("user",input,image,mime)); boolean stream=NiagramXfTranslator.preferences().getBoolean("aiChat_responseStreaming",true);
        final JsonArray persist=new JsonArray(); for(NiagramXfApi.Message m:bounded)persist.add(record(m.role,m.text)); persist.add(record("user",input));
        t.job=NiagramXfApi.execute(NiagramXfApi.chat(p,messages,stream),t::live,new NiagramXfApi.Callback(){
            public void chunk(String text){AndroidUtilities.runOnUIThread(()->{if(t.live())result.chunk(text);});}
            public void complete(String raw,String error){
                String text=null; if(error==null)try{text=stream?raw:NiagramXfApi.parseText(raw,p.protocol,false);if(text.trim().isEmpty())error="Empty service response";}catch(RuntimeException e){error="Invalid service response";}
                final String answer=text,failure=error;
                AndroidUtilities.runOnUIThread(()->{if(!t.live())return; if(failure==null){synchronized(LOCK){if(!t.live())return;if(useHistory&&NiagramXfTranslator.preferences().getBoolean("aiChat_saveHistory",true)){persist.add(record("assistant",answer));int chars=0;for(JsonElement e:persist)chars+=NiagramXfApi.string(e.getAsJsonObject(),"content").length();while((persist.size()>32||chars>24000)&&persist.size()>=2){for(int i=0;i<2;i++){chars-=NiagramXfApi.string(persist.get(0).getAsJsonObject(),"content").length();persist.remove(0);}}store().edit().putString("conversationHistory",persist.toString()).putString("conversationHistoryContext",t.context).apply();revision++;}}}result.complete(answer,failure);});
            }
        }); return t;
    }
}
