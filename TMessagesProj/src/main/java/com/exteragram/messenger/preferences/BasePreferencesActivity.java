package com.exteragram.messenger.preferences;

import android.content.Context;
import android.view.View;

import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UniversalFragment;

public abstract class BasePreferencesActivity extends UniversalFragment {
    protected final org.telegram.messenger.NiagramPluginScope.Lease pluginUiLease = new org.telegram.messenger.NiagramPluginScope.Lease();
    protected final boolean pluginUiLive() { return pluginUiLease.live(); }
    @Override public boolean onFragmentCreate() { return pluginUiLive() && super.onFragmentCreate(); }
    @Override public void onResume() { super.onResume(); if (!pluginUiLive()) finishFragment(); }
    @Override public void onFragmentDestroy() { pluginUiLease.close(); super.onFragmentDestroy(); }

    /**
     * Screens with the simple glass header return true; the base keeps the classic action bar for
     * every page that has not opted in, so no page ever touches a null {@code simpleActionBar}.
     */
    @Override
    protected boolean useSimpleActionBar() {
        return false;
    }

    @Override
    public View createView(Context context) {
        View view = super.createView(context);
        listView.adapter.setApplyBackground(false);
        if (useSimpleActionBar()) {
            // the glass header floats over the list: the sections decoration draws the cards
            setHasOwnBackground(true);
            listView.setSections();
            listView.setSectionsDrawBackground(true);
        } else {
            actionBar.setAllowOverlayTitle(false);
            actionBar.setAdaptiveBackground(listView);
            listView.setSections();
        }
        listView.setClipToPadding(false);
        return view;
    }

    /** The list the glass header samples; null while the page keeps the classic action bar. */
    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return useSimpleActionBar() ? listView : null;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return useSimpleActionBar();
    }
}
