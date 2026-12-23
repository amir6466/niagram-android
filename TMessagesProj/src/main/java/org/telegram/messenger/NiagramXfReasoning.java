package org.telegram.messenger;
import com.google.gson.JsonObject;
import java.util.Locale;

/** Donor model routing rules plus a streaming filter for explicit think/thought markup. */
public final class NiagramXfReasoning {
    private NiagramXfReasoning() {}
    private static String name(String model){String value=model.toLowerCase(Locale.ROOT);return value.substring(value.lastIndexOf('/')+1);}
    private static boolean gemma(String m){return m.contains("gemma4")||m.contains("gemma-4");}
    private static boolean legacyGemini(String m){return m.startsWith("gemini-2")||m.startsWith("gemini-3-")||m.startsWith("gemini-3.1");}
    public static String effort(String model){String m=name(model);return m.startsWith("gpt-oss")?"low":m.startsWith("gpt-5.")?"none":m.startsWith("gpt-5")?"minimal":m.startsWith("gemini")&&(m.endsWith("latest")||!legacyGemini(m))||gemma(m)?"minimal":"none";}
    public static void disable(JsonObject body,String base,String model){
        String m=name(model);boolean compatible=m.contains("gemini")&&m.contains("flash")||m.startsWith("gpt-5")&&!m.contains("instant")&&!m.contains("chat")||m.startsWith("gpt-oss")||m.startsWith("grok-4.3")||m.startsWith("glm-5")||m.startsWith("hy3")||m.startsWith("inkling")||m.startsWith("kimi-k2.5")||m.startsWith("kimi-k2.6")||m.startsWith("kimi-k3")||m.startsWith("nemotron-3")||m.startsWith("qwen3");
        boolean deep=m.startsWith("deepseek-v4"),geminiBase=base.equals("https://generativelanguage.googleapis.com/v1beta/openai");
        if(!compatible&&!deep&&!gemma(m)||gemma(m)&&!geminiBase)return;
        String provider=model.contains("/")?model.substring(0,model.indexOf('/')).toLowerCase(Locale.ROOT):"";
        if(!provider.isEmpty()&&base.equals("https://openrouter.ai/api/v1")){JsonObject reasoning=new JsonObject();reasoning.addProperty("effort",provider.equals("google")?effort(model):provider.equals("openai")&&m.startsWith("gpt-oss")?"minimal":"none");body.add("reasoning",reasoning);return;}
        if(!provider.isEmpty()&&base.equals("https://ai-gateway.vercel.sh/v1")){
            JsonObject root=new JsonObject(),options=new JsonObject();
            if(provider.equals("google")){JsonObject thinking=new JsonObject();if(m.startsWith("gemini-3"))thinking.addProperty("thinkingLevel","minimal");else thinking.addProperty("thinkingBudget",0);options.add("thinkingConfig",thinking);}
            else if(provider.equals("deepseek")&&deep){JsonObject thinking=new JsonObject();thinking.addProperty("type","disabled");options.add("thinking",thinking);}
            else{JsonObject reasoning=new JsonObject();reasoning.addProperty("effort","none");options.add("reasoning",reasoning);}root.add(provider,options);body.add("providerOptions",root);return;
        }
        if(compatible||gemma(m))body.addProperty("reasoning_effort",effort(model));else{JsonObject thinking=new JsonObject();thinking.addProperty("type","disabled");body.add("thinking",thinking);}
    }
    public static String strip(String text){Filter filter=new Filter();return filter.feed(text)+filter.flush();}
    public static final class Filter {
        private String pending="",close;
        public String feed(String delta){
            String text=pending+(delta==null?"":delta);pending="";StringBuilder output=new StringBuilder();int at=0;
            while(at<text.length()){
                String lower=text.toLowerCase(Locale.ROOT);
                if(close!=null){int end=lower.indexOf(close,at);if(end<0){pending=suffix(text.substring(at),new String[]{close});return output.toString();}at=end+close.length();close=null;}
                else{int think=lower.indexOf("<think>",at),thought=lower.indexOf("<thought>",at);int open=think<0?thought:thought<0?think:Math.min(think,thought);if(open<0){pending=suffix(text.substring(at),new String[]{"<think>","<thought>"});output.append(text,at,text.length()-pending.length());return output.toString();}output.append(text,at,open);boolean longTag=thought==open;at=open+(longTag?9:7);close=longTag?"</thought>":"</think>";}
            }return output.toString();
        }
        private static String suffix(String text,String[] tags){String lower=text.toLowerCase(Locale.ROOT);for(int n=Math.min(9,text.length());n>0;n--)for(String tag:tags)if(tag.startsWith(lower.substring(lower.length()-n)))return text.substring(text.length()-n);return "";}
        public String flush(){String result=close==null?pending:"";pending="";return result;}
    }
}
