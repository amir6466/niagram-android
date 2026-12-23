package org.telegram.ui;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** Explicit user-requested, account-neutral shortcut; never renames the installed package. */
public final class NiagramLauncherShortcut {
    private NiagramLauncherShortcut() { }

    private static boolean active(BaseFragment fragment, Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed() &&
                fragment.getParentActivity() == activity && fragment.isLastFragment() &&
                !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter;
    }

    public static void show(BaseFragment fragment) {
        Activity activity = fragment.getParentActivity();
        if (!active(fragment, activity)) return;
        if (Build.VERSION.SDK_INT < 26) {
            message(fragment, R.string.NiagramLauncherShortcutUnavailable);
            return;
        }
        Theme.ResourcesProvider provider = fragment.getResourceProvider();
        EditTextBoldCursor input = new EditTextBoldCursor(activity);
        input.setTextSize(18);
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, provider));
        input.setHintTextColor(Theme.getColor(Theme.key_groupcreate_hintText, provider));
        input.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, provider));
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        input.setHint(LocaleController.getString(R.string.NiagramLauncherShortcutName));
        input.setText(LocaleController.getString(R.string.AppName));
        input.setSelectAllOnFocus(true);
        input.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        input.setTextDirection(android.view.View.TEXT_DIRECTION_FIRST_STRONG);
        input.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(8), AndroidUtilities.dp(4), AndroidUtilities.dp(8));
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 24, 8, 24, 8));
        AlertDialog dialog = new AlertDialog.Builder(activity, provider)
                .setTitle(LocaleController.getString(R.string.NiagramLauncherCustomShortcut))
                .setMessage(LocaleController.getString(R.string.NiagramLauncherShortcutHelp))
                .setView(content)
                .setPositiveButton(LocaleController.getString(R.string.NiagramLauncherShortcutRequest), null)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .create();
        AtomicBoolean dismissed = new AtomicBoolean();
        fragment.showDialog(dialog, ignored -> dismissed.set(true));
        final boolean[] submitted = {false};
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (submitted[0] || !active(fragment, activity)) return;
            String label = NiagramLauncherNames.normalize(input.getText().toString());
            if (label == null) {
                input.setError(LocaleController.getString(R.string.NiagramLauncherShortcutInvalid));
                AndroidUtilities.shakeView(input);
                return;
            }
            submitted[0] = true;
            view.setEnabled(false);
            LauncherIconController.LauncherIcon icon = LauncherIconController.currentIcon();
            Bitmap artwork;
            try {
                artwork = render(activity, icon);
            } catch (RuntimeException error) {
                FileLog.e(error);
                submitted[0] = false;
                view.setEnabled(true);
                input.setError(LocaleController.getString(R.string.NiagramLauncherShortcutFailed));
                return;
            }
            Context app = ApplicationLoader.applicationContext;
            // PackageManager/ShortcutManager may block. The OS performs the final foreground check.
            Utilities.globalQueue.postRunnable(() -> {
                int result = R.string.NiagramLauncherShortcutFailed;
                try {
                    ShortcutManager manager = app.getSystemService(ShortcutManager.class);
                    if (dismissed.get() || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter ||
                            ApplicationLoader.mainInterfacePaused || activity.isFinishing() || activity.isDestroyed()) {
                        result = R.string.NiagramLauncherShortcutFailed;
                    } else if (manager == null || !manager.isRequestPinShortcutSupported()) {
                        result = R.string.NiagramLauncherShortcutUnavailable;
                    } else {
                        Intent launch = new Intent(Intent.ACTION_MAIN)
                                .setComponent(new ComponentName(app.getPackageName(), "org.telegram.ui.LaunchActivity"))
                                .addCategory(Intent.CATEGORY_LAUNCHER)
                                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                        ShortcutInfo shortcut = new ShortcutInfo.Builder(app, "niagram.identity." + UUID.randomUUID())
                                .setShortLabel(label).setLongLabel(label)
                                .setIcon(Icon.createWithBitmap(artwork)).setIntent(launch).build();
                        if (!dismissed.get() && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter &&
                                !ApplicationLoader.mainInterfacePaused && manager.requestPinShortcut(shortcut, null)) {
                            // This means accepted for launcher confirmation, not pinned successfully.
                            result = R.string.NiagramLauncherShortcutRequested;
                        }
                    }
                } catch (RuntimeException error) {
                    FileLog.e(error);
                } finally {
                    artwork.recycle();
                }
                final int response = result;
                AndroidUtilities.runOnUIThread(() -> {
                    submitted[0] = false;
                    view.setEnabled(true);
                    if (dismissed.get() || !active(fragment, activity)) return;
                    dialog.dismiss();
                    message(fragment, response);
                });
            });
        });
    }

    private static Bitmap render(Context context, LauncherIconController.LauncherIcon icon) {
        // Match the selector's layered icon; a bitmap works with vector resources on all API 26+ launchers.
        Bitmap bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        try {
            for (int resource : new int[]{icon.background, icon.foreground}) {
                Drawable drawable = context.getDrawable(resource);
                if (drawable == null) throw new IllegalStateException("Missing launcher artwork");
                drawable = drawable.mutate();
                drawable.setBounds(0, 0, 192, 192);
                drawable.draw(canvas);
            }
            return bitmap;
        } catch (RuntimeException error) {
            bitmap.recycle();
            throw error;
        } finally {
            canvas.setBitmap(null);
        }
    }

    private static void message(BaseFragment fragment, int text) {
        if (fragment.getParentActivity() == null) return;
        fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                .setTitle(LocaleController.getString(R.string.NiagramLauncherCustomShortcut))
                .setMessage(LocaleController.getString(text))
                .setPositiveButton(LocaleController.getString(R.string.OK), null).create());
    }
}
