package org.telegram.ui;

/** Admission is restricted to concrete scoped surfaces with a live authenticated session. */
public interface NiagramRestrictedSurface {
    boolean ownsRestrictedSession();
}
