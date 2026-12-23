package org.telegram.ui.Components;
import android.content.res.Resources;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.util.SparseIntArray;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NiagramXfConfig;
import org.telegram.messenger.NiagramXfIconMapping;
/** Actual Activity resource boundary. Unknown IDs, system resources and missing variants stay native. */
public final class NiagramXfIconResources extends Resources {
    private final Resources original;
    private final Configuration configuration;
    private final int density;
    private final SparseIntArray solar=new SparseIntArray(),remix=new SparseIntArray();
    public NiagramXfIconResources(Resources original){super(original.getAssets(),original.getDisplayMetrics(),original.getConfiguration());this.original=original;configuration=new Configuration(original.getConfiguration());density=original.getDisplayMetrics().densityDpi;}
    public boolean matches(Resources base){return original==base&&original.getAssets()==base.getAssets()&&density==base.getDisplayMetrics().densityDpi&&configuration.equals(base.getConfiguration());}
    private int convert(int id){
        if(ApplicationLoader.applicationContext==null)return id;
        int mode=NiagramXfConfig.globalInt("IconReplacements",0);if(mode!=1&&mode!=2)return id;
        SparseIntArray cache=mode==1?solar:remix;
        synchronized(cache){
            int cached=cache.get(id,Integer.MIN_VALUE);if(cached!=Integer.MIN_VALUE)return cached;
            int mapped=id;
            try {
                String pkg=original.getResourcePackageName(id);
                if(!"android".equals(pkg)&&"drawable".equals(original.getResourceTypeName(id))){
                    String target=NiagramXfIconMapping.target(original.getResourceEntryName(id),mode);
                    if(target!=null){int resolved=original.getIdentifier(target,"drawable",pkg);if(resolved!=0)mapped=resolved;}
                }
            } catch(Resources.NotFoundException missing) {return id;}
            cache.put(id,mapped);return mapped;
        }
    }
    @Override public Drawable getDrawable(int id)throws NotFoundException{return getDrawable(id,null);}
    @Override public Drawable getDrawable(int id,Resources.Theme theme)throws NotFoundException{int next=convert(id);try{return original.getDrawable(next,theme);}catch(NotFoundException missing){if(next==id)throw missing;return original.getDrawable(id,theme);}}
    @Override public Drawable getDrawableForDensity(int id,int dpi)throws NotFoundException{return getDrawableForDensity(id,dpi,null);}
    @Override public Drawable getDrawableForDensity(int id,int dpi,Resources.Theme theme)throws NotFoundException{int next=convert(id);try{return original.getDrawableForDensity(next,dpi,theme);}catch(NotFoundException missing){if(next==id)throw missing;return original.getDrawableForDensity(id,dpi,theme);}}
}
