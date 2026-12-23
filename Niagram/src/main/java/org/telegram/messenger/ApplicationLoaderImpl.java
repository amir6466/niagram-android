package org.telegram.messenger;
import org.niagram.classic.BuildConfig;
public class ApplicationLoaderImpl extends ApplicationLoader {
    @Override protected String onGetApplicationId() { return BuildConfig.APPLICATION_ID; }
}
