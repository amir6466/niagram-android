package org.telegram.messenger;

import android.app.DatePickerDialog;
import android.content.Context;
import android.widget.*;
import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.function.Consumer;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;

/** Export options are shown before any history or media request. */
public final class NiagramChatExportOptions {
    private NiagramChatExportOptions(){}
    public static String text(String name){
        String key="NiagramChatExport_"+name;Context c=ApplicationLoader.applicationContext;
        int id=c.getResources().getIdentifier(key,"string",c.getPackageName());return LocaleController.getString(key,id);
    }
    private static void label(Context c,LinearLayout box,String text){TextView view=new TextView(c);view.setText(text);view.setPadding(0,16,0,4);box.addView(view);}
    private static CheckBox check(Context c,LinearLayout box,String text){CheckBox view=new CheckBox(c);view.setText(text);box.addView(view);return view;}
    public static void show(BaseFragment fragment,long dialog,long topic,long merged,Consumer<NiagramChatExportArchive.Config> selected){
        if(fragment.getParentActivity()==null||!NiagramChatExport.available(fragment.getCurrentAccount(),dialog,topic))return;
        Context c=fragment.getParentActivity();ScrollView scroll=new ScrollView(c);LinearLayout box=new LinearLayout(c);box.setOrientation(LinearLayout.VERTICAL);int pad=AndroidUtilities.dp(20);box.setPadding(pad,0,pad,pad);scroll.addView(box);
        label(c,box,text("format"));Spinner format=new Spinner(c);format.setAdapter(new ArrayAdapter<>(c,android.R.layout.simple_spinner_dropdown_item,new String[]{"HTML","JSON"}));box.addView(format);
        final int[] dates={0,Integer.MAX_VALUE};Button from=new Button(c),to=new Button(c);from.setText(text("from")+": "+text("beginning"));to.setText(text("to")+": "+text("latest"));box.addView(from);box.addView(to);
        from.setOnClickListener(v->date(c,dates,0,from));to.setOnClickListener(v->date(c,dates,1,to));
        label(c,box,text("media"));CheckBox photos=check(c,box,text("photos")),videos=check(c,box,text("videos")),audio=check(c,box,text("audio")),files=check(c,box,text("files"));
        label(c,box,text("limit"));Spinner limit=new Spinner(c);limit.setAdapter(new ArrayAdapter<>(c,android.R.layout.simple_spinner_dropdown_item,new String[]{"8 MB","64 MB","512 MB","2 GB"}));limit.setSelection(1);box.addView(limit);
        CheckBox download=check(c,box,text("download"));CheckBox migrated=check(c,box,text("migrated"));migrated.setVisibility(merged!=0&&topic==0?android.view.View.VISIBLE:android.view.View.GONE);
        label(c,box,text("notice"));
        AlertDialog.Builder builder=new AlertDialog.Builder(c);builder.setTitle(text("title"));builder.setView(scroll);builder.setNegativeButton(LocaleController.getString(R.string.Cancel),null);
        builder.setPositiveButton(text("start"),(d,w)->{
            if(!NiagramChatExport.available(fragment.getCurrentAccount(),dialog,topic))return;
            if(dates[0]>dates[1]){Toast.makeText(c,text("dates"),Toast.LENGTH_LONG).show();return;}
            int types=(photos.isChecked()?1:0)|(videos.isChecked()?2:0)|(audio.isChecked()?4:0)|(files.isChecked()?8:0);
            long[] sizes={8L<<20,64L<<20,512L<<20,2L<<30};selected.accept(new NiagramChatExportArchive.Config(format.getSelectedItemPosition()==0,dates[0],dates[1],types,sizes[limit.getSelectedItemPosition()],download.isChecked(),migrated.isChecked()));
        });fragment.showDialog(builder.create());
    }
    private static void date(Context context,int[] dates,int which,Button button){
        Calendar now=Calendar.getInstance();if(dates[which]!=0&&dates[which]!=Integer.MAX_VALUE)now.setTimeInMillis(dates[which]*1000L);
        DatePickerDialog picker=new DatePickerDialog(context,(view,y,m,d)->{
            Calendar selected=Calendar.getInstance();selected.clear();selected.set(y,m,d,which==0?0:23,which==0?0:59,which==0?0:59);long seconds=selected.getTimeInMillis()/1000L;
            if(seconds<0||seconds>Integer.MAX_VALUE){Toast.makeText(context,text("dates"),Toast.LENGTH_LONG).show();return;}dates[which]=(int)seconds;
            button.setText(text(which==0?"from":"to")+": "+DateFormat.getDateInstance().format(new Date(selected.getTimeInMillis())));
        },now.get(Calendar.YEAR),now.get(Calendar.MONTH),now.get(Calendar.DAY_OF_MONTH));picker.getDatePicker().setMaxDate(System.currentTimeMillis());picker.show();
    }
}
