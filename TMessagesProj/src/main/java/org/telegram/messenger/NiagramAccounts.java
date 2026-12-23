package org.telegram.messenger;

/** Existing BGram account indexes are stable identities, not display positions. */
public final class NiagramAccounts {
    public static final int CAPACITY = 100;

    private NiagramAccounts() {}

    public static boolean isValidSlot(int slot) {
        return slot >= 0 && slot < CAPACITY;
    }

    public static int requireSlot(int slot) {
        if (!isValidSlot(slot)) {
            throw new IllegalArgumentException("Invalid Niagram account slot: " + slot);
        }
        return slot;
    }

    public static boolean initializeAtStartup(int slot, int selected, boolean activated) {
        return isValidSlot(slot) && (slot == 0 || slot == selected || activated);
    }
}
