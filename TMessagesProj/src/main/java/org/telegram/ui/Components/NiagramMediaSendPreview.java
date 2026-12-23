package org.telegram.ui.Components;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.WebFile;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Original BGram y.a0/y.b1 preview and explicit send button, using current loaders. */
public final class NiagramMediaSendPreview {
    private NiagramMediaSendPreview() {}

    public static Dialog show(Context context, BaseFragment fragment, int account,
            boolean sticker, TLRPC.Document document, TLRPC.BotInlineResult inline,
            Object parent, Theme.ResourcesProvider resources, BooleanSupplier valid, Runnable send) {
        if (!valid.getAsBoolean()) return null;
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = dialog.getWindow();
        if (window == null) return null;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackground(null);
        BackupImageView image = new BackupImageView(context);
        image.setAspectFit(true);
        image.setLayerNum(7);
        image.getImageReceiver().setCurrentAccount(account);
        image.setRoundRadius(AndroidUtilities.dp(sticker ? 0 : 8));
        float screenDp = AndroidUtilities.displaySize.x / AndroidUtilities.density;
        int height = Math.round(screenDp * (sticker ? 2f / 6 : 3f / 11) + 10);
        root.addView(image, LayoutHelper.createLinear(sticker ? height : LayoutHelper.MATCH_PARENT,
                height, Gravity.CENTER_HORIZONTAL, 5, 0, 5, 0));
        if (document != null) {
            TLRPC.PhotoSize thumb = FileLoader.getClosestPhotoSizeWithSize(document.thumbs, 90);
            image.setImage(ImageLocation.getForDocument(document), sticker ? "160_160" : null,
                    thumb == null ? null : ImageLocation.getForDocument(thumb, document), "90_90_b",
                    null, null, document.size, 0, parent);
        } else if (inline != null) {
            ImageLocation content = inline.content == null ? null
                    : ImageLocation.getForWebFile(WebFile.createWithWebDocument(inline.content));
            ImageLocation thumb = inline.thumb == null ? null
                    : ImageLocation.getForWebFile(WebFile.createWithWebDocument(inline.thumb));
            image.setImage(content, null, thumb, "90_90_b", null, null,
                    inline.content == null ? 0 : inline.content.size, 0, parent);
        }
        LinearLayout button = new LinearLayout(context);
        button.setGravity(Gravity.CENTER);
        TextView text = new TextView(context);
        text.setSingleLine(true);
        text.setGravity(Gravity.CENTER);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setTextSize(16);
        text.setText(LocaleController.getString(sticker ? R.string.SendSticker : R.string.BiftorSendGif));
        int buttonColor = Theme.getColor(Theme.key_dialogButton, resources);
        text.setTextColor(buttonColor);
        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.niagram_stickers_send);
        icon.setColorFilter(new PorterDuffColorFilter(buttonColor, PorterDuff.Mode.MULTIPLY));
        icon.setPadding(AndroidUtilities.dp(7), 0, AndroidUtilities.dp(7), 0);
        if (LocaleController.isRTL) {
            icon.setRotation(180);
            button.addView(icon, LayoutHelper.createLinear(42, 42, Gravity.CENTER_VERTICAL));
            button.addView(text, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT));
            text.setPadding(AndroidUtilities.dp(3), 0, AndroidUtilities.dp(10), 0);
        } else {
            button.addView(text, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT));
            button.addView(icon, LayoutHelper.createLinear(42, 42, Gravity.CENTER_VERTICAL));
            text.setPadding(AndroidUtilities.dp(10), 0, AndroidUtilities.dp(3), 0);
        }
        int background = Theme.getColor(Theme.key_dialogBackground, resources);
        button.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(15), background, background | 5));
        root.addView(button, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 48, Gravity.CENTER_HORIZONTAL));
        root.addView(new View(context), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));
        dialog.setContentView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AtomicBoolean consumed = new AtomicBoolean();
        button.setOnClickListener(v -> {
            if (!consumed.compareAndSet(false, true)) return;
            boolean allowed = valid.getAsBoolean();
            dialog.dismiss();
            if (allowed && valid.getAsBoolean()) send.run();
        });
        try {
            if (fragment != null) {
                if (fragment.showDialog(dialog) == null) return null;
            } else dialog.show();
            window.setLayout(Math.min(AndroidUtilities.displaySize.x - AndroidUtilities.dp(32), AndroidUtilities.dp(420)), ViewGroup.LayoutParams.WRAP_CONTENT);
            return dialog;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }
}
