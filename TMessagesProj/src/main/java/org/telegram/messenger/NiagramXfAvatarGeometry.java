package org.telegram.messenger;
/** Density-independent donor geometry; invalid persisted inputs cannot overflow a native radius. */
public final class NiagramXfAvatarGeometry {
    private NiagramXfAvatarGeometry() {}
    public static float clamp(float value) { return Float.isNaN(value) ? 28f : Math.max(0f, Math.min(28f, value)); }
    public static int radius(int nativeRadius, float sizePx, float corners, boolean configured, boolean unified, boolean forum, boolean storyCompensation, boolean community, float density) {
        if (!configured && !unified) return nativeRadius;
        if ((Float.isNaN(sizePx) || Float.isInfinite(sizePx)) || sizePx <= 0f || (Float.isNaN(density) || Float.isInfinite(density)) || density <= 0f) return nativeRadius;
        float c=clamp(corners); if(c==0f) return 0;
        float radius=(c*sizePx)/56f;
        if(storyCompensation) radius-=2.5f*density;
        radius=Math.max(0f,radius);
        if(!unified) { if(community) radius=radius*40f/72f; else if(forum) radius=(((int)radius)*42)>>6; }
        return (int)Math.ceil(Math.min(sizePx/2f,radius));
    }
}
