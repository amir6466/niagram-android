package tw.nekomimi.nekogram.utils;
import java.io.*;import java.nio.charset.StandardCharsets;
public final class FileUtil {
 public static String readUtf8String(File file)throws IOException{if(file.length()>512*1024)throw new IOException("Plugin preview exceeds512KiB");ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=new FileInputStream(file)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(n>512*1024-out.size())throw new IOException("Plugin preview exceeds512KiB");out.write(b,0,n);}}return new String(out.toByteArray(),StandardCharsets.UTF_8);}
 private FileUtil(){}
}
