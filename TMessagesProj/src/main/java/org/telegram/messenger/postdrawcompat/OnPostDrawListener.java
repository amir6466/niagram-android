package org.telegram.messenger.postdrawcompat;

public interface OnPostDrawListener {
    default void onDraw() {}

    void onPostDraw();
}
