package org.telegram.messenger.niagram;

import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Process;
import java.util.List;

/** Safe before Telegram initialization: no Telegram singleton or native dependency is referenced. */
public final class NiagramTorProcess {
    public static final String SUFFIX=":niagram_tor";
    private NiagramTorProcess() { }
    public static boolean isWorker(Context context) {
        if (context==null) return false;
        String name=null;
        if (Build.VERSION.SDK_INT>=28) name=Application.getProcessName();
        else {
            ActivityManager manager=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningAppProcessInfo> processes=manager==null?null:manager.getRunningAppProcesses();
            if (processes!=null) for (ActivityManager.RunningAppProcessInfo process:processes) {
                if (process.pid==Process.myPid()) { name=process.processName; break; }
            }
        }
        if (name==null) {
            try (java.io.FileInputStream stream=new java.io.FileInputStream("/proc/self/cmdline")) {
                byte[] bytes=new byte[512]; int count=stream.read(bytes); int end=0;
                while (end<count && bytes[end]!=0) end++;
                if (end>0) name=new String(bytes,0,end,java.nio.charset.StandardCharsets.UTF_8);
            } catch (java.io.IOException ignored) { }
        }
        return (context.getPackageName()+SUFFIX).equals(name);
    }
}
