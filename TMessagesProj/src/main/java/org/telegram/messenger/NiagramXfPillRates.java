package org.telegram.messenger;
import okhttp3.*;import okio.BufferedSource;import org.json.JSONObject;import java.io.IOException;import java.math.BigDecimal;import java.util.concurrent.TimeUnit;
/** Same unauthenticated Coinbase endpoint as pinned donor; no account, number, secret or coordinate leaves via this transport. */
public final class NiagramXfPillRates {
 private NiagramXfPillRates(){}
 private static final String ENDPOINT="https://api.coinbase.com/v2/exchange-rates?currency=USD";
 private static final long TTL=300000L;private static volatile JSONObject cached;private static volatile long cachedAt;
 private static final OkHttpClient CLIENT=tw.nekomimi.nekogram.utils.HttpClient.INSTANCE.getInstance().newBuilder().connectTimeout(6,TimeUnit.SECONDS).readTimeout(6,TimeUnit.SECONDS).callTimeout(10,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build();
 private static String quote(JSONObject rates,String source,String target){if(rates==null)return null;BigDecimal value=NiagramXfPillPolicy.quote(rates.optString(source,null),rates.optString(target,null));return value==null?null:value.toPlainString();}
 public static Runnable fetch(String source,String target,Utilities.Callback<String> callback){
  if(!(source.equals("TON")||source.equals("BTC")||source.equals("USD")))return null;target=NiagramXfPillPolicy.currency(target);JSONObject prior=cached;
  if(prior!=null&&android.os.SystemClock.elapsedRealtime()-cachedAt<TTL){String value=quote(prior,source,target);AndroidUtilities.runOnUIThread(()->callback.run(value));return null;}
  final String to=target;Call call=CLIENT.newCall(new Request.Builder().url(ENDPOINT).get().build());call.enqueue(new Callback(){public void onFailure(Call c,IOException error){if(!c.isCanceled())AndroidUtilities.runOnUIThread(()->{if(!c.isCanceled())callback.run(null);});}public void onResponse(Call c,Response response){String result=null;try(Response r=response){if(r.code()==200&&r.body()!=null){ResponseBody body=r.body();if(body.contentLength()>131072)throw new IOException("Response too large");BufferedSource input=body.source();if(input.request(131073))throw new IOException("Response too large");JSONObject data=new JSONObject(input.readUtf8()).getJSONObject("data");if(!"USD".equals(data.optString("currency")))throw new IOException("Unexpected base");JSONObject rates=data.getJSONObject("rates");if(rates.length()>2048)throw new IOException("Too many rates");cached=rates;cachedAt=android.os.SystemClock.elapsedRealtime();result=quote(rates,source,to);}}catch(Exception ignored){}final String value=result;if(!c.isCanceled())AndroidUtilities.runOnUIThread(()->{if(!c.isCanceled())callback.run(value);});}});return call::cancel;
 }
}
