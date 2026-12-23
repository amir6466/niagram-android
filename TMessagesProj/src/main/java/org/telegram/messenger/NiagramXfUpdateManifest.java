package org.telegram.messenger;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;

/** Niagram-only release metadata. Signer identity is checked against the installed APK separately. */
public final class NiagramXfUpdateManifest {
    public final String appPackage, versionName, abi, sha256, url, channel;
    public final long versionCode;
    public final int minSdk;
    private NiagramXfUpdateManifest(String p, String n, String a, String hash, String url, String channel, long code, int min) { appPackage=p;versionName=n;abi=a;sha256=hash;this.url=url;this.channel=channel;versionCode=code;minSdk=min; }
    public static String https(String url) throws IOException {
        try { URI u = new URI(url); if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null || u.getHost().isEmpty() || u.getUserInfo() != null || u.getFragment() != null || url.length() > 2048) throw new IOException("HTTPS_URL_REQUIRED"); return u.toASCIIString(); } catch (java.net.URISyntaxException | NullPointerException e) { throw new IOException("INVALID_UPDATE_URL",e); }
    }
    public static NiagramXfUpdateManifest parse(String raw, String currentPackage, long currentVersion, int api, String[] abis, String expectedChannel) throws IOException {
        if (raw == null || raw.length() > 65536 || !("release".equals(expectedChannel)||"beta".equals(expectedChannel))) throw new IOException("INVALID_UPDATE_METADATA");
        try {
            JsonObject j = JsonParser.parseString(raw).getAsJsonObject();
            String p=j.get("package").getAsString(), name=j.get("version_name").getAsString(), abi=j.get("abi").getAsString(), hash=j.get("sha256").getAsString(), channel=j.get("channel").getAsString();
            String codeText=j.get("version_code").getAsString(), minText=j.get("min_sdk").getAsString();
            if (!codeText.matches("[1-9][0-9]{0,17}") || !minText.matches("[1-9][0-9]{0,2}")) throw new IOException("INVALID_UPDATE_VERSION");
            long code=Long.parseLong(codeText);int min=Integer.parseInt(minText);
            if (!currentPackage.equals(p) || !expectedChannel.equals(channel)) throw new IOException("UPDATE_IDENTITY_MISMATCH");
            if (code<=currentVersion) throw new IOException("UP_TO_DATE");
            if (min>api || min<1 || !("universal".equals(abi)||java.util.Arrays.asList(abis).contains(abi))) throw new IOException("UPDATE_NOT_COMPATIBLE");
            if (!hash.matches("[a-fA-F0-9]{64}") || name.isEmpty() || name.length()>128) throw new IOException("INVALID_UPDATE_METADATA");
            return new NiagramXfUpdateManifest(p,name,abi,hash.toLowerCase(java.util.Locale.ROOT),https(j.get("url").getAsString()),channel,code,min);
        } catch (IOException e) { throw e; } catch (RuntimeException e) { throw new IOException("INVALID_UPDATE_METADATA",e); }
    }
}
