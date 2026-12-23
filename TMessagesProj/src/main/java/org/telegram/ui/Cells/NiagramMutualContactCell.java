package org.telegram.ui.Cells;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramMutualContacts;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/** Contacts-only badge; native avatar, selection, status and click routes are retained. */
public final class NiagramMutualContactCell extends UserCell {
    private final TextView badge;
    private NiagramMutualContacts session;
    private TLRPC.User user;
    private CharSequence mutualDescription;

    public NiagramMutualContactCell(Context context) {
        super(context, 58, 1, false);
        badge = new TextView(context);
        badge.setTextSize(18);
        badge.setTypeface(AndroidUtilities.bold());
        badge.setGravity(Gravity.CENTER);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        badge.setVisibility(View.GONE);
        addView(badge, LayoutHelper.createFrame(22, 32, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT), 4, 0, 4, 0));
    }

    public void bindMutual(NiagramMutualContacts session, TLRPC.User user) {
        this.session = session;
        this.user = user;
        updateMutual();
    }

    private void updateMutual() {
        if (badge == null) return; // UserCell construction can invoke update().
        int state = session == null ? NiagramMutualContacts.INAPPLICABLE : session.status(user);
        boolean confirmed = state == NiagramMutualContacts.CONFIRMED;
        boolean unknown = state == NiagramMutualContacts.UNKNOWN;
        badge.setText(confirmed ? "↔" : "?");
        badge.setTextColor(Theme.getColor(confirmed ? Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteGrayText));
        badge.setVisibility(confirmed || unknown ? View.VISIBLE : View.GONE);
        mutualDescription = confirmed ? LocaleController.getString(R.string.NiagramMutualContactConfirmed) : unknown ? LocaleController.getString(R.string.NiagramMutualContactUnknown) : null;
    }

    @Override public void update(int mask) {
        super.update(mask);
        updateMutual();
    }

    @Override public void updateColors() {
        super.updateColors();
        updateMutual();
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        updateMutual();
        if (mutualDescription != null) {
            CharSequence text = info.getText();
            info.setText((text == null ? "" : text + ", ") + mutualDescription);
        }
    }
}
