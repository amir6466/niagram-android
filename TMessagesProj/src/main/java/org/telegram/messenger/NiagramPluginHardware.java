package org.telegram.messenger;
/** Hardware admission for the exact bundled Chaquopy bridge; unrelated Niagram stays API23+. */
public final class NiagramPluginHardware {
    private NiagramPluginHardware() {}
    private static long readPageSize(){try{return android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE);}catch(Exception|LinkageError unavailable){return 0;}}
    private static final long PAGE_SIZE=readPageSize();
    public static boolean permits(int sdk,boolean process64,boolean arm64,long pageSize){return sdk>=27&&process64&&arm64&&pageSize==4096;}
    public static boolean supported(){return permits(android.os.Build.VERSION.SDK_INT,android.os.Process.is64Bit(),java.util.Arrays.asList(android.os.Build.SUPPORTED_ABIS).contains("arm64-v8a"),PAGE_SIZE);}
    public static String reason(){
        if(android.os.Build.VERSION.SDK_INT>=27&&android.os.Process.is64Bit()&&java.util.Arrays.asList(android.os.Build.SUPPORTED_ABIS).contains("arm64-v8a")&&PAGE_SIZE!=4096)
            return PAGE_SIZE>0?(LocaleController.isRTL?"افزونه‌ها در این نسخه روی دستگاه‌هایی با صفحهٔ حافظهٔ غیر از ۴ کیلوبایت غیرفعال‌اند. خود نیاگرام همچنان قابل استفاده است.":"Plugins in this version are disabled when the device memory page size is not 4 KiB. Niagram itself remains available.")
                :(LocaleController.isRTL?"اندازهٔ صفحهٔ حافظهٔ دستگاه تشخیص داده نشد؛ برای جلوگیری از خطای موتور پایتون، افزونه‌ها غیرفعال‌اند.":"The device memory page size could not be detected; plugins are disabled to avoid a Python runtime loading failure.");
        return LocaleController.isRTL?"موتور افزونه به اندروید ۸٫۱ و پردازش arm64 با صفحهٔ حافظهٔ ۴ کیلوبایت نیاز دارد. خود نیاگرام همچنان از API 23 پشتیبانی می‌کند.":"The plugin runtime requires Android 8.1 and an arm64 process with 4 KiB memory pages. Niagram itself still supports API 23.";
    }
}
