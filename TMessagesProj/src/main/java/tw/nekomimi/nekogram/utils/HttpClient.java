package tw.nekomimi.nekogram.utils;
import okhttp3.OkHttpClient;import java.util.concurrent.TimeUnit;
public final class HttpClient {
 public static final HttpClient INSTANCE=new HttpClient();private final OkHttpClient client=new OkHttpClient.Builder().connectTimeout(15,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).writeTimeout(30,TimeUnit.SECONDS).callTimeout(60,TimeUnit.SECONDS).build();public OkHttpClient getInstance(){return client;}private HttpClient(){}
}
