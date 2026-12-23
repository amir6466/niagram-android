package org.telegram.ui.Components;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import java.io.*;
import java.util.Locale;

/** Original preview-before-applying fonts, using Android's scoped file chooser. */
public final class NiagramFontPicker {
    private static final int REQUEST = 19351;
    private final BaseFragment host;
    private final Runnable changed;
    private String pending;
    private long generation, identity;
    private int login, account;
    private File staged;

    public NiagramFontPicker(BaseFragment host, Runnable changed) { this.host = host; this.changed = changed; }

    private boolean valid(long token) {
        UserConfig user = UserConfig.getInstance(host.getCurrentAccount());
        return generation == token && account == host.getCurrentAccount() && !host.isFinished && host.getParentActivity() != null
                && !SharedConfig.appLocked && !NiagramConfig.accountOff(account) && user.isClientActivated()
                && identity > 0 && identity == user.getClientUserId() && login == user.loginTime;
    }

    public void pick(String preference) {
        close();
        if (host.getParentActivity() == null) return;
        pending = preference;
        UserConfig user = UserConfig.getInstance(host.getCurrentAccount());
        account = host.getCurrentAccount(); identity = user.getClientUserId(); login = user.loginTime;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try { host.startActivityForResult(intent, REQUEST); }
        catch (Exception e) { FileLog.e(e); pending = null; }
    }

    public boolean result(int request, int result, Intent data) {
        if (request != REQUEST) return false;
        final String preference = pending;
        pending = null;
        final long token = generation;
        if (preference == null || result != Activity.RESULT_OK || data == null || data.getData() == null || !valid(token)) return true;
        final Uri uri = data.getData();
        final android.content.Context context = host.getParentActivity().getApplicationContext();
        Utilities.globalQueue.postRunnable(() -> {
            File temporary = null;
            try {
                String name = null;
                try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
                }
                if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".ttf")
                        || name.contains("/") || name.contains("\\")) throw new IOException("Not a TrueType font");
                File directory = new File(ApplicationLoader.getFilesDirFixed(), "Fonts");
                if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Font directory unavailable");
                temporary = File.createTempFile("niagram-font-", ".ttf", directory);
                try (InputStream in = context.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(temporary)) {
                    if (in == null) throw new IOException("Font stream unavailable");
                    byte[] buffer = new byte[16384];
                    int n;long copied=0;
                    while ((n = in.read(buffer)) != -1) {
                        if(n>32L*1024*1024-copied)throw new IOException("Font exceeds 32 MiB");
                        out.write(buffer, 0, n);copied+=n;
                    }
                }
                Typeface preview = Typeface.createFromFile(temporary);
                final File ready = temporary;
                final String filename = name;
                AndroidUtilities.runOnUIThread(() -> {
                    if (!valid(token)) { ready.delete(); return; }
                    staged = ready;
                    showPreview(preference, filename, ready, preview, token);
                });
            } catch (Exception e) {
                if (temporary != null) temporary.delete();
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> {
                    if (valid(token)) new AlertDialog.Builder(host.getParentActivity())
                            .setTitle(LocaleController.getString(R.string.BiftorFontsPickerCat))
                            .setMessage(LocaleController.getString(R.string.UnsupportedAttachment))
                            .setPositiveButton(LocaleController.getString(R.string.OK), null).show();
                });
            }
        });
        return true;
    }

    public void fromFile(File source,String name) {
        close();if(host.getParentActivity()==null||host.isFinished||source==null||name==null||!name.toLowerCase(Locale.ROOT).endsWith(".ttf")
                ||name.contains("/")||name.contains("\\")||!source.isFile()||source.length()<=0||source.length()>32L*1024*1024)return;
        UserConfig user=UserConfig.getInstance(host.getCurrentAccount());account=host.getCurrentAccount();identity=user.getClientUserId();login=user.loginTime;
        final long token=generation;if(!valid(token))return;
        final String[] roles={"BIFTOR_LIGHT_FONT","BIFTOR_BOLD_FONT","BIFTOR_ITALIC_FONT","BIFTOR_MONO_FONT"};
        CharSequence[] titles={LocaleController.getString(R.string.BiftorFontsPickerLight),LocaleController.getString(R.string.BiftorFontsPickerBold),
                LocaleController.getString(R.string.BiftorFontsPickerItalic),LocaleController.getString(R.string.BiftorFontsPickerMono)};
        host.showDialog(new AlertDialog.Builder(host.getParentActivity()).setTitle(LocaleController.getString(R.string.BiftorApplyFontFile))
                .setItems(titles,(d,which)->{if(!valid(token))return;Utilities.globalQueue.postRunnable(()->{
                    File temporary=null;try{
                        File directory=new File(ApplicationLoader.getFilesDirFixed(),"Fonts");if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Font directory unavailable");
                        temporary=File.createTempFile("niagram-font-",".ttf",directory);
                        try(InputStream in=new FileInputStream(source);OutputStream output=new FileOutputStream(temporary)){
                            byte[] buffer=new byte[16384];int n;long copied=0;while((n=in.read(buffer))!=-1){if(n>32L*1024*1024-copied)throw new IOException("Font too large");output.write(buffer,0,n);copied+=n;}}
                        Typeface preview=Typeface.createFromFile(temporary);File ready=temporary;
                        AndroidUtilities.runOnUIThread(()->{if(!valid(token)){ready.delete();return;}staged=ready;showPreview(roles[which],name,ready,preview,token);});
                    }catch(Exception error){if(temporary!=null)temporary.delete();FileLog.e(error);AndroidUtilities.runOnUIThread(()->{
                        if(valid(token))Toast.makeText(host.getParentActivity(),LocaleController.getString(R.string.UnsupportedAttachment),Toast.LENGTH_LONG).show();});}
                });}).create());
    }

    private void showPreview(String preference, String name, File ready, Typeface preview, long token) {
        LinearLayout content = new LinearLayout(host.getParentActivity());
        content.setOrientation(LinearLayout.VERTICAL);
        for (int resource : new int[]{R.string.BiftorFontPreviewTextEn, R.string.BiftorFontPreviewTextFa, R.string.BiftorFontPreviewTextAr, R.string.BiftorFontPreviewTextRu}) {
            TextView text = new TextView(host.getParentActivity());
            text.setText(LocaleController.getString(resource)); text.setTextSize(16); text.setTypeface(preview);
            text.setGravity(Gravity.CENTER); text.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
            content.addView(text, LayoutHelper.createLinear(-1, -2, 16, 12, 16, 12));
        }
        ScrollView scroll = new ScrollView(host.getParentActivity()); scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(host.getParentActivity())
                .setTitle(name).setView(scroll)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.ApplyTheme), (d, which) -> {
                    if (!valid(token)) return;
                    String role = preference.substring("BIFTOR_".length(), preference.length() - "_FONT".length());
                    File destination = NiagramFonts.file(role + "_" + name);
                    if (destination == null) return;
                    // Rename a validated file before changing the preference. Old selected file is not removed.
                    if (!ready.renameTo(destination)) { FileLog.e(new IOException("Unable to apply font")); return; }
                    NiagramConfig.global().edit().putString(preference, destination.getName()).apply();
                    NiagramFonts.invalidate(); changed.run(); restartHint();
                }).create();
        host.showDialog(dialog, d -> { ready.delete(); if (staged == ready) staged = null; });
    }

    public void system(boolean light) {
        String[] families = {"sans-serif", "sans-serif-light", "sans-serif-condensed", "sans-serif-black", "sans-serif-thin", "sans-serif-medium"};
        LinearLayout content = new LinearLayout(host.getParentActivity()); content.setOrientation(1);
        final AlertDialog[] dialog = new AlertDialog[1];
        for (String family : families) {
            TextView row = new TextView(host.getParentActivity());
            row.setText(LocaleController.getString(R.string.BiftorFontPreviewTextEn));
            row.setTypeface(Typeface.create(family, Typeface.NORMAL)); row.setTextSize(16); row.setGravity(Gravity.CENTER);
            row.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
            row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_dialogButtonSelector), 2));
            row.setOnClickListener(v -> {
                NiagramConfig.global().edit().putString(light ? "BIFTOR_SYSTEM_LIGHT_FONT" : "BIFTOR_SYSTEM_BOLD_FONT", family).apply();
                NiagramFonts.invalidate(); changed.run(); dialog[0].dismiss(); restartHint();
            });
            content.addView(row, LayoutHelper.createLinear(-1, 48));
        }
        ScrollView scroll = new ScrollView(host.getParentActivity()); scroll.addView(content);
        dialog[0] = new AlertDialog.Builder(host.getParentActivity())
                .setTitle(LocaleController.getString(light ? R.string.BiftorSystemFontLight : R.string.BiftorSystemFontBold))
                .setView(scroll).setNegativeButton(LocaleController.getString(R.string.Cancel), null).create();
        host.showDialog(dialog[0]);
    }

    public void restartHint() {
        if (host.getParentActivity() != null) Toast.makeText(host.getParentActivity(),
                LocaleController.getString(R.string.BiftorYouNeedToRestartApp), Toast.LENGTH_SHORT).show();
    }

    public void close() {
        generation++; pending = null;
        if (staged != null) { staged.delete(); staged = null; }
    }
}
